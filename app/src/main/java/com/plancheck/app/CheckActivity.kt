package com.plancheck.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate

private val DoneGreen = Color(0xFF12B76A)

/** 저녁 체크 화면: 남은 일 + 오늘 완료한 일을 했어요/못했어요로 체크 */
class CheckActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        Notifs.cancel(this, Notifs.ID_EVENING)
        setContent { PlanTheme { CheckScreen { finish() } } }
    }
}

@Composable
private fun CheckScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val today = TaskStore.today()
    // 화면을 연 시점의 목록을 고정 (체크해도 순서가 안 바뀌게)
    val list = remember { (TaskStore.open(ctx) + TaskStore.doneToday(ctx)).sortedWith(compareBy({ it.priority }, { it.date })) }
    val state = remember { mutableStateMapOf<Long, Boolean>().apply { list.filter { it.done }.forEach { put(it.id, true) } } }
    val doneN = state.values.count { it }
    val failN = state.values.count { !it }
    val restN = list.size - doneN - failN

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.background) {
                Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp)) {
                    if (failN + restN > 0) Muted("못한 일은 내일 아침 '밀린 일'로 다시 알려드려요", size = 12,
                        modifier = Modifier.padding(bottom = 8.dp, start = 4.dp))
                    Button(onClick = onClose, modifier = Modifier.fillMaxWidth().height(54.dp),
                        shape = RoundedCornerShape(16.dp)) { Text("체크 끝") }
                }
            }
        }
    ) { pad ->
        LazyColumn(
            Modifier.padding(pad).fillMaxSize(),
            contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Muted("오늘 하루 수고했어요", size = 14)
                Spacer(Modifier.height(2.dp))
                Text("오늘 한 일 체크", style = MaterialTheme.typography.headlineLarge)
                Spacer(Modifier.height(16.dp))
                SoftCard {
                    Row {
                        Stat("했어요", doneN, DoneGreen, Modifier.weight(1f))
                        Stat("못했어요", failN, Color(0xFFF04438), Modifier.weight(1f))
                        Stat("남음", restN, MaterialTheme.colorScheme.onSurfaceVariant, Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(12.dp))
                    ProgressLine(if (list.isEmpty()) 0f else doneN.toFloat() / list.size)
                }
                Spacer(Modifier.height(6.dp))
            }
            if (list.isEmpty()) item { SoftCard { Muted("체크할 일이 없어요. 오늘도 수고했어요!") } }
            items(list, key = { it.id }) { t ->
                val s = state[t.id]
                SoftCard(padding = 14) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PriorityChip(t.priority)
                        if (t.isCarry(today)) {
                            Spacer(Modifier.width(8.dp))
                            val d = LocalDate.parse(t.date)
                            Muted("밀림 · ${d.monthValue}/${d.dayOfMonth}부터", size = 12)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(t.text, style = MaterialTheme.typography.bodyLarge)
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Choice("했어요", Icons.Rounded.Check, s == true, DoneGreen, Modifier.weight(1f)) {
                            state[t.id] = true; TaskStore.setDone(ctx, t.id, true)
                        }
                        Choice("못했어요", Icons.Rounded.Close, s == false, Color(0xFFF04438), Modifier.weight(1f)) {
                            state[t.id] = false; TaskStore.setDone(ctx, t.id, false)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Stat(label: String, n: Int, color: Color, modifier: Modifier) {
    Column(modifier) {
        Text("$n", color = color, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Muted(label, size = 12)
    }
}

@Composable
private fun Choice(
    label: String, icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean, color: Color, modifier: Modifier, onClick: () -> Unit
) {
    Row(
        modifier.height(44.dp).clip(RoundedCornerShape(12.dp))
            .background(if (selected) color else MaterialTheme.colorScheme.surfaceVariant)
            .clickable { onClick() },
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
    }
}
