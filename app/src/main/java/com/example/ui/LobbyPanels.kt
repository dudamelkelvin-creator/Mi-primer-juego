package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Diamond
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MonetizationOn
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Upgrade
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.ChatMessage
import com.example.data.FriendEntry
import com.example.data.FriendRequest
import com.example.data.HistoryEntry
import com.example.data.LeaderboardEntry
import com.example.data.NetworkAdapter
import com.example.data.RankTier
import com.example.data.UpgradeStat
import com.example.data.UserProfile
import com.example.ui.theme.ArcadeGold
import com.example.ui.theme.ArenaSurfaceHigh
import com.example.ui.theme.CoinGold
import com.example.ui.theme.CrimsonStrike
import com.example.ui.theme.DiamondBlue
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldVictory
import com.example.ui.theme.PanelBorder
import com.example.ui.theme.RankGlorioso
import com.example.ui.theme.RankGranMaestro
import com.example.ui.theme.RankMaestro
import com.example.ui.theme.RankNovato
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextSecondary

fun rankColor(rank: String): Color = when (RankTier.fromNameSafe(rank)) {
    RankTier.NOVATO -> RankNovato
    RankTier.MAESTRO -> RankMaestro
    RankTier.GRAN_MAESTRO -> RankGranMaestro
    RankTier.GLORIOSO -> RankGlorioso
}

@Composable
fun UpgradesPanel(
    profile: UserProfile,
    onUpgrade: (UpgradeStat) -> Unit,
) {
    val stats = profile.combatStats()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "MEJORAS DE ESTADÍSTICAS",
            style = MaterialTheme.typography.headlineMedium,
            color = ArcadeGold,
        )
        Text(
            "Máx 8 niveles • Costo base 25 monedas (se duplica)",
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary,
        )
        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            item {
                UpgradeRow(
                    label = "Vida",
                    valueText = "${stats.maxHp} HP (+15/nv)",
                    level = profile.hpLevel.toInt(),
                    coins = profile.fightCoins,
                    onClick = { onUpgrade(UpgradeStat.HP) },
                    tag = "upgrade_hp",
                )
            }
            item {
                UpgradeRow(
                    label = "Daño",
                    valueText = "${stats.basicDamage} bás / ${stats.specialDamage} esp (+3/nv)",
                    level = profile.dmgLevel.toInt(),
                    coins = profile.fightCoins,
                    onClick = { onUpgrade(UpgradeStat.DAMAGE) },
                    tag = "upgrade_dmg",
                )
            }
            item {
                UpgradeRow(
                    label = "Resistencia",
                    valueText = "${(stats.resistancePct * 100).toInt()}% pasiva (+2%/nv)",
                    level = profile.resLevel.toInt(),
                    coins = profile.fightCoins,
                    onClick = { onUpgrade(UpgradeStat.RESISTANCE) },
                    tag = "upgrade_res",
                )
            }
            item {
                UpgradeRow(
                    label = "Bloqueo",
                    valueText = "${(stats.blockReductionPct * 100).toInt()}% reduc. (+5%/nv)",
                    level = profile.blockLevel.toInt(),
                    coins = profile.fightCoins,
                    onClick = { onUpgrade(UpgradeStat.BLOCK) },
                    tag = "upgrade_block",
                )
            }
        }
    }
}

