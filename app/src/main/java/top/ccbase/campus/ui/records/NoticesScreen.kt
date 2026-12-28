package top.ccbase.campus.ui.records

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.ccbase.campus.school.CampusNotices
import top.ccbase.campus.school.NoticeItem
import top.ccbase.campus.ui.theme.C
import top.ccbase.campus.ui.theme.Digits
import top.ccbase.campus.util.Links

/**
 * 校园通知（2026-12-28）：学校官网「通知公告」+ 教务部「通知公告」的公开列表。
 * 不用登录；点一条打开官网原文（Custom Tabs）。
 */
@Composable
fun NoticesScreen(embedded: Boolean = true) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var pick by remember { mutableIntStateOf(0) }           // 0 全部 / 1 学校通知 / 2 教务部
    var items by remember { mutableStateOf<List<NoticeItem>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var detailTitle by remember { mutableStateOf<String?>(null) }
    var detailBody by remember { mutableStateOf<String?>(null) }
    var detailUrl by remember { mutableStateOf<String?>(null) }
    var detailLoading by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(pick, reload) {
        loading = true
        error = null
        try {
            val srcs = if (pick == 0) CampusNotices.SOURCES else listOf(CampusNotices.SOURCES[pick - 1])
            val lists = withContext(Dispatchers.IO) {
                srcs.map { s -> async { runCatching { CampusNotices.fetch(s) } } }.awaitAll()
            }
            val merged = lists.flatMap { it.getOrDefault(emptyList()) }
                .sortedByDescending { it.date }
            // 时效性（2026-12-28 用户：「现在里面的通知太陈旧了」）：只留近 60 天的
            val cutoff = java.time.LocalDate.now().minusDays(60).toString()
            // 3.5.14 修 bug：几个来源会抓到同一篇（教务部汇总栏和子栏目都列了它），
            // LazyColumn 的 key 重复 → Compose 直接崩（用户反馈「乱切页面或闪退」）。
            items = merged.filter { it.date >= cutoff }.distinctBy { it.url }
            if (merged.isEmpty() && lists.any { it.isFailure }) {
                error = lists.firstNotNullOfOrNull { it.exceptionOrNull()?.message } ?: "取不到通知"
            }
        } catch (e: Exception) {
            error = e.message ?: "取不到通知"
        } finally {
            loading = false
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 22.dp).padding(top = 4.dp)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val chips = listOf("全部" to 0) + CampusNotices.SOURCES.mapIndexed { i, s -> s.name to (i + 1) }
            chips.forEach { (label, idx) ->
                val on = pick == idx
                Text(
                    label,
                    fontSize = 12.sp,
                    color = if (on) C.violet else C.txt2,
                    fontWeight = if (on) FontWeight.Medium else FontWeight.Normal,
                    modifier = Modifier
                        .background(if (on) C.violet.copy(alpha = 0.14f) else C.card, RoundedCornerShape(10.dp))
                        .border(1.dp, if (on) C.violet.copy(alpha = 0.45f) else C.line, RoundedCornerShape(10.dp))
                        .clickable { pick = idx }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
            Spacer(Modifier.weight(1f))
            Text(
                if (loading) "刷新中…" else "刷新",
                fontSize = 11.5.sp, color = C.violet,
                modifier = Modifier.clickable { if (!loading) reload++ }.padding(4.dp),
            )
        }
        Spacer(Modifier.height(6.dp))
        when {
            loading && items.isEmpty() -> Text(
                "正在读取通知…", color = C.txt3, fontSize = 13.sp,
                modifier = Modifier.padding(22.dp),
            )
            error != null && items.isEmpty() -> Column(Modifier.padding(22.dp)) {
                Text(error!!, color = C.red, fontSize = 12.5.sp)
                Spacer(Modifier.height(6.dp))
                Text("点右上角「刷新」重试", color = C.txt3, fontSize = 11.5.sp)
            }
            else -> LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = 22.dp, end = 22.dp, top = 4.dp, bottom = 28.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(items, key = { it.url }) { n ->
                    NoticeRow(n, loading = detailLoading == n.url) {
                        if (detailLoading != null) return@NoticeRow
                        detailLoading = n.url
                        scope.launch {
                            val body = runCatching { CampusNotices.fetchDetail(n.url) }.getOrNull()
                            detailLoading = null
                            // 3.5.14：取不到正文**不再自动跳浏览器**（那会让 App 突然被切走/以为乱切页面），
                            // 改成弹窗里说明 + 留「浏览器打开」按钮让用户自己决定。
                            detailTitle = n.title
                            detailBody = body?.takeIf { it.isNotBlank() }
                                ?: "这篇的正文没取到（页面模板可能不一样），点下面「浏览器打开」看原文。"
                            detailUrl = n.url
                        }
                    }
                }
                item {
                    Text(
                        "来源：中国石油大学（北京）克拉玛依校区官网 · 仅显示近 60 天 · 点一条看正文",
                        fontSize = 10.sp, color = C.txt3,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        }

        detailBody?.let { body ->
            AlertDialog(
                onDismissRequest = { detailBody = null },
                confirmButton = {
                    TextButton(onClick = {
                        detailUrl?.let { Links.open(ctx, it) }
                        detailBody = null
                    }) { Text("浏览器打开") }
                },
                dismissButton = {
                    TextButton(onClick = { detailBody = null }) { Text("关闭") }
                },
                title = { Text(detailTitle ?: "通知", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 2) },
                text = {
                    Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                        Text(body, fontSize = 12.5.sp, color = C.txt2, lineHeight = 20.sp)
                    }
                },
            )
        }
    }
}

@Composable
private fun NoticeRow(n: NoticeItem, loading: Boolean = false, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth()
            .background(C.card, RoundedCornerShape(14.dp))
            .border(1.dp, C.line, RoundedCornerShape(14.dp))
            .clickable { onClick() }
            .padding(horizontal = 13.dp, vertical = 11.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(n.date, fontSize = 11.sp, color = C.violet, style = Digits)
            Spacer(Modifier.width(8.dp))
            Text(
                if (loading) "读取中…" else n.source, fontSize = 10.sp, color = C.txt3,
                modifier = Modifier
                    .background(C.bgSoft, RoundedCornerShape(6.dp))
                    .padding(horizontal = 5.dp, vertical = 1.dp),
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            n.title, fontSize = 13.5.sp, color = C.txt, lineHeight = 20.sp,
            maxLines = 3, overflow = TextOverflow.Ellipsis,
        )
    }
}
