package com.plancheck.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager

object Notifs {
    private const val CH_MORNING = "morning_alarm"
    private const val CH_CHECK = "task_check"
    const val ID_MORNING = 1

    private fun nm(ctx: Context) = ctx.getSystemService(NotificationManager::class.java)

    fun createChannels(ctx: Context) {
        val alarmAttrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        val morning = NotificationChannel(CH_MORNING, "아침 계획 알람", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "매일 아침 계획 입력 알람"
            setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM), alarmAttrs)
            enableVibration(true)
            setBypassDnd(true)
        }
        val check = NotificationChannel(CH_CHECK, "계획 확인", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "계획 시간마다 완료 여부 확인"
            enableVibration(true)
        }
        nm(ctx).createNotificationChannels(listOf(morning, check))
    }

    fun showMorning(ctx: Context) {
        createChannels(ctx)
        val open = PendingIntent.getActivity(
            ctx, 10,
            Intent(ctx, MorningActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val left = TaskStore.carryover(ctx).size
        val text = if (left > 0) "밀린 일 ${left}개가 있어요. 눌러서 오늘 계획을 말해주세요."
        else "눌러서 오늘 계획을 말해주세요."
        val n = Notification.Builder(ctx, CH_MORNING)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("☀️ 좋은 아침! 오늘 계획 세울 시간")
            .setContentText(text)
            .setCategory(Notification.CATEGORY_ALARM)
            .setContentIntent(open)
            .setFullScreenIntent(open, true)
            .setAutoCancel(true)
            .setOngoing(true)
            .build()
        n.flags = n.flags or Notification.FLAG_INSISTENT   // 확인할 때까지 계속 울림
        nm(ctx).notify(ID_MORNING, n)
    }

    fun cancelMorning(ctx: Context) = nm(ctx).cancel(ID_MORNING)

    fun showCheck(ctx: Context, task: Task) {
        createChannels(ctx)
        val req = Scheduler.reqCode(task.id)
        fun action(label: String, act: String) = Notification.Action.Builder(
            null, label, Scheduler.receiverPi(ctx, act, req, task.id)
        ).build()
        val open = PendingIntent.getActivity(
            ctx, req, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val n = Notification.Builder(ctx, CH_CHECK)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("⏰ ${task.timeLabel()}  ${task.text}")
            .setContentText("했나요? 못 하면 내일 아침에 다시 알려드려요.")
            .setCategory(Notification.CATEGORY_REMINDER)
            .setContentIntent(open)
            .setAutoCancel(true)
            .addAction(action("✅ 완료", Scheduler.ACTION_DONE))
            .addAction(action("30분 뒤", Scheduler.ACTION_SNOOZE))
            .addAction(action("못 함", Scheduler.ACTION_NOT_DONE))
            .build()
        nm(ctx).notify(req, n)
    }

    fun cancelCheck(ctx: Context, id: Long) = nm(ctx).cancel(Scheduler.reqCode(id))
}
