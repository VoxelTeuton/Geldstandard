package de.teutonstudio.zentralbank.grafik

import android.annotation.SuppressLint
import android.content.*
import android.graphics.SurfaceTexture
import android.hardware.display.DisplayManager
import android.opengl.EGL14.*
import android.os.*
import android.util.Log
import android.view.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.util.concurrent.CompletableFuture
import kotlin.math.*

/** Only this thread touches the EGL window or native renderer. */
private class Window(surface: Surface) {
    private val display = eglGetDisplay(EGL_DEFAULT_DISPLAY)
    private val config = arrayOfNulls<android.opengl.EGLConfig>(1)
    private var context = EGL_NO_CONTEXT
    private var window = EGL_NO_SURFACE
    private var opened = false

    init {
        check(eglInitialize(display, null, 0, null, 0))
        try {
            val format = intArrayOf(
                EGL_SURFACE_TYPE, EGL_WINDOW_BIT, EGL_RENDERABLE_TYPE, 0x40,
                EGL_RED_SIZE, 8, EGL_GREEN_SIZE, 8, EGL_BLUE_SIZE, 8, EGL_ALPHA_SIZE, 8,
                EGL_DEPTH_SIZE, 24, EGL_NONE
            )
            check(eglChooseConfig(display, format, 0, config, 0, 1, IntArray(1), 0) && config[0] != null)
            context = eglCreateContext(display, config[0], EGL_NO_CONTEXT,
                intArrayOf(EGL_CONTEXT_CLIENT_VERSION, 3, EGL_NONE), 0)
            check(context != EGL_NO_CONTEXT)
            window = eglCreateWindowSurface(display, config[0], surface, intArrayOf(EGL_NONE), 0)
            check(window != EGL_NO_SURFACE && eglMakeCurrent(display, window, window, context))
            Rust3D.open()
            opened = true
        } catch (failure: RuntimeException) {
            close()
            throw failure
        }
    }

    fun swap() = eglSwapBuffers(display, window)
    fun close() {
        try {
            if (opened) Rust3D.close()
        } finally {
            eglMakeCurrent(display, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT)
            if (window != EGL_NO_SURFACE) eglDestroySurface(display, window)
            if (context != EGL_NO_CONTEXT) eglDestroyContext(display, context)
            eglReleaseThread()
            eglTerminate(display)
        }
    }
}

internal enum class PowerProfile { POWERED, MOBILE, SAVER }

/** Target rates are rounded down to whole display periods, including 90 and 120 Hz. */
internal fun frameIntervalMs(profile: PowerProfile, hz: Float, input: Boolean, motion: Boolean,
                             globeDrag: Boolean = false): Long {
    val rate = if (input && globeDrag && profile != PowerProfile.SAVER) 120 else when (profile) {
        PowerProfile.POWERED -> if (input || motion) 60 else 30
        PowerProfile.MOBILE -> if (input) 60 else if (motion) 30 else 15
        PowerProfile.SAVER -> if (input) 30 else if (motion) 20 else 10
    }
    val display = if (hz.isFinite() && hz in 20f..360f) hz.roundToInt() else 60
    return (ceil(display.toDouble()/rate).toLong() * 1000 / display).coerceAtLeast(1)
}

internal enum class DragRate(val fps: Int) {
    DEFAULT(60), BOARD(100), GLOBE(120);

    fun enabled(profile: PowerProfile, hz: Float, size: IntSize): Boolean {
        if (this == DEFAULT || profile == PowerProfile.SAVER || !hz.isFinite() || hz.roundToInt() !in 61..120) return false
        // Keep the existing cadence on small battery-powered screens where
        // reducing the board buffer would sacrifice too much detail.
        return this != BOARD || profile != PowerProfile.MOBILE || size.canScaleBoard()
    }
}

private fun IntSize.canScaleBoard() = min(width, height) >= 1200

// On battery, spend at most the former 60 Hz pixel budget on fast pans.
// UI and picking always use layout pixels. Small displays stay at native size.
internal fun boardBuffer(size: IntSize, profile: PowerProfile, fast: Boolean): IntSize {
    if (!fast || profile != PowerProfile.MOBILE || !size.canScaleBoard()) return size
    return IntSize(size.width * 3 / 4, size.height * 3 / 4)
}

/** Keep the fractional display periods, e.g. five board frames per six
 * ticks at 120 Hz. Do not accumulate missed frames during a slow swap. */
internal class DragClock {
    private var next = 0L
    fun reset() { next = 0L }

    fun due(nanos: Long, rate: DragRate, hz: Float): Boolean {
        if (rate.fps >= hz.roundToInt()) return true
        if (nanos + 500_000L < next) return false
        val period = 1_000_000_000L / rate.fps
        next = (if (next == 0L || nanos - next >= period) nanos else next) + period
        return true
    }
}

