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

object Scheduler {
    const val ACTION_MORNING = "com.plancheck.app.MORNING"
    const val ACTION_CHECK = "com.plancheck.app.CHECK"
    const val ACTION_DONE = "com.plancheck.app.DONE"
    const val ACTION_NOT_DONE = "com.plancheck.app.NOT_DONE"
    const val ACTION_SNOOZE = "com.plancheck.app.SNOOZE"
    const val EXTRA_ID = "task_id"

    private const val REQ_MORNING = 1

    fun reqCode(id: Long): Int = (id % 1_000_000_000L).toInt() + 100

    private fun am(ctx: Context) = ctx.getSystemService(AlarmManager::class.java)

    fun canExact(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am(ctx).canScheduleExactAlarms()

    fun receiverPi(ctx: Context, action: String, req: Int, id: Long = 0L): PendingIntent {
        val i = Intent(ctx, AlarmReceiver::class.java).setAction(action).putExtra(EXTRA_ID, id)
        return PendingIntent.getBroadcast(
            ctx, req, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun toMillis(t: LocalDateTime) = t.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    /** 다음 아침 알람 예약 (매번 다음 하루분만 예약하고, 울리면 다시 예약) */
    fun scheduleMorning(ctx: Context) {
        val (h, m) = TaskStore.morningTime(ctx)
        var t = LocalDateTime.of(LocalDate.now(), LocalTime.of(h, m))
        if (!t.isAfter(LocalDateTime.now().plusSeconds(30))) t = t.plusDays(1)
        val pi = receiverPi(ctx, ACTION_MORNING, REQ_MORNING)
        val show = PendingIntent.getActivity(
            ctx, REQ_MORNING, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        try {
            am(ctx).setAlarmClock(AlarmManager.AlarmClockInfo(toMillis(t), show), pi)
        } catch (e: SecurityException) {
            am(ctx).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, toMillis(t), pi)
        }
    }

    private fun setExact(ctx: Context, at: LocalDateTime, pi: PendingIntent) {
        val ms = toMillis(at)
        try {
            if (canExact(ctx)) am(ctx).setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ms, pi)
            else am(ctx).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ms, pi)
        } catch (e: SecurityException) {
            am(ctx).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ms, pi)
        }
    }

    /** 계획 시간에 "했나요?" 확인 알림 예약 */
    fun scheduleTask(ctx: Context, task: Task) {
        cancelTask(ctx, task.id)
        if (task.done || task.hour < 0) return
        val at = LocalDateTime.of(LocalDate.parse(task.date), LocalTime.of(task.hour, task.minute))
        if (!at.isAfter(LocalDateTime.now())) return
        setExact(ctx, at, receiverPi(ctx, ACTION_CHECK, reqCode(task.id), task.id))
    }

    fun snooze(ctx: Context, id: Long, minutes: Long) {
        setExact(ctx, LocalDateTime.now().plusMinutes(minutes),
            receiverPi(ctx, ACTION_CHECK, reqCode(id), id))
    }

    fun cancelTask(ctx: Context, id: Long) {
        am(ctx).cancel(receiverPi(ctx, ACTION_CHECK, reqCode(id), id))
    }

    /** 재부팅·시간 변경 후 전체 재예약 */
    fun rescheduleAll(ctx: Context) {
        scheduleMorning(ctx)
        TaskStore.forDate(ctx, TaskStore.today()).forEach { scheduleTask(ctx, it) }
    }
}
