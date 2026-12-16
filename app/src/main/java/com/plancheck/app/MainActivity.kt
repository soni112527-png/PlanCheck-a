package com.plancheck.app

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import android.widget.Toast
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

class MainActivity : ComponentActivity() {
    companion object { const val EXTRA_TAB = "tab" }

    lateinit var rec: RecordingController

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        Notifs.createChannels(this)
        Scheduler.scheduleAll(this)
        rec = RecordingController(this)
        rec.recoverDraft()
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)

        val startTab = intent.getIntExtra(EXTRA_TAB, 0)
        setContent { PlanTheme { MainScreen(rec, startTab) } }
    }

    override fun onResume() {
        super.onResume(); TaskStore.bump(); MeetingStore.bump()
    }

    override fun onDestroy() {
        rec.saveIfRecording()
        super.onDestroy()
    }
}

@Composable
private fun MainScreen(rec: RecordingController, startTab: Int) {
    var tab by rememberSaveable { mutableStateOf(startTab) }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
                NavigationBarItem(
                    selected = tab == 0, onClick = { tab = 0 },
                    icon = { Icon(Icons.Rounded.TaskAlt, null) }, label = { Text("할 일") }
                )
                NavigationBarItem(
                    selected = tab == 1, onClick = { tab = 1 },
                    icon = { Icon(Icons.Rounded.Mic, null) }, label = { Text("회의록") }
                )
            }
        }
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            if (tab == 0) TodayScreen() else MeetingsScreen(rec)
        }
    }
}

// ======================= 할 일 탭 =======================

@Composable
private fun TodayScreen() {
    val ctx = LocalContext.current
    val v by TaskStore.version
    val todayStr = remember(v) { TaskStore.today() }
    val open = remember(v) { TaskStore.open(ctx) }
    val done = remember(v) { TaskStore.doneToday(ctx) }
    val carryCount = open.count { it.isCarry(todayStr) }
    val total = open.size + done.size

    var adding by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Task?>(null) }
    var settings by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }

    LazyColumn(
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Muted(LocalDate.now().format(DateTimeFormatter.ofPattern("M월 d일 EEEE", Locale.KOREAN)), size = 14)
                    Spacer(Modifier.height(2.dp))
                    Text("오늘 할 일", style = MaterialTheme.typography.headlineLarge)
                }
                IconButton(onClick = { exporting = true }) {
                    Icon(Icons.Rounded.IosShare, "전체 일정 텍스트로", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = { settings = true }) {
                    Icon(Icons.Rounded.Settings, "설정", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        item { PermissionCard() }

        item {
            SoftCard {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("${done.size}", style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.primary)
                    Text(" / $total 완료", style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(bottom = 3.dp))
                    Spacer(Modifier.weight(1f))
                    if (carryCount > 0) Muted("밀린 일 ${carryCount}개 포함", modifier = Modifier.padding(bottom = 4.dp))
                }
                Spacer(Modifier.height(12.dp))
                ProgressLine(if (total == 0) 0f else done.size.toFloat() / total)
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            ctx.startActivity(Intent(ctx, MorningActivity::class.java)
                                .putExtra(MorningActivity.EXTRA_MANUAL, true))
                        },
                        modifier = Modifier.weight(1f).height(48.dp), shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Rounded.Mic, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                        Text("말로 추가")
                    }
                    FilledTonalButton(
                        onClick = { adding = true },
                        modifier = Modifier.weight(1f).height(48.dp), shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Rounded.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                        Text("직접 추가")
                    }
                }
            }
        }

        item { SectionTitle("남은 일 · 마감일 가까운 순") }
        if (open.isEmpty()) item {
            SoftCard {
                Text("남은 일이 없어요", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Muted("아침에 말로 오늘 할 일을 정리하거나, 직접 추가해 보세요.")
            }
        }
        items(open, key = { it.id }) { t ->
            TaskCard(t, todayStr, onEdit = { editing = t }, onDuplicate = { editing = TaskStore.duplicate(ctx, t.id) })
        }

        if (done.isNotEmpty()) {
            item { SectionTitle("오늘 완료 ${done.size}") }
            items(done, key = { "d" + it.id }) { t ->
                TaskCard(t, todayStr, onEdit = { editing = t }, onDuplicate = { editing = TaskStore.duplicate(ctx, t.id) })
            }
        }
    }

    if (adding) TaskEditDialog("할 일 추가", onDismiss = { adding = false }) { text, p, due ->
        TaskStore.add(ctx, text, p, due); adding = false
    }
    editing?.let { t ->
        key(t.id) {
            TaskEditDialog("할 일 수정", t.text, t.priority, t.due, onDismiss = { editing = null }) { text, p, due ->
                TaskStore.update(ctx, t.id) { it.copy(text = text.trim(), priority = p, due = due) }; editing = null
            }
        }
    }
    if (settings) SettingsDialog(carryCount) { settings = false }
    if (exporting) ExportDialog { exporting = false }
}

