package com.rebelyell.service

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface DictationPhase {
    data object Idle : DictationPhase
    data object Connecting : DictationPhase
    data object Recording : DictationPhase
    data object Finalizing : DictationPhase
    data class Error(val message: String) : DictationPhase
}

/**
 * In-process bridge between the recording service, the accessibility bubble,
 * and the main activity. All members are safe to touch from any thread.
 */
object DictationBus {
    private val _phase = MutableStateFlow<DictationPhase>(DictationPhase.Idle)
    val phase = _phase.asStateFlow()

    private val _partial = MutableStateFlow("")
    val partial = _partial.asStateFlow()

    private val _completed = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val completed = _completed.asSharedFlow()

    fun setPhase(value: DictationPhase) {
        _phase.value = value
        if (value is DictationPhase.Idle || value is DictationPhase.Error) {
            _partial.value = ""
        }
    }

    fun setPartial(value: String) {
        _partial.value = value
    }

    fun complete(text: String) {
        if (text.isNotBlank()) {
            _completed.tryEmit(text.trim())
        }
        _phase.value = DictationPhase.Idle
        _partial.value = ""
    }

    fun fail(message: String) {
        _phase.value = DictationPhase.Error(message)
        _partial.value = ""
    }

    fun reset() {
        _phase.value = DictationPhase.Idle
        _partial.value = ""
    }
}
