package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.auth.AuthScreen
import com.example.data.IncomingMediaIntent
import com.example.data.RoomRepository
import com.example.data.SharedMediaIntentParser
import com.example.ui.lobby.LobbyScreen
import com.example.ui.lobby.LobbyViewModel
import com.example.ui.room.RoomScreen
import com.example.ui.room.RoomViewModel
import com.example.ui.theme.PhaseSyncTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class MainActivity : ComponentActivity() {

    private val _pendingIncomingMedia = MutableStateFlow<IncomingMediaIntent?>(null)
    private val pendingIncomingMedia = _pendingIncomingMedia.asStateFlow()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        captureIncomingIntent(intent)
        setContent {
            PhaseSyncTheme {
                val incomingMedia by pendingIncomingMedia.collectAsStateWithLifecycle()
                AppNavigation(
                    incomingMedia = incomingMedia,
                    onConsumeIncomingMedia = { _pendingIncomingMedia.value = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureIncomingIntent(intent)
    }

    private fun captureIncomingIntent(intent: Intent?) {
        val parsed = SharedMediaIntentParser.parse(intent) ?: return
        _pendingIncomingMedia.value = parsed
        // Clear handled action/data so configuration changes do not re-trigger the banner.
        if (intent != null) {
            intent.action = Intent.ACTION_MAIN
            intent.data = null
            intent.removeExtra(Intent.EXTRA_TEXT)
            intent.removeExtra(Intent.EXTRA_SUBJECT)
        }
    }
}

@Composable
fun AppNavigation(
    incomingMedia: IncomingMediaIntent? = null,
    onConsumeIncomingMedia: () -> Unit = {}
) {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
    } else {
        key(user.uid) {
            AuthenticatedNavGraph(
                currentUserId = user.uid,
                incomingMedia = incomingMedia,
                onConsumeIncomingMedia = onConsumeIncomingMedia
            )
        }
    }
}

@Composable
private fun AuthenticatedNavGraph(
    currentUserId: String,
    incomingMedia: IncomingMediaIntent?,
    onConsumeIncomingMedia: () -> Unit
) {
    val navController = rememberNavController()

    NavHost(
        navController = navController,
        startDestination = ROUTE_LOBBY
    ) {
        composable(ROUTE_LOBBY) {
            val lobbyVm: LobbyViewModel = viewModel(
                key = "lobby_$currentUserId",
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY])
                        val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                        LobbyViewModel(RoomRepository(db), currentUserId)
                    }
                }
            )
            LobbyScreen(
                viewModel = lobbyVm,
                incomingMedia = incomingMedia,
                onConsumeIncomingMedia = onConsumeIncomingMedia,
                onOpenRoom = { roomCode ->
                    navController.navigate("room/$roomCode") {
                        launchSingleTop = true
                    }
                }
            )
        }

        composable(
            route = ROUTE_ROOM,
            arguments = listOf(navArgument("roomCode") { type = NavType.StringType })
        ) { entry ->
            val roomCode = entry.arguments?.getString("roomCode").orEmpty()
            val roomVm: RoomViewModel = viewModel(
                key = "room_${currentUserId}_$roomCode",
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY])
                        val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                        RoomViewModel(
                            appContext = app,
                            repository = RoomRepository(db),
                            roomCode = roomCode,
                            currentUserId = currentUserId
                        )
                    }
                }
            )
            RoomScreen(
                viewModel = roomVm,
                incomingMedia = incomingMedia,
                onConsumeIncomingMedia = onConsumeIncomingMedia,
                onBack = { navController.popBackStack() }
            )
        }
    }
}

private const val ROUTE_LOBBY = "lobby"
private const val ROUTE_ROOM = "room/{roomCode}"