@Composable
private fun UpgradeRow(
    label: String,
    valueText: String,
    level: Int,
    coins: Long,
    onClick: () -> Unit,
    tag: String,
) {
    val cost = UpgradeStat.costForNextLevel(level)
    val canAfford = cost != null && coins >= cost
    Surface(
        color = ArenaSurfaceHigh,
        border = BorderStroke(1.dp, PanelBorder),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("$label  Nv.$level/8", style = MaterialTheme.typography.titleMedium, color = Color.White)
                Text(valueText, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
            }
            Button(
                onClick = onClick,
                enabled = canAfford,
                colors = ButtonDefaults.buttonColors(
                    containerColor = CoinGold,
                    contentColor = Color(0xFF14111C),
                ),
                modifier = Modifier.height(48.dp).testTag(tag),
            ) {
                if (cost == null) {
                    Text("MÁX", fontWeight = FontWeight.Bold)
                } else {
                    Icon(Icons.Default.MonetizationOn, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("$cost", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun Top100Panel(entries: List<LeaderboardEntry>) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.EmojiEvents, contentDescription = null, tint = ArcadeGold, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(6.dp))
            Text("TOP 100 GLOBAL", style = MaterialTheme.typography.headlineMedium, color = ArcadeGold)
        }
        Text("Mínimo 5,000 Puntos de Batalla", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
        if (entries.isEmpty()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp),
            ) {
                Text(
                    "Aún no hay luchadores con 5,000+ BP.\n¡Juega en Rank para subir!",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted,
                )
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                itemsIndexed(entries) { idx, entry ->
                    Surface(
                        color = ArenaSurfaceHigh,
                        border = BorderStroke(1.dp, if (idx < 3) ArcadeGold.copy(alpha = 0.6f) else PanelBorder),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "#${idx + 1}",
                                style = MaterialTheme.typography.titleLarge,
                                color = if (idx < 3) ArcadeGold else TextSecondary,
                                modifier = Modifier.width(34.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(entry.username, style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${entry.fighterId} • ${entry.currentRank}", style = MaterialTheme.typography.labelSmall, color = rankColor(entry.currentRank))
                            }
                            Text("${entry.battlePoints} BP", style = MaterialTheme.typography.titleMedium, color = ElectricCyan)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FriendsPanel(
    friends: List<FriendEntry>,
    requests: List<FriendRequest>,
    isOnline: Boolean,
    onAddById: (String) -> Unit,
    onRespondRequest: (FriendRequest, Boolean) -> Unit,
    onInviteFriendly: (FriendEntry) -> Unit,
    onChat: (ChatPeer) -> Unit,
) {
    var searchId by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("AMIGOS (${friends.size}/${NetworkAdapter.MAX_FRIENDS})", style = MaterialTheme.typography.headlineMedium, color = ElectricCyan)

        if (!isOnline) {
            Text(
                "Inicia sesión con Google para agregar amigos, chatear e invitar a Amistoso.",
                style = MaterialTheme.typography.bodyMedium,
                color = TextMuted,
            )
            return
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(
                value = searchId,
                onValueChange = { searchId = it.uppercase().take(16) },
                placeholder = { Text("Ej: LCH-0001") },
                singleLine = true,
                modifier = Modifier.weight(1f).testTag("add_friend_id_input"),
            )
            IconButton(
                onClick = {
                    if (searchId.isNotBlank()) {
                        onAddById(searchId)
                        searchId = ""
                    }
                },
                modifier = Modifier.background(ElectricCyan.copy(alpha = 0.2f), RoundedCornerShape(8.dp)).testTag("add_friend_button"),
            ) {
                Icon(Icons.Default.Add, contentDescription = "Agregar amigo", tint = ElectricCyan)
            }
        }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            if (requests.isNotEmpty()) {
                item {
                    Text("SOLICITUDES PENDIENTES", style = MaterialTheme.typography.labelMedium, color = ArcadeGold)
                }
                items(requests, key = { it.id }) { req ->
                    Surface(color = ArenaSurfaceHigh, shape = RoundedCornerShape(8.dp), border = BorderStroke(1.dp, ArcadeGold.copy(alpha = 0.5f))) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(req.fromName, style = MaterialTheme.typography.titleMedium, color = Color.White)
                                Text("${req.fromFighterId} • ${req.fromRank}", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                            }
                            IconButton(onClick = { onRespondRequest(req, true) }) {
                                Icon(Icons.Default.Check, contentDescription = "Aceptar", tint = EmeraldVictory)
                            }
                            IconButton(onClick = { onRespondRequest(req, false) }) {
                                Icon(Icons.Default.Close, contentDescription = "Rechazar", tint = CrimsonStrike)
                            }
                        }
                    }
                }
            }

            if (friends.isEmpty()) {
                item {
                    Text("Aún no tienes amigos agregados.", style = MaterialTheme.typography.bodyMedium, color = TextMuted)
                }
            } else {
                items(friends, key = { it.friendUid }) { f ->
                    Surface(color = ArenaSurfaceHigh, shape = RoundedCornerShape(8.dp), border = BorderStroke(1.dp, PanelBorder)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(f.username, style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${f.fighterId} • ${f.currentRank}", style = MaterialTheme.typography.labelSmall, color = rankColor(f.currentRank))
                            }
                            IconButton(onClick = { onChat(ChatPeer(f.friendUid, f.fighterId, f.username)) }) {
                                Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = "Mensaje", tint = ElectricCyan, modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = { onInviteFriendly(f) }) {
                                Icon(Icons.Default.SportsEsports, contentDescription = "Invitar a Amistoso", tint = ArcadeGold, modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun HistoryPanel(
    history: List<HistoryEntry>,
    onChat: (ChatPeer) -> Unit,
    onAddFriend: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.History, contentDescription = null, tint = CrimsonStrike, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(6.dp))
            Text("HISTORIAL (ÚLTIMOS 5)", style = MaterialTheme.typography.headlineMedium, color = Color.White)
        }
        if (history.isEmpty()) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp)) {
                Text("Sin duelos Rank o Amistoso aún.", style = MaterialTheme.typography.bodyMedium, color = TextMuted)
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                items(history, key = { it.id.ifBlank { it.rivalUid + it.createdAt } }) { h ->
                    val resColor = when (h.result) {
                        "win" -> EmeraldVictory
                        "loss" -> CrimsonStrike
                        else -> ArcadeGold
                    }
                    val resLabel = when (h.result) {
                        "win" -> "V"
                        "loss" -> "D"
                        else -> "E"
                    }
                    Surface(color = ArenaSurfaceHigh, shape = RoundedCornerShape(8.dp), border = BorderStroke(1.dp, PanelBorder)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(color = resColor.copy(alpha = 0.2f), shape = RoundedCornerShape(4.dp)) {
                                Text(resLabel, color = resColor, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                            }
                            Spacer(Modifier.width(6.dp))
                            Column(Modifier.weight(1f)) {
                                Text(h.rivalName, style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${h.rivalFighterId} • ${h.rivalRank}", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                            }
                            IconButton(onClick = { onChat(ChatPeer(h.rivalUid, h.rivalFighterId, h.rivalName)) }) {
                                Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = "Escribirle", tint = ElectricCyan, modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = { onAddFriend(h.rivalFighterId) }) {
                                Icon(Icons.Default.PersonAdd, contentDescription = "Agregar amigo", tint = ArcadeGold, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TransferDiamondsDialog(
    currentBalance: Long,
    onDismiss: () -> Unit,
    onConfirm: (targetId: String, amount: String) -> Unit,
) {
    var targetId by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Diamond, contentDescription = null, tint = DiamondBlue)
                Spacer(Modifier.width(6.dp))
                Text("Transferir Diamantes")
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Saldo disponible: $currentBalance ♦", color = DiamondBlue, fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = targetId,
                    onValueChange = { targetId = it.uppercase().take(16) },
                    label = { Text("ID del jugador (ej. LCH-0001)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("transfer_id_input"),
                )
                OutlinedTextField(
                    value = amount,
                    onValueChange = { if (it.all(Char::isDigit)) amount = it.take(6) },
                    label = { Text("Cantidad de diamantes") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("transfer_amount_input"),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm(targetId, amount)
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = DiamondBlue, contentColor = Color(0xFF0A080F)),
                modifier = Modifier.testTag("transfer_confirm_button"),
            ) {
                Text("Enviar", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        },
    )
}

@Composable
fun PrivateChatDialog(
    peer: ChatPeer,
    myUid: String,
    messages: List<ChatMessage>,
    onSend: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var draft by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Chat con ${peer.username} (${peer.fighterId})") },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().height(150.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (messages.isEmpty()) {
                        item { Text("Envía el primer mensaje...", color = TextMuted) }
                    } else {
                        items(messages, key = { it.id }) { m ->
                            val isMe = m.senderUid == myUid
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = if (isMe) Arrangement.End else Arrangement.Start,
                            ) {
                                Surface(
                                    color = if (isMe) ElectricCyan.copy(alpha = 0.25f) else ArenaSurfaceHigh,
                                    shape = RoundedCornerShape(8.dp),
                                ) {
                                    Text(
                                        text = "${m.senderName}: ${m.text}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it.take(500) },
                        placeholder = { Text("Escribe un mensaje...") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = {
                            if (draft.isNotBlank()) {
                                onSend(draft)
                                draft = ""
                            }
                        }
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Enviar", tint = ElectricCyan)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Cerrar") }
        },
    )
}
