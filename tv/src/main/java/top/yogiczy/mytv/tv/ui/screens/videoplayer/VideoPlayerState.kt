package top.yogiczy.mytv.tv.ui.screens.videoplayer

import android.view.SurfaceView
import android.view.TextureView
import top.yogiczy.mytv.tv.ui.screens.videoplayer.player.VideoPlayer
import top.yogiczy.mytv.tv.ui.utils.VideoPlayerDisplayMode

/**
 * 播放器状态：View 层直接读取字段并刷新界面。
 */
class VideoPlayerState(
    private val instance: VideoPlayer,
    private var defaultDisplayModeProvider: () -> VideoPlayerDisplayMode = { VideoPlayerDisplayMode.ORIGINAL },
) {
    var displayMode: VideoPlayerDisplayMode = defaultDisplayModeProvider()
    var aspectRatio: Float = 16f / 9f
    var error: String? = null
    var isBuffering: Boolean = false
    var isPlaying: Boolean = false
    var duration: Long = 0L
    var currentPosition: Long = 0L
    var metadata: VideoPlayer.Metadata = VideoPlayer.Metadata()

    var onChanged: (() -> Unit)? = null

    fun prepare(url: String) {
        error = null
        instance.prepare(url)
        onChanged?.invoke()
    }

    fun play() { instance.play(); onChanged?.invoke() }
    fun pause() { instance.pause(); onChanged?.invoke() }
    fun seekTo(position: Long) { instance.seekTo(position); onChanged?.invoke() }
    fun stop() { instance.stop(); onChanged?.invoke() }
    fun setVideoSurfaceView(surfaceView: SurfaceView) { instance.setVideoSurfaceView(surfaceView) }
    fun setVideoTextureView(textureView: TextureView) { instance.setVideoTextureView(textureView) }

    fun initialize() {
        instance.initialize()
        instance.onResolution { width, height ->
            if (width > 0 && height > 0) aspectRatio = width.toFloat() / height
            onChanged?.invoke()
        }
        instance.onError { ex ->
            error = ex?.let { "${it.errorCodeName}(${it.errorCode})" }
            onChanged?.invoke()
        }
        instance.onReady {
            error = null
            displayMode = defaultDisplayModeProvider()
            onChanged?.invoke()
        }
        instance.onBuffering {
            isBuffering = it
            if (it) error = null
            onChanged?.invoke()
        }
        instance.onIsPlayingChanged { isPlaying = it; onChanged?.invoke() }
        instance.onDurationChanged { duration = it; onChanged?.invoke() }
        instance.onCurrentPositionChanged { currentPosition = it; onChanged?.invoke() }
        instance.onMetadata { metadata = it; onChanged?.invoke() }
        instance.onInterrupt { onChanged?.invoke() }
    }

    fun release() {
        onChanged = null
        instance.release()
    }
}
