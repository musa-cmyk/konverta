package com.musacmyk.konverta

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.musacmyk.konverta.convert.Converters
import com.musacmyk.konverta.model.Action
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
)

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
            _state.update { it.copy(files = files, actions = actions, notice = notice, results = emptyList(), errors = emptyList(), progress = 0f, status = "") }
        }
    }

    fun clearInputs() {
        if (_state.value.working) return
        _state.update { UiState(results = it.results) }
    }

    fun convert(action: Action) {
        val current = _state.value
        if (current.working || current.files.isEmpty()) return
        _state.update { it.copy(working = true, running = action, progress = 0f, status = "Menyiapkan…", errors = emptyList(), notice = null) }
        job = viewModelScope.launch {
            try {
                val outcome = Converters.run(getApplication<Application>(), action, current.files) { fraction, label ->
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
