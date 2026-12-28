package top.yogiczy.mytv.tv.ui.view

import android.app.AlertDialog
import android.content.Context
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import top.yogiczy.mytv.core.data.entities.git.GitRelease
import top.yogiczy.mytv.core.data.repositories.git.GitRepository
import top.yogiczy.mytv.core.data.utils.Constants
import top.yogiczy.mytv.core.data.utils.Globals
import top.yogiczy.mytv.core.util.utils.ApkInstaller
import top.yogiczy.mytv.core.util.utils.Downloader
import top.yogiczy.mytv.core.util.utils.compareVersion
import top.yogiczy.mytv.tv.ui.utils.Configs
import java.io.File

/**
 * 更新检查/下载/安装管理。
 *
 * 使用方式：
 * ```
 * val updateManager = UpdateManager(context, scope) { /* 状态变化后刷新界面 */ }
 * updateManager.checkUpdate(currentVersion, Configs.updateChannel, Configs.updateForceRemind)
 * ```
 *
 * @param context 用于 AlertDialog / Toast / 安装 APK（建议传 Activity）
 * @param scope 协程作用域，建议使用主线程作用域；View 销毁时需自行 cancel
 * @param onStateChanged 状态（检查中/下载进度/可更新/已下载）变化时回调
 */
class UpdateManager(
    private val context: Context,
    private val scope: CoroutineScope,
    private val onStateChanged: (() -> Unit)? = null,
) {
    private val latestFile: File
        get() = File(Globals.cacheDir, "latest.apk")

    var isChecking: Boolean = false
        private set
    var isDownloading: Boolean = false
        private set
    var latestRelease: GitRelease? = null
        private set
    var isUpdateAvailable: Boolean = false
        private set
    var isUpdateDownloaded: Boolean = false
        private set
    var downloadProgress: Int = 0
        private set

    private var checkJob: Job? = null
    private var downloadJob: Job? = null
    private var lastProgressNotified: Int = -1

    private fun message(text: String) {
        Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
    }

    /**
     * 检查更新。
     *
     * @param currentVersion 当前应用版本号，例如 "2.2.7"
     * @param channel 更新通道，"stable" 或 "beta"
     * @param forceRemind 是否强提醒：为 true 时更新弹窗不可取消
     * @param showNoUpdateToast 已是最新版本时是否提示
     * @param onResult 检查完成回调（release, 是否有更新），在主线程调用
     */
    fun checkUpdate(
        currentVersion: String,
        channel: String,
        forceRemind: Boolean = false,
        showNoUpdateToast: Boolean = true,
        onResult: ((GitRelease?, Boolean) -> Unit)? = null,
        suppressIfSeen: Boolean = false,
    ) {
        if (isChecking || isDownloading) return

        val url = Constants.GIT_RELEASE_LATEST_URL[channel]
        if (url == null) {
            message("无效的更新通道：$channel")
            onResult?.invoke(null, false)
            return
        }

        isChecking = true
        onStateChanged?.invoke()
        checkJob = scope.launch(Dispatchers.Main) {
            try {
                val release = GitRepository().latestRelease(url)
                latestRelease = release
                isUpdateDownloaded = false
                isUpdateAvailable = release.version.compareVersion(currentVersion) > 0
                if (isUpdateAvailable) {
                    val seen = Configs.appLastLatestVersion == release.version
                    if (!(suppressIfSeen && seen)) {
                        if (!seen) Configs.appLastLatestVersion = release.version
                        showUpdateDialog(release, forceRemind)
                    }
                } else if (showNoUpdateToast) {
                    message("当前已是最新版本")
                }
                onResult?.invoke(release, isUpdateAvailable)
            } catch (ex: Exception) {
                latestRelease = null
                isUpdateAvailable = false
                message(ex.message ?: "检查更新失败")
                onResult?.invoke(null, false)
            } finally {
                isChecking = false
                onStateChanged?.invoke()
            }
        }
    }

    /**
     * 下载并安装已检测到的更新。
     */
    fun downloadAndInstall() {
        if (isDownloading) return

        val release = latestRelease
        if (release == null || !isUpdateAvailable) {
            message("暂无可下载的更新")
            return
        }

        if (isUpdateDownloaded && latestFile.exists()) {
            installDownloaded()
            return
        }

        isDownloading = true
        downloadProgress = 0
        lastProgressNotified = -1
        onStateChanged?.invoke()
        downloadJob = scope.launch(Dispatchers.Main) {
            try {
                Downloader.downloadTo(release.downloadUrl, latestFile.absolutePath) { progress ->
                    scope.launch(Dispatchers.Main) {
                        downloadProgress = progress
                        if (progress >= 100 || progress - lastProgressNotified >= 5) {
                            lastProgressNotified = progress
                            onStateChanged?.invoke()
                        }
                    }
                }
                isUpdateDownloaded = true
                isDownloading = false
                onStateChanged?.invoke()
                showInstallDialog()
            } catch (ex: Exception) {
                isDownloading = false
                onStateChanged?.invoke()
                message(ex.message ?: "下载更新失败")
            }
        }
    }

    /**
     * 安装已下载的更新包。
     */
    fun installDownloaded() {
        val file = latestFile
        if (!file.exists()) {
            message("安装包不存在，请重新下载")
            return
        }
        try {
            ApkInstaller.installApk(context, file.absolutePath)
        } catch (ex: Exception) {
            message(ex.message ?: "安装更新失败")
        }
    }

    /**
     * 重置更新状态（例如切换更新通道或恢复默认设置后）。
     */
    fun reset() {
        checkJob?.cancel()
        downloadJob?.cancel()
        isChecking = false
        isDownloading = false
        isUpdateDownloaded = false
        isUpdateAvailable = false
        latestRelease = null
        downloadProgress = 0
        lastProgressNotified = -1
        onStateChanged?.invoke()
    }

    private fun showUpdateDialog(release: GitRelease, forceRemind: Boolean) {
        val builder = AlertDialog.Builder(context)
            .setTitle("发现新版本 ${release.version}")
            .setMessage(release.description.ifBlank { "是否立即更新？" })
            .setPositiveButton("立即更新") { _, _ -> downloadAndInstall() }
        if (!forceRemind) {
            builder.setNegativeButton("稍后", null)
        }
        builder.setCancelable(!forceRemind)
        builder.show()
    }

    private fun showInstallDialog() {
        AlertDialog.Builder(context)
            .setTitle("下载完成")
            .setMessage("新版本已下载完成，是否立即安装？")
            .setPositiveButton("立即安装") { _, _ -> installDownloaded() }
            .setNegativeButton("稍后", null)
            .show()
    }
}
