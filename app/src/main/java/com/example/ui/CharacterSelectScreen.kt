package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Diamond
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.SportsMma
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.game.FightMode
import com.example.game.FightRegistries
import com.example.game.FighterDefinition
import com.example.ui.theme.ArcadeGold
import com.example.ui.theme.ArenaSurface
import com.example.ui.theme.ArenaSurfaceHigh
import com.example.ui.theme.CrimsonStrike
import com.example.ui.theme.DiamondBlue
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldVictory
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.PanelBorder
import com.example.ui.theme.TextSecondary

@Composable
fun CharacterSelectScreen(
    ui: GameUiState,
    onSelectChar: (String) -> Unit,
    onUnlockChar: (String) -> Unit,
    onToggleCpu: (Boolean) -> Unit,
    onConfirm: () -> Unit,
    onBack: () -> Unit,
) {
    val p1Def = FightRegistries.getCharacterById(ui.selectedP1CharId)
    val p2Def = FightRegistries.getCharacterById(ui.selectedP2CharId)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(listOf(Color(0xFF150D1E), ObsidianVoid, Color(0xFF140B14)))
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // Top bar: Back + Mode + 20s Timer + Diamonds
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("select_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver", tint = Color.White)
                    }
                    Column {
                        Text("SELECCIÓN DE LUCHADOR", style = MaterialTheme.typography.headlineMedium, color = Color.White)
                        Text(ui.currentMode.labelEs, style = MaterialTheme.typography.labelSmall, color = ElectricCyan)
                    }
                }

                // Visible 20-second timer
                Surface(
                    color = if (ui.selectTimerSec <= 5) CrimsonStrike.copy(alpha = 0.35f) else ArenaSurfaceHigh,
                    border = BorderStroke(2.dp, if (ui.selectTimerSec <= 5) CrimsonStrike else ArcadeGold),
                    shape = CircleShape,
                ) {
                    Text(
                        text = "${ui.selectTimerSec}s",
                        style = MaterialTheme.typography.headlineLarge,
                        color = if (ui.selectTimerSec <= 5) Color.White else ArcadeGold,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp),
                    )
                }

                Surface(color = ArenaSurfaceHigh, shape = RoundedCornerShape(8.dp), border = BorderStroke(1.dp, DiamondBlue.copy(alpha = 0.6f))) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(Icons.Default.Diamond, contentDescription = "Diamantes", tint = DiamondBlue, modifier = Modifier.size(16.dp))
                        Text("${ui.profile.diamonds}", style = MaterialTheme.typography.titleMedium, color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // Middle: P1 vs P2 preview + toggle for Practice mode
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FighterPreviewBadge(label = "JUGADOR 1", def = p1Def, accent = CrimsonStrike, active = !ui.selectingCpu)
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("VS", style = MaterialTheme.typography.displayMedium, color = ArcadeGold)
                    if (ui.currentMode == FightMode.PRACTICE) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(
                                selected = !ui.selectingCpu,
                                onClick = { onToggleCpu(false) },
                                label = { Text("Elegir P1") },
                            )
                            FilterChip(
                                selected = ui.selectingCpu,
                                onClick = { onToggleCpu(true) },
                                label = { Text("Elegir CPU") },
                            )
                        }
                    }
                }
                FighterPreviewBadge(
                    label = if (ui.currentMode == FightMode.PRACTICE) "CPU" else if (ui.currentMode == FightMode.SURVIVAL) "RIVAL RANDOM" else "RIVAL",
                    def = p2Def,
                    accent = ElectricCyan,
                    active = ui.selectingCpu,
                )
            }

            // Roster cards from CHARACTERS_REGISTRY
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                modifier = Modifier.fillMaxWidth(),
            ) {
                items(FightRegistries.CHARACTERS_REGISTRY, key = { it.id }) { fighter ->
                    val unlocked = ui.profile.hasUnlocked(fighter.id)
                    val isSelected = if (ui.selectingCpu) ui.selectedP2CharId == fighter.id else ui.selectedP1CharId == fighter.id
                    RosterCard(
                        def = fighter,
                        unlocked = unlocked,
                        selected = isSelected,
                        onClick = { if (unlocked || ui.selectingCpu) onSelectChar(fighter.id) },
                        onUnlock = { onUnlockChar(fighter.id) },
                    )
                }
            }

            // Bottom confirm bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
            ) {
                Button(
                    onClick = onConfirm,
                    enabled = !ui.localCharLocked,
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonStrike),
                    modifier = Modifier.width(260.dp).height(50.dp).testTag("confirm_fighter_button"),
                ) {
                    Icon(Icons.Default.SportsMma, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (ui.localCharLocked) "Esperando al rival..." else "¡LISTO PARA PELEAR!",
                        style = MaterialTheme.typography.titleLarge,
                    )
                }
            }
        }
    }
}

@Composable
private fun FighterPreviewBadge(label: String, def: FighterDefinition, accent: Color, active: Boolean) {
    Surface(
        color = ArenaSurface,
        border = BorderStroke(if (active) 2.dp else 1.dp, if (active) accent else PanelBorder),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.width(210.dp),
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(44.dp).clip(CircleShape).background(def.fallbackColor.copy(alpha = 0.25f)),
            ) {
                Text(def.name.take(1), style = MaterialTheme.typography.headlineLarge, color = def.fallbackColor)
            }
            Column {
                Text(label, style = MaterialTheme.typography.labelSmall, color = accent)
                Text(def.name, style = MaterialTheme.typography.headlineMedium, color = Color.White)
                Text(def.fightingStyle, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
            }
        }
    }
}

@Composable
private fun RosterCard(
    def: FighterDefinition,
    unlocked: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onUnlock: () -> Unit,
) {
    Surface(
        color = ArenaSurfaceHigh,
        border = BorderStroke(
            width = if (selected) 2.5.dp else 1.dp,
            color = when {
                selected -> ArcadeGold
                def.tier == "special" -> DiamondBlue.copy(alpha = 0.7f)
                else -> PanelBorder
            },
        ),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.width(175.dp).clickable(onClick = onClick).testTag("fighter_card_${def.id}"),
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(def.fallbackColor.copy(alpha = if (unlocked) 0.28f else 0.12f)),
            ) {
                if (unlocked) {
                    Text(def.name.take(2).uppercase(), style = MaterialTheme.typography.headlineLarge, color = def.fallbackColor)
                } else {
                    Icon(Icons.Default.Lock, contentDescription = "Bloqueado", tint = DiamondBlue, modifier = Modifier.size(28.dp))
                }
                if (selected) {
                    Icon(
                        Icons.Default.CheckCircle,
                        contentDescription = "Seleccionado",
                        tint = EmeraldVictory,
                        modifier = Modifier.align(Alignment.TopEnd).size(18.dp),
                    )
                }
            }
            Text(def.name, style = MaterialTheme.typography.headlineMedium, color = Color.White)
            Text(
                text = if (def.tier == "special") "ESPECIAL • ${def.fightingStyle}" else def.fightingStyle,
                style = MaterialTheme.typography.labelSmall,
                color = if (def.tier == "special") ArcadeGold else TextSecondary,
            )
            if (!unlocked) {
                Button(
                    onClick = onUnlock,
                    colors = ButtonDefaults.buttonColors(containerColor = DiamondBlue, contentColor = ObsidianVoid),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("unlock_${def.id}"),
                ) {
                    Icon(Icons.Default.Diamond, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("${def.diamondCost} Desbl.", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
