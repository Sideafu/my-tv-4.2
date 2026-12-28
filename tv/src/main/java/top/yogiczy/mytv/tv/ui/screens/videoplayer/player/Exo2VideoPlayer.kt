package top.yogiczy.mytv.tv.ui.screens.videoplayer.player

import android.content.Context
import android.net.Uri
import android.view.SurfaceView
import android.view.TextureView
import com.google.android.exoplayer2.C
import com.google.android.exoplayer2.ExoPlayer
import com.google.android.exoplayer2.MediaItem
import com.google.android.exoplayer2.PlaybackException
import com.google.android.exoplayer2.Player
import com.google.android.exoplayer2.DefaultRenderersFactory
import com.google.android.exoplayer2.source.ProgressiveMediaSource
import com.google.android.exoplayer2.source.hls.HlsMediaSource
import com.google.android.exoplayer2.source.rtsp.RtspMediaSource
import com.google.android.exoplayer2.upstream.DefaultDataSource
import com.google.android.exoplayer2.upstream.DefaultHttpDataSource
import com.google.android.exoplayer2.util.Util
import com.google.android.exoplayer2.video.MediaCodecVideoRenderer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import top.yogiczy.mytv.tv.ui.utils.Configs

/**
 * ExoPlayer2 实现（API 19 可用，不使用 Media3）。
 */
class Exo2VideoPlayer(
    private val context: Context,
    private val coroutineScope: CoroutineScope,
) : VideoPlayer(coroutineScope) {

    init {
        MediaCodecVideoRenderer.skipMultipleFramesOnSameVsync =
            Configs.videoPlayerSkipMultipleFramesOnSameVSync
    }

    private val player: ExoPlayer = ExoPlayer.Builder(
        context,
        DefaultRenderersFactory(context)
            .setEnableDecoderFallback(true)
            .setExtensionRendererMode(
                if (Configs.videoPlayerForceAudioSoftDecode)
                    DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER
                else DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON
            ),
    ).build().apply {
        playWhenReady = true
    }
    private var positionJob: Job? = null
    private var currentUrl: String = ""
    private var retriedAsProgressive = false

    private val listener = object : Player.Listener {
        override fun onVideoSizeChanged(videoSize: com.google.android.exoplayer2.video.VideoSize) {
            triggerResolution(videoSize.width, videoSize.height)
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            when (playbackState) {
                Player.STATE_BUFFERING -> triggerBuffering(true)
                Player.STATE_READY -> {
                    triggerReady()
                    triggerBuffering(false)
                    startPositionLoop()
                }
                Player.STATE_ENDED -> {
                    positionJob?.cancel()
                    triggerBuffering(false)
                }
                else -> triggerBuffering(false)
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            triggerIsPlayingChanged(isPlaying)
        }

        override fun onPlayerError(error: PlaybackException) {
            if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
                player.seekToDefaultPosition()
                player.prepare()
                return
            }
            if (error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED &&
                !retriedAsProgressive
            ) {
                retriedAsProgressive = true
                prepareInternal(currentUrl, C.CONTENT_TYPE_OTHER)
                return
            }
            positionJob?.cancel()
            triggerError(VideoPlayer.PlaybackException(error.errorCodeName, error.errorCode))
        }
    }

    override fun initialize() {
        super.initialize()
        player.addListener(listener)
    }

    override fun release() {
        positionJob?.cancel()
        player.removeListener(listener)
        player.release()
        super.release()
    }

    override fun prepare(url: String) {
        currentUrl = url
        retriedAsProgressive = false
        positionJob?.cancel()
        val uri = Uri.parse(url)
        val contentType = Util.inferContentType(uri)
        prepareInternal(url, contentType)
    }

    private fun prepareInternal(url: String, contentType: Int) {
        try {
            val uri = Uri.parse(url)
            val httpFactory = DefaultHttpDataSource.Factory()
                .setUserAgent(Configs.videoPlayerUserAgent)
                .setConnectTimeoutMs(Configs.videoPlayerLoadTimeout.toInt())
                .setReadTimeoutMs(Configs.videoPlayerLoadTimeout.toInt())
                .setAllowCrossProtocolRedirects(true)
            val dataSourceFactory = DefaultDataSource.Factory(context, httpFactory)

            val mediaSource = when (contentType) {
                C.CONTENT_TYPE_HLS -> HlsMediaSource.Factory(dataSourceFactory)
                    .createMediaSource(MediaItem.fromUri(uri))
                C.CONTENT_TYPE_RTSP -> RtspMediaSource.Factory()
                    .createMediaSource(MediaItem.fromUri(uri))
                else -> ProgressiveMediaSource.Factory(dataSourceFactory)
                    .createMediaSource(MediaItem.fromUri(uri))
            }

            if (Configs.videoPlayerStopPreviousMediaItem) {
                player.stop()
            }
            player.setMediaSource(mediaSource)
            player.prepare()
            triggerPrepared()
        } catch (ex: Exception) {
            triggerError(VideoPlayer.PlaybackException.UNSUPPORTED_TYPE)
        }
    }

    private fun startPositionLoop() {
        positionJob?.cancel()
        positionJob = coroutineScope.launch {
            while (isActive) {
                triggerCurrentPosition(player.currentPosition)
                delay(1000L)
            }
        }
    }

    override fun play() {
        player.play()
    }

    override fun pause() {
        player.pause()
    }

    override fun seekTo(position: Long) {
        player.seekTo(position)
    }

    override fun stop() {
        player.stop()
        player.clearMediaItems()
        positionJob?.cancel()
        super.stop()
    }

    override fun setVideoSurfaceView(surfaceView: SurfaceView) {
        player.setVideoSurfaceView(surfaceView)
    }

    override fun setVideoTextureView(textureView: TextureView) {
        player.setVideoTextureView(textureView)
    }
}
