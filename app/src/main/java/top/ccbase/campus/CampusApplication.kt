package top.ccbase.campus

import android.app.Application
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import top.ccbase.campus.data.local.CampusDb
import top.ccbase.campus.data.seed.SeedImporter
import top.ccbase.campus.data.seed.SeedLoader

/**
 * 启动入口：建库 + 首次灌种子。
 *
 * 两个刻意的选择：
 * ① **种子导入失败不让 App 崩** —— 库是空的但界面能开、能看能点。
 *    对用户来说"打开是空的"远比"点开就闪退"可接受，而且日志里能查到原因。
 * ② **导入是异步的，但界面必须等它** —— 否则首次启动会先渲染一个空页面，
 *    看起来像"这个 App 什么数据都没有"。所以暴露 seedJob 让界面 await。
 *
 * `open` 是给**测试**用的：Robolectric 上通过 `TestCampusApplication` 注入可逆的
 * TokenStore cipher（JVM 没有 AndroidKeyStore），生产不带任何行为差异。
 */
open class CampusApplication : Application() {

    lateinit var db: CampusDb
        private set

    /** 界面在读库之前先 join 这个，避免首次启动读到空库 */
    lateinit var seedJob: Job
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        // 崩溃上报：先装，保证后面 init 里出问题也能看到堆栈
        runCatching { top.ccbase.campus.crash.CrashReporter.install(this) }
        // 只留手动更新（3.4.40）：把上一版静默下载留下的残包和记账键清掉
        runCatching { top.ccbase.campus.update.UpdatePrefs.purgeSilentArtifacts(this) }
        // 上次的更新没下完（切后台被系统杀了 / 手机重启）：进程一起来就接着下。
        // 半包和目标都在 filesDir/prefs 里，跨进程存活；这里放后台线程，不挡首帧。
        runCatching {
            Thread({
                runCatching { top.ccbase.campus.update.UpdateGate.resumeIfPending(applicationContext) }
            }, "update-resume").start()
        }
        // 屏幕亮着时让桌面小组件的动态主题真的走帧（熄屏即停，见 WidgetTicker）
        runCatching { top.ccbase.campus.widget.ScreenWatcher.register(this) }
        // 前台/后台：前台时不推桌面帧（用户看得见 App 时桌面根本看不见，推帧 = 白烧主线程 → 卡顿）
        runCatching { top.ccbase.campus.widget.AppForeground.register(this) }
        // 字体：App 与小组件各存各的（外观页改，见 ui/theme/Fonts.kt）
        // ⚠️ 顺序有讲究：**先**扫一遍已下载的字体目录、**再**把清单读进内存，最后才 bind。
        // 少了前面两步，用户选的是 `file:xxx` 而进程里既没有清单也没有文件 → 开机那一下回落成系统字体，
        // 看起来就是"上次选的字体自己没了"（实测会误判成丢了下载的字体）。
        runCatching {
            top.ccbase.campus.data.local.RemoteFontStore.ensureScanned(this)
            top.ccbase.campus.data.remote.FontCatalog.loadCached(this)
            top.ccbase.campus.ui.theme.AppFont.bind(this)
            top.ccbase.campus.ui.theme.WidgetFont.bind(this)
        }
        db = CampusDb.get(this)
        // 兜底：#静音后手机重启/被清后台，下课那条恢复闹钟就没了。
        // 每次进程起来先还一次铃声（只在"我们按着静音、且已过该恢复的时间"时才动）。
        runCatching { top.ccbase.campus.alarm.Silence.healIfStuck(this) }
        // 15 分钟一次的静音看门狗：闹钟被 ROM 清掉时，靠它把铃声还回来
        runCatching { top.ccbase.campus.alarm.SilenceWatchdog.ensure(this) }
        // 更新说明：这一版还没提示过就发一条通知（用户 2026-10-18 要求"每次更新后要放一则更新内容"）
        runCatching { top.ccbase.campus.update.UpdateNotice.maybeNotify(this) }
        // 全 App 共用一个传输层，并把它选定的链路路线（直连/不带 SNI）落盘 —— 只探一次
        top.ccbase.campus.net.Net.init(this)
        // 这台设备的身份：作者功能（后台/抢课）绑设备要用它，必须早于任何一次请求
        top.ccbase.campus.net.DeviceId.init(this)
        // 计划模板（随包发布的只读资产）先读一次进进程缓存。不是为了快：
        // 整体替换之后的「重放用户挑的模块包」跑在 PlanApplier.apply 里，
        // 而它的调用链有的（引导页 / 等待页）手里没有 Context —— 靠这份缓存兜住，
        // 才能保证"哪条路上都不会静默跳过重放"。
        runCatching { top.ccbase.campus.data.plan.TplLoader.load(this) }
        // 外观（主题档 + 背景）**在进程启动时读一次**，之后只走内存里的快照状态。
        //
        // 为什么不放在 CampusTheme 里用 LaunchedEffect 读：那样每个页面/每次组合都会发起一次
        // "读 SharedPreferences → 写状态"的活儿，而它在 Robolectric+Espresso 下会表现为
        // "主 looper 一直不空闲"（`AppNotIdleException`，2026-09-30 实见：全量跑时 11 条红、单类全绿）。
        // 读一次、之后纯内存，既省事也把这个测试环境陷阱消掉。
        runCatching { top.ccbase.campus.ui.theme.AppearanceStore.bind(this) }
        // 3.5.4：升级后自动把默认主题切到「融合门户」（只做一次；用户自己改过外观就不抢）。
        // 只在正式包做：debug 包（= 单测里的 Robolectric）跳过，否则每个测试类的 Application
        // 都会解一张 1080×1920 的图入库，全量单测从 7 分钟拖成十几分钟还改掉测试的主题基线。
        if (!BuildConfig.DEBUG) {
            runCatching { top.ccbase.campus.ui.theme.AutoPortalTheme.maybeApply(this) }
        }
        // 素材库自愈（2026-11-03 用户："每次更新已经下载的素材不要消失"）：
        // 升级/索引写坏/被清理工具动过之后，以磁盘上的素材文件为准把索引补回来，
        // 并把旧版单槽的 theme_media_* 并进库里。放后台线程，不挡首帧。
        runCatching {
            Thread({
                runCatching { top.ccbase.campus.ui.theme.MaterialLibrary.repair(applicationContext) }
            }, "materials-repair").start()
        }
        // 抢课提醒：开关开着就把闹钟补上（重启、升级、被杀进程后都能自愈）
        runCatching { top.ccbase.campus.alarm.RetiredMonitorCleanup.cancel(this) }
        seedJob = scope.launch {
            try {
                val full = SeedLoader.load(this@CampusApplication)
                // ⚠️ 只灌「学校里通用的东西」（节次时间 / 自习时段）。
                // 随包 seed.json 里还有**作者本人**的课程 / 任务 / 步骤 / 资源 / 清单 / 里程碑 ——
                // 那些一律不灌：每个人的任务必须由他自己的课表推出来，
                // 谁还没同步到自己的计划，谁就会看到别人的东西（串数据）。
                // 用户定的规矩：宁可空着，也不拿假数据凑 —— 空的时候界面会明说「还没有你的计划」。
                val generic = full.copy(
                    courses = emptyList(),
                    tasks = emptyList(),
                    study_steps = emptyList(),
                    resources = emptyList(),
                    checklist = emptyList(),
                    milestones = emptyList(),
                )
                val r = SeedImporter.import(db, generic)
                Log.i(TAG, if (r.imported) "通用数据已导入：${r.counts}" else "种子版本未变，跳过导入")
                // 作息时间表（用户可改）：进程起来读一次进内存快照。
                // 放在种子之后 —— 首次装机的默认值就是 PeriodTable() 本身，不依赖库里有行。
                top.ccbase.campus.data.local.PeriodTableStore.load(db)
            } catch (e: Exception) {
                // 不抛出去：让 App 能开；库里没数据时界面会显示空计划说明
                Log.e(TAG, "种子导入失败：${e.javaClass.simpleName} ${e.message}", e)
            }
        }
    }

    private companion object {
        const val TAG = "Campus"
    }
}
