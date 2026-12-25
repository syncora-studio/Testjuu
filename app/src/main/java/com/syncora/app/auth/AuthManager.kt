package com.syncora.app.auth

import com.syncora.app.ui.motion.SyncoraAnimatedEmblem
import com.syncora.app.ui.motion.cinemaPressScale
import com.syncora.app.ui.motion.screenEntrance
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.GetCredentialUnsupportedException
import androidx.credentials.exceptions.NoCredentialException
import com.syncora.app.R
import com.syncora.app.data.AppSettings
import com.syncora.app.data.AppSettingsStore
import com.syncora.app.ui.components.SettingsSheet
import com.syncora.app.ui.components.liquidGlass
import com.syncora.app.ui.components.tvFocusHalo
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

tailrec fun Context?.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

fun attemptAutoSignIn(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onUnauthenticated: () -> Unit,
    scope: CoroutineScope
) {
    if (Firebase.auth.currentUser != null) {
        onAuthSuccess()
        return
    }
    val activity = context.findActivity() ?: run {
        onUnauthenticated()
        return
    }
    val activeCredentialManager = CredentialManager.create(activity)
    val clientId = try {
        context.getString(R.string.default_web_client_id)
    } catch (_: Exception) {
        onUnauthenticated()
        return
    }
    val googleIdOption = GetGoogleIdOption.Builder()
        .setFilterByAuthorizedAccounts(true)
        .setServerClientId(clientId)
        .setAutoSelectEnabled(true)
        .build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(googleIdOption)
        .build()
    scope.launch {
        try {
            val cred = activeCredentialManager.getCredential(activity, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                onAuthSuccess()
            } else {
                onUnauthenticated()
            }
        } catch (_: NoCredentialException) {
            onUnauthenticated()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            onUnauthenticated()
        }
    }
}

private suspend fun signInWithCredentialResult(
    credential: androidx.credentials.Credential
): Boolean {
    if (credential is CustomCredential && credential.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
        val token = GoogleIdTokenCredential.createFrom(credential.data).idToken
        Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
        return true
    }
    return false
}

fun onGoogleSignInClicked(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    scope: CoroutineScope,
    onAuthCancelled: () -> Unit = {}
) {
    val activity = context.findActivity() ?: run {
        onAuthError(context.getString(R.string.auth_err_no_activity))
        return
    }
    val activeCredentialManager = CredentialManager.create(activity)
    val clientId = try {
        context.getString(R.string.default_web_client_id)
    } catch (_: Exception) {
        onAuthError(context.getString(R.string.auth_err_missing_config))
        return
    }

    val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
    val primaryRequest = GetCredentialRequest.Builder()
        .addCredentialOption(signInOption)
        .build()

    scope.launch {
        try {
            val cred = activeCredentialManager.getCredential(activity, primaryRequest).credential
            if (signInWithCredentialResult(cred)) {
                onAuthSuccess()
            } else {
                onAuthError(context.getString(R.string.auth_err_failed))
            }
        } catch (e: GetCredentialCancellationException) {
            Log.w("Auth", "Google Sign-In cancelled or dismissed: ${e.message}", e)
            onAuthCancelled()
        } catch (e: CancellationException) {
            throw e
        } catch (primaryError: GetCredentialException) {
            Log.w(
                "Auth",
                "Primary Google Sign-In fallback triggered (${primaryError::class.simpleName}): ${primaryError.message}",
                primaryError
            )
            try {
                val googleIdOption = GetGoogleIdOption.Builder()
                    .setFilterByAuthorizedAccounts(false)
                    .setServerClientId(clientId)
                    .setAutoSelectEnabled(false)
                    .build()
                val fallbackRequest = GetCredentialRequest.Builder()
                    .addCredentialOption(googleIdOption)
                    .build()
                val fallbackCred = activeCredentialManager.getCredential(activity, fallbackRequest).credential
                if (signInWithCredentialResult(fallbackCred)) {
                    onAuthSuccess()
                } else {
                    onAuthError(context.getString(R.string.auth_err_failed))
                }
            } catch (e: GetCredentialCancellationException) {
                Log.w("Auth", "Google Sign-In fallback cancelled: ${e.message}", e)
                onAuthCancelled()
            } catch (e: NoCredentialException) {
                Log.w("Auth", "No Google credentials available: ${e.message}", e)
                onAuthError(context.getString(R.string.auth_err_no_account))
            } catch (e: GetCredentialUnsupportedException) {
                Log.w("Auth", "Credential Manager unsupported: ${e.message}", e)
                onAuthError(context.getString(R.string.auth_err_provider_unavailable))
            } catch (e: GetCredentialProviderConfigurationException) {
                Log.w("Auth", "Credential provider misconfigured: ${e.message}", e)
                onAuthError(context.getString(R.string.auth_err_provider_unavailable))
            } catch (e: CancellationException) {
                throw e
            } catch (fallbackError: Exception) {
                Log.e("Auth", "Google Sign-In failed after fallback", fallbackError)
                onAuthError(mapReadableAuthError(context, fallbackError))
            }
        } catch (e: Exception) {
            Log.e("Auth", "Google Sign-In failed", e)
            onAuthError(mapReadableAuthError(context, e))
        }
    }
}

