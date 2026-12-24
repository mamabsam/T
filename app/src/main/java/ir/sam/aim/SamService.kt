package ir.sam.aim

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ServiceInfo
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.VpnService
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import kotlin.math.hypot

class SamService : Service() {

    private lateinit var sp: SharedPreferences
    private var wm: WindowManager? = null

    private var bubble: TextView? = null
    private var blp: WindowManager.LayoutParams? = null
    private var reticle: ReticleView? = null

    private val hold = Handler()
    private var dragging = false

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        sp = getSharedPreferences("sam", Context.MODE_PRIVATE)
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
    }

    override fun onStartCommand(i: Intent?, f: Int, s: Int): Int {
        when (i?.action) {
            STOP -> {
                sp.edit().putBoolean("enabled", false).apply()
                Auto.inst?.stop()
                kill()
                stopSelf()
            }
            RELOAD -> {
                cfg()
                syncAuto()
            }
            else -> {
                sp.edit().putBoolean("enabled", true).apply()
                fg()
                bubble()
                addReticle()
                syncAuto()
                if (i?.getBooleanExtra("auto", false) == true) {
                    Handler(mainLooper).postDelayed({ game() }, 800)
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun syncAuto() {
        val a = Auto.inst ?: return
        if (sp.getBoolean("enabled", false) && sp.getBoolean("auto", false)) a.start() else a.stop()
    }

    private fun fg() {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CH) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CH, "سام", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val pi = PendingIntent.getActivity(
            this, 0, Intent(this, Main::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n: Notification = NotificationCompat.Builder(this, CH)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("سام")
            .setContentText("فعال است")
            .setOngoing(true)
            .setContentIntent(pi)
            .build()
        val t = if (Build.VERSION.SDK_INT >= 34)
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        try { ServiceCompat.startForeground(this, NID, n, t) } catch (_: Throwable) {}
    }

    // ---------- دکمه ----------

    private fun bubble() {
        if (bubble != null) { paint(); return }
        val d = resources.displayMetrics.density
        val sz = (52 * d).toInt()
        val tv = TextView(this).apply {
            text = "SAM"
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }
        bubble = tv

        val p = WindowManager.LayoutParams(
            sz, sz, wType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        )
        p.gravity = Gravity.TOP or Gravity.START
        p.x = (14 * d).toInt()
        p.y = (resources.displayMetrics.heightPixels * 0.3f).toInt()
        blp = p

        var ax = 0f
        var ay = 0f
        var sx = 0
        var sy = 0
        var moved = false

        val arm = Runnable {
            if (!moved) {
                dragging = true
                tv.text = "✥"
            }
        }

        tv.setOnTouchListener { _, e ->
            val lp = blp ?: return@setOnTouchListener false
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    ax = e.rawX; ay = e.rawY; sx = lp.x; sy = lp.y
                    moved = false
                    dragging = false
                    hold.postDelayed(arm, 380L)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - ax
                    val dy = e.rawY - ay
                    if (hypot(dx, dy) > 14f && !dragging) {
                        moved = true
                        hold.removeCallbacks(arm)
                    }
                    if (dragging) {
                        reticle?.let { r ->
                            r.offXFrac = e.rawX / resources.displayMetrics.widthPixels
                            r.offYFrac = e.rawY / resources.displayMetrics.heightPixels
                            r.invalidate()
                        }
                    } else {
                        lp.x = sx + dx.toInt()
                        lp.y = sy + dy.toInt()
                        try { wm?.updateViewLayout(tv, lp) } catch (_: Throwable) {}
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    hold.removeCallbacks(arm)
                    if (dragging) {
                        reticle?.let { r ->
                            sp.edit().putFloat("ox", r.offXFrac).putFloat("oy", r.offYFrac).apply()
                        }
                        dragging = false
                        tv.text = "SAM"
                    } else if (!moved) {
                        flip()
                    }
                    true
                }
                else -> false
            }
        }
        try { wm?.addView(tv, p) } catch (_: Throwable) {}
        paint()
    }

    private fun paint() {
        val d = resources.displayMetrics.density
        val on = sp.getBoolean("enabled", false)
        bubble?.apply {
            setTextColor(if (on) Color.parseColor("#04121A") else Color.parseColor("#8FA3B8"))
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(if (on) Color.parseColor("#CC22D3EE") else Color.parseColor("#CC101820"))
                setStroke((2 * d).toInt(), Color.parseColor("#3322D3EE"))
            }
            alpha = if (on) 1f else 0.7f
        }
    }

    private fun flip() {
        val on = !sp.getBoolean("enabled", false)
        sp.edit().putBoolean("enabled", on).apply()
        paint()
        if (on) addReticle() else dropReticle()
        syncAuto()
    }

    // ---------- نشانه ----------

    private fun addReticle() {
        if (reticle != null) { cfg(); return }
        val v = ReticleView(this)
        v.offXFrac = sp.getFloat("ox", 0.5f)
        v.offYFrac = sp.getFloat("oy", 0.47f)
        reticle = v

        val p = WindowManager.LayoutParams(
            -1, -1, wType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        p.gravity = Gravity.TOP or Gravity.START
        try { wm?.addView(v, p) } catch (_: Throwable) {}
        cfg()
    }

    private fun cfg() {
        reticle?.apply {
            style = sp.getInt("style", 1)
            radiusDp = sp.getInt("size", 26).toFloat()
            thickDp = sp.getInt("thick", 2).toFloat()
            alphaPct = sp.getInt("alpha", 80)
            color = sp.getInt("color", Color.parseColor("#22D3EE"))
            invalidate()
        }
    }

    private fun dropReticle() {
        try { reticle?.let { wm?.removeView(it) } } catch (_: Throwable) {}
        reticle = null
    }

    private fun kill() {
        dropReticle()
        try { bubble?.let { wm?.removeView(it) } } catch (_: Throwable) {}
        bubble = null
        blp = null
    }

    private fun wType() =
        if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE

    private fun game() {
        val i = packageManager.getLaunchIntentForPackage(Auto.FF) ?: return
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        try { startActivity(i) } catch (_: Throwable) {}
    }

    override fun onDestroy() {
        kill()
        try { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) } catch (_: Throwable) {}
        super.onDestroy()
    }

    companion object {
        const val START = "ir.sam.aim.S"
        const val STOP = "ir.sam.aim.X"
        const val RELOAD = "ir.sam.aim.R"
        private const val CH = "sam_run"
        private const val NID = 1101
    }
}

class ReticleView(c: Context) : View(c) {

    var offXFrac = 0.5f
    var offYFrac = 0.47f
    var radiusDp = 26f
    var thickDp = 2f
    var alphaPct = 80
    var style = 1
    var color = Color.parseColor("#22D3EE")

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val d = resources.displayMetrics.density

    override fun onDraw(canvas: Canvas) {
        val cx = offXFrac * width
        val cy = offYFrac * height
        val r = radiusDp * d
        val th = thickDp * d

        p.color = color
        p.alpha = (255 * alphaPct / 100).coerceIn(25, 255)
        p.strokeWidth = th
        p.style = Paint.Style.STROKE

        when (style) {
            0 -> {
                p.style = Paint.Style.FILL
                canvas.drawCircle(cx, cy, th * 1.5f, p)
            }
            2 -> {
                val gap = 4f * d
                canvas.drawLine(cx - gap - r, cy, cx - gap, cy, p)
                canvas.drawLine(cx + gap, cy, cx + gap + r, cy, p)
                canvas.drawLine(cx, cy - gap - r, cx, cy - gap, p)
                canvas.drawLine(cx, cy + gap, cx, cy + gap + r, p)
                p.style = Paint.Style.FILL
                canvas.drawCircle(cx, cy, th * 0.9f, p)
            }
            3 -> {
                val a = r * 0.55f
                canvas.drawLine(cx - a, cy - a, cx, cy, p)
                canvas.drawLine(cx + a, cy - a, cx, cy, p)
                p.style = Paint.Style.FILL
                canvas.drawCircle(cx, cy, th * 0.9f, p)
            }
            else -> {
                canvas.drawCircle(cx, cy, r, p)
                val gap = 2.5f * d
                canvas.drawLine(cx - gap - r * 0.5f, cy, cx - gap, cy, p)
                canvas.drawLine(cx + gap, cy, cx + gap + r * 0.5f, cy, p)
                p.style = Paint.Style.FILL
                canvas.drawCircle(cx, cy, th * 0.9f, p)
            }
        }
    }
}

class SamVpn : VpnService() {

    private var tun: ParcelFileDescriptor? = null

    override fun onStartCommand(i: Intent?, f: Int, s: Int): Int {
        fg()
        if (tun == null) {
            tun = try {
                Builder().setSession("Sam").addAddress("10.8.0.2", 32).setMtu(1500).establish()
            } catch (_: Throwable) { null }
        }
        return START_STICKY
    }

    private fun fg() {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHV) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHV, "سام", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val n: Notification = NotificationCompat.Builder(this, CHV)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("سام")
            .setContentText("تونل فعال")
            .setOngoing(true)
            .build()
        val t = if (Build.VERSION.SDK_INT >= 34)
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        try { ServiceCompat.startForeground(this, NIDV, n, t) } catch (_: Throwable) {}
    }

    override fun onRevoke() = stopSelf()

    override fun onDestroy() {
        try { tun?.close() } catch (_: Throwable) {}
        tun = null
        super.onDestroy()
    }

    companion object {
        private const val CHV = "sam_vpn"
        private const val NIDV = 2202
    }
}
