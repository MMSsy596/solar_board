package com.pawboard.keyboard.mascot

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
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
    private val spritePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val path = Path()
    private val armPath = Path()
    private val srcRect = Rect()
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
        customBitmap: Bitmap?,
        spriteAtlas: Bitmap? = null
    ) {
        if (!config.enabled) return
        if ((config.species == MascotSpecies.NANBAO || config.species == MascotSpecies.KINH_DEN) &&
            spriteAtlas != null && !spriteAtlas.isRecycled
        ) {
            drawSpritePet(canvas, state, config, anchorX, anchorY, density, spriteAtlas)
            return
        }
        val s = density * config.scale
        val shakeX = if (state.annoyed && config.annoyedOnDeleteHold) sin(state.shakePhase) * 2.4f * s else 0f
        val bounceY = -sin(state.headBounce * PI.toFloat()) * 4.2f * s
        val breathY = sin(state.breathPhase) * 1.1f * s
        val cx = anchorX + shakeX
        val cy = anchorY - 12f * s + bounceY + breathY
        val pose = config.pose

        val isLightBody = isLightColor(config.bodyColor)
        val contourColor = 0x2E000000
        val leftExtended = state.leftArm.active && config.elasticPawEnabled
        val rightExtended = state.rightArm.active && config.elasticPawEnabled
        val earTilt = sin(state.earWiggle * PI.toFloat()) * 4f
        val tailSwing = sin(state.breathPhase * 1.15f) * 5.5f * s

        var angerX = cx + 22f * s
        var angerY = cy - 23.5f * s

        when (pose) {
            MascotPose.STANDING -> {
                angerY = cy - 28f * s
                // Wagging curved tail behind standing torso
                drawCuteTail(canvas, cx + 12f * s, cy + 12f * s, cx + 27f * s, cy + 3f * s + tailSwing, cx + 24f * s, cy - 11f * s, config.bodyColor, isLightBody, contourColor, s)
                // Two cute chubby hind legs standing on toolbar edge
                paint.style = Paint.Style.FILL
                paint.color = config.bodyColor
                for (dir in listOf(-1f, 1f)) {
                    rect.set(cx + dir * 7.5f * s - 5.2f * s, cy + 12f * s, cx + dir * 7.5f * s + 5.2f * s, cy + 29f * s)
                    canvas.drawRoundRect(rect, 5f * s, 5f * s, paint)
                    if (isLightBody) {
                        strokePaint.color = contourColor
                        strokePaint.strokeWidth = 1.0f * s
                        canvas.drawRoundRect(rect, 5f * s, 5f * s, strokePaint)
                    }
                    // Tiny foot resting on edge
                    rect.set(cx + dir * 7.5f * s - 6.2f * s, cy + 23.5f * s, cx + dir * 7.5f * s + 6.2f * s, cy + 30.5f * s)
                    canvas.drawOval(rect, paint)
                }
                // Side arms (hang naturally, or stretch to tapped key!)
                drawCurvedPawArm(canvas, cx - 12.5f * s, cy + 2f * s, if (leftExtended) state.leftArm.currentX else cx - 19f * s, if (leftExtended) state.leftArm.currentY else cy + 17f * s, 8.8f * s, config.bodyColor, config.innerEarColor, isLightBody, leftExtended, true, s)
                drawCurvedPawArm(canvas, cx + 12.5f * s, cy + 2f * s, if (rightExtended) state.rightArm.currentX else cx + 19f * s, if (rightExtended) state.rightArm.currentY else cy + 17f * s, 8.8f * s, config.bodyColor, config.innerEarColor, isLightBody, rightExtended, false, s)
                // Taller upright torso
                paint.style = Paint.Style.FILL
                paint.color = config.bodyColor
                rect.set(cx - 15.5f * s, cy - 5f * s, cx + 15.5f * s, cy + 19.5f * s)
                canvas.drawRoundRect(rect, 13.5f * s, 13.5f * s, paint)
                if (isLightBody) {
                    strokePaint.color = contourColor
                    strokePaint.strokeWidth = 1.1f * s
                    canvas.drawRoundRect(rect, 13.5f * s, 13.5f * s, strokePaint)
                }
                // Soft light tummy oval
                paint.color = config.innerEarColor
                paint.alpha = 88
                rect.set(cx - 8.5f * s, cy + 2.5f * s, cx + 8.5f * s, cy + 16.5f * s)
                canvas.drawOval(rect, paint)
                paint.alpha = 255
                drawHeadSlot(canvas, cx, cy - 11f * s, earTilt, s, config, state, isLightBody, contourColor, customBitmap)
            }

            MascotPose.LYING -> {
                val baseY = cy + 6f * s
                angerX = cx + 14f * s
                angerY = baseY - 23f * s
                // Tail lazily swinging at right end
                drawCuteTail(canvas, cx + 22f * s, baseY + 6f * s, cx + 36f * s, baseY + 2f * s + tailSwing * 0.7f, cx + 33f * s, baseY - 7f * s, config.bodyColor, isLightBody, contourColor, s)
                // Cozy loaf / sprawled horizontal body
                paint.style = Paint.Style.FILL
                paint.color = config.bodyColor
                rect.set(cx - 21f * s, baseY - 3f * s, cx + 27f * s, baseY + 14.5f * s)
                canvas.drawRoundRect(rect, 11f * s, 11f * s, paint)
                if (isLightBody) {
                    strokePaint.color = contourColor
                    strokePaint.strokeWidth = 1.1f * s
                    canvas.drawRoundRect(rect, 11f * s, 11f * s, strokePaint)
                }
                // Front tucked paws (or stretching!)
                drawCurvedPawArm(canvas, cx - 12f * s, baseY + 9f * s, if (leftExtended) state.leftArm.currentX else cx - 18f * s, if (leftExtended) state.leftArm.currentY else baseY + 15.5f * s, 9.2f * s, config.bodyColor, config.innerEarColor, isLightBody, leftExtended, true, s)
                drawCurvedPawArm(canvas, cx + 1f * s, baseY + 9f * s, if (rightExtended) state.rightArm.currentX else cx + 4f * s, if (rightExtended) state.rightArm.currentY else baseY + 15.5f * s, 9.2f * s, config.bodyColor, config.innerEarColor, isLightBody, rightExtended, false, s)
                drawHeadSlot(canvas, cx - 8f * s, baseY - 6f * s, earTilt, s, config, state, isLightBody, contourColor, customBitmap)
            }

            MascotPose.CURLED -> {
                val baseY = cy + 6.5f * s
                angerX = cx + 18f * s
                angerY = baseY - 20f * s
                paint.style = Paint.Style.FILL
                paint.color = config.bodyColor
                // Cozy curled ball body
                rect.set(cx - 23f * s, baseY - 7f * s, cx + 25f * s, baseY + 15f * s)
                canvas.drawOval(rect, paint)
                if (isLightBody) {
                    strokePaint.color = contourColor
                    strokePaint.strokeWidth = 1.1f * s
                    canvas.drawOval(rect, strokePaint)
                }
                // Wrapped tail tucked warmly across front
                drawCuteTail(canvas, cx + 21f * s, baseY + 5f * s, cx + 16f * s, baseY + 17f * s, cx - 6f * s, baseY + 14.5f * s, config.bodyColor, isLightBody, contourColor, s)
                // Elastic paw arms still stretch cleanly when typing!
                if (leftExtended) {
                    drawCurvedPawArm(canvas, cx - 11f * s, baseY + 6f * s, state.leftArm.currentX, state.leftArm.currentY, 9.5f * s, config.bodyColor, config.innerEarColor, isLightBody, true, true, s)
                }
                if (rightExtended) {
                    drawCurvedPawArm(canvas, cx + 11f * s, baseY + 6f * s, state.rightArm.currentX, state.rightArm.currentY, 9.5f * s, config.bodyColor, config.innerEarColor, isLightBody, true, false, s)
                }
                drawHeadSlot(canvas, cx - 4f * s, baseY - 3.5f * s, earTilt * 0.6f, s * 0.96f, config, state, isLightBody, contourColor, customBitmap)
            }

            MascotPose.PEEKING -> {
                val peekY = cy + 3f * s
                angerY = peekY - 20f * s
                // Draw peeking head FIRST, then cute paws gripping right over the toolbar edge!
                drawHeadSlot(canvas, cx, peekY - 3f * s, earTilt, s, config, state, isLightBody, contourColor, customBitmap)
                drawCurvedPawArm(canvas, cx - 12f * s, peekY + 10f * s, if (leftExtended) state.leftArm.currentX else cx - 13f * s, if (leftExtended) state.leftArm.currentY else peekY + 13f * s, 10.2f * s, config.bodyColor, config.innerEarColor, isLightBody, leftExtended, true, s)
                drawCurvedPawArm(canvas, cx + 12f * s, peekY + 10f * s, if (rightExtended) state.rightArm.currentX else cx + 13f * s, if (rightExtended) state.rightArm.currentY else peekY + 13f * s, 10.2f * s, config.bodyColor, config.innerEarColor, isLightBody, rightExtended, false, s)
            }

            MascotPose.STRETCH -> {
                val baseY = cy + 5f * s
                angerX = cx + 11f * s
                angerY = baseY - 19f * s
                // Playful raised rump + high wagging tail
                drawCuteTail(canvas, cx + 22f * s, baseY - 5f * s, cx + 31f * s, baseY - 22f * s + tailSwing * 0.5f, cx + 22f * s, baseY - 29f * s, config.bodyColor, isLightBody, contourColor, s)
                paint.style = Paint.Style.FILL
                paint.color = config.bodyColor
                // Sloped stretching back (lower front, raised rear!)
                path.reset()
                path.moveTo(cx - 19f * s, baseY + 12f * s)
                path.cubicTo(cx - 12f * s, baseY + 1f * s, cx + 8f * s, baseY - 14f * s, cx + 23f * s, baseY - 7f * s)
                path.cubicTo(cx + 30f * s, baseY - 2f * s, cx + 28f * s, baseY + 13f * s, cx + 18f * s, baseY + 15f * s)
                path.lineTo(cx - 19f * s, baseY + 15f * s)
                path.close()
                canvas.drawPath(path, paint)
                if (isLightBody) {
                    strokePaint.color = contourColor
                    strokePaint.strokeWidth = 1.1f * s
                    canvas.drawPath(path, strokePaint)
                }
                // Rear leg brace
                rect.set(cx + 17f * s, baseY + 6f * s, cx + 26f * s, baseY + 21f * s)
                canvas.drawRoundRect(rect, 4.5f * s, 4.5f * s, paint)
                // Long front stretching paws
                drawCurvedPawArm(canvas, cx - 12f * s, baseY + 9f * s, if (leftExtended) state.leftArm.currentX else cx - 28f * s, if (leftExtended) state.leftArm.currentY else baseY + 17f * s, 9.0f * s, config.bodyColor, config.innerEarColor, isLightBody, leftExtended, true, s)
                drawCurvedPawArm(canvas, cx - 4f * s, baseY + 11f * s, if (rightExtended) state.rightArm.currentX else cx - 12f * s, if (rightExtended) state.rightArm.currentY else baseY + 18f * s, 9.0f * s, config.bodyColor, config.innerEarColor, isLightBody, rightExtended, false, s)
                drawHeadSlot(canvas, cx - 11f * s, baseY - 2f * s, earTilt, s * 0.96f, config, state, isLightBody, contourColor, customBitmap)
            }

            MascotPose.SITTING -> {
                // Classic sitting pose with paws dangling over toolbar edge
                drawCurvedPawArm(
                    canvas = canvas,
                    shoulderX = cx - 10.5f * s,
                    shoulderY = cy + 6f * s,
                    tipX = if (leftExtended) state.leftArm.currentX else cx - 9.5f * s,
                    tipY = if (leftExtended) state.leftArm.currentY else cy + 31f * s,
                    width = 10.5f * s,
                    bodyColor = config.bodyColor,
                    padColor = config.innerEarColor,
                    isLightBody = isLightBody,
                    extended = leftExtended,
                    isLeft = true,
                    s = s
                )
                drawCurvedPawArm(
                    canvas = canvas,
                    shoulderX = cx + 10.5f * s,
                    shoulderY = cy + 6f * s,
                    tipX = if (rightExtended) state.rightArm.currentX else cx + 9.5f * s,
                    tipY = if (rightExtended) state.rightArm.currentY else cy + 31f * s,
                    width = 10.5f * s,
                    bodyColor = config.bodyColor,
                    padColor = config.innerEarColor,
                    isLightBody = isLightBody,
                    extended = rightExtended,
                    isLeft = false,
                    s = s
                )
                paint.style = Paint.Style.FILL
                paint.color = config.bodyColor
                paint.alpha = 255
                rect.set(cx - 19.5f * s, cy - 1f * s, cx + 19.5f * s, cy + 20f * s)
                canvas.drawRoundRect(rect, 13f * s, 13f * s, paint)
                if (isLightBody) {
                    strokePaint.color = contourColor
                    strokePaint.strokeWidth = 1.1f * s
                    canvas.drawRoundRect(rect, 13f * s, 13f * s, strokePaint)
                }
                drawHeadSlot(canvas, cx, cy - 6.5f * s, earTilt, s, config, state, isLightBody, contourColor, customBitmap)
            }
        }

        // Cute anger vein mark (💢) during rapid Backspace hold
        if (state.annoyed && config.annoyedOnDeleteHold) {
            drawAngerMark(canvas, angerX, angerY, 5.5f * s, state.shakePhase)
        }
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
        drawSpeciesEarsAndHead(canvas, cx, headY, s, config, isLightBody, contourColor)
        drawDetailedFace(canvas, cx, headY, s, config, state, isLightBody)
        canvas.restore()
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

    private fun drawSpritePet(
        canvas: Canvas,
        state: MascotState,
        config: MascotConfig,
        anchorX: Float,
        anchorY: Float,
        density: Float,
        atlas: Bitmap
    ) {
        val s = density * config.scale
        val shakeX = if (state.annoyed && config.annoyedOnDeleteHold) sin(state.shakePhase) * 2.2f * s else 0f
        val bounceY = -sin(state.headBounce * PI.toFloat()) * 4.8f * s
        val breathY = sin(state.breathPhase) * 1.0f * s
        val cellW = atlas.width / 5
        val cellH = atlas.height / 2

        // Frame index mapping for 5x2 atlas:
        // 0=standing, 1=blink, 2=wave, 3=jump, 4=sit/curled, 5=work/think, 6=lookLeft, 7=lookRight, 8=run, 9=annoyed
        val frameIdx = when {
            state.annoyed && config.annoyedOnDeleteHold -> 9
            state.headBounce > 0.42f -> when (config.pose) {
                MascotPose.STRETCH -> 3
                MascotPose.SITTING, MascotPose.LYING -> 2
                MascotPose.CURLED -> 5
                else -> 2
            }
            config.pose == MascotPose.SITTING || config.pose == MascotPose.CURLED || config.pose == MascotPose.LYING -> 4
            config.pose == MascotPose.STRETCH -> 8
            state.blinkProgress > 0.65f -> 1
            config.eyeTrackingEnabled && state.lookX < -0.35f -> 6
            config.eyeTrackingEnabled && state.lookX > 0.35f -> 7
            state.idleMs > 3800f -> 5
            else -> 0
        }

        val col = frameIdx % 5
        val row = frameIdx / 5
        srcRect.set(col * cellW, row * cellH, (col + 1) * cellW, (row + 1) * cellH)

        val drawH = 68f * s
        val drawW = drawH * (cellW.toFloat() / cellH.toFloat())
        val cx = anchorX + shakeX
        val footY = anchorY + (if (config.pose == MascotPose.PEEKING) 36f else 18f) * s + bounceY + breathY

        canvas.save()
        if (config.pose == MascotPose.PEEKING) {
            canvas.clipRect(cx - drawW * 0.7f, footY - drawH * 1.15f, cx + drawW * 0.7f, anchorY + 2f * s)
        } else if (config.pose == MascotPose.LYING) {
            canvas.rotate(-14f, cx, footY - drawH * 0.25f)
        }
        rect.set(cx - drawW * 0.5f, footY - drawH, cx + drawW * 0.5f, footY)
        canvas.drawBitmap(atlas, srcRect, rect, spritePaint)
        canvas.restore()

        if (state.annoyed && config.annoyedOnDeleteHold) {
            drawAngerMark(canvas, cx + drawW * 0.34f, footY - drawH * 0.86f, 5.5f * s, state.shakePhase)
        }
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
        s: Float
    ) {
        val midX = (shoulderX + tipX) * 0.5f + if (extended) (if (isLeft) -10f else 10f) * s else 0f
        val midY = (shoulderY + tipY) * 0.5f - if (extended) 8f * s else 0f
        armPath.reset()
        armPath.moveTo(shoulderX, shoulderY)
        armPath.quadTo(midX, midY, tipX, tipY)

        if (isLightBody) {
            strokePaint.color = 0x26000000
            strokePaint.strokeWidth = width + 2.0f * s
            canvas.drawPath(armPath, strokePaint)
        }
        strokePaint.color = bodyColor
        strokePaint.strokeWidth = width
        strokePaint.alpha = 255
        canvas.drawPath(armPath, strokePaint)

        // Detailed cute paw tip + toe beans!
        paint.style = Paint.Style.FILL
        paint.color = bodyColor
        canvas.drawCircle(tipX, tipY, width * 0.56f, paint)
        paint.color = if (extended) padColor else if (isLightBody) padColor else 0x55FFFFFF
        paint.alpha = if (extended) 235 else 160
        canvas.drawCircle(tipX, tipY + 0.8f * s, width * 0.25f, paint)
        canvas.drawCircle(tipX - 2.6f * s, tipY - 2.2f * s, width * 0.11f, paint)
        canvas.drawCircle(tipX, tipY - 3.0f * s, width * 0.11f, paint)
        canvas.drawCircle(tipX + 2.6f * s, tipY - 2.2f * s, width * 0.11f, paint)
        paint.alpha = 255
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
            MascotSpecies.CAT, MascotSpecies.NANBAO, MascotSpecies.KINH_DEN, MascotSpecies.CUSTOM_IMAGE -> {
                drawRoundedEar(canvas, cx - 19f * s, cy - 2f * s, cx - 16f * s, cy - 25f * s, cx - 4f * s, cy - 11f * s, body, inner, s, isLightBody, contourColor)
                drawRoundedEar(canvas, cx + 19f * s, cy - 2f * s, cx + 16f * s, cy - 25f * s, cx + 4f * s, cy - 11f * s, body, inner, s, isLightBody, contourColor)
            }
            MascotSpecies.BUNNY -> {
                // Tall slightly tilted bunny ears
                for (dir in listOf(-1f, 1f)) {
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
                for (dir in listOf(-1f, 1f)) {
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
                for (dir in listOf(-1f, 1f)) {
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
            for (dir in listOf(-1f, 1f)) {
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

        // Soft rosy cheeks + tiny specular highlight
        if (config.showCheeks) {
            paint.style = Paint.Style.FILL
            paint.color = config.cheekColor
            paint.alpha = 185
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
            MascotSpecies.CAT, MascotSpecies.NANBAO, MascotSpecies.KINH_DEN, MascotSpecies.CUSTOM_IMAGE -> {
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
                for (dir in listOf(-1f, 1f)) {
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
}
