package com.plancheck.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/** 하나의 계획 항목. hour = -1 이면 시간 미정 */
data class Task(
    val id: Long,
    var text: String,
    var date: String,      // yyyy-MM-dd
    var hour: Int,
    var minute: Int,
    var done: Boolean = false
) {
    fun timeLabel(): String =
        if (hour < 0) "시간 미정" else String.format("%02d:%02d", hour, minute)

    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("text", text).put("date", date)
        .put("hour", hour).put("minute", minute).put("done", done)

    companion object {
        fun fromJson(o: JSONObject) = Task(
            o.getLong("id"), o.getString("text"), o.getString("date"),
            o.getInt("hour"), o.getInt("minute"), o.optBoolean("done", false)
        )
    }
}

/** SharedPreferences(JSON) 기반의 간단한 저장소 */
object TaskStore {
    private const val PREF = "plancheck"
    private const val KEY_TASKS = "tasks"
    private const val KEY_SEQ = "seq"
    private const val KEY_MH = "morning_hour"
    private const val KEY_MM = "morning_minute"

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    fun today(): String = LocalDate.now().toString()

    @Synchronized
    fun load(ctx: Context): MutableList<Task> {
        val raw = prefs(ctx).getString(KEY_TASKS, "[]") ?: "[]"
        val arr = JSONArray(raw)
        return MutableList(arr.length()) { Task.fromJson(arr.getJSONObject(it)) }
    }

    @Synchronized
    private fun saveAll(ctx: Context, list: List<Task>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        prefs(ctx).edit().putString(KEY_TASKS, arr.toString()).apply()
    }

    @Synchronized
    fun newId(ctx: Context): Long {
        val p = prefs(ctx)
        val next = p.getLong(KEY_SEQ, 0L) + 1
        p.edit().putLong(KEY_SEQ, next).apply()
        return next
    }

    @Synchronized
    fun add(ctx: Context, tasks: List<Task>) {
        val list = load(ctx); list.addAll(tasks); saveAll(ctx, list)
    }

    fun get(ctx: Context, id: Long): Task? = load(ctx).firstOrNull { it.id == id }

    @Synchronized
    fun update(ctx: Context, id: Long, block: (Task) -> Unit) {
        val list = load(ctx)
        list.firstOrNull { it.id == id }?.let(block)
        saveAll(ctx, list)
    }

    @Synchronized
    fun delete(ctx: Context, id: Long) {
        saveAll(ctx, load(ctx).filterNot { it.id == id })
    }

    private val order = compareBy<Task>({ it.date }, { if (it.hour < 0) 99 else it.hour }, { it.minute })

    fun forDate(ctx: Context, date: String): List<Task> =
        load(ctx).filter { it.date == date }.sortedWith(order)

    /** 지난 날짜의 미완료 항목 = 밀린 일 */
    fun carryover(ctx: Context): List<Task> {
        val t = today()
        return load(ctx).filter { !it.done && it.date < t }.sortedWith(order)
    }

    /** 완료된 지난 기록은 30일 지나면 정리 */
    @Synchronized
    fun purgeOld(ctx: Context) {
        val cutoff = LocalDate.now().minusDays(30).toString()
        saveAll(ctx, load(ctx).filterNot { it.done && it.date < cutoff })
    }

    fun morningTime(ctx: Context): Pair<Int, Int> =
        prefs(ctx).getInt(KEY_MH, 7) to prefs(ctx).getInt(KEY_MM, 30)

    fun setMorningTime(ctx: Context, h: Int, m: Int) {
        prefs(ctx).edit().putInt(KEY_MH, h).putInt(KEY_MM, m).apply()
    }
}
