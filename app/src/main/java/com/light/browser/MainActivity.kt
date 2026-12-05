package com.light.browser

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.os.BatteryManager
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
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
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
import kotlinx.coroutines.delay
import org.json.JSONArray
import java.io.ByteArrayInputStream
import java.net.URLEncoder

data class BrowserTab(
    val id: Int,
    var title: String = "G",
    var url: String = "https://www.google.com"
)

data class BrowserThemePalette(
    val name: String,
    val bg: Color,
    val rail: Color,
    val capsule: Color,
    val text: Color,
    val isLight: Boolean
)

val THEME_PALETTES = listOf(
    BrowserThemePalette("AMOLED Чёрная", Color(0xFF000000), Color(0xFF1A1A1D), Color(0xFF323236), Color.White, false),
    BrowserThemePalette("Графит", Color(0xFF121417), Color(0xFF202328), Color(0xFF353942), Color.White, false),
    BrowserThemePalette("Тёмно-синяя", Color(0xFF0A111F), Color(0xFF141E30), Color(0xFF263652), Color.White, false),
    BrowserThemePalette("Светлая Miuix", Color(0xFFF2F4F8), Color(0xFFE4E8F0), Color(0xFFFFFFFF), Color(0xFF12141A), true)
)

val ACCENT_COLORS = listOf(
    "Синий HyperOS" to Color(0xFF3482FF),
    "Розовый" to Color(0xFFFF3B7F),
    "Фиолетовый" to Color(0xFF7B61FF),
    "Изумрудный" to Color(0xFF00C853),
    "Оранжевый" to Color(0xFFFF9100)
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.statusBars())

        setContent {
            MiuixSidebarBrowser()
        }
    }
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

private fun readBatteryInfo(context: Context): Pair<Int, Boolean> {
    return try {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) (level * 100) / scale else 100
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        pct to charging
    } catch (_: Exception) {
        100 to false
    }
}

