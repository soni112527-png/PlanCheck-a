package com.plancheck.app

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/** 하루치 할 일. priority: 1 높음 · 2 보통 · 3 낮음 */
data class Task(
    val id: Long,
    val text: String,
    val date: String,              // 처음 계획한 날 (yyyy-MM-dd)
    val priority: Int = 2,
    val done: Boolean = false,
    val doneDate: String? = null
) {
    fun isCarry(today: String) = !done && date < today

    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("text", text).put("date", date)
        .put("priority", priority).put("done", done)
        .put("doneDate", doneDate ?: "")

    companion object {
        fun fromJson(o: JSONObject) = Task(
            id = o.getLong("id"),
            text = o.getString("text"),
            date = o.getString("date"),
            priority = o.optInt("priority", 2).coerceIn(1, 3),
            done = o.optBoolean("done", false),
            doneDate = o.optString("doneDate", "").takeIf { it.isNotEmpty() && it != "null" }
        )
    }
}

object TaskStore {
    private const val PREF = "plancheck"

    /** Compose 화면이 데이터 변경을 알아채도록 하는 버전 값 */
    val version = mutableStateOf(0)
    fun bump() { version.value = version.value + 1 }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    fun today(): String = LocalDate.now().toString()

    @Synchronized
    fun load(ctx: Context): MutableList<Task> {
        val arr = JSONArray(prefs(ctx).getString("tasks", "[]") ?: "[]")
        return MutableList(arr.length()) { Task.fromJson(arr.getJSONObject(it)) }
    }

    @Synchronized
    private fun saveAll(ctx: Context, list: List<Task>) {
        val arr = JSONArray(); list.forEach { arr.put(it.toJson()) }
        prefs(ctx).edit().putString("tasks", arr.toString()).apply()
        bump()
    }

    @Synchronized
    private fun newId(ctx: Context): Long {
        val p = prefs(ctx); val next = p.getLong("seq", 0L) + 1
        p.edit().putLong("seq", next).apply(); return next
    }

    @Synchronized
    fun add(ctx: Context, text: String, priority: Int) {
        val t = text.trim(); if (t.isEmpty()) return
        saveAll(ctx, load(ctx).apply { add(Task(newId(ctx), t, today(), priority.coerceIn(1, 3))) })
    }

    @Synchronized
    fun update(ctx: Context, id: Long, f: (Task) -> Task) {
        saveAll(ctx, load(ctx).map { if (it.id == id) f(it) else it })
    }

    fun setDone(ctx: Context, id: Long, done: Boolean) =
        update(ctx, id) { it.copy(done = done, doneDate = if (done) today() else null) }

    fun setPriority(ctx: Context, id: Long, p: Int) = update(ctx, id) { it.copy(priority = p.coerceIn(1, 3)) }

    fun setText(ctx: Context, id: Long, text: String) {
        if (text.isNotBlank()) update(ctx, id) { it.copy(text = text.trim()) }
    }

    @Synchronized
    fun delete(ctx: Context, id: Long) = saveAll(ctx, load(ctx).filterNot { it.id == id })

    private val order = compareBy<Task>({ it.priority }, { it.date }, { it.id })

    /** 아직 안 한 일 전체 (오늘 + 밀린 일) — 우선순위 높은 순 */
    fun open(ctx: Context): List<Task> = load(ctx).filter { !it.done }.sortedWith(order)

    fun doneToday(ctx: Context): List<Task> {
        val t = today()
        return load(ctx).filter { it.done && it.doneDate == t }.sortedWith(order)
    }

    fun carryover(ctx: Context): List<Task> {
        val t = today()
        return load(ctx).filter { it.isCarry(t) }.sortedWith(order)
    }

    @Synchronized
    fun deleteCarryover(ctx: Context) {
        val t = today(); saveAll(ctx, load(ctx).filterNot { it.isCarry(t) })
    }

    /** 30일 지난 완료 기록 정리 */
    @Synchronized
    fun purgeOld(ctx: Context) {
        val cutoff = LocalDate.now().minusDays(30).toString()
        saveAll(ctx, load(ctx).filterNot { it.done && (it.doneDate ?: it.date) < cutoff })
    }

    fun morningTime(ctx: Context) = prefs(ctx).getInt("morning_hour", 7) to prefs(ctx).getInt("morning_minute", 30)
    fun eveningTime(ctx: Context) = prefs(ctx).getInt("evening_hour", 19) to prefs(ctx).getInt("evening_minute", 0)

    fun setMorningTime(ctx: Context, h: Int, m: Int) {
        prefs(ctx).edit().putInt("morning_hour", h).putInt("morning_minute", m).apply(); bump()
    }

    fun setEveningTime(ctx: Context, h: Int, m: Int) {
        prefs(ctx).edit().putInt("evening_hour", h).putInt("evening_minute", m).apply(); bump()
    }
}

/** 말한 문장을 할 일 목록으로 나누고, '중요/급한/꼭' 등은 높음, '시간 되면/나중에' 등은 낮음으로 */
object PlanParser {
    data class Item(val text: String, val priority: Int)

    private val TIME = Regex(
        "(오전|오후|아침|점심|저녁|밤|새벽)?\\s*(\\d{1,2}\\s*[:：]\\s*\\d{2}|" +
            "(\\d{1,2}|열두|열한|열|다섯|여섯|일곱|여덟|아홉|한|두|세|네)\\s*시(?![작험간장청설스])" +
            "(\\s*(반|\\d{1,2}\\s*분))?)\\s*(에는|에|까지|부터|쯤)?"
    )
    private val SPLIT = Regex("[,，.。\\n]|\\s그리고\\s?|^그리고\\s|\\s그 ?다음에?\\s|\\s다음에\\s|하고 나서\\s|하고\\s|하고$")
    private val OPENING = Regex("^(오늘은?|오늘 할 ?일은?|할 ?일은?|일단|음+|어+)\\s+")
    private val LEAD = Regex("^(?:(?:에는|에|은|는|부터|까지)(?=\\s|$)|그리고|그 ?다음에?|다음에)\\s*")
    private val VERB = Regex(
        "\\s*(할 ?거야|할 ?거예요|할 ?거고|할 ?예정이야|할 ?예정|할게요|할게|해야 ?돼|해야 ?해|해야지|하자|합니다|해요|해)$"
    )
    private val HIGH = Regex("중요|급한|급하게|급해|먼저|꼭|반드시|최우선|무조건")
    private val LOW = Regex("여유|나중에|시간 ?되면|가능하면|틈나면|여유 ?되면|할 수 있으면")
    private val MARK = Regex(
        "^(제일 |가장 )?(중요한 ?(거|건|일)(은|는)?|급한 ?(거|건|일)(은|는)?|꼭|먼저|반드시|무조건|가능하면|시간 ?되면|여유 ?(있으면|되면)|틈나면|나중에)\\s*|" +
            "\\s*(이거 )?(중요해|중요함|중요|급해|급함|꼭|먼저|나중에)$"
    )

    private fun clean(s: String): String {
        var t = s.trim()
        repeat(3) {
            t = t.trim(',', '.', ' ')
            t = t.replace(OPENING, "").replace(LEAD, "").replace(MARK, "").replace(VERB, "").trim()
        }
        return t
    }

    fun parse(input: String): List<Item> {
        val noTime = input.replace(TIME, " ")
        return noTime.split(SPLIT).mapNotNull { raw ->
            val p = when { HIGH.containsMatchIn(raw) -> 1; LOW.containsMatchIn(raw) -> 3; else -> 2 }
            val t = clean(raw)
            if (t.length < 2) null else Item(t, p)
        }
    }
}
