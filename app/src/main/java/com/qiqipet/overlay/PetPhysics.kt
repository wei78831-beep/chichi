package com.qiqipet.overlay

import kotlin.math.abs
import kotlin.math.sin

class PetPhysics {
    var x: Float = 0f
    var y: Float = 0f
    var vx: Float = 0f
    var vy: Float = 0f

    var screenWidth: Int = 1080
    var screenHeight: Int = 2400
    var petSizePx: Int = 300
    var topInsetPx: Int = 80
    var bottomInsetPx: Int = 120

    // Squash & stretch animation state (1f = normal)
    var scaleX: Float = 1f
    var scaleY: Float = 1f
    var rotationDeg: Float = 0f

    private var dragSamples = ArrayDeque<Pair<Long, Pair<Float, Float>>>()

    val minX: Float get() = 0f
    val maxX: Float get() = (screenWidth - petSizePx).coerceAtLeast(0).toFloat()
    val minY: Float get() = topInsetPx.toFloat().coerceAtMost(maxY)
    val maxY: Float get() = (screenHeight - bottomInsetPx - petSizePx).coerceAtLeast(0).toFloat()

    val isOnGround: Boolean
        get() = y >= maxY - 2f

    fun initAtBottomCenter() {
        x = (maxX * 0.5f)
        y = maxY
        vx = 0f
        vy = 0f
    }

    fun clampToBounds() {
        x = x.coerceIn(minX, maxX)
        y = y.coerceIn(minY, maxY)
    }

    fun beginDrag(startX: Float, startY: Float) {
        x = startX.coerceIn(minX, maxX)
        y = startY.coerceIn(minY, maxY)
        vx = 0f
        vy = 0f
        scaleX = 1.03f
        scaleY = 0.97f
        dragSamples.clear()
        recordDragSample(x, y)
    }

    fun moveDrag(newX: Float, newY: Float) {
        val clampedX = newX.coerceIn(minX, maxX)
        val clampedY = newY.coerceIn(minY, maxY)
        val dx = clampedX - x
        x = clampedX
        y = clampedY
        recordDragSample(x, y)

        // Subtle pendulum tilt based on horizontal drag velocity
        val targetTilt = (-dx * 0.45f).coerceIn(-18f, 18f)
        rotationDeg += (targetTilt - rotationDeg) * 0.35f
        scaleX = 0.96f
        scaleY = 1.05f
    }

    fun endDrag(gravityEnabled: Boolean, climbEnabled: Boolean, stateMachine: PetStateMachine) {
        rotationDeg = 0f
        val (estVx, estVy) = computeReleaseVelocity()
        vx = estVx.coerceIn(-2200f, 2200f)
        vy = estVy.coerceIn(-2200f, 2200f)
        dragSamples.clear()

        val wallThresholdPx = 36f
        if (climbEnabled && !isOnGround) {
            if (x <= minX + wallThresholdPx) {
                x = minX
                vx = 0f
                vy = 0f
                stateMachine.onAttachWall(isLeftWall = true)
                return
            }
            if (x >= maxX - wallThresholdPx) {
                x = maxX
                vx = 0f
                vy = 0f
                stateMachine.onAttachWall(isLeftWall = false)
                return
            }
        }

        if (gravityEnabled && !isOnGround) {
            stateMachine.onStartFall()
        } else {
            vx = 0f
            vy = 0f
            stateMachine.onLanded()
        }
    }

