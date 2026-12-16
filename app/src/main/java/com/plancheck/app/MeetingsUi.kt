package com.plancheck.app

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.speech.SpeechRecognizer
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

val RecordRed = Color(0xFFE5484D)

/** 회의 녹음(연속 받아쓰기) 상태를 들고 있는 컨트롤러 — 탭을 바꿔도 녹음 유지 */
class RecordingController(private val act: Activity) {
    var recording by mutableStateOf(false); private set
    var finishing by mutableStateOf(false); private set
    var text by mutableStateOf(""); private set
    var partial by mutableStateOf(""); private set
    var startedAt by mutableStateOf(0L); private set
    private var recorder: MeetingRecorder? = null

    fun start() {
        if (!SpeechRecognizer.isRecognitionAvailable(act)) {
            Toast.makeText(act, "이 폰에서 음성 인식을 쓸 수 없어요 (Google 앱 확인)", Toast.LENGTH_LONG).show(); return
        }
        text = ""; partial = ""
        startedAt = System.currentTimeMillis()
        recorder = MeetingRecorder(act,
            onPartial = { partial = it },
            onFinal = {
                text = (if (text.isEmpty()) "" else "$text ") + it.trim()
                partial = ""
                MeetingStore.saveDraft(act, startedAt, text)
            },
            onFatal = { msg ->
                Toast.makeText(act, msg, Toast.LENGTH_LONG).show()
                recorder = null; recording = false
                act.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            })
        recorder?.start()
        recording = true
        act.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    fun stop(onSaved: (Long?) -> Unit) {
        val r = recorder ?: return
        finishing = true
        r.stop {
            recorder = null; recording = false; finishing = false
            act.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            onSaved(save())
        }
    }

    private fun save(): Long? {
        val full = (text + " " + partial).trim()
        partial = ""
        MeetingStore.clearDraft(act)
        if (full.isEmpty()) {
            Toast.makeText(act, "받아쓴 내용이 없어서 저장하지 않았어요", Toast.LENGTH_SHORT).show(); return null
        }
        val id = System.currentTimeMillis()
        MeetingStore.add(act, Meeting(
            id = id,
            title = "회의 " + SimpleDateFormat("M/d HH:mm", Locale.KOREAN).format(Date(startedAt)),
            startedAt = startedAt,
            durationSec = (System.currentTimeMillis() - startedAt) / 1000,
            transcript = full
        ))
        return id
    }

    fun saveIfRecording() {
        if (recorder == null) return
        recorder?.stop {}; recorder = null; recording = false
        save()
    }

    fun recoverDraft() {
        val (at, t) = MeetingStore.draft(act) ?: return
        MeetingStore.clearDraft(act)
        if (t.isBlank()) return
        MeetingStore.add(act, Meeting(System.currentTimeMillis(), "회의 (복구됨)", at,
            (System.currentTimeMillis() - at) / 1000, t))
        Toast.makeText(act, "중간에 끊긴 회의 받아쓰기를 복구했어요", Toast.LENGTH_LONG).show()
    }
}

fun openMeeting(act: Activity, id: Long, auto: Boolean) {
    act.startActivity(Intent(act, MeetingActivity::class.java)
        .putExtra(MeetingActivity.EXTRA_ID, id).putExtra(MeetingActivity.EXTRA_AUTO, auto))
}

@Composable
fun MeetingsScreen(rec: RecordingController) {
    val ctx = LocalContext.current
    val act = ctx as Activity
    val v by MeetingStore.version
    val meetings = remember(v) { MeetingStore.all(ctx) }
    val hasKey = remember(v) { MeetingStore.apiKey(ctx).isNotEmpty() }
    var keyDialog by remember { mutableStateOf(false) }

    val micPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) rec.start() else Toast.makeText(ctx, "녹음하려면 마이크 권한이 필요해요", Toast.LENGTH_LONG).show()
    }
    val startRec = {
        if (ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) rec.start()
        else micPerm.launch(Manifest.permission.RECORD_AUDIO)
    }

    LazyColumn(
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Muted("녹음하고 끄면 회의록으로 정리해요", size = 14)
            Spacer(Modifier.height(2.dp))
            Text("회의록", style = MaterialTheme.typography.headlineLarge)
            Spacer(Modifier.height(6.dp))
        }

        item {
            if (rec.recording || rec.finishing) RecordingCard(rec) { rec.stop { id -> if (id != null) openMeeting(act, id, true) } }
            else IdleRecordCard(onStart = startRec)
        }

        item {
            SoftCard(padding = 0) {
                Row(
                    Modifier.clickable { keyDialog = true }.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.AutoAwesome, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("앱에서 자동 요약", style = MaterialTheme.typography.titleMedium)
                        Muted(if (hasKey) "켜짐 · 녹음을 끄면 바로 회의록이 만들어져요"
                              else "꺼짐 · Claude 앱으로 보내서 요약해요 (API 키 넣으면 자동)", size = 12)
                    }
                    Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        item { SectionTitle("지난 회의록 ${meetings.size}") }
        if (meetings.isEmpty()) item { SoftCard { Muted("아직 녹음한 회의가 없어요.") } }
        items(meetings, key = { it.id }) { m -> MeetingCard(m) { openMeeting(act, m.id, false) } }
    }

    if (keyDialog) TextDialog(
        title = "Claude API 키",
        initial = MeetingStore.apiKey(ctx),
        hint = "sk-ant-...",
        message = "console.anthropic.com 에서 발급한 키를 넣으면 녹음이 끝나자마자 앱이 회의록을 만들어요. " +
            "API 사용료는 구독과 별도로 나가요. 비우면 자동 요약이 꺼져요.",
        onDismiss = { keyDialog = false }
    ) { MeetingStore.setApiKey(ctx, it); keyDialog = false }
}