@Composable
private fun TaskCard(t: Task, today: String, onEdit: () -> Unit, onDuplicate: () -> Unit) {
    val ctx = LocalContext.current
    val clip = LocalClipboardManager.current
    val late = t.isLate(today)
    var menu by remember { mutableStateOf(false) }
    SoftCard(padding = 0) {
        Row(
            Modifier.clickable { onEdit() }.padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PriorityBar(if (t.done) 3 else if (late) 1 else t.priority)
            IconButton(onClick = { TaskStore.setDone(ctx, t.id, !t.done) }) {
                Icon(
                    if (t.done) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                    if (t.done) "완료 취소" else "완료",
                    tint = if (t.done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                    modifier = Modifier.size(26.dp)
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    t.text, style = MaterialTheme.typography.bodyLarge,
                    textDecoration = if (t.done) TextDecoration.LineThrough else null,
                    color = if (t.done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                )
                if (!t.done) {
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PriorityChip(t.priority) { TaskStore.setPriority(ctx, t.id, Pri.next(t.priority)) }
                        Spacer(Modifier.width(6.dp))
                        // 꼬리표를 누르면 달력이 떠서 마감일을 바로 바꿀 수 있다
                        if (t.due != null) DueTag(t.due, today) { pickDate(ctx, t.due) { d -> TaskStore.update(ctx, t.id) { it.copy(due = d) } } }
                        else Tag("+ 마감일", MaterialTheme.colorScheme.onSurfaceVariant) {
                            pickDate(ctx, null) { d -> TaskStore.update(ctx, t.id) { it.copy(due = d) } }
                        }
                        if (t.due == null && t.isCarry(today)) {
                            Spacer(Modifier.width(8.dp))
                            val d = LocalDate.parse(t.date)
                            Muted("밀림 · ${d.monthValue}/${d.dayOfMonth}부터", size = 12)
                        }
                    }
                }
            }
            Box {
                IconButton(onClick = { menu = true }) {
                    Icon(Icons.Rounded.MoreVert, "더보기", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    (1..3).forEach { p ->
                        DropdownMenuItem(
                            text = { Text("우선순위 ${Pri.label(p)}") },
                            leadingIcon = { Box(Modifier.size(10.dp).clip(CircleShape).background(Pri.color(p))) },
                            trailingIcon = { if (p == t.priority) Icon(Icons.Rounded.Check, null) },
                            onClick = { TaskStore.setPriority(ctx, t.id, p); menu = false }
                        )
                    }
                    HorizontalDivider()
                    DropdownMenuItem(text = { Text("수정") }, leadingIcon = { Icon(Icons.Rounded.Edit, null) },
                        onClick = { menu = false; onEdit() })
                    DropdownMenuItem(text = { Text("마감일 변경") }, leadingIcon = { Icon(Icons.Rounded.CalendarMonth, null) },
                        onClick = { menu = false; pickDate(ctx, t.due) { d -> TaskStore.update(ctx, t.id) { it.copy(due = d) } } })
                    DropdownMenuItem(text = { Text("복사 (항목 하나 더)") }, leadingIcon = { Icon(Icons.Rounded.ControlPointDuplicate, null) },
                        onClick = { menu = false; onDuplicate() })
                    DropdownMenuItem(text = { Text("글자 복사") }, leadingIcon = { Icon(Icons.Rounded.ContentCopy, null) },
                        onClick = {
                            menu = false
                            clip.setText(AnnotatedString(t.text + (t.due?.let { " (~${dueLabel(it)})" } ?: "")))
                            Toast.makeText(ctx, "복사했어요", Toast.LENGTH_SHORT).show()
                        })
                    DropdownMenuItem(
                        text = { Text("삭제", color = MaterialTheme.colorScheme.error) },
                        leadingIcon = { Icon(Icons.Rounded.Delete, null, tint = MaterialTheme.colorScheme.error) },
                        onClick = { menu = false; TaskStore.delete(ctx, t.id) })
                }
            }
        }
    }
}

/** 마감일 꼬리표: 지나면 빨간 '지연', 오늘·내일은 주황, 그 뒤는 D-n */
@Composable
private fun DueTag(due: String, today: String, onClick: () -> Unit) {
    val n = ChronoUnit.DAYS.between(LocalDate.parse(today), LocalDate.parse(due))
    val d = LocalDate.parse(due)
    val md = "${d.monthValue}/${d.dayOfMonth}"
    when {
        n < 0 -> Tag("지연 ${-n}일 · ~$md", Color(0xFFF04438), onClick = onClick)
        n == 0L -> Tag("오늘 마감", Color(0xFFF79009), onClick = onClick)
        n == 1L -> Tag("내일 마감 · $md", Color(0xFFF79009), onClick = onClick)
        else -> Tag("~$md · D-$n", MaterialTheme.colorScheme.primary, onClick = onClick)
    }
}

@Composable
private fun ExportDialog(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val clip = LocalClipboardManager.current
    val text = remember { TaskStore.exportText(ctx) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("전체 일정 (To-do)") },
        text = {
            Box(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                SelectionContainer { Text(text, style = MaterialTheme.typography.bodyMedium) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                clip.setText(AnnotatedString(text))
                Toast.makeText(ctx, "전체 일정을 복사했어요", Toast.LENGTH_SHORT).show()
                onClose()
            }) { Text("복사") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = {
                    ctx.startActivity(Intent.createChooser(
                        Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "공유"))
                }) { Text("공유") }
                TextButton(onClick = onClose) { Text("닫기") }
            }
        }
    )
}

