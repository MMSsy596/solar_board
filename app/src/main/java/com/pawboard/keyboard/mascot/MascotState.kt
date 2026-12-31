package com.pawboard.keyboard.mascot

import com.pawboard.keyboard.config.PawPrintMotion
import com.pawboard.keyboard.config.PawPrintStyle
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

data class PawPrintStamp(
    var active: Boolean = false,
    var x: Float = 0f,
    var y: Float = 0f,
    var vx: Float = 0f,
    var vy: Float = 0f,
    var ageMs: Float = 0f,
    var lifeMs: Float = 1350f,
    var rotationDeg: Float = 0f,
    var spinDegPerSec: Float = 0f,
    var scale: Float = 1f,
    var swayPhase: Float = 0f,
    var style: PawPrintStyle = PawPrintStyle.PAW,
    var motion: PawPrintMotion = PawPrintMotion.FALL_DOWN
)

class PawArmState {
    var active: Boolean = false
    var targetX: Float = 0f
    var targetY: Float = 0f
    var currentX: Float = 0f
    var currentY: Float = 0f
    var holdMs: Float = 0f
    var heldByTouch: Boolean = false
}

/**
 * Pure Kotlin animation & particle state for the mascot (GC-free ring buffer).
 */
class MascotState {
    val leftArm = PawArmState()
    val rightArm = PawArmState()

    var lookTargetX: Float = 0f
    var lookTargetY: Float = 0f
    var lookX: Float = 0f
    var lookY: Float = 0f

    var idleMs: Float = 0f
    var breathPhase: Float = 0f
    var earWiggle: Float = 0f
    var headBounce: Float = 0f
    var blinkTimerMs: Float = 2600f
    var blinkProgress: Float = 0f
    var annoyed: Boolean = false
    var shakePhase: Float = 0f
    var deleteComboCount: Int = 0
    var comboFadeMs: Float = 0f

    // Direct pet interactions (tap, double-tap, head-rub, time-aware greeting)
    var pettingActive: Boolean = false
    var happyMs: Float = 0f
    var petSwayPhase: Float = 0f
    var happyBubbleText: String = ""
    var happyBubbleMs: Float = 0f
    var happyBubbleMaxMs: Float = 2000f
    private var lastRubHeartMs: Float = 0f
    private var rubElapsedMs: Float = 0f
    var lastGreetingTimeMs: Long = 0L

    private var nextArmIsLeft = true
    private var stampCursor = 0
    val stamps: Array<PawPrintStamp> = Array(MAX_STAMPS) { PawPrintStamp() }

    val isHappyMood: Boolean get() = pettingActive || happyMs > 0f

    val hasActiveAnimation: Boolean
        get() = leftArm.active ||
            rightArm.active ||
            leftArm.heldByTouch ||
            rightArm.heldByTouch ||
            annoyed ||
            pettingActive ||
            happyMs > 0f ||
            happyBubbleMs > 0f ||
            headBounce > 0.02f ||
            earWiggle > 0.02f ||
            blinkProgress > 0.01f ||
            comboFadeMs > 0f ||
            stamps.any { it.active }