    fun step(dt: Float, stateMachine: PetStateMachine, gravityEnabled: Boolean, climbEnabled: Boolean) {
        // Spring back squash & stretch toward 1f
        scaleX += (1f - scaleX) * (dt * 12f).coerceAtMost(1f)
        scaleY += (1f - scaleY) * (dt * 12f).coerceAtMost(1f)

        if (stateMachine.state != PetState.DRAG) {
            rotationDeg += (0f - rotationDeg) * (dt * 12f).coerceAtMost(1f)
        }

        when (stateMachine.state) {
            PetState.DRAG -> Unit

            PetState.FALL -> {
                if (stateMachine.pendingWallHopDir != 0) {
                    val dir = stateMachine.pendingWallHopDir
                    stateMachine.pendingWallHopDir = 0
                    vx = dir * petSizePx * 0.85f
                    vy = -petSizePx * 0.55f
                    scaleX = 0.94f
                    scaleY = 1.06f
                }
                if (!gravityEnabled) {
                    vx = 0f
                    vy = 0f
                    stateMachine.onLanded()
                    return
                }
                val gravity = 2400f
                vy += gravity * dt
                vx *= (1f - 0.6f * dt).coerceAtLeast(0.8f)

                x += vx * dt
                y += vy * dt

                // Side wall collision
                if (x <= minX) {
                    x = minX
                    if (climbEnabled && abs(vx) < 280f && y < maxY - 80f) {
                        vx = 0f
                        vy = 0f
                        stateMachine.onAttachWall(isLeftWall = true)
                        return
                    }
                    vx = abs(vx) * 0.55f
                } else if (x >= maxX) {
                    x = maxX
                    if (climbEnabled && abs(vx) < 280f && y < maxY - 80f) {
                        vx = 0f
                        vy = 0f
                        stateMachine.onAttachWall(isLeftWall = false)
                        return
                    }
                    vx = -abs(vx) * 0.55f
                }

                // Ceiling collision
                if (y < minY) {
                    y = minY
                    vy = abs(vy) * 0.35f
                }

                // Ground collision
                if (y >= maxY) {
                    y = maxY
                    if (abs(vy) > 420f) {
                        vy = -abs(vy) * 0.28f
                        vx *= 0.65f
                        scaleX = 1.18f
                        scaleY = 0.84f
                    } else {
                        vx = 0f
                        vy = 0f
                        scaleX = 1.15f
                        scaleY = 0.86f
                        stateMachine.onLanded()
                    }
                }
            }

            PetState.WALK -> {
                val walkSpeed = petSizePx * 0.48f
                val dir = if (stateMachine.facingRight) 1f else -1f
                x += dir * walkSpeed * dt

                if (x <= minX) {
                    x = minX
                    stateMachine.onHitSideEdge(isLeftEdge = true, climbEnabled = climbEnabled)
                } else if (x >= maxX) {
                    x = maxX
                    stateMachine.onHitSideEdge(isLeftEdge = false, climbEnabled = climbEnabled)
                }

                if (gravityEnabled && y < maxY - 2f) {
                    stateMachine.onStartFall()
                }
            }

            PetState.CLIMB_LEFT, PetState.CLIMB_RIGHT -> {
                val isLeftWall = stateMachine.state == PetState.CLIMB_LEFT
                x = if (isLeftWall) minX else maxX
                val pulse = 1f + 0.22f * sin(stateMachine.animTime * 5.4f * Math.PI.toFloat())
                val climbSpeed = petSizePx * 0.36f * pulse
                y -= climbSpeed * dt

                if (y <= minY) {
                    y = minY
                    stateMachine.onHitClimbLimit(atTop = true, isLeftWall = isLeftWall)
                } else if (y >= maxY) {
                    y = maxY
                    stateMachine.onHitClimbLimit(atTop = false, isLeftWall = isLeftWall)
                }
            }

            PetState.IDLE, PetState.SIT_BLINK, PetState.SLEEP, PetState.HAPPY -> {
                if (gravityEnabled && y < maxY - 2f && stateMachine.state != PetState.HAPPY) {
                    stateMachine.onStartFall()
                }
            }
        }
    }

    fun triggerTapBounce() {
        scaleX = 1.14f
        scaleY = 0.88f
    }

    private fun recordDragSample(sx: Float, sy: Float) {
        val now = System.currentTimeMillis()
        dragSamples.addLast(now to (sx to sy))
        while (dragSamples.size > 8 || (dragSamples.isNotEmpty() && now - dragSamples.first().first > 120L)) {
            dragSamples.removeFirst()
        }
    }

    private fun computeReleaseVelocity(): Pair<Float, Float> {
        if (dragSamples.size < 2) return 0f to 0f
        val first = dragSamples.first()
        val last = dragSamples.last()
        val dtSec = ((last.first - first.first).coerceAtLeast(16L)) / 1000f
        val vxEst = (last.second.first - first.second.first) / dtSec
        val vyEst = (last.second.second - first.second.second) / dtSec
        return vxEst to vyEst
    }
}