@Composable
private fun IdleRecordCard(onStart: () -> Unit) {
    SoftCard(padding = 24) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier.size(92.dp).clip(CircleShape).background(RecordRed.copy(alpha = 0.12f))
                    .clickable { onStart() },
                contentAlignment = Alignment.Center
            ) {
                Box(Modifier.size(68.dp).clip(CircleShape).background(RecordRed), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Mic, "녹음 시작", tint = Color.White, modifier = Modifier.size(32.dp))
                }
            }
            Spacer(Modifier.height(14.dp))
            Text("녹음 시작", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Text("정지하면 요약 · 결정 사항 · 할 일로 정리해요", textAlign = TextAlign.Center,
                fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun RecordingCard(rec: RecordingController, onStop: () -> Unit) {
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(rec.recording) { while (rec.recording) { now = System.currentTimeMillis(); delay(1000) } }
    val s = ((now - rec.startedAt) / 1000).coerceAtLeast(0)
    val pulse = rememberInfiniteTransition(label = "pulse")
    val a by pulse.animateFloat(0.25f, 1f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "a")
    val scroll = rememberScrollState()
    LaunchedEffect(rec.text, rec.partial) { scroll.animateScrollTo(scroll.maxValue) }

    SoftCard(padding = 20) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).alpha(a).clip(CircleShape).background(RecordRed))
            Spacer(Modifier.width(8.dp))
            Text(if (rec.finishing) "마무리하는 중…" else "녹음 중", color = RecordRed, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            Text("%02d:%02d:%02d".format(s / 3600, (s / 60) % 60, s % 60),
                fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(14.dp))
        Box(
            Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 260.dp).clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant).padding(14.dp)
        ) {
            Column(Modifier.verticalScroll(scroll)) {
                if (rec.text.isEmpty() && rec.partial.isEmpty()) Muted("듣고 있어요… 말을 시작하세요")
                if (rec.text.isNotEmpty()) Text(rec.text, style = MaterialTheme.typography.bodyLarge)
                if (rec.partial.isNotEmpty()) Text(rec.partial, style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(14.dp))
        Button(
            onClick = onStop, enabled = !rec.finishing,
            colors = ButtonDefaults.buttonColors(containerColor = RecordRed),
            modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(14.dp)
        ) {
            Icon(Icons.Rounded.Stop, null); Spacer(Modifier.width(6.dp)); Text("정지하고 회의록 만들기")
        }
        Spacer(Modifier.height(8.dp))
        Muted("화면을 켠 채로 이 앱을 띄워두세요. 다른 앱으로 가면 받아쓰기가 멈출 수 있어요.", size = 12)
    }
}

@Composable
private fun MeetingCard(m: Meeting, onClick: () -> Unit) {
    val preview = remember(m.summary) {
        m.summary.lineSequence().filterNot { it.trim().startsWith("제목") }
            .joinToString(" ").replace("■", "").replace(Regex("\\s+"), " ").trim()
    }
    SoftCard(padding = 0) {
        Column(Modifier.clickable { onClick() }.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Muted("${m.dateLabel()} · ${m.durationLabel()}", size = 12, modifier = Modifier.weight(1f))
                if (m.summary.isEmpty()) Text("요약 전", fontSize = 11.sp, color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.primaryContainer).padding(horizontal = 8.dp, vertical = 2.dp))
            }
            Spacer(Modifier.height(4.dp))
            Text(m.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            Text(
                if (preview.isNotEmpty()) preview else m.transcript,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, lineHeight = 19.sp,
                textAlign = TextAlign.Start
            )
        }
    }
}
