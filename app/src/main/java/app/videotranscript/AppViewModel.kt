package app.videotranscript

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.IOException
import java.util.UUID

sealed interface UiState {
    data object Idle : UiState
    data object Loading : UiState
    data class Done(val result: TranscriptResult) : UiState
    data class Error(val message: String) : UiState
}

enum class Screen { Home, Manage }

class AppViewModel(app: Application) : AndroidViewModel(app) {

    private val store = PrefixStore(app)
    private var job: Job? = null

    var prefixes by mutableStateOf(store.load())
        private set

    var defaultId by mutableStateOf(store.defaultId())
        private set

    /** The prefix used by the Copy button. Null means "no prefix". */
    var selectedId by mutableStateOf(store.defaultId())

    /** The app chosen for "Open in AI"; remembered between launches. */
    var aiId by mutableStateOf(store.aiId())
        private set

    fun selectAi(id: String) {
        aiId = id
        store.setAiId(id)
    }

    var link by mutableStateOf("")
    var state by mutableStateOf<UiState>(UiState.Idle)
        private set
    var screen by mutableStateOf(Screen.Home)

    val selectedPrefix: Prefix?
        get() = prefixes.firstOrNull { it.id == selectedId }

    fun fetch() {
        val input = link.trim()
        if (input.isEmpty()) return
        job?.cancel()
        selectedId = defaultId
        state = UiState.Loading
        job = viewModelScope.launch {
            state = try {
                UiState.Done(TranscriptFetcher.fetch(input))
            } catch (e: CancellationException) {
                throw e
            } catch (e: TranscriptException) {
                UiState.Error(e.message ?: "Could not get the transcript.")
            } catch (e: IOException) {
                UiState.Error("Network error. Check your connection and try again.")
            } catch (e: Exception) {
                UiState.Error("Unexpected error: ${e.message}")
            }
        }
    }

    fun startFromShared(text: String) {
        link = TranscriptFetcher.extractUrl(text) ?: text.trim()
        screen = Screen.Home
        fetch()
    }

    fun textToCopy(): String? {
        val done = state as? UiState.Done ?: return null
        val prefix = selectedPrefix?.text?.trimEnd()
        return if (prefix.isNullOrEmpty()) done.result.text else prefix + "\n\n" + done.result.text
    }

    fun savePrefix(id: String?, name: String, text: String) {
        val cleanName = name.trim()
        val cleanText = text.trim()
        prefixes = if (id == null) {
            prefixes + Prefix(UUID.randomUUID().toString(), cleanName, cleanText)
        } else {
            prefixes.map { if (it.id == id) it.copy(name = cleanName, text = cleanText) else it }
        }
        store.save(prefixes)
    }

    fun deletePrefix(id: String) {
        prefixes = prefixes.filterNot { it.id == id }
        store.save(prefixes)
        if (defaultId == id) setDefault(null)
        if (selectedId == id) selectedId = defaultId
    }

    /** Marks a prefix as the default; passing the current default clears it. */
    fun toggleDefault(id: String) {
        setDefault(if (defaultId == id) null else id)
    }

    private fun setDefault(id: String?) {
        defaultId = id
        store.setDefaultId(id)
    }
}
