package top.ccbase.campus.ui.records

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.ccbase.campus.data.local.CampusDb
import top.ccbase.campus.ui.theme.C
import top.ccbase.campus.ui.theme.pageSurface

/**
 * 底部「校园」板块（2026-12-28 用户口径：「把底下教务改成校园，空教室和成绩不动，
 * 把到梦空间和校园通知放进去」）。
 *
 * 四段切换：空教室（实时问教务） / 成绩（本机快照） / 到梦空间（二课） / 校园通知（官网公告）。
 * 两页各自不再是完整页：`embedded = true` 时把它们的标题收掉，由这里统一出「教务」页头。
 */
@Composable
fun AcademicScreen(db: CampusDb, initialPane: Int = 0) {
    var pane by remember { mutableIntStateOf(initialPane) }   // 0 = 空教室，1 = 成绩

    Column(Modifier.fillMaxSize().pageSurface) {
        Column(Modifier.fillMaxWidth().padding(start = 22.dp, end = 22.dp, top = 44.dp, bottom = 8.dp)) {
            Text("校园", fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = C.txt)
            Spacer(Modifier.height(2.dp))
            Text("空教室 · 成绩 · 到梦空间 · 校园通知", fontSize = 11.5.sp, color = C.txt3)
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 22.dp)
                .background(C.card, RoundedCornerShape(14.dp))
                .border(1.dp, C.line, RoundedCornerShape(14.dp))
                .padding(4.dp),
        ) {
            PaneChip("空教室", pane == 0, Modifier.weight(1f)) { pane = 0 }
            PaneChip("成绩", pane == 1, Modifier.weight(1f)) { pane = 1 }
            PaneChip("到梦空间", pane == 2, Modifier.weight(1f)) { pane = 2 }
            PaneChip("校园通知", pane == 3, Modifier.weight(1f)) { pane = 3 }
        }
        Spacer(Modifier.height(6.dp))
        Box(Modifier.weight(1f)) {
            when (pane) {
                0 -> RoomFreeScreen(db, embedded = true)
                1 -> GradeScreen(db, embedded = true)
                2 -> DreamScreen(embedded = true)
                else -> NoticesScreen(embedded = true)
            }
        }
    }
}

@Composable
private fun PaneChip(
    text: String,
    on: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .background(if (on) C.violet else Color.Transparent, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            fontSize = 12.5.sp,
            color = if (on) Color.White else C.txt2,
            fontWeight = if (on) FontWeight.Medium else FontWeight.Normal,
            maxLines = 1,
        )
    }
}
