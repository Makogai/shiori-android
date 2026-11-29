package eu.kanade.tachiyomi.ui.player

import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.drawable.Icon
import android.media.AudioManager
import android.media.audiofx.LoudnessEnhancer
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Rational
import android.view.SurfaceView
import android.view.WindowManager
import androidx.activity.viewModels
import androidx.annotation.OptIn
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import eu.kanade.presentation.player.PlayerScreen
import eu.kanade.presentation.player.PlayerSystemControls
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.ui.base.activity.BaseActivity
import eu.kanade.tachiyomi.util.view.setComposeContent
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import mihon.app.di.appGraph
import mihon.feature.media.core.AniSkipClient
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.i18n.MR

/**
 * Fullscreen player for a [PlaybackSession]. Rotation, size and PiP changes are handled in place (configChanges), so
 * playback never restarts; the view model owns the engine.
 */
@OptIn(UnstableApi::class)
class PlayerActivity : BaseActivity() {

    private var sessionKey: String? = null
    private lateinit var preferences: PlayerPreferences
    private lateinit var exo: ExoEngine
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var loudness: LoudnessEnhancer? = null
    private var pipReceiverRegistered = false

    private val viewModel: PlayerViewModel by viewModels {
        val graph = appGraph
        val session = PlaybackSessionHolder.get(sessionKey)!!
        val client = graph.networkHelper.client
        val aniSkip = AniSkipClient(OkHttpMediaHttp(client))
        PlayerViewModel.Factory {
            PlayerViewModel(
                session = session,
                engine = ExoEngine(applicationContext, client),
                settings = graph.playerPreferences.snapshot(),
                subtitleFetcher = HttpSubtitleFetcher(applicationContext, client),
                skipTimes = aniSkip::skipTimes,
            )
        }
    }

    private val audioManager by lazy { getSystemService(AUDIO_SERVICE) as AudioManager }

    private val system = object : PlayerSystemControls {
        override var brightness: Float
            get() = window.attributes.screenBrightness.takeIf { it >= 0 }
                ?: (Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f)
            set(value) {
                window.attributes = window.attributes.apply { screenBrightness = value.coerceIn(0.01f, 1f) }
            }

        override var volume: Float
            get() {
                val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                val base = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max
                return if (base >= 1f) 1f + boost else base
            }
            set(value) {
                val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                audioManager.setStreamVolume(
                    AudioManager.STREAM_MUSIC,
                    (value.coerceAtMost(1f) * max).toInt(),
                    0,
                )
                setBoost((value - 1f).coerceAtLeast(0f))
            }

        override val maxVolume: Float
            get() = if (preferences.volumeBoost.get()) 2f else 1f
    }

    /** 0–1 above full volume, applied through a [LoudnessEnhancer] on the player's audio session. */
    private var boost = 0f

    private fun setBoost(value: Float) {
        boost = value
        try {
            if (value <= 0f) {
                loudness?.enabled = false
                return
            }
            val enhancer = loudness ?: LoudnessEnhancer(exo.player.audioSessionId).also { loudness = it }
            enhancer.setTargetGain((value * MAX_BOOST_MB).toInt())
            enhancer.enabled = true
        } catch (_: RuntimeException) {
            // Some devices refuse audio effects; the gesture just stops at 100%.
            boost = 0f
        }
    }

