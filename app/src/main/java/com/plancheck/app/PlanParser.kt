package com.plancheck.app

/**
 * 음성으로 말한 문장을 (시간, 할 일) 목록으로 정리한다.
 *  예) "9시에 회의 준비하고 10시 반에 메일 정리, 오후 3시 보고서 작성할 거야"
 *  예) "회의 준비는 9시, 보고서는 오후 2시 30분"
 *  예) "아홉 시에 운동, 열한 시 이십 분에 은행"
 */
object PlanParser {
    data class Parsed(val text: String, val hour: Int, val minute: Int)

    private val NATIVE = mapOf(
        "열두" to 12, "열한" to 11, "열" to 10, "다섯" to 5, "여섯" to 6, "일곱" to 7,
        "여덟" to 8, "아홉" to 9, "한" to 1, "두" to 2, "세" to 3, "네" to 4
    )
    private val SINO = mapOf(
        '일' to 1, '이' to 2, '삼' to 3, '사' to 4, '오' to 5,
        '육' to 6, '칠' to 7, '팔' to 8, '구' to 9
    )

    private val TIME = Regex(
        "(오전|오후|아침|점심|저녁|밤|새벽|낮)?\\s*" +
            "(?:(\\d{1,2})\\s*[:：]\\s*(\\d{2})" +
            "|(\\d{1,2}|열두|열한|열|다섯|여섯|일곱|여덟|아홉|한|두|세|네)\\s*시(?![작험간장청설스])" +
            "(?:\\s*(반|\\d{1,2}\\s*분|[이삼사오]?십\\s*[일이삼사오육칠팔구]?\\s*분|[일이삼사오육칠팔구]\\s*분))?)"
    )

    private val LEAD = Regex("^(?:(?:에는|에|은|는|부터|까지|쯤에?|정도에?)(?=\\s|$)|그리고|그 ?다음에?|다음에)\\s*")
    private val TAIL = Regex("\\s*(그리고|그리고 나서|그 ?다음에?|다음에|하고 나서)$")
    private val TOPIC = Regex("(은|는|을|를)$")
    private val VERB = Regex(
        "\\s*(할 ?거야|할 ?거예요|할 ?거고|할 ?예정이야|할 ?예정|할게요|할게|해야 ?돼|해야 ?해|해야지|하자|합니다|하기|하고|해요|해)$"
    )

    private fun clean(s: String, reverse: Boolean = false): String {
        var t = s.trim().trim(',', '.', '，', '。', ' ')
        repeat(2) {
            t = t.replace(LEAD, "").trim()
            t = t.replace(TAIL, "").trim().trim(',', '.', ' ')
            t = t.replace(VERB, "").trim()
        }
        if (reverse) t = t.replace(TOPIC, "").trim()
        return t.trim(',', '.', ' ')
    }

    private fun parseMinute(s: String?): Int {
        if (s.isNullOrBlank()) return 0
        val t = s.replace(" ", "").removeSuffix("분")
        if (t == "반") return 30
        t.toIntOrNull()?.let { return it.coerceIn(0, 59) }
        val i = t.indexOf('십')
        val v = if (i >= 0) {
            val tens = if (i == 0) 1 else SINO[t[0]] ?: 1
            tens * 10 + (if (i + 1 < t.length) SINO[t[i + 1]] ?: 0 else 0)
        } else SINO[t.firstOrNull() ?: ' '] ?: 0
        return v.coerceIn(0, 59)
    }

    private fun resolveHour(prefix: String?, h: Int): Int = when (prefix) {
        "오전", "아침", "새벽" -> if (h == 12) 0 else h
        "오후", "저녁", "밤" -> if (h < 12) h + 12 else h
        else -> if (h in 1..6) h + 12 else h   // 접두어 없는 1~6시는 오후로 간주
    }.coerceIn(0, 23)

    private fun timeOf(m: MatchResult): Pair<Int, Int> {
        val g = m.groups
        val prefix = g[1]?.value
        return if (g[2] != null) {
            val h = g[2]!!.value.toInt()
            val hh = if (prefix != null) resolveHour(prefix, h) else h.coerceIn(0, 23)
            hh to g[3]!!.value.toInt().coerceIn(0, 59)
        } else {
            val w = g[4]!!.value
            val h = w.toIntOrNull() ?: NATIVE[w] ?: 0
            val hh = if (h > 12) h.coerceIn(0, 23) else resolveHour(prefix, h)
            hh to parseMinute(g[5]?.value)
        }
    }

    private fun splitNoTime(s: String): List<Parsed> =
        s.split(Regex(",|，|그리고|그 ?다음에?|\\n"))
            .map { clean(it) }.filter { it.isNotEmpty() }
            .map { Parsed(it, -1, 0) }

    fun parse(input: String): List<Parsed> {
        val text = input.replace("\n", ", ").trim()
        if (text.isEmpty()) return emptyList()
        val ms = TIME.findAll(text).toList()
        if (ms.isEmpty()) return splitNoTime(text)

        val lead = clean(text.substring(0, ms[0].range.first))
        val tail = clean(text.substring(ms.last().range.last + 1))
        // "회의는 9시, 보고서는 10시" 처럼 할 일이 시간보다 앞에 오는 경우
        val reverse = lead.isNotEmpty() && tail.isEmpty()

        val out = mutableListOf<Parsed>()
        ms.forEachIndexed { i, m ->
            val (h, mi) = timeOf(m)
            val body = if (reverse) {
                val start = if (i == 0) 0 else ms[i - 1].range.last + 1
                clean(text.substring(start, m.range.first), reverse = true)
            } else {
                val end = if (i + 1 < ms.size) ms[i + 1].range.first else text.length
                clean(text.substring(m.range.last + 1, end))
            }
            if (body.isNotEmpty()) out.add(Parsed(body, h, mi))
        }
        if (!reverse && lead.isNotEmpty()) out.addAll(0, splitNoTime(lead))
        return out
    }
}
