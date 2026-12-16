package com.plancheck.app

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.compose.runtime.mutableStateOf
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class Meeting(
    val id: Long,
    var title: String,
    val startedAt: Long,
    val durationSec: Long,
    var transcript: String,
    var summary: String = ""
) {
    fun dateLabel(): String = SimpleDateFormat("M/d (E) HH:mm", Locale.KOREAN).format(Date(startedAt))
    fun durationLabel(): String = "${durationSec / 60}분 ${durationSec % 60}초"

    fun toJson(): JSONObject = JSONObject().put("id", id).put("title", title).put("startedAt", startedAt)
        .put("durationSec", durationSec).put("transcript", transcript).put("summary", summary)

    companion object {
        fun fromJson(o: JSONObject) = Meeting(
            o.getLong("id"), o.getString("title"), o.getLong("startedAt"),
            o.optLong("durationSec"), o.optString("transcript"), o.optString("summary")
        )
    }
}

object MeetingStore {
    private const val PREF = "meetings"
    val version = mutableStateOf(0)
    fun bump() { version.value = version.value + 1 }
    private fun p(ctx: Context) = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    @Synchronized
    fun all(ctx: Context): MutableList<Meeting> {
        val arr = JSONArray(p(ctx).getString("list", "[]") ?: "[]")
        return MutableList(arr.length()) { Meeting.fromJson(arr.getJSONObject(it)) }
            .apply { sortByDescending { it.startedAt } }
    }

    @Synchronized
    private fun saveAll(ctx: Context, list: List<Meeting>) {
        val arr = JSONArray(); list.forEach { arr.put(it.toJson()) }
        p(ctx).edit().putString("list", arr.toString()).apply()
        bump()
    }

    fun get(ctx: Context, id: Long) = all(ctx).firstOrNull { it.id == id }

    @Synchronized
    fun add(ctx: Context, m: Meeting) { saveAll(ctx, all(ctx).apply { add(m) }) }

    @Synchronized
    fun update(ctx: Context, id: Long, block: (Meeting) -> Unit) {
        val list = all(ctx); list.firstOrNull { it.id == id }?.let(block); saveAll(ctx, list)
    }

    @Synchronized
    fun delete(ctx: Context, id: Long) { saveAll(ctx, all(ctx).filterNot { it.id == id }) }

    // 녹음 중 앱이 꺼져도 받아쓴 내용이 남도록 임시 저장
    fun saveDraft(ctx: Context, startedAt: Long, text: String) =
        p(ctx).edit().putLong("draft_at", startedAt).putString("draft", text).apply()

    fun draft(ctx: Context): Pair<Long, String>? {
        val t = p(ctx).getString("draft", null) ?: return null
        return p(ctx).getLong("draft_at", System.currentTimeMillis()) to t
    }

    fun clearDraft(ctx: Context) = p(ctx).edit().remove("draft").remove("draft_at").apply()

    fun apiKey(ctx: Context): String = p(ctx).getString("api_key", "") ?: ""
    fun setApiKey(ctx: Context, k: String) { p(ctx).edit().putString("api_key", k.trim()).apply(); bump() }
}

object Summarizer {
    private const val MODEL = "claude-sonnet-5-5"

    fun prompt(m: Meeting): String = """
다음은 회의를 음성 인식으로 받아쓴 내용이야. 인식 오류가 있을 수 있으니 문맥에 맞게 보정해서 한국어 회의록을 작성해줘.

형식:
제목: (한 줄)

■ 한눈에 요약 (3줄 이내)
■ 주요 논의 내용
■ 결정 사항
■ 할 일 (담당자 / 기한은 언급된 경우만)
■ 추가 확인 필요

받아쓰기에 없는 내용은 지어내지 말고, 해당 내용이 없으면 '없음'이라고 적어줘. #이나 ** 같은 마크다운 기호는 쓰지 마.

회의 일시: ${m.dateLabel()} (${m.durationLabel()})

[받아쓰기]
${m.transcript}
""".trim()

