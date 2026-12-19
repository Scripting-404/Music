package com.scripting404.pulseeyemusic.audio

import com.scripting404.pulseeyemusic.model.PlayerSnapshot
import com.scripting404.pulseeyemusic.model.RepeatMode
import com.scripting404.pulseeyemusic.model.Track
import com.scripting404.pulseeyemusic.model.VisualizerStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

object PlayerStateHolder {
    private val _state = MutableStateFlow(
        PlayerSnapshot(usingRustEngine = RustDspEngine.isNativeLoaded)
    )
    val state: StateFlow<PlayerSnapshot> = _state.asStateFlow()

    fun setTracks(tracks: List<Track>, scanning: Boolean = false, status: String = "") {
        _state.update {
            it.copy(
                tracks = tracks,
                currentIndex = if (tracks.isNotEmpty() && it.currentIndex < 0) 0 else it.currentIndex.coerceAtMost(tracks.lastIndex),
                scanning = scanning,
                scanStatus = status
            )
        }
    }

    fun setScanStatus(scanning: Boolean, status: String) {
        _state.update { it.copy(scanning = scanning, scanStatus = status) }
    }

    fun updatePlayback(index: Int, isPlaying: Boolean, posMs: Long, durMs: Long) {
        _state.update {
            it.copy(
                currentIndex = index,
                isPlaying = isPlaying,
                positionMs = posMs,
                durationMs = durMs
            )
        }
    }

    fun updateSpectrum(bands: FloatArray, bassEnergy: Float, peakFreqHz: Int = 0, status: VisualizerStatus? = null) {
        _state.update {
            it.copy(
                bands = bands.copyOf(),
                bassEnergy = bassEnergy,
                peakFreqHz = peakFreqHz,
                usingRustEngine = RustDspEngine.isNativeLoaded,
                visualizerStatus = status ?: it.visualizerStatus
            )
        }
    }

    fun setVisualizerStatus(status: VisualizerStatus) {
        _state.update { if (it.visualizerStatus == status) it else it.copy(visualizerStatus = status) }
    }

    fun toggleShuffle() {
        _state.update { it.copy(shuffle = !it.shuffle) }
    }

    fun cycleRepeat() {
        _state.update {
            val next = when (it.repeatMode) {
                RepeatMode.OFF -> RepeatMode.ALL
                RepeatMode.ALL -> RepeatMode.ONE
                RepeatMode.ONE -> RepeatMode.OFF
            }
            it.copy(repeatMode = next)
        }
    }
}
