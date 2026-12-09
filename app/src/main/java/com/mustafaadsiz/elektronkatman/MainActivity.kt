package com.mustafaadsiz.elektronkatman

import android.Manifest
import android.app.AlertDialog
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.Rect
import android.graphics.RectF
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {

    private enum class Mode { SCANNING, PLACING, RESULT }

    private class Found(val element: ElementInfo, val box: RectF)

    private lateinit var previewView: PreviewView
    private lateinit var overlay: OverlayView
    private lateinit var topBar: View
    private lateinit var bottomBar: View
    private lateinit var tvStatus: TextView
    private lateinit var tvResult: TextView
    private lateinit var tvStats: TextView
    private lateinit var btnOk: Button
    private lateinit var btnReset: Button
    private lateinit var btnTorch: Button
    private lateinit var seekSize: SeekBar

    private var camera: Camera? = null
    private var torchOn = false

    private val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
    private val worker = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    private var mode = Mode.SCANNING
    private var element: ElementInfo? = null
    private var candidate: ElementInfo? = null
    private var candidateHits = 0
    private var lastFound: Found? = null
    private var center: PointF? = null
    private var manualCenter = false
    private var ocrBusy = false
    private var checking = false
    private var loopRunning = false

    private var attempts = 0
    private var corrects = 0

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) startCamera() else tvStatus.text = getString(R.string.izin_gerekli)
        }

    private val ocrLoop = object : Runnable {
        override fun run() {
            if (!loopRunning) return
            runOcr()
            handler.postDelayed(this, if (mode == Mode.SCANNING) 450L else 900L)
        }
    }

    // ---------------------------------------------------------------- yaşam döngüsü

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        previewView = findViewById(R.id.preview)
        overlay = findViewById(R.id.overlay)
        topBar = findViewById(R.id.topBar)
        bottomBar = findViewById(R.id.bottomBar)
        tvStatus = findViewById(R.id.status)
        tvResult = findViewById(R.id.result)
        tvStats = findViewById(R.id.stats)
        btnOk = findViewById(R.id.btnOk)
        btnReset = findViewById(R.id.btnReset)
        btnTorch = findViewById(R.id.btnTorch)
        seekSize = findViewById(R.id.seekSize)

        previewView.implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        previewView.scaleType = PreviewView.ScaleType.FILL_CENTER

        findViewById<Button>(R.id.btnNa).setOnClickListener { chooseManually(ElementInfo.NA) }
        findViewById<Button>(R.id.btnCl).setOnClickListener { chooseManually(ElementInfo.CL) }
        findViewById<Button>(R.id.btnCa).setOnClickListener { chooseManually(ElementInfo.CA) }
        findViewById<Button>(R.id.btnHelp).setOnClickListener { showHelp() }
        btnTorch.setOnClickListener { toggleTorch() }
        btnOk.setOnClickListener { onOk() }
        btnReset.setOnClickListener { resetToScanning() }

        seekSize.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                overlay.spacing = spacingFromProgress(progress)
                overlay.invalidate()
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })

        overlay.setOnTouchListener { _, ev ->
            if (mode == Mode.SCANNING) return@setOnTouchListener false
            if (ev.action == MotionEvent.ACTION_DOWN || ev.action == MotionEvent.ACTION_MOVE) {
                manualCenter = true
                center = PointF(ev.x, ev.y)
                overlay.center = center
                overlay.invalidate()
            }
            true
        }

        previewView.post { overlay.spacing = spacingFromProgress(seekSize.progress) }

        tts = TextToSpeech(this) { st ->
            if (st == TextToSpeech.SUCCESS) {
                val r = tts?.setLanguage(Locale("tr", "TR"))
                ttsReady = r != TextToSpeech.LANG_MISSING_DATA && r != TextToSpeech.LANG_NOT_SUPPORTED
            }
        }

        resetToScanning()
        updateStats()

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            startCamera()
        } else {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }

        val prefs = getSharedPreferences("ayarlar", MODE_PRIVATE)
        if (!prefs.getBoolean("yardim_goruldu", false)) {
            prefs.edit().putBoolean("yardim_goruldu", true).apply()
            showHelp()
        }
    }

    override fun onResume() {
        super.onResume()
        loopRunning = true
        handler.removeCallbacks(ocrLoop)
        handler.postDelayed(ocrLoop, 600L)
    }

    override fun onPause() {
        super.onPause()
        loopRunning = false
        handler.removeCallbacks(ocrLoop)
    }

    override fun onDestroy() {
        super.onDestroy()
        tts?.stop()
        tts?.shutdown()
        worker.shutdown()
        recognizer.close()
    }

    // ---------------------------------------------------------------- kamera

    private fun startCamera() {
        val providerFuture = ProcessCameraProvider.getInstance(this)
        providerFuture.addListener({
            try {
                val provider = providerFuture.get()
                val preview = Preview.Builder().build()
                preview.setSurfaceProvider(previewView.surfaceProvider)
                provider.unbindAll()
                camera = provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, preview)
                btnTorch.visibility = if (camera?.cameraInfo?.hasFlashUnit() == true) View.VISIBLE else View.GONE
            } catch (e: Exception) {
                tvStatus.text = getString(R.string.kamera_hatasi, e.message ?: "")
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun toggleTorch() {
        val cam = camera ?: return
        torchOn = !torchOn
        cam.cameraControl.enableTorch(torchOn)
        btnTorch.text = if (torchOn) getString(R.string.fener_kapat) else getString(R.string.fener)
    }

    // ---------------------------------------------------------------- sembol okuma (OCR)

    private fun runOcr() {
        if (ocrBusy || checking) return
        if (mode != Mode.SCANNING && manualCenter) return
        val full = previewView.bitmap ?: return
        val scale = min(1f, 720f / full.width)
        val bmp = if (scale < 1f) {
            Bitmap.createScaledBitmap(full, (full.width * scale).roundToInt(), (full.height * scale).roundToInt(), true)
        } else full
        val fx = previewView.width.toFloat() / bmp.width
        val fy = previewView.height.toFloat() / bmp.height
        ocrBusy = true
        recognizer.process(InputImage.fromBitmap(bmp, 0))
            .addOnSuccessListener { text ->
                val found = findSymbol(text, fx, fy)
                if (found != null) {
                    ocrBusy = false
                    onTextResult(found)
                } else {
                    // Koyu kartona beyaz kalemle yazılmış olabilir: renkleri ters çevirip bir kez daha dene
                    recognizer.process(InputImage.fromBitmap(invert(bmp), 0))
                        .addOnSuccessListener { t2 -> onTextResult(findSymbol(t2, fx, fy)) }
                        .addOnCompleteListener { ocrBusy = false }
                }
            }
            .addOnFailureListener { ocrBusy = false }
    }

    private fun invert(src: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val cm = ColorMatrix(
            floatArrayOf(
                -1f, 0f, 0f, 0f, 255f,
                0f, -1f, 0f, 0f, 255f,
                0f, 0f, -1f, 0f, 255f,
                0f, 0f, 0f, 1f, 0f
            )
        )
        val paint = Paint().apply { colorFilter = ColorMatrixColorFilter(cm) }
        Canvas(out).drawBitmap(src, 0f, 0f, paint)
        return out
    }

    private fun findSymbol(text: Text, fx: Float, fy: Float): Found? {
        var best: Found? = null
        var bestArea = 0f
        for (block in text.textBlocks) {
            for (line in block.lines) {
                val cands = ArrayList<Pair<String, Rect?>>()
                for (el in line.elements) cands.add(Pair(el.text, el.boundingBox))
                cands.add(Pair(line.text, line.boundingBox))
                for ((s, box) in cands) {
                    val e = ElementInfo.parse(s) ?: continue
                    val b = box ?: continue
                    val r = RectF(b.left * fx, b.top * fy, b.right * fx, b.bottom * fy)
                    val area = r.width() * r.height()
                    if (area > bestArea) {
                        bestArea = area
                        best = Found(e, r)
                    }
                }
            }
        }
        return best
    }

    private fun onTextResult(found: Found?) {
        if (isFinishing || checking) return
        when (mode) {
            Mode.SCANNING -> {
                overlay.symbolBox = found?.box
                overlay.invalidate()
                if (found == null) {
                    candidateHits = 0
                    return
                }
                lastFound = found
                if (found.element == candidate) candidateHits++ else {
                    candidate = found.element
                    candidateHits = 1
                }
                tvStatus.text = getString(R.string.okunuyor, found.element.symbol)
                if (candidateHits >= 2) {
                    lockElement(found.element, PointF(found.box.centerX(), found.box.centerY()), found.box, track = true)
                }
            }
            Mode.PLACING, Mode.RESULT -> {
                // Sembolü izleyerek halkaları kâğıdın üzerinde tut
                if (manualCenter || found == null || found.element != element) return
                val c = center ?: return
                val nx = found.box.centerX()
                val ny = found.box.centerY()
                if (hypot(nx - c.x, ny - c.y) > overlay.spacing * 1.5f) return
                center = PointF(c.x * 0.5f + nx * 0.5f, c.y * 0.5f + ny * 0.5f)
                overlay.center = center
                overlay.invalidate()
            }
        }
    }

    // ---------------------------------------------------------------- durumlar

    private fun lockElement(e: ElementInfo, c: PointF, box: RectF?, track: Boolean) {
        element = e
        center = c
        manualCenter = !track
        mode = Mode.PLACING
        if (box != null) {
            // Yazılan sembol çekirdeğin içine sığsın
            val need = hypot(box.width(), box.height()) / 2f / 0.55f
            if (need > overlay.spacing) setSpacing(need)
        }
        overlay.symbolBox = null
        overlay.center = c
        overlay.showRings = true
        clearResult()
        tvStatus.text = if (manualCenter) {
            getString(R.string.secildi_elle, e.adi, e.symbol)
        } else {
            getString(R.string.okundu, e.adi, e.symbol)
        }
        btnOk.isEnabled = true
        speak(e.adi)
    }

    /** Sembol okunamazsa öğretmen/öğrenci elementi düğmeyle seçer. */
    private fun chooseManually(e: ElementInfo) {
        val seen = overlay.symbolBox
        val c = center
        when {
            mode == Mode.SCANNING && seen != null ->
                lockElement(e, PointF(seen.centerX(), seen.centerY()), seen, track = true)
            mode != Mode.SCANNING && c != null ->
                lockElement(e, c, null, track = !manualCenter)
            else ->
                lockElement(e, visibleCenter(), null, track = false)
        }
    }

    private fun visibleCenter(): PointF {
        val top = topBar.bottom.toFloat()
        val bottom = bottomBar.top.toFloat().takeIf { it > top } ?: previewView.height.toFloat()
        return PointF(previewView.width / 2f, (top + bottom) / 2f)
    }

    private fun resetToScanning() {
        mode = Mode.SCANNING
        element = null
        candidate = null
        candidateHits = 0
        lastFound = null
        center = null
        manualCenter = false
        overlay.center = null
        overlay.showRings = false
        overlay.symbolBox = null
        clearResult()
        tvStatus.text = getString(R.string.durum_tara)
        btnOk.isEnabled = false
    }

    private fun clearResult() {
        overlay.markers = emptyList()
        overlay.ringCounts = null
        overlay.ringOk = null
        overlay.invalidate()
        tvResult.visibility = View.GONE
        btnOk.text = getString(R.string.tamam)
    }

    // ---------------------------------------------------------------- değerlendirme

    private fun onOk() {
        val e = element
        val c = center
        if (mode == Mode.SCANNING || e == null || c == null) {
            Toast.makeText(this, R.string.once_sembol, Toast.LENGTH_SHORT).show()
            return
        }
        if (checking) return
        val bmp = previewView.bitmap
        if (bmp == null) {
            tvStatus.text = getString(R.string.goruntu_yok)
            return
        }
        checking = true
        btnOk.isEnabled = false
        tvStatus.text = getString(R.string.sayiliyor)
        val vw = previewView.width
        val vh = previewView.height
        val s = overlay.spacing
        worker.execute {
            val det = try {
                CapDetector.detect(bmp, vw, vh, c.x, c.y, s)
            } catch (t: Throwable) {
                null
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                checking = false
                btnOk.isEnabled = true
                if (det == null) {
                    tvStatus.text = getString(R.string.sayim_hatasi)
                } else {
                    showResult(e, det)
                }
            }
        }
    }

    private fun showResult(e: ElementInfo, det: CapDetector.Detection) {
        val fb = FeedbackMaker.evaluate(e, det.count)
        if (!fb.empty) {
            attempts++
            if (fb.correct) corrects++
            updateStats()
        }
        overlay.markers = det.markers
        overlay.ringCounts = if (fb.empty) null else det.count.perShell
        overlay.ringOk = if (fb.empty) null else fb.shellOk
        overlay.invalidate()

        tvResult.text = fb.text
        tvResult.setBackgroundColor(
            when {
                fb.empty -> Color.argb(230, 90, 90, 90)
                fb.correct -> Color.argb(235, 30, 140, 70)
                else -> Color.argb(235, 170, 50, 40)
            }
        )
        tvResult.visibility = View.VISIBLE
        mode = Mode.RESULT
        btnOk.text = getString(R.string.tekrar_olc)
        tvStatus.text = if (fb.correct) getString(R.string.durum_dogru) else getString(R.string.durum_tekrar)
        speak(fb.speech)
    }

    private fun updateStats() {
        tvStats.text = getString(R.string.istatistik, attempts, corrects)
    }

    // ---------------------------------------------------------------- yardımcılar

    private fun minDim(): Float {
        val w = previewView.width
        val h = previewView.height
        return if (w > 0 && h > 0) min(w, h).toFloat() else resources.displayMetrics.widthPixels.toFloat()
    }

    /** Kaydırıcı 0..100 → halka aralığı = ekranın kısa kenarının %6..%16'sı */
    private fun spacingFromProgress(p: Int): Float = minDim() * (0.06f + 0.10f * p / 100f)

    private fun setSpacing(px: Float) {
        val p = (((px / minDim()) - 0.06f) / 0.10f * 100f).roundToInt().coerceIn(0, 100)
        seekSize.progress = p
        overlay.spacing = spacingFromProgress(p)
        overlay.invalidate()
    }

    private fun speak(s: String) {
        if (ttsReady) tts?.speak(s, TextToSpeech.QUEUE_FLUSH, null, "geribildirim")
    }

    private fun showHelp() {
        AlertDialog.Builder(this)
            .setTitle(R.string.yardim_baslik)
            .setMessage(R.string.yardim_metni)
            .setPositiveButton(R.string.anladim, null)
            .show()
    }
}
