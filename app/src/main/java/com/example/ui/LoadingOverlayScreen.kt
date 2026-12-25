package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.game.FightRegistries
import com.example.ui.theme.ArcadeGold
import com.example.ui.theme.CrimsonStrike
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.TextSecondary

/**
 * Modular loading & matchmaking wait screen backed by LOADING_SCREENS_REGISTRY.
 * Supports:
 * 1) Rank matchmaking search with timer + Cancel button
 * 2) Friendly invite waiting for [Friend Name] + Cancel invitation button
 * 3) Battle preload transition for all modes
 */
@Composable
fun LoadingOverlayScreen(
    kind: LoadingOverlayKind,
    waitSeconds: Int,
    friendName: String,
    stageName: String,
    onCancel: () -> Unit,
) {
    val activeScreen = FightRegistries.getActiveLoadingScreen()
    val fallbackRes = activeScreen.fallbackDrawableRes
    val previewPainter = if (LocalInspectionMode.current && fallbackRes != null) {
        painterResource(fallbackRes)
    } else null

    val minutes = waitSeconds / 60
    val seconds = waitSeconds % 60
    val formattedTime = "%02d:%02d".format(minutes, seconds)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(activeScreen.fallbackGradient))
    ) {
        AsyncImage(
            model = activeScreen.imageUrl.ifBlank { fallbackRes },
            contentDescription = activeScreen.name,
            placeholder = previewPainter,
            error = fallbackRes?.let { painterResource(it) },
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        // Translucent dark overlay for sharp legibility
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xC209070F))
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            CircularProgressIndicator(
                color = when (kind) {
                    LoadingOverlayKind.RANK_SEARCH -> CrimsonStrike
                    LoadingOverlayKind.FRIENDLY_WAIT -> ElectricCyan
                    LoadingOverlayKind.BATTLE_LOAD -> ArcadeGold
                },
                strokeWidth = 4.dp,
                modifier = Modifier.size(54.dp),
            )
            Spacer(modifier = Modifier.height(18.dp))

            val headline = when (kind) {
                LoadingOverlayKind.RANK_SEARCH -> "Buscando oponente..."
                LoadingOverlayKind.FRIENDLY_WAIT -> "Esperando respuesta de $friendName..."
                LoadingOverlayKind.BATTLE_LOAD -> "Cargando batalla..."
            }
            Text(
                text = headline,
                style = MaterialTheme.typography.headlineLarge,
                color = Color.White,
            )

            Spacer(modifier = Modifier.height(6.dp))
            val subtitle = when (kind) {
                LoadingOverlayKind.RANK_SEARCH -> "Cola Rank • Tiempo de espera: $formattedTime"
                LoadingOverlayKind.FRIENDLY_WAIT -> "Sala privada Amistoso • $formattedTime"
                LoadingOverlayKind.BATTLE_LOAD -> "Escenario: $stageName • Precargando sprites..."
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.titleMedium,
                color = TextSecondary,
            )

            if (kind != LoadingOverlayKind.BATTLE_LOAD) {
                Spacer(modifier = Modifier.height(22.dp))
                Surface(
                    color = Color(0x33000000),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    OutlinedButton(
                        onClick = onCancel,
                        border = BorderStroke(1.5.dp, CrimsonStrike),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                        modifier = Modifier.height(48.dp).testTag("cancel_loading_button"),
                    ) {
                        Text(
                            text = if (kind == LoadingOverlayKind.RANK_SEARCH) "Cancelar" else "Cancelar invitación",
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                }
            }
        }
    }
}
