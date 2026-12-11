package id.touring.ridermesh.safety

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import id.touring.ridermesh.model.SosStateType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.sqrt

data class CrashCountdownUiState(
    val isCountingDown: Boolean = false,
    val remainingSeconds: Int = 15,
    val peakGForce: Float = 0f,
    val preImpactSpeedKmh: Int = 0
)

/**
 * Pure unit-testable Crash / Fall SOS state machine:
 * Prevents parking-lot false positives by requiring recent riding speed >= 22 km/h,
 * severe impact >= 3.8 G + rotation >= 3.2 rad/s, followed by a 5s stillness window <= 5 km/h.
 */
class CrashDetectorStateMachine(
    private val minPreImpactSpeedKmh: Float = 22.0f,
    private val impactThresholdG: Float = 3.8f,
    private val gyroThresholdRadS: Float = 3.2f,
    private val settleWindowMs: Long = 5_000L,
    private val countdownDurationSec: Int = 15
) {
    enum class Phase {
        MONITORING,
        VERIFYING_STILLNESS,
        COUNTDOWN,
        SOS_SENT
    }

    var phase: Phase = Phase.MONITORING
        private set
    var peakImpactG: Float = 0f
        private set
    var capturedPreSpeedKmh: Int = 0
        private set
    var countdownSecondsRemaining: Int = countdownDurationSec
        private set

    private val recentSpeeds = ArrayDeque<Pair<Long, Float>>()
    private var impactAtMs: Long = 0L
    private var impactGyroPeakRadS: Float = 0f
    private var latestSpeedKmh: Float = 0f
    private var countdownLastStepMs: Long = 0L

    fun onSpeedSample(speedKmh: Float, nowMs: Long) {
        latestSpeedKmh = speedKmh
        recentSpeeds.addLast(nowMs to speedKmh)
        while (recentSpeeds.isNotEmpty() && nowMs - recentSpeeds.first().first > 12_000L) {
            recentSpeeds.removeFirst()
        }
    }

    fun onImuSample(accelG: Float, gyroRadS: Float, nowMs: Long) {
        if (phase != Phase.MONITORING && phase != Phase.VERIFYING_STILLNESS) return

        val recentMaxSpeed = recentSpeeds.maxOfOrNull { it.second } ?: latestSpeedKmh
        if (phase == Phase.MONITORING) {
            if (recentMaxSpeed >= minPreImpactSpeedKmh && accelG >= impactThresholdG) {
                phase = Phase.VERIFYING_STILLNESS
                impactAtMs = nowMs
                peakImpactG = accelG
                impactGyroPeakRadS = gyroRadS
                capturedPreSpeedKmh = recentMaxSpeed.toInt()
            }
        } else if (phase == Phase.VERIFYING_STILLNESS) {
            if (accelG > peakImpactG) peakImpactG = accelG
            if (gyroRadS > impactGyroPeakRadS) impactGyroPeakRadS = gyroRadS
        }
    }

    /**
     * Evaluates transitions on periodic ticks (e.g. every 1000ms).
     * Returns newly triggered [SosStateType] if countdown expires to SOS_SENT.
     */
    fun tick(nowMs: Long): SosStateType? {
        when (phase) {
            Phase.VERIFYING_STILLNESS -> {
                if (nowMs - impactAtMs >= settleWindowMs) {
                    if (latestSpeedKmh <= 5.0f && impactGyroPeakRadS >= gyroThresholdRadS) {
                        phase = Phase.COUNTDOWN
                        countdownSecondsRemaining = countdownDurationSec
                        countdownLastStepMs = nowMs
                    } else {
                        // Rider kept riding after bump/pothole -> false positive rejected!
                        resetToMonitoring()
                    }
                }
            }

            Phase.COUNTDOWN -> {
                if (nowMs - countdownLastStepMs >= 1_000L) {
                    val elapsedSec = ((nowMs - countdownLastStepMs) / 1_000L).toInt().coerceAtLeast(1)
                    countdownSecondsRemaining = (countdownSecondsRemaining - elapsedSec).coerceAtLeast(0)
                    countdownLastStepMs = nowMs
                    if (countdownSecondsRemaining == 0) {
                        phase = Phase.SOS_SENT
                        return SosStateType.AUTO_CRASH
                    }
                }
            }

            else -> Unit
        }
        return null
    }

    fun cancelCountdownOrReset(): Boolean {
        val wasActive = (phase == Phase.COUNTDOWN || phase == Phase.SOS_SENT)
        resetToMonitoring()
        return wasActive
    }

    fun triggerManualSos(): SosStateType {
        phase = Phase.SOS_SENT
        if (peakImpactG < 1f) peakImpactG = 1f
        return SosStateType.MANUAL_SOS
    }

    private fun resetToMonitoring() {
        phase = Phase.MONITORING
        peakImpactG = 0f
        impactGyroPeakRadS = 0f
        capturedPreSpeedKmh = 0
        countdownSecondsRemaining = countdownDurationSec
    }
}

