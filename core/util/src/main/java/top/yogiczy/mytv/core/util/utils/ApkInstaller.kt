package top.yogiczy.mytv.core.util.utils

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Toast
import java.io.File

object ApkInstaller {
    @SuppressLint("SetWorldReadable", "NewApi")
    fun installApk(context: Context, filePath: String) {
        val file = File(filePath)
        if (file.exists()) {
            val cacheDir = context.cacheDir
            val cachedApkFile = File(cacheDir, file.name).apply {
                writeBytes(file.readBytes())
                // 解决Android6 无法解析安装包
                setReadable(true, false)
            }

            // Android 8.0 (API 26) 起安装未知来源应用需用户授权
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                !context.packageManager.canRequestPackageInstalls()
            ) {
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(context, "请先允许安装未知应用", Toast.LENGTH_LONG).show()
                }
                try {
                    context.startActivity(
                        Intent(
                            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:${context.packageName}"),
                        ).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                    )
                } catch (_: Exception) {
                    // 某些设备可能没有“安装未知应用”设置界面，忽略并提示用户
                }
                return
            }

            val uri =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) SimpleFileProvider.getUriForFile(context, cachedApkFile)
                else Uri.fromFile(cachedApkFile)

            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION
                setDataAndType(uri, "application/vnd.android.package-archive")
            }

            context.startActivity(installIntent)
        }
    }
}
