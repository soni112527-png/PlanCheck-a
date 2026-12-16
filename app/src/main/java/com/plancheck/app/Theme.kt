package com.plancheck.app

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import java.time.DayOfWeek
import java.time.temporal.TemporalAdjusters
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Typography
import androidx.compose.ui.platform.LocalContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val Brand = Color(0xFF2F6BFF)

private val LightColors = lightColorScheme(
    primary = Brand, onPrimary = Color.White,
    primaryContainer = Color(0xFFE7EEFF), onPrimaryContainer = Color(0xFF0B2A80),
    secondaryContainer = Color(0xFFE7EEFF), onSecondaryContainer = Color(0xFF0B2A80),
    background = Color(0xFFF4F5F7), onBackground = Color(0xFF0F172A),
    surface = Color.White, onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFF0F2F5), onSurfaceVariant = Color(0xFF667085),
    outline = Color(0xFFD0D5DD), outlineVariant = Color(0xFFE8EBEF),
    error = Color(0xFFE5484D)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF7DA2FF), onPrimary = Color(0xFF00205F),
    primaryContainer = Color(0xFF1C2B52), onPrimaryContainer = Color(0xFFD9E3FF),
    secondaryContainer = Color(0xFF1C2B52), onSecondaryContainer = Color(0xFFD9E3FF),
    background = Color(0xFF0B0E14), onBackground = Color(0xFFE6E9EF),
    surface = Color(0xFF151922), onSurface = Color(0xFFE6E9EF),
    surfaceVariant = Color(0xFF1D222C), onSurfaceVariant = Color(0xFF98A2B3),
    outline = Color(0xFF344054), outlineVariant = Color(0xFF232935),
    error = Color(0xFFFF6B6B)
)

private val AppType = Typography().let { t ->
    t.copy(
        headlineLarge = t.headlineLarge.copy(fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 36.sp),
        headlineMedium = t.headlineMedium.copy(fontWeight = FontWeight.Bold, fontSize = 26.sp, lineHeight = 32.sp),
        titleLarge = t.titleLarge.copy(fontWeight = FontWeight.SemiBold),
        titleMedium = t.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        titleSmall = t.titleSmall.copy(fontWeight = FontWeight.SemiBold, fontSize = 13.sp),
        bodyLarge = t.bodyLarge.copy(fontSize = 16.sp, lineHeight = 23.sp),
    )
}

@Composable
fun PlanTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors,
        typography = AppType,
        content = content
    )
}

object Pri {
    fun label(p: Int) = when (p) { 1 -> "높음"; 3 -> "낮음"; else -> "보통" }
    fun color(p: Int) = when (p) { 1 -> Color(0xFFF04438); 3 -> Color(0xFF98A2B3); else -> Color(0xFFF79009) }
    fun next(p: Int) = if (p >= 3) 1 else p + 1
}

@Composable
fun PriorityChip(p: Int, onClick: (() -> Unit)? = null) {
    val c = Pri.color(p)
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(c.copy(alpha = 0.13f))
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(c))
        Spacer(Modifier.width(5.dp))
        Text(Pri.label(p), color = c, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun PriorityBar(p: Int) {
    Box(Modifier.width(4.dp).height(34.dp).clip(RoundedCornerShape(2.dp)).background(Pri.color(p)))
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text, style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(start = 4.dp, top = 22.dp, bottom = 8.dp)
    )
}

@Composable
fun SoftCard(modifier: Modifier = Modifier, padding: Int = 16, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) { Column(Modifier.padding(padding.dp), content = content) }
}

@Composable
fun Muted(text: String, modifier: Modifier = Modifier, size: Int = 13) {
    Text(text, modifier = modifier, color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = TextStyle(fontSize = size.sp, lineHeight = (size + 6).sp))
}

/** 진행률 막대 (0~1) */
@Composable
fun ProgressLine(value: Float, modifier: Modifier = Modifier) {
    Box(
        modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Box(
            Modifier.fillMaxWidth(value.coerceIn(0f, 1f)).height(8.dp)
                .clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.primary)
        )
    }
}