    /** Claude API 호출 (백그라운드 스레드에서 호출할 것) */
    fun summarize(apiKey: String, m: Meeting): String {
        val conn = URL("https://api.anthropic.com/v1/messages").openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.doOutput = true
        conn.connectTimeout = 20_000
        conn.readTimeout = 180_000
        conn.setRequestProperty("x-api-key", apiKey)
        conn.setRequestProperty("anthropic-version", "2023-06-01")
        conn.setRequestProperty("content-type", "application/json")
        val body = JSONObject()
            .put("model", MODEL)
            .put("max_tokens", 3000)
            .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", prompt(m))))
        conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode
        val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
            ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
        if (code !in 200..299) {
            val msg = runCatching { JSONObject(text).getJSONObject("error").getString("message") }.getOrNull()
            throw RuntimeException(when (code) {
                401 -> "API 키가 올바르지 않아요"
                429 -> "요청이 많아요. 잠시 후 다시 시도해 주세요"
                else -> "요약 실패 ($code) ${msg ?: ""}"
            })
        }
        val content = JSONObject(text).getJSONArray("content")
        return buildString {
            for (i in 0 until content.length()) {
                val c = content.getJSONObject(i)
                if (c.optString("type") == "text") append(c.getString("text"))
            }
        }.trim()
    }

    /** 요약문 첫 줄 "제목: ..." 에서 제목 추출 */
    fun titleOf(summary: String): String? =
        summary.lineSequence().firstOrNull { it.trim().startsWith("제목") }
            ?.substringAfter(":")?.trim()?.takeIf { it.isNotEmpty() }
}

/**
 * 안드로이드 음성 인식을 끊김 없이 계속 이어서 듣는 받아쓰기 녹음기.
 * (기본 음성 인식은 한 문장씩 끝나므로, 끝날 때마다 자동으로 다시 시작)
 */
class MeetingRecorder(
    private val ctx: Context,
    private val onPartial: (String) -> Unit,
    private val onFinal: (String) -> Unit,
    private val onFatal: (String) -> Unit
) {
    private var sr: SpeechRecognizer? = null
    private val handler = Handler(Looper.getMainLooper())
    private var running = false
    private var stopping = false
    private var onStopped: (() -> Unit)? = null

    private val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ko-KR")
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 5000L)
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 5000L)
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 60_000L)
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onEvent(eventType: Int, params: Bundle?) {}

        override fun onPartialResults(b: Bundle?) {
            b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let(onPartial)
        }

        override fun onResults(b: Bundle?) {
            b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                ?.takeIf { it.isNotBlank() }?.let(onFinal)
            if (stopping) finishStop() else restart(50)
        }

        override fun onError(error: Int) {
            if (stopping) { finishStop(); return }
            when (error) {
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                    running = false; onFatal("마이크 권한이 필요해요")
                }
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY, SpeechRecognizer.ERROR_CLIENT -> {
                    recreate(); restart(400)
                }
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
                SpeechRecognizer.ERROR_SERVER -> restart(1500)
                else -> restart(100)   // 말이 없거나 타임아웃 → 계속 듣기
            }
        }
    }

    fun start() {
        running = true; stopping = false
        recreate()
        listen()
    }

    private fun recreate() {
        sr?.destroy()
        sr = SpeechRecognizer.createSpeechRecognizer(ctx).apply { setRecognitionListener(listener) }
    }

    private fun listen() {
        if (!running || stopping) return
        try { sr?.startListening(intent) } catch (e: Exception) { recreate(); restart(500) }
    }

    private fun restart(delayMs: Long) {
        if (!running || stopping) return
        handler.postDelayed({ listen() }, delayMs)
    }

    /** 마지막 말까지 받아쓴 뒤 done 호출 */
    fun stop(done: () -> Unit) {
        if (!running) { done(); return }
        stopping = true
        onStopped = done
        handler.removeCallbacksAndMessages(null)
        try { sr?.stopListening() } catch (_: Exception) {}
        handler.postDelayed({ finishStop() }, 3000)   // 결과가 안 오면 3초 뒤 마무리
    }

    private fun finishStop() {
        val cb = onStopped ?: return
        onStopped = null
        running = false
        handler.removeCallbacksAndMessages(null)
        sr?.destroy(); sr = null
        cb()
    }
}
