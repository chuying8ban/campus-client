package top.ccbase.campus.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * 自动核对课表的**即时**状态（2026-12-28 用户：「核对课表那块依然没修」）。
 *
 * 以前顶部横幅只有 30 秒一次的节拍 + 回前台：一进来自动核对在跑、跑完打标，横幅却还是
 * 「今天还没核对课表」，看起来就像自动核对根本没发生。现在 CampusApp 每次自动核对都
 * 在这里写 running / 结果，横幅订阅这三个状态 —— 一起步就显示「正在自动核对…」，
 * 成功/失败当帧翻过去，失败把那句原因直接摆出来（不再只是静默）。
 */
object AutoCheckState {
    var running by mutableStateOf(false)
    /** null = 正常/没跑过；非 null = 最近一次失败给人看的那句 */
    var lastFail by mutableStateOf<String?>(null)
    /** 每次跑完 +1，横幅用它当 remember 的 key 强制重算 */
    var revision by mutableIntStateOf(0)

    fun start() {
        running = true
    }

    fun finish(fail: String?) {
        running = false
        lastFail = fail?.takeIf { it.isNotBlank() }
        revision++
    }
}
