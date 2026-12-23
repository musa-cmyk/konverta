package com.musacmyk.konverta

import android.Manifest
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
import com.musacmyk.konverta.splash.WithSplash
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handleIntent(intent)

        // Android 8–9 need this to save into the shared Download folder.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
        ) {
            askStorage.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }

        setContent {
            KonvertaTheme {
                // Only when opened from its icon: someone sharing a file into Konverta wants to get on with it.
                WithSplash(play = savedInstanceState == null && intent?.action == Intent.ACTION_MAIN) { opening ->
                    KonvertaApp(
                        vm = vm,
                        standar = standar,
                        onPickFiles = {
                            pickFiles.launch(arrayOf("video/*", "audio/*", "image/*", "application/pdf", "text/*", Kinds.DOCX_MIME))
                        },
                        onCamera = vm::openCamera,
                        popups = !opening,
                    )
                }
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