    private val pipReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.getIntExtra(EXTRA_PIP_CONTROL, 0)) {
                PIP_PLAY_PAUSE -> viewModel.togglePlay()
                PIP_NEXT -> viewModel.next()
                PIP_PREVIOUS -> viewModel.previous()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sessionKey = intent.getStringExtra(PlaybackSessionHolder.EXTRA_KEY)
        if (PlaybackSessionHolder.get(sessionKey) == null) {
            finish()
            return
        }
        preferences = appGraph.playerPreferences
        exo = viewModel.engine as ExoEngine
        WindowCompat.setDecorFitsSystemWindows(window, false)
        applySystemBars(resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE)

        setComposeContent {
            val configuration = LocalConfiguration.current
            PlayerScreen(
                viewModel = viewModel,
                preferences = preferences,
                system = system,
                landscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE,
                videoSurface = { modifier ->
                    AndroidView(
                        factory = { context -> SurfaceView(context).also { exo.player.setVideoSurfaceView(it) } },
                        onRelease = { exo.player.clearVideoSurfaceView(it) },
                        modifier = modifier,
                    )
                },
                onBack = ::finish,
                onEnterPip = if (pipSupported) ::enterPip else null,
            )
        }

        lifecycleScope.launch {
            merge(
                preferences.doubleTapSeconds.changes(),
                preferences.autoplay.changes(),
                preferences.skipFiller.changes(),
                preferences.autoSkipOpening.changes(),
                preferences.autoSkipEnding.changes(),
                preferences.autoSkipRecap.changes(),
                preferences.resumeBehaviour.changes(),
                preferences.defaultQuality.changes(),
                preferences.watchedPercent.changes(),
            ).collect { viewModel.updateSettings(preferences.snapshot()) }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                viewModel.state
                    .map { Triple(it.isPlaying, it.videoWidth to it.videoHeight, it.episode?.id) }
                    .distinctUntilChanged()
                    .collect { (playing, _, _) ->
                        if (playing) {
                            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                        } else {
                            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                        }
                        if (pipSupported) setPictureInPictureParams(pipParams())
                    }
            }
        }

        if (pipSupported) {
            ContextCompat.registerReceiver(
                this,
                pipReceiver,
                IntentFilter(ACTION_PIP_CONTROL),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            pipReceiverRegistered = true
        }
        connectMediaSession()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val key = intent.getStringExtra(PlaybackSessionHolder.EXTRA_KEY)
        if (key != null && key != sessionKey) {
            // Another title: start over with a fresh view model.
            finish()
            startActivity(intent)
        }
    }

    private fun connectMediaSession() {
        PlaybackService.player = exo.player
        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        controllerFuture = MediaController.Builder(this, token).buildAsync()
    }

    private val pipSupported: Boolean by lazy {
        packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
    }

    private fun pipParams(): PictureInPictureParams {
        val state = viewModel.state.value
        val (width, height) = PlayerGestures.pipAspect(state.videoWidth, state.videoHeight)
        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(Rational(width, height))
            .setActions(
                listOf(
                    pipAction(PIP_PREVIOUS, R.drawable.ic_player_previous, stringResource(MR.strings.player_previous)),
                    if (state.isPlaying) {
                        pipAction(PIP_PLAY_PAUSE, R.drawable.ic_player_pause, stringResource(MR.strings.player_pause))
                    } else {
                        pipAction(PIP_PLAY_PAUSE, R.drawable.ic_player_play, stringResource(MR.strings.player_play))
                    },
                    pipAction(PIP_NEXT, R.drawable.ic_player_next, stringResource(MR.strings.player_next)),
                ),
            )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(state.isPlaying).setSeamlessResizeEnabled(false)
        }
        return builder.build()
    }

    private fun pipAction(code: Int, icon: Int, title: String): RemoteAction {
        val intent = PendingIntent.getBroadcast(
            this,
            code,
            Intent(ACTION_PIP_CONTROL).setPackage(packageName).putExtra(EXTRA_PIP_CONTROL, code),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return RemoteAction(Icon.createWithResource(this, icon), title, title, intent)
    }

    private fun enterPip() {
        if (!pipSupported) return
        try {
            enterPictureInPictureMode(pipParams())
        } catch (_: IllegalStateException) {
            // PiP disabled for the app in system settings.
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        // API 31+ enters on its own through setAutoEnterEnabled.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S && viewModel.state.value.isPlaying) enterPip()
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        viewModel.onPipChanged(isInPictureInPictureMode)
        // Closing the PiP window stops the activity without resuming it: pause.
        if (!isInPictureInPictureMode && !lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) viewModel.pause()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applySystemBars(newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE)
    }

    private fun applySystemBars(landscape: Boolean) {
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (landscape) {
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
        controller.isAppearanceLightStatusBars = false
        controller.isAppearanceLightNavigationBars = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
    }

    override fun onStop() {
        super.onStop()
        if (isFinishing || !::exo.isInitialized) return
        if (!isInPictureInPictureMode) {
            viewModel.pause()
            viewModel.onStop()
        }
    }

    override fun onDestroy() {
        if (pipReceiverRegistered) unregisterReceiver(pipReceiver)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        if (isFinishing) {
            loudness?.release()
            PlaybackService.player = null
            stopService(Intent(this, PlaybackService::class.java))
            PlaybackSessionHolder.remove(sessionKey)
        }
        super.onDestroy()
    }

    companion object {
        private const val ACTION_PIP_CONTROL = "eu.kanade.tachiyomi.ui.player.PIP_CONTROL"
        private const val EXTRA_PIP_CONTROL = "control"
        private const val PIP_PLAY_PAUSE = 1
        private const val PIP_NEXT = 2
        private const val PIP_PREVIOUS = 3

        /** Loudness gain at 200% volume, in millibels. */
        private const val MAX_BOOST_MB = 1000

        /** Opens the player on [session]. */
        fun newIntent(context: Context, session: PlaybackSession): Intent =
            Intent(context, PlayerActivity::class.java)
                .putExtra(PlaybackSessionHolder.EXTRA_KEY, PlaybackSessionHolder.put(session))
    }
}
