package com.plancheck.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.action) {
            Scheduler.ACTION_MORNING -> {
                TaskStore.purgeOld(ctx)
                Notifs.showMorning(ctx)
            }
            Scheduler.ACTION_EVENING -> {
                val open = TaskStore.open(ctx).size
                if (open > 0) Notifs.showEvening(ctx, open)
            }
        }
        Scheduler.scheduleAll(ctx)   // 다음 날 알람 다시 예약
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        Notifs.createChannels(ctx)
        Scheduler.scheduleAll(ctx)
    }
}
