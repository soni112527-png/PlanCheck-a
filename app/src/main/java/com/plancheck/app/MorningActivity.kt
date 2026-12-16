package com.plancheck.app

import android.app.Activity
import android.app.TimePickerDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.text.InputType
import android.view.WindowManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import java.time.LocalDate
import java.util.Locale

/** 아침 화면: 밀린 일 읽어주기 → 음성으로 계획 입력 → 정리 → 확인 후 저장/예약 */
class MorningActivity : Activity() {
    companion object {
        const val EXTRA_MANUAL = "manual"
        private const val REQ_SPEECH = 42
    }

    private class Draft(var text: String, var hour: Int, var minute: Int, val originalId: Long? = null)

    private lateinit var root: LinearLayout
    private lateinit var carryBox: LinearLayout
    private lateinit var draftBox: LinearLayout
    private lateinit var rawInput: EditText
    private val drafts = mutableListOf<Draft>()
    private var tts: TextToSpeech? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        Notifs.cancelMorning(this)

        root = vbox()
        setContentView(ScrollView(this).apply { addView(root) })

        val d = LocalDate.now()
        root.addView(label("☀️ 좋은 아침이에요", 24f, bold = true))
        root.addView(label("${d.monthValue}월 ${d.dayOfMonth}일 오늘 계획을 말해주세요", 15f, color = Color.GRAY))

        root.addView(section("📦 밀린 일"))
        carryBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(carryBox)
        renderCarry()

        root.addView(section("🎤 오늘 계획"))
        root.addView(label("예) 9시에 회의 준비, 10시 반 메일 정리, 오후 3시 보고서 작성", 13f, color = Color.GRAY))
        root.addView(btn("🎤 말하기") { startVoice() })
        rawInput = EditText(this).apply {
            hint = "말한 내용이 여기 적혀요 (직접 입력·수정 가능)"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 2
        }
        root.addView(rawInput)
        root.addView(btn("✨ 정리하기") { parseRaw() })

        draftBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(draftBox)
        renderDrafts()

        root.addView(btn("+ 항목 직접 추가", small = true) {
            drafts.add(Draft("", -1, 0)); renderDrafts()
        })
        root.addView(btn("💾 저장하고 시간마다 확인 알림 받기") { save() })

