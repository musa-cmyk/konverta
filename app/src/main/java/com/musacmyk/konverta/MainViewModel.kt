package com.musacmyk.konverta

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.musacmyk.konverta.convert.Clip
import com.musacmyk.konverta.convert.Converters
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

    fun setInputs(uris: List<Uri>) {
        if (uris.isEmpty() || _state.value.working) return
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

    /** Adds pictures (e.g. a new camera shot) after the selected pictures; anything else is replaced. */
    fun addInputs(uris: List<Uri>) {
        val current = _state.value.files
        val keep = if (current.isNotEmpty() && current.all { it.kind == Kind.IMAGE }) current.map { it.uri } else emptyList()
        setInputs(keep + uris)
    }

    fun clearInputs() {
        if (_state.value.working) return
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
        _state.update { it.copy(working = true, running = action, progress = 0f, status = "Menyiapkan…", errors = emptyList(), notice = null) }
        job = viewModelScope.launch {
            try {
                val clip = if (current.trimmable && current.trimOn && current.trimEndMs - current.trimStartMs >= 500L) {
                    val full = current.files[0].durationMs
                    Clip(current.trimStartMs, if (current.trimEndMs >= full) null else current.trimEndMs)
                } else null
                val outcome = Converters.run(getApplication<Application>(), action, current.files, clip) { fraction, label ->
                    _state.update { it.copy(progress = fraction, status = label) }
                }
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