class CrashDetectionMonitor(
    context: Context,
    private val onSosTriggered: (state: SosStateType, peakG: Float, preSpeedKmh: Int) -> Unit,
    private val onCountdownStarted: () -> Unit
) : SensorEventListener {

    private val sensorManager =
        context.applicationContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val stateMachine = CrashDetectorStateMachine()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _countdownUi = MutableStateFlow(CrashCountdownUiState())
    val countdownUi: StateFlow<CrashCountdownUiState> = _countdownUi.asStateFlow()

    @Volatile
    var isEnabled: Boolean = true

    @Volatile
    private var latestGyroMagRadS: Float = 0f
    private var tickerJob: Job? = null
    private var isStarted = false
    private var wasCountingDown = false

    fun start() {
        if (isStarted) return
        isStarted = true
        val sm = sensorManager
        sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let {
            sm.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
        }
        sm?.getDefaultSensor(Sensor.TYPE_GYROSCOPE)?.let {
            sm.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
        }

        tickerJob = scope.launch {
            while (isActive) {
                delay(1_000L)
                if (!isEnabled) continue
                val triggered = synchronized(stateMachine) {
                    val res = stateMachine.tick(System.currentTimeMillis())
                    val isCd = stateMachine.phase == CrashDetectorStateMachine.Phase.COUNTDOWN
                    if (isCd && !wasCountingDown) {
                        onCountdownStarted()
                    }
                    wasCountingDown = isCd
                    _countdownUi.value = CrashCountdownUiState(
                        isCountingDown = isCd,
                        remainingSeconds = stateMachine.countdownSecondsRemaining,
                        peakGForce = stateMachine.peakImpactG,
                        preImpactSpeedKmh = stateMachine.capturedPreSpeedKmh
                    )
                    res
                }
                if (triggered != null) {
                    onSosTriggered(triggered, stateMachine.peakImpactG, stateMachine.capturedPreSpeedKmh)
                }
            }
        }
    }

    fun onGpsSpeedUpdated(speedKmh: Float) {
        if (!isEnabled) return
        synchronized(stateMachine) {
            stateMachine.onSpeedSample(speedKmh, System.currentTimeMillis())
        }
    }

    fun cancelCountdown(): Boolean {
        val wasSentOrCd = synchronized(stateMachine) {
            wasCountingDown = false
            val res = stateMachine.cancelCountdownOrReset()
            _countdownUi.value = CrashCountdownUiState()
            res
        }
        return wasSentOrCd
    }

    fun triggerManualSos() {
        val (peakG, preSpd) = synchronized(stateMachine) {
            wasCountingDown = false
            stateMachine.triggerManualSos()
            _countdownUi.value = CrashCountdownUiState()
            stateMachine.peakImpactG to stateMachine.capturedPreSpeedKmh
        }
        onSosTriggered(SosStateType.MANUAL_SOS, peakG, preSpd)
    }

    fun stop() {
        isStarted = false
        tickerJob?.cancel()
        tickerJob = null
        try {
            sensorManager?.unregisterListener(this)
        } catch (_: Exception) {
        }
        synchronized(stateMachine) {
            stateMachine.cancelCountdownOrReset()
            wasCountingDown = false
        }
        _countdownUi.value = CrashCountdownUiState()
    }

    fun destroy() {
        stop()
        scope.cancel()
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (!isEnabled || event == null) return
        when (event.sensor.type) {
            Sensor.TYPE_GYROSCOPE -> {
                val gx = event.values[0]
                val gy = event.values[1]
                val gz = event.values[2]
                latestGyroMagRadS = sqrt(gx * gx + gy * gy + gz * gz)
            }

            Sensor.TYPE_ACCELEROMETER -> {
                val ax = event.values[0]
                val ay = event.values[1]
                val az = event.values[2]
                val gForce = sqrt(ax * ax + ay * ay + az * az) / SensorManager.GRAVITY_EARTH
                synchronized(stateMachine) {
                    stateMachine.onImuSample(gForce, latestGyroMagRadS, System.currentTimeMillis())
                }
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}