        val manual = intent.getBooleanExtra(EXTRA_MANUAL, false)
        if (savedInstanceState == null) speakIntroThenListen(autoListen = !manual)
    }

    // ---------- 밀린 일 ----------
    private fun renderCarry() {
        carryBox.removeAllViews()
        val movedIds = drafts.mapNotNull { it.originalId }.toSet()
        val carry = TaskStore.carryover(this).filterNot { it.id in movedIds }
        if (carry.isEmpty()) {
            carryBox.addView(label("밀린 일이 없어요 👍", 14f, color = Color.GRAY)); return
        }
        carry.forEach { t ->
            val ld = LocalDate.parse(t.date)
            carryBox.addView(label("${ld.monthValue}/${ld.dayOfMonth} ${t.timeLabel()} · ${t.text}", 15f))
            carryBox.addView(hrow(
                btn("오늘로", small = true) {
                    drafts.add(Draft(t.text, -1, 0, t.id)); renderDrafts(); renderCarry()
                },
                btn("완료", small = true) {
                    TaskStore.update(this, t.id) { it.done = true }; renderCarry()
                },
                btn("삭제", small = true) {
                    TaskStore.delete(this, t.id); renderCarry()
                }
            ))
        }
    }

    // ---------- 음성 ----------
    private fun speakIntroThenListen(autoListen: Boolean) {
        val carry = TaskStore.carryover(this)
        val msg = buildString {
            append("좋은 아침이에요. ")
            if (carry.isNotEmpty()) {
                append("어제까지 못 한 일이 ${carry.size}개 있어요. ")
                append(carry.take(5).joinToString(", ") { it.text })
                append(". ")
            }
            append("오늘 계획을 시간과 함께 말씀해 주세요.")
        }
        tts = TextToSpeech(this) { status ->
            val engine = tts
            if (status != TextToSpeech.SUCCESS || engine == null) {
                if (autoListen) runOnUiThread { startVoice() }; return@TextToSpeech
            }
            engine.setLanguage(Locale.KOREAN)
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) {}
                override fun onDone(id: String?) { if (autoListen) runOnUiThread { startVoice() } }
                @Deprecated("Deprecated in Java")
                override fun onError(id: String?) { if (autoListen) runOnUiThread { startVoice() } }
            })
            engine.speak(msg, TextToSpeech.QUEUE_FLUSH, null, "intro")
        }
    }

    private fun startVoice() {
        if (isFinishing) return
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ko-KR")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "오늘 계획을 말해주세요")
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 3000L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 3000L)
        }
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(i, REQ_SPEECH)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "음성 인식을 쓸 수 없어요. 직접 입력해 주세요.", Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_SPEECH || resultCode != RESULT_OK) return
        val spoken = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull() ?: return
        val prev = rawInput.text.toString().trim()
        rawInput.setText(if (prev.isEmpty()) spoken else "$prev, $spoken")
        parseRaw()
    }

    // ---------- 정리/편집 ----------
    private fun parseRaw() {
        val parsed = PlanParser.parse(rawInput.text.toString())
        drafts.removeAll { it.originalId == null }   // 음성 결과만 다시 정리 (밀린 일에서 가져온 건 유지)
        drafts.addAll(parsed.map { Draft(it.text, it.hour, it.minute) })
        drafts.sortBy { if (it.hour < 0) 99 * 60 else it.hour * 60 + it.minute }
        renderDrafts()
    }

    private fun renderDrafts() {
        draftBox.removeAllViews()
        if (drafts.isEmpty()) {
            draftBox.addView(label("말하고 '정리하기'를 누르면 여기에 시간별로 정리돼요.", 13f, color = Color.GRAY)); return
        }
        draftBox.addView(label("확인하고 틀린 부분은 고쳐주세요 (시간 눌러서 변경)", 13f, color = Color.GRAY))
        drafts.forEach { d ->
            val timeBtn = btn(if (d.hour < 0) "시간?" else String.format("%02d:%02d", d.hour, d.minute), small = true) {
                TimePickerDialog(this, { _, h, m -> d.hour = h; d.minute = m; renderDrafts() },
                    if (d.hour < 0) 9 else d.hour, d.minute, false).show()
            }
            val edit = EditText(this).apply {
                setText(d.text)
                textSize = 15f
                addTextChangedListener(object : android.text.TextWatcher {
                    override fun afterTextChanged(s: android.text.Editable?) { d.text = s.toString() }
                    override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                    override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                })
            }
            val del = btn("✕", small = true) { drafts.remove(d); renderDrafts(); renderCarry() }
            draftBox.addView(hrow(timeBtn, edit.weight(), del))
        }
    }

    private fun save() {
        val valid = drafts.filter { it.text.isNotBlank() }
        if (valid.isEmpty()) {
            Toast.makeText(this, "저장할 계획이 없어요", Toast.LENGTH_SHORT).show(); return
        }
        val today = TaskStore.today()
        val tasks = valid.map { Task(TaskStore.newId(this), it.text.trim(), today, it.hour, it.minute) }
        valid.mapNotNull { it.originalId }.forEach { TaskStore.delete(this, it) }
        TaskStore.add(this, tasks)
        tasks.forEach { Scheduler.scheduleTask(this, it) }
        val timed = tasks.count { it.hour >= 0 }
        Toast.makeText(this, "${tasks.size}개 저장! ${timed}개는 시간 되면 확인할게요", Toast.LENGTH_LONG).show()
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP))
        finish()
    }

    override fun onDestroy() {
        tts?.shutdown()
        super.onDestroy()
    }
}
