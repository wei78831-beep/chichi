package com.qiqipet.overlay

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.slider.Slider
import com.google.android.material.textfield.TextInputEditText

class MainActivity : AppCompatActivity() {

    private lateinit var tvServiceStatus: TextView
    private lateinit var btnTogglePet: MaterialButton
    private lateinit var layoutPermissionBanner: LinearLayout
    private lateinit var tvPermissionStatus: TextView
    private lateinit var btnGrantPermission: MaterialButton
    private lateinit var tvSizeValue: TextView
    private lateinit var sliderSize: Slider
    private lateinit var tvFontSizeValue: TextView
    private lateinit var sliderFontSize: Slider
    private lateinit var switchGravity: MaterialSwitch
    private lateinit var switchClimb: MaterialSwitch
    private lateinit var switchBubble: MaterialSwitch
    private lateinit var switchAutoChat: MaterialSwitch
    private lateinit var etNewQuote: TextInputEditText
    private lateinit var btnAddQuote: MaterialButton
    private lateinit var btnResetQuotes: MaterialButton
    private lateinit var chipGroupQuotes: ChipGroup

    private var currentQuotes: MutableList<String> = mutableListOf()

    private val overlayPermLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        refreshStatusUi()
    }

    private val notifPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        startPetServiceInternal()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        bindViews()
        loadInitialPrefs()
        setupListeners()
        refreshStatusUi()
    }

    override fun onResume() {
        super.onResume()
        refreshStatusUi()
    }

    private fun bindViews() {
        tvServiceStatus = findViewById(R.id.tvServiceStatus)
        btnTogglePet = findViewById(R.id.btnTogglePet)
        layoutPermissionBanner = findViewById(R.id.layoutPermissionBanner)
        tvPermissionStatus = findViewById(R.id.tvPermissionStatus)
        btnGrantPermission = findViewById(R.id.btnGrantPermission)
        tvSizeValue = findViewById(R.id.tvSizeValue)
        sliderSize = findViewById(R.id.sliderSize)
        tvFontSizeValue = findViewById(R.id.tvFontSizeValue)
        sliderFontSize = findViewById(R.id.sliderFontSize)
        switchGravity = findViewById(R.id.switchGravity)
        switchClimb = findViewById(R.id.switchClimb)
        switchBubble = findViewById(R.id.switchBubble)
        switchAutoChat = findViewById(R.id.switchAutoChat)
        etNewQuote = findViewById(R.id.etNewQuote)
        btnAddQuote = findViewById(R.id.btnAddQuote)
        btnResetQuotes = findViewById(R.id.btnResetQuotes)
        chipGroupQuotes = findViewById(R.id.chipGroupQuotes)
    }

    private fun loadInitialPrefs() {
        val sizeDp = PetPrefs.getPetSizeDp(this)
        sliderSize.value = sizeDp.toFloat()
        tvSizeValue.text = "$sizeDp dp"

        val fontSp = PetPrefs.getBubbleTextSizeSp(this)
        sliderFontSize.value = fontSp.toFloat()
        tvFontSizeValue.text = "$fontSp sp"

        switchGravity.isChecked = PetPrefs.isGravityEnabled(this)
        switchClimb.isChecked = PetPrefs.isClimbEnabled(this)
        switchBubble.isChecked = PetPrefs.isBubbleEnabled(this)
        switchAutoChat.isChecked = PetPrefs.isAutoChatEnabled(this)

        currentQuotes = PetPrefs.getQuotes(this).toMutableList()
        renderQuotesChips()
    }

    private fun setupListeners() {
        btnGrantPermission.setOnClickListener { openOverlayPermissionSettings() }

        btnTogglePet.setOnClickListener {
            if (PetOverlayService.isRunning) {
                stopService(Intent(this, PetOverlayService::class.java))
                btnTogglePet.postDelayed({ refreshStatusUi() }, 150L)
            } else {
                requestStartPet()
            }
        }

        sliderSize.addOnChangeListener { _, value, fromUser ->
            val sizeDp = value.toInt()
            tvSizeValue.text = "$sizeDp dp"
            if (fromUser) {
                PetPrefs.setPetSizeDp(this, sizeDp)
                notifyServiceSettingsChanged()
            }
        }

        sliderFontSize.addOnChangeListener { _, value, fromUser ->
            val fontSp = value.toInt()
            tvFontSizeValue.text = "$fontSp sp"
            if (fromUser) {
                PetPrefs.setBubbleTextSizeSp(this, fontSp)
                notifyServiceSettingsChanged()
            }
        }

        sliderFontSize.addOnSliderTouchListener(object : Slider.OnSliderTouchListener {
            override fun onStartTrackingTouch(slider: Slider) = Unit
            override fun onStopTrackingTouch(slider: Slider) {
                notifyServicePreviewBubble()
            }
        })

        switchGravity.setOnCheckedChangeListener { _, isChecked ->
            PetPrefs.setGravityEnabled(this, isChecked)
            notifyServiceSettingsChanged()
        }

        switchClimb.setOnCheckedChangeListener { _, isChecked ->
            PetPrefs.setClimbEnabled(this, isChecked)
            notifyServiceSettingsChanged()
        }

        switchBubble.setOnCheckedChangeListener { _, isChecked ->
            PetPrefs.setBubbleEnabled(this, isChecked)
            notifyServiceSettingsChanged()
        }

        switchAutoChat.setOnCheckedChangeListener { _, isChecked ->
            PetPrefs.setAutoChatEnabled(this, isChecked)
            notifyServiceSettingsChanged()
        }

        btnAddQuote.setOnClickListener {
            val text = etNewQuote.text?.toString()?.trim().orEmpty()
            if (text.isEmpty()) {
                Toast.makeText(this, "請先輸入台詞內容喔！", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (!currentQuotes.contains(text)) {
                currentQuotes.add(0, text)
                PetPrefs.setQuotes(this, currentQuotes)
                renderQuotesChips()
            }
            etNewQuote.setText("")
        }

        btnResetQuotes.setOnClickListener {
            currentQuotes = PetPrefs.resetQuotes(this).toMutableList()
            renderQuotesChips()
            Toast.makeText(this, "已恢復奇奇的預設台詞", Toast.LENGTH_SHORT).show()
        }
    }

    private fun renderQuotesChips() {
        chipGroupQuotes.removeAllViews()
        for (quote in currentQuotes) {
            val chip = Chip(this).apply {
                text = quote
                textSize = 15f
                isCloseIconVisible = currentQuotes.size > 1
                setChipBackgroundColorResource(R.color.chip_bg)
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.warm_brown_text))
                setOnCloseIconClickListener {
                    if (currentQuotes.size <= 1) {
                        Toast.makeText(this@MainActivity, "至少要保留一句台詞給奇奇喔！", Toast.LENGTH_SHORT).show()
                        return@setOnCloseIconClickListener
                    }
                    currentQuotes.remove(quote)
                    PetPrefs.setQuotes(this@MainActivity, currentQuotes)
                    renderQuotesChips()
                }
            }
            chipGroupQuotes.addView(chip)
        }
    }

    private fun requestStartPet() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "請先允許「顯示在其他應用程式上層」", Toast.LENGTH_LONG).show()
            openOverlayPermissionSettings()
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            return
        }

        startPetServiceInternal()
    }

    private fun startPetServiceInternal() {
        val intent = Intent(this, PetOverlayService::class.java).apply {
            action = PetOverlayService.ACTION_START
        }
        ContextCompat.startForegroundService(this, intent)
        btnTogglePet.postDelayed({ refreshStatusUi() }, 200L)
    }

    private fun openOverlayPermissionSettings() {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:$packageName")
        )
        overlayPermLauncher.launch(intent)
    }

    private fun notifyServiceSettingsChanged() {
        if (!PetOverlayService.isRunning) return
        val intent = Intent(this, PetOverlayService::class.java).apply {
            action = PetOverlayService.ACTION_SETTINGS_CHANGED
        }
        startService(intent)
    }

    private fun notifyServicePreviewBubble() {
        if (!PetOverlayService.isRunning) return
        val intent = Intent(this, PetOverlayService::class.java).apply {
            action = PetOverlayService.ACTION_PREVIEW_BUBBLE
        }
        startService(intent)
    }

    private fun refreshStatusUi() {
        val hasOverlayPerm = Settings.canDrawOverlays(this)
        if (hasOverlayPerm) {
            tvPermissionStatus.setText(R.string.perm_granted)
            btnGrantPermission.visibility = View.GONE
        } else {
            tvPermissionStatus.setText(R.string.perm_missing)
            btnGrantPermission.visibility = View.VISIBLE
        }

        if (PetOverlayService.isRunning) {
            tvServiceStatus.setText(R.string.status_running)
            tvServiceStatus.setTextColor(ContextCompat.getColor(this, R.color.status_green))
            btnTogglePet.setText(R.string.btn_stop_pet)
            btnTogglePet.setBackgroundColor(ContextCompat.getColor(this, R.color.qiqi_collar_red))
        } else {
            tvServiceStatus.setText(R.string.status_stopped)
            tvServiceStatus.setTextColor(ContextCompat.getColor(this, R.color.status_amber))
            btnTogglePet.setText(R.string.btn_start_pet)
            btnTogglePet.setBackgroundColor(ContextCompat.getColor(this, R.color.caramel_brown))
        }
    }
}
