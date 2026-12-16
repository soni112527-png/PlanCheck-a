package com.plancheck.app

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.NotificationManager
import android.app.TimePickerDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.LinearLayout
import android.widget.ScrollView
import java.time.LocalDate

class MainActivity : Activity() {
    private lateinit var root: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Notifs.createChannels(this)
        root = vbox()
        setContentView(ScrollView(this).apply { addView(root) })
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        Scheduler.rescheduleAll(this)
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        root.removeAllViews()
        val today = LocalDate.now()
        root.addView(label("📋 오늘 계획 · ${today.monthValue}/${today.dayOfMonth}", 22f, bold = true))

        permissionWarnings()

        val (mh, mm) = TaskStore.morningTime(this)
        root.addView(btn("🎤 지금 오늘 계획 말하기") {
            startActivity(Intent(this, MorningActivity::class.java).putExtra(MorningActivity.EXTRA_MANUAL, true))
        })
        root.addView(btn(String.format("⏰ 아침 알람  %02d:%02d  (변경)", mh, mm)) {
            TimePickerDialog(this, { _, h, m ->
                TaskStore.setMorningTime(this, h, m)
                Scheduler.scheduleMorning(this)
                render()
            }, mh, mm, false).show()
        })

        // 오늘 계획
        root.addView(section("오늘"))
        val todays = TaskStore.forDate(this, TaskStore.today())
        if (todays.isEmpty()) root.addView(label("아직 오늘 계획이 없어요.", 14f, color = Color.GRAY))
        todays.forEach { t -> root.addView(taskRow(t, showDate = false)) }

        // 밀린 일
        val carry = TaskStore.carryover(this)
        root.addView(section("📦 밀린 일 (${carry.size})"))
        if (carry.isEmpty()) root.addView(label("밀린 일이 없어요 👍", 14f, color = Color.GRAY))
        carry.forEach { t -> root.addView(taskRow(t, showDate = true)) }
        if (carry.isNotEmpty()) root.addView(btn("밀린 일 전체 삭제", small = true) {
            AlertDialog.Builder(this).setMessage("밀린 일 ${carry.size}개를 모두 삭제할까요?")
                .setPositiveButton("삭제") { _, _ ->
                    carry.forEach { TaskStore.delete(this, it.id) }; render()
                }.setNegativeButton("취소", null).show()
        })
    }

    private fun taskRow(t: Task, showDate: Boolean): LinearLayout {
        val date = if (showDate) LocalDate.parse(t.date).let { "${it.monthValue}/${it.dayOfMonth} " } else ""
        val status = if (t.done) "✅" else "⏳"
        val time = label("$status $date${t.timeLabel()}", 14f, color = Color.parseColor("#555555")).apply {
            if (!showDate) setOnClickListener { pickTime(t) }   // 오늘 항목은 시간 눌러서 변경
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
            root.addView(btn("⚠️ 알림이 꺼져 있어요 — 눌러서 켜기", small = true) {
                startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
            })
        }
        if (!Scheduler.canExact(this) && Build.VERSION.SDK_INT >= 31) {
            root.addView(btn("⚠️ 정확한 알람 권한 필요 — 눌러서 허용", small = true) {
                startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName")))
            })
        }
        if (Build.VERSION.SDK_INT >= 34 && !nm.canUseFullScreenIntent()) {
            root.addView(btn("⚠️ 잠금화면 알람 표시 권한 — 눌러서 허용", small = true) {
                startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:$packageName")))
            })
        }
    }
}
