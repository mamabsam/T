package ir.sam.aim

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Path
import android.os.Handler
import android.os.SystemClock
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import kotlin.math.hypot
import kotlin.math.max

class Auto : AccessibilityService() {

    private val h by lazy { Handler(mainLooper) }
    @Volatile private var running = false
    @Volatile private var busy = false
    @Volatile private var bursting = false
    private var px = IntArray(0)

    private var lastX = -1f
    private var lastY = -1f
    private var lastT = 0L
    private var vx = 0f
    private var vy = 0f
    private var lastFire = 0L

    private val ticker = object : Runnable {
        override fun run() {
            if (!running) return
            tick()
        }
    }

    private fun prefs() = getSharedPreferences("sam", Context.MODE_PRIVATE)

    override fun onServiceConnected() {
        inst = this
        if (prefs().getBoolean("auto", false) && prefs().getBoolean("enabled", false)) start()
    }

    override fun onDestroy() {
        stop()
        if (inst === this) inst = null
        super.onDestroy()
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    fun start() {
        if (running) return
        running = true
        lastX = -1f
        h.removeCallbacksAndMessages(null)
        h.postDelayed(ticker, 420L)
    }

    fun stop() {
        running = false
        busy = false
        bursting = false
        h.removeCallbacksAndMessages(null)
    }

    private fun next(ms: Long) {
        if (running && !bursting) h.postDelayed(ticker, ms)
    }

    private fun tick() {
        if (!running || bursting) return
        if (busy) { next(120L); return }

        val pkg = try { rootInActiveWindow?.packageName?.toString() } catch (_: Throwable) { null }
        if (pkg != null && pkg != FF) { next(300L); return }
        if (SystemClock.elapsedRealtime() - lastFire < 120L) { next(80L); return }

        busy = true
        val un = Runnable { busy = false }
        h.postDelayed(un, 1200L)

        try {
            takeScreenshot(
                Display.DEFAULT_DISPLAY, mainExecutor,
                object : TakeScreenshotCallback {
                    override fun onSuccess(r: ScreenshotResult) {
                        h.removeCallbacks(un)
                        var ok = false
                        try { ok = shoot(r) } catch (_: Throwable) {}
                        busy = false
                        next(if (ok) 30L else 320L)
                    }

                    override fun onFailure(code: Int) {
                        h.removeCallbacks(un)
                        busy = false
                        next(if (code == 3) 85L else 330L)
                    }
                }
            )
        } catch (_: Throwable) {
            h.removeCallbacks(un)
            busy = false
            next(330L)
        }
    }

    private fun shoot(r: ScreenshotResult): Boolean {
        val buf = r.hardwareBuffer ?: return false
        val hw = Bitmap.wrapHardwareBuffer(buf, r.colorSpace) ?: return false
        val sw = hw.width
        val sh = hw.height
        if (sw < 320 || sh < 320) return false

        val soft = hw.copy(Bitmap.Config.ARGB_8888, false) ?: return false
        if (px.size < sw * sh) px = IntArray(sw * sh)
        soft.getPixels(px, 0, sw, 0, 0, sw, sh)
        soft.recycle()

        val p = prefs()
        val t = Detector.find(px, sw, sh) ?: run { lastX = -1f; return false }

        val now = SystemClock.elapsedRealtime()
        if (lastX >= 0f && hypot(t.x - lastX, t.y - lastY) < 70f && now - lastT in 1..700) {
            val dt = (now - lastT).toFloat().coerceAtLeast(60f)
            vx = 0.55f * vx + 0.45f * ((t.x - lastX) / dt)
            vy = 0.55f * vy + 0.45f * ((t.y - lastY) / dt)
        } else {
            vx = 0f
            vy = 0f
        }
        lastX = t.x
        lastY = t.y
        lastT = now

        val lead = 95f
        val cx = sw / 2f
        val cy = sh / 2f
        val tx = t.x + vx * lead
        val ty = t.y + vy * lead

        var dx = tx - cx
        var dy = ty - cy
        val dist = hypot(dx, dy)

        val mult = p.getFloat("frad", 1f)
        val fireR = max(11f, t.w * 0.28f) * mult
        val autoFire = p.getBoolean("autofire", true)

        if (autoFire && dist < fireR) {
            val n = p.getInt("burst", 3).coerceIn(1, 5)
            burst(p.getFloat("fxp", 0.86f) * sw, p.getFloat("fyp", 0.70f) * sh, n)
            return true
        }

        if (dist < 4f) return true

        val damp = p.getFloat("sens", 0.95f) * 0.9f
        dx *= damp
        dy *= damp
        val capX = cx * 0.40f
        val capY = cy * 0.40f
        if (dx > capX) dx = capX
        if (dx < -capX) dx = -capX
        if (dy > capY) dy = capY
        if (dy < -capY) dy = -capY

        swipe(cx, cy, cx + dx, cy + dy)
        return true
    }

    private fun burst(fx: Float, fy: Float, count: Int) {
        if (bursting) return
        bursting = true
        var i = 0
        val step = object : Runnable {
            override fun run() {
                if (!running) { bursting = false; return }
                tap(fx, fy)
                i++
                if (i >= count) {
                    lastFire = SystemClock.elapsedRealtime()
                    bursting = false
                    next(140L)
                } else {
                    h.postDelayed(this, 82L)
                }
            }
        }
        h.post(step)
    }

    private fun swipe(x1: Float, y1: Float, x2: Float, y2: Float) {
        val path = Path().apply {
            moveTo(x1, y1)
            lineTo(x2, y2)
        }
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 45L))
            .build()
        try { dispatchGesture(g, null, null) } catch (_: Throwable) {}
    }

    private fun tap(x: Float, y: Float) {
        val path = Path().apply { moveTo(x, y) }
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 38L))
            .build()
        try { dispatchGesture(g, null, null) } catch (_: Throwable) {}
    }

    companion object {
        const val FF = "com.dts.freefireth"
        @Volatile var inst: Auto? = null
    }
}

