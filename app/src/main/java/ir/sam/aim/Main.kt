package ir.sam.aim

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import android.view.Gravity
import android.view.accessibility.AccessibilityManager
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import java.io.File

class Main : AppCompatActivity() {

    private lateinit var sp: SharedPreferences
    private lateinit var sw: Switch
    private lateinit var sOverlay: TextView
    private lateinit var sSvc: TextView
    private var pending = false
    private var guard = false

    private val d by lazy { resources.displayMetrics.density }
    private fun dp(v: Int) = (v * d).toInt()

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        sp = getSharedPreferences("sam", Context.MODE_PRIVATE)
        window.statusBarColor = Color.parseColor("#070B12")
        ui()
        if (Build.VERSION.SDK_INT >= 33) {
            try {
                requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 90)
            } catch (_: Throwable) {}
        }
    }

    private fun ui() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#070B12"))
            setPadding(dp(22), dp(44), dp(22), dp(28))
        }

        root.addView(TextView(this).apply {
            text = "سام"
            textSize = 42f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#22D3EE"))
            letterSpacing = 0.18f
        })
        root.addView(TextView(this).apply {
            text = "مدیریت محمد سام"
            textSize = 14f
            setTextColor(Color.parseColor("#7C93AA"))
            setPadding(0, dp(2), 0, dp(4))
        })
        root.addView(TextView(this).apply {
            text = "فری فایر معمولی"
            textSize = 12f
            setTextColor(Color.parseColor("#4A5B6C"))
            setPadding(0, 0, 0, dp(20))
        })

        root.addView(card().apply {
            addView(cap("دسترسی‌ها"))
            sOverlay = row(this, "نمایش روی برنامه‌های دیگر") { overlay() }
            row(this, "ذخیره تنظیمات در فایل") { export() }.text = "آماده"
            row(this, "VPN") { vpn() }.text = "آماده"
        })

        root.addView(card().apply {
            val r = LinearLayout(this@Main).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            r.addView(TextView(this@Main).apply {
                text = "روشن / خاموش"
                textSize = 19f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.parseColor("#E6F0FF"))
                layoutParams = LinearLayout.LayoutParams(0, dp(50), 1f)
            })
            sw = Switch(this@Main)
            sw.isChecked = sp.getBoolean("enabled", false)
            sw.setOnCheckedChangeListener { _, on ->
                if (guard) return@setOnCheckedChangeListener
                if (on) { pending = true; go() } else stopAll()
            }
            r.addView(sw)
            addView(r)
            addView(TextView(this@Main).apply {
                text = "روشن کن، بازی خودش باز می‌شود. دکمه‌ی SAM را ۰.۴ ثانیه نگه دار و بکش تا نشانه را روی خط گلوله کالیبره کنی."
                textSize = 12f
                setTextColor(Color.parseColor("#7C93AA"))
                setPadding(0, dp(6), 0, 0)
            })
        })

        root.addView(card().apply {
            addView(cap("هدف‌گیری خودکار"))
            addView(toggle("روشن", sp.getBoolean("auto", false)) { v ->
                sp.edit().putBoolean("auto", v).apply()
                push()
                if (v && !accOn()) {
                    toast("سرویس سام را روشن کن، وگرنه خودکار کار نمی‌کند")
                    acc()
                }
            })
            sSvc = row(this, "سرویس سام (لازم برای خودکار)") { acc() }
            addView(slider("تیر در رگبار", 1, 5, sp.getInt("burst", 3)) { v ->
                sp.edit().putInt("burst", v).apply()
            })
            addView(slider("شعاع شلیک", 50, 200, (sp.getFloat("frad", 1f) * 100).toInt()) { v ->
                sp.edit().putFloat("frad", v / 100f).apply()
            })
            addView(slider("قدرت کشش", 50, 200, (sp.getFloat("sens", 0.95f) * 100).toInt()) { v ->
                sp.edit().putFloat("sens", v / 100f).apply()
            })
            addView(TextView(this@Main).apply {
                text = "مارکر F را روی دکمه‌ی شلیک خودت بکش. اگر خودکار را خاموش کنی، نشانه تنها می‌ماند و خودت شلیک می‌کنی."
                textSize = 11f
                setTextColor(Color.parseColor("#5C7189"))
                setPadding(0, dp(8), 0, 0)
            })
        })

        root.addView(card().apply {
            addView(cap("شکل نشانه"))
            addView(styles())
            addView(slider("اندازه", 6, 60, sp.getInt("size", 26)) { v ->
                sp.edit().putInt("size", v).apply(); push()
            })
            addView(slider("ضخامت", 1, 6, sp.getInt("thick", 2)) { v ->
                sp.edit().putInt("thick", v).apply(); push()
            })
            addView(slider("شفافیت", 25, 100, sp.getInt("alpha", 80)) { v ->
                sp.edit().putInt("alpha", v).apply(); push()
            })
            addView(colors())
            addView(TextView(this@Main).apply {
                text = "صفر کردن موقعیت"
                textSize = 13f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.parseColor("#FBBF24"))
                setPadding(0, dp(10), 0, dp(2))
                setOnClickListener {
                    sp.edit().putFloat("ox", 0.5f).putFloat("oy", 0.47f).apply()
                    push()
                    toast("نشانه به مرکز برگشت")
                }
            })
        })

        root.addView(TextView(this).apply {
            text = "نسخه 2.2.0 — سه دسترسی، بدون روت"
            textSize = 11f
            setTextColor(Color.parseColor("#4A5B6C"))
            gravity = Gravity.CENTER
            setPadding(0, dp(18), 0, 0)
        })

        val sc = ScrollView(this)
        sc.addView(root)
        setContentView(sc)
        refresh()
    }

    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable().apply {
            cornerRadius = dp(18).toFloat()
            setColor(Color.parseColor("#0C1420"))
            setStroke(dp(1), Color.parseColor("#16222F"))
        }
        setPadding(dp(16), dp(12), dp(16), dp(12))
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) }
    }

    private fun cap(t: String) = TextView(this).apply {
        text = t
        textSize = 12f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(Color.parseColor("#5C7189"))
        setPadding(0, 0, 0, dp(8))
    }

    private fun toggle(t: String, on0: Boolean, cb: (Boolean) -> Unit): LinearLayout {
        val r = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, dp(4))
        }
        r.addView(TextView(this).apply {
            text = t
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#C6D6E6"))
            layoutParams = LinearLayout.LayoutParams(0, dp(36), 1f).apply {
                gravity = Gravity.CENTER_VERTICAL
            }
        })
        val s = Switch(this)
        s.isChecked = on0
        s.setOnCheckedChangeListener { _, v -> cb(v) }
        r.addView(s)
        return r
    }

    private fun styles(): LinearLayout {
        val r = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(2), 0, dp(8))
        }
        val names = listOf("نقطه", "حلقه", "صلیب", "شوون")
        val cur = sp.getInt("style", 1)
        for (i in names.indices) {
            r.addView(TextView(this).apply {
                text = names[i]
                textSize = 12f
                gravity = Gravity.CENTER
                setPadding(dp(10), dp(7), dp(10), dp(7))
                setTextColor(if (i == cur) Color.parseColor("#04121A") else Color.parseColor("#9FB4C8"))
                background = GradientDrawable().apply {
                    cornerRadius = dp(10).toFloat()
                    setColor(if (i == cur) Color.parseColor("#22D3EE") else Color.parseColor("#101A26"))
                }
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(6) }
                setOnClickListener {
                    sp.edit().putInt("style", i).apply()
                    push()
                    ui()
                }
            })
        }
        return r
    }

    private fun row(p: LinearLayout, t: String, tap: () -> Unit): TextView {
        val r = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(9), 0, dp(9))
            setOnClickListener { tap() }
        }
        r.addView(TextView(this).apply {
            text = t
            textSize = 14f
            setTextColor(Color.parseColor("#C6D6E6"))
            layoutParams = LinearLayout.LayoutParams(0, dp(28), 1f).apply {
                gravity = Gravity.CENTER_VERTICAL
            }
        })
        val s = TextView(this).apply {
            text = "بزن"
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#FBBF24"))
            setPadding(dp(10), dp(4), dp(10), dp(4))
            background = GradientDrawable().apply {
                cornerRadius = dp(9).toFloat()
                setColor(Color.parseColor("#2A2210"))
            }
        }
        r.addView(s)
        p.addView(r)
        return s
    }

    private fun slider(t: String, min: Int, max: Int, cur: Int, on: (Int) -> Unit): LinearLayout {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(6), 0, dp(2))
        }
        val label = TextView(this).apply {
            text = "$t  $cur"
            textSize = 13f
            setTextColor(Color.parseColor("#9FB4C8"))
        }
        box.addView(label)
        box.addView(SeekBar(this).apply {
            this.max = max - min
            progress = (cur - min).coerceIn(0, max - min)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, v: Int, u: Boolean) {
                    label.text = "$t  ${v + min}"
                    on(v + min)
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        })
        return box
    }

    private fun colors(): LinearLayout {
        val r = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, dp(2))
        }
        for (c in listOf("#22D3EE", "#34D399", "#F43F5E", "#FBBF24", "#FFFFFF")) {
            r.addView(TextView(this).apply {
                text = "  "
                setBackgroundColor(Color.parseColor(c))
                layoutParams = LinearLayout.LayoutParams(dp(34), dp(26)).apply {
                    rightMargin = dp(8)
                }
                setOnClickListener {
                    sp.edit().putInt("color", Color.parseColor(c)).apply()
                    push()
                }
            })
        }
        return r
    }

    // ---------- state ----------

    private fun canOverlay() = Settings.canDrawOverlays(this)

    private fun accOn(): Boolean = try {
        val am = getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
        am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            .any { it.resolveInfo?.serviceInfo?.packageName == packageName }
    } catch (_: Throwable) {
        false
    }

    private fun refresh() {
        mark(sOverlay, canOverlay())
        mark(sSvc, accOn())
    }

    private fun mark(tv: TextView, ok: Boolean) {
        tv.text = if (ok) "آماده" else "بزن"
        tv.setTextColor(if (ok) Color.parseColor("#34D399") else Color.parseColor("#FBBF24"))
        (tv.background as? GradientDrawable)?.setColor(
            if (ok) Color.parseColor("#0F2A22") else Color.parseColor("#2A2210")
        )
    }

    private fun push() {
        if (sp.getBoolean("enabled", false)) {
            try {
                startService(Intent(this, SamService::class.java).setAction(SamService.RELOAD))
            } catch (_: Throwable) {}
        }
    }

    // ---------- perms ----------

    private fun overlay() {
        if (canOverlay()) return
        try {
            startActivityForResult(
                Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                ), RC_OVER
            )
        } catch (_: Throwable) { toast("این گوشی تنظیم اورلی ندارد") }
    }

    private fun acc() {
        try { startActivityForResult(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS), RC_ACC) }
        catch (_: Throwable) { toast("تنظیمات باز نشد") }
    }

    private fun vpn() {
        try {
            val i = VpnService.prepare(this)
            if (i != null) startActivityForResult(i, RC_VPN) else toast("VPN از قبل مجاز است")
        } catch (_: Throwable) {}
    }

    private fun go() {
        if (!canOverlay()) { toast("اول اجازه‌ی نمایش روی برنامه‌ها را بده"); overlay(); return }
        try {
            val i = VpnService.prepare(this)
            if (i != null) { startActivityForResult(i, RC_VPN); return }
        } catch (_: Throwable) {}
        launch()
    }

    private fun launch() {
        sp.edit().putBoolean("enabled", true).apply()
        pending = false
        guard = true
        sw.isChecked = true
        guard = false
        try {
            ContextCompat.startForegroundService(
                this,
                Intent(this, SamService::class.java)
                    .setAction(SamService.START)
                    .putExtra("auto", true)
            )
            startService(Intent(this, SamVpn::class.java))
        } catch (_: Throwable) { toast("سرویس شروع نشد"); return }
        refresh()
        toast("سام روشن شد")
        sw.postDelayed({ moveTaskToBack(true) }, 600)
    }

    private fun stopAll() {
        sp.edit().putBoolean("enabled", false).apply()
        try {
            startService(Intent(this, SamService::class.java).setAction(SamService.STOP))
            stopService(Intent(this, SamVpn::class.java))
        } catch (_: Throwable) {}
        toast("سام خاموش شد")
    }

    private fun export() {
        val json = "{\"style\":${sp.getInt("style", 1)},\"size\":${sp.getInt("size", 26)}," +
            "\"thick\":${sp.getInt("thick", 2)},\"alpha\":${sp.getInt("alpha", 80)}," +
            "\"ox\":${sp.getFloat("ox", 0.5f)},\"oy\":${sp.getFloat("oy", 0.47f)}," +
            "\"auto\":${sp.getBoolean("auto", false)},\"burst\":${sp.getInt("burst", 3)}}"
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                val v = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, "sam_config.json")
                    put(MediaStore.Downloads.MIME_TYPE, "application/json")
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Sam")
                }
                val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v)
                if (uri != null) {
                    contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray()) }
                    toast("ذخیره شد: Download/Sam")
                } else toast("ذخیره نشد")
            } else {
                val dir = File(Environment.getExternalStorageDirectory(), "Sam")
                dir.mkdirs()
                File(dir, "sam_config.json").writeText(json)
                toast("ذخیره شد")
            }
        } catch (_: Throwable) { toast("ذخیره نشد") }
    }

    // ---------- lifecycle ----------

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(rq: Int, rc: Int, data: Intent?) {
        super.onActivityResult(rq, rc, data)
        refresh()
        if (pending) sw.postDelayed({ go() }, 350)
    }

    override fun onResume() {
        super.onResume()
        guard = true
        sw.isChecked = sp.getBoolean("enabled", false)
        guard = false
        refresh()
        if (pending) sw.postDelayed({ go() }, 400)
    }

    private fun toast(m: String) = Toast.makeText(this, m, Toast.LENGTH_SHORT).show()

    companion object {
        private const val RC_OVER = 701
        private const val RC_ACC = 702
        private const val RC_VPN = 703
    }
}
