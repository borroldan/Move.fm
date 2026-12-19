package com.borroldan.movefm.ui.theme

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.provider.Settings
import android.view.Choreographer
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withTranslation
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/*
 * The moving background: a few soft purple glows that drift very slowly and a few sine-wave bands
 * that travel and bob, behind the cards of every page except the settings.
 *
 * Lightweight by design, measured on the test phone (Galaxy A50, debug build):
 * - It is drawn on its own surface (a SurfaceView under the app's window) by its own thread,
 *   so the cards and text are not redrawn for the background's frames. Drawn inside the window,
 *   every frame of it redrew the whole page: 40 to 60 percent of a processor core.
 * - The surface is smaller than the screen ([BackdropQuality]); the display hardware enlarges it.
 *   The background is all soft gradients, so this does not show. It has full colour depth: the
 *   16-bit format the system picks by default showed blotches in the gradients.
 * - Little is computed for a frame: each band is drawn into a picture once and then only moved, and
 *   the glows, which are very soft, are drawn once a second into a layer a quarter the surface's size,
 *   enlarged once into a full-size layer, and a frame copies that (they move at most about 7 screen
 *   pixels in a second, on gradients over a thousand pixels wide; drawn and enlarged every frame, they
 *   made frames late). Most of a frame's cost is handing the surface to the system, so the frame rate
 *   matters more than the size. Drawing with the graphics processor instead (lockHardwareCanvas)
 *   cost more: about 35 percent.
 * - Frames follow the display's refresh (Choreographer), every second refresh for 30 frames a second,
 *   and the motion is computed for the refresh the frame is shown at. Timed by a plain timer, about 40
 *   percent of the frames stayed on screen for three refreshes instead of two, which looked choppy;
 *   now about 90 percent are exactly two. Even frames cost more: about 20 percent of a core instead of
 *   10 to 14 (the lighter version about 7). While swiping between pages the background draws no extra
 *   frames, so it does not compete with the pages.
 * - It stops while the app is not on screen and on the settings page, and stands still if the user
 *   turned it off or the phone's "Remove animations" setting is on.
 */

/**
 * How finely the background is drawn: [SMOOTH] by default, [LIGHT] for slower phones (a setting).
 * [scale]: the surface is this many times smaller than the screen in each direction.
 */
enum class BackdropQuality(internal val scale: Int, internal val frameMs: Long) {
    /** A sixth of the screen's width and height, 30 frames a second: some 20 percent of a core on the test phone. */
    SMOOTH(scale = 6, frameMs = 33L),
    /** An eighth of the screen's width and height, 10 frames a second: some 7 percent of a core. */
    LIGHT(scale = 8, frameMs = 100L),
}

/** A soft glow: where it rests (fractions of the screen), how far and how slowly it drifts. */
private class Glow(val x: Float, val y: Float, val radius: Float, val drift: Float, val period: Double, val phase: Double, val strong: Boolean)

private val GLOWS = listOf(
    Glow(0.15f, 0.12f, 0.75f, 0.10f, 140.0, 0.0, strong = true),
    Glow(0.90f, 0.55f, 0.65f, 0.09f, 170.0, 2.1, strong = false),
    Glow(0.30f, 0.95f, 0.70f, 0.08f, 155.0, 4.0, strong = true),
)

/** A wave band: its height on the screen, wave length (screen widths), period, wave height and thickness. */
private class Band(val y: Float, val length: Float, val period: Double, val amplitude: Float, val thickness: Float, val phase: Double, val strong: Boolean)

private val BANDS = listOf(
    Band(0.30f, 1.35f, 38.0, 0.035f, 0.10f, 0.0, strong = false),
    Band(0.62f, 1.10f, 46.0, 0.045f, 0.13f, 1.7, strong = true),
    Band(0.84f, 0.85f, 54.0, 0.030f, 0.09f, 3.3, strong = false),
)

private const val POINTS = 64

/** The glows move this much of the waves' distance while swiping, so they seem further away. */
private const val GLOW_DEPTH = 0.4f

/** How many pages' worth the glows can move while swiping (the last of the four pages hides the background). */
private const val PARALLAX_PAGES = 3

