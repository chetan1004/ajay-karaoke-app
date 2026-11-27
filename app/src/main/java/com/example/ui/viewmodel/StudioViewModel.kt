package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.KaraokeApp
import com.example.audio.AudioRouteState
import com.example.data.model.LyricLine
import com.example.data.model.LyricsSourceType
import com.example.data.model.RecordingEntity
import com.example.data.model.SongEntity
import com.example.data.remote.LrcLibEntry
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class StudioViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as KaraokeApp
    val repository = app.repository
    val routeMonitor = app.routeMonitor
    val lrcLibClient = app.lrcLibClient
    val exportEngine = app.exportEngine

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    val songs: StateFlow<List<SongEntity>> = _searchQuery
        .flatMapLatest { q -> repository.observeSongs(q) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recordings: StateFlow<List<RecordingEntity>> = repository.observeRecordings()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val audioRouteState: StateFlow<AudioRouteState> = routeMonitor.routeState

    private val _defaultOffsetMs = MutableStateFlow(repository.getDefaultLatencyOffsetMs())
    val defaultOffsetMs: StateFlow<Int> = _defaultOffsetMs.asStateFlow()

    private val _customEndpointUrl = MutableStateFlow(repository.getCustomSeparationEndpoint())
    val customEndpointUrl: StateFlow<String> = _customEndpointUrl.asStateFlow()

    private val _storageBytes = MutableStateFlow(0L)
    val storageBytes: StateFlow<Long> = _storageBytes.asStateFlow()

    private val _lrcSearchCandidates = MutableStateFlow<List<LrcLibEntry>>(emptyList())
    val lrcSearchCandidates: StateFlow<List<LrcLibEntry>> = _lrcSearchCandidates.asStateFlow()

    private val _lrcSearchLoading = MutableStateFlow(false)
    val lrcSearchLoading: StateFlow<Boolean> = _lrcSearchLoading.asStateFlow()

    private val _lrcSearchError = MutableStateFlow<String?>(null)
    val lrcSearchError: StateFlow<String?> = _lrcSearchError.asStateFlow()

    init {
        routeMonitor.startMonitoring()
        refreshStorageUsage()
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun selectInputDevice(deviceId: Int) {
        routeMonitor.selectInputDevice(deviceId)
    }

    fun refreshAudioRoutes() {
        routeMonitor.refreshRoutes()
    }

    fun setDefaultLatencyOffset(offsetMs: Int) {
        repository.setDefaultLatencyOffsetMs(offsetMs)
        _defaultOffsetMs.value = repository.getDefaultLatencyOffsetMs()
    }

    fun setCustomSeparationEndpoint(url: String) {
        repository.setCustomSeparationEndpoint(url)
        _customEndpointUrl.value = repository.getCustomSeparationEndpoint()
    }

    fun deleteSong(song: SongEntity) {
        viewModelScope.launch {
            repository.deleteSongAndFiles(song)
            refreshStorageUsage()
        }
    }

    fun deleteRecording(recording: RecordingEntity) {
        viewModelScope.launch {
            repository.deleteRecordingAndFiles(recording)
            refreshStorageUsage()
        }
    }

    fun saveSongLyrics(songId: String, lines: List<LyricLine>, source: LyricsSourceType) {
        viewModelScope.launch {
            repository.updateSongLyrics(songId, lines, source.name)
        }
    }

    fun searchLrcLibCandidates(query: String) {
        viewModelScope.launch {
            _lrcSearchLoading.value = true
            _lrcSearchError.value = null
            val res = lrcLibClient.searchCandidates(query)
            res.onSuccess { list ->
                _lrcSearchCandidates.value = list
                if (list.isEmpty()) {
                    _lrcSearchError.value = "No matches found on LRCLIB for \"$query\"."
                }
            }.onFailure { err ->
                _lrcSearchError.value = err.localizedMessage ?: "Unable to reach LRCLIB."
            }
            _lrcSearchLoading.value = false
        }
    }

    fun clearLrcSearch() {
        _lrcSearchCandidates.value = emptyList()
        _lrcSearchError.value = null
    }

    fun refreshStorageUsage() {
        viewModelScope.launch {
            _storageBytes.value = repository.computeStorageUsageBytes()
        }
    }

    override fun onCleared() {
        routeMonitor.stopMonitoring()
        super.onCleared()
    }
}