/** A replacement surface may arrive while the previous EGL thread is still closing.
 * Only the worker of this attachment reads or writes its window. */
private class RenderTarget(val surface: Surface, val texture: Boolean) {
    var window: Window? = null
    val closed = CompletableFuture<Unit>()
}

/** A single packet is in flight. Static scenes do not post another callback.
 * A slow GPU can drop a frame but cannot grow the queue. */
private class FrameLoop(val engine: Engine, val camera: CameraNode) : Choreographer.FrameCallback {
    private val choreographer = Choreographer.getInstance()
    // A traversal barrier must not hold back the completed EGL swap.
    private val ui = Handler.createAsync(Looper.getMainLooper())
    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private var target: RenderTarget? = null
    private var retry = true
    private var generation = 0
    private var packet = Packet()
    private var running = false
    private var scheduled = false
    private var dirty = true
    private var initial = 2
    private var pendingVsync = 0L
    private var textureVsync = 0L
    private val afterTraversal = Runnable { draw(textureVsync) }
    private var delayed = false
    private var lastTouch = 0L
    private var dragUntil = 0L
    private var lastFrame = 0L
    private var profile = PowerProfile.MOBILE
    private var display: Display? = null
    private var board: SurfaceView? = null
    private var bufferSize = IntSize.Zero
    private var fixedSize = IntSize.Zero
    private var displayHz = 60f
    var dragRate = DragRate.DEFAULT
    private val dragClock = DragClock()
    var continuous = false
    var moving: () -> Boolean = { false }
    var tick: (Long) -> Unit = {}
    var touch: ((MotionEvent) -> Boolean)? = null
    var active = false
    var resumed = false

    fun attach(surface: Surface, view: View, width: Int, height: Int): RenderTarget {
        detach()
        val worker = HandlerThread("Brett3D").apply { start() }
        thread = worker
        handler = Handler(worker.looper)
        val attached = RenderTarget(surface, view is TextureView)
        target = attached
        retry = true
        engine.restore()
        initial = 2
        resize(view,width,height)
        return attached
    }
    fun resize(view: View, width: Int, height: Int) {
        display = view.display
        updateHz()
        board = view as? SurfaceView
        bufferSize = IntSize(width, height)
        camera.viewport = if (board != null && dragRate == DragRate.BOARD && view.width > 0 && view.height > 0)
            IntSize(view.width, view.height) else bufferSize
        wake()
    }
    private fun updateBuffer(fast: Boolean) {
        val view = board ?: return
        val layout = IntSize(view.width, view.height)
        if (layout.width <= 0 || layout.height <= 0) return
        val size = boardBuffer(layout, profile, fast && dragRate == DragRate.BOARD)
        if (size == layout) {
            restoreBuffer()
        } else if (size != fixedSize) {
            fixedSize = size
            view.holder.setFixedSize(size.width, size.height)
        }
    }
    private fun restoreBuffer() {
        if (fixedSize != IntSize.Zero) {
            fixedSize = IntSize.Zero
            board?.holder?.setSizeFromLayout()
        }
    }
    fun updateHz() {
        displayHz = display?.refreshRate?.takeIf { it in 20f..360f } ?: 60f
    }
    fun detach(attachment: RenderTarget? = target) {
        if (attachment !== target) return
        stopScheduling()
        dragUntil = 0L
        restoreBuffer()
        board = null
        generation++
        val h = handler ?: return
        handler = null
        val old = checkNotNull(target)
        target = null
        display = null
        h.post {
            try { old.window?.close() } finally { old.closed.complete(Unit) }
        }
        thread?.quitSafely()
        thread = null
        // SurfaceHolder owns its surface and requires drawing to stop before return.
        // TextureView transfers ownership to the listener instead.
        if (!old.texture) old.closed.join()
        running = false
        packet = Packet()
    }
    fun power(context: Context) {
        val charging = context.getSystemService(BatteryManager::class.java).isCharging
        val pm = context.getSystemService(PowerManager::class.java)
        profile = when {
            pm.isPowerSaveMode || pm.currentThermalStatus >= PowerManager.THERMAL_STATUS_MODERATE -> PowerProfile.SAVER
            charging -> PowerProfile.POWERED
            else -> PowerProfile.MOBILE
        }
        wake()
    }
    fun input(e: MotionEvent): Boolean {
        val handled = touch?.invoke(e) ?: false
        lastTouch = SystemClock.uptimeMillis()
        // Only bridge short gaps between accepted moves, never a stationary finger.
        dragUntil = if (dragRate != DragRate.DEFAULT && handled && e.actionMasked == MotionEvent.ACTION_MOVE)
            lastTouch + 50L else 0L
        if (dragUntil == 0L) dragClock.reset()
        if (scheduled && delayed) stopScheduling()
        wake()
        return handled
    }
    fun wake() {
        dirty = true
        schedule()
    }
    private fun fastDrag(now: Long) = now < dragUntil &&
        dragRate.enabled(profile, displayHz, camera.viewport)