object Detector {

    class T(val x: Float, val y: Float, val w: Int, val s: Float)

    private fun lum(c: Int): Int {
        val r = (c ushr 16) and 0xFF
        val g = (c ushr 8) and 0xFF
        val b = c and 0xFF
        return (r * 30 + g * 59 + b * 11) / 100
    }

    private fun core(c: Int): Boolean {
        val r = (c ushr 16) and 0xFF
        val g = (c ushr 8) and 0xFF
        val b = c and 0xFF
        return r >= 128 && r - g >= 58 && r - b >= 58 && g <= 128
    }

    fun find(px: IntArray, w: Int, h: Int): T? {
        if (w < 200 || h < 200) return null
        val cx = w / 2f
        val cy = h / 2f
        val yt = (h * 0.085f).toInt()
        val yb = (h * 0.885f).toInt()

        var best: T? = null
        var hits = 0
        var y = yt

        while (y < yb && hits < 70) {
            val row = y * w
            var x = 3
            while (x < w - 3) {
                if (!core(px[row + x])) { x += 2; continue }

                var a = x
                while (a > 3 && core(px[row + a - 1])) a--
                var b = x
                while (b < w - 4 && core(px[row + b + 1])) b++
                val len = b - a + 1
                x = b + 2

                if (len < 34 || len > 560) continue

                val mid = (a + b) / 2
                var top = y
                while (top > yt && y - top < 18 && core(px[top * w + mid])) top--
                if (core(px[top * w + mid])) top++
                var bot = y
                while (bot < yb && bot - top < 18 && core(px[bot * w + mid])) bot++
                val th = bot - top
                if (th < 2 || th > 17) continue
                if (top - 3 < yt || bot + 3 >= h) continue

                if (lum(px[(top - 3) * w + mid]) > 105) continue
                if (lum(px[(bot + 2) * w + mid]) > 105) continue
                if (lum(px[(top - 3) * w + a + 1]) > 130) continue

                hits++

                val headX = mid.toFloat()
                val headY = top - len * 0.55f
                if (headY < yt) continue

                val d = hypot(headX - cx, headY - cy)
                val sc = 2600f - d * 2.4f + len * 2.6f
                val cur = best
                if (cur == null || sc > cur.s) best = T(headX, headY, len, sc)

                y = bot + 1
            }
            y += 2
        }
        return best
    }
}
