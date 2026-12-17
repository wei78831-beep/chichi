package com.qiqipet.overlay

import kotlin.random.Random

enum class PetState {
    IDLE,
    WALK,
    SIT_BLINK,
    SLEEP,
    DRAG,
    FALL,
    HAPPY,
    CLIMB_LEFT,
    CLIMB_RIGHT
}

class PetStateMachine {
    var state: PetState = PetState.IDLE
        private set

    var facingRight: Boolean = true
    var climbUp: Boolean = true
    var stateTimer: Float = 0f
    var stateDuration: Float = 2.5f
    var animTime: Float = 0f
    var idleCyclesWithoutSleep: Int = 0

    fun update(dt: Float, onGround: Boolean, climbEnabled: Boolean) {
        animTime += dt
        stateTimer += dt

        if (state == PetState.DRAG || state == PetState.FALL) {
            return
        }

        if (stateTimer >= stateDuration) {
            pickNextAutonomousState(onGround, climbEnabled)
        }
    }

    fun onHitSideEdge(isLeftEdge: Boolean, climbEnabled: Boolean) {
        if (state != PetState.WALK) return

        if (climbEnabled && Random.nextFloat() < 0.45f) {
            state = if (isLeftEdge) PetState.CLIMB_LEFT else PetState.CLIMB_RIGHT
            facingRight = !isLeftEdge
            climbUp = true
            stateTimer = 0f
            stateDuration = Random.nextFloat() * 3.5f + 2.5f
        } else {
            facingRight = isLeftEdge
            if (Random.nextFloat() < 0.35f) {
                enterState(PetState.IDLE, Random.nextFloat() * 2.0f + 1.5f)
            }
        }
    }

    fun onHitClimbLimit(atTop: Boolean, isLeftWall: Boolean) {
        if (state != PetState.CLIMB_LEFT && state != PetState.CLIMB_RIGHT) return
        if (atTop) {
            climbUp = false
        } else {
            // Reached bottom while climbing down -> return to ground idle/walk
            facingRight = isLeftWall
            enterState(PetState.WALK, Random.nextFloat() * 3.0f + 2.0f)
        }
    }

    fun onStartDrag() {
        enterState(PetState.DRAG, 999f)
    }

    fun onStartFall() {
        enterState(PetState.FALL, 999f)
    }

    fun onLanded() {
        idleCyclesWithoutSleep = 0
        enterState(PetState.IDLE, Random.nextFloat() * 1.5f + 1.2f)
    }

    fun onAttachWall(isLeftWall: Boolean) {
        state = if (isLeftWall) PetState.CLIMB_LEFT else PetState.CLIMB_RIGHT
        facingRight = !isLeftWall
        climbUp = Random.nextBoolean()
        stateTimer = 0f
        stateDuration = Random.nextFloat() * 3.5f + 2.5f
    }

    fun onSingleTap() {
        idleCyclesWithoutSleep = 0
        if (state == PetState.CLIMB_LEFT || state == PetState.CLIMB_RIGHT) {
            // Happily stay or bounce slightly on tap; if sleeping, wake up
            enterState(PetState.HAPPY, 1.35f)
            return
        }
        enterState(PetState.HAPPY, 1.35f)
    }

    fun onDoubleTap(): Boolean {
        val wasSleeping = (state == PetState.SLEEP)
        idleCyclesWithoutSleep = 0
        enterState(PetState.HAPPY, 1.6f)
        return wasSleeping
    }

    fun onResetToGround() {
        idleCyclesWithoutSleep = 0
        enterState(PetState.IDLE, 2.0f)
    }

    private fun enterState(newState: PetState, duration: Float) {
        state = newState
        stateTimer = 0f
        stateDuration = duration
    }

    private fun pickNextAutonomousState(onGround: Boolean, climbEnabled: Boolean) {
        when (state) {
            PetState.CLIMB_LEFT, PetState.CLIMB_RIGHT -> {
                if (Random.nextFloat() < 0.45f) {
                    // Flip climb direction
                    climbUp = !climbUp
                    stateTimer = 0f
                    stateDuration = Random.nextFloat() * 2.5f + 1.8f
                } else {
                    // Drop or climb down back to floor
                    climbUp = false
                    stateTimer = 0f
                    stateDuration = 2.0f
                }
            }

            PetState.HAPPY -> {
                enterState(PetState.IDLE, Random.nextFloat() * 2.0f + 1.5f)
            }

            PetState.SLEEP -> {
                idleCyclesWithoutSleep = 0
                enterState(PetState.SIT_BLINK, Random.nextFloat() * 2.0f + 1.5f)
            }

            PetState.WALK -> {
                val r = Random.nextFloat()
                if (r < 0.55f) {
                    enterState(PetState.IDLE, Random.nextFloat() * 2.4f + 1.4f)
                } else if (r < 0.85f) {
                    enterState(PetState.SIT_BLINK, Random.nextFloat() * 2.0f + 1.5f)
                } else {
                    facingRight = !facingRight
                    enterState(PetState.WALK, Random.nextFloat() * 3.0f + 2.0f)
                }
            }

            PetState.IDLE, PetState.SIT_BLINK -> {
                idleCyclesWithoutSleep++
                val sleepChance = if (onGround) {
                    (0.08f + idleCyclesWithoutSleep * 0.09f).coerceAtMost(0.45f)
                } else {
                    0.15f
                }

                val r = Random.nextFloat()
                when {
                    r < sleepChance -> {
                        idleCyclesWithoutSleep = 0
                        enterState(PetState.SLEEP, Random.nextFloat() * 6.0f + 6.0f)
                    }
                    r < sleepChance + 0.55f -> {
                        if (Random.nextFloat() < 0.45f) {
                            facingRight = !facingRight
                        }
                        enterState(PetState.WALK, Random.nextFloat() * 3.5f + 2.2f)
                    }
                    r < sleepChance + 0.78f -> {
                        val nextIdle = if (state == PetState.IDLE) PetState.SIT_BLINK else PetState.IDLE
                        enterState(nextIdle, Random.nextFloat() * 2.2f + 1.4f)
                    }
                    else -> {
                        if (climbEnabled && !onGround) {
                            enterState(PetState.FALL, 999f)
                        } else {
                            enterState(PetState.IDLE, Random.nextFloat() * 2.0f + 1.5f)
                        }
                    }
                }
            }

            PetState.DRAG, PetState.FALL -> Unit
        }
    }
}
