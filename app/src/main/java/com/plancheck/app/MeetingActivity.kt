package com.plancheck.app

import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast

/** 회의 하나의 회의록(요약) + 전체 받아쓰기 화면 */
class MeetingActivity : Activity() {
    companion object {
        const val EXTRA_ID = "meeting_id"
        const val EXTRA_AUTO = "auto_summarize"
    }

    private lateinit var root: LinearLayout
    private var id = 0L
    private var busy = false
    private var error: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = "회의록"
        id = intent.getLongExtra(EXTRA_ID, 0L)
        root = vbox()
        setContentView(ScrollView(this).apply { addView(root) })
        render()
        val m = MeetingStore.get(this, id)
        if (savedInstanceState == null && intent.getBooleanExtra(EXTRA_AUTO, false) &&
            m != null && m.summary.isEmpty() && MeetingStore.apiKey(this).isNotEmpty()
        ) summarize()
    }

    private fun render() {
        root.removeAllViews()
        val m = MeetingStore.get(this, id) ?: run { finish(); return }
        val hasKey = MeetingStore.apiKey(this).isNotEmpty()

        root.addView(label(m.title, 22f, bold = true).apply { setOnClickListener { rename(m) } })
        root.addView(label("${m.dateLabel()} · ${m.durationLabel()} · 제목을 누르면 수정", 12f, color = Color.GRAY))

        root.addView(section("📝 회의록"))
        when {
            busy -> root.addView(label("Claude가 회의록을 정리하는 중이에요… (보통 10~40초)", 15f,
                color = Color.parseColor("#1565C0")))
            m.summary.isNotEmpty() -> root.addView(label(m.summary, 15f).apply { setTextIsSelectable(true) })
            else -> root.addView(label(
                if (hasKey) "아직 요약하지 않았어요." else
                    "아래 'Claude 앱으로 보내 요약'을 누르면 Claude가 회의록으로 정리해줘요. " +
                        "(회의록 탭에서 API 키를 넣으면 앱 안에서 자동으로 정리돼요)",
                14f, color = Color.GRAY))
        }
        error?.let { root.addView(label("⚠️ $it", 13f, color = Color.parseColor("#D32F2F"))) }

        if (!busy) {
            if (hasKey) root.addView(btn(if (m.summary.isEmpty()) "✨ 회의록 만들기" else "✨ 다시 요약") { summarize() })
            root.addView(btn("Claude 앱으로 보내 요약") { sendToClaude(m) })
            root.addView(hrow(
                btn("요약 복사", small = true) { copy("회의록", m.summary.ifEmpty { m.transcript }) },
                btn("공유", small = true) { share(m.title, m.summary.ifEmpty { m.transcript }) },
                btn("삭제", small = true) { confirmDelete() }
            ))
            if (m.summary.isNotEmpty()) root.addView(btn("요약문 붙여넣기/수정", small = true) { editSummary(m) })
            else root.addView(btn("Claude 답변 붙여넣기", small = true) { editSummary(m) })
        }

        root.addView(section("🗒 전체 받아쓰기"))
        root.addView(label(m.transcript, 14f, color = Color.parseColor("#444444")).apply { setTextIsSelectable(true) })
        root.addView(btn("받아쓰기 복사", small = true) { copy("받아쓰기", m.transcript) })
    }

    private fun summarize() {
        val m = MeetingStore.get(this, id) ?: return
        val key = MeetingStore.apiKey(this)
        busy = true; error = null; render()
        Thread {
            val result = runCatching { Summarizer.summarize(key, m) }
            runOnUiThread {
                busy = false
                result.onSuccess { s ->
                    MeetingStore.update(this, id) {
                        it.summary = s
                        Summarizer.titleOf(s)?.let { t -> it.title = t }
                    }
                }.onFailure { e ->
                    error = (e.message ?: "요약 실패") + " — 인터넷 연결과 API 키를 확인해 주세요"
                }
                if (!isFinishing) render()
            }
        }.start()
    }

    private fun sendToClaude(m: Meeting) {
        val text = Summarizer.prompt(m)
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        try {
            startActivity(Intent(send).setPackage("com.anthropic.claude"))
        } catch (e: ActivityNotFoundException) {
            copy("회의 받아쓰기", text)
            startActivity(Intent.createChooser(send, "요약할 앱 선택"))
        }
        Toast.makeText(this, "Claude 답변을 복사해서 '붙여넣기'로 저장할 수 있어요", Toast.LENGTH_LONG).show()
    }

    private fun editSummary(m: Meeting) {
        val input = EditText(this).apply {
            setText(m.summary); minLines = 6; hint = "Claude가 정리한 회의록을 붙여넣으세요"
        }
        AlertDialog.Builder(this).setTitle("회의록").setView(input)
            .setPositiveButton("저장") { _, _ ->
                val s = input.text.toString().trim()
                MeetingStore.update(this, id) {
                    it.summary = s
                    Summarizer.titleOf(s)?.let { t -> it.title = t }
                }
                render()
            }.setNegativeButton("취소", null).show()
    }

    private fun rename(m: Meeting) {
        val input = EditText(this).apply { setText(m.title) }
        AlertDialog.Builder(this).setTitle("제목").setView(input)
            .setPositiveButton("저장") { _, _ ->
                val t = input.text.toString().trim()
                if (t.isNotEmpty()) MeetingStore.update(this, id) { it.title = t }
                render()
            }.setNegativeButton("취소", null).show()
    }

    private fun copy(label: String, text: String) {
        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(label, text))
        Toast.makeText(this, "복사했어요", Toast.LENGTH_SHORT).show()
    }

    private fun share(title: String, text: String) {
        startActivity(Intent.createChooser(
            Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_SUBJECT, title).putExtra(Intent.EXTRA_TEXT, "$title\n\n$text"),
            "회의록 공유"))
    }

    private fun confirmDelete() {
        AlertDialog.Builder(this).setMessage("이 회의록을 삭제할까요?")
            .setPositiveButton("삭제") { _, _ -> MeetingStore.delete(this, id); finish() }
            .setNegativeButton("취소", null).show()
    }
}