private fun mapReadableAuthError(context: Context, error: Throwable): String {
    val raw = error.localizedMessage.orEmpty()
    return when {
        raw.contains("activity", ignoreCase = true) -> context.getString(R.string.auth_err_provider_unavailable)
        raw.contains("NoCredential", ignoreCase = true) -> context.getString(R.string.auth_err_no_account)
        raw.isNotBlank() -> raw
        else -> context.getString(R.string.auth_err_failed)
    }
}

fun signOut(
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    onSignOutComplete: () -> Unit = {}
) {
    scope.launch {
        withContext(NonCancellable) {
            try {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w("Auth", "Failed to clear credential state: ${e.message}")
            } finally {
                Firebase.auth.signOut()
                onSignOutComplete()
            }
        }
    }
}

private data class OnboardingSlide(
    val isBrandMark: Boolean,
    val icon: ImageVector?,
    val titleRes: Int,
    val bodyRes: Int
)

private val ONBOARDING_SLIDES = listOf(
    OnboardingSlide(
        isBrandMark = true,
        icon = null,
        titleRes = R.string.auth_tut_step1_title,
        bodyRes = R.string.auth_tut_step1_body
    ),
    OnboardingSlide(
        isBrandMark = false,
        icon = Icons.Outlined.GraphicEq,
        titleRes = R.string.auth_tut_step2_title,
        bodyRes = R.string.auth_tut_step2_body
    ),
    OnboardingSlide(
        isBrandMark = false,
        icon = Icons.Outlined.ChatBubbleOutline,
        titleRes = R.string.auth_tut_step3_title,
        bodyRes = R.string.auth_tut_step3_body
    )
)

