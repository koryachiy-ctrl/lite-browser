package com.light.browser

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.os.Bundle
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
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import org.json.JSONArray
import java.io.ByteArrayInputStream
import java.net.URLEncoder

data class BrowserTab(
    val id: Int,
    var title: String = "Google",
    var url: String = "https://www.google.com"
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Hide system status bar (VPN, battery, time) for pure fullscreen browser
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.statusBars())

        setContent {
            MiuixTheme {
                MiuixSidebarBrowser()
            }
        }
    }
}

private val MiuixBlack = Color(0xFF000000)
private val MiuixRail = Color(0xFF1A1A1D)
private val MiuixCapsule = Color(0xFF323236)
private val MiuixCard = Color(0xFF1C1C1E)
private val MiuixPill = Color(0xFF2C2C2E)
private val MiuixBlue = Color(0xFF3482FF)

@Composable
fun MiuixTheme(content: @Composable () -> Unit) {
    val scheme = darkColorScheme(
        primary = MiuixBlue,
        onPrimary = Color.White,
        surface = MiuixBlack,
        surfaceContainer = MiuixCard,
        surfaceContainerHigh = MiuixPill,
        background = MiuixBlack,
        onSurface = Color.White,
        onSurfaceVariant = Color(0xFF8E8E93)
    )
    MaterialTheme(colorScheme = scheme, content = content)
}

private val AD_HOSTS = setOf(
    "doubleclick.net",
    "googlesyndication.com",
    "googleadservices.com",
    "google-analytics.com",
    "googletagmanager.com",
    "mc.yandex.ru",
    "an.yandex.ru"
)

private fun isBlockedHost(host: String?): Boolean {
    if (host == null) return false
    val lower = host.lowercase()
    return AD_HOSTS.any { lower == it || lower.endsWith(".$it") }
}

