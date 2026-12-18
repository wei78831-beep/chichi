package com.qiqipet.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.Point
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Choreographer
import android.view.Gravity
import android.view.WindowInsets
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlin.random.Random

class PetOverlayService : Service(), PetView.Listener {

    companion object {
        const val ACTION_START = "com.qiqipet.overlay.ACTION_START"
        const val ACTION_STOP = "com.qiqipet.overlay.ACTION_STOP"
        const val ACTION_TOGGLE_HIDE = "com.qiqipet.overlay.ACTION_TOGGLE_HIDE"
        const val ACTION_RESET_GROUND = "com.qiqipet.overlay.ACTION_RESET_GROUND"
        const val ACTION_SETTINGS_CHANGED = "com.qiqipet.overlay.ACTION_SETTINGS_CHANGED"
        const val ACTION_PREVIEW_BUBBLE = "com.qiqipet.overlay.ACTION_PREVIEW_BUBBLE"

        private const val CHANNEL_ID = "qiqi_pet_channel"
        private const val NOTIF_ID = 1001

        @Volatile
        var isRunning: Boolean = false
            private set
    }

    private lateinit var windowManager: WindowManager
    private lateinit var petView: PetView
    private lateinit var effectView: EffectBubbleView
    private lateinit var petParams: WindowManager.LayoutParams
    private lateinit var effectParams: WindowManager.LayoutParams

    private val stateMachine = PetStateMachine()
    private val physics = PetPhysics()

    private var gravityEnabled = true
    private var climbEnabled = true
    private var bubbleEnabled = true
    private var autoChatEnabled = true
    private var bubbleTextSizeSp = PetPrefs.DEFAULT_BUBBLE_TEXT_SP
    private var autoChatCooldown = 16f
    private var isHidden = false

    private var dragTouchOffsetX = 0f
    private var dragTouchOffsetY = 0f

