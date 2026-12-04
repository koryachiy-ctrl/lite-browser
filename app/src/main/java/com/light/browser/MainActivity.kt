package com.light.browser

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.os.Bundle
import android.os.Process
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.ImageNotSupported
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import java.io.ByteArrayInputStream
import java.net.URLEncoder
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            HyperOsTheme {
                HyperLiteBrowser()
            }
        }
    }
}

@Composable
fun HyperOsTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val scheme = if (dark) {
        darkColorScheme(
            primary = Color(0xFF3482FF),
            surface = Color(0xFF121318),
            surfaceContainer = Color(0xFF1B1D24),
            background = Color(0xFF0E0F13)
        )
    } else {
        lightColorScheme(
            primary = Color(0xFF2272FF),
            surface = Color(0xFFF6F7FB),
            surfaceContainer = Color(0xFFFFFFFF),
            background = Color(0xFFF2F4F8)
        )
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

private val AD_HOSTS = setOf(
    "doubleclick.net",
    "googlesyndication.com",
    "googleadservices.com",
    "google-analytics.com",
    "googletagmanager.com",
    "mc.yandex.ru",
    "an.yandex.ru",
    "ads.vk.com",
    "facebook.net"
)

private fun isBlockedHost(host: String?): Boolean {
    if (host == null) return false
    val lower = host.lowercase()
    return AD_HOSTS.any { lower == it || lower.endsWith(".$it") }
}

private fun readAppRamMb(context: Context): Int {
    return try {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val info = am.getProcessMemoryInfo(intArrayOf(Process.myPid()))
        if (info.isNotEmpty()) info[0].totalPss / 1024 else 0
    } catch (_: Exception) {
        0
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun HyperLiteBrowser() {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val dark = isSystemInDarkTheme()

    var urlText by remember { mutableStateOf("https://lite.duckduckgo.com/lite/") }
    var progress by remember { mutableIntStateOf(100) }
    var canGoBack by remember { mutableStateOf(false) }
    var loadImages by remember { mutableStateOf(true) }
    var ramMb by remember { mutableIntStateOf(readAppRamMb(context)) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var showGeminiSheet by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (true) {
            ramMb = readAppRamMb(context)
            delay(2500L)
        }
    }

    fun navigateTo(raw: String) {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return
        val target = when {
            trimmed.startsWith("http://") || trimmed.startsWith("https://") -> trimmed
            trimmed.contains(".") && !trimmed.contains(" ") -> "https://$trimmed"
            else -> "https://lite.duckduckgo.com/lite/?q=" + URLEncoder.encode(trimmed, "UTF-8")
        }
        urlText = target
        webViewRef?.loadUrl(target)
        focusManager.clearFocus()
    }

    BackHandler(enabled = canGoBack) {
        webViewRef?.goBack()
    }

    val dockBg = if (dark) Color(0xEE1A1C23) else Color(0xEEF7F8FC)
    val dockBorder = if (dark) Color(0x28FFFFFF) else Color(0x1E000000)
    val pillBg = if (dark) Color(0xFF262933) else Color(0xFFE9EDF5)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            // HyperOS 1-3 Floating Squircle Bottom Dock
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                if (progress in 1..99) {
                    LinearProgressIndicator(
                        progress = { progress / 100f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp)
                            .height(2.dp)
                            .clip(RoundedCornerShape(1.dp)),
                        color = Color(0xFF3482FF)
                    )
                    Spacer(Modifier.height(4.dp))
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(26.dp))
                        .background(dockBg)
                        .border(1.dp, dockBorder, RoundedCornerShape(26.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // Bottom Dock Row 1: Gemini button (bottom-left) + Squircle Address Bar + Refresh
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Bottom-left Gemini AI button (HyperOS squircle glow)
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    Brush.linearGradient(
                                        colors = listOf(Color(0xFF3482FF), Color(0xFF7B61FF))
                                    )
                                )
                                .clickable { showGeminiSheet = true },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = "Gemini AI",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        // HyperOS Squircle URL/Search Bar
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(pillBg)
                                .padding(horizontal = 14.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            BasicTextField(
                                value = urlText,
                                onValueChange = { urlText = it },
                                singleLine = true,
                                textStyle = TextStyle(
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = 13.sp
                                ),
                                cursorBrush = SolidColor(Color(0xFF3482FF)),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                                keyboardActions = KeyboardActions(onGo = { navigateTo(urlText) }),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        IconButton(
                            onClick = { webViewRef?.reload() },
                            modifier = Modifier.size(38.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Refresh,
                                contentDescription = "Обновить",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    // Bottom Dock Row 2: Back, Images Eco, Clean RAM, Live RAM MB
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            IconButton(
                                onClick = { webViewRef?.goBack() },
                                enabled = canGoBack,
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.ArrowBack,
                                    contentDescription = "Назад",
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            IconButton(
                                onClick = {
                                    loadImages = !loadImages
                                    webViewRef?.settings?.loadsImagesAutomatically = loadImages
                                    webViewRef?.settings?.blockNetworkImage = !loadImages
                                    Toast.makeText(
                                        context,
                                        if (loadImages) "Картинки включены" else "Картинки выключены (Эко ОЗУ)",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = if (loadImages) Icons.Rounded.Image else Icons.Rounded.ImageNotSupported,
                                    contentDescription = "Картинки",
                                    tint = if (loadImages) MaterialTheme.colorScheme.onSurface else Color(0xFF3482FF),
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            IconButton(
                                onClick = {
                                    webViewRef?.clearCache(true)
                                    webViewRef?.clearHistory()
                                    System.gc()
                                    ramMb = readAppRamMb(context)
                                    Toast.makeText(context, "Очищено • $ramMb МБ", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.CleaningServices,
                                    contentDescription = "Очистить ОЗУ",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        Text(
                            text = "HyperLite • ОЗУ: $ramMb МБ",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            color = Color(0xFF3482FF)
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(bottom = innerPadding.calculateBottomPadding())
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = false
                        settings.databaseEnabled = false
                        settings.cacheMode = WebSettings.LOAD_NO_CACHE
                        settings.loadsImagesAutomatically = loadImages
                        settings.blockNetworkImage = !loadImages
                        settings.setGeolocationEnabled(false)
                        settings.builtInZoomControls = true
                        settings.displayZoomControls = false
                        settings.useWideViewPort = true
                        settings.loadWithOverviewMode = true

                        webViewClient = object : WebViewClient() {
                            override fun shouldInterceptRequest(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): WebResourceResponse? {
                                if (isBlockedHost(request?.url?.host)) {
                                    return WebResourceResponse(
                                        "text/plain",
                                        "utf-8",
                                        ByteArrayInputStream(ByteArray(0))
                                    )
                                }
                                return super.shouldInterceptRequest(view, request)
                            }

                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): Boolean = false

                            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                if (url != null) urlText = url
                                canGoBack = view?.canGoBack() == true
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                canGoBack = view?.canGoBack() == true
                            }
                        }

                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                progress = newProgress
                            }
                        }

                        loadUrl(urlText)
                        webViewRef = this
                    }
                }
            )
        }
    }

    if (showGeminiSheet) {
        GeminiAssistantSheet(
            currentUrl = urlText,
            onDismiss = { showGeminiSheet = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GeminiAssistantSheet(
    currentUrl: String,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var apiKey by remember { mutableStateOf(GeminiHelper.getApiKey(context)) }
    var showKeyField by remember { mutableStateOf(apiKey.isBlank()) }
    var promptText by remember { mutableStateOf("") }
    var replyText by remember { mutableStateOf("Спросите что угодно или нажмите «О странице».") }
    var isLoading by remember { mutableStateOf(false) }

    fun sendQuery(text: String) {
        val key = apiKey.trim()
        if (key.isEmpty()) {
            showKeyField = true
            Toast.makeText(context, "Сначала вставьте Gemini API ключ", Toast.LENGTH_SHORT).show()
            return
        }
        val clean = text.trim()
        if (clean.isEmpty() || isLoading) return
        isLoading = true
        replyText = "Думаю..."
        GeminiHelper.askGemini(key, clean) { res ->
            isLoading = false
            replyText = res.getOrElse { "Ошибка: ${it.message}" }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = Color(0xFF3482FF)
                    )
                    Text("Gemini AI", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                }
                IconButton(onClick = { showKeyField = !showKeyField }) {
                    Icon(Icons.Rounded.Key, contentDescription = "API ключ")
                }
            }

            if (showKeyField) {
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = {
                        apiKey = it
                        GeminiHelper.saveApiKey(context, it)
                    },
                    label = { Text("Gemini API Key (aistudio.google.com)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip(
                    onClick = { sendQuery("Кратко расскажи на русском, что это за сайт и чем он полезен: $currentUrl") },
                    label = { Text("О странице") }
                )
            }

            Surface(
                shape = RoundedCornerShape(20.dp),
                tonalElevation = 2.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 110.dp, max = 260.dp)
            ) {
                Text(
                    text = replyText,
                    fontSize = 14.sp,
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(14.dp)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = promptText,
                    onValueChange = { promptText = it },
                    placeholder = { Text("Спросить Gemini...") },
                    singleLine = true,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.weight(1f)
                )
                FilledIconButton(
                    onClick = {
                        val q = promptText
                        promptText = ""
                        sendQuery(q)
                    },
                    enabled = !isLoading,
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(Icons.Rounded.Send, contentDescription = "Отправить")
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}
