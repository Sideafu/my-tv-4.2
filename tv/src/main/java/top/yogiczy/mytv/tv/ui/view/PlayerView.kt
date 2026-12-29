package top.yogiczy.mytv.tv.ui.view

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.Gravity
import android.view.SurfaceView
import android.view.TextureView
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import top.yogiczy.mytv.tv.ui.utils.Configs
import java.net.HttpURLConnection
import java.net.URL

class PlayerView(context: Context) : FrameLayout(context) {
    val aspectRatioLayout = AspectRatioFrameLayout(context)
    val surfaceView = SurfaceView(context)
    val textureView = TextureView(context).apply { visibility = View.GONE }
    private val statusText = context.tvText("", 18f, Color.WHITE).apply {
        gravity = Gravity.CENTER
        setBackgroundColor(Color.argb(180, 0, 0, 0))
        visibility = View.GONE
    }
    private val errorText = context.tvText("", 15f, Color.parseColor("#FFB4AB")).apply {
        gravity = Gravity.CENTER
        setBackgroundColor(Color.argb(190, 0, 0, 0))
        visibility = View.GONE
    }
    private val infoText = context.tvText("", 14f, Color.WHITE).apply {
        setBackgroundColor(Color.argb(150, 0, 0, 0))
        setPadding(context.dp(14), context.dp(8), context.dp(14), context.dp(8))
        visibility = View.GONE
    }
    private val fpsText = context.tvText("", 14f, Color.WHITE).apply {
        setBackgroundColor(Color.argb(150, 0, 0, 0))
        setPadding(context.dp(8), context.dp(4), context.dp(8), context.dp(4))
        visibility = View.GONE
    }
    private val layoutGrid = LayoutGridOverlay(context).apply {
        visibility = View.GONE
    }
    private val bottomInfo = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(context.dp(24), context.dp(12), context.dp(24), context.dp(12))
        setBackgroundColor(Color.argb(120, 0, 0, 0))
        visibility = View.GONE
    }
    private val channelTitle = context.tvText("", 20f, Color.WHITE)
    private val channelLogo = ImageView(context).apply {
        layoutParams = LinearLayout.LayoutParams(context.dp(48), context.dp(48)).apply {
            marginEnd = context.dp(8)
        }
        scaleType = ImageView.ScaleType.FIT_CENTER
        visibility = View.GONE
    }
    private val channelRow = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    private val programmeText = context.tvText("", 14f, Color.parseColor("#C4C6CF"))
    private var logoToken = 0
    private val timeText = context.tvText("", 15f, Color.WHITE).apply {
        setBackgroundColor(Color.argb(140, 0, 0, 0))
        setPadding(context.dp(12), context.dp(6), context.dp(12), context.dp(6))
    }
    private val progressBar = ProgressBar(
        context,
        null,
        android.R.attr.progressBarStyleHorizontal,
    ).apply {
        max = 1000
        visibility = View.GONE
    }

    init {
        isFocusable = true
        isFocusableInTouchMode = true
        setBackgroundColor(Color.BLACK)
        aspectRatioLayout.addView(
            surfaceView,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT),
        )
        aspectRatioLayout.addView(
            textureView,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT),
        )
        addView(
            aspectRatioLayout,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT, Gravity.CENTER),
        )
        addView(layoutGrid, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        addView(statusText, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        addView(errorText, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        addView(fpsText, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.START).apply {
            topMargin = context.dp(16)
            leftMargin = context.dp(16)
        })
        addView(infoText, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.START).apply {
            topMargin = context.dp(48)
            leftMargin = context.dp(16)
        })
        channelRow.addView(channelLogo)
        channelRow.addView(
            channelTitle,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
        )
        bottomInfo.addView(channelRow)
        bottomInfo.addView(programmeText)
        addView(bottomInfo, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
        addView(
            progressBar,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                context.dp(4),
                Gravity.BOTTOM,
            ),
        )
        addView(timeText, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END).apply {
            topMargin = context.dp(16)
            rightMargin = context.dp(16)
        })
    }

    fun applyRenderMode(useTextureView: Boolean) {
        surfaceView.visibility = if (useTextureView) View.GONE else View.VISIBLE
        textureView.visibility = if (useTextureView) View.VISIBLE else View.GONE
        aspectRatioLayout.requestLayout()
        requestLayout()
    }

    fun setAspectRatio(ratio: Float) {
        aspectRatioLayout.aspectRatio = ratio
        aspectRatioLayout.requestLayout()
        requestLayout()
    }

    fun showStatus(text: String?) {
        statusText.text = text
        statusText.visibility = if (text.isNullOrBlank()) View.GONE else View.VISIBLE
    }

    fun showError(error: String?) {
        errorText.text = error
        errorText.visibility = if (error.isNullOrBlank()) View.GONE else View.VISIBLE
    }

    fun setMetadata(text: String?) {
        infoText.text = text
        infoText.visibility = if (text.isNullOrBlank()) View.GONE else View.VISIBLE
    }

    fun setChannelInfo(channel: String, programme: String?, logoUrl: String? = null) {
        channelTitle.text = channel
        programmeText.text = programme ?: ""
        programmeText.visibility = if (programme.isNullOrBlank()) View.GONE else View.VISIBLE
        bottomInfo.visibility = if (channel.isBlank()) View.GONE else View.VISIBLE

        logoToken++
        channelLogo.setImageDrawable(null)
        if (!Configs.uiShowChannelLogo || logoUrl.isNullOrBlank()) {
            channelLogo.visibility = View.GONE
            return
        }
        channelLogo.visibility = View.VISIBLE
        val token = logoToken
        Thread {
            val bitmap = loadBitmap(logoUrl)
            post {
                if (token == logoToken) {
                    if (bitmap != null) channelLogo.setImageBitmap(bitmap) else channelLogo.visibility = View.GONE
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

    fun setTime(text: String?) {
        timeText.text = text ?: ""
        timeText.visibility = if (text.isNullOrBlank()) View.GONE else View.VISIBLE
    }

    fun setInfoVisible(visible: Boolean) {
        bottomInfo.visibility = if (visible) View.VISIBLE else View.GONE
    }

    fun isInfoVisible(): Boolean = bottomInfo.visibility == View.VISIBLE

    fun setProgrammeProgress(progress: Float?) {
        if (progress == null) {
            progressBar.visibility = View.GONE
        } else {
            progressBar.progress = (progress.coerceIn(0f, 1f) * 1000f).toInt()
            progressBar.visibility = View.VISIBLE
        }
    }

    fun setFps(text: String?) {
        fpsText.text = text ?: ""
        fpsText.visibility = if (text.isNullOrBlank()) View.GONE else View.VISIBLE
    }

    fun setLayoutGridVisible(visible: Boolean) {
        layoutGrid.visibility = if (visible) View.VISIBLE else View.GONE
    }
}

private class LayoutGridOverlay(context: Context) : View(context) {
    private val paint = Paint().apply {
        color = Color.argb(80, 255, 255, 255)
        strokeWidth = 1f
        style = Paint.Style.STROKE
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        for (i in 1 until 10) {
            val x = width * i / 10f
            val y = height * i / 10f
            canvas.drawLine(x, 0f, x, height.toFloat(), paint)
            canvas.drawLine(0f, y, width.toFloat(), y, paint)
        }
    }
}
