package top.yogiczy.mytv.tv.ui.view

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import top.yogiczy.mytv.core.data.entities.channel.Channel
import top.yogiczy.mytv.core.data.entities.epg.EpgProgramme
import top.yogiczy.mytv.core.data.entities.epg.EpgProgramme.Companion.progress
import top.yogiczy.mytv.core.data.entities.epg.EpgProgramme.Companion.remainingMinutes
import top.yogiczy.mytv.core.data.entities.epg.EpgProgrammeRecent
import top.yogiczy.mytv.core.data.utils.ChannelUtil
import top.yogiczy.mytv.core.data.utils.Constants
import top.yogiczy.mytv.tv.ui.utils.Configs
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * 换台信息显示（底部）
 *
 * - 初始隐藏
 * - 显示频道名称、当前线路/地址、当前与下一节目及当前节目进度
 * - 不获取焦点、不拦截触摸
 */
class ChannelTempView(context: Context) : FrameLayout(context) {
    private val handler = Handler(Looper.getMainLooper())
    private val hideRunnable = Runnable { hide() }
    private val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())

    private var channel: Channel = Channel()
    private var urlIdx: Int = 0
    private var recent: EpgProgrammeRecent? = null

    private val nameText = context.tvText("", 24f).apply {
        setSingleLine(true)
        ellipsize = TextUtils.TruncateAt.END
        setPadding(0, 0, 0, 0)
    }

    private val logoView = ImageView(context).apply {
        layoutParams = LinearLayout.LayoutParams(context.dp(40), context.dp(40)).apply {
            marginEnd = context.dp(8)
        }
        scaleType = ImageView.ScaleType.FIT_CENTER
        visibility = View.GONE
    }

    private val nameRow = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        addView(logoView)
        addView(
            nameText,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
        )
    }
    private var logoToken = 0

    private val lineText = context.tvText("", 14f, Color.argb(200, 255, 255, 255)).apply {
        setSingleLine(true)
        ellipsize = TextUtils.TruncateAt.END
        setPadding(0, 0, 0, 0)
    }

    private val nowTimeText = context.tvText("", 14f, Color.argb(200, 255, 255, 255)).apply {
        setSingleLine(true)
        setPadding(0, 0, 0, 0)
    }

    private val nowTitleText = context.tvText("", 16f).apply {
        setSingleLine(true)
        ellipsize = TextUtils.TruncateAt.END
        setPadding(0, 0, 0, 0)
    }

    private val nowRemainingText = context.tvText("", 14f, Color.argb(200, 255, 255, 255)).apply {
        setSingleLine(true)
        setPadding(0, 0, 0, 0)
    }

    private val progressBar = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
        max = 1000
        isIndeterminate = false
    }

    private val nextTimeText = context.tvText("", 14f, Color.argb(200, 255, 255, 255)).apply {
        setSingleLine(true)
        setPadding(0, 0, 0, 0)
    }

    private val nextTitleText = context.tvText("", 16f, Color.argb(200, 255, 255, 255)).apply {
        setSingleLine(true)
        ellipsize = TextUtils.TruncateAt.END
        setPadding(0, 0, 0, 0)
    }

    private val nowRow = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        addView(
            nowTimeText,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { marginEnd = context.dp(16) },
        )
        addView(
            nowTitleText,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = context.dp(16)
            },
        )
        addView(
            nowRemainingText,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ),
        )
    }

    private val nextRow = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        addView(
            nextTimeText,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { marginEnd = context.dp(16) },
        )
        addView(
            nextTitleText,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
        )
    }

    private val content = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(context.dp(24), context.dp(12), context.dp(24), context.dp(16))
        background = GradientDrawable().apply {
            orientation = GradientDrawable.Orientation.TOP_BOTTOM
            colors = intArrayOf(
                Color.TRANSPARENT,
                Color.argb(0xB4, 0, 0, 0),
                Color.argb(0xF3, 0, 0, 0),
            )
        }
    }

    init {
        visibility = View.GONE
        isFocusable = false
        isClickable = false
        setBackgroundColor(Color.TRANSPARENT)
        layoutParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT,
        )

        content.addView(
            nameRow,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ),
        )
        content.addView(
            lineText,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = context.dp(2) },
        )
        content.addView(
            nowRow,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = context.dp(8) },
        )
        content.addView(
            progressBar,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                context.dp(3),
            ).apply { topMargin = context.dp(4) },
        )
        content.addView(
            nextRow,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = context.dp(4) },
        )

        addView(
            content,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM,
            ),
        )

        render()
    }

    /**
     * 显示换台信息。
     *
     * @param channel 当前频道
     * @param urlIdx 当前线路下标
     * @param recent 当前与下一节目
     * @param autoHide 是否自动隐藏
     * @param autoHideDelay 自动隐藏延时
     */
    fun show(
        channel: Channel = Channel(),
        urlIdx: Int = 0,
        recent: EpgProgrammeRecent? = null,
        autoHide: Boolean = true,
        autoHideDelay: Long = Constants.UI_TEMP_CHANNEL_SCREEN_SHOW_DURATION,
    ) {
        this.channel = channel
        this.urlIdx = urlIdx
        this.recent = recent
        render()
        visibility = View.VISIBLE

        handler.removeCallbacks(hideRunnable)
        if (autoHide && autoHideDelay > 0L) {
            handler.postDelayed(hideRunnable, autoHideDelay)
        }
    }

    /**
     * 更新频道与线路信息（不改变显示状态）。
     */
    fun setChannel(channel: Channel, urlIdx: Int = 0) {
        this.channel = channel
        this.urlIdx = urlIdx
        render()
    }

    /**
     * 更新当前线路下标（不改变显示状态）。
     */
    fun setUrlIndex(urlIdx: Int) {
        this.urlIdx = urlIdx
        render()
    }

    /**
     * 更新当前与下一节目（不改变显示状态）。
     */
    fun setProgramme(recent: EpgProgrammeRecent?) {
        this.recent = recent
        render()
    }

    /**
     * 更新当前与下一节目（不改变显示状态）。
     */
    fun setProgramme(now: EpgProgramme?, next: EpgProgramme?) {
        setProgramme(EpgProgrammeRecent(now, next))
    }

    fun hide() {
        handler.removeCallbacks(hideRunnable)
        visibility = View.GONE
    }

    fun isShowing(): Boolean = visibility == View.VISIBLE

    private fun render() {
        nameText.text = channel.name.ifBlank { "未知频道" }
        updateLogo(channel.logo)

        val total = channel.urlList.size
        val safeIdx = if (total > 0) urlIdx.coerceIn(0, total - 1) else 0
        val url = channel.urlList.getOrNull(safeIdx)
        lineText.text = buildString {
            append(if (total > 0) "线路 ${safeIdx + 1}/$total" else "无线路")
            if (url != null && url.isNotBlank()) {
                append(" · ")
                append(
                    if (ChannelUtil.isHybridWebViewUrl(url)) {
                        ChannelUtil.getHybridWebViewUrlProvider(url)
                    } else {
                        Uri.parse(url).host ?: url
                    },
                )
            }
        }

        val now = recent?.now
        if (now == null) {
            nowTimeText.text = "00:00 — 23:59"
            nowTitleText.text = "精彩节目"
            nowRemainingText.visibility = View.GONE
            progressBar.visibility = View.GONE
        } else {
            nowTimeText.text = "${timeFormat.format(now.startAt)} — ${timeFormat.format(now.endAt)}"
            nowTitleText.text = now.title.ifBlank { "精彩节目" }
            nowRemainingText.text = "${now.remainingMinutes()}分钟"
            nowRemainingText.visibility = View.VISIBLE
            progressBar.visibility = View.VISIBLE
            progressBar.progress = if (now.endAt > now.startAt) {
                (now.progress() * 1000).toInt().coerceIn(0, 1000)
            } else {
                0
            }
        }

        val next = recent?.next
        if (next == null) {
            nextRow.visibility = View.GONE
        } else {
            nextRow.visibility = View.VISIBLE
            nextTimeText.text = "${timeFormat.format(next.startAt)} — ${timeFormat.format(next.endAt)}"
            nextTitleText.text = next.title.ifBlank { "精彩节目" }
        }
    }

    private fun updateLogo(url: String?) {
        logoToken++
        val token = logoToken
        logoView.setImageDrawable(null)
        if (!Configs.uiShowChannelLogo || url.isNullOrBlank()) {
            logoView.visibility = View.GONE
            return
        }
        logoView.visibility = View.VISIBLE
        Thread {
            val bitmap = loadBitmap(url)
            post {
                if (token == logoToken) {
                    if (bitmap != null) {
                        logoView.setImageBitmap(bitmap)
                    } else {
                        logoView.visibility = View.GONE
                    }
                }
            }
        }.start()
    }

    private fun loadBitmap(url: String): android.graphics.Bitmap? {
        return try {
            val connection = URL(url).openConnection() as HttpURLConnection
            connection.connectTimeout = 3_000
            connection.readTimeout = 3_000
            connection.useCaches = false
            if (connection.responseCode != 200) {
                connection.disconnect()
                null
            } else {
                connection.getInputStream().use { BitmapFactory.decodeStream(it) }
            }
        } catch (_: Exception) {
            null
        }
    }

    override fun onDetachedFromWindow() {
        handler.removeCallbacks(hideRunnable)
        super.onDetachedFromWindow()
    }
}