/** The glow layer is this many times smaller than the surface: the glows have no sharp parts. */
private const val GLOW_SCALE = 4

/** How often, in seconds, the glows are drawn again. */
private const val GLOW_REFRESH_S = 1.0

/**
 * A frame is due this much before its exact time (half a refresh at 60 Hz), so it lands on the refresh
 * nearest to it; the thread wakes [WAKE_EARLY_MS] before that and then checks at every refresh.
 */
private const val FRAME_SLACK_NS = 8_000_000L
private const val WAKE_EARLY_MS = 20L

/** How far, in dp per page, the waves move while swiping between pages; the glows move less (depth). */
private const val PARALLAX_DP = 56f

/** The colours of the background for one theme: lighter purple on the light theme, deeper on the dark one. */
internal data class BackdropColors(val background: Int, val glowStrong: Int, val glowSoft: Int, val bandStrong: Int, val bandSoft: Int, val glowAlpha: Float, val bandAlpha: Float)

private fun backdropColors(dark: Boolean, background: Color) = BackdropColors(
    background = background.toArgb(),
    glowStrong = (if (dark) Color(0xFF4A2384) else Color(0xFFD9C6FF)).toArgb(),
    glowSoft = (if (dark) Color(0xFF2E1A55) else Color(0xFFE9DDFF)).toArgb(),
    bandStrong = (if (dark) Color(0xFF7B4CC4) else Color(0xFFB596F2)).toArgb(),
    bandSoft = (if (dark) Color(0xFF5E3A9E) else Color(0xFFCBB4F7)).toArgb(),
    glowAlpha = if (dark) 0.55f else 0.75f,
    bandAlpha = if (dark) 0.20f else 0.30f,
)

/** Where the pages are while swiping ([BackdropRenderer.setPage]) and how strongly the background shows. */
class BackdropController internal constructor(private val renderer: BackdropRenderer) {
    fun show(position: Float, strength: Float) = renderer.setPage(position, strength)
}

val LocalBackdrop = staticCompositionLocalOf<BackdropController?> { null }

/** Puts the moving background behind [content], for the whole app. */
@Composable
fun BackdropHost(content: @Composable () -> Unit) {
    val appearance = LocalAppearance.current
    val background = MaterialTheme.colorScheme.background
    val context = LocalContext.current
    val renderer = remember { BackdropRenderer(context.resources.displayMetrics.density) }
    val still = remember { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
    val quality = if (appearance.lightBackground) BackdropQuality.LIGHT else BackdropQuality.SMOOTH
    SideEffect { renderer.setLook(backdropColors(appearance.dark, background), moving = appearance.movingBackground && !still, quality) }
    DisposableEffect(renderer) { onDispose { renderer.release() } }
    Box(Modifier.fillMaxSize()) {
        AndroidView(
            factory = {
                SurfaceView(it).apply {
                    // Full colour depth (8 bits a channel): OPAQUE lets the system pick 16 bits, which shows blotches.
                    holder.setFormat(PixelFormat.RGBX_8888)
                    holder.addCallback(renderer)
                    // Smaller than the screen, enlarged by the display hardware.
                    addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ -> renderer.fitSurface(v as SurfaceView, null) }
                }
            },
            update = { view -> renderer.fitSurface(view, quality) },
            modifier = Modifier.fillMaxSize(),
        )
        // Everything is drawn over the background, so text and icons outside cards take its matching colour.
        CompositionLocalProvider(
            LocalBackdrop provides remember(renderer) { BackdropController(renderer) },
            LocalContentColor provides MaterialTheme.colorScheme.onBackground,
            content = content,
        )
    }
}

/**
 * Tells the background where the swipeable pages are while this is shown: [position] in pages and
 * [strength] from 0 to 1. Screens that do not call it get the full background without page movement.
 */
@Composable
fun BackdropPages(position: () -> Float, strength: () -> Float) {
    val controller = LocalBackdrop.current ?: return
    LaunchedEffect(controller) {
        snapshotFlow { position() to strength() }.collect { (p, s) -> controller.show(p, s) }
    }
    DisposableEffect(controller) { onDispose { controller.show(0f, 1f) } }
}

