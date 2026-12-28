package top.ccbase.campus.ui.today

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.ccbase.campus.data.local.CampusDb
import top.ccbase.campus.school.SchoolRecordsCache
import top.ccbase.campus.ui.theme.C
import top.ccbase.campus.ui.theme.Digits
import top.ccbase.campus.widget.WidgetPin

/**
 * 今日页底部的两块"顺手"：考试倒计时、把小组件放上桌面。
 *
 * 为什么放在**今天**这一页的最后：这两个都是"今天会用到一次"的信息 ——
 * 考试还有几天、桌面能不能一眼看到课。它们都不该占顶部的位置，
 * 也不该像弹窗那样打断人；翻到底看见就够了。
 */
@Composable
fun ExamStrip(db: CampusDb, onOpen: () -> Unit) {
    var next by remember { mutableStateOf<Pair<String, String?>?>(null) }
    var loaded by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val records = withContext(Dispatchers.IO) { SchoolRecordsCache.load(db) }
        val today = LocalDate.now()
        val e = records?.nextExam(today)
        val days = e?.daysFrom(today)
        next = e?.let { exam ->
            val head = when (days) {
                null -> "有一场考试"
                0L -> "今天就考试"
                1L -> "明天考试"
                else -> "还有 $days 天考试"
            }
            head to listOfNotNull(exam.name, exam.time, exam.room?.let { "考场 $it" }).joinToString(" · ")
        }
        loaded = true
    }

    if (!loaded) return
    val n = next ?: return
    Column(
        Modifier.fillMaxWidth().padding(top = 18.dp)
            .background(C.card, RoundedCornerShape(14.dp))
            .clickable { onOpen() }
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(n.first, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = C.amber, style = Digits)
            Spacer(Modifier.weight(1f))
            Text("考试安排 ›", fontSize = 11.sp, color = C.txt3)
        }
        n.second?.let {
            Spacer(Modifier.height(5.dp))
            Text(it, fontSize = 12.sp, lineHeight = 18.sp, color = C.txt2)
        }
    }
}

/**
 * 「把今天的课放到桌面」—— 邀请卡。
 *
 * 只在**桌面上还没有这个小组件**时出现（[WidgetPin.placedCount]），
 * 点了直接弹系统的"添加到主屏幕"，而不是教用户长按桌面去找。
 * 系统不支持时改成文字说明（国产 ROM 常关掉这个能力），按钮不出现 —— 不给点了没反应的按钮。
 */
/**
 * 顶部邀请卡：**只在桌面上还没有小组件时出现**，放在今天页最上面（核对细带下面），
 * 不用滚到底就能看见 —— 2026-10-18 用户两次反馈"App 里没有那个提示"，
 * 说明放在页尾等于没有。
 */
private const val INVITE_PREF = "today_widget_invite"
private const val INVITE_KEY = "dismissed"

private fun inviteDismissed(ctx: android.content.Context): Boolean =
    ctx.getSharedPreferences(INVITE_PREF, android.content.Context.MODE_PRIVATE).getBoolean(INVITE_KEY, false)

private fun dismissInvite(ctx: android.content.Context) {
    ctx.getSharedPreferences(INVITE_PREF, android.content.Context.MODE_PRIVATE).edit().putBoolean(INVITE_KEY, true).apply()
}

@Composable
fun WidgetInviteTop() {
    val ctx = LocalContext.current
    var placed by remember { mutableIntStateOf(WidgetPin.placedCount(ctx)) }
    var dismissed by remember { mutableStateOf(inviteDismissed(ctx)) }
    LifecycleResumeEffect(Unit) {
        placed = WidgetPin.placedCount(ctx)
        onPauseOrDispose { }
    }
    if (placed > 0 || dismissed) return
    WidgetInviteCard(placed = 0, // 0 = 还没加过
        onPinned = { placed = WidgetPin.placedCount(ctx) },
        onDismiss = { dismissInvite(ctx); dismissed = true })
}

/** 页尾状态行：已经加过时只留一句"桌面上已有 N 个"，不重复发邀请。 */
@Composable
fun WidgetInviteBottom(onOpenTheme: () -> Unit = {}) {
    val ctx = LocalContext.current
    var placed by remember { mutableIntStateOf(WidgetPin.placedCount(ctx)) }
    LifecycleResumeEffect(Unit) {
        placed = WidgetPin.placedCount(ctx)
        onPauseOrDispose { }
    }
    if (placed == 0) return
    // 整行都可点：只给"换配色"三个字挂点击，手指落偏一点就没反应（2026-10-18 用户反馈"点不了"）
    Row(
        Modifier.fillMaxWidth().padding(top = 18.dp).clickable { onOpenTheme() },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("桌面上的「今日课表」已有 $placed 个", fontSize = 11.sp, color = C.txt3)
        Spacer(Modifier.weight(1f))
        Text("换配色 ›", fontSize = 11.sp, color = C.amber)
    }
}

@Composable
private fun WidgetInviteCard(placed: Int, onPinned: () -> Unit, onDismiss: () -> Unit = {}) {
    val ctx = LocalContext.current
    var pinned by remember { mutableStateOf(false) }
    var hint by remember { mutableStateOf<String?>(null) }
    val supported = remember { WidgetPin.supported(ctx) }

    Column(
        Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 2.dp)
            .border(1.dp, C.line, RoundedCornerShape(14.dp))
            .background(C.bgSoft, RoundedCornerShape(14.dp))
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("把「今天的课」放到桌面", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = C.txt,
                modifier = Modifier.weight(1f))
            Text("✕", fontSize = 15.sp, color = C.txt3, modifier = Modifier
                .clickable { onDismiss() }
                .padding(start = 10.dp, top = 2.dp, bottom = 2.dp, end = 2.dp))
        }
        Spacer(Modifier.height(5.dp))
        Text(
            "不用打开 App：桌面上那张小卡片直接显示正在上 / 下一节课和教室，每半小时自己刷新。",
            fontSize = 11.sp, lineHeight = 18.sp, color = C.txt3,
        )
        Spacer(Modifier.height(12.dp))
        if (supported) {
            Box(
                Modifier.fillMaxWidth().height(38.dp)
                    .background(C.amber.copy(alpha = 0.16f), RoundedCornerShape(10.dp))
                    .clickable {
                        val ok = WidgetPin.requestPin(ctx)
                        pinned = ok
                        onPinned()
                        hint = if (ok) "系统会让你点一下「添加」；没弹出来就长按桌面空白处手动加。" else null
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (pinned) "已发送 · 没看到就长按桌面手动加" else "添加到主屏幕",
                    fontSize = 13.sp, color = C.amber,
                )
            }
        } else {
            Text(
                "长按桌面空白处 → 小部件 → 找「校园」→ 今日课表",
                fontSize = 11.sp, lineHeight = 18.sp, color = C.txt2,
            )
        }
        hint?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, fontSize = 10.sp, lineHeight = 16.sp, color = C.txt3)
        }
    }
}
