package com.cinnamon.printer

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import kotlinx.coroutines.*
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

class MainActivity : AppCompatActivity() {

    companion object {
        private const val PRINT_WIDTH = 384
        private const val PRINT_MAX_HEIGHT = 768
        private const val API = "https://cinnamon.umbraco.com/api/print/"
    }

    private var bitmap: Bitmap? = null
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    private val pickImage = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let { load(it) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        findViewById<Button>(R.id.btn_pick).setOnClickListener { pickImage.launch("image/*") }
        findViewById<Button>(R.id.btn_print).apply {
            isEnabled = false
            setOnClickListener { print() }
        }
    }

    private fun load(uri: Uri) {
        val src = BitmapFactory.decodeStream(contentResolver.openInputStream(uri)) ?: return
        val scale = PRINT_WIDTH.toFloat() / src.width
        val h = (src.height * scale).toInt().coerceAtMost(PRINT_MAX_HEIGHT)
        val scaled = Bitmap.createScaledBitmap(src, PRINT_WIDTH, h, true)
        bitmap = scaled
        findViewById<ImageView>(R.id.iv_preview).setImageBitmap(scaled)
        findViewById<TextView>(R.id.tv_dims).text = "${scaled.width} × ${scaled.height} px  (printer size)"
        findViewById<Button>(R.id.btn_print).isEnabled = true
        status("")
    }

    private fun print() {
        val slug = findViewById<EditText>(R.id.et_slug).text.toString().trim()
        val bmp = bitmap
        if (slug.isEmpty()) { status("Enter a printer name first"); return }
        if (bmp == null) { status("Pick an image first"); return }

        setUi(false)
        status("Sending to $slug…")

        scope.launch {
            val result = withContext(Dispatchers.IO) {
                try {
                    val baos = ByteArrayOutputStream()
                    bmp.compress(Bitmap.CompressFormat.PNG, 100, baos)
                    val bytes = baos.toByteArray()

                    val conn = URL("$API$slug").openConnection() as HttpURLConnection
                    conn.requestMethod = "POST"
                    conn.setRequestProperty("Content-Type", "image/png")
                    conn.doOutput = true
                    conn.connectTimeout = 15_000
                    conn.readTimeout = 15_000
                    conn.outputStream.use { it.write(bytes) }

                    val code = conn.responseCode
                    val body = runCatching { conn.inputStream.bufferedReader().readText() }
                        .getOrElse { conn.errorStream?.bufferedReader()?.readText() ?: "" }
                    conn.disconnect()

                    if (code == 200) "Sent! $body" else "Error $code: $body"
                } catch (e: Exception) {
                    "Failed: ${e.message}"
                }
            }
            status(result)
            setUi(true)
        }
    }

    private fun setUi(enabled: Boolean) {
        findViewById<Button>(R.id.btn_pick).isEnabled = enabled
        findViewById<Button>(R.id.btn_print).isEnabled = enabled && bitmap != null
        findViewById<ProgressBar>(R.id.progress).visibility = if (enabled) View.GONE else View.VISIBLE
    }

    private fun status(msg: String) {
        findViewById<TextView>(R.id.tv_status).text = msg
    }

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
    }
}