/** Draws the background on its surface from a thread of its own. */
internal class BackdropRenderer(private val density: Float) : SurfaceHolder.Callback {
    private val lock = Any()
    private var thread: HandlerThread? = null
    @Volatile private var handler: Handler? = null
    private var holder: SurfaceHolder? = null
    private var width = 0
    private var height = 0

    @Volatile private var colors: BackdropColors? = null
    @Volatile private var moving = true
    @Volatile private var position = 0f
    @Volatile private var strength = 1f
    @Volatile private var quality = BackdropQuality.SMOOTH
    @Volatile private var viewWidth = 0

    /** Dithered, so the soft gradients drawn into the pictures do not show steps. */
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    /** Copies the ready-made pictures, smoothing their positions between pixels. */
    private val blit = Paint(Paint.FILTER_BITMAP_FLAG)
    private val glowBlit = Paint(Paint.FILTER_BITMAP_FLAG)
    private val glowRect = RectF()
    private var glowShaders: List<Shader> = emptyList()
    /** The glows with the background colour, [GLOW_SCALE] times smaller than the surface, a little wider for the page movement. */
    private var glowSmall: Bitmap? = null
    /** [glowSmall] enlarged to the surface's size: what a frame copies. */
    private var glowLayer: Bitmap? = null
    private var glowsDrawnAt = Double.NEGATIVE_INFINITY
    /** Each band drawn once, a wave length wider than the screen, with the height on the screen where it starts. */
    private var bandLayers: List<Pair<Bitmap, Float>> = emptyList()
    private var cachedFor: BackdropColors? = null

    /** The display's refresh signal on the drawing thread; set on that thread when it starts. */
    private var choreographer: Choreographer? = null
    /** Whether regular frames are coming (the background moves and is shown). */
    @Volatile private var running = false

    /** When the next regular frame is due, in [System.nanoTime] time; 0 for at once. Drawing thread only. */
    private var nextFrameAt = 0L
    private val vsync = Choreographer.FrameCallback { frameTimeNanos -> drawFrame(frameTimeNanos) }
    /** Asks for a frame at the next refresh (on the drawing thread). */
    private val frameNow = Runnable {
        nextFrameAt = 0L
        choreographer?.let {
            it.removeFrameCallback(vsync)
            it.postFrameCallback(vsync)
        }
    }

    fun setLook(colors: BackdropColors, moving: Boolean, quality: BackdropQuality) {
        if (colors == this.colors && moving == this.moving && quality == this.quality) return
        this.colors = colors
        this.moving = moving
        this.quality = quality
        redraw()
    }

    /** Sizes the surface for [newQuality] (or the current one); a new size rebuilds the pictures ([surfaceChanged]). */
    fun fitSurface(view: SurfaceView, newQuality: BackdropQuality?) {
        newQuality?.let { quality = it }
        viewWidth = view.width
        if (view.width == 0 || view.height == 0) return
        val scale = quality.scale
        view.holder.setFixedSize((view.width / scale).coerceAtLeast(1), (view.height / scale).coerceAtLeast(1))
    }

    fun setPage(position: Float, strength: Float) {
        if (position == this.position && strength == this.strength) return
        this.position = position
        this.strength = strength
        // While the background is running, the next regular frame shows the new position: no extra frames
        // while swiping, which would compete with the pages' own drawing.
        if (!running) redraw()
    }

    /** A frame at the next refresh (the page moved or the colours changed) instead of at the next tick. */
    private fun redraw() {
        // No lock here: this runs on the main thread while swiping and must never wait for a frame.
        handler?.let {
            it.removeCallbacks(frameNow)
            it.post(frameNow)
        }
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        synchronized(lock) {
            this.holder = holder
            if (thread == null) {
                // Normal priority. Background, normal and display priority gave the same even frames once
                // they were timed by the display; swiping was smoothest at normal priority.
                val t = HandlerThread("Backdrop", Process.THREAD_PRIORITY_DEFAULT).also { it.start() }
                thread = t
                handler = Handler(t.looper).also { it.post { choreographer = Choreographer.getInstance() } }
            }
        }
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        synchronized(lock) {
            this.width = width
            this.height = height
            cachedFor = null
        }
        redraw()
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        // Waits for a frame being drawn, so nothing draws on the surface after this returns.
        synchronized(lock) {
            this.holder = null
            stopThread()
        }
    }

