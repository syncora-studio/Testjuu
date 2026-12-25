package com.syncora.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.lifecycleScope
import com.syncora.app.data.AppPresence
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import coil.Coil
import coil.ImageLoader
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.syncora.app.auth.AuthScreen
import com.syncora.app.data.AppSettings
import com.syncora.app.data.AppSettingsStore
import com.syncora.app.data.IncomingMediaIntent
import com.syncora.app.data.RoomRepository
import com.syncora.app.data.SharedMediaIntentParser
import com.syncora.app.data.buildLocalizedConfiguration
import com.syncora.app.data.createLocalizedContext
import com.syncora.app.data.isRtlLanguage
import com.syncora.app.data.resolveEffectiveLanguage
import com.syncora.app.ui.lobby.LobbyScreen
import com.syncora.app.ui.lobby.LobbyViewModel
import com.syncora.app.ui.room.RoomScreen
import com.syncora.app.ui.room.RoomViewModel
import com.syncora.app.firebase.configureAppCheck
import com.syncora.app.ui.theme.PhaseSyncTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.crashlytics.FirebaseCrashlytics
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class MainActivity : ComponentActivity() {

    private var presence: AppPresence? = null
    private val _pendingIncomingMedia = MutableStateFlow<IncomingMediaIntent?>(null)
    private val pendingIncomingMedia = _pendingIncomingMedia.asStateFlow()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        runCatching {
            FirebaseCrashlytics.getInstance().apply {
                isCrashlyticsCollectionEnabled = true
                setCustomKey("app_build_number", BuildConfig.APP_BUILD_NUMBER)
                setCustomKey("app_version_name", BuildConfig.VERSION_NAME)
            }
        }
        presence = AppPresence(
            applicationContext,
            FirebaseFirestore.getInstance(getString(R.string.firestore_database_id)),
            lifecycleScope
        )
        Coil.setImageLoader {
            ImageLoader.Builder(applicationContext)
                .memoryCache {
                    MemoryCache.Builder(applicationContext)
                        .maxSizePercent(0.10)
                        .build()
                }
                .diskCache {
                    DiskCache.Builder()
                        .directory(applicationContext.cacheDir.resolve("image_cache"))
                        .maxSizeBytes(16L * 1024L * 1024L)
                        .build()
                }
                .respectCacheHeaders(false)
                .build()
        }
        enableEdgeToEdge()
        captureIncomingIntent(intent)
        val settingsStore = AppSettingsStore(applicationContext)
        setContent {
            val settings by settingsStore.settings.collectAsStateWithLifecycle()
            val systemDark = isSystemInDarkTheme()
            val darkTheme = when (settings.themeMode) {
                AppSettings.THEME_LIGHT -> false
                AppSettings.THEME_SYSTEM -> systemDark
                else -> true
            }
            val baseContext = LocalContext.current
            val baseConfig = LocalConfiguration.current
            val effectiveLang = remember(settings.language, baseConfig) {
                val sysLang = baseConfig.locales.get(0)?.language.orEmpty()
                resolveEffectiveLanguage(settings.language, sysLang)
            }
            val localizedConfig = remember(baseConfig, effectiveLang) {
                buildLocalizedConfiguration(baseConfig, effectiveLang)
            }
            val localizedContext = remember(baseContext, effectiveLang) {
                createLocalizedContext(baseContext, effectiveLang)
            }
            val layoutDirection = if (isRtlLanguage(effectiveLang)) {
                LayoutDirection.Rtl
            } else {
                LayoutDirection.Ltr
            }

            CompositionLocalProvider(
                LocalContext provides localizedContext,
                LocalConfiguration provides localizedConfig,
                LocalLayoutDirection provides layoutDirection
            ) {
                PhaseSyncTheme(darkTheme = darkTheme) {
                    val incomingMedia by pendingIncomingMedia.collectAsStateWithLifecycle()
                    AppNavigation(
                        settings = settings,
                        settingsStore = settingsStore,
                        incomingMedia = incomingMedia,
                        onConsumeIncomingMedia = { _pendingIncomingMedia.value = null },
                        onActiveRoomChanged = { code -> presence?.setActiveRoom(code) }
                    )
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        presence?.start()
    }

    override fun onStop() {
        presence?.stop()
        super.onStop()
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        presence?.interaction()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureIncomingIntent(intent)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_UI_HIDDEN) {
            runCatching { Coil.imageLoader(applicationContext).memoryCache?.clear() }
        }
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
    settings: AppSettings,
    settingsStore: AppSettingsStore,
    incomingMedia: IncomingMediaIntent? = null,
    onConsumeIncomingMedia: () -> Unit = {},
    onActiveRoomChanged: (String) -> Unit = {}
) {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    AnimatedContent(
        targetState = currentUser?.uid,
        transitionSpec = {
            (fadeIn(animationSpec = tween(280)) + scaleIn(initialScale = 0.985f, animationSpec = tween(280))) togetherWith
                fadeOut(animationSpec = tween(180))
        },
        label = "auth_nav_transition"
    ) { uid ->
        if (uid == null) {
            AuthScreen(
                settings = settings,
                settingsStore = settingsStore,
                onAuthSuccess = { currentUser = Firebase.auth.currentUser }
            )
        } else {
            key(uid) {
                AuthenticatedNavGraph(
                    currentUserId = uid,
                    settings = settings,
                    settingsStore = settingsStore,
                    incomingMedia = incomingMedia,
                    onConsumeIncomingMedia = onConsumeIncomingMedia,
                    onActiveRoomChanged = onActiveRoomChanged
                )
            }
        }
    }
}

@Composable
private fun AuthenticatedNavGraph(
    currentUserId: String,
    settings: AppSettings,
    settingsStore: AppSettingsStore,
    incomingMedia: IncomingMediaIntent?,
    onConsumeIncomingMedia: () -> Unit,
    onActiveRoomChanged: (String) -> Unit
) {
    val navController = rememberNavController()

    NavHost(
        navController = navController,
        startDestination = ROUTE_LOBBY
    ) {
        composable(ROUTE_LOBBY) {
            DisposableEffect(Unit) {
                onActiveRoomChanged("")
                onDispose { }
            }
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
                settings = settings,
                settingsStore = settingsStore,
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
            DisposableEffect(roomCode) {
                onActiveRoomChanged(roomCode)
                onDispose { onActiveRoomChanged("") }
            }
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
                settings = settings,
                settingsStore = settingsStore,
                incomingMedia = incomingMedia,
                onConsumeIncomingMedia = onConsumeIncomingMedia,
                onBack = { navController.popBackStack() }
            )
        }
    }
}

private const val ROUTE_LOBBY = "lobby"
private const val ROUTE_ROOM = "room/{roomCode}"
