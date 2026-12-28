package top.ccbase.campus.update

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import top.ccbase.campus.MainActivity

/**
 * 「有新版本」的通知栏提醒。
 *
 * 为什么要有它（用户明确要求：进入 App 会收到更新通知）：
 *   App 里弹的浮层只在用户正看着屏幕时才有用 —— 他很可能一进来就去干别的了，
 *   等浮层弹出来时人已经切走。通知栏这条会一直躺在那里，回来还点得开。
 *
 * 频率：一个版本只发一次、点过「以后再说」的版本不发（判定在 [UpdateLogic.shouldNotify]）。
 * 通知 id 固定：同一个版本重复发只会覆盖同一条，不会在通知栏堆一排。
 */
object UpdateNotify {

    const val CHANNEL = "update_alert"
    private const val TAG = "UpdateNotify"

    /** 固定 id：同一条通知反复更新即可（避开课前静音的时间戳 id 和抢课提醒的 20000+） */
    private const val ID = 30_001

    /** 「已下好」那条的 id（和 ID 分开：两条讲的不是一件事） */
    private const val ID_READY = 30_002

    private fun ensureChannel(ctx: Context) {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL) != null) return
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "新版本提醒", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "有新版本时由本机提醒，点开就能更新"
            }
        )
    }

    /**
     * 发一条「有新版本」提醒。
     *
     * @return true = 真的发出去了。**没通知权限时返回 false**，调用方据此决定要不要记「已提醒」——
     *   如果这里骗调用方说发成功了，那个版本就再也不会提醒，等于静默丢掉一次升级机会。
     */
    fun post(ctx: Context, m: UpdateManifest, currentName: String): Boolean {
        ensureChannel(ctx)
        if (!NotificationManagerCompat.from(ctx).areNotificationsEnabled()) {
            Log.w(TAG, "通知权限没开，更新提醒发不出去")
            return false
        }
        val open = PendingIntent.getActivity(
            ctx, 0,
            Intent(ctx, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val size = if (m.size > 0) " · ${UpdateLogic.humanSize(m.size)}" else ""
        val body = "当前 $currentName → v${m.versionName}$size。点开就能更新。"
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("石克郎助手有新版本 v${m.versionName}")
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        return try {
            NotificationManagerCompat.from(ctx).notify(ID, n)
            true
        } catch (e: SecurityException) {
            Log.w(TAG, "没有通知权限", e)
            false
        }
    }

    /**
     * 「已经下好了」的那条通知（静默下载的收尾）。
     *
     * 和 [post] 的区别只在文案和 id：这条说的是"你不用等了，点一下装"，
     * 所以走同一个渠道但不覆盖上面那条"有新版本"。
     */
    fun postReady(ctx: Context, m: UpdateManifest): Boolean {
        ensureChannel(ctx)
        if (!NotificationManagerCompat.from(ctx).areNotificationsEnabled()) return false
        val open = PendingIntent.getActivity(
            ctx, 1,
            Intent(ctx, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val body = "v${m.versionName} 已经在后台下好并校验过。打开 App 一下就装上了。"
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("石克郎助手 v${m.versionName} 已下好")
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        return try {
            NotificationManagerCompat.from(ctx).notify(ID_READY, n)
            true
        } catch (e: SecurityException) {
            Log.w(TAG, "没有通知权限", e)
            false
        }
    }

    /** 「正在后台下载」那条（用户 2026-10-19：关掉浮条后要能在状态栏看到进度） */
    const val ID_PROGRESS = 30_003

    /**
     * 下载进度通知的**唯一**构造点。
     *
     * 它有两个使用者：[progress]（进程内更新这条）和 [UpdateService]（前台服务那条）。
     * 两边用同一个 id、同一条文案 —— 前台服务的常驻通知就是这条进度条本身，
     * 不会出现"通知栏两条都在说下载"（那正是"谁在下载"说不清的开始）。
     */
    fun downloadNotification(ctx: Context, versionName: String, pct: Int): Notification {
        ensureChannel(ctx)
        val open = PendingIntent.getActivity(
            ctx, 2,
            Intent(ctx, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val text = when {
            pct < 0 -> "正在下载 v$versionName…（切后台也会继续）"
            else -> "正在下载 v$versionName · $pct%（切后台也会继续）"
        }
        val b = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("石克郎助手正在更新")
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
        if (pct in 0..100) b.setProgress(100, pct, false) else b.setProgress(0, 0, true)
        return b.build()
    }

    /**
     * 下载进度通知：常驻、不响、点开回 App。
     *
     * 为什么要有：浮条是可以关掉的，可关了以后用户就**完全看不见下载还在不在走**。
     * 这条通知就是那个"还在下"的凭证，下完自动换成 [postReady]。
     */
    fun progress(ctx: Context, versionName: String, pct: Int) {
        if (!NotificationManagerCompat.from(ctx).areNotificationsEnabled()) return
        runCatching { NotificationManagerCompat.from(ctx).notify(ID_PROGRESS, downloadNotification(ctx, versionName, pct)) }
    }

    fun clearProgress(ctx: Context) {
        runCatching { NotificationManagerCompat.from(ctx).cancel(ID_PROGRESS) }
    }

    /** 更新成功后把提醒撤掉，别让过期信息一直躺在通知栏 */
    fun clear(ctx: Context) {
        runCatching { NotificationManagerCompat.from(ctx).cancel(ID) }
        runCatching { NotificationManagerCompat.from(ctx).cancel(ID_READY) }
    }
}
