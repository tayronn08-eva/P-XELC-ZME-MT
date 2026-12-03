package com.example.pixelbot

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.text.InputType
import android.widget.*

class MainActivity : Activity() {
    private var src: Bitmap? = null
    private var picked: Bitmap? = null
    private var size = 16
    private lateinit var preview: ImageView
    private lateinit var nameEt: EditText
    private lateinit var listBox: LinearLayout

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(16), dp(16), dp(16)) }
        setContentView(ScrollView(this).apply { addView(box) })

        fun title(t: String) = TextView(this).apply { text = t; textSize = 18f; setPadding(0, dp(16), 0, dp(4)) }.also { box.addView(it) }
        fun btn(t: String, f: () -> Unit) = Button(this).apply { text = t; setOnClickListener { f() } }.also { box.addView(it) }

        title("1) İzinler")
        btn("Üstte gösterme iznini ver") {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }
        btn("Erişilebilirliği aç (PixelBot → Aç)") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }

        title("2) Resim ekle")
        btn("Galeriden resim seç") {
            startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).apply { type = "image/*" }, 1)
        }
        val rg = RadioGroup(this).apply { orientation = RadioGroup.HORIZONTAL }
        rg.addView(RadioButton(this).apply { text = "16x16"; id = 16 })
        rg.addView(RadioButton(this).apply { text = "32x32"; id = 32 })
        rg.check(16)
        rg.setOnCheckedChangeListener { _, id -> size = id; updatePreview() }
        box.addView(rg)
        preview = ImageView(this).apply { layoutParams = LinearLayout.LayoutParams(dp(200), dp(200)) }
        box.addView(preview)
        nameEt = EditText(this).apply { hint = "Resim adı" }
        box.addView(nameEt)
        btn("Kaydet") {
            val b = picked
            if (b == null) toast("Önce resim seç") else {
                Store.save(this, (nameEt.text.toString().ifBlank { "resim" }) + "_$size", b)
                toast("Kaydedildi"); refreshList()
            }
        }

        title("3) Kayıtlı resimler")
        listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.addView(listBox)

        title("4) Renk modu")
        val cfg = Cfg(this)
        val mg = RadioGroup(this)
        mg.addView(RadioButton(this).apply { text = "Hazır palet (yazı yazmaz, en güvenlisi)"; id = 1 })
        mg.addView(RadioButton(this).apply { text = "Hex kodu (gökkuşağı → kod yaz, tam renk)"; id = 2 })
        mg.check(if (cfg.hex) 2 else 1)
        mg.setOnCheckedChangeListener { _, id -> cfg.hex = (id == 2) }
        box.addView(mg)

        title("5) Izgara ayarı (oran, 0-1)")
        fun field(label: String, v: Float): EditText {
            val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
            row.addView(TextView(this).apply { text = label }, LinearLayout.LayoutParams(dp(110), -2))
            val et = EditText(this).apply { setText(v.toString()); inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL }
            row.addView(et, LinearLayout.LayoutParams(0, -2, 1f)); box.addView(row); return et
        }
        val fl = field("Sol", cfg.cl); val ft = field("Üst", cfg.ct)
        val fr = field("Sağ", cfg.cr); val fb = field("Alt", cfg.cb)
        val fd = field("Bekleme ms", cfg.delay.toFloat())
        btn("Ayarları kaydet") {
            runCatching {
                cfg.cl = fl.text.toString().toFloat(); cfg.ct = ft.text.toString().toFloat()
                cfg.cr = fr.text.toString().toFloat(); cfg.cb = fb.text.toString().toFloat()
                cfg.delay = fd.text.toString().toFloat().toLong()
                toast("Kaydedildi")
            }.onFailure { toast("Geçersiz sayı") }
        }

        title("6) Başlat")
        btn("Yüzen simgeyi aç") {
            if (!Settings.canDrawOverlays(this)) toast("Önce üstte gösterme izni ver")
            else {
                if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 2)
                startForegroundService(Intent(this, OverlayService::class.java))
                toast("Oyunu aç, simge ekranda")
            }
        }
        btn("Yüzen simgeyi kapat") { stopService(Intent(this, OverlayService::class.java)) }
    }

    override fun onResume() { super.onResume(); refreshList() }

    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)
        if (req == 1 && res == RESULT_OK) {
            val uri = data?.data ?: return
            src = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
            updatePreview()
        }
    }

    private fun updatePreview() {
        val s = src ?: return
        val b = Store.fit(s, size); picked = b
        preview.setImageBitmap(Bitmap.createScaledBitmap(b, size * 12, size * 12, false))
    }

    private fun refreshList() {
        listBox.removeAllViews()
        for (nm in Store.names(this)) {
            val bmp = Store.load(this, nm) ?: continue
            val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
            row.addView(ImageView(this).apply {
                setImageBitmap(Bitmap.createScaledBitmap(bmp, bmp.width * 6, bmp.height * 6, false))
                layoutParams = LinearLayout.LayoutParams(dp(64), dp(64))
            })
            row.addView(TextView(this).apply { text = nm }, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(Button(this).apply { text = "Sil"; setOnClickListener { Store.delete(this@MainActivity, nm); refreshList() } })
            listBox.addView(row)
        }
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
}