@Composable
fun PriorityPicker(selected: Int, onSelect: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        (1..3).forEach { p ->
            val c = Pri.color(p)
            val on = p == selected
            Box(
                Modifier.clip(RoundedCornerShape(50))
                    .background(if (on) c else c.copy(alpha = 0.12f))
                    .clickable { onSelect(p) }
                    .padding(horizontal = 14.dp, vertical = 7.dp)
            ) {
                Text(Pri.label(p), color = if (on) Color.White else c, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** 작은 색깔 꼬리표 (마감일·지연 표시용) */
@Composable
fun Tag(text: String, c: Color, onClick: (() -> Unit)? = null) {
    Box(
        Modifier.clip(RoundedCornerShape(50)).background(c.copy(alpha = 0.13f))
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) { Text(text, color = c, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
}

/** 달력을 띄워 날짜를 고른다 (yyyy-MM-dd) */
fun pickDate(ctx: Context, initial: String?, onPick: (String) -> Unit) {
    val d = initial?.let { LocalDate.parse(it) } ?: LocalDate.now()
    DatePickerDialog(ctx, { _, y, m, dd -> onPick(LocalDate.of(y, m + 1, dd).toString()) },
        d.year, d.monthValue - 1, d.dayOfMonth).show()
}

fun dueLabel(due: String): String =
    LocalDate.parse(due).format(DateTimeFormatter.ofPattern("M/d (E)", Locale.KOREAN))

@Composable
fun TaskEditDialog(
    title: String,
    initialText: String = "",
    initialPriority: Int = 2,
    initialDue: String? = null,
    onDismiss: () -> Unit,
    onSave: (String, Int, String?) -> Unit
) {
    val ctx = LocalContext.current
    var text by remember { mutableStateOf(initialText) }
    var pri by remember { mutableStateOf(initialPriority) }
    var due by remember { mutableStateOf(initialDue) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(
                    value = text, onValueChange = { text = it },
                    placeholder = { Text("할 일") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)
                )
                Spacer(Modifier.height(14.dp))
                Muted("마감일")
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(
                        onClick = { pickDate(ctx, due) { due = it } },
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.CalendarMonth, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(due?.let { dueLabel(it) } ?: "달력에서 선택")
                    }
                    if (due != null) TextButton(onClick = { due = null }) {
                        Text("지우기", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.height(6.dp))
                val now = LocalDate.now()
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        "오늘" to now,
                        "내일" to now.plusDays(1),
                        "이번 주 금" to now.with(TemporalAdjusters.nextOrSame(DayOfWeek.FRIDAY)),
                        "다음 주 월" to now.with(TemporalAdjusters.next(DayOfWeek.MONDAY))
                    ).forEach { (label, d) ->
                        val v = d.toString()
                        Tag(label, if (due == v) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant) { due = v }
                    }
                }
                Spacer(Modifier.height(4.dp))
                Muted("글에 [12/18], ~12/18, 12월 18일까지 라고 써도 마감일로 인식해요", size = 11)
                Spacer(Modifier.height(8.dp))
                Muted("우선순위")
                Spacer(Modifier.height(8.dp))
                PriorityPicker(pri) { pri = it }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (text.isNotBlank()) {
                    // 날짜를 안 골랐으면 글 속의 "[12/18]" 같은 날짜를 마감일로 쓴다
                    val (t, d) = if (due != null) text.trim() to due else DueParser.extract(text.trim())
                    onSave(t, pri, d)
                }
            }) { Text("저장") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("취소") } }
    )
}

@Composable
fun TextDialog(
    title: String, initial: String, hint: String = "", message: String? = null,
    singleLine: Boolean = true, onDismiss: () -> Unit, onSave: (String) -> Unit
) {
    var t by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                if (message != null) { Muted(message); Spacer(Modifier.height(12.dp)) }
                OutlinedTextField(
                    value = t, onValueChange = { t = it }, singleLine = singleLine,
                    placeholder = { Text(hint) }, minLines = if (singleLine) 1 else 6,
                    modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSave(t) }) { Text("저장") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("취소") } }
    )
}

fun pickTime(ctx: Context, h: Int, m: Int, onPick: (Int, Int) -> Unit) {
    TimePickerDialog(ctx, { _, hh, mm -> onPick(hh, mm) }, h, m, false).show()
}

fun hm(h: Int, m: Int): String {
    val ap = if (h < 12) "오전" else "오후"
    val hh = when { h == 0 -> 12; h > 12 -> h - 12; else -> h }
    return if (m == 0) "$ap ${hh}시" else "$ap ${hh}:${"%02d".format(m)}"
}
