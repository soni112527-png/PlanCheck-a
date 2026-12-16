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
    private const val CH_ALARM = "daily_alarm"
    const val ID_MORNING = 1
    const val ID_EVENING = 2

    private fun nm(ctx: Context) = ctx.getSystemService(NotificationManager::class.java)

    fun createChannels(ctx: Context) {
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        val ch = NotificationChannel(CH_ALARM, "아침·저녁 알람", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "아침 계획 입력, 저녁 완료 체크 알람"
            setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM), attrs)
            enableVibration(true)
        }
        nm(ctx).createNotificationChannel(ch)
    }

    private fun show(ctx: Context, id: Int, target: Class<*>, title: String, text: String) {
        createChannels(ctx)
        val open = PendingIntent.getActivity(
            ctx, 10 + id,
            Intent(ctx, target).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = Notification.Builder(ctx, CH_ALARM)
            .setSmallIcon(R.drawable.ic_stat_check)
            .setColor(0xFF2F6BFF.toInt())
            .setContentTitle(title)
            .setContentText(text)
            .setCategory(Notification.CATEGORY_ALARM)
            .setContentIntent(open)
            .setFullScreenIntent(open, true)
            .setAutoCancel(true)
            .build()
        n.flags = n.flags or Notification.FLAG_INSISTENT   // 열어볼 때까지 울림
        nm(ctx).notify(id, n)
    }

    fun showMorning(ctx: Context) {
        val left = TaskStore.carryover(ctx).size
        show(ctx, ID_MORNING, MorningActivity::class.java, "좋은 아침이에요",
            if (left > 0) "밀린 일 ${left}개 · 눌러서 오늘 할 일을 말해주세요" else "눌러서 오늘 할 일을 말해주세요")
    }

    fun showEvening(ctx: Context, open: Int) {
        show(ctx, ID_EVENING, CheckActivity::class.java, "오늘 할 일 체크할 시간",
            "남은 일 ${open}개 · 했는지 체크해 주세요")
    }

    fun cancel(ctx: Context, id: Int) = nm(ctx).cancel(id)
}
