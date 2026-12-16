package com.plancheck.app

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.NotificationManager
import android.app.TimePickerDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.speech.SpeechRecognizer
import android.text.InputType
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.time.LocalDate

class MainActivity : Activity() {
    companion object {
        const val EXTRA_TAB = "tab"
        private const val REQ_NOTI = 1
        private const val REQ_MIC = 2
    }

    private lateinit var content: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var tabPlan: Button
    private lateinit var tabMeet: Button
    private var tab = 0

    // 회의 녹음 상태
    private var recorder: MeetingRecorder? = null
    private val transcript = StringBuilder()
    private var partial = ""
    private var startedAt = 0L
    private var finishing = false
    private var liveView: TextView? = null
    private var timerView: TextView? = null
    private val handler = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() { updateTimer(); handler.postDelayed(this, 1000) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Notifs.createChannels(this)

        tabPlan = btn("📋 오늘 계획") { switchTab(0) }
        tabMeet = btn("🎙 회의록") { switchTab(1) }
        val tabBar = hrow(tabPlan.weight(), tabMeet.weight()).apply { setPadding(dp(8), dp(4), dp(8), 0) }
        content = vbox()
        scroll = ScrollView(this).apply { addView(content) }
        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(tabBar)
            addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        }
        setContentView(outer)

