package top.yogiczy.mytv.tv.ui.view

import android.content.Context
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import top.yogiczy.mytv.core.data.entities.epg.EpgProgrammeReserve
import top.yogiczy.mytv.tv.ui.utils.Configs

/**
 * 节目预约提醒浮层（View 实现，minSdk19，无 AndroidX/Compose/Media3/JSON）。
 *
 * 每分钟扫描 [Configs.epgChannelReserveList]，发现开始时间已过但未处理的预约时：
 * 1. 回调 [onDeleteReserve] 由调用方从配置中删除；
 * 2. 显示底部浮层，自动关闭倒计时由 [Configs.uiScreenAutoCloseDelay] 控制。
 *
 * 用户选择“立即前往”回调 [onConfirmReserve] 并隐藏；选择“忽略”或超时仅隐藏。
 */
class EpgReverseView(
    context: Context,
    private val scope: CoroutineScope,
    private val onConfirmReserve: (EpgProgrammeReserve) -> Unit = {},
    private val onDeleteReserve: (EpgProgrammeReserve) -> Unit = {},
    private val onClose: () -> Unit = {},
) : FrameLayout(context) {
    private val handler = Handler(Looper.getMainLooper())
    private val autoClose = Runnable { hide() }
    private val handledKeys = mutableSetOf<String>()
    private var activeReserve: EpgProgrammeReserve? = null

    private val titleText = context.tvText("您所预约的节目即将开始", 20f, Color.WHITE)
    private val detailText = context.tvText("", 18f, Color.parseColor("#E6E6E6"))
    private val confirmText = context.tvButton("立即前往") { onConfirm() }
    private val ignoreText = context.tvButton("忽略") { hide() }

    private val scanJob = scope.launch {
        while (isActive) {
            Configs.epgChannelReserveList.forEach { reserve ->
                if (System.currentTimeMillis() <= reserve.startAt) return@forEach
                if (handledKeys.contains(keyOf(reserve))) return@forEach
                handledKeys.add(keyOf(reserve))
                onDeleteReserve(reserve)
                activeReserve = reserve
                show(reserve)
            }
            delay(60 * 1000L)
        }
    }

    init {
        visibility = GONE
        setBackgroundColor(Color.argb(128, 0, 0, 0))
        isFocusable = true
        isFocusableInTouchMode = true
        setOnClickListener { hide() }

        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(context.dp(16), context.dp(16), context.dp(16), context.dp(16))
        }
        val info = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        info.addView(
            titleText,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ),
        )
        info.addView(
            detailText,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ),
        )
        val actions = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        actions.addView(confirmText)
        actions.addView(ignoreText)
        row.addView(info)
        row.addView(actions)
        addView(
            row,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM,
            ),
        )
    }

    /**
     * 显示预约提醒。
     */
    fun show(reserve: EpgProgrammeReserve) {
        activeReserve = reserve
        detailText.text = "${reserve.channel} - ${reserve.programme}"
        visibility = View.VISIBLE
        requestFocus()
        resetAutoClose()
    }

    /**
     * 隐藏预约提醒并取消自动关闭。
     */
    fun hide() {
        if (visibility == View.GONE) return
        visibility = View.GONE
        activeReserve = null
        handler.removeCallbacks(autoClose)
        onClose()
    }

    /**
     * 是否正在显示。
     */
    fun isShowing(): Boolean = visibility == View.VISIBLE

    private fun onConfirm() {
        activeReserve?.let(onConfirmReserve)
        hide()
    }

    private fun resetAutoClose() {
        handler.removeCallbacks(autoClose)
        val delay = Configs.uiScreenAutoCloseDelay
        if (delay <= 0L || delay == Long.MAX_VALUE) return
        handler.postDelayed(autoClose, delay)
    }

    override fun dispatchKeyEvent(event: KeyEvent?): Boolean {
        if (event != null) {
            resetAutoClose()
            if (event.action == KeyEvent.ACTION_DOWN && event.keyCode == KeyEvent.KEYCODE_BACK) {
                if (event.repeatCount == 0) hide()
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchTouchEvent(ev: android.view.MotionEvent?): Boolean {
        if (ev?.actionMasked == android.view.MotionEvent.ACTION_DOWN) resetAutoClose()
        return super.dispatchTouchEvent(ev)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        handler.removeCallbacks(autoClose)
        scanJob.cancel()
    }

    private fun keyOf(reserve: EpgProgrammeReserve): String =
        "$reserve.channel|$reserve.programme|${reserve.startAt}|${reserve.endAt}"
}
