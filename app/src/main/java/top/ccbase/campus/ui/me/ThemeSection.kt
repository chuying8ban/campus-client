package top.ccbase.campus.ui.me



import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import kotlin.math.roundToInt
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.draw.clip
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import top.ccbase.campus.ui.theme.ACCENT_PRESETS
import top.ccbase.campus.ui.theme.AccentSpec
import top.ccbase.campus.ui.theme.AppearanceStore
import top.ccbase.campus.ui.theme.C
import top.ccbase.campus.ui.theme.Digits
import top.ccbase.campus.ui.theme.TextTint
import top.ccbase.campus.ui.theme.palette
import top.ccbase.campus.ui.theme.paletteWithAccent
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.ccbase.campus.CampusApplication
import top.ccbase.campus.domain.loadToday
import top.ccbase.campus.domain.toPlanNow
import top.ccbase.campus.widget.WidgetArt
import top.ccbase.campus.widget.WidgetModel
import top.ccbase.campus.widget.buildWidgetModel
import top.ccbase.campus.widget.TodayWidgetProvider
import top.ccbase.campus.widget.WidgetDyn
import top.ccbase.campus.widget.WidgetFrames
import top.ccbase.campus.widget.WidgetPin
import top.ccbase.campus.widget.WidgetThemes

/**
 * 外观页里的「主题色」与「桌面小组件」两块。
 *
 * 2026-10-18 按用户反馈重做：
 *  · **去掉「跟随壁纸」** —— 系统只给"从壁纸推出来的一个主色"，跟他要的"真的跟着壁纸变"不是一回事，
 *    留着就是骗人；
 *  · **自调色环已在 2026-11-03 按用户要求移除**（"把自己调颜色的功能取消掉"）：
 *    主题色只从 12 套预置里挑，不再让用户自己拖色相。`diy:` 老规格仍能解析，只是没入口。
 *  · **小组件主题独立**：纯色预置 + 图片预置 + 自己上传照片（参考小米背屏那套），
 *    跟 App 内主题各存各的 —— 桌面那张要跟壁纸搭，跟 App 想用什么颜色是两件事。
 */
@Composable
fun AccentSection() {
    val ctx = LocalContext.current
    val spec = AppearanceStore.accent.value
    // 色点必须从**没有叠过强调色的底板**算起。用 palette（= 已叠过当前强调色）再转一次，
    // 色相会被转两遍，于是"默认紫"显示成土黄、"青叶"显示成橄榄绿 —— 2026-10-18 用户看到的就是这个。
    val basePalette = if (palette.bg.luminance() <= 0.5f) {
        top.ccbase.campus.ui.theme.DarkPalette
    } else {
        top.ccbase.campus.ui.theme.LightPalette
    }

    // 2026-11-03 用户："把自己调颜色的功能取消掉" —— 色环 / 自己调颜色整块移除。
    // 保留 12 套预置色点：选颜色这件事只从成品里挑，不再让用户自己拖色相。
    // 老用户之前存下的 `diy:<hue>:<tint>` 规格仍然能解析（Accents.kt 没动），
    // 只是界面上不再有入口 —— 不会因为删了这个入口就把他现在这套配色弄丢。

    Heading("主题色")
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ACCENT_PRESETS.chunked(6).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { p ->
                    val active = spec == AccentSpec.preset(p.id) ||
                        (p.id == "default" && spec == AccentSpec.DEFAULT)
                    val c = paletteWithAccent(basePalette, AccentSpec.preset(p.id)).violet
                    Swatch(c, active, p.name) {
                        AppearanceStore.setAccent(ctx, AccentSpec.preset(p.id))
                    }
                }
            }
        }
    }

}

/**
 * 「桌面小组件」那一页的全部内容（App 主题与它分开，各存各的）。
 */
@Composable
fun WidgetSection(
    onOpenGallery: () -> Unit = {},
    onOpenFontLib: () -> Unit = {},
) {
    WidgetBlock(onOpenGallery, onOpenFontLib)
}

/**
 * 「让它动起来」一排芯片（2026-10-18 用户：动态主题要像动态壁纸，不是只有粒子）。
 *
 * 同一排同时给 App 背景和桌面小组件用：点了回传 effect id（null = 静止），
 * 两边各自决定怎么落盘（App 写 `animphoto:`，小组件写 `dyni:`）。
 */
