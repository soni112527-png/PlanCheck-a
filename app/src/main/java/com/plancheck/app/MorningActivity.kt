package com.plancheck.app

import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** 아침 화면: 밀린 일 읽어주기 → 음성으로 오늘 할 일 → 우선순위 정리 → 저장 */
class MorningActivity : ComponentActivity() {
    companion object { const val EXTRA_MANUAL = "manual" }

    private var tts: TextToSpeech? = null
    private val listenSignal = mutableStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        Notifs.cancel(this, Notifs.ID_MORNING)
        val manual = intent.getBooleanExtra(EXTRA_MANUAL, false)
        if (savedInstanceState == null && !manual) speakIntro()

        setContent {
            PlanTheme {
                MorningScreen(
                    listenSignal = listenSignal.value,
                    onDone = {
                        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP))
                        finish()
                    }
                )
            }
        }
    }

    private fun speakIntro() {
        val carry = TaskStore.carryover(this)
        val msg = buildString {
            append("좋은 아침이에요. ")
            if (carry.isNotEmpty()) {
                append("밀린 일이 ${carry.size}개 있어요. ")
                append(carry.take(5).joinToString(", ") { it.text }); append(". ")
            }
            append("오늘 할 일을 말씀해 주세요.")
        }
        tts = TextToSpeech(this) { status ->
            val e = tts
            if (status != TextToSpeech.SUCCESS || e == null) { runOnUiThread { listenSignal.value++ }; return@TextToSpeech }
            e.setLanguage(Locale.KOREAN)
            e.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) {}
                override fun onDone(id: String?) { runOnUiThread { listenSignal.value++ } }
                @Deprecated("Deprecated in Java")
                override fun onError(id: String?) { runOnUiThread { listenSignal.value++ } }
            })
            e.speak(msg, TextToSpeech.QUEUE_FLUSH, null, "intro")
        }
    }

    override fun onDestroy() { tts?.shutdown(); super.onDestroy() }
}

private class Draft(text: String, priority: Int) {
    var text by mutableStateOf(text)
    var priority by mutableStateOf(priority)
    val key = System.nanoTime()
}

@Composable
private fun MorningScreen(listenSignal: Int, onDone: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val carry = remember { TaskStore.carryover(ctx) }
    val drafts = remember { mutableStateListOf<Draft>() }

    val speech = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val spoken = r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!spoken.isNullOrBlank()) {
            val items = PlanParser.parse(spoken)
            if (items.isEmpty()) drafts.add(Draft(spoken.trim(), 2))
            else items.forEach { drafts.add(Draft(it.text, it.priority)) }
        }
    }
    val listen = {
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ko-KR")
            .putExtra(RecognizerIntent.EXTRA_PROMPT, "오늘 할 일을 말해주세요")
            .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 3000L)
        try { speech.launch(i) } catch (e: Exception) {
            Toast.makeText(ctx, "음성 인식을 쓸 수 없어요. 직접 추가해 주세요.", Toast.LENGTH_LONG).show()
        }
    }
    LaunchedEffect(listenSignal) { if (listenSignal > 0) listen() }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.background) {
                Row(
                    Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(onClick = onDone, modifier = Modifier.height(54.dp), shape = RoundedCornerShape(16.dp)) {
                        Text("건너뛰기")
                    }
                    val valid = drafts.filter { it.text.isNotBlank() }
                    Button(
                        onClick = {
                            valid.forEach { TaskStore.add(ctx, it.text, it.priority) }
                            Toast.makeText(ctx, "${valid.size}개 저장했어요", Toast.LENGTH_SHORT).show()
                            onDone()
                        },
                        enabled = valid.isNotEmpty(),
                        modifier = Modifier.weight(1f).height(54.dp), shape = RoundedCornerShape(16.dp)
                    ) { Text(if (valid.isEmpty()) "저장" else "${valid.size}개 저장하기") }
                }
            }
        }
    ) { pad ->
        Column(
            Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 20.dp)
        ) {
            Muted(LocalDate.now().format(DateTimeFormatter.ofPattern("M월 d일 EEEE", Locale.KOREAN)), size = 14)
            Spacer(Modifier.height(2.dp))
            Text("좋은 아침이에요", style = MaterialTheme.typography.headlineLarge)

            if (carry.isNotEmpty()) {
                SectionTitle("밀린 일 ${carry.size}개 · 오늘 목록에 그대로 이어져요")
                SoftCard {
                    carry.take(6).forEachIndexed { i, t ->
                        if (i > 0) Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(Pri.color(t.priority)))
                            Spacer(Modifier.width(10.dp))
                            Text(t.text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        }
                    }
                    if (carry.size > 6) { Spacer(Modifier.height(8.dp)); Muted("외 ${carry.size - 6}개") }
                }
            }

            Spacer(Modifier.height(28.dp))
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier.size(104.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer)
                        .clickable { listen() },
                    contentAlignment = Alignment.Center
                ) {
                    Box(Modifier.size(78.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
                        contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Mic, "말하기", tint = Color.White, modifier = Modifier.size(36.dp))
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(if (drafts.isEmpty()) "눌러서 오늘 할 일을 말해주세요" else "더 말하기",
                    style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text("예) 보고서 작성 중요, 메일 회신하고 팀 회의 준비, 시간 되면 은행 가기",
                    fontSize = 13.sp, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            if (drafts.isNotEmpty()) {
                SectionTitle("오늘 추가할 일 · 칩을 눌러 우선순위 변경")
                drafts.sortedBy { it.priority }.forEach { d ->
                    key(d.key) {
                        SoftCard(padding = 0, modifier = Modifier.padding(bottom = 8.dp)) {
                            Row(Modifier.padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                PriorityChip(d.priority) { d.priority = Pri.next(d.priority) }
                                Spacer(Modifier.width(10.dp))
                                BasicTextField(
                                    value = d.text, onValueChange = { d.text = it },
                                    textStyle = TextStyle(fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurface),
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                    modifier = Modifier.weight(1f).padding(vertical = 10.dp)
                                )
                                IconButton(onClick = { drafts.remove(d) }) {
                                    Icon(Icons.Rounded.Close, "빼기", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
            TextButton(onClick = { drafts.add(Draft("", 2)) }) {
                Icon(Icons.Rounded.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("직접 입력")
            }
        }
    }
}
