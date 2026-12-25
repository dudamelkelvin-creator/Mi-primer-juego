package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Diamond
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MilitaryTech
import androidx.compose.material.icons.filled.MonetizationOn
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.SportsMma
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Upgrade
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.FriendEntry
import com.example.data.FriendRequest
import com.example.data.MatchRoom
import com.example.data.RankTier
import com.example.data.UpgradeStat
import com.example.ui.theme.ArcadeGold
import com.example.ui.theme.ArenaSurface
import com.example.ui.theme.BattleViolet
import com.example.ui.theme.CoinGold
import com.example.ui.theme.CrimsonStrike
import com.example.ui.theme.DiamondBlue
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldVictory
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.PanelBorder
import com.example.ui.theme.TextSecondary

@Composable
fun LobbyScreen(
    ui: GameUiState,
    onSelectPanel: (LobbyPanelTab) -> Unit,
    onStartRank: () -> Unit,
    onStartFriendlyOpen: () -> Unit,
    onStartSurvival: () -> Unit,
    onStartPractice: () -> Unit,
    onUpgrade: (UpgradeStat) -> Unit,
    onTransferDiamonds: (String, String) -> Unit,
    onAddFriend: (String) -> Unit,
    onRespondRequest: (FriendRequest, Boolean) -> Unit,
    onInviteFriendly: (FriendEntry) -> Unit,
    onOpenChat: (ChatPeer) -> Unit,
    onCloseChat: () -> Unit,
    onSendChat: (String) -> Unit,
    onAcceptInvite: (MatchRoom) -> Unit,
    onDeclineInvite: (MatchRoom) -> Unit,
    onClearMessage: () -> Unit,
    onSignOutOrSwitchAuth: () -> Unit,
) {
    val previewPainter = if (LocalInspectionMode.current) painterResource(R.drawable.img_lobby_hero) else null
    var showTransferDialog by remember { mutableStateOf(false) }

    val p = ui.profile
    val currentTier = RankTier.fromNameSafe(p.currentRank)
    val progress = if (currentTier == RankTier.GLORIOSO) 1f else (p.rankPoints.toFloat() / RankTier.POINTS_PER_RANK).coerceIn(0f, 1f)

    Box(modifier = Modifier.fillMaxSize().background(ObsidianVoid)) {
        AsyncImage(
            model = R.drawable.img_lobby_hero,
            contentDescription = "Fondo de Lobby",
            placeholder = previewPainter,
            error = previewPainter,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xB808060E), Color(0x8808060E), Color(0xC808060E))
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // TOP HUD: Profile + Economy + Auth
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Profile Badge
                Surface(
                    color = ArenaSurface.copy(alpha = 0.88f),
                    border = BorderStroke(1.dp, rankColor(p.currentRank).copy(alpha = 0.7f)),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1.25f),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(rankColor(p.currentRank).copy(alpha = 0.22f)),
                        ) {
                            Icon(
                                imageVector = Icons.Default.MilitaryTech,
                                contentDescription = "Insignia de rango",
                                tint = rankColor(p.currentRank),
                                modifier = Modifier.size(26.dp),
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(p.username, style = MaterialTheme.typography.titleLarge, color = Color.White, maxLines = 1)
                                Surface(color = Color(0x33FFFFFF), shape = RoundedCornerShape(4.dp)) {
                                    Text(
                                        p.fighterId,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ElectricCyan,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                    )
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    "${p.currentRank} (${p.rankPoints}${if (currentTier == RankTier.GLORIOSO) " pts" else "/25"})",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = rankColor(p.currentRank),
                                )
                                Text(
                                    "Máx: ${p.maxRank}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ArcadeGold,
                                )
                            }
                            Spacer(Modifier.height(2.dp))
                            LinearProgressIndicator(
                                progress = { progress },
                                color = rankColor(p.currentRank),
                                trackColor = Color(0x33FFFFFF),
                                modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                            )
                        }
                    }
                }

                // Economy Strip
                Surface(
                    color = ArenaSurface.copy(alpha = 0.88f),
                    border = BorderStroke(1.dp, PanelBorder),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        EconomyChip(Icons.Default.Star, "${p.battlePoints}", "BP", BattleViolet)
                        EconomyChip(Icons.Default.MonetizationOn, "${p.fightCoins}", "MON", CoinGold)
                        EconomyChip(Icons.Default.Diamond, "${p.diamonds}", "DIA", DiamondBlue)
                        IconButton(
                            onClick = { showTransferDialog = true },
                            modifier = Modifier.testTag("open_transfer_button"),
                        ) {
                            Icon(Icons.Default.SwapHoriz, contentDescription = "Transferir diamantes", tint = DiamondBlue)
                        }
                    }
                }

                // Session button
                Surface(
                    color = ArenaSurface.copy(alpha = 0.88f),
                    border = BorderStroke(1.dp, if (ui.isOnlineMode) EmeraldVictory.copy(alpha = 0.6f) else ArcadeGold.copy(alpha = 0.6f)),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    IconButton(
                        onClick = onSignOutOrSwitchAuth,
                        modifier = Modifier.testTag("session_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Logout,
                            contentDescription = if (ui.isOnlineMode) "Cerrar sesión" else "Conectar Google",
                            tint = if (ui.isOnlineMode) EmeraldVictory else ArcadeGold,
                        )
                    }
                }
            }

            // Incoming Friendly Invite Banner
            ui.incomingInvites.firstOrNull()?.let { invite ->
                Surface(
                    color = Color(0xEE102A36),
                    border = BorderStroke(1.5.dp, ElectricCyan),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            "⚔️ ${invite.hostName} (${invite.hostRank}) te invita a pelea Amistosa",
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Button(
                                onClick = { onAcceptInvite(invite) },
                                colors = ButtonDefaults.buttonColors(containerColor = EmeraldVictory, contentColor = ObsidianVoid),
                                modifier = Modifier.height(48.dp),
                            ) { Text("Aceptar", fontWeight = FontWeight.Bold) }
                            TextButton(onClick = { onDeclineInvite(invite) }) {
                                Text("Rechazar", color = CrimsonStrike)
                            }
                        }
                    }
                }
            }

            // Status toast bar if present
            if (!ui.statusMessage.isNullOrBlank()) {
                Surface(
                    color = Color(0xDD241D35),
                    border = BorderStroke(1.dp, ArcadeGold.copy(alpha = 0.6f)),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(ui.statusMessage, style = MaterialTheme.typography.bodyMedium, color = ArcadeGold, modifier = Modifier.weight(1f))
                        IconButton(onClick = onClearMessage) {
                            Icon(Icons.Default.Close, contentDescription = "Cerrar aviso", tint = Color.White, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            // MAIN CONTENT ROW: Modes + Minimizable Side Panel + Compact Tab Strip
            Row(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // LEFT: 2x2 Game Mode Grid
                Column(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(modifier = Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ModeCard(
                            title = "RANK ONLINE",
                            subtitle = if (ui.isOnlineMode && ui.onlineProfileSynced) "+1 Rango • +100 BP • Monedas" else "Requiere conexión Firebase",
                            icon = Icons.Default.SportsMma,
                            accent = CrimsonStrike,
                            modifier = Modifier.weight(1f).fillMaxHeight().testTag("mode_rank_card"),
                            onClick = onStartRank,
                        )
                        ModeCard(
                            title = "AMISTOSO",
                            subtitle = if (ui.isOnlineMode && ui.onlineProfileSynced) "Invita a un amigo • Sala privada" else "Requiere conexión Firebase",
                            icon = Icons.Default.SportsEsports,
                            accent = ElectricCyan,
                            modifier = Modifier.weight(1f).fillMaxHeight().testTag("mode_friendly_card"),
                            onClick = onStartFriendlyOpen,
                        )
                    }
                    Row(modifier = Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ModeCard(
                            title = "SUPERVIVENCIA",
                            subtitle = "1 round • +2 ♦ por victoria",
                            icon = Icons.Default.Diamond,
                            accent = ArcadeGold,
                            modifier = Modifier.weight(1f).fillMaxHeight().testTag("mode_survival_card"),
                            onClick = onStartSurvival,
                        )
                        ModeCard(
                            title = "PRUEBAS / CPU",
                            subtitle = "Local • Elige ambos luchadores",
                            icon = Icons.Default.Shield,
                            accent = BattleViolet,
                            modifier = Modifier.weight(1f).fillMaxHeight().testTag("mode_practice_card"),
                            onClick = onStartPractice,
                        )
                    }
                }

                // RIGHT: Minimizable Panel Drawer
                AnimatedVisibility(
                    visible = ui.activePanel != LobbyPanelTab.NONE,
                    enter = expandHorizontally(),
                    exit = shrinkHorizontally(),
                ) {
                    Surface(
                        color = ArenaSurface.copy(alpha = 0.92f),
                        border = BorderStroke(1.dp, PanelBorder),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.width(295.dp).fillMaxHeight(),
                    ) {
                        Box(modifier = Modifier.padding(10.dp)) {
                            when (ui.activePanel) {
                                LobbyPanelTab.UPGRADES -> UpgradesPanel(profile = p, onUpgrade = onUpgrade)
                                LobbyPanelTab.TOP100 -> Top100Panel(entries = ui.leaderboard)
                                LobbyPanelTab.FRIENDS -> FriendsPanel(
                                    friends = ui.friends,
                                    requests = ui.friendRequests,
                                    isOnline = ui.isOnlineMode,
                                    onAddById = onAddFriend,
                                    onRespondRequest = onRespondRequest,
                                    onInviteFriendly = onInviteFriendly,
                                    onChat = onOpenChat,
                                )
                                LobbyPanelTab.HISTORY -> HistoryPanel(
                                    history = ui.history,
                                    onChat = onOpenChat,
                                    onAddFriend = onAddFriend,
                                )
                                LobbyPanelTab.NONE -> Unit
                            }
                        }
                    }
                }

                // FAR RIGHT: Compact Panel Toggle Rail (minimize / maximize)
                Surface(
                    color = ArenaSurface.copy(alpha = 0.88f),
                    border = BorderStroke(1.dp, PanelBorder),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxHeight(),
                ) {
                    Column(
                        modifier = Modifier.padding(4.dp).fillMaxHeight(),
                        verticalArrangement = Arrangement.SpaceEvenly,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        RailToggle(Icons.Default.Upgrade, "Mejoras", ui.activePanel == LobbyPanelTab.UPGRADES, "tab_upgrades") {
                            onSelectPanel(LobbyPanelTab.UPGRADES)
                        }
                        RailToggle(Icons.Default.EmojiEvents, "Top 100", ui.activePanel == LobbyPanelTab.TOP100, "tab_top100") {
                            onSelectPanel(LobbyPanelTab.TOP100)
                        }
                        RailToggle(Icons.Default.Group, "Amigos", ui.activePanel == LobbyPanelTab.FRIENDS, "tab_friends") {
                            onSelectPanel(LobbyPanelTab.FRIENDS)
                        }
                        RailToggle(Icons.Default.History, "Historial", ui.activePanel == LobbyPanelTab.HISTORY, "tab_history") {
                            onSelectPanel(LobbyPanelTab.HISTORY)
                        }
                    }
                }
            }
        }
    }

    if (showTransferDialog) {
        TransferDiamondsDialog(
            currentBalance = p.diamonds,
            onDismiss = { showTransferDialog = false },
            onConfirm = onTransferDiamonds,
        )
    }

    ui.activeChatPeer?.let { peer ->
        PrivateChatDialog(
            peer = peer,
            myUid = p.uid,
            messages = ui.chatMessages,
            onSend = onSendChat,
            onDismiss = onCloseChat,
        )
    }
}

@Composable
private fun EconomyChip(icon: ImageVector, value: String, label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        Icon(icon, contentDescription = label, tint = color, modifier = Modifier.size(16.dp))
        Column {
            Text(value, style = MaterialTheme.typography.titleMedium, color = Color.White, fontWeight = FontWeight.Bold)
            Text(label, style = MaterialTheme.typography.labelSmall, color = color)
        }
    }
}

@Composable
private fun ModeCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        color = ArenaSurface.copy(alpha = 0.88f),
        border = BorderStroke(1.5.dp, accent.copy(alpha = 0.72f)),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.linearGradient(
                        listOf(accent.copy(alpha = 0.20f), Color.Transparent)
                    )
                )
                .padding(12.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent.copy(alpha = 0.28f),
                modifier = Modifier.size(64.dp).align(Alignment.BottomEnd),
            )
            Column(
                modifier = Modifier.align(Alignment.TopStart),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(icon, contentDescription = title, tint = accent, modifier = Modifier.size(26.dp))
                Text(title, style = MaterialTheme.typography.headlineMedium, color = Color.White)
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
            }
        }
    }
}

@Composable
private fun RailToggle(
    icon: ImageVector,
    desc: String,
    active: Boolean,
    tag: String,
    onClick: () -> Unit,
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .background(
                if (active) CrimsonStrike.copy(alpha = 0.30f) else Color.Transparent,
                RoundedCornerShape(8.dp),
            )
            .testTag(tag),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = desc,
            tint = if (active) ArcadeGold else TextSecondary,
            modifier = Modifier.size(22.dp),
        )
    }
}
