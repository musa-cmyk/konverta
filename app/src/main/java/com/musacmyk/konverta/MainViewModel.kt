package com.musacmyk.konverta

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.musacmyk.konverta.convert.Clip
import com.musacmyk.konverta.convert.Converters
import com.musacmyk.konverta.convert.ImageConvert
import com.musacmyk.konverta.convert.Outcome
import com.musacmyk.konverta.scan.ScanModel
import com.musacmyk.konverta.scan.ScanOutput
import com.musacmyk.konverta.standar.PrefsStore
import com.musacmyk.konverta.model.Action
import com.musacmyk.konverta.model.Kind
import com.musacmyk.konverta.model.InputFile
import com.musacmyk.konverta.model.ResultItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class UiState(
    val files: List<InputFile> = emptyList(),
    val actions: List<Action> = emptyList(),
    val working: Boolean = false,
    val progress: Float = 0f,
    val status: String = "",
    val running: Action? = null,
    val results: List<ResultItem> = emptyList(),
    val errors: List<String> = emptyList(),
    val notice: String? = null,
    /** "Potong": only for a single video/audio file with a known length. */
    val trimOn: Boolean = false,
    val trimStartMs: Long = 0L,
    val trimEndMs: Long = 0L,
) {
    val trimmable: Boolean
        get() = files.size == 1 && files[0].durationMs >= 1000L &&
            (files[0].kind == com.musacmyk.konverta.model.Kind.VIDEO || files[0].kind == com.musacmyk.konverta.model.Kind.AUDIO)
}

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()
    private var job: Job? = null

    /** The open "Atur scan" screen, or null. */
    var scan by mutableStateOf<ScanModel<InputFile>?>(null)
        private set

    /** Kept after saving or closing, so opening Scan again for the same photos keeps the corners. */
    private var lastScan: ScanModel<InputFile>? = null

    var cameraOpen by mutableStateOf(false)
        private set
    val cameraShots = mutableStateListOf<Uri>()
    private val prefs = PrefsStore(app.getSharedPreferences("scan", Context.MODE_PRIVATE))
    var autoShutter by mutableStateOf(prefs.getString("camera.auto") != "0")
        private set

    fun openCamera() {
        if (_state.value.working) return
        cameraShots.clear()
        cameraOpen = true
    }

    fun closeCamera() {
        cameraOpen = false
        cameraShots.clear()
    }

    fun useAutoShutter(on: Boolean) {
        autoShutter = on
        prefs.putString("camera.auto", if (on) "1" else "0")
    }

    /** Photos from Konverta's camera: added to the pictures already chosen, then straight to "Atur scan". */
    fun addPhotos(uris: List<Uri>) {
        closeCamera()
        if (uris.isEmpty() || _state.value.working) return
        viewModelScope.launch {
            val new = withContext(Dispatchers.IO) { uris.map { Converters.describe(getApplication<Application>(), it) } }
            val old = _state.value.files.takeIf { l -> l.isNotEmpty() && l.all { it.kind == Kind.IMAGE } }.orEmpty()
            val files = old + new
            _state.update { UiState(files = files, actions = Action.forFiles(files), results = it.results) }
            val open = (scan ?: lastScan)?.takeIf { old.isNotEmpty() }
            if (open != null) {
                open.addPages(new)
                scan = open
            } else {
                scan = newScan(files)
                if (old.isNotEmpty()) scan?.index = old.size
            }
            lastScan = scan
        }
    }

    private fun newScan(files: List<InputFile>): ScanModel<InputFile> {
        val app = getApplication<Application>()
        return ScanModel(
            files, prefs,
            load = { f, side -> ImageConvert.picture(app, f.uri, side) },
            readability = { ImageConvert.readability(app, it) },
            toBitmap = { ImageConvert.bitmap(it).asImageBitmap() },
        )
    }

    fun closeScan() {
        scan = null
    }

    fun saveScan(output: ScanOutput) {
        val model = scan ?: return
        scan = null
        val files = model.pages.map { it.source }
        val plans = model.pages.map { it.plan() }
        work(Action.SCAN) { progress ->
            Converters.scan(getApplication<Application>(), files, plans, model.options, output == ScanOutput.PDF, progress)
        }
    }

    fun setInputs(uris: List<Uri>) {
        if (uris.isEmpty() || _state.value.working) return
        scan = null
        lastScan = null
        viewModelScope.launch {
            val files = withContext(Dispatchers.IO) { uris.distinct().map { Converters.describe(getApplication<Application>(), it) } }
            val actions = Action.forFiles(files)
            val notice = when {
                actions.isNotEmpty() -> null
                files.size > 1 -> "Pilih file yang sejenis (semua video, semua gambar, dst.)"
                else -> "Format \"${files.first().name}\" belum didukung"
            }
            val duration = files.singleOrNull()?.durationMs ?: 0L
            _state.update {
                it.copy(
                    files = files, actions = actions, notice = notice, results = emptyList(), errors = emptyList(),
                    progress = 0f, status = "", trimOn = false, trimStartMs = 0L, trimEndMs = duration,
                )
            }
        }
    }

    fun clearInputs() {
        if (_state.value.working) return
        lastScan = null
        _state.update { UiState(results = it.results) }
    }

    fun setTrimOn(on: Boolean) {
        if (!_state.value.working) _state.update { it.copy(trimOn = on) }
    }

    fun setTrim(startMs: Long, endMs: Long) {
        if (!_state.value.working) _state.update { it.copy(trimStartMs = startMs, trimEndMs = endMs) }
    }

    fun convert(action: Action) {
        val current = _state.value
        if (current.working || current.files.isEmpty()) return
        if (action == Action.SCAN) {
            scan = lastScan ?: newScan(current.files)
            lastScan = scan
            return
        }
        work(action) { progress ->
            val clip = if (current.trimmable && current.trimOn && current.trimEndMs - current.trimStartMs >= 500L) {
                val full = current.files[0].durationMs
                Clip(current.trimStartMs, if (current.trimEndMs >= full) null else current.trimEndMs)
            } else null
            Converters.run(getApplication<Application>(), action, current.files, clip, progress)
        }
    }

    /** Runs one job with progress, results and cancel. */
    private fun work(action: Action, block: suspend ((Float, String) -> Unit) -> Outcome) {
        _state.update { it.copy(working = true, running = action, progress = 0f, status = "Menyiapkan…", errors = emptyList(), notice = null) }
        job = viewModelScope.launch {
            try {
                val outcome = block { fraction, label -> _state.update { it.copy(progress = fraction, status = label) } }
                _state.update {
                    it.copy(
                        working = false, running = null, progress = 1f, status = "",
                        results = outcome.results + it.results,
                        errors = outcome.errors,
                    )
                }
            } catch (e: CancellationException) {
                _state.update { it.copy(working = false, running = null, progress = 0f, status = "", notice = "Dibatalkan") }
                throw e
            }
        }
    }

    fun cancel() {
        job?.cancel()
    }
}
