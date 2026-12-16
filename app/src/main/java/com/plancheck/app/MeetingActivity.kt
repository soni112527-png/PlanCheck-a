package com.plancheck.app

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

class MeetingActivity : ComponentActivity() {
    companion object {
        const val EXTRA_ID = "meeting_id"
        const val EXTRA_AUTO = "auto_summarize"
    }

    private val busy = mutableStateOf(false)
    private val error = mutableStateOf<String?>(null)
    private var id = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        id = intent.getLongExtra(EXTRA_ID, 0L)
        val m = MeetingStore.get(this, id)
        if (savedInstanceState == null && intent.getBooleanExtra(EXTRA_AUTO, false) &&
            m != null && m.summary.isEmpty() && MeetingStore.apiKey(this).isNotEmpty()
        ) summarize()
        setContent {
            PlanTheme {
                MeetingScreen(id, busy.value, error.value, onBack = { finish() }, onSummarize = { summarize() })
            }
        }
    }

    private fun summarize() {
        val m = MeetingStore.get(this, id) ?: return
        val key = MeetingStore.apiKey(this)
        busy.value = true; error.value = null
        Thread {
            val r = runCatching { Summarizer.summarize(key, m) }
            runOnUiThread {
                busy.value = false
                r.onSuccess { s ->
                    MeetingStore.update(this, id) { mm ->
                        mm.summary = s
                        Summarizer.titleOf(s)?.let { t -> mm.title = t }
                    }
                }.onFailure { e -> error.value = (e.message ?: "요약 실패") + " · 인터넷 연결과 API 키를 확인해 주세요" }
            }
        }.start()
    }
}

private fun copy(ctx: Context, text: String) {
    ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("회의록", text))
    Toast.makeText(ctx, "복사했어요", Toast.LENGTH_SHORT).show()
}

private fun sendToClaude(ctx: Context, m: Meeting) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, Summarizer.prompt(m))
    try {
        ctx.startActivity(Intent(send).setPackage("com.anthropic.claude"))
    } catch (e: ActivityNotFoundException) {
        ctx.startActivity(Intent.createChooser(send, "요약할 앱 선택"))
    }
    Toast.makeText(ctx, "Claude 답변을 복사해 와서 '붙여넣기'로 저장하세요", Toast.LENGTH_LONG).show()
}

@Composable
private fun MeetingScreen(id: Long, busy: Boolean, error: String?, onBack: () -> Unit, onSummarize: () -> Unit) {
    val ctx = LocalContext.current
    val v by MeetingStore.version
    val m = remember(v) { MeetingStore.get(ctx, id) }
    val hasKey = remember(v) { MeetingStore.apiKey(ctx).isNotEmpty() }
    var renaming by remember { mutableStateOf(false) }
    var pasting by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var showAll by remember { mutableStateOf(false) }

    if (m == null) { LaunchedEffect(Unit) { onBack() }; return }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { pad ->
        Column(
            Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.Rounded.ArrowBack, "뒤로") }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { deleting = true }) {
                    Icon(Icons.Rounded.DeleteOutline, "삭제", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Muted("${m.dateLabel()} · ${m.durationLabel()}", size = 13)
            Spacer(Modifier.height(4.dp))
            Text(m.title, style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.clickable { renaming = true })

            SectionTitle("회의록")
            SoftCard {
                when {
                    busy -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp)
                        Spacer(Modifier.width(12.dp))
                        Text("Claude가 정리하는 중… (보통 10~40초)")
                    }
                    m.summary.isNotEmpty() -> SelectionContainer {
                        Text(m.summary, style = MaterialTheme.typography.bodyLarge)
                    }
                    else -> Muted(
                        if (hasKey) "아직 정리하지 않았어요. 아래 버튼으로 회의록을 만들어 보세요."
                        else "아래 'Claude 앱으로 보내기'를 누르면 Claude가 회의록으로 정리해줘요. " +
                            "답변을 복사해서 '붙여넣기'로 저장하면 여기에 보관돼요.",
                        size = 14
                    )
                }
                if (error != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(error, color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
                }
            }

            Spacer(Modifier.height(12.dp))
            if (!busy) {
                if (hasKey) {
                    Button(onClick = onSummarize, modifier = Modifier.fillMaxWidth().height(52.dp),
                        shape = RoundedCornerShape(14.dp)) {
                        Icon(Icons.Rounded.AutoAwesome, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                        Text(if (m.summary.isEmpty()) "회의록 만들기" else "다시 정리하기")
                    }
                } else {
                    Button(onClick = { sendToClaude(ctx, m) }, modifier = Modifier.fillMaxWidth().height(52.dp),
                        shape = RoundedCornerShape(14.dp)) {
                        Icon(Icons.Rounded.Send, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                        Text("Claude 앱으로 보내 정리하기")
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Action(Icons.Rounded.ContentPaste, "붙여넣기", Modifier.weight(1f)) { pasting = true }
                    Action(Icons.Rounded.ContentCopy, "복사", Modifier.weight(1f)) {
                        copy(ctx, m.summary.ifEmpty { m.transcript })
                    }
                    Action(Icons.Rounded.Share, "공유", Modifier.weight(1f)) {
                        ctx.startActivity(Intent.createChooser(
                            Intent(Intent.ACTION_SEND).setType("text/plain")
                                .putExtra(Intent.EXTRA_SUBJECT, m.title)
                                .putExtra(Intent.EXTRA_TEXT, m.title + "\n\n" + m.summary.ifEmpty { m.transcript }),
                            "회의록 공유"))
                    }
                    if (hasKey) Action(Icons.Rounded.Send, "Claude", Modifier.weight(1f)) { sendToClaude(ctx, m) }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionTitle("전체 받아쓰기", Modifier.weight(1f))
                TextButton(onClick = { copy(ctx, m.transcript) }) { Text("복사") }
            }
            SoftCard {
                SelectionContainer {
                    Text(
                        m.transcript, style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = if (showAll) Int.MAX_VALUE else 8
                    )
                }
                if (m.transcript.length > 300) TextButton(onClick = { showAll = !showAll },
                    contentPadding = PaddingValues(0.dp)) { Text(if (showAll) "접기" else "더 보기") }
            }
            Spacer(Modifier.height(32.dp))
        }
    }

    if (renaming) TextDialog("제목", m.title, onDismiss = { renaming = false }) { t ->
        if (t.isNotBlank()) MeetingStore.update(ctx, id) { it.title = t.trim() }; renaming = false
    }
    if (pasting) TextDialog("회의록 붙여넣기", m.summary, hint = "Claude가 정리한 회의록", singleLine = false,
        onDismiss = { pasting = false }) { s ->
        MeetingStore.update(ctx, id) { mm ->
            mm.summary = s.trim()
            Summarizer.titleOf(s)?.let { t -> mm.title = t }
        }
        pasting = false
    }
    if (deleting) AlertDialog(
        onDismissRequest = { deleting = false },
        title = { Text("이 회의록을 삭제할까요?") },
        confirmButton = {
            TextButton(onClick = { MeetingStore.delete(ctx, id); deleting = false; onBack() }) {
                Text("삭제", color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = { deleting = false }) { Text("취소") } }
    )
}

@Composable
private fun Action(icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = modifier.height(64.dp), shape = RoundedCornerShape(14.dp),
        contentPadding = PaddingValues(4.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, null, Modifier.size(20.dp))
            Spacer(Modifier.height(2.dp))
            Text(label, fontSize = 12.sp)
        }
    }
}