    fun release() {
        synchronized(lock) { stopThread() }
    }

    private fun stopThread() {
        running = false
        handler?.removeCallbacksAndMessages(null)
        thread?.quitSafely()
        thread = null
        handler = null
    }

    /** Draws the frame shown at the refresh of [frameTimeNanos], so the motion keeps an even pace. */
    private fun drawFrame(frameTimeNanos: Long) {
        // Woken early: wait for the refresh the frame is due at.
        if (frameTimeNanos < nextFrameAt) {
            choreographer?.postFrameCallback(vsync)
            return
        }
        val s = strength.coerceIn(0f, 1f)
        synchronized(lock) {
            val h = holder ?: return
            val c = colors ?: return
            if (width == 0 || height == 0) return
            val t = frameTimeNanos / 1e9
            if (cachedFor != c) build(c)
            val q = quality
            if (s > 0f && (t - glowsDrawnAt >= GLOW_REFRESH_S || t < glowsDrawnAt)) drawGlows(c, t)
            val canvas = runCatching { h.lockCanvas() }.getOrNull() ?: return
            try {
                draw(canvas, c, s, t)
            } finally {
                h.unlockCanvasAndPost(canvas)
            }
            // The next frame only while something moves; Settings (strength 0) and a still background need none.
            // Any frame already waiting is dropped first, so there is never more than one in line. The next one is
            // due a frame time after this refresh (not after the drawing, so drawing time does not add up), on
            // the refresh nearest to it: 30 a second is every second refresh at 60 Hz, 10 a second every sixth.
            choreographer?.let {
                it.removeFrameCallback(vsync)
                running = moving && s > 0f
                if (running) {
                    nextFrameAt = frameTimeNanos + q.frameMs * 1_000_000 - FRAME_SLACK_NS
                    val wait = (nextFrameAt - System.nanoTime()) / 1_000_000 - WAKE_EARLY_MS
                    it.postFrameCallbackDelayed(vsync, wait.coerceAtLeast(0))
                }
            }
        }
    }

    /** The parts that do not move: the glows' gradients and the bands, each drawn once. */
    private fun build(c: BackdropColors) {
        val w = width.toFloat()
        val h = height.toFloat()
        val span = max(w, h)
        glowShaders = GLOWS.map { g ->
            val color = if (g.strong) c.glowStrong else c.glowSoft
            RadialGradient(0f, 0f, g.radius * span, withAlpha(color, c.glowAlpha), withAlpha(color, 0f), Shader.TileMode.CLAMP)
        }
        glowSmall?.recycle()
        glowLayer?.recycle()
        val small = createBitmap(
            ceil((width + maxShift() * GLOW_DEPTH) / GLOW_SCALE).toInt() + 2,
            ceil(height.toFloat() / GLOW_SCALE).toInt() + 2,
        )
        glowSmall = small
        glowLayer = createBitmap(small.width * GLOW_SCALE, small.height * GLOW_SCALE)
        glowsDrawnAt = Double.NEGATIVE_INFINITY
        bandLayers.forEach { it.first.recycle() }
        bandLayers = BANDS.map { b ->
            val color = if (b.strong) c.bandStrong else c.bandSoft
            val top = (b.y - b.amplitude * 2) * h
            val bottom = (b.y + b.thickness + b.amplitude * 2) * h
            val length = b.length * w
            val k = 2 * PI / length
            val step = (w + length) / POINTS
            fun edge(x: Float) = h * (b.y + b.amplitude * sin(k * x).toFloat()) - top
            fun thick(x: Float) = h * b.thickness * (0.75f + 0.25f * sin(k * x + 1.3).toFloat())
            val path = Path().apply {
                moveTo(0f, edge(0f))
                for (p in 1..POINTS) lineTo(p * step, edge(p * step))
                for (p in POINTS downTo 0) lineTo(p * step, edge(p * step) + thick(p * step))
                close()
            }
            val bitmap = createBitmap(ceil(w + length).toInt() + 1, ceil(bottom - top).toInt() + 1)
            paint.shader = LinearGradient(
                0f, 0f, 0f, bottom - top,
                intArrayOf(withAlpha(color, 0f), withAlpha(color, c.bandAlpha), withAlpha(color, c.bandAlpha * 0.6f), withAlpha(color, 0f)),
                null,
                Shader.TileMode.CLAMP,
            )
            paint.alpha = 255
            Canvas(bitmap).drawPath(path, paint)
            bitmap to top
        }
        cachedFor = c
    }