        tab = savedInstanceState?.getInt(EXTRA_TAB) ?: intent.getIntExtra(EXTRA_TAB, 0)

        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTI)
        Scheduler.rescheduleAll(this)
        recoverDraft()
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out); out.putInt(EXTRA_TAB, tab)
    }

    override fun onResume() { super.onResume(); render() }

    override fun onDestroy() {
        // 녹음 중에 앱이 닫히면 지금까지 받아쓴 내용을 회의로 저장
        if (recorder != null) { recorder?.stop {}; recorder = null; saveMeeting(openDetail = false) }
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun switchTab(t: Int) { tab = t; render(); scroll.scrollTo(0, 0) }

    private fun render() {
        listOf(tabPlan to 0, tabMeet to 1).forEach { (b, i) ->
            b.setTypeface(null, if (tab == i) Typeface.BOLD else Typeface.NORMAL)
            b.alpha = if (tab == i) 1f else 0.55f
        }
        content.removeAllViews()
        liveView = null; timerView = null
        if (tab == 0) renderPlan() else renderMeetings()
    }

    // ================= 탭 1: 오늘 계획 =================
    private fun renderPlan() {
        val today = LocalDate.now()
        content.addView(label("📋 오늘 계획 · ${today.monthValue}/${today.dayOfMonth}", 22f, bold = true))
        permissionWarnings()

        val (mh, mm) = TaskStore.morningTime(this)
        content.addView(btn("🎤 지금 오늘 계획 말하기") {
            startActivity(Intent(this, MorningActivity::class.java).putExtra(MorningActivity.EXTRA_MANUAL, true))
        })
        content.addView(btn(String.format("⏰ 아침 알람  %02d:%02d  (변경)", mh, mm)) {
            TimePickerDialog(this, { _, h, m ->
                TaskStore.setMorningTime(this, h, m); Scheduler.scheduleMorning(this); render()
            }, mh, mm, false).show()
        })

        content.addView(section("오늘"))
        val todays = TaskStore.forDate(this, TaskStore.today())
        if (todays.isEmpty()) content.addView(label("아직 오늘 계획이 없어요.", 14f, color = Color.GRAY))
        todays.forEach { content.addView(taskRow(it, showDate = false)) }

        val carry = TaskStore.carryover(this)
        content.addView(section("📦 밀린 일 (${carry.size})"))
        if (carry.isEmpty()) content.addView(label("밀린 일이 없어요 👍", 14f, color = Color.GRAY))
        carry.forEach { content.addView(taskRow(it, showDate = true)) }
        if (carry.isNotEmpty()) content.addView(btn("밀린 일 전체 삭제", small = true) {
            AlertDialog.Builder(this).setMessage("밀린 일 ${carry.size}개를 모두 삭제할까요?")
                .setPositiveButton("삭제") { _, _ -> carry.forEach { TaskStore.delete(this, it.id) }; render() }
                .setNegativeButton("취소", null).show()
        })
    }

    private fun taskRow(t: Task, showDate: Boolean): LinearLayout {
        val date = if (showDate) LocalDate.parse(t.date).let { "${it.monthValue}/${it.dayOfMonth} " } else ""
        val status = if (t.done) "✅" else "⏳"
        val time = label("$status $date${t.timeLabel()}", 14f, color = Color.parseColor("#555555")).apply {
            if (!showDate) setOnClickListener { pickTime(t) }
        }
        val text = label(t.text, 16f, color = if (t.done) Color.GRAY else Color.parseColor("#222222"))
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(4), 0, dp(4))
            addView(hrow(time.weight(), btn(if (t.done) "되돌리기" else "완료", small = true) {
                TaskStore.update(this@MainActivity, t.id) { it.done = !it.done }
                TaskStore.get(this@MainActivity, t.id)?.let { Scheduler.scheduleTask(this@MainActivity, it) }
                Notifs.cancelCheck(this@MainActivity, t.id)
                render()
            }, btn("삭제", small = true) {
                Scheduler.cancelTask(this@MainActivity, t.id)
                Notifs.cancelCheck(this@MainActivity, t.id)
                TaskStore.delete(this@MainActivity, t.id)
                render()
            }))
            addView(text)
        }
    }

    private fun pickTime(t: Task) {
        val h = if (t.hour < 0) 9 else t.hour
        TimePickerDialog(this, { _, hh, mm ->
            TaskStore.update(this, t.id) { it.hour = hh; it.minute = mm }
            TaskStore.get(this, t.id)?.let { Scheduler.scheduleTask(this, it) }
            render()
        }, h, t.minute, false).show()
    }

    private fun permissionWarnings() {
        val nm = getSystemService(NotificationManager::class.java)
        if (!nm.areNotificationsEnabled()) {
            content.addView(btn("⚠️ 알림이 꺼져 있어요 — 눌러서 켜기", small = true) {
                startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
            })
        }
        if (!Scheduler.canExact(this) && Build.VERSION.SDK_INT >= 31) {
            content.addView(btn("⚠️ 정확한 알람 권한 필요 — 눌러서 허용", small = true) {
                startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName")))
            })
        }
        if (Build.VERSION.SDK_INT >= 34 && !nm.canUseFullScreenIntent()) {
            content.addView(btn("⚠️ 잠금화면 알람 표시 권한 — 눌러서 허용", small = true) {
                startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:$packageName")))
            })
        }
    }

    // ================= 탭 2: 회의록 =================
    private fun renderMeetings() {
        content.addView(label("🎙 회의록", 22f, bold = true))

        if (recorder != null || finishing) {
            val tv = label("", 28f, bold = true, color = Color.parseColor("#D32F2F"))
            timerView = tv
            content.addView(tv)
            updateTimer()
            content.addView(btn(if (finishing) "마무리하는 중…" else "■ 정지하고 회의록 만들기") {
                if (!finishing) stopRecording()
            })
            content.addView(label("화면을 켠 채로 이 앱을 띄워두세요. 다른 앱으로 가면 받아쓰기가 멈출 수 있어요.",
                12f, color = Color.GRAY))
            content.addView(section("실시간 받아쓰기"))
            val lv = label("", 15f).apply { setTextIsSelectable(true) }
            liveView = lv
            content.addView(lv)
            updateLive()
            return
        }

        content.addView(btn("● 녹음 시작") { startRecording() })
        content.addView(label("녹음을 끄면 받아쓴 내용을 회의록(요약·결정사항·할 일)으로 정리해요.",
            13f, color = Color.GRAY))

        val hasKey = MeetingStore.apiKey(this).isNotEmpty()
        content.addView(btn(if (hasKey) "🔑 자동 요약: 켜짐 (API 키 변경)" else "🔑 자동 요약 켜기 (Claude API 키 입력)",
            small = true) { editApiKey() })

        val list = MeetingStore.all(this)
        content.addView(section("지난 회의록 (${list.size})"))
        if (list.isEmpty()) content.addView(label("아직 녹음한 회의가 없어요.", 14f, color = Color.GRAY))
        list.forEach { m ->
            val box = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(4), dp(10), dp(4), dp(10))
                setOnClickListener { openMeeting(m.id, false) }
                addView(label("${m.dateLabel()} · ${m.durationLabel()}", 12f, color = Color.GRAY))
                addView(label(m.title, 16f, bold = true))
                val preview = m.summary.lineSequence().filterNot { it.startsWith("제목") }
                    .joinToString(" ").replace("■", "").trim()
                addView(label(
                    if (preview.isNotEmpty()) preview.take(80) + "…" else "요약 전 · 눌러서 정리하기",
                    13f, color = Color.parseColor("#666666")
                ).apply { maxLines = 2 })
            }
            content.addView(box)
        }
    }

    private fun editApiKey() {
        val input = EditText(this).apply {
            hint = "sk-ant-..."
            setText(MeetingStore.apiKey(this@MainActivity))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        AlertDialog.Builder(this)
            .setTitle("Claude API 키")
            .setMessage("console.anthropic.com 에서 발급한 키를 넣으면 녹음이 끝날 때 앱이 바로 회의록을 만들어요. " +
                "비워두면 'Claude 앱으로 보내기'로 요약할 수 있어요.")
            .setView(input)
            .setPositiveButton("저장") { _, _ -> MeetingStore.setApiKey(this, input.text.toString()); render() }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun startRecording() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQ_MIC); return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            Toast.makeText(this, "이 폰에서 음성 인식을 쓸 수 없어요 (Google 앱 확인)", Toast.LENGTH_LONG).show(); return
        }
        transcript.clear(); partial = ""
        startedAt = System.currentTimeMillis()
        recorder = MeetingRecorder(this,
            onPartial = { partial = it; updateLive() },
            onFinal = {
                if (transcript.isNotEmpty()) transcript.append(' ')
                transcript.append(it.trim()); partial = ""
                MeetingStore.saveDraft(this, startedAt, transcript.toString())
                updateLive()
            },
            onFatal = { msg ->
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
                recorder = null; window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                handler.removeCallbacks(tick); render()
            })
        recorder?.start()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        handler.post(tick)
        render()
    }

    private fun stopRecording() {
        finishing = true
        render()
        val r = recorder ?: return
        r.stop {
            recorder = null
            finishing = false
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            handler.removeCallbacks(tick)
            saveMeeting(openDetail = true)
            render()
        }
    }

    private fun saveMeeting(openDetail: Boolean) {
        if (partial.isNotBlank()) { transcript.append(' ').append(partial.trim()); partial = "" }
        val text = transcript.toString().trim()
        MeetingStore.clearDraft(this)
        if (text.isEmpty()) {
            Toast.makeText(this, "받아쓴 내용이 없어서 저장하지 않았어요", Toast.LENGTH_SHORT).show(); return
        }
        val m = Meeting(
            id = System.currentTimeMillis(),
            title = "회의 " + java.text.SimpleDateFormat("M/d HH:mm", java.util.Locale.KOREAN)
                .format(java.util.Date(startedAt)),
            startedAt = startedAt,
            durationSec = (System.currentTimeMillis() - startedAt) / 1000,
            transcript = text
        )
        MeetingStore.add(this, m)
        if (openDetail) openMeeting(m.id, autoSummarize = true)
    }

    private fun recoverDraft() {
        val (at, text) = MeetingStore.draft(this) ?: return
        if (text.isBlank()) { MeetingStore.clearDraft(this); return }
        MeetingStore.add(this, Meeting(System.currentTimeMillis(), "회의 (복구됨)", at,
            (System.currentTimeMillis() - at) / 1000, text))
        MeetingStore.clearDraft(this)
        Toast.makeText(this, "중간에 끊긴 회의 받아쓰기를 복구했어요", Toast.LENGTH_LONG).show()
    }

    private fun openMeeting(id: Long, autoSummarize: Boolean) {
        startActivity(Intent(this, MeetingActivity::class.java)
            .putExtra(MeetingActivity.EXTRA_ID, id)
            .putExtra(MeetingActivity.EXTRA_AUTO, autoSummarize))
    }

    private fun updateTimer() {
        val tv = timerView ?: return
        val s = (System.currentTimeMillis() - startedAt) / 1000
        tv.text = String.format("● %02d:%02d:%02d", s / 3600, (s / 60) % 60, s % 60)
    }

    private fun updateLive() {
        val tv = liveView ?: return
        val body = (transcript.toString() + " " + partial).trim()
        tv.text = if (body.isEmpty()) "듣고 있어요… 말을 시작하세요" else body
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, perms, results)
        if (code == REQ_MIC) {
            if (results.firstOrNull() == PackageManager.PERMISSION_GRANTED) startRecording()
            else Toast.makeText(this, "녹음하려면 마이크 권한이 필요해요", Toast.LENGTH_LONG).show()
        }
    }
}