    private fun stopScheduling() {
        pendingVsync = 0L
        dragClock.reset()
        if (scheduled) {
            choreographer.removeFrameCallback(this)
            ui.removeCallbacks(afterTraversal)
        }
        scheduled = false
    }
    private fun schedule() {
        if (handler == null || !active || !resumed || bufferSize.width <= 0 || bufferSize.height <= 0) {
            stopScheduling()
            dragUntil = 0L
            return
        }
        if (scheduled || running) return
        if (!dirty && initial == 0 && !continuous && !moving() && engine.animated.isEmpty() && fixedSize == IntSize.Zero) return
        val now = SystemClock.uptimeMillis()
        val delay = frameIntervalMs(profile, displayHz, now - lastTouch < 350,
            moving() || engine.animated.isNotEmpty(), now < dragUntil && dragRate == DragRate.GLOBE)
        val wait = if (initial > 0 || fastDrag(now)) 0 else
            (lastFrame + delay - now - (800 / displayHz).toLong()).coerceAtLeast(0)
        delayed = wait > 0
        scheduled = true
        choreographer.postFrameCallbackDelayed(this,wait)
    }
    override fun doFrame(nanos: Long) {
        if (dragRate == DragRate.GLOBE && fastDrag(SystemClock.uptimeMillis())) {
            // Let TextureView latch the last buffer in this traversal before
            // the EGL worker submits the next one. Use the original vsync.
            textureVsync = nanos
            ui.post(afterTraversal)
        } else draw(nanos)
    }

    private fun draw(nanos: Long) {
        scheduled = false
        val worker = handler ?: return
        if (!active || !resumed) return
        if (running) {
            pendingVsync = nanos
            return
        }
        // Request the next display tick before swapping. If EGL is still
        // busy on that tick, remember only its time. No second packet or
        // stale camera state is queued behind the running frame.
        val fast = fastDrag(SystemClock.uptimeMillis())
        updateBuffer(fast)
        if (fast) {
            delayed = false
            scheduled = true
            choreographer.postFrameCallback(this)
            if (!dragClock.due(nanos, dragRate, displayHz)) return
        } else dragClock.reset()
        running = true
        dirty = false
        lastFrame = nanos/1_000_000L
        if (initial > 0) initial--
        tick(nanos)
        val frame = packet
        engine.prepare(nanos,frame)
        val a = frame.args
        camera.matrices.copyInto(a, endIndex = 16)
        fun vec(i: Int,p: Position) { a[i]=p.x; a[i+1]=p.y; a[i+2]=p.z }
        fun light(i: Int,l: Light) {
            val d = l.lightDirection
            val norm = -1f / sqrt(d.x*d.x+d.y*d.y+d.z*d.z).coerceAtLeast(.001f)
            a[i] = d.x*norm
            a[i+1] = d.y*norm
            a[i+2] = d.z*norm
            a[i+3] = l.intensity / 16000f
        }
        vec(16,camera.position)
        a[19] = (nanos % 86_400_000_000_000L) / 1e9f
        a[20] = bufferSize.width.toFloat()
        a[21] = bufferSize.height.toFloat()
        val mobilePan = fast && dragRate == DragRate.BOARD && profile == PowerProfile.MOBILE
        a[22] = if (profile == PowerProfile.SAVER || mobilePan) 1f else 0f
        a[23] = camera.viewport.width.toFloat() / bufferSize.width
        val sky = engine.sky
        a[24]=sky.red; a[25]=sky.green; a[26]=sky.blue; a[27]=sky.alpha
        light(28,engine.main)
        light(32,engine.fill)
        val color=engine.main.color
        a[36]=color.red; a[37]=color.green; a[38]=color.blue
        // Mobile keeps only compact local shadow maps so mountains still
        // block lighthouse beams. The sun needs a much larger depth texture.
        a[39] = when {
            !engine.shadows || engine.simple -> 0f
            profile == PowerProfile.POWERED -> 1f
            else -> -1f
        }
        a[40]=engine.phase; a[41]=engine.night; a[42]=engine.darkness
        a[43]=.09f+engine.ambient/24500f
        vec(44,camera.target)
        val delta=Position(camera.position.x-camera.target.x, camera.position.y-camera.target.y, camera.position.z-camera.target.z)
        a[47]=sqrt(delta.x*delta.x+delta.y*delta.y+delta.z*delta.z)
        val version = generation
        val target = checkNotNull(this.target)
        worker.post {
            val ok = try {
                if (target.surface.isValid) {
                    val w = target.window ?: Window(target.surface).also { target.window = it }
                    frame.render()
                    w.swap()
                } else false
            } catch (failure: RuntimeException) {
                Log.e("Brett3D", "Could not render the current surface", failure)
                false
            }
            if (!ok) {
                target.window?.close()
                target.window = null
            }
            ui.post complete@{
                if (version != generation) return@complete
                running = false
                val pending = pendingVsync
                pendingVsync = 0L
                if (ok) {
                    retry = true
                    if (pending != 0L && fastDrag(SystemClock.uptimeMillis()) &&
                        System.nanoTime() - pending < 1_000_000_000L / displayHz.roundToInt()) {
                        draw(pending)
                    } else schedule()
                } else {
                    stopScheduling()
                    // A recreated context needs the full scene. Bound retries to
                    // avoid spinning on a lost window or a persistent GL failure.
                    packet = Packet()
                    engine.restore()
                    if (retry && target.surface.isValid) {
                        retry = false
                        wake()
                    }
                }
            }
        }
    }
}

