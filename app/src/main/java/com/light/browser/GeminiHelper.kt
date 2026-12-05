package com.light.browser

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

object GeminiHelper {
    private const val PREF = "miuix_browser_prefs"
    private const val KEY_API = "gemini_api_key"
    private const val KEY_MODEL = "gemini_model"
    private const val KEY_AUTO_TRANSLATE = "auto_translate"
    private const val KEY_THEME_IDX = "theme_idx"
    private const val KEY_ACCENT_IDX = "accent_idx"

    val MODELS = listOf(
        "gemini-2.5-flash" to "Gemini 2.5 Flash (Быстрая)",
        "gemini-2.5-pro" to "Gemini 2.5 Pro (Умная)",
        "gemini-2.0-flash" to "Gemini 2.0 Flash",
        "gemini-1.5-flash" to "Gemini 1.5 Flash"
    )

    fun getApiKey(context: Context): String =
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString(KEY_API, "") ?: ""

    fun saveApiKey(context: Context, key: String) {
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit().putString(KEY_API, key.trim()).apply()
    }

    fun getModel(context: Context): String =
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .getString(KEY_MODEL, "gemini-2.5-flash") ?: "gemini-2.5-flash"

    fun setModel(context: Context, model: String) {
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit().putString(KEY_MODEL, model).apply()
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
        onResult: (Result<String>) -> Unit
    ) {
        val modelId = getModel(context)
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
