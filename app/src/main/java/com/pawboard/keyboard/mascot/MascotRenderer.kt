package com.pawboard.keyboard.mascot

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.pawboard.keyboard.config.MascotConfig
import com.pawboard.keyboard.config.MascotPose
import com.pawboard.keyboard.config.MascotSpecies
import com.pawboard.keyboard.config.PawPrintStyle
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class MascotRenderer {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val bubblePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bubbleBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
    }
    private val bubbleTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = android.graphics.Typeface.DEFAULT_BOLD
    }
    private val path = Path()
    private val armPath = Path()
    private val rect = RectF()

    fun drawStamps(
        canvas: Canvas,
        state: MascotState,
        config: MascotConfig,
        density: Float
    ) {
        if (!config.enabled || config.pawPrintStyle == PawPrintStyle.NONE) return
        val baseSize = 11.5f * density * config.pawPrintSizeScale

        for (stamp in state.stamps) {
            if (!stamp.active) continue
            val t = (stamp.ageMs / stamp.lifeMs).coerceIn(0f, 1f)
            val alphaFactor = if (t < 0.12f) t / 0.12f else (1f - t * t)
            val alpha = (alphaFactor * config.pawPrintOpacity * 255f).toInt().coerceIn(0, 255)
            if (alpha <= 2) continue

            val popScale = if (t < 0.12f) 0.6f + 0.55f * (t / 0.12f) else 1.0f - 0.18f * t
            val size = baseSize * stamp.scale * popScale
            paint.color = config.pawPrintColor
            paint.alpha = alpha
            paint.style = Paint.Style.FILL

            canvas.save()
            canvas.translate(stamp.x, stamp.y)
            canvas.rotate(stamp.rotationDeg)
            when (stamp.style) {
                PawPrintStyle.PAW -> drawPawPrint(canvas, size)
                PawPrintStyle.HEART -> drawHeart(canvas, size)
                PawPrintStyle.STAR -> drawStar(canvas, size)
                PawPrintStyle.DOT -> canvas.drawCircle(0f, 0f, size * 0.52f, paint)
                PawPrintStyle.NONE -> Unit
            }
            canvas.restore()
        }
        paint.alpha = 255
    }

    fun drawMascot(
        canvas: Canvas,
        state: MascotState,
        config: MascotConfig,
        anchorX: Float,
        anchorY: Float,
        density: Float,
        customBitmap: Bitmap?
    ) {
        if (!config.enabled) return
        val s = density * config.scale
        val shakeX = if (state.annoyed && config.annoyedOnDeleteHold) sin(state.shakePhase) * 2.4f * s else 0f
        val petSwayX = if (state.pettingActive) sin(state.petSwayPhase) * 2.2f * s else 0f
        val bounceY = -sin(state.headBounce * PI.toFloat()) * 4.2f * s
        val breathY = sin(state.breathPhase) * 1.1f * s
        val cx = anchorX + shakeX + petSwayX
        val cy = anchorY - 12f * s + bounceY + breathY
        val pose = config.pose

        val isChibi = config.species == MascotSpecies.NANBAO || config.species == MascotSpecies.KINH_DEN
        val isSolar = config.species == MascotSpecies.SOLAR
        val isLightBody = if (isChibi || isSolar) false else isLightColor(config.bodyColor)
        val contourColor = 0x2E000000
        val leftExtended = state.leftArm.active && config.elasticPawEnabled
        val rightExtended = state.rightArm.active && config.elasticPawEnabled
        val earTilt = sin(state.earWiggle * PI.toFloat()) * 4f
        val tailSwing = sin(state.breathPhase * 1.15f) * 5.5f * s

        val armBodyColor = when {
            isChibi -> CHIBI_SKIN
            isSolar -> SOLAR_GOLD
            else -> config.bodyColor
        }
        val armPadColor = when {
            isChibi -> CHIBI_BLUSH
            isSolar -> SOLAR_ORANGE
            else -> config.innerEarColor
        }
        val torsoColor = when {
            isChibi -> CHIBI_SHIRT
            isSolar -> SOLAR_GOLD
            else -> config.bodyColor
        }
        val legColor = when (config.species) {
            MascotSpecies.NANBAO -> NANBAO_PANTS
            MascotSpecies.KINH_DEN -> KINH_SHIRT
            MascotSpecies.SOLAR -> SOLAR_ORANGE
            else -> config.bodyColor
        }
        val sleeveColor = if (isChibi) CHIBI_SHIRT else 0
        val bracelet = config.species == MascotSpecies.NANBAO

        var angerX = cx + 22f * s
        var angerY = cy - 23.5f * s

        when (pose) {
            MascotPose.STANDING -> {
                angerY = cy - 28f * s
                if (config.species == MascotSpecies.NANBAO) {
                    drawNanBaoBackHair(canvas, cx, cy - 8f * s, s, wide = false)
                }
                if (!isChibi && !isSolar) {
                    drawCuteTail(canvas, cx + 12f * s, cy + 12f * s, cx + 27f * s, cy + 3f * s + tailSwing, cx + 24f * s, cy - 11f * s, config.bodyColor, isLightBody, contourColor, s)
                }
                // Two cute legs standing on toolbar edge (slender proportions for human chibis!)
                paint.style = Paint.Style.FILL
                paint.color = legColor
                val legOffset = if (isChibi) 4.8f * s else 7.2f * s
                val legHalfW = if (isChibi) 3.4f * s else 5.2f * s
                val legTop = if (isChibi) cy + 11f * s else cy + 12f * s
                for (dir in LR_DIRS) {
                    rect.set(cx + dir * legOffset - legHalfW, legTop, cx + dir * legOffset + legHalfW, cy + 28.5f * s)
                    canvas.drawRoundRect(rect, if (isChibi) 3.2f * s else 4.5f * s, if (isChibi) 3.2f * s else 4.5f * s, paint)
                    if (config.species == MascotSpecies.NANBAO) {
                        strokePaint.color = 0x55484C54
                        strokePaint.strokeWidth = 0.7f * s
                        canvas.drawLine(cx + dir * legOffset, legTop + 1f * s, cx + dir * legOffset, cy + 26.5f * s, strokePaint)
                        canvas.drawLine(rect.left + 0.8f * s, cy + 19f * s, rect.right - 0.8f * s, cy + 19f * s, strokePaint)
                    } else if (isLightBody) {
                        strokePaint.color = contourColor
                        strokePaint.strokeWidth = 1.0f * s
                        canvas.drawRoundRect(rect, 5f * s, 5f * s, strokePaint)
                    }
                    paint.color = if (isChibi) 0xFF1A1B20.toInt() else legColor
                    val shoeW = if (isChibi) 4.2f * s else 6.0f * s
                    rect.set(cx + dir * legOffset - shoeW, cy + 24.5f * s, cx + dir * legOffset + shoeW, cy + 30.0f * s)
                    canvas.drawOval(rect, paint)
                    paint.color = legColor
                }
                val shX = if (isChibi) 8.6f * s else 12.5f * s
                val armW = when {
                    isChibi -> 4.6f * s
                    isSolar -> 7.4f * s
                    else -> 8.8f * s
                }
                drawCurvedPawArm(canvas, cx - shX, cy + 1.5f * s, if (leftExtended) state.leftArm.currentX else cx - (if (isChibi) 13.5f else 19f) * s, if (leftExtended) state.leftArm.currentY else cy + 15.5f * s, armW, armBodyColor, armPadColor, isLightBody || isChibi || isSolar, leftExtended, true, s, isChibi || isSolar, sleeveColor, bracelet)
                drawCurvedPawArm(canvas, cx + shX, cy + 1.5f * s, if (rightExtended) state.rightArm.currentX else cx + (if (isChibi) 13.5f else 19f) * s, if (rightExtended) state.rightArm.currentY else cy + 15.5f * s, armW, armBodyColor, armPadColor, isLightBody || isChibi || isSolar, rightExtended, false, s, isChibi || isSolar, sleeveColor, bracelet)
                paint.style = Paint.Style.FILL
                paint.color = torsoColor
                val tHalfW = if (isChibi) 9.8f * s else 15.5f * s
                val tTop = if (isChibi) cy - 3.0f * s else cy - 5f * s
                val tBot = if (isChibi) cy + 16.5f * s else cy + 19.5f * s
                rect.set(cx - tHalfW, tTop, cx + tHalfW, tBot)
                canvas.drawRoundRect(rect, if (isChibi) 6.5f * s else 12.5f * s, if (isChibi) 6.5f * s else 12.5f * s, paint)
                if (isLightBody) {
                    strokePaint.color = contourColor
                    strokePaint.strokeWidth = 1.1f * s
                    canvas.drawRoundRect(rect, 13.5f * s, 13.5f * s, strokePaint)
                }
                if (isChibi) {
                    drawChibiNeck(canvas, cx, tTop, s)
                    drawChibiOutfitDetails(canvas, cx, (tTop + tBot) * 0.5f, tHalfW, (tBot - tTop) * 0.5f, s, config.species)
                } else {
                    paint.color = config.innerEarColor
                    paint.alpha = 88
                    rect.set(cx - 8.5f * s, cy + 2.5f * s, cx + 8.5f * s, cy + 16.5f * s)
                    canvas.drawOval(rect, paint)
                    paint.alpha = 255
                }
                drawHeadSlot(canvas, cx, if (isChibi) cy - 13.5f * s else cy - 11f * s, earTilt, s, config, state, isLightBody, contourColor, customBitmap)
            }

            MascotPose.LYING -> {
                val baseY = cy + 6f * s
                angerX = cx + 14f * s
                angerY = baseY - 23f * s
                if (config.species == MascotSpecies.NANBAO) {
                    drawNanBaoBackHair(canvas, cx - 8f * s, baseY - 4f * s, s * 0.94f, wide = true)
                }
                if (!isChibi && !isSolar) {
                    drawCuteTail(canvas, cx + 22f * s, baseY + 6f * s, cx + 36f * s, baseY + 2f * s + tailSwing * 0.7f, cx + 33f * s, baseY - 7f * s, config.bodyColor, isLightBody, contourColor, s)
                }
                paint.style = Paint.Style.FILL
                paint.color = if (isChibi) legColor else torsoColor
                val bodyTop = if (isChibi) baseY + 1.5f * s else baseY - 3f * s
                val bodyRight = if (isChibi) cx + 23f * s else cx + 27f * s
                rect.set(cx - 19f * s, bodyTop, bodyRight, baseY + 13.5f * s)
                canvas.drawRoundRect(rect, if (isChibi) 6.5f * s else 11f * s, if (isChibi) 6.5f * s else 11f * s, paint)
                if (isChibi) {
                    paint.color = torsoColor
                    rect.set(cx - 19f * s, bodyTop, cx + 4f * s, baseY + 13.5f * s)
                    canvas.drawRoundRect(rect, 6.5f * s, 6.5f * s, paint)
                    drawChibiOutfitDetails(canvas, cx - 7.5f * s, (bodyTop + baseY + 13.5f * s) * 0.5f, 9.5f * s, 5.5f * s, s, config.species)
                } else if (isLightBody) {
                    strokePaint.color = contourColor
                    strokePaint.strokeWidth = 1.1f * s
                    canvas.drawRoundRect(rect, 11f * s, 11f * s, strokePaint)
                }
                val armW = when {
                    isChibi -> 4.6f * s
                    isSolar -> 7.4f * s
                    else -> 9.2f * s
                }
                drawCurvedPawArm(canvas, cx - 12f * s, baseY + 8.5f * s, if (leftExtended) state.leftArm.currentX else cx - 18.5f * s, if (leftExtended) state.leftArm.currentY else baseY + 15f * s, armW, armBodyColor, armPadColor, isLightBody || isChibi || isSolar, leftExtended, true, s, isChibi || isSolar, sleeveColor, bracelet)
                drawCurvedPawArm(canvas, cx + 0f * s, baseY + 8.5f * s, if (rightExtended) state.rightArm.currentX else cx + 4.5f * s, if (rightExtended) state.rightArm.currentY else baseY + 15f * s, armW, armBodyColor, armPadColor, isLightBody || isChibi || isSolar, rightExtended, false, s, isChibi || isSolar, sleeveColor, bracelet)
                drawHeadSlot(canvas, cx - 8f * s, if (isChibi) baseY - 8.5f * s else baseY - 6f * s, earTilt, s, config, state, isLightBody, contourColor, customBitmap)
            }

            MascotPose.CURLED -> {
                val baseY = cy + 6.5f * s
                angerX = cx + 18f * s
                angerY = baseY - 20f * s
                if (config.species == MascotSpecies.NANBAO) {
                    drawNanBaoBackHair(canvas, cx - 3f * s, baseY - 2f * s, s * 0.94f, wide = true)
                }
                paint.style = Paint.Style.FILL
                paint.color = if (isChibi) legColor else torsoColor
                val ovalL = if (isChibi) cx - 16f * s else cx - 23f * s
                val ovalR = if (isChibi) cx + 18f * s else cx + 25f * s
                val ovalT = if (isChibi) baseY - 3f * s else baseY - 7f * s
                rect.set(ovalL, ovalT, ovalR, baseY + 14.5f * s)
                canvas.drawOval(rect, paint)
                if (isChibi) {
                    paint.color = torsoColor
                    rect.set(cx - 13f * s, ovalT, cx + 13f * s, baseY + 10.5f * s)
                    canvas.drawOval(rect, paint)
                    drawChibiOutfitDetails(canvas, cx, baseY + 4f * s, 9.5f * s, 5.5f * s, s, config.species)
                } else {
                    if (isLightBody) {
                        strokePaint.color = contourColor
                        strokePaint.strokeWidth = 1.1f * s
                        canvas.drawOval(rect, strokePaint)
                    }
                    drawCuteTail(canvas, cx + 21f * s, baseY + 5f * s, cx + 16f * s, baseY + 17f * s, cx - 6f * s, baseY + 14.5f * s, config.bodyColor, isLightBody, contourColor, s)
                }
                val armW = when {
                    isChibi -> 4.6f * s
                    isSolar -> 7.4f * s
                    else -> 9.5f * s
                }
                if (leftExtended) {
                    drawCurvedPawArm(canvas, cx - 9f * s, baseY + 5.5f * s, state.leftArm.currentX, state.leftArm.currentY, armW, armBodyColor, armPadColor, isLightBody || isChibi || isSolar, true, true, s, isChibi || isSolar, sleeveColor, bracelet)
                }
                if (rightExtended) {
                    drawCurvedPawArm(canvas, cx + 9f * s, baseY + 5.5f * s, state.rightArm.currentX, state.rightArm.currentY, armW, armBodyColor, armPadColor, isLightBody || isChibi || isSolar, true, false, s, isChibi || isSolar, sleeveColor, bracelet)
                }
                drawHeadSlot(canvas, cx - 3f * s, if (isChibi) baseY - 7.5f * s else baseY - 3.5f * s, earTilt * 0.6f, s * 0.96f, config, state, isLightBody, contourColor, customBitmap)
            }

            MascotPose.PEEKING -> {
                val peekY = cy + 3f * s
                angerY = peekY - 20f * s
                if (config.species == MascotSpecies.NANBAO) {
                    drawNanBaoBackHair(canvas, cx, peekY - 2f * s, s * 0.94f, wide = false)
                }
                drawHeadSlot(canvas, cx, peekY - 3f * s, earTilt, s, config, state, isLightBody, contourColor, customBitmap)
                val armW = when {
                    isChibi -> 4.8f * s
                    isSolar -> 7.6f * s
                    else -> 10.2f * s
                }
                val gripX = if (isChibi) 10f * s else 12f * s
                drawCurvedPawArm(canvas, cx - gripX, peekY + 10f * s, if (leftExtended) state.leftArm.currentX else cx - gripX, if (leftExtended) state.leftArm.currentY else peekY + 13f * s, armW, armBodyColor, armPadColor, isLightBody || isChibi || isSolar, leftExtended, true, s, isChibi || isSolar, 0, bracelet)
                drawCurvedPawArm(canvas, cx + gripX, peekY + 10f * s, if (rightExtended) state.rightArm.currentX else cx + gripX, if (rightExtended) state.rightArm.currentY else peekY + 13f * s, armW, armBodyColor, armPadColor, isLightBody || isChibi || isSolar, rightExtended, false, s, isChibi || isSolar, 0, bracelet)
            }

            MascotPose.STRETCH -> {
                val baseY = cy + 5f * s
                angerX = cx + 11f * s
                angerY = baseY - 19f * s
                if (config.species == MascotSpecies.NANBAO) {
                    drawNanBaoBackHair(canvas, cx - 10f * s, baseY - 2f * s, s * 0.92f, wide = true)
                }
                if (!isChibi && !isSolar) {
                    drawCuteTail(canvas, cx + 22f * s, baseY - 5f * s, cx + 31f * s, baseY - 22f * s + tailSwing * 0.5f, cx + 22f * s, baseY - 29f * s, config.bodyColor, isLightBody, contourColor, s)
                }
                paint.style = Paint.Style.FILL
                paint.color = torsoColor
                path.reset()
                if (isChibi) {
                    path.moveTo(cx - 16f * s, baseY + 11f * s)
                    path.cubicTo(cx - 10f * s, baseY + 3f * s, cx + 6f * s, baseY - 6f * s, cx + 18f * s, baseY - 2f * s)
                    path.cubicTo(cx + 23f * s, baseY + 1f * s, cx + 21f * s, baseY + 12f * s, cx + 14f * s, baseY + 13f * s)
                    path.lineTo(cx - 16f * s, baseY + 13f * s)
                } else {
                    path.moveTo(cx - 19f * s, baseY + 12f * s)
                    path.cubicTo(cx - 12f * s, baseY + 1f * s, cx + 8f * s, baseY - 14f * s, cx + 23f * s, baseY - 7f * s)
                    path.cubicTo(cx + 30f * s, baseY - 2f * s, cx + 28f * s, baseY + 13f * s, cx + 18f * s, baseY + 15f * s)
                    path.lineTo(cx - 19f * s, baseY + 15f * s)
                }
                path.close()
                canvas.drawPath(path, paint)
                if (isLightBody) {
                    strokePaint.color = contourColor
                    strokePaint.strokeWidth = 1.1f * s
                    canvas.drawPath(path, strokePaint)
                }
                paint.color = legColor
                rect.set(cx + (if (isChibi) 13f else 17f) * s, baseY + 6f * s, cx + (if (isChibi) 20f else 26f) * s, baseY + 20f * s)
                canvas.drawRoundRect(rect, 3.6f * s, 3.6f * s, paint)
                val armW = when {
                    isChibi -> 4.5f * s
                    isSolar -> 7.2f * s
                    else -> 9.0f * s
                }
                drawCurvedPawArm(canvas, cx - 11f * s, baseY + 9f * s, if (leftExtended) state.leftArm.currentX else cx - 25f * s, if (leftExtended) state.leftArm.currentY else baseY + 16f * s, armW, armBodyColor, armPadColor, isLightBody || isChibi || isSolar, leftExtended, true, s, isChibi || isSolar, sleeveColor, bracelet)
                drawCurvedPawArm(canvas, cx - 4f * s, baseY + 10.5f * s, if (rightExtended) state.rightArm.currentX else cx - 11f * s, if (rightExtended) state.rightArm.currentY else baseY + 17f * s, armW, armBodyColor, armPadColor, isLightBody || isChibi || isSolar, rightExtended, false, s, isChibi || isSolar, sleeveColor, bracelet)
                drawHeadSlot(canvas, cx - 10f * s, if (isChibi) baseY - 6f * s else baseY - 2f * s, earTilt, s * 0.96f, config, state, isLightBody, contourColor, customBitmap)
            }

            MascotPose.SITTING -> {
                if (config.species == MascotSpecies.NANBAO) {
                    drawNanBaoBackHair(canvas, cx, cy - 5f * s, s, wide = false)
                }
                val shX = if (isChibi) 8.8f * s else 10.5f * s
                val armW = when {
                    isChibi -> 4.8f * s
                    isSolar -> 7.6f * s
                    else -> 10.5f * s
                }
                val restDrop = if (isChibi) cy + 25f * s else cy + 29f * s
                val restSpread = if (isChibi) 8.5f * s else 10.0f * s
                drawCurvedPawArm(
                    canvas = canvas,
                    shoulderX = cx - shX,
                    shoulderY = cy + 5.5f * s,
                    tipX = if (leftExtended) state.leftArm.currentX else cx - restSpread,
                    tipY = if (leftExtended) state.leftArm.currentY else restDrop,
                    width = armW,
                    bodyColor = armBodyColor,
                    padColor = armPadColor,
                    isLightBody = isLightBody || isChibi || isSolar,
                    extended = leftExtended,
                    isLeft = true,
                    s = s,
                    isHumanHand = isChibi || isSolar,
                    sleeveColor = sleeveColor,
                    silverBracelet = bracelet
                )
                drawCurvedPawArm(
                    canvas = canvas,
                    shoulderX = cx + shX,
                    shoulderY = cy + 5.5f * s,
                    tipX = if (rightExtended) state.rightArm.currentX else cx + restSpread,
                    tipY = if (rightExtended) state.rightArm.currentY else restDrop,
                    width = armW,
                    bodyColor = armBodyColor,
                    padColor = armPadColor,
                    isLightBody = isLightBody || isChibi || isSolar,
                    extended = rightExtended,
                    isLeft = false,
                    s = s,
                    isHumanHand = isChibi || isSolar,
                    sleeveColor = sleeveColor,
                    silverBracelet = bracelet
                )
                paint.style = Paint.Style.FILL
                paint.color = torsoColor
                paint.alpha = 255
                val tHalfW = if (isChibi) 10.5f * s else 19.5f * s
                val tTop = if (isChibi) cy + 1f * s else cy - 1f * s
                val tBot = if (isChibi) cy + 19f * s else cy + 20f * s
                rect.set(cx - tHalfW, tTop, cx + tHalfW, tBot)
                canvas.drawRoundRect(rect, if (isChibi) 7.0f * s else 13f * s, if (isChibi) 7.0f * s else 13f * s, paint)
                if (isChibi) {
                    drawChibiNeck(canvas, cx, tTop, s)
                    drawChibiOutfitDetails(canvas, cx, (tTop + tBot) * 0.5f, tHalfW, (tBot - tTop) * 0.5f, s, config.species)
                } else if (isLightBody) {
                    strokePaint.color = contourColor
                    strokePaint.strokeWidth = 1.1f * s
                    canvas.drawRoundRect(rect, 13f * s, 13f * s, strokePaint)
                }
                drawHeadSlot(canvas, cx, if (isChibi) cy - 10.5f * s else cy - 6.5f * s, earTilt, s, config, state, isLightBody, contourColor, customBitmap)
            }
        }

        // Cute anger vein mark (💢) during rapid Backspace hold
        if (state.annoyed && config.annoyedOnDeleteHold) {
            drawAngerMark(canvas, angerX, angerY, 5.5f * s, state.shakePhase)
        }
    }

    fun drawGreetingBubble(
        canvas: Canvas,
        state: MascotState,
        config: MascotConfig,
        anchorX: Float,
        anchorY: Float,
        canvasWidth: Float,
        accentColor: Int,
        density: Float
    ) {
        if (!config.enabled || state.happyBubbleMs <= 0f || state.happyBubbleText.isEmpty()) return
        val maxMs = state.happyBubbleMaxMs.coerceAtLeast(1f)
        val remain = state.happyBubbleMs
        val elapsed = maxMs - remain
        val alphaFactor = when {
            elapsed < 160f -> elapsed / 160f
            remain < 360f -> remain / 360f
            else -> 1f
        }.coerceIn(0f, 1f)
        val alpha = (alphaFactor * 255f).toInt().coerceIn(0, 255)
        if (alpha <= 4) return

        val text = state.happyBubbleText
        bubbleTextPaint.textSize = 11.5f * density
        val padH = 9f * density
        val bw = bubbleTextPaint.measureText(text) + padH * 2f
        val bh = 22f * density
        val s = density * config.scale
        val gap = 25f * s
        val preferLeft = anchorX > canvasWidth * 0.38f
        val left = (if (preferLeft) anchorX - gap - bw else anchorX + gap)
            .coerceIn(6f * density, (canvasWidth - bw - 6f * density).coerceAtLeast(6f * density))
        val top = (anchorY - 34f * s - (1f - alphaFactor) * 4f * density).coerceAtLeast(2f * density)

        rect.set(left, top, left + bw, top + bh)
        bubblePaint.color = Color.WHITE
        bubblePaint.alpha = (alpha * 0.96f).toInt()
        canvas.drawRoundRect(rect, bh * 0.5f, bh * 0.5f, bubblePaint)

        bubbleBorderPaint.color = accentColor
        bubbleBorderPaint.strokeWidth = 1.3f * density
        bubbleBorderPaint.alpha = (alpha * 0.72f).toInt()
        canvas.drawRoundRect(rect, bh * 0.5f, bh * 0.5f, bubbleBorderPaint)

        bubbleTextPaint.color = 0xFF2B2F38.toInt()
        bubbleTextPaint.alpha = alpha
        val base = rect.centerY() - (bubbleTextPaint.descent() + bubbleTextPaint.ascent()) * 0.5f
        canvas.drawText(text, rect.centerX(), base, bubbleTextPaint)
        bubblePaint.alpha = 255
        bubbleBorderPaint.alpha = 255
        bubbleTextPaint.alpha = 255
    }

    private fun drawHeadSlot(
        canvas: Canvas,
        cx: Float,
        headY: Float,
        earTilt: Float,
        s: Float,
        config: MascotConfig,
        state: MascotState,
        isLightBody: Boolean,
        contourColor: Int,
        customBitmap: Bitmap?
    ) {
        if (config.species == MascotSpecies.CUSTOM_IMAGE && customBitmap != null && !customBitmap.isRecycled) {
            val headSize = 46f * s
            rect.set(cx - headSize * 0.5f, headY - headSize * 0.6f, cx + headSize * 0.5f, headY + headSize * 0.4f)
            canvas.drawBitmap(customBitmap, null, rect, paint)
            return
        }
        canvas.save()
        if (earTilt != 0f) {
            canvas.rotate(earTilt * 0.45f, cx, headY + 12f * s)
        }
        when (config.species) {
            MascotSpecies.NANBAO -> drawNanBaoHead(canvas, cx, headY, s, config, state)
            MascotSpecies.KINH_DEN -> drawKinhDenHead(canvas, cx, headY, s, config, state)
            MascotSpecies.SOLAR -> drawSolarHead(canvas, cx, headY, s, config, state)
            else -> {
                drawSpeciesEarsAndHead(canvas, cx, headY, s, config, isLightBody, contourColor)
                drawDetailedFace(canvas, cx, headY, s, config, state, isLightBody)
            }
        }
        canvas.restore()
    }

    private fun drawChibiNeck(canvas: Canvas, cx: Float, shirtTop: Float, s: Float) {
        paint.style = Paint.Style.FILL
        paint.color = CHIBI_SKIN
        rect.set(cx - 3.2f * s, shirtTop - 4.5f * s, cx + 3.2f * s, shirtTop + 2.5f * s)
        canvas.drawRoundRect(rect, 2f * s, 2f * s, paint)
    }

    private fun drawChibiHumanFace(canvas: Canvas, cx: Float, cy: Float, halfW: Float, s: Float, outlineColor: Int) {
        // Slim rounded anime-chibi face with gentle soft chin (never a wide animal pancake!)
        path.reset()
        path.moveTo(cx - halfW, cy - 2f * s)
        path.cubicTo(cx - halfW, cy - 12.5f * s, cx - halfW * 0.55f, cy - 15.0f * s, cx, cy - 15.0f * s)
        path.cubicTo(cx + halfW * 0.55f, cy - 15.0f * s, cx + halfW, cy - 12.5f * s, cx + halfW, cy - 2f * s)
        path.cubicTo(cx + halfW, cy + 9.0f * s, cx + halfW * 0.45f, cy + 14.5f * s, cx, cy + 15.2f * s)
        path.cubicTo(cx - halfW * 0.45f, cy + 14.5f * s, cx - halfW, cy + 9.0f * s, cx - halfW, cy - 2f * s)
        path.close()
        paint.style = Paint.Style.FILL
        paint.color = CHIBI_SKIN
        canvas.drawPath(path, paint)
        strokePaint.color = outlineColor
        strokePaint.strokeWidth = 0.9f * s
        canvas.drawPath(path, strokePaint)
    }

    private fun drawNanBaoBackHair(canvas: Canvas, cx: Float, cy: Float, s: Float, wide: Boolean) {
        // Tapered silky long brown hair flowing gracefully behind slim shoulders
        val hw = if (wide) 19.5f * s else 17.8f * s
        path.reset()
        path.moveTo(cx - hw * 0.88f, cy - 14f * s)
        path.cubicTo(cx - hw * 1.05f, cy + 4f * s, cx - hw * 1.08f, cy + 20f * s, cx - hw * 0.72f, cy + 27f * s)
        path.quadTo(cx, cy + 30f * s, cx + hw * 0.72f, cy + 27f * s)
        path.cubicTo(cx + hw * 1.08f, cy + 20f * s, cx + hw * 1.05f, cy + 4f * s, cx + hw * 0.88f, cy - 14f * s)
        path.close()
        paint.style = Paint.Style.FILL
        paint.color = NANBAO_HAIR_DARK
        canvas.drawPath(path, paint)
        paint.color = NANBAO_HAIR
        rect.set(cx - hw + 1.5f * s, cy - 15f * s, cx + hw - 1.5f * s, cy + 23f * s)
        canvas.drawRoundRect(rect, 12f * s, 12f * s, paint)
    }

    private fun drawChibiOutfitDetails(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        halfW: Float,
        halfH: Float,
        s: Float,
        species: MascotSpecies
    ) {
        if (species == MascotSpecies.NANBAO) {
            // Subtle white graphic print dots on black tee
            paint.style = Paint.Style.FILL
            paint.color = 0x99ECEFF4.toInt()
            canvas.drawCircle(cx - 4f * s, cy + 1f * s, 1.0f * s, paint)
            canvas.drawCircle(cx + 2f * s, cy + 3f * s, 1.1f * s, paint)
            canvas.drawCircle(cx - 1f * s, cy - 1.5f * s, 0.8f * s, paint)
            // Silver V-wing necklace
            strokePaint.color = CHIBI_SILVER
            strokePaint.strokeWidth = 1.35f * s
            canvas.drawLine(cx - 5f * s, cy - halfH + 1f * s, cx, cy - halfH + 6.5f * s, strokePaint)
            canvas.drawLine(cx + 5f * s, cy - halfH + 1f * s, cx, cy - halfH + 6.5f * s, strokePaint)
            // Crossbody beige bag strap + mini purse
            strokePaint.color = NANBAO_BAG_STRAP
            strokePaint.strokeWidth = 2.0f * s
            canvas.drawLine(cx - 8f * s, cy - halfH + 1.5f * s, cx + halfW * 0.72f, cy + halfH * 0.5f, strokePaint)
            paint.color = NANBAO_BAG
            rect.set(cx + halfW * 0.42f, cy + halfH * 0.1f, cx + halfW * 0.98f, cy + halfH * 0.88f)
            canvas.drawRoundRect(rect, 3.2f * s, 3.2f * s, paint)
            strokePaint.color = 0xFFBA9268.toInt()
            strokePaint.strokeWidth = 0.8f * s
            canvas.drawRoundRect(rect, 3.2f * s, 3.2f * s, strokePaint)
        } else {
            // Kính Đen: crisp white undershirt V-collar + signature tiny white bottom hem triangle
            paint.style = Paint.Style.FILL
            path.reset()
            path.moveTo(cx - 4.5f * s, cy - halfH)
            path.lineTo(cx + 4.5f * s, cy - halfH)
            path.lineTo(cx, cy - halfH + 6.2f * s)
            path.close()
            paint.color = 0xFFF2F4F8.toInt()
            canvas.drawPath(path, paint)

            path.reset()
            path.moveTo(cx - 2.6f * s, cy + halfH)
            path.lineTo(cx + 2.6f * s, cy + halfH)
            path.lineTo(cx, cy + halfH - 5.2f * s)
            path.close()
            canvas.drawPath(path, paint)
        }
    }

    private fun drawNanBaoHead(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        s: Float,
        config: MascotConfig,
        state: MascotState
    ) {
        val lookX = if (config.eyeTrackingEnabled) state.lookX * 1.5f * s else 0f
        val lookY = if (config.eyeTrackingEnabled) state.lookY * 1.2f * s else 0f

        drawChibiHumanFace(canvas, cx, cy, 14.5f * s, s, 0x2A6E3F24)

        // Sleek tapered side locks framing soft jawline
        paint.style = Paint.Style.FILL
        paint.color = NANBAO_HAIR
        for (dir in LR_DIRS) {
            path.reset()
            path.moveTo(cx + dir * 13.5f * s, cy - 11f * s)
            path.lineTo(cx + dir * 17.5f * s, cy - 8f * s)
            path.quadTo(cx + dir * 18.2f * s, cy + 6f * s, cx + dir * 13.0f * s, cy + 16.5f * s)
            path.quadTo(cx + dir * 11.2f * s, cy + 8f * s, cx + dir * 13.5f * s, cy - 11f * s)
            path.close()
            canvas.drawPath(path, paint)
        }

        // Expressive tall-cute anime dark brown eyes with delicate upper lash curve!
        val ey = cy + 1.2f * s
        val exOff = 6.2f * s
        val erW = 3.5f * s
        val erH = 4.1f * s
        if (state.annoyed && config.annoyedOnDeleteHold) {
            strokePaint.color = 0xFF3E2414.toInt()
            strokePaint.strokeWidth = 1.8f * s
            canvas.drawLine(cx - exOff - 3.2f * s, ey - 2.2f * s, cx - exOff + 2.6f * s, ey + 1.1f * s, strokePaint)
            canvas.drawLine(cx + exOff + 3.2f * s, ey - 2.2f * s, cx + exOff - 2.6f * s, ey + 1.1f * s, strokePaint)
            paint.color = 0xFF3E2414.toInt()
            canvas.drawCircle(cx - exOff, ey + 2.2f * s, 1.5f * s, paint)
            canvas.drawCircle(cx + exOff, ey + 2.2f * s, 1.5f * s, paint)
        } else if (state.blinkProgress > 0.68f) {
            strokePaint.color = 0xFF3E2414.toInt()
            strokePaint.strokeWidth = 1.6f * s
            rect.set(cx - exOff - 3.4f * s, ey - 1.8f * s, cx - exOff + 3.4f * s, ey + 2.6f * s)
            canvas.drawArc(rect, 190f, 160f, false, strokePaint)
            rect.set(cx + exOff - 3.4f * s, ey - 1.8f * s, cx + exOff + 3.4f * s, ey + 2.6f * s)
            canvas.drawArc(rect, 190f, 160f, false, strokePaint)
        } else {
            val scaleY = (1f - state.blinkProgress * 0.65f).coerceIn(0.32f, 1f)
            for (dir in LR_DIRS) {
                val ex = cx + dir * exOff
                paint.color = Color.WHITE
                rect.set(ex - erW, ey - erH * scaleY, ex + erW, ey + erH * scaleY)
                canvas.drawOval(rect, paint)
                val px = ex + lookX * 0.8f
                val py = ey + lookY * 0.65f * scaleY
                paint.color = 0xFF422718.toInt()
                rect.set(px - erW * 0.78f, py - erH * 0.78f * scaleY, px + erW * 0.78f, py + erH * 0.78f * scaleY)
                canvas.drawOval(rect, paint)
                // Delicate upper lash arc
                strokePaint.color = 0xFF2D190E.toInt()
                strokePaint.strokeWidth = 1.4f * s
                rect.set(ex - erW - 0.5f * s, ey - erH * scaleY - 0.4f * s, ex + erW + 0.5f * s, ey + erH * 0.35f * scaleY)
                canvas.drawArc(rect, 195f, 150f, false, strokePaint)
                paint.color = Color.WHITE
                canvas.drawCircle(px - 1.0f * s, py - 1.3f * s, 1.15f * s, paint)
                canvas.drawCircle(px + 1.1f * s, py + 1.0f * s, 0.55f * s, paint)
            }
        }

        // Delicate rosy cheeks
        paint.color = if (config.showCheeks) config.cheekColor else CHIBI_BLUSH
        paint.alpha = if (state.isHappyMood) 165 else if (config.showCheeks) 140 else 95
        rect.set(cx - 11.2f * s, cy + 5.2f * s, cx - 6.8f * s, cy + 7.8f * s)
        canvas.drawOval(rect, paint)
        rect.set(cx + 6.8f * s, cy + 5.2f * s, cx + 11.2f * s, cy + 7.8f * s)
        canvas.drawOval(rect, paint)
        paint.alpha = 255

        // Tiny sweet smile
        strokePaint.color = 0xFF945040.toInt()
        strokePaint.strokeWidth = 1.1f * s
        if (state.annoyed && config.annoyedOnDeleteHold) {
            rect.set(cx - 2.6f * s, cy + 8.5f * s, cx + 2.6f * s, cy + 11.6f * s)
            canvas.drawArc(rect, 195f, 150f, false, strokePaint)
        } else {
            rect.set(cx - 2.8f * s, cy + 6.8f * s, cx + 2.8f * s, cy + 10.2f * s)
            canvas.drawArc(rect, 18f, 144f, false, strokePaint)
        }

        // Sleek rounded crown + delicate wispy bangs
        paint.style = Paint.Style.FILL
        paint.color = NANBAO_HAIR
        rect.set(cx - 17.5f * s, cy - 18.8f * s, cx + 17.5f * s, cy + 1f * s)
        canvas.drawArc(rect, 180f, 180f, true, paint)
        path.reset()
        path.moveTo(cx - 15.8f * s, cy - 6.5f * s)
        path.lineTo(cx - 9.8f * s, cy - 1.8f * s)
        path.lineTo(cx - 4.8f * s, cy - 6.2f * s)
        path.lineTo(cx, cy - 1.4f * s)
        path.lineTo(cx + 4.8f * s, cy - 6.2f * s)
        path.lineTo(cx + 9.8f * s, cy - 1.8f * s)
        path.lineTo(cx + 15.8f * s, cy - 6.5f * s)
        path.lineTo(cx + 16.5f * s, cy - 13.5f * s)
        path.lineTo(cx - 16.5f * s, cy - 13.5f * s)
        path.close()
        canvas.drawPath(path, paint)

        strokePaint.color = NANBAO_HAIR_SHINE
        strokePaint.strokeWidth = 1.6f * s
        rect.set(cx - 10f * s, cy - 14.5f * s, cx + 10f * s, cy - 8.2f * s)
        canvas.drawArc(rect, 200f, 140f, false, strokePaint)
    }

    private fun drawKinhDenHead(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        s: Float,
        config: MascotConfig,
        state: MascotState
    ) {
        val lookX = if (config.eyeTrackingEnabled) state.lookX * 1.4f * s else 0f
        val lookY = if (config.eyeTrackingEnabled) state.lookY * 1.1f * s else 0f

        drawChibiHumanFace(canvas, cx, cy, 14.0f * s, s, 0x2A4A3A30)

        // Small neat ears
        paint.style = Paint.Style.FILL
        paint.color = CHIBI_SKIN
        canvas.drawCircle(cx - 14.2f * s, cy + 1.5f * s, 2.8f * s, paint)
        canvas.drawCircle(cx + 14.2f * s, cy + 1.5f * s, 2.8f * s, paint)

        // Sleek fluffy messy black chibi hair scaled cleanly to slimmer head
        paint.color = KINH_HAIR
        rect.set(cx - 16.8f * s, cy - 19.2f * s, cx + 16.8f * s, cy + 0.5f * s)
        canvas.drawArc(rect, 175f, 190f, true, paint)
        drawTriangle(canvas, cx - 17f * s, cy - 3.5f * s, cx - 19.8f * s, cy - 12f * s, cx - 11f * s, cy - 12f * s, KINH_HAIR)
        drawTriangle(canvas, cx + 17f * s, cy - 3.5f * s, cx + 19.8f * s, cy - 12f * s, cx + 11f * s, cy - 12f * s, KINH_HAIR)
        drawTriangle(canvas, cx - 8f * s, cy - 15f * s, cx - 4.5f * s, cy - 22.5f * s, cx + 1f * s, cy - 15.5f * s, KINH_HAIR)
        drawTriangle(canvas, cx + 1f * s, cy - 15.5f * s, cx + 6.5f * s, cy - 21.5f * s, cx + 10.5f * s, cy - 14f * s, KINH_HAIR)
        drawTriangle(canvas, cx - 12f * s, cy - 10f * s, cx - 7.5f * s, cy - 3.5f * s, cx - 2.5f * s, cy - 10f * s, KINH_HAIR)
        drawTriangle(canvas, cx - 3f * s, cy - 10f * s, cx + 1.5f * s, cy - 3.2f * s, cx + 6.5f * s, cy - 10f * s, KINH_HAIR)
        drawTriangle(canvas, cx + 5.5f * s, cy - 10f * s, cx + 10.5f * s, cy - 4.2f * s, cx + 14.5f * s, cy - 10f * s, KINH_HAIR)
        strokePaint.color = KINH_HAIR_SHINE
        strokePaint.strokeWidth = 1.4f * s
        rect.set(cx - 9.5f * s, cy - 15.2f * s, cx + 8f * s, cy - 9.2f * s)
        canvas.drawArc(rect, 200f, 130f, false, strokePaint)

        // Gentle eyebrows
        strokePaint.color = KINH_HAIR
        strokePaint.strokeWidth = 1.3f * s
        val browTilt = if (state.annoyed && config.annoyedOnDeleteHold) 1.8f * s else 0f
        canvas.drawLine(cx - 9.5f * s, cy - 4.2f * s - browTilt * 0.4f, cx - 3.6f * s, cy - 4.2f * s + browTilt, strokePaint)
        canvas.drawLine(cx + 3.6f * s, cy - 4.2f * s + browTilt, cx + 9.5f * s, cy - 4.2f * s - browTilt * 0.4f, strokePaint)

        // Calm gentle eyes behind slim black-silver glasses!
        val ey = cy + 1.4f * s
        val exOff = 6.2f * s
        val er = 3.2f * s
        if (state.annoyed && config.annoyedOnDeleteHold) {
            strokePaint.color = 0xFF222228.toInt()
            strokePaint.strokeWidth = 1.6f * s
            canvas.drawLine(cx - exOff - 2.8f * s, ey - 1.6f * s, cx - exOff + 2.2f * s, ey + 1.0f * s, strokePaint)
            canvas.drawLine(cx + exOff + 2.8f * s, ey - 1.6f * s, cx + exOff - 2.2f * s, ey + 1.0f * s, strokePaint)
        } else if (state.blinkProgress > 0.68f) {
            strokePaint.color = 0xFF222228.toInt()
            strokePaint.strokeWidth = 1.5f * s
            rect.set(cx - exOff - 3.0f * s, ey - 1.6f * s, cx - exOff + 3.0f * s, ey + 2.2f * s)
            canvas.drawArc(rect, 190f, 160f, false, strokePaint)
            rect.set(cx + exOff - 3.0f * s, ey - 1.6f * s, cx + exOff + 3.0f * s, ey + 2.2f * s)
            canvas.drawArc(rect, 190f, 160f, false, strokePaint)
        } else {
            val scaleY = (1f - state.blinkProgress * 0.65f).coerceIn(0.32f, 1f)
            for (dir in LR_DIRS) {
                val ex = cx + dir * exOff
                paint.style = Paint.Style.FILL
                paint.color = Color.WHITE
                rect.set(ex - er, ey - er * scaleY, ex + er, ey + er * scaleY)
                canvas.drawOval(rect, paint)
                val px = ex + lookX * 0.75f
                val py = ey + lookY * 0.6f * scaleY
                paint.color = 0xFF231F20.toInt()
                canvas.drawCircle(px, py, er * 0.70f * scaleY.coerceAtLeast(0.6f), paint)
                paint.color = Color.WHITE
                canvas.drawCircle(px - 0.9f * s, py - 1.0f * s, 0.95f * s, paint)
            }
        }

        // Sleek proportional black & silver-rimmed glasses
        paint.style = Paint.Style.FILL
        paint.color = 0x20FFFFFF
        rect.set(cx - 11.2f * s, cy - 2.6f * s, cx - 1.6f * s, cy + 5.2f * s)
        canvas.drawRoundRect(rect, 2.6f * s, 2.6f * s, paint)
        strokePaint.color = 0xFF1A1C22.toInt()
        strokePaint.strokeWidth = 1.45f * s
        canvas.drawRoundRect(rect, 2.6f * s, 2.6f * s, strokePaint)

        rect.set(cx + 1.6f * s, cy - 2.6f * s, cx + 11.2f * s, cy + 5.2f * s)
        canvas.drawRoundRect(rect, 2.6f * s, 2.6f * s, paint)
        canvas.drawRoundRect(rect, 2.6f * s, 2.6f * s, strokePaint)

        strokePaint.color = CHIBI_SILVER
        strokePaint.strokeWidth = 1.15f * s
        canvas.drawLine(cx - 1.6f * s, cy + 1.0f * s, cx + 1.6f * s, cy + 1.0f * s, strokePaint)
        canvas.drawLine(cx - 11.2f * s, cy + 0.8f * s, cx - 14.0f * s, cy + 1.3f * s, strokePaint)
        canvas.drawLine(cx + 11.2f * s, cy + 0.8f * s, cx + 14.0f * s, cy + 1.3f * s, strokePaint)
        strokePaint.color = 0x77FFFFFF
        strokePaint.strokeWidth = 0.8f * s
        canvas.drawLine(cx - 9.4f * s, cy - 1.2f * s, cx - 7.4f * s, cy + 1.0f * s, strokePaint)
        canvas.drawLine(cx + 3.4f * s, cy - 1.2f * s, cx + 5.4f * s, cy + 1.0f * s, strokePaint)

        if (config.showCheeks || state.isHappyMood) {
            paint.color = if (config.showCheeks) config.cheekColor else CHIBI_BLUSH
            paint.alpha = if (state.isHappyMood) 130 else 85
            rect.set(cx - 10.6f * s, cy + 6.2f * s, cx - 6.8f * s, cy + 8.6f * s)
            canvas.drawOval(rect, paint)
            rect.set(cx + 6.8f * s, cy + 6.2f * s, cx + 10.6f * s, cy + 8.6f * s)
            canvas.drawOval(rect, paint)
            paint.alpha = 255
        }

        strokePaint.color = 0xFF7A483A.toInt()
        strokePaint.strokeWidth = 1.1f * s
        if (state.annoyed && config.annoyedOnDeleteHold) {
            rect.set(cx - 2.6f * s, cy + 9.0f * s, cx + 2.6f * s, cy + 12.0f * s)
            canvas.drawArc(rect, 195f, 150f, false, strokePaint)
        } else {
            rect.set(cx - 2.9f * s, cy + 7.2f * s, cx + 2.9f * s, cy + 10.4f * s)
            canvas.drawArc(rect, 18f, 144f, false, strokePaint)
        }
    }

    private fun drawSolarHead(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        s: Float,
        config: MascotConfig,
        state: MascotState
    ) {
        val lookX = if (config.eyeTrackingEnabled) state.lookX * 1.9f * s else 0f
        val lookY = if (config.eyeTrackingEnabled) state.lookY * 1.5f * s else 0f
        val angry = state.annoyed && config.annoyedOnDeleteHold
        val happy = state.isHappyMood

        // Soft glowing sunlit aura halo behind Solar!
        paint.style = Paint.Style.FILL
        paint.color = if (angry) 0x55FF6B57 else 0x45FFE066
        val auraPulse = 1f + sin(state.breathPhase * 1.6f) * 0.08f + (if (happy) 0.12f else 0f)
        canvas.drawCircle(cx, cy, 29f * s * auraPulse, paint)

        // 14 gently rotating plump sunbeam rays (turns warm coral-red when annoyed!)
        val rayColor = if (angry) 0xFFF26452.toInt() else SOLAR_ORANGE
        val rayOutline = if (angry) 0xFFB8392B.toInt() else SOLAR_OUTLINE
        val rotRad = state.breathPhase * (if (angry) 0.8f else 0.25f)
        val innerR = 17.5f * s
        val outerR = (if (happy) 28.5f else 26.2f) * s + sin(state.breathPhase * 2.2f) * 1.0f * s
        val rayCount = 14
        path.reset()
        for (i in 0 until rayCount * 2) {
            val ang = rotRad + i * (PI.toFloat() / rayCount)
            val r = if (i % 2 == 0) outerR else innerR
            val px = cx + cos(ang) * r
            val py = cy + sin(ang) * r
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()
        paint.color = rayColor
        canvas.drawPath(path, paint)
        strokePaint.color = rayOutline
        strokePaint.strokeWidth = 1.4f * s
        canvas.drawPath(path, strokePaint)

        // Main plump golden sun face + warm inner sunlit highlight!
        paint.style = Paint.Style.FILL
        paint.color = if (angry) 0xFFFFB270.toInt() else SOLAR_GOLD
        canvas.drawCircle(cx, cy, 19.2f * s, paint)
        paint.color = SOLAR_GLOW
        paint.alpha = 180
        rect.set(cx - 13.5f * s, cy - 15.5f * s, cx + 13.5f * s, cy - 2.0f * s)
        canvas.drawOval(rect, paint)
        paint.alpha = 255
        strokePaint.color = rayOutline
        strokePaint.strokeWidth = 1.4f * s
        canvas.drawCircle(cx, cy, 19.2f * s, strokePaint)

        // Sparkling floating sunlight motes when happy / tapping / petting!
        if (happy) {
            paint.color = 0xFFFFF3A6.toInt()
            for (k in 0..2) {
                val a = state.breathPhase * 2f + k * 2.1f
                val mx = cx + cos(a) * 28f * s
                val my = cy + sin(a) * 25f * s
                canvas.save()
                canvas.translate(mx, my)
                drawStar(canvas, 4.2f * s)
                canvas.restore()
            }
        }

        // Cute big expressive dark brown eyes tracking every tapped key!
        val ey = cy - 1.2f * s
        val exOff = 7.8f * s
        val er = 4.3f * s
        if (angry) {
            strokePaint.color = SOLAR_EYE
            strokePaint.strokeWidth = 2.2f * s
            canvas.drawLine(cx - exOff - 4.0f * s, ey - 2.8f * s, cx - exOff + 3.2f * s, ey + 1.4f * s, strokePaint)
            canvas.drawLine(cx + exOff + 4.0f * s, ey - 2.8f * s, cx + exOff - 3.2f * s, ey + 1.4f * s, strokePaint)
            paint.color = SOLAR_EYE
            canvas.drawCircle(cx - exOff, ey + 2.4f * s, 1.7f * s, paint)
            canvas.drawCircle(cx + exOff, ey + 2.4f * s, 1.7f * s, paint)
        } else if (state.blinkProgress > 0.68f) {
            strokePaint.color = SOLAR_EYE
            strokePaint.strokeWidth = 2.0f * s
            rect.set(cx - exOff - 4.2f * s, ey - 2.0f * s, cx - exOff + 4.2f * s, ey + 3.4f * s)
            canvas.drawArc(rect, 190f, 160f, false, strokePaint)
            rect.set(cx + exOff - 4.2f * s, ey - 2.0f * s, cx + exOff + 4.2f * s, ey + 3.4f * s)
            canvas.drawArc(rect, 190f, 160f, false, strokePaint)
        } else {
            val scaleY = (1f - state.blinkProgress * 0.65f).coerceIn(0.32f, 1f)
            for (dir in LR_DIRS) {
                val ex = cx + dir * exOff
                val px = ex + lookX * 0.75f
                val py = ey + lookY * 0.65f * scaleY
                paint.style = Paint.Style.FILL
                paint.color = SOLAR_EYE
                rect.set(px - er, py - er * scaleY, px + er, py + er * scaleY)
                canvas.drawOval(rect, paint)
                paint.color = Color.WHITE
                canvas.drawCircle(px - 1.3f * s, py - 1.5f * s, 1.45f * s, paint)
                canvas.drawCircle(px + 1.3f * s, py + 1.1f * s, 0.7f * s, paint)
            }
        }

        // Warm rosy coral-pink cheeks
        paint.style = Paint.Style.FILL
        paint.color = if (config.showCheeks) config.cheekColor else SOLAR_CHEEK
        paint.alpha = if (happy) 220 else 175
        rect.set(cx - 14.8f * s, cy + 3.4f * s, cx - 8.6f * s, cy + 7.2f * s)
        canvas.drawOval(rect, paint)
        rect.set(cx + 8.6f * s, cy + 3.4f * s, cx + 14.8f * s, cy + 7.2f * s)
        canvas.drawOval(rect, paint)
        paint.alpha = 255

        // Friendly warm smile (big joyful open smile when happy, pout when annoyed!)
        strokePaint.color = SOLAR_EYE
        strokePaint.strokeWidth = 1.65f * s
        if (angry) {
            rect.set(cx - 4.0f * s, cy + 7.5f * s, cx + 4.0f * s, cy + 12.2f * s)
            canvas.drawArc(rect, 195f, 150f, false, strokePaint)
        } else if (happy) {
            paint.color = 0xFFE85D5A.toInt()
            rect.set(cx - 5.2f * s, cy + 4.8f * s, cx + 5.2f * s, cy + 11.4f * s)
            canvas.drawArc(rect, 0f, 180f, true, paint)
            strokePaint.strokeWidth = 1.3f * s
            canvas.drawArc(rect, 0f, 180f, false, strokePaint)
        } else {
            rect.set(cx - 5.0f * s, cy + 3.5f * s, cx + 5.0f * s, cy + 9.8f * s)
            canvas.drawArc(rect, 16f, 148f, false, strokePaint)
        }
    }

    private fun drawCuteTail(
        canvas: Canvas,
        x0: Float, y0: Float,
        cx: Float, cy: Float,
        x1: Float, y1: Float,
        bodyColor: Int,
        isLightBody: Boolean,
        contourColor: Int,
        s: Float
    ) {
        armPath.reset()
        armPath.moveTo(x0, y0)
        armPath.quadTo(cx, cy, x1, y1)
        if (isLightBody) {
            strokePaint.color = contourColor
            strokePaint.strokeWidth = 7.6f * s
            canvas.drawPath(armPath, strokePaint)
        }
        strokePaint.color = bodyColor
        strokePaint.strokeWidth = 5.8f * s
        strokePaint.alpha = 255
        canvas.drawPath(armPath, strokePaint)
    }

    private fun drawCurvedPawArm(
        canvas: Canvas,
        shoulderX: Float,
        shoulderY: Float,
        tipX: Float,
        tipY: Float,
        width: Float,
        bodyColor: Int,
        padColor: Int,
        isLightBody: Boolean,
        extended: Boolean,
        isLeft: Boolean,
        s: Float,
        isHumanHand: Boolean = false,
        sleeveColor: Int = 0,
        silverBracelet: Boolean = false
    ) {
        val midX = (shoulderX + tipX) * 0.5f + if (extended) (if (isLeft) -10f else 10f) * s else 0f
        val midY = (shoulderY + tipY) * 0.5f - if (extended) 8f * s else 0f
        armPath.reset()
        armPath.moveTo(shoulderX, shoulderY)
        armPath.quadTo(midX, midY, tipX, tipY)

        if (isLightBody) {
            strokePaint.color = if (isHumanHand) 0x336E3F24 else 0x26000000
            strokePaint.strokeWidth = width + 1.8f * s
            canvas.drawPath(armPath, strokePaint)
        }
        strokePaint.color = bodyColor
        strokePaint.strokeWidth = width
        strokePaint.alpha = 255
        canvas.drawPath(armPath, strokePaint)

        // Short sleeve cap right at the shoulder for NanBao & Kính Đen
        if (isHumanHand && sleeveColor != 0) {
            paint.style = Paint.Style.FILL
            paint.color = sleeveColor
            canvas.drawCircle(shoulderX, shoulderY + 1.0f * s, width * 0.78f, paint)
        }

        // Cute tip: human chibi hand (+ optional silver layered bracelets for NanBao!) vs animal paw toe-beans
        paint.style = Paint.Style.FILL
        paint.color = bodyColor
        if (isHumanHand) {
            if (silverBracelet) {
                strokePaint.color = CHIBI_SILVER
                strokePaint.strokeWidth = 1.05f * s
                canvas.drawCircle(tipX, tipY - 2.6f * s, width * 0.46f, strokePaint)
                canvas.drawCircle(tipX, tipY - 3.9f * s, width * 0.46f, strokePaint)
            }
            canvas.drawCircle(tipX, tipY, width * 0.62f, paint)
            strokePaint.color = 0x2C6E3F24
            strokePaint.strokeWidth = 0.8f * s
            canvas.drawCircle(tipX, tipY, width * 0.62f, strokePaint)
        } else {
            canvas.drawCircle(tipX, tipY, width * 0.56f, paint)
            paint.color = if (extended) padColor else if (isLightBody) padColor else 0x55FFFFFF
            paint.alpha = if (extended) 235 else 160
            canvas.drawCircle(tipX, tipY + 0.8f * s, width * 0.25f, paint)
            canvas.drawCircle(tipX - 2.6f * s, tipY - 2.2f * s, width * 0.11f, paint)
            canvas.drawCircle(tipX, tipY - 3.0f * s, width * 0.11f, paint)
            canvas.drawCircle(tipX + 2.6f * s, tipY - 2.2f * s, width * 0.11f, paint)
            paint.alpha = 255
        }
    }

    private fun drawSpeciesEarsAndHead(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        s: Float,
        config: MascotConfig,
        isLightBody: Boolean,
        contourColor: Int
    ) {
        val body = config.bodyColor
        val inner = config.innerEarColor
        paint.style = Paint.Style.FILL

        when (config.species) {
            MascotSpecies.CAT, MascotSpecies.NANBAO, MascotSpecies.KINH_DEN, MascotSpecies.SOLAR, MascotSpecies.CUSTOM_IMAGE -> {
                drawRoundedEar(canvas, cx - 19f * s, cy - 2f * s, cx - 16f * s, cy - 25f * s, cx - 4f * s, cy - 11f * s, body, inner, s, isLightBody, contourColor)
                drawRoundedEar(canvas, cx + 19f * s, cy - 2f * s, cx + 16f * s, cy - 25f * s, cx + 4f * s, cy - 11f * s, body, inner, s, isLightBody, contourColor)
            }
            MascotSpecies.BUNNY -> {
                // Tall slightly tilted bunny ears
                for (dir in LR_DIRS) {
                    canvas.save()
                    canvas.rotate(dir * 7f, cx + dir * 9f * s, cy - 8f * s)
                    paint.color = body
                    rect.set(cx + dir * 9f * s - 6f * s, cy - 36f * s, cx + dir * 9f * s + 6f * s, cy - 6f * s)
                    canvas.drawRoundRect(rect, 6.5f * s, 6.5f * s, paint)
                    if (isLightBody) {
                        strokePaint.color = contourColor
                        strokePaint.strokeWidth = 1.1f * s
                        canvas.drawRoundRect(rect, 6.5f * s, 6.5f * s, strokePaint)
                    }
                    paint.color = inner
                    rect.set(cx + dir * 9f * s - 3.2f * s, cy - 31f * s, cx + dir * 9f * s + 3.2f * s, cy - 10f * s)
                    canvas.drawRoundRect(rect, 3.5f * s, 3.5f * s, paint)
                    canvas.restore()
                }
            }
            MascotSpecies.SHIBA -> {
                drawRoundedEar(canvas, cx - 21f * s, cy - 2f * s, cx - 18f * s, cy - 24f * s, cx - 5f * s, cy - 11f * s, body, inner, s, isLightBody, contourColor)
                drawRoundedEar(canvas, cx + 21f * s, cy - 2f * s, cx + 18f * s, cy - 24f * s, cx + 5f * s, cy - 11f * s, body, inner, s, isLightBody, contourColor)
            }
            MascotSpecies.BEAR -> {
                for (dir in LR_DIRS) {
                    val ex = cx + dir * 15f * s
                    val ey = cy - 14f * s
                    paint.color = body
                    canvas.drawCircle(ex, ey, 8.8f * s, paint)
                    if (isLightBody) {
                        strokePaint.color = contourColor
                        strokePaint.strokeWidth = 1.1f * s
                        canvas.drawCircle(ex, ey, 8.8f * s, strokePaint)
                    }
                    paint.color = inner
                    canvas.drawCircle(ex, ey, 5.0f * s, paint)
                }
            }
            MascotSpecies.FROG -> {
                for (dir in LR_DIRS) {
                    val ex = cx + dir * 11.5f * s
                    val ey = cy - 13f * s
                    paint.color = body
                    canvas.drawCircle(ex, ey, 9.0f * s, paint)
                    if (isLightBody) {
                        strokePaint.color = contourColor
                        strokePaint.strokeWidth = 1.1f * s
                        canvas.drawCircle(ex, ey, 9.0f * s, strokePaint)
                    }
                }
            }
            MascotSpecies.FOX -> {
                drawRoundedEar(canvas, cx - 22f * s, cy - 1f * s, cx - 19f * s, cy - 28f * s, cx - 4f * s, cy - 10f * s, body, inner, s, isLightBody, contourColor)
                drawRoundedEar(canvas, cx + 22f * s, cy - 1f * s, cx + 19f * s, cy - 28f * s, cx + 4f * s, cy - 10f * s, body, inner, s, isLightBody, contourColor)
                // Dark cute fox ear tips
                drawTriangle(canvas, cx - 20f * s, cy - 19f * s, cx - 19f * s, cy - 28f * s, cx - 12f * s, cy - 18f * s, 0xFF3A2720.toInt())
                drawTriangle(canvas, cx + 20f * s, cy - 19f * s, cx + 19f * s, cy - 28f * s, cx + 12f * s, cy - 18f * s, 0xFF3A2720.toInt())
                // Fluffy cheek tufts
                paint.color = inner
                drawTriangle(canvas, cx - 18f * s, cy + 1f * s, cx - 26f * s, cy + 6f * s, cx - 16f * s, cy + 11f * s, inner)
                drawTriangle(canvas, cx + 18f * s, cy + 1f * s, cx + 26f * s, cy + 6f * s, cx + 16f * s, cy + 11f * s, inner)
            }
        }

        // Main plump head oval
        paint.color = body
        rect.set(cx - 22f * s, cy - 15.5f * s, cx + 22f * s, cy + 16f * s)
        canvas.drawOval(rect, paint)
        if (isLightBody) {
            strokePaint.color = contourColor
            strokePaint.strokeWidth = 1.2f * s
            canvas.drawOval(rect, strokePaint)
        }

        // Species fur masks & muzzle
        when (config.species) {
            MascotSpecies.SHIBA -> {
                paint.color = inner
                rect.set(cx - 15f * s, cy + 1.5f * s, cx + 15f * s, cy + 15f * s)
                canvas.drawOval(rect, paint)
                // Iconic Shiba cream eyebrow dots!
                rect.set(cx - 12f * s, cy - 10.5f * s, cx - 6f * s, cy - 7.5f * s)
                canvas.drawOval(rect, paint)
                rect.set(cx + 6f * s, cy - 10.5f * s, cx + 12f * s, cy - 7.5f * s)
                canvas.drawOval(rect, paint)
            }
            MascotSpecies.BEAR -> {
                paint.color = inner
                rect.set(cx - 10f * s, cy + 1.5f * s, cx + 10f * s, cy + 13f * s)
                canvas.drawOval(rect, paint)
            }
            MascotSpecies.FOX -> {
                paint.color = inner
                rect.set(cx - 12f * s, cy + 2f * s, cx + 12f * s, cy + 14.5f * s)
                canvas.drawOval(rect, paint)
            }
            else -> Unit
        }
    }

    private fun drawDetailedFace(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        s: Float,
        config: MascotConfig,
        state: MascotState,
        isLightBody: Boolean
    ) {
        val eyeOffsetY = if (config.species == MascotSpecies.FROG) -11.5f * s else -1.8f * s
        val eyeOffsetX = if (config.species == MascotSpecies.FROG) 11.5f * s else 9.0f * s
        val eyeRadius = if (config.species == MascotSpecies.FROG) 5.8f * s else 5.1f * s
        val lookX = if (config.eyeTrackingEnabled) state.lookX * 1.9f * s else 0f
        val lookY = if (config.eyeTrackingEnabled) state.lookY * 1.5f * s else 0f

        if (state.annoyed && config.annoyedOnDeleteHold) {
            strokePaint.color = config.eyeColor
            strokePaint.strokeWidth = 2.4f * s
            canvas.drawLine(cx - eyeOffsetX - 4.6f * s, cy + eyeOffsetY - 2.6f * s, cx - eyeOffsetX + 3.6f * s, cy + eyeOffsetY + 1.5f * s, strokePaint)
            canvas.drawLine(cx + eyeOffsetX + 4.6f * s, cy + eyeOffsetY - 2.6f * s, cx + eyeOffsetX - 3.6f * s, cy + eyeOffsetY + 1.5f * s, strokePaint)
            paint.style = Paint.Style.FILL
            paint.color = config.eyeColor
            canvas.drawCircle(cx - eyeOffsetX, cy + eyeOffsetY + 2.7f * s, 2.0f * s, paint)
            canvas.drawCircle(cx + eyeOffsetX, cy + eyeOffsetY + 2.7f * s, 2.0f * s, paint)
        } else if (state.blinkProgress > 0.72f) {
            // Happy sleeping curved eye arcs
            strokePaint.color = config.eyeColor
            strokePaint.strokeWidth = 2.1f * s
            rect.set(cx - eyeOffsetX - 4.5f * s, cy + eyeOffsetY - 2.5f * s, cx - eyeOffsetX + 4.5f * s, cy + eyeOffsetY + 3.5f * s)
            canvas.drawArc(rect, 15f, 150f, false, strokePaint)
            rect.set(cx + eyeOffsetX - 4.5f * s, cy + eyeOffsetY - 2.5f * s, cx + eyeOffsetX + 4.5f * s, cy + eyeOffsetY + 3.5f * s)
            canvas.drawArc(rect, 15f, 150f, false, strokePaint)
        } else {
            paint.style = Paint.Style.FILL
            val scaleY = (1f - state.blinkProgress * 0.65f).coerceIn(0.32f, 1f)
            for (dir in LR_DIRS) {
                val ex = cx + dir * eyeOffsetX
                val ey = cy + eyeOffsetY
                paint.color = config.eyeColor
                rect.set(ex - eyeRadius, ey - eyeRadius * scaleY, ex + eyeRadius, ey + eyeRadius * scaleY)
                canvas.drawOval(rect, paint)

                // Pupil
                val px = ex + lookX
                val py = ey + lookY * scaleY
                paint.color = config.pupilColor
                canvas.drawCircle(px, py, eyeRadius * 0.50f * scaleY.coerceAtLeast(0.6f), paint)

                // Double kawaii sparkle catchlights!
                paint.color = Color.WHITE
                canvas.drawCircle(px - 1.3f * s, py - 1.5f * s, 1.35f * s, paint)
                canvas.drawCircle(px + 1.4f * s, py + 1.1f * s, 0.7f * s, paint)
            }
        }

        // Also keep extra cute rosy blush during petting / happy interactions!
        if (config.showCheeks || state.isHappyMood) {
            paint.style = Paint.Style.FILL
            paint.color = config.cheekColor
            paint.alpha = if (state.isHappyMood) 215 else 185
            rect.set(cx - 17.5f * s, cy + 3.2f * s, cx - 10.2f * s, cy + 7.8f * s)
            canvas.drawOval(rect, paint)
            rect.set(cx + 10.2f * s, cy + 3.2f * s, cx + 17.5f * s, cy + 7.8f * s)
            canvas.drawOval(rect, paint)
            paint.color = Color.WHITE
            paint.alpha = 110
            canvas.drawCircle(cx - 15.2f * s, cy + 4.5f * s, 0.9f * s, paint)
            canvas.drawCircle(cx + 12.6f * s, cy + 4.5f * s, 0.9f * s, paint)
            paint.alpha = 255
        }

        // Nose, mouth & whiskers
        val mouthColor = if (isLightBody || config.species in listOf(MascotSpecies.SHIBA, MascotSpecies.BEAR, MascotSpecies.FOX)) {
            0xFF422C24.toInt()
        } else {
            config.innerEarColor
        }
        strokePaint.color = mouthColor
        strokePaint.strokeWidth = 1.35f * s
        when (config.species) {
            MascotSpecies.CAT, MascotSpecies.NANBAO, MascotSpecies.KINH_DEN, MascotSpecies.SOLAR, MascotSpecies.CUSTOM_IMAGE -> {
                paint.style = Paint.Style.FILL
                paint.color = config.innerEarColor
                rect.set(cx - 2.0f * s, cy + 2.8f * s, cx + 2.0f * s, cy + 5.2f * s)
                canvas.drawOval(rect, paint)
                rect.set(cx - 4.2f * s, cy + 3.8f * s, cx, cy + 7.6f * s)
                canvas.drawArc(rect, 0f, 165f, false, strokePaint)
                rect.set(cx, cy + 3.8f * s, cx + 4.2f * s, cy + 7.6f * s)
                canvas.drawArc(rect, 15f, 165f, false, strokePaint)
                strokePaint.color = if (isLightBody) 0x55403030 else 0x88FFFFFF.toInt()
                strokePaint.strokeWidth = 1.0f * s
                for (dir in LR_DIRS) {
                    canvas.drawLine(cx + dir * 15f * s, cy + 2.2f * s, cx + dir * 25f * s, cy + 0.6f * s, strokePaint)
                    canvas.drawLine(cx + dir * 15f * s, cy + 5.0f * s, cx + dir * 25.5f * s, cy + 5.2f * s, strokePaint)
                }
            }
            MascotSpecies.FROG -> {
                strokePaint.color = config.pupilColor
                strokePaint.strokeWidth = 1.6f * s
                rect.set(cx - 6.5f * s, cy - 0.5f * s, cx + 6.5f * s, cy + 6.5f * s)
                canvas.drawArc(rect, 12f, 156f, false, strokePaint)
            }
            else -> {
                paint.style = Paint.Style.FILL
                paint.color = 0xFF3A2720.toInt()
                rect.set(cx - 2.4f * s, cy + 2.6f * s, cx + 2.4f * s, cy + 5.4f * s)
                canvas.drawOval(rect, paint)
                rect.set(cx - 4.4f * s, cy + 4.2f * s, cx, cy + 8.0f * s)
                canvas.drawArc(rect, 0f, 160f, false, strokePaint)
                rect.set(cx, cy + 4.2f * s, cx + 4.4f * s, cy + 8.0f * s)
                canvas.drawArc(rect, 20f, 160f, false, strokePaint)
            }
        }
    }

    private fun drawRoundedEar(
        canvas: Canvas,
        x1: Float, y1: Float,
        x2: Float, y2: Float,
        x3: Float, y3: Float,
        body: Int,
        inner: Int,
        s: Float,
        isLightBody: Boolean,
        contourColor: Int
    ) {
        drawTriangle(canvas, x1, y1, x2, y2, x3, y3, body)
        if (isLightBody) {
            strokePaint.color = contourColor
            strokePaint.strokeWidth = 1.1f * s
            path.reset()
            path.moveTo(x1, y1)
            path.lineTo(x2, y2)
            path.lineTo(x3, y3)
            canvas.drawPath(path, strokePaint)
        }
        val ix1 = x1 * 0.72f + x3 * 0.28f
        val iy1 = y1 * 0.85f + y2 * 0.15f
        val ix2 = x2 * 0.75f + (x1 + x3) * 0.125f
        val iy2 = y2 * 0.75f + (y1 + y3) * 0.125f
        val ix3 = x3 * 0.72f + x1 * 0.28f
        val iy3 = y3 * 0.88f + y2 * 0.12f
        drawTriangle(canvas, ix1, iy1, ix2, iy2, ix3, iy3, inner)
    }

    private fun drawAngerMark(canvas: Canvas, cx: Float, cy: Float, r: Float, phase: Float) {
        val pulse = 1f + sin(phase * 1.4f) * 0.15f
        val pr = r * pulse
        strokePaint.color = 0xFFEF5350.toInt()
        strokePaint.strokeWidth = pr * 0.42f
        rect.set(cx - pr * 1.1f, cy - pr * 1.1f, cx - pr * 0.1f, cy - pr * 0.1f)
        canvas.drawArc(rect, 0f, 90f, false, strokePaint)
        rect.set(cx + pr * 0.1f, cy - pr * 1.1f, cx + pr * 1.1f, cy - pr * 0.1f)
        canvas.drawArc(rect, 90f, 90f, false, strokePaint)
        rect.set(cx - pr * 1.1f, cy + pr * 0.1f, cx - pr * 0.1f, cy + pr * 1.1f)
        canvas.drawArc(rect, 270f, 90f, false, strokePaint)
        rect.set(cx + pr * 0.1f, cy + pr * 0.1f, cx + pr * 1.1f, cy + pr * 1.1f)
        canvas.drawArc(rect, 180f, 90f, false, strokePaint)
    }

    private fun isLightColor(color: Int): Boolean {
        val lum = Color.red(color) * 0.299 + Color.green(color) * 0.587 + Color.blue(color) * 0.114
        return lum > 205.0
    }

    private fun drawTriangle(
        canvas: Canvas,
        x1: Float, y1: Float,
        x2: Float, y2: Float,
        x3: Float, y3: Float,
        color: Int
    ) {
        path.reset()
        path.moveTo(x1, y1)
        path.lineTo(x2, y2)
        path.lineTo(x3, y3)
        path.close()
        paint.color = color
        canvas.drawPath(path, paint)
    }

    private fun drawPawPrint(canvas: Canvas, size: Float) {
        rect.set(-size * 0.48f, -size * 0.08f, size * 0.48f, size * 0.62f)
        canvas.drawOval(rect, paint)
        canvas.drawCircle(-size * 0.56f, -size * 0.25f, size * 0.22f, paint)
        canvas.drawCircle(-size * 0.20f, -size * 0.55f, size * 0.23f, paint)
        canvas.drawCircle(size * 0.20f, -size * 0.55f, size * 0.23f, paint)
        canvas.drawCircle(size * 0.56f, -size * 0.25f, size * 0.22f, paint)
    }

    private fun drawHeart(canvas: Canvas, size: Float) {
        path.reset()
        val s = size * 0.68f
        path.moveTo(0f, s * 0.85f)
        path.cubicTo(-s * 1.15f, s * 0.1f, -s * 1.05f, -s * 0.95f, 0f, -s * 0.35f)
        path.cubicTo(s * 1.05f, -s * 0.95f, s * 1.15f, s * 0.1f, 0f, s * 0.85f)
        path.close()
        canvas.drawPath(path, paint)
    }

    private fun drawStar(canvas: Canvas, size: Float) {
        path.reset()
        val outer = size * 0.82f
        val inner = size * 0.36f
        for (i in 0 until 10) {
            val angle = -PI / 2.0 + i * PI / 5.0
            val r = if (i % 2 == 0) outer else inner
            val x = (cos(angle) * r).toFloat()
            val y = (sin(angle) * r).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        canvas.drawPath(path, paint)
    }

    companion object {
        private const val CHIBI_SKIN = 0xFFFDE0CA.toInt()
        private const val CHIBI_BLUSH = 0xFFFF9FB6.toInt()
        private const val CHIBI_SHIRT = 0xFF202228.toInt()
        private const val CHIBI_SILVER = 0xFFDCE2EC.toInt()
        private const val NANBAO_HAIR = 0xFF7B4728.toInt()
        private const val NANBAO_HAIR_DARK = 0xFF5A311A.toInt()
        private const val NANBAO_HAIR_SHINE = 0xFFB57850.toInt()
        private const val NANBAO_PANTS = 0xFF8F939B.toInt()
        private const val NANBAO_BAG = 0xFFF0D4B0.toInt()
        private const val NANBAO_BAG_STRAP = 0xFFD4AD80.toInt()
        private const val KINH_HAIR = 0xFF1D1F25.toInt()
        private const val KINH_HAIR_SHINE = 0xFF424754.toInt()
        private const val KINH_SHIRT = 0xFF1B1D22.toInt()
        private const val SOLAR_GOLD = 0xFFFFD85E.toInt()
        private const val SOLAR_GLOW = 0xFFFFF2A8.toInt()
        private const val SOLAR_ORANGE = 0xFFFFA536.toInt()
        private const val SOLAR_OUTLINE = 0xFFC96B1E.toInt()
        private const val SOLAR_CHEEK = 0xFFFF9678.toInt()
        private const val SOLAR_EYE = 0xFF3E2314.toInt()
        private val LR_DIRS = floatArrayOf(-1f, 1f)
    }
}