    fun triggerTap(
        x: Float,
        y: Float,
        mascotAnchorX: Float,
        mascotAnchorY: Float,
        pawPrintStyle: PawPrintStyle,
        pawPrintMotion: PawPrintMotion = PawPrintMotion.FALL_DOWN,
        spawnStamp: Boolean = true,
        isDeleteHold: Boolean = false
    ) {
        idleMs = 0f
        blinkProgress = 0f
        if (!isDeleteHold) {
            headBounce = 1.0f
            earWiggle = if (Random.nextFloat() < 0.35f) 1.0f else earWiggle
        }

        val useLeft = when {
            isDeleteHold -> x < mascotAnchorX - 80f
            x < mascotAnchorX - 45f -> true
            x > mascotAnchorX + 45f -> false
            else -> nextArmIsLeft.also { nextArmIsLeft = !nextArmIsLeft }
        }
        val arm = if (useLeft) leftArm else rightArm
        if (!arm.active) {
            arm.currentX = mascotAnchorX + (if (useLeft) -16f else 16f)
            arm.currentY = mascotAnchorY + 28f
        }
        arm.active = true
        arm.targetX = x
        arm.targetY = y
        arm.holdMs = if (isDeleteHold) 220f else 145f
        arm.heldByTouch = isDeleteHold

        val dx = x - mascotAnchorX
        val dy = y - mascotAnchorY
        val dist = hypot(dx, dy).coerceAtLeast(1f)
        lookTargetX = (dx / dist).coerceIn(-1f, 1f)
        lookTargetY = (dy / dist).coerceIn(-0.4f, 1f)

        if (spawnStamp && pawPrintStyle != PawPrintStyle.NONE) {
            val stamp = stamps[stampCursor]
            stampCursor = (stampCursor + 1) % MAX_STAMPS
            stamp.active = true
            stamp.x = x + Random.nextFloat() * 14f - 7f
            stamp.y = y + Random.nextFloat() * 8f - 4f
            stamp.ageMs = 0f
            stamp.lifeMs = when (pawPrintMotion) {
                PawPrintMotion.FALL_DOWN -> 1250f + Random.nextFloat() * 350f
                PawPrintMotion.FLOAT_UP -> 1350f + Random.nextFloat() * 350f
                PawPrintMotion.BURST -> 950f + Random.nextFloat() * 300f
                PawPrintMotion.STAY_FADE -> 1200f + Random.nextFloat() * 300f
            }
            stamp.rotationDeg = Random.nextFloat() * 44f - 22f
            stamp.swayPhase = Random.nextFloat() * 6.28f
            stamp.scale = 0.88f + Random.nextFloat() * 0.28f
            stamp.style = pawPrintStyle
            stamp.motion = pawPrintMotion

            when (pawPrintMotion) {
                PawPrintMotion.FALL_DOWN -> {
                    stamp.vx = Random.nextFloat() * 34f - 17f
                    stamp.vy = 25f + Random.nextFloat() * 30f
                    stamp.spinDegPerSec = Random.nextFloat() * 80f - 40f
                }
                PawPrintMotion.FLOAT_UP -> {
                    stamp.vx = Random.nextFloat() * 30f - 15f
                    stamp.vy = -(55f + Random.nextFloat() * 40f)
                    stamp.spinDegPerSec = Random.nextFloat() * 40f - 20f
                }
                PawPrintMotion.BURST -> {
                    val angle = Random.nextFloat() * 6.283f
                    val speed = 65f + Random.nextFloat() * 65f
                    stamp.vx = kotlin.math.cos(angle) * speed
                    stamp.vy = kotlin.math.sin(angle) * speed - 45f
                    stamp.spinDegPerSec = Random.nextFloat() * 140f - 70f
                }
                PawPrintMotion.STAY_FADE -> {
                    stamp.vx = 0f
                    stamp.vy = 0f
                    stamp.spinDegPerSec = 0f
                }
            }
        }
    }

    fun setDeleteHold(active: Boolean, comboCount: Int, x: Float, y: Float, anchorX: Float, anchorY: Float) {
        annoyed = active
        if (active) {
            deleteComboCount = comboCount
            comboFadeMs = 1100f
            triggerTap(
                x = x,
                y = y,
                mascotAnchorX = anchorX,
                mascotAnchorY = anchorY,
                pawPrintStyle = PawPrintStyle.NONE,
                spawnStamp = false,
                isDeleteHold = true
            )
        } else {
            leftArm.heldByTouch = false
            rightArm.heldByTouch = false
        }
    }

    fun releaseTouches() {
        leftArm.heldByTouch = false
        rightArm.heldByTouch = false
        annoyed = false
        pettingActive = false
    }

