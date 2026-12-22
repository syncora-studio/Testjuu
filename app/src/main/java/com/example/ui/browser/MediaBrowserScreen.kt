package com.example.ui.browser

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.os.Message
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.auth.findActivity
import com.example.data.MediaSourceType
import com.example.data.MediaUrlParser
import com.example.data.ParsedMedia
import com.example.ui.components.tvFocusHalo
import com.example.ui.theme.DiscordGreen
import com.example.ui.theme.MonoMicroLabel
import java.io.ByteArrayInputStream
import java.net.URLEncoder
import java.util.Locale

private const val BROWSER_HOME_URL = "https://www.google.com/?hl=en"

private data class QuickSite(
    val label: String,
    val url: String
)

private val QUICK_SITES = listOf(
    QuickSite("Google", BROWSER_HOME_URL),
    QuickSite("YouTube", "https://m.youtube.com"),
    QuickSite("Archive", "https://archive.org/details/movies"),
    QuickSite("Sintel", "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/Sintel.mp4")
)

private const val COSMETIC_AD_SHIELD_JS = """
(function(){
  if(window.__syncoraShieldApplied)return;
  window.__syncoraShieldApplied=true;
  var style=document.createElement('style');
  style.id='syncora-ad-shield';
  style.textContent=[
    'ins.adsbygoogle',
    '[id^="div-gpt-ad"]',
    '[id^="google_ads_iframe"]',
    'iframe[src*="doubleclick.net"]',
    'iframe[src*="googlesyndication.com"]',
    'iframe[src*="exoclick.com"]',
    'iframe[src*="adsterra.com"]',
    'iframe[src*="popads"]',
    '[class*="taboola"]',
    '[class*="outbrain"]',
    '[class*="ad-banner"]',
    '[class*="ad-container"]',
    '[data-ad-slot]',
    '.ad-overlay',
    '.popunder'
  ].join(',')+'{display:none!important;visibility:hidden!important;height:0!important;max-height:0!important;pointer-events:none!important;}';
  (document.head||document.documentElement).appendChild(style);
  var origOpen=window.open;
  window.open=function(u,t,f){
    try{
      if(!u)return null;
      var s=String(u).toLowerCase();
      if(/doubleclick|googlesyndication|popads|popcash|propellerads|adsterra|exoclick|clickadu|juicyads|trafficjunky|hilltopads|monetag/.test(s)){
        return null;
      }
      if(s.startsWith('http://')||s.startsWith('https://')){
        window.location.href=u;
        return window;
      }
    }catch(e){}
    return origOpen?origOpen.call(window,u,t,f):null;
  };
})();
"""