@Composable
fun AuthScreen(
    settings: AppSettings = AppSettings(),
    settingsStore: AppSettingsStore? = null,
    onAuthSuccess: () -> Unit
) {
    val context = LocalContext.current
    val hostActivity = remember(context) { context.findActivity() }
    val scope = rememberCoroutineScope()
    val credentialManager = remember(hostActivity ?: context) {
        CredentialManager.create(hostActivity ?: context)
    }

    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var showSettings by remember { mutableStateOf(false) }

    val isTv = remember(context) {
        val uiModeManager = context.getSystemService(Context.UI_MODE_SERVICE) as? android.app.UiModeManager
        uiModeManager?.currentModeType == android.content.res.Configuration.UI_MODE_TYPE_TELEVISION
    }
    val pagerState = rememberPagerState(
        initialPage = if (isTv) ONBOARDING_SLIDES.lastIndex else 0,
        pageCount = { ONBOARDING_SLIDES.size }
    )
    val isLastStep = pagerState.currentPage == ONBOARDING_SLIDES.lastIndex

    BackHandler(enabled = pagerState.currentPage > 0) {
        scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
    }

    LaunchedEffect(Unit) {
        attemptAutoSignIn(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = onAuthSuccess,
            onUnauthenticated = {},
            scope = scope
        )
    }

    val startSignIn: () -> Unit = {
        errorMessage = null
        isLoading = true
        onGoogleSignInClicked(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = {
                isLoading = false
                onAuthSuccess()
            },
            onAuthError = { msg ->
                isLoading = false
                errorMessage = msg
            },
            scope = scope,
            onAuthCancelled = { isLoading = false }
        )
    }

    val primaryColor = MaterialTheme.colorScheme.primary
    val onPrimaryColor = MaterialTheme.colorScheme.onPrimary
    val bgColor = MaterialTheme.colorScheme.background

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor)
    ) {
        // Cinema Pulse theatrical coral-amber ambient stage glow
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(primaryColor.copy(alpha = 0.22f), Color.Transparent),
                    center = Offset(size.width * 0.5f, size.height * 0.30f),
                    radius = size.maxDimension * 0.58f
                )
            )
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0x1FFFB84D), Color.Transparent),
                    center = Offset(size.width * 0.82f, size.height * 0.72f),
                    radius = size.maxDimension * 0.44f
                )
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .screenEntrance()
                .widthIn(max = 460.dp)
                .align(Alignment.Center)
                .padding(horizontal = 24.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Minimal header: logo + wordmark on left, Skip + Settings on right
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    SyncoraAnimatedEmblem(
                        size = 28.dp,
                        animateOnMount = false,
                        showPulseRing = false
                    )
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    AnimatedVisibility(visible = !isLastStep, enter = fadeIn(), exit = fadeOut()) {
                        TextButton(
                            onClick = {
                                scope.launch { pagerState.animateScrollToPage(ONBOARDING_SLIDES.lastIndex) }
                            },
                            modifier = Modifier
                                .tvFocusHalo(CircleShape)
                                .testTag("auth_tut_skip")
                        ) {
                            Text(
                                text = stringResource(R.string.auth_tut_skip),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    if (settingsStore != null) {
                        IconButton(
                            onClick = { showSettings = true },
                            modifier = Modifier
                                .tvFocusHalo(CircleShape)
                                .testTag("auth_settings_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Settings,
                                contentDescription = stringResource(R.string.cd_settings),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Centered swipeable 3-step tutorial leading straight into sign-in
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .testTag("auth_tutorial_pager")
            ) { page ->
                val slide = ONBOARDING_SLIDES[page]
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(112.dp)
                            .liquidGlass(shape = RoundedCornerShape(32.dp), elevated = true),
                        contentAlignment = Alignment.Center
                    ) {
                        if (slide.isBrandMark) {
                            SyncoraAnimatedEmblem(
                                size = 76.dp,
                                animateOnMount = true,
                                showPulseRing = true
                            )
                        } else if (slide.icon != null) {
                            Icon(
                                imageVector = slide.icon,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(44.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(28.dp))

                    Text(
                        text = stringResource(slide.titleRes),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onBackground,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    Text(
                        text = stringResource(slide.bodyRes),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.widthIn(max = 320.dp)
                    )
                }
            }

            // Minimal bottom action zone: dots + Next (steps 1-2) morphing into Google Sign-In (step 3)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ONBOARDING_SLIDES.indices.forEach { idx ->
                        val selected = idx == pagerState.currentPage
                        val dotWidth by animateDpAsState(
                            targetValue = if (selected) 24.dp else 8.dp,
                            animationSpec = spring(dampingRatio = 0.8f),
                            label = "tut_dot_width"
                        )
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clickable {
                                    scope.launch { pagerState.animateScrollToPage(idx) }
                                }
                                .testTag("auth_tut_dot_$idx"),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(width = dotWidth, height = 8.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (selected) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.outline
                                    )
                            )
                        }
                    }
                }

                AnimatedVisibility(
                    visible = errorMessage != null,
                    enter = fadeIn(tween(180)),
                    exit = fadeOut(tween(140))
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.9f),
                        shape = MaterialTheme.shapes.small,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.65f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = errorMessage.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { errorMessage = null },
                                modifier = Modifier.tvFocusHalo(CircleShape)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = stringResource(R.string.cd_dismiss_error),
                                    tint = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                AnimatedContent(
                    targetState = isLastStep,
                    transitionSpec = {
                        fadeIn(tween(180)) togetherWith fadeOut(tween(140))
                    },
                    label = "auth_primary_cta"
                ) { onFinalStep ->
                    if (!onFinalStep) {
                        val nextInteraction = remember { MutableInteractionSource() }
                        Button(
                            onClick = {
                                scope.launch {
                                    pagerState.animateScrollToPage(pagerState.currentPage + 1)
                                }
                            },
                            interactionSource = nextInteraction,
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = primaryColor,
                                contentColor = onPrimaryColor
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .cinemaPressScale(nextInteraction)
                                .tvFocusHalo(CircleShape)
                                .testTag("auth_tut_next")
                        ) {
                            Text(
                                text = stringResource(R.string.auth_tut_next),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                    } else {
                        val googleInteraction = remember { MutableInteractionSource() }
                        Button(
                            onClick = startSignIn,
                            enabled = !isLoading,
                            interactionSource = googleInteraction,
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = primaryColor,
                                contentColor = onPrimaryColor,
                                disabledContainerColor = primaryColor.copy(alpha = 0.65f),
                                disabledContentColor = onPrimaryColor
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .cinemaPressScale(googleInteraction)
                                .tvFocusHalo(CircleShape)
                                .testTag("google_sign_in_button")
                        ) {
                            if (isLoading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    color = onPrimaryColor,
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Surface(
                                    shape = CircleShape,
                                    color = Color.White,
                                    modifier = Modifier.size(24.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        GoogleEmblemCanvas(modifier = Modifier.size(15.dp))
                                    }
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = stringResource(R.string.sign_in_google),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSettings && settingsStore != null) {
        SettingsSheet(
            settings = settings,
            settingsStore = settingsStore,
            onDismiss = { showSettings = false }
        )
    }
}

@Composable
private fun GoogleEmblemCanvas(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val s = size.minDimension
        val strokeWidth = s * 0.22f
        val inset = strokeWidth / 2f
        val arcSize = Size(s - strokeWidth, s - strokeWidth)
        val topLeft = Offset(inset, inset)
        drawArc(
            color = Color(0xFF4285F4),
            startAngle = -15f,
            sweepAngle = 105f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
        )
        drawArc(
            color = Color(0xFF34A853),
            startAngle = 90f,
            sweepAngle = 95f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
        )
        drawArc(
            color = Color(0xFFFBBC05),
            startAngle = 185f,
            sweepAngle = 60f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
        )
        drawArc(
            color = Color(0xFFEA4335),
            startAngle = 245f,
            sweepAngle = 70f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
        )
        drawLine(
            color = Color(0xFF4285F4),
            start = Offset(s * 0.52f, s * 0.5f),
            end = Offset(s * 0.92f, s * 0.5f),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Butt
        )
    }
}
