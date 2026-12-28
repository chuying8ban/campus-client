package top.ccbase.campus.ui.records

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import top.ccbase.campus.school.CredentialVault
import top.ccbase.campus.school.FiveIdream
import top.ccbase.campus.ui.theme.C
import top.ccbase.campus.ui.theme.Digits

/**
 * 到梦空间（第二课堂）—— 2026-12-28 接入：手机号 + 密码登录（存 Keystore 密文），
 * 读「我的」页（积分 / 诚信 / 称号 / 证书 / 校内排名 / 实践数）与我的活动记录。
 * 只读，不报名不签到。
 */
@Composable
fun DreamScreen(embedded: Boolean = true) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val saved = remember { CredentialVault.loadNamed(ctx, FiveIdream.CRED_KEY) }
    var session by remember { mutableStateOf(FiveIdream.savedSession(ctx)) }
    var phone by remember { mutableStateOf(saved?.first.orEmpty()) }
    var pwd by remember { mutableStateOf(saved?.second.orEmpty()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var home by remember { mutableStateOf<FiveIdream.Homepage?>(null) }
    var acts by remember { mutableStateOf<List<FiveIdream.Activity>>(emptyList()) }
    var openActs by remember { mutableStateOf<List<FiveIdream.OpenActivity>>(emptyList()) }
    var detail by remember { mutableStateOf<FiveIdream.ActivityDetail?>(null) }
    var detailLoading by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var tab by remember { mutableIntStateOf(0) }   // 0 我的 / 1 可报名活动 / 2 活动记录

    LaunchedEffect(session, reload) {
        val s = session ?: return@LaunchedEffect
        loading = true
        error = null
        try {
            home = FiveIdream.homepage(ctx, s)
            acts = FiveIdream.activities(ctx, s, 1)
            // 可报名活动（只留「报名中」，失败不影响上面两块）
            openActs = runCatching { FiveIdream.openActivities(ctx, s, 1) }.getOrDefault(emptyList())
                .filter { it.statusText == "报名中" }
        } catch (e: FiveIdream.AuthExpired) {
            val cred = CredentialVault.loadNamed(ctx, FiveIdream.CRED_KEY)
            if (cred != null) {
                try {
                    session = FiveIdream.login(ctx, cred.first, cred.second)
                } catch (e2: Exception) {
                    FiveIdream.clearSession(ctx)
                    session = null
                    error = "登录已过期：${e2.message ?: "请重新登录"}"
                }
            } else {
                FiveIdream.clearSession(ctx)
                session = null
                error = "登录已过期，请重新登录"
            }
        } catch (e: Exception) {
            error = e.message ?: "读取到梦空间失败"
        } finally {
            loading = false
        }
    }

    if (session == null) {
        Column(
            Modifier.fillMaxSize().padding(horizontal = 22.dp).padding(top = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("登录到梦空间", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = C.txt)
            Text(
                "用手机号 + 密码登录（和你 App 里登录用的是同一套）。账密只存本机 Keystore，不上传服务器。",
                fontSize = 11.5.sp, color = C.txt3, lineHeight = 17.sp,
            )
            OutlinedTextField(
                value = phone, onValueChange = { phone = it.filter { ch -> ch.isDigit() }.take(11) },
                singleLine = true, label = { Text("手机号") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = pwd, onValueChange = { pwd = it },
                singleLine = true, label = { Text("密码") },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth(),
            )
            Box(
                Modifier.fillMaxWidth()
                    .background(C.violet, RoundedCornerShape(12.dp))
                    .clickable {
                        if (loading) return@clickable
                        if (phone.length < 5 || pwd.isEmpty()) { error = "手机号和密码都要填"; return@clickable }
                        scope.launch {
                            loading = true
                            error = null
                            try {
                                val s = FiveIdream.login(ctx, phone, pwd)
                                CredentialVault.saveNamed(ctx, FiveIdream.CRED_KEY, phone, pwd)
                                session = s
                            } catch (e: Exception) {
                                error = e.message ?: "登录失败"
                            } finally {
                                loading = false
                            }
                        }
                    }
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(if (loading) "登录中…" else "登录", color = androidx.compose.ui.graphics.Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }
            error?.let { Text(it, color = C.red, fontSize = 12.sp) }
        }
        return
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 22.dp, end = 22.dp, top = 6.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val h = home
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (loading) "正在读取到梦空间…" else "到梦空间",
                    fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = C.txt,
                    modifier = Modifier.weight(1f),
                )
                // 退出登录放显眼处（2026-12-28 用户：放到显眼一点的地方）
                Text(
                    "退出登录", fontSize = 11.5.sp, color = C.red,
                    modifier = Modifier
                        .border(1.dp, C.red.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                        .clickable {
                            FiveIdream.clearSession(ctx)
                            home = null
                            acts = emptyList()
                            openActs = emptyList()
                            session = null
                        }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text("刷新", fontSize = 11.5.sp, color = C.violet,
                    modifier = Modifier.clickable { if (!loading) reload++ }.padding(4.dp))
            }
        }
        item {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    "我的" to 0,
                    "可报名活动 ${openActs.size}" to 1,
                    "活动记录 ${acts.size}" to 2,
                ).forEach { (label, idx) ->
                    val on = tab == idx
                    Text(
                        label, fontSize = 12.sp,
                        color = if (on) C.violet else C.txt2,
                        fontWeight = if (on) FontWeight.Medium else FontWeight.Normal,
                        modifier = Modifier
                            .background(if (on) C.violet.copy(alpha = 0.14f) else C.card, RoundedCornerShape(10.dp))
                            .border(1.dp, if (on) C.violet.copy(alpha = 0.45f) else C.line, RoundedCornerShape(10.dp))
                            .clickable { tab = idx }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }
        }
        if (tab == 0) {
        if (h != null) {
            item {
                Column(
                    Modifier.fillMaxWidth()
                        .background(C.card, RoundedCornerShape(14.dp))
                        .border(1.dp, C.line, RoundedCornerShape(14.dp))
                        .padding(14.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(h.name ?: session?.name ?: "我", fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold, color = C.txt)
                        Spacer(Modifier.width(8.dp))
                        h.cardName?.takeIf { it.isNotBlank() }?.let {
                            Text(it, fontSize = 10.5.sp, color = C.violet,
                                modifier = Modifier
                                    .background(C.violet.copy(alpha = 0.14f), RoundedCornerShape(8.dp))
                                    .padding(horizontal = 6.dp, vertical = 2.dp))
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    val meta = listOfNotNull(
                        h.schoolRank?.takeIf { it.isNotBlank() }?.let { "校内排名 $it" },
                        h.practiceNumber?.takeIf { it.isNotBlank() }?.let { "实践数 $it" },
                    )
                    if (meta.isNotEmpty()) {
                        Text(meta.joinToString(" · "), fontSize = 12.sp, color = C.txt2, style = Digits)
                    }
                }
            }
            if (h.accounts.isNotEmpty()) {
                item {
                    // 四个统计卡：两列
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        h.accounts.chunked(2).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                row.forEach { a ->
                                    Column(
                                        Modifier.weight(1f)
                                            .background(C.card, RoundedCornerShape(14.dp))
                                            .border(1.dp, C.line, RoundedCornerShape(14.dp))
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                    ) {
                                        Text(a.label, fontSize = 11.sp, color = C.txt3)
                                        Spacer(Modifier.height(3.dp))
                                        Text(a.value.ifBlank { "—" }, fontSize = 18.sp,
                                            fontWeight = FontWeight.SemiBold, color = C.txt, style = Digits)
                                    }
                                }
                                if (row.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
        }
        error?.let { item { Text(it, color = C.red, fontSize = 12.sp) } }
        if (tab == 2) {
        item {
            Text("活动记录（${acts.size}）", fontSize = 12.5.sp, color = C.txt2, fontWeight = FontWeight.Medium)
        }
        if (acts.isEmpty() && !loading) {
            item { Text("还没有活动记录", fontSize = 12.5.sp, color = C.txt3) }
        }
        acts.forEach { a ->
            item(key = a.aid + a.name) {
                Column(
                    Modifier.fillMaxWidth()
                        .background(C.card, RoundedCornerShape(14.dp))
                        .border(1.dp, C.line, RoundedCornerShape(14.dp))
                        .padding(horizontal = 13.dp, vertical = 10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(a.name, fontSize = 13.5.sp, color = C.txt, lineHeight = 19.sp,
                            maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Spacer(Modifier.width(8.dp))
                        if (a.statusText.isNotBlank()) {
                            Text(a.statusText, fontSize = 10.5.sp, color = C.txt2,
                                modifier = Modifier
                                    .background(C.bgSoft, RoundedCornerShape(6.dp))
                                    .padding(horizontal = 5.dp, vertical = 2.dp))
                        }
                    }
                    val sub = listOfNotNull(a.time.takeIf { it.isNotBlank() }, a.category.takeIf { it.isNotBlank() })
                    if (sub.isNotEmpty()) {
                        Spacer(Modifier.height(3.dp))
                        Text(sub.joinToString(" · "), fontSize = 11.sp, color = C.txt3)
                    }
                }
            }
        }
        }
        if (tab == 1) {
        item {
            Text("可报名活动（${openActs.size}）", fontSize = 12.5.sp, color = C.txt2, fontWeight = FontWeight.Medium)
        }
        if (openActs.isEmpty() && !loading) {
            item { Text("当前没有正在报名的活动", fontSize = 12.5.sp, color = C.txt3) }
        }
        openActs.forEach { a ->
            item(key = "open:" + a.aid) {
                Column(
                    Modifier.fillMaxWidth()
                        .background(C.card, RoundedCornerShape(14.dp))
                        .border(1.dp, C.line, RoundedCornerShape(14.dp))
                        .clickable {
                            if (detailLoading != null) return@clickable
                            detailLoading = a.aid
                            scope.launch {
                                detail = runCatching {
                                    FiveIdream.activityDetail(ctx, session!!, a.aid)
                                }.getOrNull()
                                detailLoading = null
                            }
                        }
                        .padding(horizontal = 13.dp, vertical = 10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(a.name, fontSize = 13.5.sp, color = C.txt, lineHeight = 19.sp,
                            maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (detailLoading == a.aid) "读取中…" else "报名中",
                            fontSize = 10.5.sp, color = C.violet,
                            modifier = Modifier
                                .background(C.violet.copy(alpha = 0.14f), RoundedCornerShape(6.dp))
                                .padding(horizontal = 5.dp, vertical = 2.dp),
                        )
                    }
                    val sub = listOfNotNull(
                        a.time.takeIf { it.isNotBlank() },
                        a.category.takeIf { it.isNotBlank() },
                        a.maxScore.takeIf { it.isNotBlank() },
                    )
                    if (sub.isNotEmpty()) {
                        Spacer(Modifier.height(3.dp))
                        Text(sub.joinToString(" · "), fontSize = 11.sp, color = C.txt3)
                    }
                }
            }
        }
        }
        item {
            Text("数据读自到梦空间 App 接口（只读）", fontSize = 10.sp, color = C.txt3)
        }
    }

    detail?.let { d ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { detail = null },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = { detail = null }) { Text("关闭") }
            },
            title = { Text(d.name, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("状态：${d.statusText}" + if (d.canJoin) " · 可报名" else "", fontSize = 12.sp, color = C.txt2)
                    if (d.time.isNotBlank()) Text("时间：${d.time}", fontSize = 12.sp, color = C.txt2)
                    if (d.address.isNotBlank()) Text("地点：${d.address}", fontSize = 12.sp, color = C.txt2)
                    val cat = listOfNotNull(d.module.takeIf { it.isNotBlank() }, d.category.takeIf { it.isNotBlank() }).joinToString(" / ")
                    if (cat.isNotBlank()) Text("类别：$cat", fontSize = 12.sp, color = C.txt2)
                    if (d.joinInfo.isNotBlank()) Text(d.joinInfo, fontSize = 12.sp, color = C.txt2)
                    if (d.joinWindow.isNotBlank()) Text("报名时间：${d.joinWindow}", fontSize = 12.sp, color = C.txt2)
                    if (d.content.isNotBlank()) Text(d.content, fontSize = 12.sp, color = C.txt3, lineHeight = 18.sp)
                }
            },
        )
    }
}