private const val DESKTOP_UA =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun MiuixSidebarBrowser() {
    val context = LocalContext.current

    var themeIdx by remember { mutableIntStateOf(GeminiHelper.getThemeIndex(context)) }
    var accentIdx by remember { mutableIntStateOf(GeminiHelper.getAccentIndex(context)) }
    val palette = THEME_PALETTES.getOrElse(themeIdx) { THEME_PALETTES[0] }
    val accentColor = ACCENT_COLORS.getOrElse(accentIdx) { ACCENT_COLORS[0] }.second

    val colorScheme = if (palette.isLight) {
        lightColorScheme(primary = accentColor, surface = palette.bg, surfaceContainer = palette.rail)
    } else {
        darkColorScheme(primary = accentColor, surface = palette.bg, surfaceContainer = palette.rail)
    }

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

    var batteryPct by remember { mutableIntStateOf(100) }
    var isCharging by remember { mutableStateOf(false) }

    var showSearchDialog by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var showThemesDialog by remember { mutableStateOf(false) }
    var showGeminiSheet by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (true) {
            val (pct, chg) = readBatteryInfo(context)
            batteryPct = pct
            isCharging = chg
            delay(15_000L)
        }
    }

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
            Toast.makeText(context, "Укажите Gemini API ключ (свайп вправо)", Toast.LENGTH_SHORT).show()
            showGeminiSheet = true
            return
        }
        if (isTranslating) return
        isTranslating = true
        Toast.makeText(context, "Перевожу страницу (EN → RU)...", Toast.LENGTH_SHORT).show()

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
                val prompt = "Переведи эти строки с английского на русский язык. Сохраняй точный формат `номер|||перевод` для каждой строки:\n$sb"
                GeminiHelper.askGemini(context, key, prompt) { res ->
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
                        Toast.makeText(context, "Переведено на русский", Toast.LENGTH_SHORT).show()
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

    MaterialTheme(colorScheme = colorScheme) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .background(palette.bg)
                .navigationBarsPadding()
        ) {
            // 1. Left Vertical Sidebar (Swipe right on sidebar opens Gemini AI!)
            Column(
                modifier = Modifier
                    .width(56.dp)
                    .fillMaxHeight()
                    .background(palette.rail)
                    .pointerInput(Unit) {
                        var totalDrag = 0f
                        detectHorizontalDragGestures(
                            onDragStart = { totalDrag = 0f },
                            onHorizontalDrag = { _, dragAmount ->
                                totalDrag += dragAmount
                                if (totalDrag > 48f) {
                                    totalDrag = -9999f
                                    showGeminiSheet = true
                                }
                            }
                        )
                    }
                    .padding(vertical = 10.dp, horizontal = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // Top Capsule (T3 = Tabs)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(palette.capsule)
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
                                .background(if (selected) accentColor else palette.bg.copy(alpha = 0.45f))
                                .clickable {
                                    activeTabIndex = idx
                                    urlText = tab.url
                                    webViewRef?.loadUrl(tab.url)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${idx + 1}",
                                color = if (selected) Color.White else palette.text,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.bg.copy(alpha = 0.3f))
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
                            tint = palette.text,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                // Bottom Controls (Search, Copy Link T1, Back, Three Dots ⋮)
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(24.dp))
                            .background(palette.capsule)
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
                                tint = palette.text,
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
                                tint = palette.text,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    // Round Back button
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(palette.capsule)
                            .clickable(enabled = canGoBack) { webViewRef?.goBack() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.ArrowBack,
                            contentDescription = "Назад",
                            tint = if (canGoBack) palette.text else palette.text.copy(alpha = 0.35f),
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    // Three dots menu ⋮ (Translate EN->RU, Refresh, PC Mode, Settings -> Themes, Close tab)
                    Box(
                        modifier = Modifier
                            .width(40.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(palette.capsule)
                            .clickable { showMoreMenu = true }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.MoreVert,
                            contentDescription = "Меню",
                            tint = palette.text,
                            modifier = Modifier.size(20.dp)
                        )

                        DropdownMenu(
                            expanded = showMoreMenu,
                            onDismissRequest = { showMoreMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Перевод (EN → RU)") },
                                leadingIcon = { Icon(Icons.Rounded.Translate, contentDescription = null) },
                                onClick = {
                                    showMoreMenu = false
                                    translateCurrentPage()
                                }
                            )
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
                                text = { Text("Настройки") },
                                leadingIcon = { Icon(Icons.Rounded.Settings, contentDescription = null) },
                                onClick = {
                                    showMoreMenu = false
                                    showSettingsDialog = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Открыть Gemini AI ✨") },
                                leadingIcon = { Icon(Icons.Rounded.AutoAwesome, contentDescription = null) },
                                onClick = {
                                    showMoreMenu = false
                                    showGeminiSheet = true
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

            // 2. Main Fullscreen WebView + Top-Right Battery Indicator Pill + Left-Edge Swipe Handle
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(palette.bg)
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

                // Invisible 18dp left-edge swipe zone to swipe right -> opens Gemini AI
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .width(18.dp)
                        .fillMaxHeight()
                        .pointerInput(Unit) {
                            var totalDrag = 0f
                            detectHorizontalDragGestures(
                                onDragStart = { totalDrag = 0f },
                                onHorizontalDrag = { _, dragAmount ->
                                    totalDrag += dragAmount
                                    if (totalDrag > 42f) {
                                        totalDrag = -9999f
                                        showGeminiSheet = true
                                    }
                                }
                            )
                        }
                )

                if (progress in 1..99) {
                    LinearProgressIndicator(
                        progress = { progress / 100f },
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .height(2.dp),
                        color = accentColor,
                        trackColor = Color.Transparent
                    )
                }

                // Top-Right Battery Indicator Pill (like reference 17401/17402)
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 8.dp, end = 10.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0xD91A1A1D))
                        .border(1.dp, Color(0xFF3A3A40), RoundedCornerShape(999.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .width(46.dp)
                            .height(5.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color(0xFF3A3A40))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth((batteryPct.coerceIn(0, 100)) / 100f)
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (isCharging) Color(0xFF00E676) else Color(0xFFFF3B7F))
                        )
                    }
                    Text(
                        text = if (isCharging) "$batteryPct%⚡" else "$batteryPct%",
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        if (showSearchDialog) {
            var inputUrl by remember { mutableStateOf(urlText) }
            AlertDialog(
                onDismissRequest = { showSearchDialog = false },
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

        // Settings -> Themes
        if (showSettingsDialog) {
            AlertDialog(
                onDismissRequest = { showSettingsDialog = false },
                title = { Text("Настройки") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        ListItem(
                            headlineContent = { Text("Темы") },
                            supportingContent = { Text("Цвет браузера и акцента") },
                            leadingContent = { Icon(Icons.Rounded.Palette, contentDescription = null) },
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    showSettingsDialog = false
                                    showThemesDialog = true
                                }
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Автоперевод (EN → RU)")
                            Switch(
                                checked = autoTranslate,
                                onCheckedChange = {
                                    autoTranslate = it
                                    GeminiHelper.setAutoTranslate(context, it)
                                    if (it) translateCurrentPage()
                                }
                            )
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showSettingsDialog = false }) {
                        Text("Готово")
                    }
                }
            )
        }

        if (showThemesDialog) {
            AlertDialog(
                onDismissRequest = { showThemesDialog = false },
                title = { Text("Темы браузера") },
                text = {
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Фон и панель:", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        THEME_PALETTES.forEachIndexed { idx, p ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        themeIdx = idx
                                        GeminiHelper.setThemeIndex(context, idx)
                                    }
                                    .padding(vertical = 6.dp, horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                RadioButton(selected = themeIdx == idx, onClick = {
                                    themeIdx = idx
                                    GeminiHelper.setThemeIndex(context, idx)
                                })
                                Box(
                                    modifier = Modifier
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .background(p.bg)
                                        .border(1.dp, Color.Gray, CircleShape)
                                )
                                Text(p.name, fontSize = 14.sp)
                            }
                        }

                        HorizontalDivider()
                        Text("Акцентный цвет:", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            ACCENT_COLORS.forEachIndexed { idx, (_, col) ->
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(col)
                                        .border(
                                            width = if (accentIdx == idx) 3.dp else 1.dp,
                                            color = if (accentIdx == idx) Color.White else Color.Transparent,
                                            shape = CircleShape
                                        )
                                        .clickable {
                                            accentIdx = idx
                                            GeminiHelper.setAccentIndex(context, idx)
                                        }
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    Button(onClick = { showThemesDialog = false }) {
                        Text("Применить")
                    }
                }
            )
        }

        if (showGeminiSheet) {
            GeminiAssistantSheet(
                currentUrl = urlText,
                accentColor = accentColor,
                onTranslatePage = {
                    showGeminiSheet = false
                    translateCurrentPage()
                },
                onDismiss = { showGeminiSheet = false }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GeminiAssistantSheet(
    currentUrl: String,
    accentColor: Color,
    onTranslatePage: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var apiKey by remember { mutableStateOf(GeminiHelper.getApiKey(context)) }
    var selectedModel by remember { mutableStateOf(GeminiHelper.getModel(context)) }
    var showKeyField by remember { mutableStateOf(apiKey.isBlank()) }
    var showModelMenu by remember { mutableStateOf(false) }
    var promptText by remember { mutableStateOf("") }
    var replyText by remember { mutableStateOf("Спросите что угодно, выберите модель ИИ или переведите страницу.") }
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
        replyText = "Думаю ($selectedModel)..."
        GeminiHelper.askGemini(context, key, clean) { res ->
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
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = accentColor)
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

            // Model selector + quick chips
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box {
                    AssistChip(
                        onClick = { showModelMenu = true },
                        label = { Text(selectedModel) }
                    )
                    DropdownMenu(
                        expanded = showModelMenu,
                        onDismissRequest = { showModelMenu = false }
                    ) {
                        GeminiHelper.MODELS.forEach { (id, label) ->
                            DropdownMenuItem(
                                text = { Text(label) },
                                onClick = {
                                    selectedModel = id
                                    GeminiHelper.setModel(context, id)
                                    showModelMenu = false
                                }
                            )
                        }
                    }
                }
                AssistChip(
                    onClick = { sendQuery("Кратко расскажи на русском, что это за сайт: $currentUrl") },
                    label = { Text("О странице") }
                )
                AssistChip(
                    onClick = onTranslatePage,
                    label = { Text("Перевод") }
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
