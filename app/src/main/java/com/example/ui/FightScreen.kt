package com.example.ui

import android.media.MediaPlayer
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.graphics.BitmapFactory
import com.example.game.BattleState
import com.example.game.FightMode
import com.example.game.FightRegistries
import com.example.game.FighterRenderer.drawEffects
import com.example.game.FighterRenderer.drawFighter
import com.example.game.FighterRenderer.drawStageBackground
import com.example.game.InputState
import com.example.game.LoadedSpriteSheet
import com.example.ui.components.Ps2TouchControls
import com.example.ui.theme.ArcadeGold
import com.example.ui.theme.CrimsonStrike
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.TekoFontFamily
import kotlin.math.roundToInt
import kotlin.random.Random

@Composable
fun FightScreen(
    battle: BattleState,
    p1Sheet: LoadedSpriteSheet?,
    p2Sheet: LoadedSpriteSheet?,
    remoteStageBitmap: ImageBitmap?,
    musicMuted: Boolean,
    postMatchSummary: String?,
    onStepFrame: (InputState, Float) -> Unit,
    onToggleMute: () -> Unit,
    onExitToLobby: () -> Unit,
) {
    val context = LocalContext.current
    val stage = FightRegistries.getStageById(battle.stageId)
    val p1Def = FightRegistries.getCharacterById(battle.p1.charId)
    val p2Def = FightRegistries.getCharacterById(battle.p2.charId)
    val textMeasurer = rememberTextMeasurer()

    // Fallback stage drawable decoded once into ImageBitmap for zero-flicker Canvas rendering
    val fallbackStageBitmap = remember(stage.fallbackDrawableRes) {
        stage.fallbackDrawableRes?.let { resId ->
            try {
                BitmapFactory.decodeResource(context.resources, resId)?.asImageBitmap()
            } catch (_: Exception) {
                null
            }
        }
    }

    // Optional looping stage music (silently ignored when musicUrl is empty "")
    DisposableEffect(stage.musicUrl, musicMuted) {
        var player: MediaPlayer? = null
        if (stage.musicUrl.isNotBlank()) {
            try {
                player = MediaPlayer().apply {
                    setDataSource(stage.musicUrl)
                    isLooping = true
                    setVolume(if (musicMuted) 0f else 0.55f, if (musicMuted) 0f else 0.55f)
                    prepareAsync()
                    setOnPreparedListener { it.start() }
                }
            } catch (_: Exception) {
                player?.release()
                player = null
            }
        }
        onDispose {
            try {
                player?.stop()
                player?.release()
            } catch (_: Exception) {
            }
        }
    }

    var input by remember { mutableStateOf(InputState()) }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        try { focusRequester.requestFocus() } catch (_: Exception) {}
        var lastNanos = 0L
        while (true) {
            withFrameNanos { nanos ->
                if (lastNanos != 0L) {
                    val dt = ((nanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    onStepFrame(input, dt)
                }
                lastNanos = nanos
            }
        }
    }

    val shakeX = if (battle.screenShake > 0.1f) ((Random.nextFloat() - 0.5f) * battle.screenShake * 2f).roundToInt() else 0
    val shakeY = if (battle.screenShake > 0.1f) ((Random.nextFloat() - 0.5f) * battle.screenShake * 1.4f).roundToInt() else 0

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianVoid)
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { ev ->
                val down = ev.type == KeyEventType.KeyDown
                val up = ev.type == KeyEventType.KeyUp
                if (!down && !up) return@onPreviewKeyEvent false
                when (ev.key) {
                    Key.A, Key.DirectionLeft -> { input = input.copy(left = down); true }
                    Key.D, Key.DirectionRight -> { input = input.copy(right = down); true }
                    Key.W, Key.DirectionUp -> { input = input.copy(up = down); true }
                    Key.S, Key.DirectionDown -> { input = input.copy(down = down); true }
                    Key.J -> { input = input.copy(attack1 = down); true }
                    Key.K -> { input = input.copy(attack2 = down); true }
                    Key.L -> { input = input.copy(special = down); true }
                    else -> false
                }
            }
    ) {
        // 2D Fighting Canvas
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .offset { IntOffset(shakeX, shakeY) }
        ) {
            drawStageBackground(stage, remoteStageBitmap, fallbackStageBitmap)
            drawFighter(
                fighter = battle.p1,
                def = p1Def,
                groundYRatio = stage.groundY,
                sheet = p1Sheet,
                useAltPalette = false,
            )
            drawFighter(
                fighter = battle.p2,
                def = p2Def,
                groundYRatio = stage.groundY,
                sheet = p2Sheet,
                useAltPalette = battle.p1.charId == battle.p2.charId, // Alternate palette on mirror match!
            )
            drawEffects(battle, stage.groundY, textMeasurer)
        }

        // Top Arcade HUD
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .safeDrawingPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // P1 Health & Energy
                FighterHudSide(
                    name = battle.p1.name,
                    hp = battle.p1.hp,
                    trailingHp = battle.p1.trailingHp,
                    maxHp = battle.p1.stats.maxHp.toFloat(),
                    energy = battle.p1.energy,
                    roundsWon = battle.p1RoundsWon,
                    totalWinsNeeded = if (battle.mode == FightMode.SURVIVAL) 1 else 2,
                    barColor = CrimsonStrike,
                    alignRight = false,
                    modifier = Modifier.weight(1f),
                )

                // Central 60s Timer
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Surface(
                        color = Color(0xCC0C0A12),
                        border = BorderStroke(2.dp, ArcadeGold),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Text(
                            text = "%02d".format(battle.roundTimer.toInt().coerceIn(0, 99)),
                            fontFamily = TekoFontFamily,
                            fontSize = 36.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (battle.roundTimer <= 10f) CrimsonStrike else ArcadeGold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 0.dp),
                        )
                    }
                    Text(
                        text = stage.name.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                    )
                }

                // P2 Health & Energy
                FighterHudSide(
                    name = battle.p2.name,
                    hp = battle.p2.hp,
                    trailingHp = battle.p2.trailingHp,
                    maxHp = battle.p2.stats.maxHp.toFloat(),
                    energy = battle.p2.energy,
                    roundsWon = battle.p2RoundsWon,
                    totalWinsNeeded = if (battle.mode == FightMode.SURVIVAL) 1 else 2,
                    barColor = ElectricCyan,
                    alignRight = true,
                    modifier = Modifier.weight(1f),
                )

                // Discreet utility controls (Mute & Exit)
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    IconButton(onClick = onExitToLobby, modifier = Modifier.testTag("fight_exit_button")) {
                        Icon(Icons.Default.Close, contentDescription = "Salir al Lobby", tint = Color.White)
                    }
                    if (stage.musicUrl.isNotBlank()) {
                        IconButton(onClick = onToggleMute, modifier = Modifier.testTag("fight_mute_button")) {
                            Icon(
                                imageVector = if (musicMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                                contentDescription = "Silenciar música",
                                tint = ArcadeGold,
                            )
                        }
                    }
                }
            }
        }

        // Dramatic Center Round / K.O. / Victory Banner
        AnimatedVisibility(
            visible = battle.bannerText.isNotBlank(),
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center),
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Surface(
                    color = Color(0xBB0B0812),
                    border = BorderStroke(2.dp, ArcadeGold),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text(
                        text = battle.bannerText,
                        style = MaterialTheme.typography.displayLarge,
                        color = ArcadeGold,
                        modifier = Modifier.padding(horizontal = 28.dp, vertical = 6.dp),
                    )
                }
                if (!postMatchSummary.isNullOrBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Surface(color = Color(0xDD14111C), shape = RoundedCornerShape(8.dp)) {
                        Text(
                            text = postMatchSummary,
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        }

        // Bottom: Translucent PS2 Touch Controls
        Ps2TouchControls(
            energyPct = battle.p1.energy,
            onInputChange = { transform -> input = input.transform() },
            modifier = Modifier.align(Alignment.BottomCenter).safeDrawingPadding(),
        )
    }
}

