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
 * 底部「教务」板块（2026-12-28 用户口径：「在 app 底下加一个教务的板块，把空教室查询和成绩查询都放进去」）。
 *
 * 两段切换：空教室（实时问教务） / 成绩（更新课表时顺带读回的本机快照）。
 * 两页各自不再是完整页：`embedded = true` 时把它们的标题收掉，由这里统一出「教务」页头。
 */
@Composable
fun AcademicScreen(db: CampusDb, initialPane: Int = 0) {
    var pane by remember { mutableIntStateOf(initialPane) }   // 0 = 空教室，1 = 成绩

    Column(Modifier.fillMaxSize().pageSurface) {
        Column(Modifier.fillMaxWidth().padding(start = 22.dp, end = 22.dp, top = 44.dp, bottom = 8.dp)) {
            Text("教务", fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = C.txt)
            Spacer(Modifier.height(2.dp))
            Text("空教室查询 · 成绩单", fontSize = 11.5.sp, color = C.txt3)
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 22.dp)
                .background(C.card, RoundedCornerShape(14.dp))
                .border(1.dp, C.line, RoundedCornerShape(14.dp))
                .padding(4.dp),
        ) {
            PaneChip("空教室", pane == 0, Modifier.weight(1f)) { pane = 0 }
            PaneChip("成绩", pane == 1, Modifier.weight(1f)) { pane = 1 }
        }
        Spacer(Modifier.height(6.dp))
        Box(Modifier.weight(1f)) {
            when (pane) {
                0 -> RoomFreeScreen(db, embedded = true)
                else -> GradeScreen(db, embedded = true)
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
            fontSize = 13.sp,
            color = if (on) Color.White else C.txt2,
            fontWeight = if (on) FontWeight.Medium else FontWeight.Normal,
            maxLines = 1,
        )
    }
}
