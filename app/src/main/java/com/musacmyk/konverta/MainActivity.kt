package com.musacmyk.konverta

import android.Manifest
import android.content.ActivityNotFoundException
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import com.musacmyk.konverta.model.Kinds
import com.musacmyk.konverta.standar.StandarViewModel
import com.musacmyk.konverta.ui.KonvertaApp
import com.musacmyk.konverta.ui.KonvertaTheme

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()
    private val standar: StandarViewModel by viewModels()

    private val pickFiles = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        vm.setInputs(uris)
    }

    private val askStorage = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    /** Where the camera app writes the current photo (kept across a restart while the camera is open). */
    private var pendingPhoto: Uri? = null

    private val takePhoto = registerForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val uri = pendingPhoto
        pendingPhoto = null
        if (ok && uri != null) vm.addInputs(listOf(uri))
    }

    /** Opens the phone's own camera app; no camera permission is needed for that. */
    private fun openCamera() {
        val dir = File(cacheDir, "camera").apply { mkdirs() }
        // Old shots are only needed while they are being converted.
        dir.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 24L * 3600 * 1000 }?.forEach { it.delete() }
        val stamp = SimpleDateFormat("yyyy-MM-dd HH.mm.ss", Locale.ROOT).format(Date())
        val file = File(dir, "Foto Konverta $stamp.jpg")
        val uri = FileProvider.getUriForFile(this, "$packageName.files", file)
        pendingPhoto = uri
        try {
            takePhoto.launch(uri)
        } catch (e: ActivityNotFoundException) {
            pendingPhoto = null
            Toast.makeText(this, "Aplikasi kamera tidak ditemukan", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        pendingPhoto?.let { outState.putString("pendingPhoto", it.toString()) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handleIntent(intent)
        pendingPhoto = savedInstanceState?.getString("pendingPhoto")?.let(Uri::parse)

        // Android 8–9 need this to save into the shared Download folder.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
        ) {
            askStorage.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }

        setContent {
            KonvertaTheme {
                KonvertaApp(
                    vm = vm,
                    standar = standar,
                    onPickFiles = {
                        pickFiles.launch(arrayOf("video/*", "audio/*", "image/*", "application/pdf", "text/*", Kinds.DOCX_MIME))
                    },
                    onCamera = ::openCamera,
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        intent ?: return
        val uris: List<Uri> = when (intent.action) {
            Intent.ACTION_SEND ->
                listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
            Intent.ACTION_SEND_MULTIPLE ->
                IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
            Intent.ACTION_VIEW -> listOfNotNull(intent.data)
            else -> emptyList()
        }
        if (uris.isNotEmpty()) vm.setInputs(uris)
    }
}