@Composable
private fun FighterHudSide(
    name: String,
    hp: Float,
    trailingHp: Float,
    maxHp: Float,
    energy: Float,
    roundsWon: Int,
    totalWinsNeeded: Int,
    barColor: Color,
    alignRight: Boolean,
    modifier: Modifier = Modifier,
) {
    val hpFrac = (hp / maxHp.coerceAtLeast(1f)).coerceIn(0f, 1f)
    val trailFrac = (trailingHp / maxHp.coerceAtLeast(1f)).coerceIn(0f, 1f)
    val engFrac = (energy / 100f).coerceIn(0f, 1f)

    Column(
        modifier = modifier,
        horizontalAlignment = if (alignRight) Alignment.End else Alignment.Start,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = if (alignRight) Arrangement.End else Arrangement.Start,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (alignRight) {
                RoundPips(roundsWon, totalWinsNeeded, barColor)
                Spacer(Modifier.width(8.dp))
                Text(name, style = MaterialTheme.typography.titleLarge, color = Color.White)
            } else {
                Text(name, style = MaterialTheme.typography.titleLarge, color = Color.White)
                Spacer(Modifier.width(8.dp))
                RoundPips(roundsWon, totalWinsNeeded, barColor)
            }
        }

        // Tekken-style Health Bar with yellow trailing damage bar
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(16.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(Color(0xBB09070F)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(trailFrac)
                    .height(16.dp)
                    .align(if (alignRight) Alignment.CenterEnd else Alignment.CenterStart)
                    .background(Color(0xAAFFD54F)),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth(hpFrac)
                    .height(16.dp)
                    .align(if (alignRight) Alignment.CenterEnd else Alignment.CenterStart)
                    .background(
                        Brush.horizontalGradient(
                            if (alignRight) listOf(barColor.copy(alpha = 0.7f), barColor)
                            else listOf(barColor, barColor.copy(alpha = 0.7f))
                        )
                    ),
            )
        }

        Spacer(Modifier.height(3.dp))
        // Energy Bar (5 hits = 100%)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (!alignRight) {
                Text(
                    "${energy.toInt()}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (energy >= 100f) ArcadeGold else Color.White,
                )
            }
            Box(
                modifier = Modifier
                    .width(120.dp)
                    .height(7.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Color(0x9909070F)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(engFrac)
                        .height(7.dp)
                        .align(if (alignRight) Alignment.CenterEnd else Alignment.CenterStart)
                        .background(if (energy >= 100f) ArcadeGold else ElectricCyan),
                )
            }
            if (alignRight) {
                Text(
                    "${energy.toInt()}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (energy >= 100f) ArcadeGold else Color.White,
                )
            }
        }
    }
}

@Composable
private fun RoundPips(won: Int, total: Int, color: Color) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(total) { i ->
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(if (i < won) ArcadeGold else Color(0x55FFFFFF)),
            )
        }
    }
}
