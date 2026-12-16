package com.plancheck.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val id = intent.getLongExtra(Scheduler.EXTRA_ID, 0L)
        when (intent.action) {
            Scheduler.ACTION_MORNING -> {
                Notifs.showMorning(ctx)
                Scheduler.scheduleMorning(ctx)          // 내일 알람 다시 예약
                TaskStore.purgeOld(ctx)
            }
            Scheduler.ACTION_CHECK -> {
                val t = TaskStore.get(ctx, id)
                if (t != null && !t.done) Notifs.showCheck(ctx, t)
            }
            Scheduler.ACTION_DONE -> {
                TaskStore.update(ctx, id) { it.done = true }
                Notifs.cancelCheck(ctx, id)
            }
            Scheduler.ACTION_NOT_DONE -> {
                // 미완료로 남겨두면 다음 날 아침 '밀린 일'로 올라옴
                Notifs.cancelCheck(ctx, id)
            }
            Scheduler.ACTION_SNOOZE -> {
                Notifs.cancelCheck(ctx, id)
                Scheduler.snooze(ctx, id, 30)
            }
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        Notifs.createChannels(ctx)
        Scheduler.rescheduleAll(ctx)
    }
}
