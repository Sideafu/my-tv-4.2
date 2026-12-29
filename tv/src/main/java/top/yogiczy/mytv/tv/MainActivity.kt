package top.yogiczy.mytv.tv

import android.app.Activity
import android.app.AlertDialog
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.Choreographer
import android.view.ViewGroup.LayoutParams
import android.widget.FrameLayout
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yogiczy.mytv.core.data.entities.channel.Channel
import top.yogiczy.mytv.core.data.entities.channel.ChannelGroup
import top.yogiczy.mytv.core.data.entities.channel.ChannelGroupList
import top.yogiczy.mytv.core.data.entities.channel.ChannelList
import top.yogiczy.mytv.core.data.entities.channel.ChannelGroupList.Companion.channelIdx
import top.yogiczy.mytv.core.data.entities.channel.ChannelGroupList.Companion.channelList
import top.yogiczy.mytv.core.data.entities.epg.EpgList
import top.yogiczy.mytv.core.data.entities.epg.EpgProgramme
import top.yogiczy.mytv.core.data.entities.epg.EpgProgrammeReserve
import top.yogiczy.mytv.core.data.entities.epg.EpgProgrammeReserveList
import top.yogiczy.mytv.core.data.entities.epg.EpgList.Companion.recentProgramme
import top.yogiczy.mytv.core.data.utils.ChannelUtil
import top.yogiczy.mytv.core.data.utils.Constants
import top.yogiczy.mytv.core.data.repositories.epg.EpgRepository
import top.yogiczy.mytv.core.data.repositories.iptv.IptvRepository
import top.yogiczy.mytv.tv.ui.screens.videoplayer.VideoPlayerState
import top.yogiczy.mytv.tv.ui.screens.videoplayer.player.Exo2VideoPlayer
import top.yogiczy.mytv.tv.ui.utils.Configs
import top.yogiczy.mytv.tv.ui.utils.VideoPlayerDisplayMode
import top.yogiczy.mytv.tv.ui.view.ChannelNumberView
import top.yogiczy.mytv.tv.ui.view.ChannelPanelView
import top.yogiczy.mytv.tv.ui.view.ChannelTempView
import top.yogiczy.mytv.tv.ui.view.ChannelUrlView
import top.yogiczy.mytv.tv.ui.view.DateTimeView
import top.yogiczy.mytv.tv.ui.view.EpgReverseView
import top.yogiczy.mytv.tv.ui.view.EpgView
import top.yogiczy.mytv.tv.ui.view.GuideView
import top.yogiczy.mytv.tv.ui.view.QuickOpView
import top.yogiczy.mytv.tv.ui.view.applyFullscreen
import top.yogiczy.mytv.tv.ui.view.HybridWebView
import top.yogiczy.mytv.tv.ui.view.PlayerView
import top.yogiczy.mytv.tv.ui.view.SettingsView
import top.yogiczy.mytv.tv.ui.view.VideoPlayerControllerView
import top.yogiczy.mytv.tv.ui.view.VideoPlayerDisplayModeView
import top.yogiczy.mytv.tv.ui.view.UpdateManager
import top.yogiczy.mytv.tv.utlis.HttpServer
import java.text.SimpleDateFormat
import java.util.Date