    private var lastFrameNanos = 0L
    private var accumulatedDt = 0f
    private var isLoopActive = false
    private var isScreenOn = true
    private var viewsAttached = false

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    isScreenOn = false
                    stopFrameLoop()
                }
                Intent.ACTION_SCREEN_ON -> {
                    isScreenOn = true
                    startFrameLoop()
                }
            }
        }
    }

    private fun targetFrameIntervalSec(): Float {
        if (effectView.hasActiveEffects) return 0f
        return when (stateMachine.state) {
            PetState.DRAG, PetState.FALL, PetState.HAPPY -> 0f
            PetState.WALK, PetState.CLIMB_LEFT, PetState.CLIMB_RIGHT -> 1f / 30f
            PetState.IDLE, PetState.SIT_BLINK, PetState.SLEEP -> 1f / 15f
        }
    }

    private fun startFrameLoop() {
        if (!isRunning || !viewsAttached || isHidden || !isScreenOn || isLoopActive) return
        isLoopActive = true
        lastFrameNanos = 0L
        accumulatedDt = 0f
        Choreographer.getInstance().postFrameCallback(frameCallback)
    }

    private fun stopFrameLoop() {
        isLoopActive = false
        Choreographer.getInstance().removeFrameCallback(frameCallback)
    }

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!isLoopActive || !isRunning || !viewsAttached || isHidden || !isScreenOn) {
                isLoopActive = false
                return
            }

            if (lastFrameNanos == 0L) {
                lastFrameNanos = frameTimeNanos
            }
            val rawDt = ((frameTimeNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0f, 0.1f)
            lastFrameNanos = frameTimeNanos
            accumulatedDt += rawDt

            if (accumulatedDt >= targetFrameIntervalSec()) {
                stepSimulation(accumulatedDt.coerceAtMost(0.08f))
                accumulatedDt = 0f
            }

            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        createNotificationChannel()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        ContextCompat.registerReceiver(this, screenReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelfAndCleanup()
                return START_NOT_STICKY
            }

            ACTION_TOGGLE_HIDE -> {
                if (isRunning && viewsAttached) {
                    isHidden = !isHidden
                    val visibility = if (isHidden) android.view.View.GONE else android.view.View.VISIBLE
                    petView.visibility = visibility
                    effectView.visibility = visibility
                    if (isHidden) stopFrameLoop() else startFrameLoop()
                    updateNotification()
                }
                return START_STICKY
            }

            ACTION_RESET_GROUND -> {
                if (isRunning && viewsAttached) {
                    isHidden = false
                    petView.visibility = android.view.View.VISIBLE
                    effectView.visibility = android.view.View.VISIBLE
                    physics.initAtBottomCenter()
                    stateMachine.onResetToGround()
                    syncWindowPositions()
                    startFrameLoop()
                    updateNotification()
                }
                return START_STICKY
            }

            ACTION_SETTINGS_CHANGED -> {
                reloadSettings()
                return START_STICKY
            }

            ACTION_PREVIEW_BUBBLE -> {
                reloadSettings()
                if (isRunning && viewsAttached && !isHidden && bubbleEnabled) {
                    effectView.showBubble("字體 ${bubbleTextSizeSp}sp 看起來清楚嗎喵？", currentAnchorNorm())
                }
                return START_STICKY
            }
        }

        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }

        startAsForeground()
        reloadSettings()

        if (!viewsAttached) {
            setupOverlayViews()
            isRunning = true
            startFrameLoop()
            if (bubbleEnabled) {
                effectView.showBubble("喵～奇奇來陪你囉！", 0.5f)
            }
        }

        return START_STICKY
    }

    private fun startAsForeground() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    private fun setupOverlayViews() {
        updateScreenMetrics()

        petView = PetView(this, this)
        effectView = EffectBubbleView(this)

        val overlayType = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY

        petParams = WindowManager.LayoutParams(
            physics.petSizePx,
            physics.petSizePx,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
        }

        val (effectWidth, effectHeight) = computeEffectWindowSize()
        effectParams = WindowManager.LayoutParams(
            effectWidth,
            effectHeight,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
        }

        effectView.setBubbleTextSizeSp(bubbleTextSizeSp)
        physics.initAtBottomCenter()
        syncWindowPositions()

        windowManager.addView(effectView, effectParams)
        windowManager.addView(petView, petParams)
        viewsAttached = true
    }

    private fun computeEffectWindowSize(): Pair<Int, Int> {
        val extra = (bubbleTextSizeSp - 16).coerceAtLeast(0)
        val desiredW = dpToPx((240 + extra * 7).coerceIn(240, 360))
        val maxScreenW = (physics.screenWidth - dpToPx(16)).coerceAtLeast(dpToPx(220))
        val width = minOf(maxScreenW, desiredW)
        val height = dpToPx((136 + extra * 8).coerceIn(136, 300))
        return width to height
    }

    private fun reloadSettings() {
        val newSizePx = dpToPx(PetPrefs.getPetSizeDp(this))
        gravityEnabled = PetPrefs.isGravityEnabled(this)
        climbEnabled = PetPrefs.isClimbEnabled(this)
        bubbleEnabled = PetPrefs.isBubbleEnabled(this)
        autoChatEnabled = PetPrefs.isAutoChatEnabled(this)
        bubbleTextSizeSp = PetPrefs.getBubbleTextSizeSp(this)

        val sizeChanged = physics.petSizePx != newSizePx
        physics.petSizePx = newSizePx

        if (viewsAttached) {
            effectView.setBubbleTextSizeSp(bubbleTextSizeSp)
            val (effW, effH) = computeEffectWindowSize()
            val effSizeChanged = effectParams.width != effW || effectParams.height != effH
            if (effSizeChanged) {
                effectParams.width = effW
                effectParams.height = effH
                try {
                    windowManager.updateViewLayout(effectView, effectParams)
                } catch (_: Exception) {
                }
            }
            if (sizeChanged) {
                petParams.width = newSizePx
                petParams.height = newSizePx
                physics.clampToBounds()
                try {
                    windowManager.updateViewLayout(petView, petParams)
                } catch (_: Exception) {
                }
            }
            if (sizeChanged || effSizeChanged) {
                syncWindowPositions()
            }
        }
    }

    private fun stepSimulation(dt: Float) {
        stateMachine.update(dt, physics.isOnGround, climbEnabled)
        physics.step(dt, stateMachine, gravityEnabled, climbEnabled)

        petView.updateRenderState(
            state = stateMachine.state,
            facingRight = stateMachine.facingRight,
            animTime = stateMachine.animTime,
            scaleX = physics.scaleX,
            scaleY = physics.scaleY,
            rotationDeg = physics.rotationDeg
        )

        effectView.step(dt, isSleeping = stateMachine.state == PetState.SLEEP)

        if (bubbleEnabled && autoChatEnabled && !effectView.isBubbleVisible) {
            val canAutoChat = when (stateMachine.state) {
                PetState.IDLE,
                PetState.SIT_BLINK,
                PetState.WALK,
                PetState.CLIMB_LEFT,
                PetState.CLIMB_RIGHT -> true
                else -> false
            }
            if (canAutoChat) {
                autoChatCooldown -= dt
                if (autoChatCooldown <= 0f) {
                    autoChatCooldown = 14f + Random.nextFloat() * 14f
                    effectView.showBubble(PetPrefs.pickRandomQuote(this, stateMachine.state), currentAnchorNorm())
                }
            }
        }

        syncWindowPositions()
    }

    private fun syncWindowPositions() {
        if (!viewsAttached) return

        val px = physics.x.toInt()
        val py = physics.y.toInt()

        if (petParams.x != px || petParams.y != py) {
            petParams.x = px
            petParams.y = py
            try {
                windowManager.updateViewLayout(petView, petParams)
            } catch (_: Exception) {
            }
        }

        val petCenterX = physics.x + physics.petSizePx * 0.5f
        val effW = effectParams.width
        val effH = effectParams.height
        val rawEffX = (petCenterX - effW * 0.5f).toInt()
        val maxEffX = (physics.screenWidth - effW).coerceAtLeast(0)
        val clampedEffX = rawEffX.coerceIn(0, maxEffX)
        val effY = (physics.y - effH + dpToPx(12)).toInt().coerceAtLeast(0)

        val anchorNorm = if (effW > 0) (petCenterX - clampedEffX) / effW.toFloat() else 0.5f
        effectView.updateBubbleAnchor(anchorNorm)

        if (effectParams.x != clampedEffX || effectParams.y != effY) {
            effectParams.x = clampedEffX
            effectParams.y = effY
            try {
                windowManager.updateViewLayout(effectView, effectParams)
            } catch (_: Exception) {
            }
        }
    }

    private fun updateScreenMetrics() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val metrics = windowManager.currentWindowMetrics
            val bounds = metrics.bounds
            val insets = metrics.windowInsets.getInsetsIgnoringVisibility(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
            )
            physics.screenWidth = bounds.width()
            physics.screenHeight = bounds.height()
            physics.topInsetPx = insets.top
            physics.bottomInsetPx = insets.bottom
        } else {
            @Suppress("DEPRECATION")
            val display = windowManager.defaultDisplay
            val size = Point()
            @Suppress("DEPRECATION")
            display.getRealSize(size)
            physics.screenWidth = size.x
            physics.screenHeight = size.y
            physics.topInsetPx = dpToPx(28)
            physics.bottomInsetPx = dpToPx(48)
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (viewsAttached) {
            updateScreenMetrics()
            physics.clampToBounds()
            syncWindowPositions()
        }
    }

    override fun onSingleTap() {
        stateMachine.onSingleTap()
        physics.triggerTapBounce()
        autoChatCooldown = 16f + Random.nextFloat() * 12f
        if (bubbleEnabled) {
            effectView.spawnHearts(5)
            effectView.showBubble(PetPrefs.pickRandomQuote(this, stateMachine.state), currentAnchorNorm())
        }
    }

    override fun onDoubleTap() {
        val wasSleeping = stateMachine.onDoubleTap()
        physics.triggerTapBounce()
        autoChatCooldown = 16f + Random.nextFloat() * 12f
        if (bubbleEnabled) {
            effectView.spawnHearts(8)
            val msg = if (wasSleeping) "唔…被你吵醒了啦！有罐罐嗎？" else "喵喵！最喜歡你摸摸了 ♥"
            effectView.showBubble(msg, currentAnchorNorm())
        }
    }

    override fun onDragStart(rawX: Float, rawY: Float) {
        dragTouchOffsetX = rawX - physics.x
        dragTouchOffsetY = rawY - physics.y
        stateMachine.onStartDrag()
        physics.beginDrag(physics.x, physics.y)
        autoChatCooldown = 16f + Random.nextFloat() * 12f
        if (bubbleEnabled && Math.random() < 0.45) {
            effectView.showBubble(PetPrefs.pickRandomQuote(this, PetState.DRAG), currentAnchorNorm())
        }
    }

    override fun onDragMove(rawX: Float, rawY: Float) {
        physics.moveDrag(rawX - dragTouchOffsetX, rawY - dragTouchOffsetY)
        syncWindowPositions()
    }

    override fun onDragEnd() {
        physics.endDrag(gravityEnabled, climbEnabled, stateMachine)
    }

    private fun currentAnchorNorm(): Float {
        val petCenterX = physics.x + physics.petSizePx * 0.5f
        val effW = effectParams.width
        return if (effW > 0) ((petCenterX - effectParams.x) / effW.toFloat()).coerceIn(0.18f, 0.82f) else 0.5f
    }

    private fun createNotificationChannel() {
        val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notif_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            setShowBadge(false)
        }
        mgr.createNotificationChannel(channel)
    }

    private fun updateNotification() {
        val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        mgr.notify(NOTIF_ID, buildNotification())
    }

    private fun buildNotification(): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val toggleIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, PetOverlayService::class.java).apply { action = ACTION_TOGGLE_HIDE },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val resetIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, PetOverlayService::class.java).apply { action = ACTION_RESET_GROUND },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val stopIntent = PendingIntent.getService(
            this,
            3,
            Intent(this, PetOverlayService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val hideLabel = getString(if (isHidden) R.string.action_show else R.string.action_hide)
        val contentText = getString(if (isHidden) R.string.notif_text_hidden else R.string.notif_text)

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.notif_title))
            .setContentText(contentText)
            .setContentIntent(openAppIntent)
            .setOngoing(true)
            .addAction(0, hideLabel, toggleIntent)
            .addAction(0, getString(R.string.action_ground), resetIntent)
            .addAction(0, getString(R.string.action_stop), stopIntent)
            .build()
    }

    private fun stopSelfAndCleanup() {
        isRunning = false
        stopFrameLoop()
        if (viewsAttached) {
            try {
                windowManager.removeView(petView)
            } catch (_: Exception) {
            }
            try {
                windowManager.removeView(effectView)
            } catch (_: Exception) {
            }
            viewsAttached = false
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        isRunning = false
        stopFrameLoop()
        try {
            unregisterReceiver(screenReceiver)
        } catch (_: Exception) {
        }
        if (viewsAttached) {
            try {
                windowManager.removeView(petView)
            } catch (_: Exception) {
            }
            try {
                windowManager.removeView(effectView)
            } catch (_: Exception) {
            }
            viewsAttached = false
        }
        super.onDestroy()
    }

    private fun dpToPx(dp: Int): Int = (dp * resources.displayMetrics.density).toInt()
}
