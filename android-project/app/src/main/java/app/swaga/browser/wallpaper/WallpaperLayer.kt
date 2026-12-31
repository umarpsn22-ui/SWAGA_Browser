package app.swaga.browser.wallpaper

import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.net.Uri
import android.os.PowerManager
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Draws a [WallpaperConfig] (photo or video) filling its box. It is used both by the start page and by the editor
 * preview, with the same [wallpaperTransform], so the preview is exactly what the start page will show.
 * Set [playing] to false to stop the video decoder (it is released when the layer leaves the composition).
 */
@Composable
fun WallpaperLayer(config: WallpaperConfig, modifier: Modifier = Modifier, playing: Boolean = true) {
    if (config.isVideo) VideoWallpaper(config, modifier, playing) else ImageWallpaper(config, modifier)
}

@Composable
private fun ImageWallpaper(config: WallpaperConfig, modifier: Modifier) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val bitmap by produceState<ImageBitmap?>(null, config.source) {
        value = withContext(Dispatchers.IO) { WallpaperStore.decodeImage(context, config.source)?.asImageBitmap() }
    }
    BoxWithConstraints(modifier.clipToBounds().background(Color.Black), contentAlignment = Alignment.Center) {
        val image = bitmap ?: return@BoxWithConstraints
        val t = wallpaperTransform(image.width.toFloat(), image.height.toFloat(), constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat(), config)
        Image(
            bitmap = image,
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier
                .requiredSize(with(density) { image.width.toDp() }, with(density) { image.height.toDp() })
                .graphicsLayer {
                    scaleX = t.scaleX
                    scaleY = t.scaleY
                    rotationZ = t.rotation
                    translationX = t.translationX
                    translationY = t.translationY
                },
        )
    }
}

@Composable
private fun VideoWallpaper(config: WallpaperConfig, modifier: Modifier, playing: Boolean) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var started by remember { mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) }
    // The decoder only runs while the app is visible: stopping/pausing the activity pauses the player at once.
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) started = true
            if (event == Lifecycle.Event.ON_STOP) started = false
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val powerSave = remember(config.source) {
        (context.getSystemService(android.content.Context.POWER_SERVICE) as? PowerManager)?.isPowerSaveMode == true
    }
    val shouldPlay = playing && started && !powerSave

    key(config.source) {
        var player by remember { mutableStateOf<MediaPlayer?>(null) }
        var prepared by remember { mutableStateOf(false) }
        var videoWidth by remember { mutableLongStateOf(0L) }
        var videoHeight by remember { mutableLongStateOf(0L) }
        var duration by remember { mutableLongStateOf(0L) }
        val range = playableRange(config, duration)

        DisposableEffect(Unit) {
            onDispose {
                player?.let { runCatching { it.setOnPreparedListener(null); it.setOnVideoSizeChangedListener(null); it.setOnErrorListener(null); it.release() } }
                player = null
                prepared = false
            }
        }

        // Play / pause, volume and the played fragment follow the configuration without recreating the decoder.
        LaunchedEffect(prepared, shouldPlay) {
            val p = player?.takeIf { prepared } ?: return@LaunchedEffect
            runCatching { if (shouldPlay) p.start() else if (p.isPlaying) p.pause() }
        }
        LaunchedEffect(prepared, config.muted) {
            val volume = if (config.muted) 0f else 1f
            if (prepared) runCatching { player?.setVolume(volume, volume) }
        }
        LaunchedEffect(prepared, range) {
            val p = player?.takeIf { prepared } ?: return@LaunchedEffect
            if (duration > 0L) runCatching {
                p.isLooping = range.first == 0L && range.second >= duration
                p.seekTo(range.first, MediaPlayer.SEEK_CLOSEST_SYNC)
            }
        }
        // Loop the chosen fragment: MediaPlayer cannot loop a sub-range by itself.
        LaunchedEffect(prepared, shouldPlay, range, duration) {
            while (shouldPlay && prepared && duration > 0L) {
                delay(50)
                val p = player ?: break
                runCatching {
                    if (!p.isLooping && p.isPlaying && p.currentPosition >= range.second - 60) {
                        p.seekTo(range.first, MediaPlayer.SEEK_CLOSEST_SYNC)
                    }
                }
            }
        }

        BoxWithConstraints(modifier.clipToBounds().background(Color.Black), contentAlignment = Alignment.Center) {
            val known = videoWidth > 0L && videoHeight > 0L
            val t = if (known) wallpaperTransform(videoWidth.toFloat(), videoHeight.toFloat(), constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat(), config) else null
            AndroidView(
                factory = { viewContext ->
                    TextureView(viewContext).apply {
                        surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                            override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
                                runCatching {
                                    val p = MediaPlayer()
                                    player = p
                                    prepared = false
                                    p.setDataSource(viewContext, Uri.parse(config.source))
                                    p.setSurface(Surface(texture))
                                    p.setOnVideoSizeChangedListener { _, w, h -> videoWidth = w.toLong(); videoHeight = h.toLong() }
                                    p.setOnErrorListener { _, _, _ -> true }
                                    p.setOnPreparedListener { mp ->
                                        duration = mp.duration.toLong().coerceAtLeast(0L)
                                        videoWidth = mp.videoWidth.toLong()
                                        videoHeight = mp.videoHeight.toLong()
                                        val volume = if (config.muted) 0f else 1f
                                        mp.setVolume(volume, volume)
                                        prepared = true
                                    }
                                    p.prepareAsync()
                                }
                            }
                            override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) = Unit
                            override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit
                            override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
                                player?.let { runCatching { it.release() } }
                                player = null
                                prepared = false
                                return true
                            }
                        }
                    }
                },
                modifier = if (known && t != null) {
                    Modifier
                        .requiredSize(with(density) { videoWidth.toInt().toDp() }, with(density) { videoHeight.toInt().toDp() })
                        .graphicsLayer {
                            scaleX = t.scaleX
                            scaleY = t.scaleY
                            rotationZ = t.rotation
                            translationX = t.translationX
                            translationY = t.translationY
                        }
                } else Modifier.requiredSize(1.dp),
            )
        }
    }
}

