package com.maximasoft.ecoblast.game.engine

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.os.Build
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView

/**
 * SurfaceView with its own render thread (the game loop). Frames are paced by vsync through
 * lockHardwareCanvas (API 26+) or a 60 FPS sleep on older devices.
 */
class GameSurfaceView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : SurfaceView(context, attrs), SurfaceHolder.Callback {

    @Volatile
    var engine: GameEngine? = null
        set(value) {
            field = value
            relayout()
        }

    private var surfaceW = 0
    private var surfaceH = 0
    private var reservedTop = 0f
    private var reservedBottom = 0f
    private var loop: LoopThread? = null

    init {
        holder.addCallback(this)
        isFocusable = true
    }

    /** Screen space covered by the HUD (top) and banner (bottom); the board is fitted between them. */
    fun setReserved(top: Float, bottom: Float) {
        if (top == reservedTop && bottom == reservedBottom) return
        reservedTop = top
        reservedBottom = bottom
        relayout()
    }

    private fun relayout() {
        val e = engine ?: return
        if (surfaceW > 0 && surfaceH > 0) e.layout(surfaceW, surfaceH, reservedTop, reservedBottom)
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        loop = LoopThread().also { it.start() }
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        surfaceW = width
        surfaceH = height
        relayout()
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        loop?.let {
            it.running = false
            try { it.join(500) } catch (_: InterruptedException) { }
        }
        loop = null
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            engine?.tap(event.x, event.y)
            return true
        }
        if (event.actionMasked == MotionEvent.ACTION_UP) performClick()
        return true
    }

    override fun performClick(): Boolean = super.performClick()

    private inner class LoopThread : Thread("EcoBlast-GameLoop") {
        @Volatile var running = true

        override fun run() {
            var last = System.nanoTime()
            while (running) {
                val frameStart = System.nanoTime()
                val dt = (frameStart - last) / 1_000_000_000f
                last = frameStart
                val canvas: Canvas? = try {
                    if (Build.VERSION.SDK_INT >= 26) holder.lockHardwareCanvas() else holder.lockCanvas()
                } catch (_: Exception) {
                    null
                }
                if (canvas == null) {
                    try { sleep(16) } catch (_: InterruptedException) { }
                    continue
                }
                try {
                    val e = engine
                    if (e != null) {
                        e.update(dt)
                        e.draw(canvas)
                    } else {
                        canvas.drawColor(0xFF7CCDEB.toInt())
                    }
                } finally {
                    try { holder.unlockCanvasAndPost(canvas) } catch (_: Exception) { }
                }
                if (Build.VERSION.SDK_INT < 26) {
                    val spent = (System.nanoTime() - frameStart) / 1_000_000L
                    val wait = 16L - spent
                    if (wait > 0) try { sleep(wait) } catch (_: InterruptedException) { }
                }
            }
        }
    }
}
