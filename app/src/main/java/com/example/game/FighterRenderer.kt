package com.example.game

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.sp
import com.example.ui.theme.ArcadeGold
import com.example.ui.theme.CrimsonStrike
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.TekoFontFamily
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

object FighterRenderer {

    private val P2_ALT_COLOR_FILTER = ColorFilter.colorMatrix(
        ColorMatrix().apply {
            setToRotateBlue(120f)
        }
    )

    fun DrawScope.drawStageBackground(
        stage: StageDefinition,
        remoteStageBitmap: ImageBitmap?,
        fallbackStageBitmap: ImageBitmap?,
    ) {
        val w = size.width
        val h = size.height
        val groundPx = h * stage.groundY

        val bg = remoteStageBitmap ?: fallbackStageBitmap
        if (bg != null) {
            // Cover crop preserving aspect ratio
            val imgRatio = bg.width.toFloat() / bg.height.toFloat().coerceAtLeast(1f)
            val viewRatio = w / h.coerceAtLeast(1f)
            val srcW: Int
            val srcH: Int
            val srcX: Int
            val srcY: Int
            if (imgRatio > viewRatio) {
                srcH = bg.height
                srcW = (bg.height * viewRatio).toInt()
                srcX = (bg.width - srcW) / 2
                srcY = 0
            } else {
                srcW = bg.width
                srcH = (bg.width / viewRatio).toInt()
                srcX = 0
                srcY = (bg.height - srcH) / 2
            }
            drawImage(
                image = bg,
                srcOffset = IntOffset(srcX, srcY),
                srcSize = IntSize(srcW, srcH),
                dstOffset = IntOffset.Zero,
                dstSize = IntSize(w.roundToInt(), h.roundToInt()),
            )
            // Subtle bottom atmospheric vignette for crisp character contrast
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0x55000000), Color.Transparent, Color(0x66000000)),
                    startY = 0f,
                    endY = h,
                )
            )
        } else {
            // Clean dojo gradient fallback
            drawRect(
                brush = Brush.verticalGradient(stage.fallbackGradient)
            )
            // Wooden dojo floor
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFF4B2B1E), Color(0xFF281610), Color(0xFF160B08)),
                    startY = groundPx - h * 0.08f,
                    endY = h,
                ),
                topLeft = Offset(0f, groundPx - h * 0.08f),
                size = Size(w, h - (groundPx - h * 0.08f)),
            )
            // Lantern glow
            for (i in 1..4) {
                val lx = w * (i / 5f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0x66FF5252), Color.Transparent),
                        center = Offset(lx, h * 0.25f),
                        radius = w * 0.12f,
                    ),
                    center = Offset(lx, h * 0.25f),
                    radius = w * 0.12f,
                )
            }
        }

        // Crisp subtle ground line
        drawLine(
            color = Color(0x44FFFFFF),
            start = Offset(0f, groundPx),
            end = Offset(w, groundPx),
            strokeWidth = 2f,
        )
    }

    fun DrawScope.drawFighter(
        fighter: FighterState,
        def: FighterDefinition,
        groundYRatio: Float,
        sheet: LoadedSpriteSheet?,
        useAltPalette: Boolean,
    ) {
        val w = size.width
        val h = size.height
        val footX = fighter.xNorm * w
        val footY = h * groundYRatio - fighter.yNorm * h

        // Ground shadow scales down when airborne
        val shadowScale = (1f - fighter.yNorm * 1.4f).coerceIn(0.35f, 1f)
        drawOval(
            color = Color(0x88000000),
            topLeft = Offset(footX - h * 0.11f * shadowScale, h * groundYRatio - h * 0.018f),
            size = Size(h * 0.22f * shadowScale, h * 0.036f * shadowScale),
        )

        // Full energy aura pulse
        if (fighter.energy >= 100f) {
            val pulse = 0.5f + 0.5f * sin(fighter.animTime * 10f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        ArcadeGold.copy(alpha = 0.35f + pulse * 0.25f),
                        def.accentColor.copy(alpha = 0.12f),
                        Color.Transparent,
                    ),
                    center = Offset(footX, footY - h * 0.22f),
                    radius = h * (0.28f + pulse * 0.04f),
                ),
                center = Offset(footX, footY - h * 0.22f),
                radius = h * (0.28f + pulse * 0.04f),
            )
        }

        val frame = sheet?.getFrame(fighter.animRow, fighter.frameIndex)
        if (sheet != null && frame != null) {
            drawSpriteFrame(
                sheet = sheet,
                frame = frame,
                footX = footX,
                footY = footY,
                targetHeight = h * 0.44f,
                facing = fighter.facing,
                colorFilter = when {
                    fighter.hitFlashTimer > 0f -> ColorFilter.tint(Color(0x99FFFFFF))
                    useAltPalette -> P2_ALT_COLOR_FILTER
                    else -> null
                },
            )
        } else {
            drawArticulatedFallbackFighter(
                fighter = fighter,
                def = def,
                footX = footX,
                footY = footY,
                height = h * 0.40f,
                useAltPalette = useAltPalette,
            )
        }

        // Blue hexagonal shield when blocking
        if (fighter.blocking || fighter.blockFlashTimer > 0f) {
            val shieldX = footX + fighter.facing * h * 0.11f
            val shieldY = footY - (if (fighter.crouching) h * 0.15f else h * 0.23f)
            val shieldR = h * 0.105f
            val alpha = if (fighter.blockFlashTimer > 0f) 0.92f else 0.55f
            drawHexShield(Offset(shieldX, shieldY), shieldR, ElectricCyan.copy(alpha = alpha))
        }

        // Special attack energy wave
        if (fighter.activeAttack == ActiveAttackType.SPECIAL && fighter.attackTimer > 0.12f) {
            val progress = (fighter.attackTimer / fighter.activeAttack.duration).coerceIn(0f, 1f)
            val beamX = footX + fighter.facing * h * (0.14f + progress * 0.34f)
            val beamY = footY - h * 0.23f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color.White, ArcadeGold, def.fallbackColor.copy(alpha = 0f)),
                    center = Offset(beamX, beamY),
                    radius = h * (0.12f + progress * 0.08f),
                ),
                center = Offset(beamX, beamY),
                radius = h * (0.12f + progress * 0.08f),
            )
        }
    }

    private fun DrawScope.drawSpriteFrame(
        sheet: LoadedSpriteSheet,
        frame: SpriteFrame,
        footX: Float,
        footY: Float,
        targetHeight: Float,
        facing: Int,
        colorFilter: ColorFilter?,
    ) {
        // Use ONE uniform scale derived from the standing IDLE row so crouching, jumping,
        // and attacking animations stay strictly proportional without ballooning or shrinking.
        val scale = targetHeight / sheet.referenceHeight.coerceAtLeast(1f)
        val dstW = (frame.width * scale).roundToInt().coerceAtLeast(1)
        val dstH = (frame.height * scale).roundToInt().coerceAtLeast(1)

        // Lock planted feet/stance center horizontally to footX and bottom opaque edge to footY
        val offsetX = (-frame.anchorXInCropped * scale).roundToInt()
        val offsetY = -dstH

        withTransform({
            translate(left = footX, top = footY)
            scale(scaleX = if (facing >= 0) 1f else -1f, scaleY = 1f, pivot = Offset.Zero)
        }) {
            drawImage(
                image = frame.bitmap,
                srcOffset = IntOffset.Zero,
                srcSize = IntSize(frame.width, frame.height),
                dstOffset = IntOffset(offsetX, offsetY),
                dstSize = IntSize(dstW, dstH),
                colorFilter = colorFilter,
                filterQuality = androidx.compose.ui.graphics.FilterQuality.Low,
            )
        }
    }

    private fun DrawScope.drawArticulatedFallbackFighter(
        fighter: FighterState,
        def: FighterDefinition,
        footX: Float,
        footY: Float,
        height: Float,
        useAltPalette: Boolean,
    ) {
        val primary = when {
            fighter.hitFlashTimer > 0f -> Color.White
            useAltPalette -> Color(0xFF00B8D4)
            else -> def.fallbackColor
        }
        val accent = if (useAltPalette) Color(0xFFFFEA00) else def.accentColor
        val skin = Color(0xFFE0B496)
        val pants = if (useAltPalette) Color(0xFF1A237E) else Color(0xFF1E1B24)

        val t = fighter.animTime
        val phase = sin(t * when (fighter.animRow) {
            AnimRow.RUN -> 16f
            AnimRow.WALK, AnimRow.WALK_BACK -> 9f
            AnimRow.IDLE -> 4f
            else -> 6f
        })

        val crouchScale = if (fighter.crouching || fighter.animRow == AnimRow.CROUCH_BLOCK) 0.76f else 1f
        val lean = when (fighter.animRow) {
            AnimRow.RUN -> 14f
            AnimRow.HITSTUN -> -16f
            AnimRow.ATTACK_1, AnimRow.ATTACK_2 -> 12f
            AnimRow.SPECIAL_ATTACK -> 18f
            AnimRow.DEFEAT -> -65f
            else -> 2f
        }

        val punchExt = when (fighter.activeAttack) {
            ActiveAttackType.ATTACK_1 -> if (fighter.attackTimer in 0.08f..0.22f) 0.25f else 0.08f
            ActiveAttackType.ATTACK_2 -> if (fighter.attackTimer in 0.12f..0.30f) 0.30f else 0.06f
            ActiveAttackType.SPECIAL -> 0.34f
            else -> 0.07f + phase * 0.015f
        }
        val kickExt = when (fighter.activeAttack) {
            ActiveAttackType.ATTACK_2, ActiveAttackType.CROUCH_ATTACK -> 0.24f
            else -> 0f
        }

        withTransform({
            translate(left = footX, top = footY)
            scale(scaleX = if (fighter.facing >= 0) 1f else -1f, scaleY = 1f, pivot = Offset.Zero)
            rotate(degrees = lean, pivot = Offset(0f, -height * 0.15f))
        }) {
            val h = height * crouchScale
            val hipY = -h * 0.44f
            val shoulderY = -h * 0.76f
            val headY = -h * 0.90f
            val stride = when (fighter.animRow) {
                AnimRow.WALK, AnimRow.WALK_BACK -> phase * h * 0.16f
                AnimRow.RUN -> phase * h * 0.25f
                else -> h * 0.11f
            }

            // Back leg
            drawLine(
                color = pants.copy(alpha = 0.85f),
                start = Offset(-h * 0.04f, hipY),
                end = Offset(-stride, -h * 0.02f),
                strokeWidth = h * 0.115f,
                cap = StrokeCap.Round,
            )
            // Front leg (or kick!)
            val fLegEndX = if (kickExt > 0f) h * kickExt * 2.2f else stride
            val fLegEndY = if (kickExt > 0f) hipY + h * 0.04f else -h * 0.02f
            drawLine(
                color = pants,
                start = Offset(h * 0.04f, hipY),
                end = Offset(fLegEndX, fLegEndY),
                strokeWidth = h * 0.12f,
                cap = StrokeCap.Round,
            )
            // Boot / ankle wrap accents
            drawCircle(accent, radius = h * 0.055f, center = Offset(fLegEndX, fLegEndY))

            // Torso / martial arts gi or athletic vest
            drawRoundRect(
                color = primary,
                topLeft = Offset(-h * 0.12f, shoulderY),
                size = Size(h * 0.24f, hipY - shoulderY + h * 0.06f),
                cornerRadius = CornerRadius(h * 0.06f, h * 0.06f),
            )
            // Belt / sash
            drawRect(
                color = accent,
                topLeft = Offset(-h * 0.125f, hipY - h * 0.03f),
                size = Size(h * 0.25f, h * 0.05f),
            )

            // Head & headband
            drawCircle(color = skin, radius = h * 0.105f, center = Offset(0f, headY))
            drawRect(
                color = accent,
                topLeft = Offset(-h * 0.105f, headY - h * 0.04f),
                size = Size(h * 0.21f, h * 0.045f),
            )
            // Flowing headband tail
            drawLine(
                color = accent,
                start = Offset(-h * 0.10f, headY - h * 0.02f),
                end = Offset(-h * 0.25f, headY + phase * h * 0.05f),
                strokeWidth = h * 0.035f,
                cap = StrokeCap.Round,
            )

            // Guarding/punching arm + boxing glove/wrap
            val guardRaise = if (fighter.blocking) -h * 0.09f else 0f
            val armEnd = Offset(h * (0.14f + punchExt * 1.4f), shoulderY + h * 0.09f + guardRaise)
            drawLine(
                color = skin,
                start = Offset(h * 0.06f, shoulderY + h * 0.05f),
                end = armEnd,
                strokeWidth = h * 0.085f,
                cap = StrokeCap.Round,
            )
            drawCircle(
                color = if (fighter.activeAttack == ActiveAttackType.SPECIAL) ArcadeGold else primary,
                radius = h * 0.072f,
                center = armEnd,
            )
            // Victory raise
            if (fighter.animRow == AnimRow.VICTORY) {
                drawLine(
                    color = skin,
                    start = Offset(-h * 0.06f, shoulderY + h * 0.05f),
                    end = Offset(-h * 0.14f, shoulderY - h * 0.25f),
                    strokeWidth = h * 0.08f,
                    cap = StrokeCap.Round,
                )
            }
        }
    }

    private fun DrawScope.drawHexShield(center: Offset, radius: Float, color: Color) {
        val path = Path()
        for (i in 0 until 6) {
            val angle = (i * 60.0 - 30.0) * PI / 180.0
            val px = center.x + cos(angle).toFloat() * radius
            val py = center.y + sin(angle).toFloat() * radius
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()
        drawPath(path, color = color.copy(alpha = color.alpha * 0.28f))
        drawPath(path, color = color, style = Stroke(width = 4f))
    }

    fun DrawScope.drawEffects(
        battle: BattleState,
        groundYRatio: Float,
        textMeasurer: TextMeasurer,
    ) {
        val w = size.width
        val h = size.height
        val groundPx = h * groundYRatio

        battle.sparks.forEach { s ->
            val a = (s.life / s.maxLife).coerceIn(0f, 1f)
            val color = when {
                s.isBlock -> ElectricCyan.copy(alpha = a)
                s.isSpecial -> ArcadeGold.copy(alpha = a)
                else -> Color(0xFFFFD54F).copy(alpha = a)
            }
            val cx = s.xNorm * w
            val cy = groundPx - s.yNorm * h
            drawCircle(color = color, radius = (if (s.isSpecial) 7f else 4.5f) * a + 1.5f, center = Offset(cx, cy))
        }

        battle.floatingNumbers.forEach { n ->
            val a = (n.life / n.maxLife).coerceIn(0f, 1f)
            val color = when {
                n.isBlock -> ElectricCyan.copy(alpha = a)
                n.isSpecial -> ArcadeGold.copy(alpha = a)
                else -> CrimsonStrike.copy(alpha = a)
            }
            val layout = textMeasurer.measure(
                text = n.text,
                style = TextStyle(
                    fontFamily = TekoFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = if (n.isSpecial) 26.sp else 20.sp,
                    color = color,
                )
            )
            drawText(
                textLayoutResult = layout,
                topLeft = Offset(
                    x = (n.xNorm * w - layout.size.width / 2f).coerceIn(4f, w - layout.size.width - 4f),
                    y = (groundPx - n.yNorm * h - layout.size.height / 2f).coerceIn(4f, h - layout.size.height - 4f),
                )
            )
        }
    }
}