private const val MEDIA_PROBE_JS = """
(function(){
  if(window.__syncoraProbeBound)return;
  window.__syncoraProbeBound=true;
  var last='';
  function send(u){
    if(!u||typeof u!=='string')return;
    u=u.trim();
    if(u.indexOf('http')!==0||u.indexOf('blob:')===0||u===last)return;
    last=u;
    try{
      if(window.SyncoraMediaBridge){
        window.SyncoraMediaBridge.onMediaFound(u, document.title||'');
      }
    }catch(e){}
  }
  function scan(){
    try{
      var og=document.querySelector('meta[property="og:video:secure_url"],meta[property="og:video:url"],meta[property="og:video"]');
      if(og&&og.content)send(og.content);
      var vids=document.querySelectorAll('video');
      for(var i=0;i<vids.length;i++){
        var v=vids[i];
        var src=v.currentSrc||v.src||'';
        if(src)send(src);
        var sources=v.querySelectorAll('source');
        for(var j=0;j<sources.length;j++){
          if(sources[j].src)send(sources[j].src);
        }
      }
      var lds=document.querySelectorAll('script[type="application/ld+json"]');
      for(var k=0;k<lds.length;k++){
        var t=lds[k].textContent||'';
        var m=t.match(/"contentUrl"\s*:\s*"(https?:[^"]+)"/i);
        if(m&&m[1])send(m[1]);
      }
    }catch(e){}
  }
  document.addEventListener('play',function(e){
    var v=e.target;
    if(v&&v.tagName==='VIDEO'){
      var src=v.currentSrc||v.src||'';
      if(src)send(src);
      else scan();
    }
  },true);
  var pending=false;
  var mo=new MutationObserver(function(){
    if(pending)return;
    pending=true;
    setTimeout(function(){pending=false;scan();},900);
  });
  if(document.body)mo.observe(document.body,{childList:true,subtree:true});
  scan();
  setTimeout(scan,1500);
})();
"""

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun MediaBrowserScreen(
    adShieldEnabled: Boolean,
    busy: Boolean,
    onToggleAdShield: (Boolean) -> Unit,
    onWatchWithFriends: (title: String, url: String, posterUrl: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val focusManager = LocalFocusManager.current
    val currentAdShield by rememberUpdatedState(adShieldEnabled)

    var addressText by remember { mutableStateOf(BROWSER_HOME_URL) }
    var currentUrl by remember { mutableStateOf(BROWSER_HOME_URL) }
    var currentPageTitle by remember { mutableStateOf("Google") }
    var loadProgress by remember { mutableIntStateOf(0) }
    var isLoading by remember { mutableStateOf(false) }
    var canGoBack by remember { mutableStateOf(false) }
    var canGoForward by remember { mutableStateOf(false) }
    var blockedCount by remember { mutableIntStateOf(0) }
    var detectedMedia by remember { mutableStateOf<ParsedMedia?>(null) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var lastDetectedMs by remember { mutableLongStateOf(0L) }

    // Dedicated fullscreen video custom view state (fixes players where fullscreen didn't respond)
    var fullscreenView by remember { mutableStateOf<View?>(null) }
    var fullscreenCallback by remember { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }

    val setImmersiveBars: (Boolean) -> Unit = { immersive ->
        val window = context.findActivity()?.window
        if (window != null) {
            val controller = WindowCompat.getInsetsController(window, hostView)
            if (immersive) {
                controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    val exitFullscreen: () -> Unit = {
        fullscreenCallback?.onCustomViewHidden()
        fullscreenCallback = null
        fullscreenView = null
        setImmersiveBars(false)
    }

    val navigateTo: (String) -> Unit = { rawInput ->
        val target = resolveBrowserInput(rawInput)
        if (target.isNotEmpty()) {
            focusManager.clearFocus()
            addressText = target
            currentUrl = target
            detectedMedia = MediaUrlParser.detectSupportedPageMedia(target, currentPageTitle)
            webViewRef?.loadUrl(target)
        }
    }

    val refreshNavState: (WebView?) -> Unit = { view ->
        canGoBack = view?.canGoBack() == true
        canGoForward = view?.canGoForward() == true
    }

    val updateDetectedFromUrl: (String, String) -> Unit = { url, title ->
        val found = MediaUrlParser.detectSupportedPageMedia(url, title)
        if (found != null) {
            detectedMedia = found
        } else if (url.startsWith("http", ignoreCase = true) && !MediaUrlParser.isDirectVideoStreamUrl(url)) {
            val isSameHostYoutube = detectedMedia?.type == MediaSourceType.YOUTUBE &&
                MediaUrlParser.extractYoutubeId(url) != null
            if (!isSameHostYoutube) {
                detectedMedia = null
            }
        }
    }

    val reportDetectedCandidate: (String, String) -> Unit = { candidateUrl, title ->
        val now = System.currentTimeMillis()
        if (now - lastDetectedMs >= 650L && MediaUrlParser.extractYoutubeId(currentUrl) == null) {
            val candidate = MediaUrlParser.detectSupportedPageMedia(candidateUrl, title)
                ?: if (candidateUrl.startsWith("http", ignoreCase = true) &&
                    !candidateUrl.contains("googlevideo.com", ignoreCase = true) &&
                    !MediaUrlParser.isBlockedAdRequest(
                        runCatching { android.net.Uri.parse(candidateUrl).host.orEmpty() }.getOrDefault(""),
                        candidateUrl
                    )
                ) {
                    MediaUrlParser.parse(candidateUrl, title).getOrNull()
                } else null
            if (candidate != null) {
                lastDetectedMs = now
                detectedMedia = candidate
            }
        }
    }

    BackHandler(enabled = fullscreenView != null || canGoBack) {
        if (fullscreenView != null) {
            exitFullscreen()
        } else {
            webViewRef?.goBack()
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                    webViewRef?.onPause()
                    webViewRef?.pauseTimers()
                }
                Lifecycle.Event.ON_RESUME -> {
                    webViewRef?.resumeTimers()
                    webViewRef?.onResume()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            if (fullscreenView != null) {
                setImmersiveBars(false)
            }
            webViewRef?.apply {
                stopLoading()
                removeJavascriptInterface("SyncoraMediaBridge")
                clearCache(false)
                removeAllViews()
                destroy()
            }
            webViewRef = null
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Compact brushed-silver address bar
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        IconButton(
                            onClick = { webViewRef?.goBack() },
                            enabled = canGoBack,
                            modifier = Modifier
                                .tvFocusHalo(CircleShape)
                                .testTag("browser_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = stringResource(R.string.browser_cd_back),
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        IconButton(
                            onClick = { navigateTo(BROWSER_HOME_URL) },
                            modifier = Modifier
                                .tvFocusHalo(CircleShape)
                                .testTag("browser_home_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Home,
                                contentDescription = "Home",
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        OutlinedTextField(
                            value = addressText,
                            onValueChange = { addressText = it.take(1000) },
                            placeholder = {
                                Text(
                                    text = stringResource(R.string.browser_url_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodySmall.copy(
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            shape = CircleShape,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Uri,
                                imeAction = ImeAction.Go
                            ),
                            keyboardActions = KeyboardActions(
                                onGo = { navigateTo(addressText) }
                            ),
                            trailingIcon = {
                                if (addressText.isNotEmpty()) {
                                    IconButton(
                                        onClick = { addressText = "" },
                                        modifier = Modifier.testTag("browser_clear_url")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Close,
                                            contentDescription = stringResource(R.string.cd_dismiss_error),
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("browser_url_input")
                        )
                        IconButton(
                            onClick = { webViewRef?.reload() },
                            modifier = Modifier
                                .tvFocusHalo(CircleShape)
                                .testTag("browser_reload_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Refresh,
                                contentDescription = stringResource(R.string.browser_cd_reload),
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }

                    // Quick sites + Ad Shield + Forward row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = if (adShieldEnabled) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            },
                            shape = CircleShape,
                            border = BorderStroke(
                                1.dp,
                                if (adShieldEnabled) DiscordGreen.copy(alpha = 0.5f)
                                else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .tvFocusHalo(CircleShape)
                                .clip(CircleShape)
                                .clickable { onToggleAdShield(!adShieldEnabled) }
                                .testTag("browser_shield_toggle")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Shield,
                                    contentDescription = null,
                                    tint = if (adShieldEnabled) DiscordGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = if (adShieldEnabled && blockedCount > 0) {
                                        stringResource(R.string.browser_shield_blocked, blockedCount)
                                    } else {
                                        stringResource(
                                            if (adShieldEnabled) R.string.browser_shield_on
                                            else R.string.browser_shield_off
                                        )
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (adShieldEnabled) DiscordGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }

                        if (canGoForward) {
                            IconButton(
                                onClick = { webViewRef?.goForward() },
                                modifier = Modifier
                                    .tvFocusHalo(CircleShape)
                                    .testTag("browser_forward_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                                    contentDescription = stringResource(R.string.browser_cd_forward),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        QUICK_SITES.forEach { site ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                shape = CircleShape,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .tvFocusHalo(CircleShape)
                                    .clip(CircleShape)
                                    .clickable { navigateTo(site.url) }
                                    .testTag("browser_quick_${site.label.lowercase(Locale.ROOT)}")
                            ) {
                                Text(
                                    text = site.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (isLoading && loadProgress in 1..99) {
                LinearProgressIndicator(
                    progress = { loadProgress / 100f },
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                )
            }

            // Browser Viewport + Floating "Watch with friends" bar
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background)
            ) {
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            isFocusable = true
                            isFocusableInTouchMode = true
                            setLayerType(View.LAYER_TYPE_HARDWARE, null)

                            settings.apply {
                                javaScriptEnabled = true
                                domStorageEnabled = true
                                databaseEnabled = true
                                mediaPlaybackRequiresUserGesture = false
                                loadWithOverviewMode = true
                                useWideViewPort = true
                                builtInZoomControls = true
                                displayZoomControls = false
                                setSupportZoom(true)
                                setSupportMultipleWindows(true)
                                javaScriptCanOpenWindowsAutomatically = false
                                cacheMode = WebSettings.LOAD_DEFAULT
                                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                                // Clean mobile Chrome User-Agent without WebView "; wv" token
                                userAgentString = userAgentString
                                    .replace("; wv", "")
                                    .replace(Regex("""Version/\d+\.\d+\s*"""), "")
                            }

                            val webViewInstance = this
                            CookieManager.getInstance().apply {
                                setAcceptCookie(true)
                                setAcceptThirdPartyCookies(webViewInstance, true)
                            }

                            addJavascriptInterface(
                                object {
                                    @JavascriptInterface
                                    fun onMediaFound(url: String?, title: String?) {
                                        val safeUrl = url.orEmpty().trim()
                                        if (safeUrl.isNotEmpty()) {
                                            post {
                                                reportDetectedCandidate(
                                                    safeUrl,
                                                    title.orEmpty().ifBlank { currentPageTitle }
                                                )
                                            }
                                        }
                                    }
                                },
                                "SyncoraMediaBridge"
                            )

                            webChromeClient = object : WebChromeClient() {
                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    loadProgress = newProgress
                                    isLoading = newProgress < 100
                                }

                                override fun onReceivedTitle(view: WebView?, title: String?) {
                                    val clean = title.orEmpty().trim()
                                    if (clean.isNotEmpty()) {
                                        currentPageTitle = clean
                                        updateDetectedFromUrl(view?.url.orEmpty(), clean)
                                    }
                                }

                                override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                                    if (view == null) return
                                    if (fullscreenView != null) {
                                        callback?.onCustomViewHidden()
                                        return
                                    }
                                    fullscreenView = view
                                    fullscreenCallback = callback
                                    setImmersiveBars(true)
                                }

                                override fun onHideCustomView() {
                                    exitFullscreen()
                                }

                                override fun onCreateWindow(
                                    view: WebView?,
                                    isDialog: Boolean,
                                    isUserGesture: Boolean,
                                    resultMsg: Message?
                                ): Boolean {
                                    // Route legitimate _blank video links into the same WebView instead of dropping them
                                    val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                                    val tempWebView = WebView(ctx).apply {
                                        webViewClient = object : WebViewClient() {
                                            override fun shouldOverrideUrlLoading(
                                                w: WebView?,
                                                req: WebResourceRequest?
                                            ): Boolean {
                                                val targetUrl = req?.url?.toString().orEmpty()
                                                val host = req?.url?.host.orEmpty()
                                                val path = req?.url?.path.orEmpty()
                                                if (targetUrl.startsWith("http", ignoreCase = true) &&
                                                    !(currentAdShield && MediaUrlParser.isBlockedAdRequest(host, path))
                                                ) {
                                                    view?.loadUrl(targetUrl)
                                                } else if (currentAdShield) {
                                                    view?.post { blockedCount += 1 }
                                                }
                                                destroy()
                                                return true
                                            }
                                        }
                                    }
                                    transport.webView = tempWebView
                                    resultMsg.sendToTarget()
                                    return true
                                }
                            }

                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): Boolean {
                                    val targetUri = request?.url ?: return false
                                    val scheme = targetUri.scheme?.lowercase(Locale.ROOT).orEmpty()
                                    if (scheme != "http" && scheme != "https") {
                                        return true
                                    }
                                    val host = targetUri.host.orEmpty()
                                    val path = targetUri.path.orEmpty()
                                    if (currentAdShield && MediaUrlParser.isBlockedAdRequest(host, path)) {
                                        view?.post { blockedCount += 1 }
                                        return true
                                    }
                                    return false
                                }

                                override fun shouldInterceptRequest(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): WebResourceResponse? {
                                    val reqUri = request?.url ?: return super.shouldInterceptRequest(view, request)
                                    val host = reqUri.host.orEmpty()
                                    val path = reqUri.path.orEmpty()
                                    if (currentAdShield && MediaUrlParser.isBlockedAdRequest(host, path)) {
                                        view?.post { blockedCount += 1 }
                                        return WebResourceResponse(
                                            "text/plain",
                                            "utf-8",
                                            ByteArrayInputStream(ByteArray(0))
                                        )
                                    }
                                    val reqUrlStr = reqUri.toString()
                                    if (MediaUrlParser.isDirectVideoStreamUrl(reqUrlStr)) {
                                        view?.post {
                                            reportDetectedCandidate(reqUrlStr, currentPageTitle)
                                        }
                                    }
                                    return super.shouldInterceptRequest(view, request)
                                }

                                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                    val safeUrl = url.orEmpty()
                                    if (safeUrl.isNotEmpty()) {
                                        currentUrl = safeUrl
                                        addressText = safeUrl
                                        updateDetectedFromUrl(safeUrl, currentPageTitle)
                                    }
                                    refreshNavState(view)
                                }

                                override fun doUpdateVisitedHistory(
                                    view: WebView?,
                                    url: String?,
                                    isReload: Boolean
                                ) {
                                    val safeUrl = url.orEmpty()
                                    if (safeUrl.isNotEmpty()) {
                                        currentUrl = safeUrl
                                        addressText = safeUrl
                                        updateDetectedFromUrl(safeUrl, view?.title.orEmpty())
                                    }
                                    refreshNavState(view)
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    isLoading = false
                                    loadProgress = 100
                                    val safeUrl = url.orEmpty()
                                    val title = view?.title.orEmpty()
                                    if (title.isNotBlank()) currentPageTitle = title
                                    updateDetectedFromUrl(safeUrl, title)
                                    refreshNavState(view)
                                    if (currentAdShield) {
                                        view?.evaluateJavascript(COSMETIC_AD_SHIELD_JS, null)
                                    }
                                    view?.evaluateJavascript(MEDIA_PROBE_JS, null)
                                }
                            }

                            webViewRef = this
                            loadUrl(BROWSER_HOME_URL)
                        }
                    },
                    update = { view ->
                        webViewRef = view
                    },
                    modifier = Modifier.fillMaxSize()
                )

                // Floating brushed-silver "Watch with friends" bar when a video is detected
                val media = detectedMedia
                androidx.compose.animation.AnimatedVisibility(
                    visible = media != null && fullscreenView == null,
                    enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                    exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 12.dp, vertical = 14.dp)
                ) {
                    if (media != null) {
                        val posterUrl = if (media.type == MediaSourceType.YOUTUBE && media.youtubeId.isNotBlank()) {
                            MediaUrlParser.youtubeThumbnailUrl(media.youtubeId).orEmpty()
                        } else ""

                        Surface(
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                            shape = RoundedCornerShape(20.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                            tonalElevation = 6.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("browser_detected_banner")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = media.type.wire,
                                            style = MonoMicroLabel,
                                            color = DiscordGreen
                                        )
                                        Text(
                                            text = stringResource(R.string.browser_video_detected),
                                            style = MonoMicroLabel,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Text(
                                        text = media.suggestedTitle,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                Button(
                                    onClick = {
                                        onWatchWithFriends(
                                            media.suggestedTitle.take(80),
                                            media.normalizedUrl,
                                            posterUrl
                                        )
                                    },
                                    enabled = !busy,
                                    shape = CircleShape,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.onBackground,
                                        contentColor = MaterialTheme.colorScheme.background
                                    ),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .tvFocusHalo(CircleShape)
                                        .testTag("browser_watch_with_friends_button")
                                ) {
                                    if (busy) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            color = MaterialTheme.colorScheme.background,
                                            strokeWidth = 2.dp
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Outlined.PlayArrow,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = stringResource(R.string.browser_watch_with_friends),
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // True fullscreen overlay for HTML5/Web video players
        val fsView = fullscreenView
        if (fsView != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .zIndex(100f)
            ) {
                AndroidView(
                    factory = { ctx ->
                        FrameLayout(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            (fsView.parent as? ViewGroup)?.removeView(fsView)
                            addView(fsView)
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
                IconButton(
                    onClick = exitFullscreen,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp)
                        .background(Color.Black.copy(alpha = 0.55f), CircleShape)
                        .testTag("browser_exit_fullscreen_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Exit fullscreen",
                        tint = Color.White
                    )
                }
            }
        }
    }
}

private fun resolveBrowserInput(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return BROWSER_HOME_URL
    if (trimmed.startsWith("http://", ignoreCase = true) ||
        trimmed.startsWith("https://", ignoreCase = true)
    ) {
        return trimmed
    }
    if (trimmed.contains('.') && !trimmed.contains(' ')) {
        return "https://$trimmed"
    }
    val encoded = URLEncoder.encode(trimmed, "UTF-8")
    return "https://www.google.com/search?hl=en&q=$encoded"
}