@Composable
private fun PermissionCard() {
    val ctx = LocalContext.current
    val v by TaskStore.version
    val issues = remember(v) { permissionIssues(ctx) }
    if (issues.isEmpty()) return
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
    ) {
        Column(Modifier.padding(14.dp)) {
            Text("알람이 제대로 울리려면 권한이 필요해요", style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onErrorContainer)
            issues.forEach { (label, intent) ->
                TextButton(onClick = { runCatching { ctx.startActivity(intent) } },
                    contentPadding = PaddingValues(horizontal = 0.dp)) { Text("$label 허용하기 →") }
            }
        }
    }
}

private fun permissionIssues(ctx: Context): List<Pair<String, Intent>> {
    val out = mutableListOf<Pair<String, Intent>>()
    val nm = ctx.getSystemService(NotificationManager::class.java)
    if (!nm.areNotificationsEnabled()) out += "알림" to Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
    if (Build.VERSION.SDK_INT >= 31 && !Scheduler.canExact(ctx)) out += "정확한 알람" to
        Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${ctx.packageName}"))
    if (Build.VERSION.SDK_INT >= 34 && !nm.canUseFullScreenIntent()) out += "잠금화면 알람" to
        Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:${ctx.packageName}"))
    return out
}

@Composable
private fun SettingsDialog(carryCount: Int, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val v by TaskStore.version
    val morning = remember(v) { TaskStore.morningTime(ctx) }
    val evening = remember(v) { TaskStore.eveningTime(ctx) }
    var confirmClear by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("설정") },
        text = {
            Column {
                SettingRow(Icons.Rounded.WbSunny, "아침 계획 알람", hm(morning.first, morning.second)) {
                    pickTime(ctx, morning.first, morning.second) { h, m ->
                        TaskStore.setMorningTime(ctx, h, m); Scheduler.scheduleAll(ctx)
                    }
                }
                SettingRow(Icons.Rounded.NightsStay, "저녁 체크 알람", hm(evening.first, evening.second)) {
                    pickTime(ctx, evening.first, evening.second) { h, m ->
                        TaskStore.setEveningTime(ctx, h, m); Scheduler.scheduleAll(ctx)
                    }
                }
                SettingRow(Icons.Rounded.Checklist, "지금 하루 체크하기", "") {
                    ctx.startActivity(Intent(ctx, CheckActivity::class.java)); onClose()
                }
                if (carryCount > 0) SettingRow(Icons.Rounded.DeleteSweep, "밀린 일 모두 삭제", "${carryCount}개") {
                    confirmClear = true
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("닫기") } }
    )
    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text("밀린 일 ${carryCount}개를 삭제할까요?") },
        confirmButton = {
            TextButton(onClick = { TaskStore.deleteCarryover(ctx); confirmClear = false }) {
                Text("삭제", color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("취소") } }
    )
}

@Composable
private fun SettingRow(icon: ImageVector, title: String, value: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onClick() }.padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(14.dp))
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        if (value.isNotEmpty()) Text(value, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
    }
}