@Composable
fun MotionChips(currentEffectId: String?, onPick: (String?) -> Unit) {
    val items = listOf<Pair<String?, String>>(null to "静止") +
        WidgetFrames.ImgEffect.entries.map { it.id to it.label }
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items.forEach { (id, label) ->
            val selected = id == currentEffectId
            Text(
                label,
                fontSize = 11.sp,
                color = if (selected) C.violet else C.txt2,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (selected) C.violet.copy(alpha = 0.16f) else C.card)
                    .border(
                        1.dp,
                        if (selected) C.violet.copy(alpha = 0.5f) else C.line,
                        RoundedCornerShape(8.dp),
                    )
                    .clickable { onPick(id) }
                    .padding(horizontal = 11.dp, vertical = 7.dp),
            )
        }
    }
}

/**
 * 小组件那块：纯色预置 / 图片预置 / 上传自己的图 / 放到桌面。
 *
 * 「放到桌面」为什么有两套：`requestPinAppWidget` 在 MIUI 上常常"返回 true 但没真加上"，
 * 所以给一条一定能走通的长按路径，并且把当前状态（桌面上已有几个）直接写出来 ——
 * 用户自己就能看出到底成了没有。
 */
@Composable
private fun WidgetBlock(onOpenGallery: () -> Unit, onOpenFontLib: () -> Unit) {
    val ctx = LocalContext.current
    var wSpec by remember { mutableStateOf(WidgetThemes.spec(ctx)) }
    // 透明度是"预览的一部分"：声明必须在预览之前，滑块拖的时候预览当场跟着变
    var wAlpha by remember { mutableFloatStateOf(WidgetThemes.alpha(ctx)) }
    // 换过图之后 spec 没变（还是 user 这条），但位图变了 —— 用这个键把预览踢一下
    var pvKey by remember { mutableIntStateOf(0) }
    var placed by remember { mutableIntStateOf(WidgetPin.placedCount(ctx)) }
    // 自动添加是否被挡住（小米/HyperOS 常见）；决定"手动步骤"要不要默认摊开
    var showManual by remember { mutableStateOf(!WidgetPin.supported(ctx)) }
    // 添加结果提示：系统确认框点「添加」后，我们等实例真的出现再报一句"成了"，
    // 而不是按按钮就假装成功（用户明确要求：加完要有添加成功的提示）。
    var pinMsg by remember { mutableStateOf<String?>(null) }
    val pinScope = rememberCoroutineScope()
    val darkBase = palette.bg.luminance() <= 0.5f

    // 回到前台时重算"桌面上已有几个"（用户可能刚去桌面加完回来）
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) {
                placed = WidgetPin.placedCount(ctx)
                // 主题状态自动刷新（2026-10-19 用户："你要自动刷新主题状态"）：
                // 可能刚在图库里选完主题回来，也可能是别的入口改的 —— 回来就按真实的
                // pref 重画预览，不要停在进入这一页时的旧值上。
                wAlpha = WidgetThemes.alpha(ctx)
                // 主题也可能是在二级页（在线图库 / 动态主题库）里选的 —— 回来必须重读 spec，
                // 否则预览还停在进这一页时的旧主题（真机上就是"选完新主题，预览没变"）。
                wSpec = WidgetThemes.spec(ctx)
                pvKey++
            }
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }

    // 预览与自检已合并成**一套**（2026-10-19 用户："我希望预览和自检用同一套系统"）：
    // 这张卡就是桌面那份 RemoteViews，自检只剩下面这排读数。
    // 「试穿」规格（纯色/随包图片/我的图）也只改这张卡，不写回设置。
    var trySpec by remember { mutableStateOf<String?>(null) }
    val stage = rememberWidgetStageInfo(ctx, refreshKey = pvKey)
    // 图库 / 动态主题库是盖在同一个 Activity 上的浮层（不是新的 Activity），关掉它不会
    // 触发 ON_RESUME；只靠上面的生命周期回调，真机上会出现"图库里选完，桌面变了、预览没变"。
    // prefs 读的是内存缓存，每次重组重读一遍几乎零成本，就按真实 prefs 画。
    // 订阅"主题改过了"的版本号：二级页里选完主题，这里才会真的重组
    val themeRev by WidgetThemes.rev.collectAsState()
    val liveSpec = remember(themeRev) { WidgetThemes.spec(ctx) }
    val liveAlpha = remember(themeRev) { WidgetThemes.alpha(ctx) }
    // 用户换掉真主题时，试穿状态作废 —— 否则会拿旧试穿规格盖住新选的。
    // ⚠️ 必须盯**每次重组重读的 liveSpec**，不是 wSpec：二级页（图库/动态库）选完主题
    // 不会触发 ON_RESUME，wSpec 不更新、LaunchedEffect(wSpec) 也不跑 —— 真机上的表现是
    // "试穿过一次纯色之后，后面换什么动态主题，预览都还是那口紫色"。
    LaunchedEffect(liveSpec) { if (trySpec != null) trySpec = null }
    val effSpec = trySpec ?: liveSpec

    WidgetStageCard(stage, spec = effSpec, alpha = liveAlpha, refreshKey = pvKey)
    Spacer(Modifier.height(8.dp))
    Text(
        "按你桌面上那一格的实际尺寸和比例画；格子窄了会自动收起日期/周次，高度不够就少放一行 —— " +
            "宁可少一行，不把一行切成两半。",
        fontSize = 10.sp, color = C.txt3,
    )
    Spacer(Modifier.height(8.dp))
    WidgetDiagPanel(stage, spec = effSpec, savedSpec = liveSpec, onTrySpec = { trySpec = it })
    // 2026-10-19：壁纸级动态主题（WallDyn）已整体删除 ——
    // 用户："效果很差，而且要准备很久，准备完后又非常卡顿，直接删了"。
    Spacer(Modifier.height(16.dp))

    // ---- 文字颜色（2026-10-19 用户："要支持更改app内和小控件的文字颜色，
    //      把更改文字颜色的控件放在预览旁边"）----
    // 放在预览正下方、透明度上面：这两个都是"同一张卡上的观感"，挨着改最顺手。
    // 只改小组件的字；App 里的字在「App 主题」页，两套互不影响。
    Spacer(Modifier.height(14.dp))
    top.ccbase.campus.ui.theme.TextTintPicker(ctx, widget = true) {
        pvKey++                              // 预览立刻重画
        TodayWidgetProvider.refresh(ctx)      // 桌面跟着换
    }
    Spacer(Modifier.height(14.dp))

    // ---- 字体（2026-10-19 用户："app 和小部件要分开"）----
    // 换字体要重新充气布局（RemoteViews 只能认 layout 里的 fontFamily），
    // 所以这里除了刷新桌面，还要清掉帧缓存里的旧图（字是画在位图上的吗？不是 ——
    // 但预览卡片是按 spec 缓存的，picked 后 pvKey++ 就够）。
    top.ccbase.campus.ui.theme.FontPicker(
        widget = true,
        onPicked = {
            pvKey++
            TodayWidgetProvider.refresh(ctx)
        },
        onOpenLibrary = onOpenFontLib,
    )
    Spacer(Modifier.height(12.dp))

    // ---- 主题透明度（2026-10-19 用户："希望能够调整小组件主题的透明度"）----
    // 把所有主题通用的一个滑块放在"动效"之后、"配色"之前：
    // 它管的是"这张卡有多透"，和选哪张图、哪个配色都无关。
    Spacer(Modifier.height(16.dp))
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("主题透明度", fontSize = 11.sp, color = C.txt3, modifier = Modifier.weight(1f))
        Text(
            (wAlpha * 100).roundToInt().toString() + "%",
            fontSize = 11.sp, color = C.violet,
        )
    }
    androidx.compose.material3.Slider(
        value = wAlpha,
        onValueChange = { wAlpha = it },          // 拖的时候预览当场跟着变
        onValueChangeFinished = {
            WidgetThemes.setAlpha(ctx, wAlpha)
            TodayWidgetProvider.refresh(ctx)      // 松手推一次到桌面
        },
        valueRange = 0.35f..1f,
        modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
    )

    // 2026-10-19 用户：「播放速度、动态主题画质、设为动态壁纸的功能一点用都没，直接全删了」——
    // 三块已删。速度/画质不再暴露开关，走固定值（1×、高画质）。

    Text(
        if (wAlpha >= 0.995f) "100% 完全不透明。"
        else "现在能看到 ${(wAlpha * 100).roundToInt()}% 的主题，其余透出桌面。",
        fontSize = 10.5.sp, lineHeight = 15.sp, color = C.txt3,
    )

    // ---- 再给动作：把卡片放到桌面（这是这一页最常用的意图） ----
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.background(C.violet.copy(alpha = 0.16f), RoundedCornerShape(9.dp))
                .clickable {
                    // 系统不支持 / 被 ROM 挡掉时，直接把手动步骤摊开，别留一个点了没反应的按钮
                    val before = WidgetPin.placedCount(ctx)
                    val ok = WidgetPin.requestPin(ctx)
                    placed = before
                    pinMsg = null
                    if (!ok) {
                        showManual = true
                        pinMsg = "这台手机的桌面不让 App 直接添加，按下面 3 步手动加"
                    } else {
                        // 系统弹框 → 用户点「添加」→ 桌面真的多了一个实例，这中间有延迟，
                        // 所以轮询几次确认，确认到了才提示成功
                        pinScope.launch {
                            var waited = 0
                            while (waited < 6000) {
                                kotlinx.coroutines.delay(600)
                                waited += 600
                                val now = WidgetPin.placedCount(ctx)
                                if (now > before) {
                                    placed = now
                                    pinMsg = "已添加到桌面 ✓"
                                    return@launch
                                }
                            }
                            placed = WidgetPin.placedCount(ctx)
                            pinMsg = "没检测到新卡片；如果是你自己取消了，可再点一次"
                        }
                    }
                }
                .padding(horizontal = 14.dp, vertical = 8.dp),
        ) { Text("添加到桌面", fontSize = 12.sp, color = C.violet) }
        Spacer(Modifier.width(10.dp))
        Text(
            if (placed > 0) "桌面上已有 $placed 个" else "桌面上还没有",
            fontSize = 10.5.sp, color = C.txt3,
        )
    }
    pinMsg?.let {
        Spacer(Modifier.height(8.dp))
        Text(it, fontSize = 11.sp, color = if (it.endsWith("✓")) C.violet else C.amber)
    }
    // 小米/HyperOS 需要「桌面快捷方式」权限，否则连小部件列表里都可能找不到入口
    if (WidgetPin.needsShortcutPermission()) {
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .background(C.card, RoundedCornerShape(10.dp))
                .border(1.dp, C.line, RoundedCornerShape(10.dp))
                .clickable {
                    if (!WidgetPin.openShortcutPermission(ctx)) {
                        pinMsg = "没找到权限页，去「设置 → 应用设置 → 石克郎助手 → 权限管理」允许桌面快捷方式"
                    }
                }
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // 一行塞「标题 + 说明 + 箭头」会把说明挤成两行、末尾留个孤零零的"关"，
            // 真机上看着像排版坏了 —— 标题一行、说明一行，箭头垂直居中。
            Column(Modifier.weight(1f)) {
                Text(
                    "允许「桌面快捷方式」", fontSize = 12.sp, color = C.violet,
                    fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    "小米/HyperOS 要它，不然小部件列表里可能找不到",
                    fontSize = 10.sp, color = C.txt3, lineHeight = 14.sp,
                )
            }
            Spacer(Modifier.width(8.dp))
            Text("›", fontSize = 15.sp, color = C.txt3)
        }
    }
    Spacer(Modifier.height(12.dp))
    // 自动加到桌面在国产 ROM 上经常被挡（小米/HyperOS 尤其），所以这里不假设一定成功：
    // 一键失败就把手动步骤摊开，并给一个直达"应用信息"的口子（有些机型要先允许桌面快捷方式）。
    Text(
        if (showManual) "自动添加被这台手机的桌面挡住了，按下面的步骤手动加（3 步）。"
        else "点了没反应？点右边「手动添加」看步骤。",
        fontSize = 10.sp, lineHeight = 15.sp, color = C.txt3,
    )
    Spacer(Modifier.height(4.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            if (showManual) "收起步骤" else "手动添加",
            fontSize = 11.sp, color = C.violet,
            modifier = Modifier
                .clickable { showManual = !showManual }
                .padding(vertical = 6.dp, horizontal = 2.dp),
        )
        Spacer(Modifier.width(14.dp))
        Text(
            "打开应用设置",
            fontSize = 11.sp, color = C.txt3,
            modifier = Modifier
                .clickable {
                    runCatching {
                        ctx.startActivity(
                            android.content.Intent(
                                android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                android.net.Uri.parse("package:" + ctx.packageName),
                            ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }
                }
                .padding(vertical = 6.dp, horizontal = 2.dp),
        )
    }
    if (showManual) {
        Column(
            Modifier
                .fillMaxWidth()
                .background(C.card, RoundedCornerShape(12.dp))
                .border(1.dp, C.line, RoundedCornerShape(12.dp))
                .padding(12.dp),
        ) {
            listOf(
                "1. 回到桌面，**双指捏合**（或长按桌面空白处）进入编辑状态",
                "2. 点「小部件 / 小组件」。小米/HyperOS 的列表里它叫「**校园**」（App 的桌面名），" +
                    "按拼音排在 x 那一堆；也可以直接搜「校园」",
                "3. 按住它拖到桌面空位，松手；拖的时候可以把宽度拉成 4×2",
            ).forEach {
                Text(
                    it.replace("**", ""),
                    fontSize = 11.sp, lineHeight = 17.sp, color = C.txt2,
                    modifier = Modifier.padding(vertical = 2.dp),
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "小米 / HyperOS 三条路（从上往下试）：\n" +
                    "· 列表里往下滑到拼音 x（显示为「校园」），或直接搜「校园」\n" +
                    "· 列表最底下有个「安卓小部件 ›」，非小米自带的小部件都在那里\n" +
                    "· 还是没有：设置 → 应用设置 → 校园 → 权限管理，打开「桌面快捷方式」，回桌面捏合再看一次",
                fontSize = 10.5.sp, lineHeight = 16.sp, color = C.txt3,
            )
        }
    }
    // App 里传的 gif / 视频，直接挪过来当小组件的动态背景（用户："小组件同理"）。
    // 桌面播不了视频，我们抽 12 帧轮播 —— 观感上还是"在动"，但不占后台。
    val ownMedia = remember {
        top.ccbase.campus.ui.theme.UserMedia.current(ctx, top.ccbase.campus.ui.theme.UserMedia.Slot.WIDGET)
    }
    val appMedia = remember {
        top.ccbase.campus.ui.theme.UserMedia.current(ctx, top.ccbase.campus.ui.theme.UserMedia.Slot.APP)
    }
    // 小组件自己没存过就用 App 那段（点了才复制过去，两边从此各管各的）
    val media = ownMedia ?: appMedia
    if (media != null) {
        val using = wSpec == top.ccbase.campus.ui.theme.UserMedia.spec(media.kind)
        // 2026-10-19 用户："这一块的功能指向不明"。原来只是一颗孤零零的胶囊，
        // 既没说明它属于"背景素材"，也看不出点它会做什么。现在给小标题 + 一句动作说明。
        Spacer(Modifier.height(14.dp))
        Text("我传的素材", fontSize = 11.sp, color = C.txt3)
        Spacer(Modifier.height(7.dp))
        Text(
            if (using) "✓ 桌面正在用你传的${media.kind.label}"
            else "点这里，把${media.kind.label}用到桌面这张卡",
            fontSize = 12.sp,
            color = if (wSpec == top.ccbase.campus.ui.theme.UserMedia.spec(media.kind)) C.violet else C.txt2,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(C.card)
                .clickable {
                    if (ownMedia == null) {
                        top.ccbase.campus.ui.theme.UserMedia.copyTo(
                            ctx,
                            top.ccbase.campus.ui.theme.UserMedia.Slot.APP,
                            top.ccbase.campus.ui.theme.UserMedia.Slot.WIDGET,
                        )
                    }
                    val next = top.ccbase.campus.ui.theme.UserMedia.spec(media.kind)
                    val err = WidgetThemes.apply(ctx, next)
                    if (err == null) {
                        wSpec = next
                        TodayWidgetProvider.refresh(ctx)
                        toast(ctx, "已应用到桌面")
                    } else toast(ctx, err)
                }
                .padding(horizontal = 11.dp, vertical = 8.dp),
        )
    }

    Spacer(Modifier.height(16.dp))
    Text("配色", fontSize = 11.sp, color = C.txt3)
    Spacer(Modifier.height(8.dp))

    // ---- 「随时间」：桌面唯一能做到的动态 ----
    // RemoteViews 跑不了动画，但小组件每 30 分钟会重画一次；那就让每次重画的颜色跟着
    // 窗外光线走 —— 早上偏冷蓝、午后偏暖、入夜转深紫。
    Row(
        Modifier
            .fillMaxWidth()
            .background(
                if (wSpec == WidgetThemes.DYNAMIC_SPEC) C.violet.copy(alpha = 0.14f) else C.card,
                RoundedCornerShape(12.dp),
            )
            .border(
                1.dp,
                if (wSpec == WidgetThemes.DYNAMIC_SPEC) C.violet.copy(alpha = 0.5f) else C.line,
                RoundedCornerShape(12.dp),
            )
            .clickable {
                if (WidgetThemes.apply(ctx, WidgetThemes.DYNAMIC_SPEC) == null) {
                    wSpec = WidgetThemes.DYNAMIC_SPEC
                    TodayWidgetProvider.refresh(ctx)
                    toast(ctx, "已应用到桌面")
                }
            }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "随时间",
            fontSize = 12.sp,
            color = if (wSpec == WidgetThemes.DYNAMIC_SPEC) C.violet else C.txt2,
            fontWeight = FontWeight.Medium,
        )
        Spacer(Modifier.width(8.dp))
        Text(
            "随一天的光线换色（每 30 分钟一次）：现在「${WidgetThemes.dynamic().name}」",
            fontSize = 10.5.sp, color = C.txt3, modifier = Modifier.weight(1f),
        )
        if (wSpec == WidgetThemes.DYNAMIC_SPEC) Text("✓", color = C.violet, fontSize = 12.sp)
    }
    Spacer(Modifier.height(10.dp))

    // ---- 中石大特色（2026-12-28 用户：「把小组件那个特色主题放进小组件主题里」）----
    val cupk = WidgetThemes.presets.firstOrNull { it.id == "cupk" }
    if (cupk != null) {
        Row(
            Modifier.fillMaxWidth()
                .background(if (wSpec == cupk.id) C.violet.copy(alpha = 0.14f) else C.card, RoundedCornerShape(12.dp))
                .border(1.dp, if (wSpec == cupk.id) C.violet.copy(alpha = 0.5f) else C.line, RoundedCornerShape(12.dp))
                .clickable {
                    val err = WidgetThemes.apply(ctx, cupk.id)
                    if (err == null) { wSpec = cupk.id; toast(ctx, "已应用：中石大特色") } else toast(ctx, err)
                    TodayWidgetProvider.refresh(ctx)
                }
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.width(22.dp).height(22.dp).background(Color(0xFFF7FFFFFF), RoundedCornerShape(6.dp)).border(1.dp, C.lineHi, RoundedCornerShape(6.dp))) {
                Box(Modifier.width(8.dp).height(8.dp).background(Color(0xFFB3261E), RoundedCornerShape(2.dp)).align(Alignment.Center))
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("中石大特色", fontSize = 13.sp, color = C.txt, fontWeight = FontWeight.Medium)
                Text("白底深字 + 石油红，跟 App 里的融合门户主题同款", fontSize = 10.5.sp, color = C.txt3)
            }
            if (wSpec == cupk.id) Text("✓", color = C.violet, fontSize = 12.sp)
        }
        Spacer(Modifier.height(10.dp))
    }

    // ---- 纯色预置 ----
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        WidgetThemes.presets.chunked(4).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { t ->
                    val c = if (t.id == "light") Color(0xFFF7F6FB) else Color(t.accentColor)
                    Swatch(c, wSpec == t.id, t.name) {
                        val err = WidgetThemes.apply(ctx, t.id)
                        if (err == null) { wSpec = t.id; toast(ctx, "已应用：${t.name}") } else toast(ctx, err)
                        TodayWidgetProvider.refresh(ctx)
                    }
                }
            }
        }
    }

    // 在线图库入口已经挪到这一页最上面（和「动态主题库」并排），这里不再放第二个入口 ——
    // 同一件事留两个入口，用户反而不知道点哪个。

    // ---- 上传自己的图 ----
    Spacer(Modifier.height(10.dp))
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            val bmp = runCatching {
                ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
            }.getOrNull()
            if (bmp == null) {
                toast(ctx, "这张图读不出来，换一张试试")
            } else if (WidgetThemes.saveUserImage(ctx, bmp)) {
                wSpec = WidgetThemes.USER_IMAGE_SPEC
                pvKey++
                runCatching { WidgetThemes.apply(ctx, wSpec) }.getOrNull()?.let { toast(ctx, it) }
                TodayWidgetProvider.refresh(ctx)
                toast(ctx, "已应用到桌面")
            } else {
                toast(ctx, "这张图存不下来（可能太大），换一张试试")
            }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.border(1.dp, if (wSpec == WidgetThemes.USER_IMAGE_SPEC) C.violet else C.line, RoundedCornerShape(9.dp))
                .clickable {
                    picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }
                .padding(horizontal = 14.dp, vertical = 8.dp),
        ) {
            Text(
                if (WidgetThemes.hasUserImage(ctx)) "换一张自己的图" else "上传图片",
                fontSize = 12.sp,
                color = if (wSpec == WidgetThemes.USER_IMAGE_SPEC) C.violet else C.txt2,
            )
        }
        // 「换一张自己的图」只写新图；换回预设主题后想再用回那张老图，本来是没有入口的
        // —— 只能重新从相册选一遍（真机测试时就是这么卡住的）。给一个「用回我的图」。
        if (WidgetThemes.hasUserImage(ctx) && wSpec != WidgetThemes.USER_IMAGE_SPEC) {
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier.border(1.dp, C.line, RoundedCornerShape(9.dp))
                    .clickable {
                        WidgetThemes.set(ctx, WidgetThemes.USER_IMAGE_SPEC)
                        wSpec = WidgetThemes.USER_IMAGE_SPEC
                        pvKey++
                        TodayWidgetProvider.refresh(ctx)
                        toast(ctx, "已用回你的图")
                    }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) { Text("用回我的图", fontSize = 12.sp, color = C.txt2) }
            Spacer(Modifier.width(10.dp))
        } else {
            Spacer(Modifier.width(10.dp))
        }
        Text("从相册选，只存在这台手机上", fontSize = 10.sp, color = C.txt3)
    }

}

