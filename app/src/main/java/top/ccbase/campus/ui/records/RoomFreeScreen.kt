package top.ccbase.campus.ui.records

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.ccbase.campus.data.local.CampusDb
import top.ccbase.campus.domain.weekNo
import top.ccbase.campus.school.FreeRoom
import top.ccbase.campus.school.RoomFree
import top.ccbase.campus.ui.theme.C
import top.ccbase.campus.ui.theme.Digits
import top.ccbase.campus.ui.theme.pageSurface

/**
 * 空教室查询：挑一天 + 一个时段，问教务「这几节课哪些教室空着」。
 *
 * 数据实时来自教务（[RoomFree]），不是快照；会话用的是内置浏览器登录留下的 Cookie，
 * 没登录过就提示去「课表 → 更新课表」。
 */
@Composable
fun RoomFreeScreen(db: CampusDb) {
    val today = remember { LocalDate.now() }
    var semesterStart by remember { mutableStateOf<String?>(null) }
    var weekOffset by remember { mutableIntStateOf(0) }              // 0 本周 · 1 下周
    var day by remember { mutableIntStateOf(today.dayOfWeek.value) } // 1=周一 … 7=周日
    var slot by remember { mutableIntStateOf(0) }                    // 0 全天 1 上午 2 下午 3 晚上
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var rooms by remember { mutableStateOf<List<FreeRoom>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        semesterStart = withContext(Dispatchers.IO) { db.dao().metaGet("semester_start") } ?: "2026-08-31"
    }

    val thisWeek = weekNo(semesterStart ?: "2026-08-31", today).coerceAtLeast(1)
    val week = thisWeek + weekOffset
    val units = when (slot) {
        1 -> RoomFree.MORNING
        2 -> RoomFree.AFTERNOON
        3 -> RoomFree.EVENING
        else -> RoomFree.ALL
    }

    LaunchedEffect(week, day, slot, semesterStart) {
        if (semesterStart == null) return@LaunchedEffect
        loading = true
        error = null
        try {
            rooms = RoomFree.fetch(week, day, units)
            loaded = true
        } catch (e: Exception) {
            rooms = emptyList()
            error = e.message ?: "查询失败"
        } finally {
            loading = false
        }
    }

    Column(Modifier.fillMaxSize().pageSurface) {
        // 顶部留出悬浮「‹ 返回」的位置，和考试/成绩页一致
        Row(
            Modifier.fillMaxWidth().padding(start = 22.dp, end = 22.dp, top = 44.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("空教室", fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = C.txt)
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                .padding(horizontal = 22.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Chip("本周", weekOffset == 0) { weekOffset = 0 }
            Chip("下周", weekOffset == 1) { weekOffset = 1 }
            Spacer(Modifier.width(6.dp))
            Chip("全天", slot == 0) { slot = 0 }
            Chip("上午", slot == 1) { slot = 1 }
            Chip("下午", slot == 2) { slot = 2 }
            Chip("晚上", slot == 3) { slot = 3 }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            for (d in 1..7) {
                val label = when {
                    d == today.dayOfWeek.value -> "今天"
                    d == today.plusDays(1).dayOfWeek.value -> "明天"
                    else -> "周" + "一二三四五六日"[d - 1]
                }
                Chip(label, day == d, Modifier.weight(1f), compact = true) { day = d }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "第 $week 周 · 周" + "一二三四五六日"[day - 1] + " · " +
                    listOf("全天没课", "上午 1-5 节空", "下午 6-9 节空", "晚上 10-12 节空")[slot],
                fontSize = 12.sp, color = C.txt2,
            )
            Spacer(Modifier.weight(1f))
            if (!loading && error == null && loaded) {
                Text("${rooms.size} 间", fontSize = 12.sp, color = C.txt2, style = Digits)
            }
        }
        when {
            loading -> Text("正在查教务…", fontSize = 13.sp, color = C.txt3, modifier = Modifier.padding(22.dp))
            error != null -> Column(Modifier.padding(22.dp)) {
                Text(error!!, fontSize = 13.sp, lineHeight = 20.sp, color = C.red)
            }
            loaded && rooms.isEmpty() -> Text("这个时段没有符合条件的空教室。", fontSize = 13.sp, color = C.txt3, modifier = Modifier.padding(22.dp))
            else -> {
                val groups = rooms.groupBy { it.building.ifBlank { "其他" } }.toList().sortedBy { it.first }
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 22.dp, end = 22.dp, bottom = 28.dp),
                ) {
                    groups.forEach { (building, list) ->
                        item(key = "h-$building") {
                            Text(
                                "$building · ${list.size} 间",
                                fontSize = 12.sp, color = C.txt2, fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(top = 12.dp, bottom = 2.dp),
                            )
                        }
                        list.sortedBy { it.name }.forEach { r ->
                            item(key = "${building}-${r.name}-${r.roomType}") { RoomRow(r) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RoomRow(r: FreeRoom) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(r.name, fontSize = 15.sp, color = C.txt, fontWeight = FontWeight.Medium)
            val sub = listOfNotNull(
                r.roomType.takeIf { it.isNotBlank() },
                r.seats?.let { "$it 座" },
            ).joinToString(" · ")
            if (sub.isNotBlank()) {
                Spacer(Modifier.height(3.dp))
                Text(sub, fontSize = 11.sp, color = C.txt3)
            }
        }
    }
}

@Composable
private fun Chip(
    text: String,
    on: Boolean,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .background(
                if (on) C.violet else C.card,
                RoundedCornerShape(16.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = if (compact) 2.dp else 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            fontSize = if (compact) 12.sp else 13.sp,
            color = if (on) Color.White else C.txt2,
            fontWeight = if (on) FontWeight.Medium else FontWeight.Normal,
            maxLines = 1,
        )
    }
}
