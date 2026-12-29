package top.yogiczy.mytv.tv

import androidx.multidex.MultiDexApplication
import com.tencent.smtt.sdk.QbSdk
import top.yogiczy.mytv.core.data.AppData

class MyTVApplication : MultiDexApplication() {
    override fun onCreate() {
        super.onCreate()

        AppData.init(applicationContext)
        UnsafeTrustManager.enableUnsafeTrustManager()
        try {
            QbSdk.initX5Environment(applicationContext, null)
        } catch (_: Throwable) {
            // 内核不可用时使用系统 WebView。
        }
    }
}
