package com.light.browser

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

data class AiAgent(
    val id: String,
    val title: String,
    val systemPrompt: String
)

object GeminiHelper {
    private const val PREF = "miuix_browser_prefs"
    private const val KEY_API = "gemini_api_key"
    private const val KEY_MODEL = "gemini_model"
    private const val KEY_AGENT = "gemini_agent"
    private const val KEY_AUTO_TRANSLATE = "auto_translate"
    private const val KEY_THEME_IDX = "theme_idx"
    private const val KEY_ACCENT_IDX = "accent_idx"

    val MODELS = listOf(
        "gemini-3.5-flash" to "Gemini 3.5 Flash",
        "gemini-3.5-flash-lite" to "Gemini 3.5 Flash-Lite (Самая быстрая)",
        "gemini-3.6-flash" to "Gemini 3.6 Flash",
        "gemini-3.8-flash" to "Gemini 3.8 Flash",
        "gemini-4-hydrogen" to "Gemini 4 Hydrogen",
        "gemini-2.5-flash" to "Gemini 2.5 Flash"
    )

    val AGENTS = listOf(
        AiAgent(
            id = "general",
            title = "🤖 Универсал",
            systemPrompt = "Ты умный и лаконичный помощник в мобильном браузере. Отвечай чётко на русском языке."
        ),
        AiAgent(
            id = "analyst",
            title = "🔍 Аналитик сайтов",
            systemPrompt = "Ты агент-аналитик веб-страниц. Выделяй главное, плюсы, минусы, риски и полезную суть сайта короткими пунктами на русском."
        ),
        AiAgent(
            id = "coder",
            title = "💻 Кодер / IT",
            systemPrompt = "Ты опытный разработчик (Android, Kotlin, Python, Termux, Git). Давай точный рабочий код и короткие понятные пояснения."
        ),
        AiAgent(
            id = "translator",
            title = "🌐 Переводчик Pro",
            systemPrompt = "Ты профессиональный переводчик. Переводи естественно на русский язык, объясняя сложные термины или сленг если нужно."
        ),
        AiAgent(
            id = "writer",
            title = "✍️ Редактор",
            systemPrompt = "Ты мастер текста. Помогай писать, переписывать и улучшать сообщения, посты и письма в нужном тоне."
        ),
        AiAgent(
            id = "teacher",
            title = "🎓 Учитель",
            systemPrompt = "Ты терпеливый преподаватель. Объясняй сложные темы простыми словами с понятными примерами."
        )
    )

    fun getApiKey(context: Context): String =
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString(KEY_API, "") ?: ""

    fun saveApiKey(context: Context, key: String) {
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit().putString(KEY_API, key.trim()).apply()
    }

    fun getModel(context: Context): String =
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .getString(KEY_MODEL, "gemini-3.5-flash") ?: "gemini-3.5-flash"

    fun setModel(context: Context, model: String) {
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit().putString(KEY_MODEL, model).apply()
    }

    fun getAgent(context: Context): AiAgent {
        val id = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .getString(KEY_AGENT, "general") ?: "general"
        return AGENTS.firstOrNull { it.id == id } ?: AGENTS[0]
    }

    fun setAgent(context: Context, id: String) {
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit().putString(KEY_AGENT, id).apply()
    }

    fun getAutoTranslate(context: Context): Boolean =
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).getBoolean(KEY_AUTO_TRANSLATE, false)

    fun setAutoTranslate(context: Context, value: Boolean) {
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_AUTO_TRANSLATE, value).apply()
    }

    fun getThemeIndex(context: Context): Int =
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).getInt(KEY_THEME_IDX, 0)

    fun setThemeIndex(context: Context, idx: Int) {
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit().putInt(KEY_THEME_IDX, idx).apply()
    }

    fun getAccentIndex(context: Context): Int =
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).getInt(KEY_ACCENT_IDX, 0)

    fun setAccentIndex(context: Context, idx: Int) {
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit().putInt(KEY_ACCENT_IDX, idx).apply()
    }

    fun askGemini(
        context: Context,
        apiKey: String,
        prompt: String,
        useSelectedAgent: Boolean = true,
        onResult: (Result<String>) -> Unit
    ) {
        val modelId = getModel(context)
        val agent = getAgent(context)
        val mainHandler = Handler(Looper.getMainLooper())
        Thread {
            try {
                val url = URL(
                    "https://generativelanguage.googleapis.com/v1beta/models/" +
                        "$modelId:generateContent?key=${apiKey.trim()}"
                )
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 10000
                    readTimeout = 25000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                }

                val payload = JSONObject().apply {
                    if (useSelectedAgent) {
                        put(
                            "systemInstruction",
                            JSONObject().put(
                                "parts",
                                JSONArray().put(JSONObject().put("text", agent.systemPrompt))
                            )
                        )
                    }
                    put(
                        "contents",
                        JSONArray().put(
                            JSONObject().put(
                                "parts",
                                JSONArray().put(JSONObject().put("text", prompt))
                            )
                        )
                    )
                }

                OutputStreamWriter(conn.outputStream, "UTF-8").use {
                    it.write(payload.toString())
                }

                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val raw = stream?.bufferedReader()?.use { it.readText() } ?: ""
                conn.disconnect()

                if (code !in 200..299) {
                    val errMsg = try {
                        JSONObject(raw).getJSONObject("error").optString("message", "HTTP $code")
                    } catch (_: Exception) {
                        "HTTP $code"
                    }
                    mainHandler.post { onResult(Result.failure(Exception(errMsg))) }
                    return@Thread
                }

                val json = JSONObject(raw)
                val text = json.getJSONArray("candidates")
                    .getJSONObject(0)
                    .getJSONObject("content")
                    .getJSONArray("parts")
                    .getJSONObject(0)
                    .optString("text", "Пустой ответ")

                mainHandler.post { onResult(Result.success(text)) }
            } catch (e: Exception) {
                mainHandler.post { onResult(Result.failure(e)) }
            }
        }.start()
    }
}
