package com.example.pixelbot

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.*
import kotlinx.coroutines.*
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

class OverlayService : Service() {
    companion object {
        var waitUser: CompletableDeferred<Unit>? = null
    }

    private lateinit var wm: WindowManager
    private var icon: TextView? = null
    private var iconLp: WindowManager.LayoutParams? = null
    private var panel: View? = null
    private var selected: String? = null
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var job: Job? = null

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val ch = "pixelbot"
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(ch, "PixelBot", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, ch).setContentTitle("PixelBot çalışıyor")
            .setSmallIcon(android.R.drawable.ic_menu_edit).build()
        if (Build.VERSION.SDK_INT >= 29)
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(1, n)
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        addIcon()
    }

    override fun onDestroy() {
        job?.cancel(); scope.cancel()
        icon?.let { runCatching { wm.removeView(it) } }
        hidePanel()
        super.onDestroy()
    }

    private fun lp(w: Int, h: Int) = WindowManager.LayoutParams(
        w, h, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT
    ).apply { gravity = Gravity.TOP or Gravity.START }

    private fun addIcon() {
        val tv = TextView(this).apply {
            text = "🎨"; textSize = 20f; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xCC3F51B5.toInt()) }
        }
        val p = lp(dp(52), dp(52)).apply { x = dp(8); y = dp(80) }
        var sx = 0f; var sy = 0f; var ox = 0; var oy = 0; var moved = false
        tv.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { sx = e.rawX; sy = e.rawY; ox = p.x; oy = p.y; moved = false }
                MotionEvent.ACTION_MOVE -> {
                    if (abs(e.rawX - sx) > 10 || abs(e.rawY - sy) > 10) moved = true
                    if (moved) { p.x = ox + (e.rawX - sx).toInt(); p.y = oy + (e.rawY - sy).toInt(); wm.updateViewLayout(tv, p) }
                }
                MotionEvent.ACTION_UP -> if (!moved) onIconClick()
            }
            true
        }
        wm.addView(tv, p); icon = tv; iconLp = p
    }

    private fun setIcon(t: String) { icon?.text = t; icon?.textSize = if (t.length > 2) 13f else 20f }

    private fun onIconClick() {
        val w = waitUser
        if (w != null && !w.isCompleted) { w.complete(Unit); return }
        if (job?.isActive == true) { stopPaint(); return }
        if (panel != null) hidePanel() else showPanel()
    }

    private fun hidePanel() { panel?.let { runCatching { wm.removeView(it) } }; panel = null }

    private fun showPanel() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(8), dp(8), dp(8), dp(8))
            background = GradientDrawable().apply { cornerRadius = dp(10).toFloat(); setColor(0xEE222222.toInt()) }
        }
        root.addView(TextView(this).apply { text = "Kayıtlı resimler"; setTextColor(Color.WHITE); textSize = 14f })
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val names = Store.names(this)
        if (names.isEmpty()) list.addView(TextView(this).apply { text = "Resim yok. Uygulamadan ekle."; setTextColor(Color.LTGRAY) })
        for (nm in names) {
            val bmp = Store.load(this, nm) ?: continue
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(4), dp(4), dp(4), dp(4))
                if (nm == selected) setBackgroundColor(0xFF3F51B5.toInt())
            }
            row.addView(ImageView(this).apply {
                setImageBitmap(Bitmap.createScaledBitmap(bmp, bmp.width * 8, bmp.height * 8, false))
                layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
            })
            row.addView(TextView(this).apply { text = nm; setTextColor(Color.WHITE); setPadding(dp(8), 0, 0, 0) })
            row.setOnClickListener { selected = nm; hidePanel(); showPanel() }
            list.addView(row)
        }
        root.addView(ScrollView(this).apply { addView(list) }, LinearLayout.LayoutParams(-1, dp(170)))
        val btns = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        btns.addView(Button(this).apply { text = "Başlat"; setOnClickListener { startPaint() } }, LinearLayout.LayoutParams(0, -2, 1f))
        btns.addView(Button(this).apply { text = "Kapat"; setOnClickListener { hidePanel() } }, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(btns)
        val p = lp(dp(260), WindowManager.LayoutParams.WRAP_CONTENT).apply {
            x = (iconLp?.x ?: 0) + dp(60); y = iconLp?.y ?: 0
        }
        wm.addView(root, p); panel = root
    }

    private fun startPaint() {
        val name = selected ?: run { toast("Önce bir resim seç"); return }
        val svc = DrawService.instance ?: run { toast("Erişilebilirlik hizmeti kapalı"); return }
        val bmp = Store.load(this, name) ?: return
        hidePanel()
        job?.cancel()
        job = scope.launch {
            try {
                for (i in 5 downTo 1) { setIcon("$i"); delay(1000) }
                paint(svc, bmp)
                setIcon("✓"); delay(2500)
            } finally { setIcon("🎨"); waitUser = null }
        }
    }

    private fun stopPaint() { job?.cancel(); toast("Durduruldu") }
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    private suspend fun paint(svc: DrawService, bmp: Bitmap) {
        val cfg = Cfg(this)
        val dm = DisplayMetrics()
        @Suppress("DEPRECATION") wm.defaultDisplay.getRealMetrics(dm)
        val W = max(dm.widthPixels, dm.heightPixels).toFloat()
        val H = min(dm.widthPixels, dm.heightPixels).toFloat()
        val n = bmp.width
        val l = cfg.cl * W; val t = cfg.ct * H
        val cw = (cfg.cr - cfg.cl) * W / n; val ch = (cfg.cb - cfg.ct) * H / n
        fun fx(v: Float) = v / 1600f * W
        fun fy(v: Float) = v / 720f * H
        suspend fun tap(x: Float, y: Float) = svc.stroke(x, y, x, y, 40)

        val px = IntArray(n * n); bmp.getPixels(px, 0, n, 0, 0, n, n)
        val hexMode = cfg.hex
        val centers = if (hexMode) GamePalette.quantize(px, 12) else null
        val groups = LinkedHashMap<String, MutableList<Int>>()
        val palOf = HashMap<String, GamePalette.Entry>()
        var total = 0
        for (i in px.indices) {
            val c = px[i]
            if ((c ushr 24) < 128) continue
            val rgb = c and 0xFFFFFF
            total++
            if (centers != null) {
                val k = "%06X".format(GamePalette.nearestOf(rgb, centers))
                groups.getOrPut(k) { mutableListOf() }.add(i)
            } else {
                val e = GamePalette.nearest(rgb)
                val k = "p${e.col}_${e.row}"
                palOf[k] = e
                groups.getOrPut(k) { mutableListOf() }.add(i)
            }
        }
        if (total == 0) return
        var done = 0
        for ((k, list) in groups) {
            if (centers != null) {
                tap(fx(917f), fy(152f)); delay(700)          // gökkuşağı (özel renk)
                tap(fx(1128f), fy(556f)); delay(500)         // hex kutusu
                if (!svc.setFocusedText(k)) {
                    waitUser = CompletableDeferred()
                    setIcon("▶"); toast("Hex kutusuna elle yaz: $k  — sonra yüzen simgeye dokun")
                    waitUser!!.await(); waitUser = null
                }
                delay(400)
                tap(fx(1008f), fy(625f)); delay(600)         // özel renk penceresi "Tamam"
            } else {
                val e = palOf[k]!!
                tap(fx(917f + 56f * e.col), fy(152f + 56f * e.row)); delay(300)
            }
            val set = list.toHashSet()
            for (y in 0 until n) {
                var x = 0
                while (x < n) {
                    if (!set.contains(y * n + x)) { x++; continue }
                    var x2 = x
                    while (x2 + 1 < n && set.contains(y * n + x2 + 1)) x2++
                    val cy = t + (y + 0.5f) * ch
                    svc.stroke(l + (x + 0.5f) * cw, cy, l + (x2 + 0.5f) * cw, cy, 40L + (x2 - x) * 15L)
                    done += x2 - x + 1
                    setIcon("${done * 100 / total}%")
                    delay(cfg.delay)
                    x = x2 + 1
                }
            }
        }
    }
}
