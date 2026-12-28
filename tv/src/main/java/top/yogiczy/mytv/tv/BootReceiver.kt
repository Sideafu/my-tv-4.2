package top.yogiczy.mytv.tv

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import top.yogiczy.mytv.core.data.utils.Logger
import top.yogiczy.mytv.core.data.utils.SP
import top.yogiczy.mytv.tv.ui.utils.Configs

/**
 * 开机自启动监听
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (Intent.ACTION_BOOT_COMPLETED == intent.action) {
            try {
                // 确保 SP 已初始化（Application.onCreate 已初始化，此处兜底防 lateinit 崩溃）
                SP.init(context)

                if (Configs.appBootLaunch) {
                    context.startActivity(Intent(context, MainActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    })
                }
            } catch (ex: Exception) {
                // API 26+ 后台启动限制等场景，避免启动失败导致崩溃
                Logger.create("BootReceiver").e("开机自启动失败: ${ex.message}", ex)
            }
        }
    }
}
