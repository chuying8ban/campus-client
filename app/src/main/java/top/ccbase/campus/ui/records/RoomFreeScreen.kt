package top.ccbase.campus.ui.records

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
fun RoomFreeScreen(db: CampusDb, embedded: Boolean = false) {
    val today = remember { LocalDate.now() }
    var semesterStart by remember { mutableStateOf<String?>(null) }
    var weekOffset by remember { mutableIntStateOf(0) }              // 0 本周 · 1 下周
    var day by remember { mutableIntStateOf(today.dayOfWeek.value) } // 1=周一 … 7=周日
    var slot by remember { mutableIntStateOf(0) }                    // 0 全天 1 上午 2 下午 3 晚上
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var rooms by remember { mutableStateOf<List<FreeRoom>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    var bldFilter by remember { mutableStateOf<String?>(null) }   // null = 全部楼栋
    var typeFilter by remember { mutableStateOf<String?>(null) }  // null = 全部类型
    var catOpen by remember { mutableStateOf(false) }             // 分类卡默认收起
    var filterOpen by remember { mutableStateOf(false) }          // 时间筛选卡默认收起（太占空间，2026-12-28 用户要求）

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

    // 自动核对/自动续登跑完一次（revision 变）就重查：冷启动那一刻本机 cookie 可能还是过期的，
    // 空教室先查到 302 报「还没登录」，等后台续登成功后自动再问一次，不用用户来回点
    //（2026-12-28 用户：「教务 → 空教室 / 成绩 提示没登录」）。
    val authRev = top.ccbase.campus.ui.AutoCheckState.revision
    LaunchedEffect(week, day, slot, semesterStart, authRev) {
        if (semesterStart == null) return@LaunchedEffect
        loading = true
        error = null
        try {
            rooms = RoomFree.fetch(week, day, units)
            loaded = true
        } catch (e: Exception) {
            rooms = emptyList()
            error = if (e is RoomFree.NoSession && top.ccbase.campus.ui.AutoCheckState.running)
                "正在自动登录教务，稍等…" else e.message ?: "查询失败"
        } finally {
            loading = false
        }
    }

    val buildings = remember(rooms) { rooms.map { it.building.ifBlank { "其他" } }.distinct().sorted() }
    val roomTypes = remember(rooms) { rooms.map { it.roomType.trim() }.filter { it.isNotBlank() }.distinct().sorted() }
    val shown = remember(rooms, bldFilter, typeFilter) {
        rooms.filter {
            (bldFilter == null || it.building.ifBlank { "其他" } == bldFilter) &&
                (typeFilter == null || it.roomType.trim() == typeFilter)
        }
    }

    Column(Modifier.fillMaxSize().let { if (embedded) it else it.pageSurface }) {
        if (!embedded) {
            Column(Modifier.fillMaxWidth().padding(start = 22.dp, end = 22.dp, top = 44.dp, bottom = 10.dp)) {
                Text("空教室", fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = C.txt)
                Spacer(Modifier.height(3.dp))
                Text("教务实时数据 · 选好周、星期和时段就能看哪些教室空着", fontSize = 11.5.sp, color = C.txt3)
            }
        } else {
            Spacer(Modifier.height(4.dp))
        }
        // 时间筛选卡：默认收起成一行摘要（周次 · 星期 · 时段），点一下展开（2026-12-28 用户要求）
        val dayLabel = when {
            day == today.dayOfWeek.value -> "今天"
            day == today.plusDays(1).dayOfWeek.value -> "明天"
            else -> "周" + "一二三四五六日"[day - 1]
        }
        val slotLabel = when (slot) { 1 -> "上午"; 2 -> "下午"; 3 -> "晚上"; else -> "全天" }
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 22.dp)
                .background(C.card, RoundedCornerShape(16.dp))
                .border(1.dp, C.line, RoundedCornerShape(16.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Row(
                Modifier.fillMaxWidth().clickable { filterOpen = !filterOpen },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("时间", fontSize = 11.5.sp, color = C.txt3)
                Spacer(Modifier.width(8.dp))
                Text(
                    "第 $week 周 · $dayLabel · $slotLabel",
                    fontSize = 12.5.sp, color = C.txt2, maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                Text(if (filterOpen) "收起 ▴" else "筛选 ▾", fontSize = 11.5.sp, color = C.violet)
            }
            if (filterOpen) {
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("周次", fontSize = 11.5.sp, color = C.txt3, modifier = Modifier.width(34.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Chip("本周", weekOffset == 0) { weekOffset = 0 }
                        Chip("下周", weekOffset == 1) { weekOffset = 1 }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("时段", fontSize = 11.5.sp, color = C.txt3, modifier = Modifier.width(34.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Chip("全天", slot == 0) { slot = 0 }
                        Chip("上午", slot == 1) { slot = 1 }
                        Chip("下午", slot == 2) { slot = 2 }
                        Chip("晚上", slot == 3) { slot = 3 }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (d in 1..7) {
                        val label = when {
                            d == today.dayOfWeek.value -> "今天"
                            d == today.plusDays(1).dayOfWeek.value -> "明天"
                            else -> "周" + "一二三四五六日"[d - 1]
                        }
                        Chip(label, day == d, Modifier.weight(1f), compact = true) { day = d }
                    }
                }
            }
        }
        // 分类卡：默认收起成一行摘要（太占位置，2026-12-27 用户要求），点一下展开楼栋/类型筛选
        if (loaded && error == null && rooms.isNotEmpty() && (buildings.size > 1 || roomTypes.size > 1)) {
            val summary = buildString {
                append("楼栋：").append(bldFilter ?: "全部")
                if (roomTypes.size > 1) append(" · 类型：").append(typeFilter ?: "全部")
            }
            Column(
                Modifier.fillMaxWidth().padding(start = 22.dp, end = 22.dp, top = 10.dp)
                    .background(C.card, RoundedCornerShape(16.dp))
                    .border(1.dp, C.line, RoundedCornerShape(16.dp))
                    .clickable { catOpen = !catOpen }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("分类", fontSize = 11.5.sp, color = C.txt3)
                    Spacer(Modifier.width(8.dp))
                    Text(summary, fontSize = 12.5.sp, color = C.txt2, maxLines = 1,
                        modifier = Modifier.weight(1f))
                    Text(if (catOpen) "收起 ▴" else "筛选 ▾", fontSize = 11.5.sp, color = C.violet)
                }
                if (catOpen) {
                    if (buildings.size > 1) {
                        Spacer(Modifier.height(10.dp))
                        Text("楼栋", fontSize = 11.5.sp, color = C.txt3)
                        Spacer(Modifier.height(6.dp))
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Chip("全部", bldFilter == null) { bldFilter = null }
                            buildings.forEach { b -> Chip(b, bldFilter == b) { bldFilter = b } }
                        }
                    }
                    if (roomTypes.size > 1) {
                        Spacer(Modifier.height(10.dp))
                        Text("教室类型", fontSize = 11.5.sp, color = C.txt3)
                        Spacer(Modifier.height(6.dp))
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Chip("全部", typeFilter == null) { typeFilter = null }
                            roomTypes.forEach { t -> Chip(t, typeFilter == t) { typeFilter = t } }
                        }
                    }
                }
            }
        }
        // 结果概要
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    "第 $week 周 · 周" + "一二三四五六日"[day - 1] + " · " +
                        listOf("全天没课", "上午 1-5 节空", "下午 6-9 节空", "晚上 10-12 节空")[slot],
                    fontSize = 13.sp, color = C.txt, fontWeight = FontWeight.Medium,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    when {
                        loading -> "正在查教务…"
                        error != null -> "查询失败"
                        loaded -> if (shown.isEmpty()) "这个时段没有符合条件的空教室" else "按楼栋分组 · 可用上面的楼栋/类型筛选"
                        else -> " "
                    },
                    fontSize = 11.5.sp, color = if (error != null) C.red else C.txt3,
                )
            }
            if (loaded && error == null) {
                Text(
                    "${shown.size} 间", fontSize = 12.sp, color = C.violet, style = Digits,
                    modifier = Modifier.background(C.violet.copy(alpha = 0.14f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }
        when {
            loading -> Box(Modifier.fillMaxWidth().padding(top = 30.dp), contentAlignment = Alignment.Center) {
                Text("正在查教务…", fontSize = 13.sp, color = C.txt3)
            }
            error != null -> Column(
                Modifier.fillMaxWidth().padding(horizontal = 22.dp)
                    .background(C.card, RoundedCornerShape(14.dp))
                    .border(1.dp, C.line, RoundedCornerShape(14.dp))
                    .padding(14.dp),
            ) {
                Text(error!!, fontSize = 13.sp, lineHeight = 20.sp, color = C.red)
                Spacer(Modifier.height(8.dp))
                Text("可能还没登录教务：去「课表 → 更新课表」登录一下，再回来点这一栏。", fontSize = 11.5.sp, lineHeight = 18.sp, color = C.txt3)
            }
            loaded && shown.isEmpty() -> Box(
                Modifier.fillMaxWidth().padding(top = 30.dp), contentAlignment = Alignment.Center,
            ) {
                Text("这个时段没有空教室，换个时段或换天试试。", fontSize = 13.sp, color = C.txt3)
            }
            else -> {
                val groups = shown.groupBy { it.building.ifBlank { "其他" } }.toList().sortedBy { it.first }
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 22.dp, end = 22.dp, bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    groups.forEach { (building, list) ->
                        item(key = "h-$building") {
                            Text(
                                "$building · ${list.size} 间",
                                fontSize = 12.sp, color = C.txt2, fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
                            )
                        }
                        list.sortedWith(compareBy({ it.roomType }, { it.name })).forEach { r ->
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
        Modifier.fillMaxWidth()
            .background(C.card, RoundedCornerShape(12.dp))
            .border(1.dp, C.line, RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 11.dp),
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
                Text(sub, fontSize = 11.5.sp, color = C.txt3)
            }
        }
        Text(
            "空", fontSize = 11.5.sp, color = C.green, fontWeight = FontWeight.Medium,
            modifier = Modifier.background(C.green.copy(alpha = 0.14f), RoundedCornerShape(8.dp))
                .padding(horizontal = 8.dp, vertical = 3.dp),
        )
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
