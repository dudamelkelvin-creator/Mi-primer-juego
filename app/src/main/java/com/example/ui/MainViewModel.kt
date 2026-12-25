package com.example.ui

import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ChatMessage
import com.example.data.CombatStats
import com.example.data.DiamondTransfer
import com.example.data.FighterIdEntry
import com.example.data.FriendEntry
import com.example.data.FriendRequest
import com.example.data.HistoryEntry
import com.example.data.LeaderboardEntry
import com.example.data.LocalFallbackStore
import com.example.data.MatchRoom
import com.example.data.NetworkAdapter
import com.example.data.NetworkFighterSnapshot
import com.example.data.RankTier
import com.example.data.UpgradeStat
import com.example.data.UserProfile
import com.example.game.BattleState
import com.example.game.FightMode
import com.example.game.FightRegistries
import com.example.game.FightingEngine
import com.example.game.LoadedSpriteSheet
import com.example.game.RoundPhase
import com.example.game.SpriteSheetManager
import com.example.game.StageDefinition
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AppRoute {
    CREATE_PROFILE,
    LOBBY,
    LOADING,
    CHARACTER_SELECT,
    FIGHT,
}

enum class LoadingOverlayKind {
    RANK_SEARCH,
    FRIENDLY_WAIT,
    BATTLE_LOAD,
}

enum class LobbyPanelTab {
    NONE,
    TOP100,
    UPGRADES,
    FRIENDS,
    HISTORY,
}

data class ActiveMatchConfig(
    val mode: FightMode,
    val stage: StageDefinition,
    val p1CharId: String,
    val p2CharId: String,
    val p1Name: String,
    val p2Name: String,
    val p1Stats: CombatStats,
    val p2Stats: CombatStats,
    val roomId: String? = null,
    val isHost: Boolean = true,
    val rivalUid: String? = null,
    val rivalFighterId: String? = null,
    val rivalRank: String = RankTier.NOVATO.displayName,
    val survivalStage: Int = 1,
)

data class ChatPeer(
    val uid: String,
    val fighterId: String,
    val username: String,
)

data class GameUiState(
    val isOnlineMode: Boolean = false,
    val onlineProfileSynced: Boolean = false,
    val route: AppRoute = AppRoute.LOBBY,
    val profile: UserProfile = UserProfile(),
    val statusMessage: String? = null,
    val activePanel: LobbyPanelTab = LobbyPanelTab.UPGRADES,
    val loadingKind: LoadingOverlayKind = LoadingOverlayKind.BATTLE_LOAD,
    val loadingSeconds: Int = 0,
    val waitingFriendName: String = "",
    val currentMode: FightMode = FightMode.PRACTICE,
    val activeRoom: MatchRoom? = null,
    val incomingInvites: List<MatchRoom> = emptyList(),
    val friends: List<FriendEntry> = emptyList(),
    val friendRequests: List<FriendRequest> = emptyList(),
    val history: List<HistoryEntry> = emptyList(),
    val leaderboard: List<LeaderboardEntry> = emptyList(),
    val activeChatPeer: ChatPeer? = null,
    val chatMessages: List<ChatMessage> = emptyList(),
    val selectedP1CharId: String = "kelv",
    val selectedP2CharId: String = "tusu",
    val selectingCpu: Boolean = false,
    val selectTimerSec: Int = 20,
    val localCharLocked: Boolean = false,
    val matchConfig: ActiveMatchConfig? = null,
    val preloadedP1Sheet: LoadedSpriteSheet? = null,
    val preloadedP2Sheet: LoadedSpriteSheet? = null,
    val preloadedStageBitmap: ImageBitmap? = null,
    val battleState: BattleState? = null,
    val musicMuted: Boolean = false,
    val survivalStreak: Int = 1,
    val postMatchSummary: String? = null,
    val isBusy: Boolean = false,
)

