package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.LocalFallbackStore
import com.example.data.NetworkAdapter
import com.example.ui.AppRoute
import com.example.ui.AuthScreen
import com.example.ui.CharacterSelectScreen
import com.example.ui.CreateProfileScreen
import com.example.ui.FightScreen
import com.example.ui.LoadingOverlayScreen
import com.example.ui.LobbyPanelTab
import com.example.ui.LobbyScreen
import com.example.ui.MainViewModel
import com.example.ui.theme.LuchaDojoTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Hide system bars smoothly in landscape arcade fighting mode
        val insetsController = WindowCompat.getInsetsController(window, window.decorView)
        insetsController.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        insetsController.hide(WindowInsetsCompat.Type.statusBars())

        setContent {
            LuchaDojoTheme {
                LuchaDojoApp()
            }
        }
    }
}

@Composable
private fun LuchaDojoApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember { CredentialManager.create(context) }

    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
    var useLocalMode by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
            if (auth.currentUser != null) useLocalMode = false
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null && !useLocalMode) {
        AuthScreen(
            onGoogleSignedIn = {
                currentUser = Firebase.auth.currentUser
                useLocalMode = false
            },
            onPlayLocal = { useLocalMode = true },
        )
    } else {
        val sessionKey = if (user != null) user.uid else "local_guest"
        val isOnline = user != null

        key(sessionKey) {
            val vm: MainViewModel = viewModel(
                key = sessionKey,
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY])
                        val localStore = LocalFallbackStore(app)
                        val net = if (isOnline) {
                            val dbId = app.getString(R.string.firestore_database_id)
                            NetworkAdapter(FirebaseFirestore.getInstance(dbId))
                        } else null
                        MainViewModel(
                            network = net,
                            localStore = localStore,
                            currentUserId = if (isOnline) sessionKey else null,
                            isOnlineSession = isOnline,
                        )
                    }
                }
            )
            val ui by vm.ui.collectAsStateWithLifecycle()

            // Handle system back cleanly across custom screen states
            BackHandler(enabled = ui.route != AppRoute.LOBBY && ui.route != AppRoute.CREATE_PROFILE) {
                when (ui.route) {
                    AppRoute.LOADING -> vm.cancelWaitingOrSearch()
                    AppRoute.CHARACTER_SELECT -> vm.returnToLobby()
                    AppRoute.FIGHT -> vm.returnToLobby()
                    else -> Unit
                }
            }

            when (ui.route) {
                AppRoute.CREATE_PROFILE -> CreateProfileScreen(
                    isBusy = ui.isBusy,
                    errorMessage = ui.statusMessage,
                    onCreate = vm::submitNewUsername,
                )

                AppRoute.LOBBY -> LobbyScreen(
                    ui = ui,
                    onSelectPanel = vm::setActivePanel,
                    onStartRank = vm::startRankMatchmaking,
                    onStartFriendlyOpen = { vm.setActivePanel(LobbyPanelTab.FRIENDS) },
                    onStartSurvival = vm::startSurvivalMode,
                    onStartPractice = vm::startPracticeMode,
                    onUpgrade = vm::purchaseUpgrade,
                    onTransferDiamonds = vm::transferDiamonds,
                    onAddFriend = vm::sendFriendRequest,
                    onRespondRequest = vm::respondFriendRequest,
                    onInviteFriendly = vm::sendFriendlyInvite,
                    onOpenChat = vm::openChat,
                    onCloseChat = vm::closeChat,
                    onSendChat = vm::sendChatMessage,
                    onAcceptInvite = vm::acceptFriendlyInvite,
                    onDeclineInvite = vm::declineFriendlyInvite,
                    onClearMessage = vm::clearStatusMessage,
                    onSignOutOrSwitchAuth = {
                        if (isOnline) {
                            scope.launch {
                                withContext(NonCancellable) {
                                    try {
                                        credentialManager.clearCredentialState(ClearCredentialStateRequest())
                                    } catch (_: Exception) {
                                    } finally {
                                        Firebase.auth.signOut()
                                        useLocalMode = false
                                    }
                                }
                            }
                        } else {
                            useLocalMode = false
                        }
                    },
                )

                AppRoute.LOADING -> LoadingOverlayScreen(
                    kind = ui.loadingKind,
                    waitSeconds = ui.loadingSeconds,
                    friendName = ui.waitingFriendName,
                    stageName = ui.matchConfig?.stage?.name ?: "Dojo 1",
                    onCancel = vm::cancelWaitingOrSearch,
                )

                AppRoute.CHARACTER_SELECT -> CharacterSelectScreen(
                    ui = ui,
                    onSelectChar = vm::selectCharacter,
                    onUnlockChar = vm::unlockCharacter,
                    onToggleCpu = vm::toggleSelectingCpu,
                    onConfirm = vm::confirmCharacterSelection,
                    onBack = vm::returnToLobby,
                )

                AppRoute.FIGHT -> {
                    val battle = ui.battleState
                    if (battle != null) {
                        FightScreen(
                            battle = battle,
                            p1Sheet = ui.preloadedP1Sheet,
                            p2Sheet = ui.preloadedP2Sheet,
                            remoteStageBitmap = ui.preloadedStageBitmap,
                            musicMuted = ui.musicMuted,
                            postMatchSummary = ui.postMatchSummary,
                            onStepFrame = vm::stepBattleFrame,
                            onToggleMute = vm::toggleMusicMute,
                            onExitToLobby = vm::returnToLobby,
                        )
                    } else {
                        LoadingOverlayScreen(
                            kind = com.example.ui.LoadingOverlayKind.BATTLE_LOAD,
                            waitSeconds = 0,
                            friendName = "",
                            stageName = ui.matchConfig?.stage?.name ?: "Dojo 1",
                            onCancel = vm::returnToLobby,
                        )
                    }
                }
            }
        }
    }
}
