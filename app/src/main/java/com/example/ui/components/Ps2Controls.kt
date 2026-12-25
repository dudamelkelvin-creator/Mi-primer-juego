package com.example.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.game.InputState
import com.example.ui.theme.ArcadeGold
import com.example.ui.theme.CrimsonStrike
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.TekoFontFamily

/**
 * Translucent PlayStation 2 style touch controls for landscape fighting combat.
 * Supports simultaneous hold-to-move/block and quick action strikes.
 */
@Composable
fun Ps2TouchControls(
    energyPct: Float,
    onInputChange: (InputState.() -> InputState) -> Unit,
    modifier: Modifier = Modifier,
) {
    val specialReady = energyPct >= 100f
    val pulseTransition = rememberInfiniteTransition(label = "special_pulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.72f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(420), RepeatMode.Reverse),
        label = "pulse_alpha",
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Bottom,
    ) {
        // LEFT: Translucent PS2 D-Pad
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.testTag("ps2_dpad"),
        ) {
            DpadKey(
                icon = Icons.Default.KeyboardArrowUp,
                desc = "Saltar",
                tag = "btn_dpad_up",
                onPressChanged = { held -> onInputChange { copy(up = held) } },
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                DpadKey(
                    icon = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    desc = "Izquierda",
                    tag = "btn_dpad_left",
                    onPressChanged = { held -> onInputChange { copy(left = held) } },
                )
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color(0x4012101A))
                        .border(1.dp, Color(0x44FFFFFF), CircleShape)
                )
                DpadKey(
                    icon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    desc = "Derecha",
                    tag = "btn_dpad_right",
                    onPressChanged = { held -> onInputChange { copy(right = held) } },
                )
            }
            DpadKey(
                icon = Icons.Default.KeyboardArrowDown,
                desc = "Agacharse / Bloquear",
                tag = "btn_dpad_down",
                onPressChanged = { held -> onInputChange { copy(down = held) } },
            )
        }

        // RIGHT: Translucent PS2 Action Buttons
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Bottom,
            modifier = Modifier.testTag("ps2_actions"),
        ) {
            Ps2ActionButton(
                symbol = "□",
                subLabel = "BÁS 1",
                size = 58.dp,
                tint = ElectricCyan,
                tag = "btn_attack_1",
                onPressChanged = { held -> onInputChange { copy(attack1 = held) } },
            )
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Ps2ActionButton(
                    symbol = "△",
                    subLabel = "BÁS 2",
                    size = 58.dp,
                    tint = CrimsonStrike,
                    tag = "btn_attack_2",
                    onPressChanged = { held -> onInputChange { copy(attack2 = held) } },
                )
                Ps2SpecialButton(
                    ready = specialReady,
                    pulseAlpha = if (specialReady) pulseAlpha else 0.45f,
                    onPressChanged = { held -> onInputChange { copy(special = held) } },
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
        }
    }
}

@Composable
private fun DpadKey(
    icon: ImageVector,
    desc: String,
    tag: String,
    onPressChanged: (Boolean) -> Unit,
) {
    var pressed by remember { mutableStateOf(false) }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(50.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (pressed) Color(0xAA00E5FF) else Color(0x55110F18))
            .border(
                width = 1.5.dp,
                color = if (pressed) Color.White else Color(0x66FFFFFF),
                shape = RoundedCornerShape(10.dp),
            )
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        onPressChanged(true)
                        try {
                            tryAwaitRelease()
                        } finally {
                            pressed = false
                            onPressChanged(false)
                        }
                    }
                )
            }
            .testTag(tag),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = desc,
            tint = if (pressed) Color(0xFF0A080F) else Color(0xDDFFFFFF),
            modifier = Modifier.size(30.dp),
        )
    }
}

@Composable
private fun Ps2ActionButton(
    symbol: String,
    subLabel: String,
    size: Dp,
    tint: Color,
    tag: String,
    onPressChanged: (Boolean) -> Unit,
) {
    var pressed by remember { mutableStateOf(false) }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(if (pressed) tint.copy(alpha = 0.85f) else Color(0x6612101A))
            .border(2.dp, if (pressed) Color.White else tint.copy(alpha = 0.85f), CircleShape)
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        onPressChanged(true)
                        try {
                            tryAwaitRelease()
                        } finally {
                            pressed = false
                            onPressChanged(false)
                        }
                    }
                )
            }
            .testTag(tag),
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = symbol,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = if (pressed) Color(0xFF0A080F) else tint,
            )
            Text(
                text = subLabel,
                fontFamily = TekoFontFamily,
                fontSize = 11.sp,
                color = Color.White,
            )
        }
    }
}

@Composable
private fun Ps2SpecialButton(
    ready: Boolean,
    pulseAlpha: Float,
    onPressChanged: (Boolean) -> Unit,
) {
    var pressed by remember { mutableStateOf(false) }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(64.dp)
            .alpha(if (ready) pulseAlpha else 0.50f)
            .clip(CircleShape)
            .background(
                when {
                    pressed && ready -> ArcadeGold
                    ready -> Color(0xAA4A3200)
                    else -> Color(0x5512101A)
                }
            )
            .border(
                width = if (ready) 2.5.dp else 1.5.dp,
                color = if (ready) ArcadeGold else Color(0x66FFFFFF),
                shape = CircleShape,
            )
            .pointerInput(ready) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        onPressChanged(true)
                        try {
                            tryAwaitRelease()
                        } finally {
                            pressed = false
                            onPressChanged(false)
                        }
                    }
                )
            }
            .testTag("btn_special"),
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = Icons.Default.Bolt,
                contentDescription = "Ataque Especial",
                tint = if (pressed && ready) Color(0xFF0A080F) else if (ready) ArcadeGold else Color(0xAAFFFFFF),
                modifier = Modifier.size(22.dp),
            )
            Text(
                text = if (ready) "¡ESP!" else "ESP",
                fontFamily = TekoFontFamily,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = if (pressed && ready) Color(0xFF0A080F) else Color.White,
            )
        }
    }
}