class MainViewModel(
    private val network: NetworkAdapter?,
    private val localStore: LocalFallbackStore,
    private val currentUserId: String?,
    private val isOnlineSession: Boolean,
) : ViewModel() {

    private val engine = FightingEngine()
    private val _ui = MutableStateFlow(
        GameUiState(
            isOnlineMode = isOnlineSession && network != null && !currentUserId.isNullOrBlank(),
            onlineProfileSynced = false,
            route = AppRoute.LOBBY,
            profile = if (isOnlineSession && network != null && !currentUserId.isNullOrBlank()) {
                UserProfile(uid = currentUserId)
            } else {
                localStore.loadProfile()
            },
        )
    )
    val ui: StateFlow<GameUiState> = _ui.asStateFlow()

    private var timerJob: Job? = null
    private var queueJob: Job? = null
    private var roomJob: Job? = null
    private var chatJob: Job? = null
    private var heartbeatJob: Job? = null
    private var lastOpponentHeartbeatSeenMs = 0L
    private var lastOpponentHeartbeatChangeLocalMs = 0L
    private var matchResultHandled = false

    init {
        if (isOnlineSession && network != null && !currentUserId.isNullOrBlank()) {
            bootstrapOnline(currentUserId)
        }
    }

    private fun bootstrapOnline(uid: String) {
        viewModelScope.launch {
            _ui.update { it.copy(isBusy = true) }
            val result = network!!.getProfile(uid)
            result.onSuccess { prof ->
                if (prof == null) {
                    _ui.update { it.copy(route = AppRoute.CREATE_PROFILE, onlineProfileSynced = false, isBusy = false) }
                } else {
                    _ui.update { it.copy(profile = prof, route = AppRoute.LOBBY, onlineProfileSynced = true, isBusy = false) }
                    attachOnlineListeners(uid)
                }
            }.onFailure { err ->
                _ui.update {
                    it.copy(
                        isBusy = false,
                        onlineProfileSynced = false,
                        statusMessage = "No se pudo conectar con Firebase: ${err.localizedMessage}. Rank y Amistoso requieren conexión online.",
                    )
                }
            }
        }
    }

    fun submitNewUsername(username: String) {
        val net = network ?: return
        val clean = username.trim()
        if (clean.length < 2) {
            _ui.update { it.copy(statusMessage = "El nombre debe tener al menos 2 caracteres.") }
            return
        }
        viewModelScope.launch {
            _ui.update { it.copy(isBusy = true) }
            net.createProfile(clean)
                .onSuccess { created ->
                    _ui.update {
                        it.copy(
                            profile = created,
                            route = AppRoute.LOBBY,
                            onlineProfileSynced = true,
                            isBusy = false,
                            statusMessage = "¡Bienvenido ${created.username}! Tu ID es ${created.fighterId}",
                        )
                    }
                    attachOnlineListeners(created.uid)
                }
                .onFailure { err ->
                    _ui.update { it.copy(isBusy = false, statusMessage = err.localizedMessage ?: "Error creando perfil") }
                }
        }
    }

    private fun attachOnlineListeners(uid: String) {
        val net = network ?: return
        viewModelScope.launch {
            net.observeProfile(uid).catch { }.collect { p ->
                if (p != null) _ui.update { it.copy(profile = p) }
            }
        }
        viewModelScope.launch {
            net.observeFriends(uid).catch { }.collect { list ->
                _ui.update { it.copy(friends = list) }
            }
        }
        viewModelScope.launch {
            net.observeFriendRequests(uid).catch { }.collect { list ->
                _ui.update { it.copy(friendRequests = list) }
            }
        }
        viewModelScope.launch {
            net.observeHistory(uid).catch { }.collect { list ->
                _ui.update { it.copy(history = list) }
            }
        }
        viewModelScope.launch {
            net.observeTop100Leaderboard().catch { }.collect { list ->
                _ui.update { it.copy(leaderboard = list) }
            }
        }
        viewModelScope.launch {
            net.observeIncomingInvites(uid).catch { }.collect { invites ->
                _ui.update { it.copy(incomingInvites = invites) }
            }
        }
        // Auto-claim incoming diamond transfers atomically
        viewModelScope.launch {
            net.observeIncomingTransfers(uid).catch { }.collect { pending ->
                pending.forEach { tx ->
                    net.claimIncomingTransfer(tx).onSuccess { amount ->
                        if (amount > 0L) {
                            _ui.update {
                                it.copy(statusMessage = "¡Recibiste $amount Diamantes de ${tx.fromName}!")
                            }
                        }
                    }
                }
            }
        }
    }

    fun clearStatusMessage() {
        _ui.update { it.copy(statusMessage = null) }
    }

    fun setActivePanel(tab: LobbyPanelTab) {
        _ui.update { it.copy(activePanel = if (it.activePanel == tab) LobbyPanelTab.NONE else tab) }
    }

    fun toggleMusicMute() {
        _ui.update { it.copy(musicMuted = !it.musicMuted) }
    }

    // ---------------------------------------------------------
    // UPGRADES & CHARACTER UNLOCKS
    // ---------------------------------------------------------

    fun purchaseUpgrade(stat: UpgradeStat) {
        val p = _ui.value.profile
        val currentLevel = when (stat) {
            UpgradeStat.HP -> p.hpLevel.toInt()
            UpgradeStat.DAMAGE -> p.dmgLevel.toInt()
            UpgradeStat.RESISTANCE -> p.resLevel.toInt()
            UpgradeStat.BLOCK -> p.blockLevel.toInt()
        }
        val cost = UpgradeStat.costForNextLevel(currentLevel) ?: return
        if (p.fightCoins < cost) {
            _ui.update { it.copy(statusMessage = "Necesitas $cost monedas de lucha para mejorar ${stat.labelEs}.") }
            return
        }
        val updated = when (stat) {
            UpgradeStat.HP -> p.copy(fightCoins = p.fightCoins - cost, hpLevel = (currentLevel + 1).toLong())
            UpgradeStat.DAMAGE -> p.copy(fightCoins = p.fightCoins - cost, dmgLevel = (currentLevel + 1).toLong())
            UpgradeStat.RESISTANCE -> p.copy(fightCoins = p.fightCoins - cost, resLevel = (currentLevel + 1).toLong())
            UpgradeStat.BLOCK -> p.copy(fightCoins = p.fightCoins - cost, blockLevel = (currentLevel + 1).toLong())
        }
        saveProfile(updated, "${stat.labelEs} mejorada al nivel ${currentLevel + 1}.")
    }

    fun unlockCharacter(charId: String) {
        val def = FightRegistries.getCharacterById(charId)
        val p = _ui.value.profile
        if (p.hasUnlocked(charId)) return
        if (p.diamonds < def.diamondCost) {
            _ui.update { it.copy(statusMessage = "Necesitas ${def.diamondCost} diamantes para desbloquear a ${def.name}.") }
            return
        }
        val updated = p.copy(
            diamonds = p.diamonds - def.diamondCost,
            unlockedCharacters = (p.unlockedCharacters + charId).distinct(),
        )
        saveProfile(updated, "¡Desbloqueaste a ${def.name}!")
    }

    private fun saveProfile(updated: UserProfile, toast: String? = null, forceOnlineOnly: Boolean = false) {
        if (forceOnlineOnly || _ui.value.isOnlineMode) {
            val net = network ?: run {
                _ui.update { it.copy(statusMessage = "Sin conexión con Firebase: no se guardaron cambios online.") }
                return
            }
            if (!_ui.value.onlineProfileSynced) {
                _ui.update { it.copy(statusMessage = "Perfil online no sincronizado todavía.") }
                return
            }
            _ui.update { it.copy(profile = updated, statusMessage = toast ?: it.statusMessage) }
            viewModelScope.launch {
                net.updateProfileStats(updated).onFailure { err ->
                    _ui.update { it.copy(statusMessage = "Error guardando progreso en Firebase: ${err.localizedMessage}") }
                }
            }
        } else {
            _ui.update { it.copy(profile = updated, statusMessage = toast ?: it.statusMessage) }
            localStore.saveProfile(updated)
        }
    }

    // ---------------------------------------------------------
    // SOCIAL: FRIENDS, REQUESTS, MESSAGES & DIAMOND TRANSFER
    // ---------------------------------------------------------

    fun transferDiamonds(targetId: String, amountRaw: String) {
        val amount = amountRaw.trim().toLongOrNull() ?: 0L
        if (!_ui.value.isOnlineMode || network == null) {
            _ui.update { it.copy(statusMessage = "Inicia sesión con Google para transferir diamantes online.") }
            return
        }
        viewModelScope.launch {
            network.transferDiamondsById(_ui.value.profile, targetId, amount)
                .onSuccess { msg -> _ui.update { it.copy(statusMessage = msg) } }
                .onFailure { err -> _ui.update { it.copy(statusMessage = err.localizedMessage ?: "Error en transferencia") } }
        }
    }

    fun sendFriendRequest(targetFighterId: String) {
        if (!_ui.value.isOnlineMode || network == null) {
            _ui.update { it.copy(statusMessage = "Inicia sesión con Google para agregar amigos.") }
            return
        }
        viewModelScope.launch {
            network.sendFriendRequestById(_ui.value.profile, targetFighterId)
                .onSuccess { msg -> _ui.update { it.copy(statusMessage = msg) } }
                .onFailure { err -> _ui.update { it.copy(statusMessage = err.localizedMessage ?: "Error enviando solicitud") } }
        }
    }

    fun respondFriendRequest(request: FriendRequest, accept: Boolean) {
        val net = network ?: return
        viewModelScope.launch {
            net.respondFriendRequest(request, _ui.value.profile, accept)
                .onSuccess {
                    _ui.update {
                        it.copy(statusMessage = if (accept) "${request.fromName} agregado a amigos." else "Solicitud rechazada.")
                    }
                }
                .onFailure { err -> _ui.update { it.copy(statusMessage = err.localizedMessage ?: "Error") } }
        }
    }

    fun openChat(peer: ChatPeer) {
        val net = network ?: return
        val myUid = currentUserId ?: return
        chatJob?.cancel()
        _ui.update { it.copy(activeChatPeer = peer, chatMessages = emptyList()) }
        chatJob = viewModelScope.launch {
            net.observeMessages(myUid, peer.uid).catch { }.collect { msgs ->
                _ui.update { it.copy(chatMessages = msgs) }
            }
        }
    }

    fun closeChat() {
        chatJob?.cancel()
        _ui.update { it.copy(activeChatPeer = null, chatMessages = emptyList()) }
    }

    fun sendChatMessage(text: String) {
        val net = network ?: return
        val peer = _ui.value.activeChatPeer ?: return
        viewModelScope.launch {
            net.sendMessage(_ui.value.profile, peer.uid, text)
        }
    }

    // ---------------------------------------------------------
    // MODE ENTRY: PRACTICE, SURVIVAL, RANK, FRIENDLY
    // ---------------------------------------------------------

    fun startPracticeMode() {
        _ui.update {
            it.copy(
                currentMode = FightMode.PRACTICE,
                route = AppRoute.CHARACTER_SELECT,
                selectedP1CharId = "kelv",
                selectedP2CharId = "tusu",
                selectingCpu = false,
                localCharLocked = false,
                postMatchSummary = null,
            )
        }
        startSelectTimer()
    }

    fun startSurvivalMode() {
        _ui.update {
            it.copy(
                currentMode = FightMode.SURVIVAL,
                route = AppRoute.CHARACTER_SELECT,
                selectedP1CharId = "kelv",
                selectedP2CharId = "tusu",
                selectingCpu = false,
                localCharLocked = false,
                survivalStreak = 1,
                postMatchSummary = null,
            )
        }
        startSelectTimer()
    }

    fun startRankMatchmaking() {
        if (!_ui.value.isOnlineMode || !_ui.value.onlineProfileSynced || network == null || currentUserId == null) {
            _ui.update { it.copy(statusMessage = "Rank requiere sesión y conexión real con Firebase (sin modo local).") }
            return
        }
        cancelAllMatchJobs()
        _ui.update {
            it.copy(
                currentMode = FightMode.RANK,
                route = AppRoute.LOADING,
                loadingKind = LoadingOverlayKind.RANK_SEARCH,
                loadingSeconds = 0,
                postMatchSummary = null,
            )
        }
        startLoadingTimer()
        queueJob = viewModelScope.launch {
            val res = network.enterRankQueue(_ui.value.profile)
            res.onSuccess { immediateRoom ->
                if (immediateRoom != null) {
                    enterOnlineRoom(immediateRoom)
                } else {
                    network.observeMyQueueTicket(currentUserId).catch { }.collect { ticket ->
                        if (ticket != null && ticket.status == "matched" && ticket.roomId.isNotBlank()) {
                            network.getRoom(ticket.roomId).onSuccess { room ->
                                if (room != null) {
                                    network.leaveRankQueue()
                                    enterOnlineRoom(room)
                                }
                            }
                        }
                    }
                }
            }.onFailure { err ->
                _ui.update { it.copy(route = AppRoute.LOBBY, statusMessage = err.localizedMessage ?: "Error en cola Rank") }
                timerJob?.cancel()
            }
        }
    }

    fun sendFriendlyInvite(friend: FriendEntry) {
        if (!_ui.value.isOnlineMode || !_ui.value.onlineProfileSynced || network == null) {
            _ui.update { it.copy(statusMessage = "Amistoso requiere sesión y conexión real con Firebase (sin modo local).") }
            return
        }
        cancelAllMatchJobs()
        _ui.update {
            it.copy(
                currentMode = FightMode.FRIENDLY,
                route = AppRoute.LOADING,
                loadingKind = LoadingOverlayKind.FRIENDLY_WAIT,
                waitingFriendName = friend.username,
                loadingSeconds = 0,
                postMatchSummary = null,
            )
        }
        startLoadingTimer()
        viewModelScope.launch {
            network.createFriendlyRoom(_ui.value.profile, friend)
                .onSuccess { room -> enterOnlineRoom(room, stayInWaitOverlay = true) }
                .onFailure { err ->
                    timerJob?.cancel()
                    _ui.update { it.copy(route = AppRoute.LOBBY, statusMessage = err.localizedMessage ?: "No se pudo invitar") }
                }
        }
    }

    fun acceptFriendlyInvite(room: MatchRoom) {
        val net = network ?: return
        if (!_ui.value.onlineProfileSynced) {
            _ui.update { it.copy(statusMessage = "Perfil online no sincronizado con Firebase.") }
            return
        }
        viewModelScope.launch {
            net.updateRoomFields(
                room.id,
                mapOf(
                    "status" to "selecting",
                    "guestStats" to _ui.value.profile.combatStats().toFirestoreMap(),
                    "guestHeartbeatMs" to System.currentTimeMillis(),
                )
            ).onSuccess {
                enterOnlineRoom(room.copy(status = "selecting"))
            }
        }
    }

    fun declineFriendlyInvite(room: MatchRoom) {
        val net = network ?: return
        viewModelScope.launch { net.cancelRoom(room.id) }
    }

    fun cancelWaitingOrSearch() {
        val net = network
        val kind = _ui.value.loadingKind
        val room = _ui.value.activeRoom
        cancelAllMatchJobs()
        viewModelScope.launch {
            if (kind == LoadingOverlayKind.RANK_SEARCH && net != null) {
                net.leaveRankQueue()
            } else if (kind == LoadingOverlayKind.FRIENDLY_WAIT && net != null && room != null) {
                net.cancelRoom(room.id)
            }
        }
        _ui.update {
            it.copy(
                route = AppRoute.LOBBY,
                activeRoom = null,
                localCharLocked = false,
            )
        }
    }

    private fun enterOnlineRoom(room: MatchRoom, stayInWaitOverlay: Boolean = false) {
        val net = network ?: return
        val myUid = currentUserId ?: return
        val isHost = room.hostUid == myUid
        roomJob?.cancel()
        lastOpponentHeartbeatSeenMs = System.currentTimeMillis()
        lastOpponentHeartbeatChangeLocalMs = System.currentTimeMillis()
        matchResultHandled = false

        _ui.update {
            it.copy(
                activeRoom = room,
                currentMode = FightMode.fromWire(room.mode),
                localCharLocked = false,
                route = if (stayInWaitOverlay && room.status == "inviting") AppRoute.LOADING else AppRoute.CHARACTER_SELECT,
            )
        }
        if (room.status == "selecting") startSelectTimer()

        roomJob = viewModelScope.launch {
            net.observeRoom(room.id).catch { }.collect { updated ->
                if (updated == null) return@collect
                val prevStatus = _ui.value.activeRoom?.status
                _ui.update { it.copy(activeRoom = updated) }

                // Track opponent heartbeat for 5-second disconnect auto-win
                val oppHb = if (isHost) updated.guestHeartbeatMs else updated.hostHeartbeatMs
                val now = System.currentTimeMillis()
                if (oppHb != lastOpponentHeartbeatSeenMs) {
                    lastOpponentHeartbeatSeenMs = oppHb
                    lastOpponentHeartbeatChangeLocalMs = now
                }

                when (updated.status) {
                    "cancelled" -> {
                        if (_ui.value.route != AppRoute.LOBBY) {
                            cancelAllMatchJobs()
                            _ui.update {
                                it.copy(
                                    route = AppRoute.LOBBY,
                                    activeRoom = null,
                                    statusMessage = "La partida fue cancelada.",
                                )
                            }
                        }
                    }

                    "selecting" -> {
                        if (_ui.value.route == AppRoute.LOADING && _ui.value.loadingKind == LoadingOverlayKind.FRIENDLY_WAIT) {
                            _ui.update { it.copy(route = AppRoute.CHARACTER_SELECT, localCharLocked = false) }
                            startSelectTimer()
                        }
                        if (updated.hostReady && updated.guestReady && prevStatus != "loading" && prevStatus != "fighting") {
                            launchPreloadAndFight(
                                ActiveMatchConfig(
                                    mode = FightMode.fromWire(updated.mode),
                                    stage = FightRegistries.getStageById(updated.stageId),
                                    p1CharId = if (isHost) updated.hostCharId else updated.guestCharId,
                                    p2CharId = if (isHost) updated.guestCharId else updated.hostCharId,
                                    p1Name = if (isHost) updated.hostName else updated.guestName,
                                    p2Name = if (isHost) updated.guestName else updated.hostName,
                                    p1Stats = if (isHost) CombatStats.fromRawMap(updated.hostStats) else CombatStats.fromRawMap(updated.guestStats),
                                    p2Stats = if (isHost) CombatStats.fromRawMap(updated.guestStats) else CombatStats.fromRawMap(updated.hostStats),
                                    roomId = updated.id,
                                    isHost = isHost,
                                    rivalUid = if (isHost) updated.guestUid else updated.hostUid,
                                    rivalFighterId = if (isHost) updated.guestFighterId else updated.hostFighterId,
                                    rivalRank = if (isHost) updated.guestRank else updated.hostRank,
                                )
                            )
                        }
                    }

                    "fighting" -> {
                        val oppState = if (isHost) updated.guestState else updated.hostState
                        val snap = NetworkFighterSnapshot.fromRawMap(oppState)
                        val curBattle = _ui.value.battleState
                        if (snap != null && curBattle != null && curBattle.isOnline) {
                            _ui.update {
                                it.copy(battleState = engine.applyRemoteOpponent(curBattle, snap))
                            }
                        }
                    }

                    "forfeit" -> {
                        if (!matchResultHandled && _ui.value.route == AppRoute.FIGHT) {
                            val iWon = updated.winnerUid == myUid
                            handleMatchCompleted(
                                iWon = iWon,
                                isDraw = false,
                                forfeitMsg = if (iWon) "Rival desconectado (5s). ¡Victoria automática!" else "Perdiste por desconexión.",
                            )
                        }
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------
    // CHARACTER SELECT (20s TIMER)
    // ---------------------------------------------------------

    private fun startLoadingTimer() {
        timerJob?.cancel()
        timerJob = viewModelScope.launch {
            while (true) {
                delay(1000L)
                _ui.update { it.copy(loadingSeconds = it.loadingSeconds + 1) }
            }
        }
    }

    private fun startSelectTimer() {
        timerJob?.cancel()
        _ui.update { it.copy(selectTimerSec = 20) }
        timerJob = viewModelScope.launch {
            var remaining = 20
            while (remaining > 0) {
                delay(1000L)
                remaining--
                _ui.update { it.copy(selectTimerSec = remaining) }
            }
            confirmCharacterSelection()
        }
    }

    fun selectCharacter(charId: String) {
        val state = _ui.value
        val def = FightRegistries.getCharacterById(charId)
        if (!state.selectingCpu && !state.profile.hasUnlocked(charId)) {
            _ui.update { it.copy(statusMessage = "Desbloquea a ${def.name} por ${def.diamondCost} diamantes.") }
            return
        }
        if (state.currentMode == FightMode.PRACTICE && state.selectingCpu) {
            _ui.update { it.copy(selectedP2CharId = charId) }
        } else {
            _ui.update { it.copy(selectedP1CharId = charId) }
        }
    }

    fun toggleSelectingCpu(isCpu: Boolean) {
        _ui.update { it.copy(selectingCpu = isCpu) }
    }

    fun confirmCharacterSelection() {
        timerJob?.cancel()
        val state = _ui.value
        val p1Id = state.selectedP1CharId.takeIf { state.profile.hasUnlocked(it) } ?: "kelv"
        val room = state.activeRoom

        if (state.currentMode == FightMode.RANK || state.currentMode == FightMode.FRIENDLY) {
            if (room == null || network == null || currentUserId == null || !state.onlineProfileSynced) {
                _ui.update {
                    it.copy(
                        route = AppRoute.LOBBY,
                        activeRoom = null,
                        localCharLocked = false,
                        statusMessage = "Se perdió la conexión con la sala online. Rank y Amistoso no usan modo local.",
                    )
                }
                return
            }
        }

        if (room != null && network != null && currentUserId != null) {
            val isHost = room.hostUid == currentUserId
            _ui.update { it.copy(localCharLocked = true) }
            viewModelScope.launch {
                val updates = if (isHost) {
                    mapOf(
                        "hostCharId" to p1Id,
                        "hostReady" to true,
                        "hostStats" to state.profile.combatStats().toFirestoreMap(),
                        "hostHeartbeatMs" to System.currentTimeMillis(),
                    )
                } else {
                    mapOf(
                        "guestCharId" to p1Id,
                        "guestReady" to true,
                        "guestStats" to state.profile.combatStats().toFirestoreMap(),
                        "guestHeartbeatMs" to System.currentTimeMillis(),
                    )
                }
                network.updateRoomFields(room.id, updates)
            }
            return
        }

        // Local Practice or Survival mode — pick random stage from STAGES_REGISTRY!
        val randomStage = FightRegistries.pickRandomStage()
        val cpuCharId = if (state.currentMode == FightMode.PRACTICE) {
            state.selectedP2CharId
        } else {
            FightRegistries.CHARACTERS_REGISTRY.random().id
        }
        val cpuStats = if (state.currentMode == FightMode.SURVIVAL) {
            val lvl = (state.survivalStreak - 1).coerceIn(0, 8)
            CombatStats.fromLevels(lvl / 2, lvl / 2, lvl / 3, lvl / 3)
        } else {
            CombatStats()
        }

        launchPreloadAndFight(
            ActiveMatchConfig(
                mode = state.currentMode,
                stage = randomStage,
                p1CharId = p1Id,
                p2CharId = cpuCharId,
                p1Name = state.profile.username,
                p2Name = if (state.currentMode == FightMode.SURVIVAL) "Rival Nv.${state.survivalStreak}" else "CPU",
                p1Stats = state.profile.combatStats(),
                p2Stats = cpuStats,
                survivalStage = state.survivalStreak,
            )
        )
    }

    private fun launchPreloadAndFight(config: ActiveMatchConfig) {
        timerJob?.cancel()
        matchResultHandled = false
        _ui.update {
            it.copy(
                route = AppRoute.LOADING,
                loadingKind = LoadingOverlayKind.BATTLE_LOAD,
                matchConfig = config,
                battleState = null,
            )
        }

        viewModelScope.launch {
            val p1Def = FightRegistries.getCharacterById(config.p1CharId)
            val p2Def = FightRegistries.getCharacterById(config.p2CharId)

            val p1Sheet = SpriteSheetManager.preloadCharacter(p1Def)
            val p2Sheet = SpriteSheetManager.preloadCharacter(p2Def)
            val stageBmp = SpriteSheetManager.preloadStage(config.stage)

            // Brief smooth transition
            delay(500L)

            val initialBattle = engine.createInitialBattle(
                mode = config.mode,
                stageId = config.stage.id,
                p1CharId = config.p1CharId,
                p2CharId = config.p2CharId,
                p1Name = config.p1Name,
                p2Name = config.p2Name,
                p1Stats = config.p1Stats,
                p2Stats = config.p2Stats,
                isOnline = config.roomId != null,
                localSide = if (config.isHost) 1 else 2,
                survivalStage = config.survivalStage,
            )

            _ui.update {
                it.copy(
                    preloadedP1Sheet = p1Sheet,
                    preloadedP2Sheet = p2Sheet,
                    preloadedStageBitmap = stageBmp,
                    battleState = initialBattle,
                    route = AppRoute.FIGHT,
                )
            }

            if (config.roomId != null && network != null && currentUserId != null) {
                startOnlineHeartbeatAndSync(config.roomId, config.isHost)
                if (config.isHost) {
                    network.updateRoomFields(config.roomId, mapOf("status" to "fighting"))
                }
            }
        }
    }

    private fun startOnlineHeartbeatAndSync(roomId: String, isHost: Boolean) {
        val net = network ?: return
        val myUid = currentUserId ?: return
        lastOpponentHeartbeatChangeLocalMs = System.currentTimeMillis()
        heartbeatJob?.cancel()
        heartbeatJob = viewModelScope.launch {
            while (_ui.value.route == AppRoute.FIGHT && !matchResultHandled) {
                delay(380L)
                val battle = _ui.value.battleState ?: continue
                val now = System.currentTimeMillis()
                val updates = if (isHost) {
                    mapOf(
                        "hostState" to battle.p1.toSnapshot().toFirestoreMap(),
                        "hostHeartbeatMs" to now,
                    )
                } else {
                    mapOf(
                        "guestState" to battle.p1.toSnapshot().toFirestoreMap(),
                        "guestHeartbeatMs" to now,
                    )
                }
                net.updateRoomFields(roomId, updates)

                // Check 5-second disconnect forfeit
                if (now - lastOpponentHeartbeatChangeLocalMs > NetworkAdapter.DISCONNECT_TIMEOUT_MS) {
                    net.updateRoomFields(
                        roomId,
                        mapOf("status" to "forfeit", "winnerUid" to myUid)
                    )
                    handleMatchCompleted(
                        iWon = true,
                        isDraw = false,
                        forfeitMsg = "Rival desconectado (5s). ¡Victoria automática!",
                    )
                    break
                }
            }
        }
    }

    fun stepBattleFrame(input: com.example.game.InputState, dt: Float) {
        val cur = _ui.value.battleState ?: return
        if (cur.phase == RoundPhase.MATCH_OVER) {
            if (!matchResultHandled) {
                handleMatchCompleted(
                    iWon = cur.matchWinnerSide == 1,
                    isDraw = cur.matchWinnerSide == 0,
                )
            }
            return
        }
        val next = engine.stepLocal(
            state = cur,
            rawInput = input,
            dt = dt,
            nowMs = System.currentTimeMillis(),
            aiDifficulty = if (cur.mode == FightMode.SURVIVAL) cur.survivalStage else 2,
        )
        _ui.update { it.copy(battleState = next) }
        if (next.phase == RoundPhase.MATCH_OVER && !matchResultHandled) {
            handleMatchCompleted(
                iWon = next.matchWinnerSide == 1,
                isDraw = next.matchWinnerSide == 0,
            )
        }
    }

    private fun handleMatchCompleted(iWon: Boolean, isDraw: Boolean, forfeitMsg: String? = null) {
        if (matchResultHandled) return
        matchResultHandled = true
        heartbeatJob?.cancel()

        val cfg = _ui.value.matchConfig ?: return
        val p = _ui.value.profile

        // Update rank, economy & history depending on mode
        var nextProfile = p
        var summary = forfeitMsg ?: if (iWon) "¡VICTORIA!" else "DERROTA"

        when (cfg.mode) {
            FightMode.PRACTICE -> {
                summary = if (iWon) "¡Ganaste la práctica!" else "Fin de la práctica"
            }

            FightMode.SURVIVAL -> {
                if (iWon) {
                    nextProfile = p.copy(diamonds = p.diamonds + 2L)
                    saveProfile(nextProfile)
                    summary = "¡+2 Diamantes! Siguiente rival..."
                    // Survival: win goes straight to next opponent!
                    viewModelScope.launch {
                        delay(1800L)
                        val nextStageNum = cfg.survivalStage + 1
                        _ui.update { it.copy(survivalStreak = nextStageNum) }
                        launchPreloadAndFight(
                            cfg.copy(
                                stage = FightRegistries.pickRandomStage(),
                                p2CharId = FightRegistries.CHARACTERS_REGISTRY.random().id,
                                p2Name = "Rival Nv.$nextStageNum",
                                p2Stats = CombatStats.fromLevels(
                                    ((nextStageNum - 1) / 2).coerceAtMost(8),
                                    ((nextStageNum - 1) / 2).coerceAtMost(8),
                                    ((nextStageNum - 1) / 3).coerceAtMost(8),
                                    ((nextStageNum - 1) / 3).coerceAtMost(8),
                                ),
                                survivalStage = nextStageNum,
                            )
                        )
                    }
                    _ui.update { it.copy(postMatchSummary = summary) }
                    return
                } else {
                    summary = "Supervivencia terminada (Racha: ${cfg.survivalStage - 1})"
                }
            }

            FightMode.RANK -> {
                val delta = if (iWon) 1 else if (isDraw) 0 else -1
                val (newRank, newPts) = RankTier.applyRankDelta(p.currentRank, p.rankPoints.toInt(), delta)
                val tier = RankTier.fromNameSafe(p.currentRank)
                val coinsReward = if (iWon) tier.winCoins.toLong() else 0L
                val bpReward = if (iWon) 100L else 0L
                nextProfile = p.copy(
                    currentRank = newRank,
                    rankPoints = newPts.toLong(),
                    maxRank = RankTier.highest(p.maxRank, newRank),
                    battlePoints = p.battlePoints + bpReward,
                    fightCoins = p.fightCoins + coinsReward,
                )
                saveProfile(nextProfile, forceOnlineOnly = true)
                summary = if (iWon) {
                    "Rank +1 ($newRank $newPts/25) • +100 BP • +$coinsReward Monedas"
                } else {
                    "Rank -1 ($newRank $newPts/25)"
                }
                recordOnlineHistory(cfg, if (iWon) "win" else if (isDraw) "draw" else "loss")
                finishOnlineRoom(cfg.roomId, iWon)
            }

            FightMode.FRIENDLY -> {
                summary = if (iWon) "¡Victoria en Amistoso!" else "Fin del duelo Amistoso"
                recordOnlineHistory(cfg, if (iWon) "win" else if (isDraw) "draw" else "loss")
                finishOnlineRoom(cfg.roomId, iWon)
            }
        }

        _ui.update { it.copy(postMatchSummary = summary, statusMessage = summary) }
        viewModelScope.launch {
            delay(2400L)
            returnToLobby()
        }
    }

    private fun recordOnlineHistory(cfg: ActiveMatchConfig, result: String) {
        val net = network ?: return
        val rivalUid = cfg.rivalUid ?: return
        viewModelScope.launch {
            net.recordHistoryEntry(
                rivalUid = rivalUid,
                rivalFighterId = cfg.rivalFighterId ?: "LCH-0000",
                rivalName = cfg.p2Name,
                rivalRank = cfg.rivalRank,
                mode = cfg.mode.wireName,
                result = result,
                stageId = cfg.stage.id,
            )
        }
    }

    private fun finishOnlineRoom(roomId: String?, iWon: Boolean) {
        val net = network ?: return
        val myUid = currentUserId ?: return
        if (roomId == null) return
        viewModelScope.launch {
            if (iWon) {
                net.updateRoomFields(roomId, mapOf("status" to "finished", "winnerUid" to myUid))
            }
        }
    }

    fun returnToLobby() {
        cancelAllMatchJobs()
        _ui.update {
            it.copy(
                route = AppRoute.LOBBY,
                activeRoom = null,
                battleState = null,
                matchConfig = null,
                postMatchSummary = null,
                localCharLocked = false,
            )
        }
    }

    private fun cancelAllMatchJobs() {
        timerJob?.cancel()
        queueJob?.cancel()
        roomJob?.cancel()
        heartbeatJob?.cancel()
    }

    override fun onCleared() {
        super.onCleared()
        cancelAllMatchJobs()
        chatJob?.cancel()
    }
}