@Composable
private fun ArtThumb(res: Int, name: String, selected: Boolean, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(width = 62.dp, height = 38.dp)
                .background(Color(0xFF23202E), RoundedCornerShape(8.dp))
                .border(if (selected) 2.dp else 1.dp, if (selected) C.txt else C.line, RoundedCornerShape(8.dp))
                .clickable { onClick() },
            contentAlignment = Alignment.Center,
        ) {
            androidx.compose.foundation.Image(
                painter = androidx.compose.ui.res.painterResource(res),
                contentDescription = name,
                modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp)),
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(name, fontSize = 9.5.sp, color = if (selected) C.txt else C.txt3)
    }
}

@Composable
private fun Heading(text: String) {
    Text(text, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = C.txt2)
    Spacer(Modifier.height(6.dp))
}

@Composable
private fun Swatch(color: Color, selected: Boolean, label: String, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(46.dp)) {
        Box(
            Modifier.size(30.dp)
                .background(color, CircleShape)
                .border(if (selected) 2.dp else 1.dp, if (selected) C.txt else C.line, CircleShape)
                .clickable { onClick() },
        )
        Spacer(Modifier.height(4.dp))
        Text(
            label, fontSize = 9.5.sp,
            color = if (selected) C.txt else C.txt3,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
        )
    }
}


/** 一句轻提示：任何"应用到桌面"的动作都要有回音，否则用户以为按钮没响应。 */
private fun toast(ctx: android.content.Context, msg: String) {
    runCatching {
        android.widget.Toast.makeText(ctx, msg, android.widget.Toast.LENGTH_SHORT).show()
    }
}