    fun triggerPetTap(anchorX: Float, anchorY: Float, text: String, isDoubleTap: Boolean = false) {
        idleMs = 0f
        annoyed = false
        headBounce = 1.0f
        earWiggle = 1.0f
        happyMs = if (isDoubleTap) 1200f else 650f
        showBubble(text, if (isDoubleTap) 2200f else 1850f)
        val count = if (isDoubleTap) 4 else 2
        repeat(count) { i ->
            spawnFloatingHeart(
                anchorX + (Random.nextFloat() * 44f - 22f),
                anchorY - 18f - i * 6f,
                scale = if (isDoubleTap) 1.0f else 0.85f
            )
        }
    }

    fun triggerPetRub(x: Float, anchorX: Float, anchorY: Float, text: String) {
        idleMs = 0f
        annoyed = false
        if (!pettingActive) {
            pettingActive = true
            rubElapsedMs = 0f
            lastRubHeartMs = -999f
            showBubble(text, 2000f)
        }
        happyMs = 500f
        lookTargetX = ((x - anchorX) / 40f).coerceIn(-0.8f, 0.8f)
        lookTargetY = -0.35f
        if (rubElapsedMs - lastRubHeartMs >= 260f) {
            lastRubHeartMs = rubElapsedMs
            spawnFloatingHeart(anchorX + (Random.nextFloat() * 38f - 19f), anchorY - 22f, scale = 0.88f)
        }
    }

    fun endPetRub() {
        pettingActive = false
    }

    fun triggerGreeting(anchorX: Float, anchorY: Float, text: String, nowMs: Long, minIntervalMs: Long = 180_000L): Boolean {
        if (lastGreetingTimeMs > 0L && nowMs - lastGreetingTimeMs < minIntervalMs) return false
        lastGreetingTimeMs = nowMs
        idleMs = 0f
        headBounce = 0.9f
        earWiggle = 1.0f
        happyMs = 950f
        showBubble(text, 2300f)
        spawnFloatingHeart(anchorX + 18f, anchorY - 24f, scale = 0.78f)
        return true
    }

    private fun showBubble(text: String, durationMs: Float) {
        happyBubbleText = text
        happyBubbleMaxMs = durationMs
        happyBubbleMs = durationMs
    }

    private fun spawnFloatingHeart(x: Float, y: Float, scale: Float) {
        val stamp = stamps[stampCursor]
        stampCursor = (stampCursor + 1) % MAX_STAMPS
        stamp.active = true
        stamp.x = x
        stamp.y = y
        stamp.vx = Random.nextFloat() * 28f - 14f
        stamp.vy = -(48f + Random.nextFloat() * 32f)
        stamp.ageMs = 0f
        stamp.lifeMs = 1150f + Random.nextFloat() * 250f
        stamp.rotationDeg = Random.nextFloat() * 24f - 12f
        stamp.spinDegPerSec = Random.nextFloat() * 30f - 15f
        stamp.swayPhase = Random.nextFloat() * 6.28f
        stamp.scale = scale
        stamp.style = PawPrintStyle.HEART
        stamp.motion = PawPrintMotion.FLOAT_UP
    }