    /** Draws the glows where they are at time [t] into their small layer, over the background colour. */
    private fun drawGlows(c: BackdropColors, t: Double) {
        val layer = glowSmall ?: return
        val full = glowLayer ?: return
        val w = width.toFloat()
        val h = height.toFloat()
        val span = max(w, h)
        // The background colour is part of the layer, so a frame needs no separate fill.
        layer.eraseColor(c.background)
        val canvas = Canvas(layer)
        canvas.scale(1f / GLOW_SCALE, 1f / GLOW_SCALE)
        GLOWS.forEachIndexed { i, g ->
            val a = 2 * PI * t / g.period + g.phase
            val cx = w * (g.x + g.drift * sin(a).toFloat())
            val cy = h * (g.y + g.drift * 0.8f * cos(a * 0.8).toFloat())
            paint.shader = glowShaders[i]
            paint.alpha = 255
            canvas.withTranslation(cx, cy) { drawCircle(0f, 0f, g.radius * span, paint) }
        }
        layer.setHasAlpha(false)
        glowRect.set(0f, 0f, full.width.toFloat(), full.height.toFloat())
        Canvas(full).drawBitmap(layer, null, glowRect, glowBlit)
        full.setHasAlpha(false)
        glowsDrawnAt = t
    }

    /** One frame: the background colour, then the ready-made glows and bands, moved to where they are now. */
    private fun draw(canvas: Canvas, c: BackdropColors, s: Float, t: Double) {
        val w = width.toFloat()
        val h = height.toFloat()
        val glows = glowLayer
        if (s <= 0f || glows == null) {
            canvas.drawColor(c.background)
            return
        }
        val shift = position * PARALLAX_DP * density / scale
        // Whole pixels: the glows (with the background colour) are then a plain copy.
        val glowX = -(shift * GLOW_DEPTH).coerceIn(0f, glows.width - w).toInt().toFloat()
        if (s >= 1f) {
            canvas.drawBitmap(glows, glowX, 0f, null)
        } else {
            // Fading out over the background colour towards the settings page.
            canvas.drawColor(c.background)
            blit.alpha = (s * 255).toInt()
            canvas.drawBitmap(glows, glowX, 0f, blit)
        }
        blit.alpha = (s * 255).toInt()
        BANDS.forEachIndexed { i, b ->
            val (bitmap, top) = bandLayers[i]
            val length = b.length * w
            // The wave travels slowly sideways (one wave length in two periods) and bobs gently.
            val travel = ((t / (2 * b.period) + b.phase / (2 * PI)) * length + shift).mod(length.toDouble()).toFloat()
            val bob = h * b.amplitude * 0.6f * sin(2 * PI * t / b.period + b.phase).toFloat()
            canvas.drawBitmap(bitmap, -travel, top + bob, blit)
        }
    }

    /** The furthest the pages move the background, in surface pixels. */
    private fun maxShift() = PARALLAX_PAGES * PARALLAX_DP * density / scale

    /** How many times smaller than the screen the surface is now, from its actual size (it lags a quality change briefly). */
    private val scale: Float get() = if (width > 0 && viewWidth > 0) viewWidth.toFloat() / width else quality.scale.toFloat()

    private fun withAlpha(color: Int, alpha: Float): Int = (color and 0x00FFFFFF) or ((alpha * 255).toInt().coerceIn(0, 255) shl 24)
}
