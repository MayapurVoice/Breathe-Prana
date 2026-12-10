package app.breatheprana

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class BreathPhase(val label: String) {
    READY("Ready"),
    INHALE("Inhale"),
    HOLD_IN("Hold"),
    EXHALE("Exhale"),
    HOLD_OUT("Hold")
}

data class BreathPattern(
    val name: String,
    val inhaleSec: Int,
    val holdInSec: Int,
    val exhaleSec: Int,
    val holdOutSec: Int = 0
)

data class BreathUiState(
    val isRunning: Boolean = false,
    val phase: BreathPhase = BreathPhase.READY,
    val phaseProgress: Float = 0f,
    val secondsRemaining: Int = 0,
    val cycleCount: Int = 0,
    val breathEnvelope: Float = 0f
)

class BreathEngine(
    private val scope: CoroutineScope,
    private val onPhaseTransition: (BreathPhase) -> Unit,
    private val onEnvelopeChanged: (Float) -> Unit
) {
    private val _uiState = MutableStateFlow(BreathUiState())
    val uiState: StateFlow<BreathUiState> = _uiState.asStateFlow()

    private var timerJob: Job? = null

    fun start(pattern: BreathPattern) {
        stop()
        timerJob = scope.launch {
            var cycles = 0
            while (isActive) {
                // 1. INHALE: Volume rises 0 -> 1
                if (pattern.inhaleSec > 0) {
                    runPhase(BreathPhase.INHALE, pattern.inhaleSec, cycles) { progress ->
                        progress.coerceIn(0f, 1f)
                    }
                }
                // 2. HOLD IN: Volume stays constant at 1
                if (pattern.holdInSec > 0) {
                    runPhase(BreathPhase.HOLD_IN, pattern.holdInSec, cycles) {
                        1f
                    }
                }
                // 3. EXHALE: Volume reduces 1 -> 0 at same pace
                if (pattern.exhaleSec > 0) {
                    runPhase(BreathPhase.EXHALE, pattern.exhaleSec, cycles) { progress ->
                        (1f - progress).coerceIn(0f, 1f)
                    }
                }
                // 4. HOLD OUT (if configured): Gentle silence before next cycle
                if (pattern.holdOutSec > 0) {
                    runPhase(BreathPhase.HOLD_OUT, pattern.holdOutSec, cycles) {
                        0f
                    }
                }
                cycles++
            }
        }
    }

    private suspend fun runPhase(
        phase: BreathPhase,
        durationSec: Int,
        cycles: Int,
        envelopeCurve: (Float) -> Float
    ) {
        onPhaseTransition(phase)
        val totalMs = durationSec * 1000L
        val tickMs = 30L
        var elapsedMs = 0L

        while (elapsedMs <= totalMs) {
            val progress = (elapsedMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
            val envelope = envelopeCurve(progress)
            val remainingSec = ((totalMs - elapsedMs + 999L) / 1000L).toInt().coerceAtLeast(1)

            onEnvelopeChanged(envelope)
            _uiState.value = BreathUiState(
                isRunning = true,
                phase = phase,
                phaseProgress = progress,
                secondsRemaining = remainingSec,
                cycleCount = cycles,
                breathEnvelope = envelope
            )

            delay(tickMs)
            elapsedMs += tickMs
        }
    }

    fun stop() {
        timerJob?.cancel()
        timerJob = null
        onEnvelopeChanged(0f)
        _uiState.value = BreathUiState(
            isRunning = false,
            phase = BreathPhase.READY,
            phaseProgress = 0f,
            secondsRemaining = 0,
            cycleCount = 0,
            breathEnvelope = 0f
        )
    }
}