    fun step(dtMs: Float, anchorX: Float, anchorY: Float, idleBlinkEnabled: Boolean) {
        val dt = dtMs.coerceIn(0f, 50f)
        val dtSec = dt / 1000f
        idleMs += dt
        breathPhase += dtSec * 2.8f

        // Smooth decay of happy tap bounce & ear wiggle
        headBounce = (headBounce - dtSec * 5.2f).coerceAtLeast(0f)
        earWiggle = (earWiggle - dtSec * 3.8f).coerceAtLeast(0f)

        val lerpFast = 1f - exp(-dt / 30f)
        val lerpReturn = 1f - exp(-dt / 62f)
        val restY = anchorY + 26f

        stepArm(leftArm, dt, anchorX - 16f, restY, lerpFast, lerpReturn)
        stepArm(rightArm, dt, anchorX + 16f, restY, lerpFast, lerpReturn)

        if (!leftArm.active && !rightArm.active && !annoyed) {
            lookTargetX = 0f
            lookTargetY = 0f
        }
        val eyeLerp = 1f - exp(-dt / 52f)
        lookX += (lookTargetX - lookX) * eyeLerp
        lookY += (lookTargetY - lookY) * eyeLerp

        shakePhase = if (annoyed) shakePhase + dt * 0.05f else 0f
        if (comboFadeMs > 0f) comboFadeMs = (comboFadeMs - dt).coerceAtLeast(0f)
        if (happyMs > 0f) happyMs = (happyMs - dt).coerceAtLeast(0f)
        if (happyBubbleMs > 0f) {
            happyBubbleMs = (happyBubbleMs - dt).coerceAtLeast(0f)
            if (happyBubbleMs == 0f) happyBubbleText = ""
        }
        if (pettingActive) {
            rubElapsedMs += dt
            petSwayPhase += dtSec * 8.5f
        } else {
            petSwayPhase = 0f
        }

        if (isHappyMood && !annoyed) {
            blinkProgress = 1.0f
        } else if (idleBlinkEnabled && !annoyed) {
            blinkTimerMs -= dt
            if (blinkTimerMs <= 0f) {
                blinkTimerMs = 2400f + Random.nextFloat() * 2400f
            }
            val inBlinkWindow = blinkTimerMs > 2240f
            val targetBlink = if (inBlinkWindow) 1f else if (idleMs > 5500f) 0.52f else 0f
            val blinkLerp = 1f - exp(-dt / 40f)
            blinkProgress += (targetBlink - blinkProgress) * blinkLerp
        } else {
            blinkProgress = 0f
        }

        // Update particles with real physics
        for (stamp in stamps) {
            if (!stamp.active) continue
            stamp.ageMs += dt
            if (stamp.ageMs >= stamp.lifeMs) {
                stamp.active = false
                continue
            }
            when (stamp.motion) {
                PawPrintMotion.FALL_DOWN -> {
                    stamp.vy += 240f * dtSec // gentle gravity
                    val sway = sin(stamp.ageMs * 0.008f + stamp.swayPhase) * 26f
                    stamp.x += (stamp.vx + sway) * dtSec
                    stamp.y += stamp.vy * dtSec
                    stamp.rotationDeg += stamp.spinDegPerSec * dtSec
                }
                PawPrintMotion.FLOAT_UP -> {
                    val drift = sin(stamp.ageMs * 0.007f + stamp.swayPhase) * 28f
                    stamp.x += (stamp.vx + drift) * dtSec
                    stamp.y += stamp.vy * dtSec
                    stamp.rotationDeg += stamp.spinDegPerSec * dtSec
                }
                PawPrintMotion.BURST -> {
                    stamp.vy += 320f * dtSec
                    stamp.vx *= (1f - 1.5f * dtSec).coerceAtLeast(0.8f)
                    stamp.x += stamp.vx * dtSec
                    stamp.y += stamp.vy * dtSec
                    stamp.rotationDeg += stamp.spinDegPerSec * dtSec
                }
                PawPrintMotion.STAY_FADE -> Unit
            }
        }
    }

    private fun stepArm(
        arm: PawArmState,
        dt: Float,
        restX: Float,
        restY: Float,
        lerpFast: Float,
        lerpReturn: Float
    ) {
        if (!arm.active) return
        if (arm.heldByTouch) {
            arm.currentX += (arm.targetX - arm.currentX) * lerpFast
            arm.currentY += (arm.targetY - arm.currentY) * lerpFast
            return
        }
        if (arm.holdMs > 0f) {
            arm.holdMs -= dt
            arm.currentX += (arm.targetX - arm.currentX) * lerpFast
            arm.currentY += (arm.targetY - arm.currentY) * lerpFast
        } else {
            arm.currentX += (restX - arm.currentX) * lerpReturn
            arm.currentY += (restY - arm.currentY) * lerpReturn
            if (hypot(arm.currentX - restX, arm.currentY - restY) < 2.2f) {
                arm.active = false
            }
        }
    }

    companion object {
        const val MAX_STAMPS = 32
    }
}