class MainActivity : Activity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private companion object {
        private const val PLAYER_ABSOLUTE_POSITION_THRESHOLD = 1000L * 60 * 60 * 24 * 365
        private const val PLAYER_POSITION_HOUR0 = -28800000L
    }
    private val handler = Handler(Looper.getMainLooper())

    private var channelGroupList = ChannelGroupList()
    private var epgList = EpgList()
    private var currentChannel: Channel = Channel()
    private var currentUrlIdx = 0
    private var currentPlaybackEpgProgramme: EpgProgramme? = null
    private var webShowing = false
    private var loading = false
    private var lastBackTime = 0L
    private val longPressConsumed = mutableSetOf<Int>()
    private var suppressNextBackUp = false
    private val digitBuffer = StringBuilder()
    private val digitRunnable = Runnable { clearDigits() }
    private var updateChecked = false
    private var lastRenderMode: Configs.VideoPlayerRenderMode? = null
    private var fpsRunning = false
    private var fpsStartNanos = 0L
    private var fpsFrames = 0
    private val fpsCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!fpsRunning || !Configs.debugShowFps || isFinishing) {
                playerView.setFps(null)
                return
            }
            if (fpsStartNanos == 0L) fpsStartNanos = frameTimeNanos
            fpsFrames++
            val elapsed = frameTimeNanos - fpsStartNanos
            if (elapsed >= 1_000_000_000L) {
                val fps = (fpsFrames * 1_000_000_000.0 / elapsed).toInt()
                playerView.setFps("FPS: $fps")
                fpsFrames = 0
                fpsStartNanos = frameTimeNanos
            }
            if (fpsRunning) Choreographer.getInstance().postFrameCallback(this)
        }
    }

    private lateinit var player: Exo2VideoPlayer
    private lateinit var playerState: VideoPlayerState
    private lateinit var playerView: PlayerView
    private lateinit var dateTimeView: DateTimeView
    private lateinit var channelNumberView: ChannelNumberView
    private lateinit var channelTempView: ChannelTempView
    private lateinit var guideView: GuideView
    private lateinit var channelPanel: ChannelPanelView
    private lateinit var settingsView: SettingsView
    private lateinit var quickOpView: QuickOpView
    private lateinit var epgView: EpgView
    private lateinit var epgReverseView: EpgReverseView
    private lateinit var channelUrlView: ChannelUrlView
    private lateinit var videoPlayerControllerView: VideoPlayerControllerView
    private lateinit var videoPlayerDisplayModeView: VideoPlayerDisplayModeView
    private lateinit var webView: HybridWebView
    private lateinit var clockRunnable: Runnable
    private lateinit var updateManager: UpdateManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyFullscreen()
        window.setBackgroundDrawable(ColorDrawable(Color.BLACK))

        player = Exo2VideoPlayer(this, scope)
        playerState = VideoPlayerState(player) { Configs.videoPlayerDisplayMode }
        playerState.onChanged = ::updatePlayerUi
        playerView = PlayerView(this)

        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            addView(playerView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        }
        dateTimeView = DateTimeView(this)
        channelTempView = ChannelTempView(this)
        channelNumberView = ChannelNumberView(this)
        root.addView(dateTimeView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        root.addView(channelTempView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        root.addView(channelNumberView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        channelPanel = ChannelPanelView(
            context = this,
            onChannelSelected = { channel ->
                playChannel(channel)
                channelPanel.hide()
                playerView.requestFocus()
            },
            onClose = {
                channelPanel.hide()
                playerView.requestFocus()
            },
        )
        settingsView = SettingsView(
            context = this,
            onClose = { hideSettings() },
            onReload = {
                loadData()
                updatePlayerUi()
                updateDebugOverlays()
            },
            onShowGuide = { guideView.show() },
        )
        webView = HybridWebView(this).apply {
            onPageFinished = { }
            onVideoResolutionChanged = { width, height ->
                playerState.metadata = playerState.metadata.copy(
                    videoWidth = width,
                    videoHeight = height,
                )
                playerState.onChanged?.invoke()
                channelTempView.visibility = View.GONE
            }
        }
        root.addView(webView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        channelPanel.visibility = View.GONE
        settingsView.visibility = View.GONE
        webView.visibility = View.GONE
        root.addView(channelPanel, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        root.addView(settingsView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        quickOpView = QuickOpView(
            context = this,
            onShowEpg = { showEpgView() },
            onShowChannelUrl = { showChannelUrlView() },
            onShowDisplayMode = { showDisplayModeDialog() },
            onShowVideoPlayerController = { showPlayerControllerDialog() },
            onShowSettings = { hideQuickOp(); showSettings() },
            onClearCache = { clearCache() },
            onClose = { hideQuickOp() },
        )
        quickOpView.visibility = View.GONE
        root.addView(quickOpView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        epgView = EpgView(
            context = this,
            onProgrammePlayback = { programme -> playEpgProgramme(programme) },
            onProgrammeReserve = { programme -> reverseEpgProgrammeOrNot(programme) },
            onChannelSelected = { channel ->
                playChannel(channel)
                hideEpgView()
                playerView.requestFocus()
            },
            onClose = { hideEpgView() },
        )
        epgView.visibility = View.GONE
        root.addView(epgView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        channelUrlView = ChannelUrlView(
            context = this,
            onUrlSelected = { url -> selectUrl(url) },
            onClose = { hideChannelUrlView() },
        )
        channelUrlView.visibility = View.GONE
        root.addView(channelUrlView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        guideView = GuideView(this) { closeGuide() }
        root.addView(guideView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        epgReverseView = EpgReverseView(
            context = this,
            scope = scope,
            onConfirmReserve = { reserve ->
                channelGroupList.channelList
                    .firstOrNull { it.name == reserve.channel }
                    ?.let { playChannel(it) }
            },
            onDeleteReserve = { reserve ->
                Configs.epgChannelReserveList =
                    EpgProgrammeReserveList(Configs.epgChannelReserveList - reserve)
            },
            onClose = {
                when {
                    guideView.isShowing() -> guideView.requestFocus()
                    settingsView.visibility == View.VISIBLE -> settingsView.requestFocus()
                    channelPanel.visibility == View.VISIBLE -> channelPanel.requestFocus()
                    quickOpView.visibility == View.VISIBLE -> quickOpView.requestFocus()
                    epgView.visibility == View.VISIBLE -> epgView.requestFocus()
                    channelUrlView.visibility == View.VISIBLE -> channelUrlView.requestFocus()
                    else -> playerView.requestFocus()
                }
            },
        )
        epgReverseView.visibility = View.GONE
        root.addView(epgReverseView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        videoPlayerControllerView = VideoPlayerControllerView(
            context = this,
            isPlayingProvider = { playerState.isPlaying },
            isBufferingProvider = { playerState.isBuffering },
            currentPositionProvider = {
                if (playerState.currentPosition >= PLAYER_ABSOLUTE_POSITION_THRESHOLD) playerState.currentPosition
                else PLAYER_POSITION_HOUR0 + playerState.currentPosition
            },
            durationProvider = {
                if (playerState.currentPosition >= PLAYER_ABSOLUTE_POSITION_THRESHOLD) {
                    val playback = currentPlaybackEpgProgramme
                    if (playback != null) playback.startAt to playback.endAt
                    else {
                        val now = epgList.recentProgramme(currentChannel)?.now
                        (now?.startAt ?: PLAYER_POSITION_HOUR0) to (now?.endAt ?: PLAYER_POSITION_HOUR0)
                    }
                } else PLAYER_POSITION_HOUR0 to (PLAYER_POSITION_HOUR0 + playerState.duration)
            },
            lineLabelProvider = {
                if (currentChannel.urlList.size > 1) "线路 ${currentUrlIdx + 1} / ${currentChannel.urlList.size}" else ""
            },
            displayModeLabelProvider = { Configs.videoPlayerDisplayMode.label },
            onPlay = { playerState.play() },
            onPause = { playerState.pause() },
            onStop = {
                playerState.stop()
                playCurrent()
            },
            onSwitchLine = { delta ->
                val urls = currentChannel.urlList
                if (urls.size > 1) {
                    currentUrlIdx = (currentUrlIdx + delta + urls.size) % urls.size
                    currentPlaybackEpgProgramme = null
                    playCurrent()
                }
            },
            onShowDisplayMode = {
                videoPlayerControllerView.hide()
                videoPlayerDisplayModeView.show()
            },
            onSeekTo = { playerState.seekTo(it) },
            onClose = { hideVideoPlayerController() },
        )
        videoPlayerControllerView.visibility = View.GONE
        root.addView(videoPlayerControllerView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        videoPlayerDisplayModeView = VideoPlayerDisplayModeView(
            context = this,
            currentDisplayModeProvider = { Configs.videoPlayerDisplayMode },
            onDisplayModeSelected = { mode ->
                Configs.videoPlayerDisplayMode = mode
                playerState.displayMode = mode
                updatePlayerUi()
            },
            onApplyToGlobal = {
                Configs.videoPlayerDisplayMode = playerState.displayMode
                updatePlayerUi()
                toast("已应用到全局")
                videoPlayerDisplayModeView.hide()
            },
            onClose = { hideVideoPlayerDisplayMode() },
        )
        videoPlayerDisplayModeView.visibility = View.GONE
        root.addView(videoPlayerDisplayModeView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        setContentView(root)

        val initialRenderMode = Configs.videoPlayerRenderMode
        lastRenderMode = initialRenderMode
        val useTexture = initialRenderMode == Configs.VideoPlayerRenderMode.TEXTURE_VIEW
        playerView.applyRenderMode(useTexture)
        if (useTexture) {
            playerState.setVideoTextureView(playerView.textureView)
        } else {
            playerState.setVideoSurfaceView(playerView.surfaceView)
        }
        playerState.initialize()
        player.onError { ex ->
            if (ex != null) runOnUiThread { handlePlaybackError() }
        }
        player.onInterrupt {
            runOnUiThread {
                if (!webShowing && currentChannel.urlList.isNotEmpty()) {
                    currentPlaybackEpgProgramme?.let { playEpgProgramme(it) } ?: run {
                        playCurrent()
                    }
                }
            }
        }

        clockRunnable = Runnable { updateClock() }
        handler.post(clockRunnable)

        requestStoragePermission()
        HttpServer.start(applicationContext)
        updateManager = UpdateManager(this, scope)
        showAgreementOrLoad()
    }

    override fun onResume() {
        super.onResume()
        applyFullscreen()
        if (isFinishing) return
        if (webShowing) {
            webView.onResume()
        } else {
            if (currentChannel.urlList.isNotEmpty()) playerState.play()
        }
        updateDebugOverlays()
    }

    override fun onPause() {
        super.onPause()
        fpsRunning = false
        if (webShowing) {
            webView.onPause()
        } else {
            playerState.pause()
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 1 &&
            grantResults.isNotEmpty() &&
            grantResults[0] == PackageManager.PERMISSION_GRANTED &&
            channelGroupList.isEmpty()
        ) {
            loadData()
        }
    }

    private fun stopWebOnly() {
        webShowing = false
        webView.stopLoading()
        webView.onPause()
        webView.visibility = View.GONE
    }

    private fun getUrlHost(url: String): String {
        return url.split("://").getOrElse(1) { "" }.split("/").firstOrNull() ?: url
    }

    private fun playNative() {
        val channel = currentChannel
        val urls = channel.urlList
        if (urls.isEmpty()) {
            playerView.showError("没有播放地址")
            return
        }
        val url = urls.getOrNull(currentUrlIdx) ?: urls.firstOrNull() ?: return
        Configs.iptvPlayableHostList += getUrlHost(url)
        playerState.prepare(url)
        playerState.play()
        updateChannelInfo()
    }

    private fun showAgreementOrLoad() {
        if (Configs.appAgreementAgreed) {
            scheduleUpdateCheck()
            loadData()
        } else {
            AlertDialog.Builder(this)
                .setTitle("使用协议")
                .setMessage("本应用使用本地 M3U/EPG 和网页直播，请自行确认使用内容来源。")
                .setCancelable(false)
                .setPositiveButton("同意") { _, _ ->
                    Configs.appAgreementAgreed = true
                    scheduleUpdateCheck()
                    loadData()
                }
                .setNegativeButton("退出") { _, _ -> finish() }
                .show()
        }
    }

    private fun requestStoragePermission() {
        if (Build.VERSION.SDK_INT >= 23 &&
            checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(
                arrayOf(android.Manifest.permission.READ_EXTERNAL_STORAGE),
                1,
            )
        }
    }

    private fun scheduleUpdateCheck() {
        if (updateChecked) return
        updateChecked = true
        scope.launch {
            delay(3_000L)
            if (isFinishing) return@launch
            val version = try {
                packageManager.getPackageInfo(packageName, 0).versionName ?: ""
            } catch (_: Exception) {
                ""
            }
            updateManager.checkUpdate(
                currentVersion = version,
                channel = Configs.updateChannel,
                forceRemind = Configs.updateForceRemind,
                showNoUpdateToast = false,
                suppressIfSeen = true,
            )
        }
    }

    private suspend fun <T> retry(block: suspend () -> T): T {
        var lastError: Throwable? = null
        repeat(Constants.HTTP_RETRY_COUNT.toInt()) { attempt ->
            try {
                return block()
            } catch (ex: Exception) {
                lastError = ex
                if (attempt < Constants.HTTP_RETRY_COUNT.toInt() - 1) {
                    delay(Constants.HTTP_RETRY_INTERVAL)
                }
            }
        }
        throw lastError ?: Exception("请求失败")
    }

    private fun applyHybridUrls(groupList: ChannelGroupList): ChannelGroupList {
        val mode = Configs.iptvHybridMode
        if (mode == Configs.IptvHybridMode.DISABLE) return groupList
        return ChannelGroupList(groupList.map { group ->
            group.copy(
                channelList = ChannelList(
                    group.channelList.map { channel ->
                        val webUrls = ChannelUtil.getHybridWebViewUrl(channel.name) ?: emptyList()
                        channel.copy(
                            urlList = if (mode == Configs.IptvHybridMode.HYBRID_FIRST) {
                                webUrls.plus(channel.urlList)
                            } else {
                                channel.urlList.plus(webUrls)
                            },
                        )
                    },
                ),
            )
        })
    }

    private fun loadData() {
        if (loading) return
        loading = true
        scope.launch {
            try {
                playerView.showStatus("加载中...")
                val groups = retry {
                    IptvRepository(Configs.iptvSourceCurrent)
                        .getChannelGroupList(Configs.iptvSourceCacheTime)
                }
                channelGroupList = withContext(Dispatchers.Default) { applyHybridUrls(groups) }
                val channels = channelGroupList.channelList
                if (channels.isEmpty()) {
                    playerView.showStatus("没有频道")
                    return@launch
                }
                val idx = Configs.iptvLastChannelIdx.coerceIn(0, channels.lastIndex)
                currentChannel = channels[idx]
                currentUrlIdx = 0
                playerView.showStatus(null)
                playCurrent()
                loadEpg()
            } catch (ex: Exception) {
                playerView.showStatus("加载失败：${ex.message}")
            } finally {
                loading = false
            }
        }
    }

    private fun loadEpg() {
        if (!Configs.epgEnable || channelGroupList.isEmpty()) return
        scope.launch {
            try {
                val channels = channelGroupList.flatMap { group -> group.channelList.map { it.name } }
                epgList = EpgRepository(Configs.epgSourceCurrent)
                    .getEpgList(channels, Configs.epgRefreshTimeThreshold)
                updateChannelInfo()
            } catch (_: Exception) {
                epgList = EpgList()
            }
        }
    }

    private fun playChannel(channel: Channel) {
        currentChannel = channel
        currentPlaybackEpgProgramme = null
        currentUrlIdx = channel.urlList.indexOfFirst {
            Configs.iptvPlayableHostList.contains(getUrlHost(it))
        }.coerceAtLeast(0)
        Configs.iptvLastChannelIdx = channelGroupList.channelIdx(channel).coerceAtLeast(0)
        playCurrent()
    }

    private fun playCurrent() {
        if (webShowing) stopWebOnly()
        val channel = currentChannel
        val urls = channel.urlList
        if (urls.isEmpty()) {
            playerView.showError("没有播放地址")
            return
        }

        currentPlaybackEpgProgramme?.let {
            playEpgProgramme(it)
            return
        }

        val url = urls.getOrNull(currentUrlIdx) ?: urls.firstOrNull() ?: return
        if (ChannelUtil.isHybridWebViewUrl(url)) {
            showWeb(url)
            return
        }

        playNative()
    }

    private fun handlePlaybackError() {
        if (currentPlaybackEpgProgramme != null) {
            currentPlaybackEpgProgramme = null
            playerView.showError("回放播放失败，请稍后重试")
            return
        }
        val urls = currentChannel.urlList
        val url = urls.getOrNull(currentUrlIdx) ?: return
        if (!ChannelUtil.isHybridWebViewUrl(url)) {
            Configs.iptvPlayableHostList -= getUrlHost(url)
        }
        if (currentUrlIdx + 1 < urls.size) {
            currentUrlIdx++
            playCurrent()
        } else {
            playerView.showError("播放失败，请稍后重试")
        }
    }

    private fun showWeb(url: String) {
        val realUrl = if (ChannelUtil.isHybridWebViewUrl(url)) {
            url.removePrefix(ChannelUtil.HYBRID_WEB_VIEW_URL_PREFIX)
        } else url
        webShowing = true
        webView.visibility = View.VISIBLE
        webView.bringToFront()
        webView.load(realUrl)
        webView.requestWebFocus()
        playerState.pause()
        playerView.showError(null)
    }

    private fun hideWeb() {
        stopWebOnly()
        val urls = currentChannel.urlList
        val next = ((currentUrlIdx + 1) until urls.size)
            .plus(0 until currentUrlIdx)
            .firstOrNull { !ChannelUtil.isHybridWebViewUrl(urls[it]) }
        if (next != null) {
            currentUrlIdx = next
            playNative()
        } else {
            playerView.showError("没有可用的直播地址")
        }
        playerView.requestFocus()
    }

    private fun showChannelPanel() {
        channelPanel.show(channelGroupList, currentChannel, epgList)
    }

    private fun hideChannelPanel() {
        channelPanel.hide()
        playerView.requestFocus()
    }

    private fun showQuickOp() {
        quickOpView.show(
            current = currentChannel,
            currentUrlIdx = currentUrlIdx,
            channelNumber = channelGroupList.channelList.indexOf(currentChannel).let {
                if (it < 0) 0 else it + 1
            }.toString(),
            epgList = epgList,
        )
    }

    private fun hideQuickOp() {
        quickOpView.hide()
        if (epgView.visibility != View.VISIBLE &&
            channelUrlView.visibility != View.VISIBLE
        ) {
            playerView.requestFocus()
        }
    }

    private fun showEpgView() {
        hideQuickOp()
        epgView.show(
            epgList = epgList,
            currentChannel = currentChannel,
            channels = channelGroupList.channelList,
            supportPlayback = ChannelUtil.urlSupportPlayback(
                currentChannel.urlList.getOrNull(currentUrlIdx) ?: "",
            ),
        )
    }

    private fun hideEpgView() {
        epgView.hide()
        if (channelUrlView.visibility != View.VISIBLE) {
            playerView.requestFocus()
        }
    }

    private fun showChannelUrlView() {
        hideQuickOp()
        channelUrlView.show(channel = currentChannel, currentUrlIdx = currentUrlIdx)
    }

    private fun hideChannelUrlView() {
        channelUrlView.hide()
        playerView.requestFocus()
    }

    private fun selectUrl(url: String) {
        val urls = currentChannel.urlList
        val idx = urls.indexOf(url)
        if (idx < 0) return
        hideChannelUrlView()
        currentUrlIdx = idx
        currentPlaybackEpgProgramme = null
        playCurrent()
    }

    private fun playEpgProgramme(programme: EpgProgramme) {
        currentPlaybackEpgProgramme = programme
        hideEpgView()
        val urls = currentChannel.urlList
        val url = urls.getOrNull(currentUrlIdx) ?: return
        if (ChannelUtil.isHybridWebViewUrl(url)) {
            showWeb(url)
            return
        }
        val timeFormat = SimpleDateFormat("yyyyMMddHHmmss", java.util.Locale.getDefault())
        val query = listOf(
            "playseek=",
            timeFormat.format(programme.startAt),
            "-",
            timeFormat.format(programme.endAt),
        ).joinToString("")
        val withQuery = if (url.contains("?")) "$url&$query" else "$url?$query"
        playerState.prepare(ChannelUtil.urlToCanPlayback(withQuery))
        playerState.play()
        updateChannelInfo()
    }

    private fun reverseEpgProgrammeOrNot(programme: EpgProgramme) {
        val channelName = currentChannel.name
        val existing = Configs.epgChannelReserveList.any {
            it.channel == channelName && it.programme == programme.title
        }
        if (existing) {
            Configs.epgChannelReserveList = EpgProgrammeReserveList(
                Configs.epgChannelReserveList.filterNot {
                    it.channel == channelName && it.programme == programme.title
                },
            )
            toast("取消预约：${programme.title}")
        } else {
            Configs.epgChannelReserveList = EpgProgrammeReserveList(
                Configs.epgChannelReserveList + EpgProgrammeReserve(
                    channel = channelName,
                    programme = programme.title,
                    startAt = programme.startAt,
                    endAt = programme.endAt,
                ),
            )
            toast("已预约：${programme.title}")
        }
    }

    private fun clearCache() {
        hideQuickOp()
        Configs.iptvPlayableHostList = emptySet()
        scope.launch {
            runCatching { IptvRepository(Configs.iptvSourceCurrent).clearCache() }
            runCatching { EpgRepository(Configs.epgSourceCurrent).clearCache() }
            toast("缓存已清除，请重启应用")
        }
    }

    private fun showDisplayModeDialog() {
        hideQuickOp()
        videoPlayerControllerView.hide()
        videoPlayerDisplayModeView.show()
    }

    private fun showPlayerControllerDialog() {
        hideQuickOp()
        videoPlayerControllerView.show()
    }

    private fun hideVideoPlayerController() {
        videoPlayerControllerView.hide()
        videoPlayerDisplayModeView.hide()
        playerView.requestFocus()
    }

    private fun hideVideoPlayerDisplayMode() {
        videoPlayerDisplayModeView.hide()
        if (videoPlayerControllerView.visibility == View.VISIBLE) videoPlayerControllerView.requestFocus()
        else playerView.requestFocus()
    }

    private fun showSettings() {
        settingsView.show()
    }

    private fun closeGuide() {
        guideView.hide()
        if (settingsView.visibility == View.VISIBLE) {
            settingsView.requestFocus()
        } else {
            playerView.requestFocus()
        }
    }

    private fun hideSettings() {
        settingsView.hide()
        playerView.requestFocus()
    }

    private fun selectChannelByIndex(index: Int) {
        val channels = channelGroupList.channelList
        val channel = channels.getOrNull(index) ?: return
        playChannel(channel)
    }

    private fun channelPrev() {
        if (Configs.iptvChannelChangeFlip) {
            channelNextInternal()
        } else {
            channelPrevInternal()
        }
    }

    private fun channelNext() {
        if (Configs.iptvChannelChangeFlip) {
            channelPrevInternal()
        } else {
            channelNextInternal()
        }
    }

    private fun channelPrevInternal() {
        getPrevFavoriteChannel()?.let {
            playChannel(it)
            return
        }
        val channels = channelGroupList.channelList
        if (channels.isEmpty()) return
        val idx = channels.indexOfFirst { it == currentChannel }.let {
            if (it < 0) 0 else (it - 1 + channels.size) % channels.size
        }
        playChannel(channels[idx])
    }

    private fun channelNextInternal() {
        getNextFavoriteChannel()?.let {
            playChannel(it)
            return
        }
        val channels = channelGroupList.channelList
        if (channels.isEmpty()) return
        val idx = channels.indexOfFirst { it == currentChannel }.let {
            if (it < 0) 0 else (it + 1) % channels.size
        }
        playChannel(channels[idx])
    }

    private fun favoriteChannels(): List<Channel> {
        if (!Configs.iptvChannelFavoriteEnable || !Configs.iptvChannelFavoriteListVisible) return emptyList()
        val favorites = Configs.iptvChannelFavoriteList
        return channelGroupList.channelList.filter { it.name in favorites }
    }

    private fun getPrevFavoriteChannel(): Channel? {
        val favorites = favoriteChannels()
        if (favorites.isEmpty()) return null
        val idx = favorites.indexOfFirst { it == currentChannel }
        return when {
            idx > 0 -> favorites[idx - 1]
            idx == 0 && Configs.iptvChannelFavoriteChangeBoundaryJumpOut -> {
                Configs.iptvChannelFavoriteListVisible = false
                channelGroupList.channelList.lastOrNull()
            }
            else -> favorites.last()
        }
    }

    private fun getNextFavoriteChannel(): Channel? {
        val favorites = favoriteChannels()
        if (favorites.isEmpty()) return null
        val idx = favorites.indexOfFirst { it == currentChannel }
        return when {
            idx >= 0 && idx < favorites.lastIndex -> favorites[idx + 1]
            idx == favorites.lastIndex && Configs.iptvChannelFavoriteChangeBoundaryJumpOut -> {
                Configs.iptvChannelFavoriteListVisible = false
                channelGroupList.channelList.firstOrNull()
            }
            else -> favorites.first()
        }
    }

    private fun switchUrl(direction: Int) {
        val urls = currentChannel.urlList
        if (urls.size <= 1) return
        val next = (currentUrlIdx + direction + urls.size) % urls.size
        currentUrlIdx = next
        currentPlaybackEpgProgramme = null
        playCurrent()
        toast("线路 ${next + 1}")
    }

    private fun clearDigits() {
        digitBuffer.clear()
        handler.removeCallbacks(digitRunnable)
        channelNumberView.hide()
    }

    private fun handleDigit(value: Int) {
        if (!Configs.iptvChannelNoSelectEnable) return
        clearDigits()
        digitBuffer.append(value)
        channelNumberView.show(digitBuffer.toString(), 2_000L)
        handler.postDelayed(digitRunnable, 2_000L)
        val index = digitBuffer.toString().toIntOrNull()?.minus(1)
        if (index != null && index >= 0) selectChannelByIndex(index)
    }

    private fun updatePlayerUi() {
        if (isFinishing) return
        runOnUiThread {
            val displayMode = playerState.displayMode
            playerView.setAspectRatio(
                when (displayMode) {
                    VideoPlayerDisplayMode.FILL -> 0f
                    VideoPlayerDisplayMode.CROP -> 21f / 9f
                    VideoPlayerDisplayMode.FOUR_THREE -> 4f / 3f
                    VideoPlayerDisplayMode.SIXTEEN_NINE -> 16f / 9f
                    VideoPlayerDisplayMode.WIDE -> 2.35f
                    VideoPlayerDisplayMode.ORIGINAL -> playerState.aspectRatio
                },
            )
            playerView.showError(playerState.error)
            playerView.showStatus(
                if (playerState.isBuffering && playerState.error == null) "加载中..." else null,
            )
            if (Configs.debugShowVideoPlayerMetadata) {
                playerView.setMetadata(
                    buildString {
                        append("视频 ").append(playerState.metadata.videoMimeType)
                        append(" ${playerState.metadata.videoWidth}x${playerState.metadata.videoHeight}")
                        append(" 解码器 ${playerState.metadata.videoDecoder}")
                        append(" 音频 ${playerState.metadata.audioMimeType}")
                    },
                )
            } else {
                playerView.setMetadata(null)
            }
        }
    }

    private fun updateChannelInfo() {
        val recent = epgList.recentProgramme(currentChannel)
        channelTempView.show(
            channel = currentChannel,
            urlIdx = currentUrlIdx,
            recent = recent,
            autoHide = true,
            autoHideDelay = Constants.UI_TEMP_CHANNEL_SCREEN_SHOW_DURATION,
        )
        updateProgrammeProgress()
    }

    private fun updateDebugOverlays() {
        playerView.setLayoutGridVisible(Configs.debugShowLayoutGrids)
        val renderMode = Configs.videoPlayerRenderMode
        if (lastRenderMode != renderMode) {
            lastRenderMode = renderMode
            val useTexture = renderMode == Configs.VideoPlayerRenderMode.TEXTURE_VIEW
            playerView.applyRenderMode(useTexture)
            if (useTexture) {
                playerState.setVideoTextureView(playerView.textureView)
            } else {
                playerState.setVideoSurfaceView(playerView.surfaceView)
            }
        }
        if (Configs.debugShowFps) {
            if (!fpsRunning) {
                fpsRunning = true
                fpsStartNanos = 0L
                fpsFrames = 0
                Choreographer.getInstance().postFrameCallback(fpsCallback)
            }
        } else {
            fpsRunning = false
            playerView.setFps(null)
        }
    }

    private fun updateProgrammeProgress() {
        val recent = epgList.recentProgramme(currentChannel)
        val current = recent?.now
        val progress = if (current != null && current.endAt > current.startAt) {
            (System.currentTimeMillis() - current.startAt).toFloat() / (current.endAt - current.startAt)
        } else null
        channelTempView.setProgramme(recent)
        playerView.setProgrammeProgress(
            if (Configs.uiShowEpgProgrammePermanentProgress) progress else null,
        )
    }

    private fun updateClock() {
        handler.postDelayed(clockRunnable, 1_000L)
        if (isFinishing) return
        val now = System.currentTimeMillis()
        if (channelPanel.visibility == View.VISIBLE ||
            settingsView.visibility == View.VISIBLE ||
            quickOpView.visibility == View.VISIBLE ||
            epgView.visibility == View.VISIBLE ||
            channelUrlView.visibility == View.VISIBLE ||
            videoPlayerControllerView.visibility == View.VISIBLE ||
            videoPlayerDisplayModeView.visibility == View.VISIBLE ||
            guideView.isShowing() ||
            webShowing
        ) {
            dateTimeView.visibility = View.GONE
        } else {
            dateTimeView.update(now)
        }
        channelPanel.refreshTime(
            SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(Date(now)),
        )
        quickOpView.refreshTime(
            SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(Date(now)),
        )
        updateProgrammeProgress()
        updateDebugOverlays()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_UP) {
            if (longPressConsumed.remove(event.keyCode)) return true
            if (suppressNextBackUp && event.keyCode == KeyEvent.KEYCODE_BACK) {
                suppressNextBackUp = false
                return true
            }
            if (hasOverlay()) {
                return if (event.keyCode == KeyEvent.KEYCODE_BACK) true
                else super.dispatchKeyEvent(event)
            }
            if (!isMainHandledKey(event.keyCode)) return super.dispatchKeyEvent(event)
            return handleMainKeyUp(event.keyCode)
        }
        if (event.action != KeyEvent.ACTION_DOWN) {
            return super.dispatchKeyEvent(event)
        }
        if (event.repeatCount == 0) longPressConsumed.clear()

        if (epgReverseView.visibility == View.VISIBLE) {
            if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                if (event.repeatCount == 0) {
                    suppressNextBackUp = true
                    epgReverseView.hide()
                    playerView.requestFocus()
                }
                return true
            }
            return super.dispatchKeyEvent(event)
        }
        if (guideView.isShowing()) {
            if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                if (event.repeatCount == 0) {
                    suppressNextBackUp = true
                    closeGuide()
                }
                return true
            }
            return super.dispatchKeyEvent(event)
        }
        if (settingsView.visibility == View.VISIBLE) {
            if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                if (event.repeatCount == 0) {
                    suppressNextBackUp = true
                    hideSettings()
                }
                return true
            }
            return super.dispatchKeyEvent(event)
        }
        if (channelPanel.visibility == View.VISIBLE) {
            if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                if (event.repeatCount == 0) {
                    suppressNextBackUp = true
                    hideChannelPanel()
                }
                return true
            }
            return super.dispatchKeyEvent(event)
        }
        if (quickOpView.visibility == View.VISIBLE) {
            if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                if (event.repeatCount == 0) {
                    suppressNextBackUp = true
                    hideQuickOp()
                }
                return true
            }
            return super.dispatchKeyEvent(event)
        }
        if (epgView.visibility == View.VISIBLE) {
            if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                if (event.repeatCount == 0) {
                    suppressNextBackUp = true
                    hideEpgView()
                }
                return true
            }
            return super.dispatchKeyEvent(event)
        }
        if (channelUrlView.visibility == View.VISIBLE) {
            if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                if (event.repeatCount == 0) {
                    suppressNextBackUp = true
                    hideChannelUrlView()
                }
                return true
            }
            return super.dispatchKeyEvent(event)
        }
        if (videoPlayerControllerView.visibility == View.VISIBLE) {
            if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                if (event.repeatCount == 0) {
                    suppressNextBackUp = true
                    hideVideoPlayerController()
                }
                return true
            }
            return super.dispatchKeyEvent(event)
        }
        if (videoPlayerDisplayModeView.visibility == View.VISIBLE) {
            if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                if (event.repeatCount == 0) {
                    suppressNextBackUp = true
                    hideVideoPlayerDisplayMode()
                }
                return true
            }
            return super.dispatchKeyEvent(event)
        }
        if (webShowing) {
            if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                if (event.repeatCount == 0) {
                    suppressNextBackUp = true
                    hideWeb()
                }
                return true
            }
            return super.dispatchKeyEvent(event)
        }

        if (!isMainHandledKey(event.keyCode)) return super.dispatchKeyEvent(event)
        if (event.repeatCount == 0) return true
        if (event.repeatCount == 1) {
            if (performMainLong(event.keyCode)) {
                longPressConsumed.add(event.keyCode)
            }
            return true
        }
        return true
    }

    private fun hasOverlay(): Boolean =
        guideView.isShowing() || settingsView.visibility == View.VISIBLE ||
            channelPanel.visibility == View.VISIBLE || quickOpView.visibility == View.VISIBLE ||
            epgView.visibility == View.VISIBLE || channelUrlView.visibility == View.VISIBLE ||
            epgReverseView.visibility == View.VISIBLE ||
            videoPlayerControllerView.visibility == View.VISIBLE ||
            videoPlayerDisplayModeView.visibility == View.VISIBLE ||
            webShowing

    private fun isMainHandledKey(keyCode: Int): Boolean = when (keyCode) {
        KeyEvent.KEYCODE_BACK,
        KeyEvent.KEYCODE_MENU,
        KeyEvent.KEYCODE_SETTINGS,
        KeyEvent.KEYCODE_HELP,
        KeyEvent.KEYCODE_H,
        KeyEvent.KEYCODE_DPAD_CENTER,
        KeyEvent.KEYCODE_ENTER,
        KeyEvent.KEYCODE_NUMPAD_ENTER,
        KeyEvent.KEYCODE_DPAD_UP,
        KeyEvent.KEYCODE_DPAD_DOWN,
        KeyEvent.KEYCODE_DPAD_LEFT,
        KeyEvent.KEYCODE_DPAD_RIGHT,
        KeyEvent.KEYCODE_CHANNEL_UP,
        KeyEvent.KEYCODE_CHANNEL_DOWN,
        in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> true
        else -> false
    }

    private fun performMainLong(keyCode: Int): Boolean = when (keyCode) {
        KeyEvent.KEYCODE_DPAD_CENTER,
        KeyEvent.KEYCODE_ENTER,
        KeyEvent.KEYCODE_NUMPAD_ENTER -> {
            showQuickOp()
            true
        }
        KeyEvent.KEYCODE_DPAD_LEFT -> {
            showEpgView()
            true
        }
        KeyEvent.KEYCODE_DPAD_RIGHT -> {
            showChannelUrlView()
            true
        }
        KeyEvent.KEYCODE_DPAD_DOWN,
        KeyEvent.KEYCODE_CHANNEL_DOWN -> {
            showPlayerControllerDialog()
            true
        }
        else -> false
    }

    private fun handleMainKeyUp(keyCode: Int): Boolean = when (keyCode) {
        KeyEvent.KEYCODE_BACK -> {
            handleBack()
            true
        }
        KeyEvent.KEYCODE_MENU,
        KeyEvent.KEYCODE_SETTINGS,
        KeyEvent.KEYCODE_HELP,
        KeyEvent.KEYCODE_H -> {
            showQuickOp()
            true
        }
        KeyEvent.KEYCODE_DPAD_CENTER,
        KeyEvent.KEYCODE_ENTER,
        KeyEvent.KEYCODE_NUMPAD_ENTER -> {
            showChannelPanel()
            true
        }
        KeyEvent.KEYCODE_DPAD_UP,
        KeyEvent.KEYCODE_CHANNEL_UP -> {
            channelPrev()
            true
        }
        KeyEvent.KEYCODE_DPAD_DOWN,
        KeyEvent.KEYCODE_CHANNEL_DOWN -> {
            channelNext()
            true
        }
        KeyEvent.KEYCODE_DPAD_LEFT -> {
            switchUrl(-1)
            true
        }
        KeyEvent.KEYCODE_DPAD_RIGHT -> {
            switchUrl(1)
            true
        }
        in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> {
            handleDigit(keyCode - KeyEvent.KEYCODE_0)
            true
        }
        else -> false
    }

    private fun handleBack() {
        val now = System.currentTimeMillis()
        if (now - lastBackTime <= 2_000L) {
            toast("退出应用")
            finish()
        } else {
            lastBackTime = now
            toast("再按一次退出")
        }
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        clearDigits()
        scope.cancel()
        HttpServer.stop()
        try {
            webView.destroy()
            playerState.release()
        } catch (_: Exception) {
            Log.e("MainActivity", "释放资源失败")
        }
        super.onDestroy()
    }
}