@SuppressLint("ClickableViewAccessibility")
@Composable
internal fun RustScene(
    modifier: Modifier, engine: Engine, modelLoader: ModelLoader,
    cameraNode: CameraNode, isRendering: @Composable () -> Boolean, texture: Boolean,
    opaque: Boolean = false, continuous: Boolean = false, moving: () -> Boolean = { false },
    dragRate: DragRate = DragRate.DEFAULT, onTouchEvent: ((MotionEvent) -> Boolean)? = null, onFrame: (Long) -> Unit = {},
    content: @Composable SceneScope.() -> Unit,
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val context = androidx.compose.ui.platform.LocalContext.current
    val loop = remember(engine,cameraNode) { FrameLoop(engine,cameraNode) }
    DisposableEffect(loop, lifecycle, context) {
        engine.wake = loop::wake
        val state = LifecycleEventObserver { _, _ ->
            loop.resumed = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            loop.wake()
        }
        lifecycle.addObserver(state)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) = loop.power(c)
        }
        ContextCompat.registerReceiver(context, receiver, IntentFilter().apply {
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
        }, ContextCompat.RECEIVER_NOT_EXPORTED)
        val pm = context.getSystemService(PowerManager::class.java)
        val thermal = PowerManager.OnThermalStatusChangedListener { loop.power(context) }
        val displays = context.getSystemService(DisplayManager::class.java)
        val refresh = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(id: Int) = Unit
            override fun onDisplayRemoved(id: Int) = Unit
            override fun onDisplayChanged(id: Int) = loop.updateHz()
        }
        displays.registerDisplayListener(refresh, null)
        pm.addThermalStatusListener(thermal)
        loop.power(context)
        onDispose {
            lifecycle.removeObserver(state)
            context.unregisterReceiver(receiver)
            displays.unregisterDisplayListener(refresh)
            pm.removeThermalStatusListener(thermal)
            engine.wake = null
            loop.active = false
            loop.detach()
        }
    }
    // Read visibility here. A dialog can pause the loop without recomposing the board.
    val active = isRendering()
    SideEffect {
        loop.active = active
        loop.continuous = continuous
        loop.dragRate = dragRate
        loop.tick = onFrame
        loop.moving = moving
        loop.touch = onTouchEvent
        loop.wake()
    }
    key(loop,texture) {
        AndroidView(modifier = modifier, factory = { ctx ->
            val view = if (texture) TextureView(ctx).apply {
                isOpaque = opaque
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    private var attached: RenderTarget? = null
                    override fun onSurfaceTextureAvailable(t: SurfaceTexture, w: Int, h: Int) {
                        attached = loop.attach(Surface(t),this@apply,w,h)
                    }
                    override fun onSurfaceTextureSizeChanged(t: SurfaceTexture,w: Int,h: Int) = loop.resize(this@apply,w,h)
                    override fun onSurfaceTextureDestroyed(t: SurfaceTexture): Boolean {
                        val old = attached ?: return true
                        attached = null
                        loop.detach(old)
                        // onDispose may already have queued or completed the shutdown.
                        old.closed.thenRun {
                            old.surface.release()
                            t.release()
                        }
                        return false
                    }
                    override fun onSurfaceTextureUpdated(t: SurfaceTexture) = Unit
                }
            } else SurfaceView(ctx).apply {
                holder.addCallback(object : SurfaceHolder.Callback {
                    override fun surfaceCreated(h: SurfaceHolder) { loop.attach(h.surface,this@apply,width,height) }
                    override fun surfaceChanged(h: SurfaceHolder, format: Int, w: Int, height: Int) = loop.resize(this@apply,w,height)
                    override fun surfaceDestroyed(h: SurfaceHolder) = loop.detach()
                })
            }
            view.setOnTouchListener { _, event -> loop.input(event) }
            view
        })
    }
    remember(engine,modelLoader) { SceneScope(engine,modelLoader) }.content()
}
