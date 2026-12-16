package com.plancheck.app

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/** 아침(계획 입력)·저녁(완료 체크) 두 개의 매일 알람 */
object Scheduler {
    const val ACTION_MORNING = "com.plancheck.app.MORNING"
    const val ACTION_EVENING = "com.plancheck.app.EVENING"
    private const val REQ_MORNING = 1
    private const val REQ_EVENING = 2

    private fun am(ctx: Context) = ctx.getSystemService(AlarmManager::class.java)

    fun canExact(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am(ctx).canScheduleExactAlarms()

    fun scheduleAll(ctx: Context) {
        val (mh, mm) = TaskStore.morningTime(ctx)
        val (eh, em) = TaskStore.eveningTime(ctx)
        schedule(ctx, ACTION_MORNING, REQ_MORNING, mh, mm)
        schedule(ctx, ACTION_EVENING, REQ_EVENING, eh, em)
    }

    private fun schedule(ctx: Context, action: String, req: Int, h: Int, m: Int) {
        var t = LocalDateTime.of(LocalDate.now(), LocalTime.of(h, m))
        if (!t.isAfter(LocalDateTime.now().plusSeconds(30))) t = t.plusDays(1)
        val ms = t.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val pi = PendingIntent.getBroadcast(
            ctx, req, Intent(ctx, AlarmReceiver::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val show = PendingIntent.getActivity(
            ctx, req, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        try {
            am(ctx).setAlarmClock(AlarmManager.AlarmClockInfo(ms, show), pi)
        } catch (e: SecurityException) {
            am(ctx).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ms, pi)
        }
    }
}