private const val DESKTOP_UA =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun MiuixSidebarBrowser() {
    val context = LocalContext.current

    var nextTabId by remember { mutableIntStateOf(2) }
    val tabs = remember { mutableStateListOf(BrowserTab(id = 1, title = "G", url = "https://www.google.com")) }
    var activeTabIndex by remember { mutableIntStateOf(0) }
    val activeTab = tabs.getOrElse(activeTabIndex) { tabs.first() }

    var urlText by remember(activeTab.id) { mutableStateOf(activeTab.url) }
    var progress by remember { mutableIntStateOf(100) }
    var canGoBack by remember { mutableStateOf(false) }
    var isDesktopMode by remember { mutableStateOf(false) }
    var autoTranslate by remember { mutableStateOf(GeminiHelper.getAutoTranslate(context)) }
    var isTranslating by remember { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var defaultUa by remember { mutableStateOf("") }

    var showSearchDialog by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var showGeminiSheet by remember { mutableStateOf(false) }

    fun navigateTo(raw: String) {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return
        val target = when {
            trimmed.startsWith("http://") || trimmed.startsWith("https://") -> trimmed
            trimmed.contains(".") && !trimmed.contains(" ") -> "https://$trimmed"
            else -> "https://www.google.com/search?q=" + URLEncoder.encode(trimmed, "UTF-8")
        }
        urlText = target
        tabs[activeTabIndex] = activeTab.copy(url = target)
        webViewRef?.loadUrl(target)
    }

    fun copyCurrentUrl() {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("URL", urlText))
        Toast.makeText(context, "Ссылка скопирована", Toast.LENGTH_SHORT).show()
    }

    fun translateCurrentPage() {
        val wv = webViewRef ?: return
        val key = GeminiHelper.getApiKey(context)
        if (key.isBlank()) {
            Toast.makeText(context, "Укажите Gemini API ключ в меню ✨", Toast.LENGTH_SHORT).show()
            showGeminiSheet = true
            return
        }
        if (isTranslating) return
        isTranslating = true

        val extractJs = """
            (function() {
                var els = document.querySelectorAll('h1,h2,h3,h4,p,li');
                var arr = [];
                window.__miuixNodes = [];
                for (var i = 0; i < els.length && arr.length < 35; i++) {
                    var t = (els[i].innerText || '').trim();
                    if (t.length > 3 && t.length < 350 && els[i].children.length < 3) {
                        window.__miuixNodes.push(els[i]);
                        arr.push(t);
                    }
                }
                return JSON.stringify(arr);
            })();
        """.trimIndent()

        wv.evaluateJavascript(extractJs) { rawResult ->
            try {
                val cleaned = rawResult?.trim() ?: "[]"
                val unescaped = if (cleaned.startsWith("\"") && cleaned.endsWith("\"")) {
                    org.json.JSONTokener(cleaned).nextValue().toString()
                } else {
                    cleaned
                }
                val jsonArr = JSONArray(unescaped)
                if (jsonArr.length() == 0) {
                    isTranslating = false
                    return@evaluateJavascript
                }
                val sb = StringBuilder()
                for (i in 0 until jsonArr.length()) {
                    sb.append(i).append("|||").append(jsonArr.getString(i).replace("\n", " ")).append("\n")
                }
                val prompt = "Переведи эти строки на русский язык. Сохраняй точный формат `номер|||перевод` для каждой строки, ничего лишнего не добавляй:\n$sb"
                GeminiHelper.askGemini(key, prompt) { res ->
                    isTranslating = false
                    res.onSuccess { translated ->
                        val map = mutableMapOf<Int, String>()
                        translated.lines().forEach { line ->
                            val parts = line.split("|||", limit = 2)
                            if (parts.size == 2) {
                                val idx = parts[0].trim().toIntOrNull()
                                if (idx != null) map[idx] = parts[1].trim()
                            }
                        }
                        val applyArr = JSONArray()
                        for (i in 0 until jsonArr.length()) {
                            applyArr.put(map[i] ?: "")
                        }
                        val applyJs = """
                            (function() {
                                var tr = $applyArr;
                                var nodes = window.__miuixNodes || [];
                                for (var i = 0; i < nodes.length && i < tr.length; i++) {
                                    if (tr[i]) nodes[i].innerText = tr[i];
                                }
                            })();
                        """.trimIndent()
                        wv.evaluateJavascript(applyJs, null)
                        Toast.makeText(context, "Страница переведена ✨", Toast.LENGTH_SHORT).show()
                    }.onFailure {
                        Toast.makeText(context, "Ошибка перевода: ${it.message}", Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (_: Exception) {
                isTranslating = false
            }
        }
    }

    BackHandler(enabled = canGoBack) {
        webViewRef?.goBack()
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(MiuixBlack)
            .navigationBarsPadding()
    ) {
        // 1. Left Vertical Sidebar matching the user's reference (T3 Tabs at top, Search/Copy T1/Menu at bottom)
        Column(
            modifier = Modifier
                .width(56.dp)
                .fillMaxHeight()
                .background(MiuixRail)
                .padding(vertical = 10.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top Capsule (T3 = Tabs)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(MiuixCapsule)
                    .padding(vertical = 6.dp, horizontal = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                tabs.forEachIndexed { idx, tab ->
                    val selected = idx == activeTabIndex
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selected) Color.White else Color(0xFF4A4A50))
                            .clickable {
                                activeTabIndex = idx
                                urlText = tab.url
                                webViewRef?.loadUrl(tab.url)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${idx + 1}",
                            color = if (selected) MiuixBlack else Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                // Add new tab button
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF252528))
                        .clickable {
                            if (tabs.size < 6) {
                                val newTab = BrowserTab(id = nextTabId++, title = "G", url = "https://www.google.com")
                                tabs.add(newTab)
                                activeTabIndex = tabs.lastIndex
                                urlText = newTab.url
                                webViewRef?.loadUrl(newTab.url)
                            } else {
                                Toast.makeText(context, "Максимум 6 вкладок", Toast.LENGTH_SHORT).show()
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Rounded.Add,
                        contentDescription = "Новая вкладка",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Middle/Bottom Controls matching reference (Search pill, Back, Copy Link T1, More ⋮)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Tall vertical search/link capsule
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(MiuixCapsule)
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    IconButton(
                        onClick = { showSearchDialog = true },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Search,
                            contentDescription = "Поиск / Ссылка",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    // T1 = Copy site URL
                    IconButton(
                        onClick = { copyCurrentUrl() },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            Icons.Rounded.ContentCopy,
                            contentDescription = "Копировать ссылку",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                // Round Back button
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(MiuixCapsule)
                        .clickable(enabled = canGoBack) { webViewRef?.goBack() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Rounded.ArrowBack,
                        contentDescription = "Назад",
                        tint = if (canGoBack) Color.White else Color(0xFF66666C),
                        modifier = Modifier.size(20.dp)
                    )
                }

                // Bottom capsule with Reload & More (PC mode, Close tab, Auto-translate)
                Box(
                    modifier = Modifier
                        .width(40.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(MiuixCapsule)
                        .clickable { showMoreMenu = true }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Rounded.MoreVert,
                        contentDescription = "Меню",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )

                    DropdownMenu(
                        expanded = showMoreMenu,
                        onDismissRequest = { showMoreMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Обновить страницу") },
                            leadingIcon = { Icon(Icons.Rounded.Refresh, contentDescription = null) },
                            onClick = {
                                showMoreMenu = false
                                webViewRef?.reload()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(if (isDesktopMode) "Мобильный режим" else "Режим ПК") },
                            leadingIcon = {
                                Icon(
                                    if (isDesktopMode) Icons.Rounded.PhoneAndroid else Icons.Rounded.Computer,
                                    contentDescription = null
                                )
                            },
                            onClick = {
                                showMoreMenu = false
                                isDesktopMode = !isDesktopMode
                                webViewRef?.settings?.userAgentString =
                                    if (isDesktopMode) DESKTOP_UA else defaultUa
                                webViewRef?.reload()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(if (autoTranslate) "Автоперевод: Вкл" else "Автоперевод: Выкл") },
                            leadingIcon = { Icon(Icons.Rounded.Translate, contentDescription = null) },
                            onClick = {
                                showMoreMenu = false
                                autoTranslate = !autoTranslate
                                GeminiHelper.setAutoTranslate(context, autoTranslate)
                                if (autoTranslate) translateCurrentPage()
                            }
                        )
                        if (tabs.size > 1) {
                            DropdownMenuItem(
                                text = { Text("Закрыть вкладку") },
                                leadingIcon = { Icon(Icons.Rounded.Close, contentDescription = null) },
                                onClick = {
                                    showMoreMenu = false
                                    tabs.removeAt(activeTabIndex)
                                    if (activeTabIndex >= tabs.size) {
                                        activeTabIndex = tabs.lastIndex
                                    }
                                    val cur = tabs[activeTabIndex]
                                    urlText = cur.url
                                    webViewRef?.loadUrl(cur.url)
                                }
                            )
                        }
                    }
                }
            }
        }

        // 2. Main Fullscreen WebView + Bottom-Right Gemini & Translate Pill
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .background(MiuixBlack)
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        defaultUa = settings.userAgentString
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.databaseEnabled = true
                        settings.cacheMode = WebSettings.LOAD_DEFAULT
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
                                if (url != null) {
                                    urlText = url
                                    tabs[activeTabIndex] = tabs[activeTabIndex].copy(url = url)
                                }
                                canGoBack = view?.canGoBack() == true
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                canGoBack = view?.canGoBack() == true
                                if (autoTranslate) {
                                    translateCurrentPage()
                                }
                            }
                        }

                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                progress = newProgress
                            }
                        }

                        loadUrl(activeTab.url)
                        webViewRef = this
                    }
                }
            )

            if (progress in 1..99) {
                LinearProgressIndicator(
                    progress = { progress / 100f },
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(2.dp),
                    color = MiuixBlue,
                    trackColor = Color.Transparent
                )
            }

            // Bottom-Right Gemini AI + Translate Site Pill
            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 12.dp, bottom = 14.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0xEE1C1C1E))
                    .border(1.dp, Color(0xFF3A3A40), RoundedCornerShape(999.dp))
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Translate Site button
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (isTranslating) MiuixBlue else MiuixPill)
                        .clickable { translateCurrentPage() }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Translate,
                            contentDescription = "Перевести сайт",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (isTranslating) "..." else "Перевод",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                // Gemini AI button
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                colors = listOf(MiuixBlue, Color(0xFF7B61FF))
                            )
                        )
                        .clickable { showGeminiSheet = true },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Rounded.AutoAwesome,
                        contentDescription = "Gemini AI",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }

    if (showSearchDialog) {
        var inputUrl by remember { mutableStateOf(urlText) }
        AlertDialog(
            onDismissRequest = { showSearchDialog = false },
            containerColor = MiuixCard,
            title = { Text("Поиск Google или ссылка") },
            text = {
                OutlinedTextField(
                    value = inputUrl,
                    onValueChange = { inputUrl = it },
                    singleLine = true,
                    shape = RoundedCornerShape(999.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = {
                        showSearchDialog = false
                        navigateTo(inputUrl)
                    }),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    showSearchDialog = false
                    navigateTo(inputUrl)
                }) {
                    Text("Перейти")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSearchDialog = false }) {
                    Text("Отмена")
                }
            }
        )
    }

    if (showGeminiSheet) {
        GeminiAssistantSheet(
            currentUrl = urlText,
            onTranslatePage = {
                showGeminiSheet = false
                translateCurrentPage()
            },
            onDismiss = { showGeminiSheet = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GeminiAssistantSheet(
    currentUrl: String,
    onTranslatePage: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var apiKey by remember { mutableStateOf(GeminiHelper.getApiKey(context)) }
    var showKeyField by remember { mutableStateOf(apiKey.isBlank()) }
    var promptText by remember { mutableStateOf("") }
    var replyText by remember { mutableStateOf("Спросите что угодно, переведите страницу или узнайте о сайте.") }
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
        containerColor = MiuixCard,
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
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MiuixBlue)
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
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip(
                    onClick = { sendQuery("Кратко расскажи на русском, что это за сайт: $currentUrl") },
                    label = { Text("О странице") }
                )
                AssistChip(
                    onClick = onTranslatePage,
                    label = { Text("Перевести сайт") }
                )
            }

            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MiuixPill,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 110.dp, max = 260.dp)
            ) {
                Text(
                    text = replyText,
                    fontSize = 14.sp,
                    color = Color.White,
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
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.weight(1f)
                )
                FilledIconButton(
                    onClick = {
                        val q = promptText
                        promptText = ""
                        sendQuery(q)
                    },
                    enabled = !isLoading,
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Icon(Icons.Rounded.Send, contentDescription = "Отправить")
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}
