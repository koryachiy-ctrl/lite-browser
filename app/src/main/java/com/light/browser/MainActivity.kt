package com.light.browser

import android.annotation.SuppressLint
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
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Translate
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import org.json.JSONArray
import java.io.ByteArrayInputStream
import java.net.URI
import java.net.URLEncoder

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MiuixTheme {
                MiuixBrowserScreen()
            }
        }
    }
}

private val MiuixBlack = Color(0xFF000000)
private val MiuixCard = Color(0xFF1C1C1E)
private val MiuixPill = Color(0xFF2C2C2E)
private val MiuixBlue = Color(0xFF3482FF)
private val MiuixBorder = Color(0xFF2E2E32)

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

private fun extractDomain(url: String): String {
    return try {
        val host = URI(url).host ?: return url
        host.removePrefix("www.")
    } catch (_: Exception) {
        url
    }
}

private const val DESKTOP_UA =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun MiuixBrowserScreen() {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current

    var urlText by remember { mutableStateOf("https://www.google.com") }
    var progress by remember { mutableIntStateOf(100) }
    var canGoBack by remember { mutableStateOf(false) }
    var isDesktopMode by remember { mutableStateOf(false) }
    var autoTranslate by remember { mutableStateOf(GeminiHelper.getAutoTranslate(context)) }
    var isTranslating by remember { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var defaultUa by remember { mutableStateOf("") }
    var showGeminiSheet by remember { mutableStateOf(false) }

    val quickSites = remember {
        listOf(
            "Google" to "https://www.google.com",
            "YouTube" to "https://m.youtube.com",
            "4PDA" to "https://4pda.to",
            "GitHub" to "https://github.com",
            "Wikipedia" to "https://ru.wikipedia.org"
        )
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
        webViewRef?.loadUrl(target)
        focusManager.clearFocus()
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

    Scaffold(
        containerColor = MiuixBlack,
        topBar = {
            // Top HyperIsland-style URL Pill + Quick Sites Pill Row
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MiuixBlack)
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Top URL / Mode Pill
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(MiuixCard)
                            .border(1.dp, MiuixBorder, RoundedCornerShape(999.dp))
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = extractDomain(urlText),
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 180.dp)
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (isDesktopMode) MiuixBlue else MiuixPill)
                                .clickable {
                                    isDesktopMode = !isDesktopMode
                                    webViewRef?.settings?.userAgentString =
                                        if (isDesktopMode) DESKTOP_UA else defaultUa
                                    webViewRef?.reload()
                                    Toast.makeText(
                                        context,
                                        if (isDesktopMode) "Режим ПК включён" else "Мобильный режим",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = if (isDesktopMode) Icons.Rounded.Computer else Icons.Rounded.PhoneAndroid,
                                    contentDescription = "Режим ПК",
                                    tint = Color.White,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = if (isDesktopMode) "ПК" else "Моб",
                                    color = Color.White,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                // Quick Sites Pill Strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    quickSites.forEach { (label, siteUrl) ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(MiuixCard)
                                .border(1.dp, MiuixBorder, RoundedCornerShape(999.dp))
                                .clickable { navigateTo(siteUrl) }
                                .padding(horizontal = 12.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = label,
                                color = Color(0xFFD0D4DC),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }

                if (progress in 1..99) {
                    LinearProgressIndicator(
                        progress = { progress / 100f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp)
                            .clip(RoundedCornerShape(1.dp)),
                        color = MiuixBlue,
                        trackColor = MiuixCard
                    )
                }
            }
        },
        bottomBar = {
            // Miuix Bottom Card with Pill Search Bar + Gemini in bottom-left
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MiuixBlack)
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(MiuixCard)
                        .border(1.dp, MiuixBorder, RoundedCornerShape(24.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Pill Search Bar Row + Gemini button on the bottom-left
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(
                                    Brush.linearGradient(
                                        colors = listOf(MiuixBlue, Color(0xFF7B61FF))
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

                        // Pill Search / URL Field
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(MiuixPill)
                                .padding(horizontal = 16.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            BasicTextField(
                                value = urlText,
                                onValueChange = { urlText = it },
                                singleLine = true,
                                textStyle = TextStyle(color = Color.White, fontSize = 13.sp),
                                cursorBrush = SolidColor(MiuixBlue),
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
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    // Bottom Miuix Segmented Controls: Back | Translate | Auto-Translate
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        IconButton(
                            onClick = { webViewRef?.goBack() },
                            enabled = canGoBack,
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                Icons.Rounded.ArrowBack,
                                contentDescription = "Назад",
                                tint = if (canGoBack) Color.White else Color(0xFF555558),
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(if (isTranslating) MiuixBlue else MiuixPill)
                                    .clickable { translateCurrentPage() }
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.Translate,
                                        contentDescription = "Перевести",
                                        tint = Color.White,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = if (isTranslating) "Перевод..." else "Перевести",
                                        color = Color.White,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "Авто",
                                    color = Color(0xFF8E8E93),
                                    fontSize = 11.sp
                                )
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
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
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
                                if (url != null) urlText = url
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
