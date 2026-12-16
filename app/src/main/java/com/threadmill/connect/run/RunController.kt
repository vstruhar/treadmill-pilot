package com.threadmill.connect.run

import android.app.Application
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.threadmill.connect.ble.FtmsControl
import com.threadmill.connect.ble.LiveMetrics
import com.threadmill.connect.ble.RunLinkListener
import com.threadmill.connect.ble.SpeedRange
import com.threadmill.connect.ble.TreadmillLink
import com.threadmill.connect.data.AppRepository
import com.threadmill.connect.data.SettingsStore
import com.threadmill.connect.model.IntervalPlan
import com.threadmill.connect.model.RunOutcome
import com.threadmill.connect.model.Workout
import com.threadmill.connect.model.isValidInterval
import com.threadmill.connect.model.toPlan
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.ArrayDeque

class RunController(
    private val app: Application,
    private val repository: AppRepository,
    private val settings: SettingsStore,
    private val link: TreadmillLink,
    private val cues: CuePlayer,
) : RunLinkListener {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val handler = Handler(Looper.getMainLooper())
    private val serviceIntent = Intent(app, RunForegroundService::class.java)
    private val _ui = MutableStateFlow(RunUiState())
    val ui: StateFlow<RunUiState> = _ui.asStateFlow()

    private var workout: Workout? = null
    private var plans = emptyList<IntervalPlan>()
    private var engine: RunEngine? = null
    private var recorder: RunRecorder? = null
    private var targetAddress: String? = null
    private var phase = RunPhase.Idle
    private var message: String? = null
    private var voice = true
    private var boostVolume = false
    private var controlled = false
    private var saved = false
    private var savedRunId: String? = null
    private var serviceRunning = false
    private var startedAt = 0L
    private val runElapsedMs: Long get() = engine?.elapsedMs ?: 0L
    private var lastTick = 0L
    private var speedRange: SpeedRange? = null
    private var liveSpeed: Double? = null
    private var heartRate: Int? = null
    private val controlQueue: ArrayDeque<ByteArray> = ArrayDeque()
    private var inflight: Inflight? = null

    init {
        link.runListener = this
        scope.launch {
            settings.settings.collect { voice = it.voiceEnabled }
        }
    }

    fun start(workout: Workout) {
        if (_ui.value.active) return
        if (workout.intervals.isEmpty() || workout.intervals.any { !isValidInterval(it.durationSec, it.speedKmh) }) {
            message = "Check the intervals before starting this workout."
            phase = RunPhase.Idle
            publish()
            return
        }
        reset(workout)
        val preparingRecorder = recorder
        phase = RunPhase.Preparing
        publish()
        scope.launch {
            val remembered = settings.settings.first()
            if (phase != RunPhase.Preparing || recorder !== preparingRecorder) return@launch
            val address = remembered.treadmillAddress
            if (address.isNullOrBlank()) {
                message = "Choose your treadmill in Settings first."
                phase = RunPhase.Idle
                publish()
                return@launch
            }
            if (!link.state.value.hasControlPoint && link.isReady && link.connectedAddress == address) {
                message = "This treadmill does not accept speed commands."
                phase = RunPhase.Idle
                publish()
                return@launch
            }
            boostVolume = remembered.boostVolume
            targetAddress = address
            startService()
            if (link.isReady && link.connectedAddress == address) onReady() else link.connect(address, remembered.treadmillName)
        }
    }

    fun skip() {
        val engine = engine ?: return
        val before = engine.state
        if (!advanceTime()) return
        // A tick may already have crossed the boundary seen when Skip was tapped.
        val sameInterval = when (before) {
            is EngineState.Countdown -> engine.state is EngineState.Countdown
            is EngineState.Active -> before.index == currentIndex()
            else -> false
        }
        if (sameInterval) dispatch(engine.skip())
        afterEngineChange()
    }

    fun pause() {
        val engine = engine ?: return
        if (!advanceTime(interrupting = true)) return
        recorder?.pause(runElapsedMs)
        dispatch(engine.pause())
        syncPhase()
        stopTicking()
        publish()
    }

    fun resume() {
        val engine = engine ?: return
        dispatch(engine.resume())
        syncPhase()
        startTickingIfNeeded()
        publish()
    }

    fun stop() {
        if (phase == RunPhase.Idle || phase == RunPhase.Finished) return
        if (phase == RunPhase.Preparing) {
            phase = RunPhase.Idle
            targetAddress = null
            stopService()
            publish()
            return
        }
        val engine = engine ?: return
        if (!advanceTime(interrupting = true)) return
        dispatch(engine.stop())
        finish(RunOutcome.Stopped)
    }

    fun consumeSavedRun() {
        savedRunId = null
        _ui.value = _ui.value.copy(savedRunId = null)
    }

    fun onServiceDestroyed() {
        serviceRunning = false
        if (saved || phase == RunPhase.Idle || phase == RunPhase.Finished) return
        if (phase == RunPhase.Preparing) message = "The run stopped."
        stop()
    }

    override fun onReady() {
        if (targetAddress == null || link.connectedAddress != targetAddress) return
        speedRange = link.state.value.metrics.speedRange ?: speedRange
        if (!link.state.value.hasControlPoint) {
            failControl("This treadmill does not accept speed commands.")
            return
        }
        if (phase == RunPhase.Preparing || phase == RunPhase.Reconnecting) {
            val waiting = inflight?.opcode == FtmsControl.REQUEST_CONTROL ||
                controlQueue.any { it.firstOpcode() == FtmsControl.REQUEST_CONTROL }
            if (!waiting) enqueue(FtmsControl.requestControl())
        }
    }

    override fun onLinkEnded(failure: String?) {
        controlled = false
        inflight = null
        controlQueue.clear()
        handler.removeCallbacks(controlTimeout)
        when (phase) {
            RunPhase.Preparing -> {
                phase = RunPhase.Idle
                message = failure ?: "Could not connect to the treadmill."
                stopService()
                publish()
            }
            RunPhase.Countdown, RunPhase.Running, RunPhase.Paused -> {
                if (!advanceTime(interrupting = true)) return
                recorder?.pause(runElapsedMs)
                engine?.let { dispatch(it.linkLost()) }
                phase = RunPhase.Reconnecting
                message = failure ?: "Connection lost"
                stopTicking()
                publish()
                scheduleReconnect()
            }
            RunPhase.Reconnecting -> scheduleReconnect()
            else -> Unit
        }
    }

    override fun onControlResponse(response: FtmsControl.Response) {
        val current = inflight ?: return
        if (response.opcode != current.opcode) return
        current.response = response
        maybeAdvanceControl()
    }

    override fun onControlWriteFinished(success: Boolean) {
        val current = inflight ?: return
        if (!success) {
            inflight = null
            handler.removeCallbacks(controlTimeout)
            if (current.opcode == FtmsControl.REQUEST_CONTROL) {
                failControl("The treadmill did not accept control.")
            } else {
                message = "The treadmill did not accept the command."
                publish()
                pumpControl()
            }
            return
        }
        current.writeDone = true
        maybeAdvanceControl()
    }

    override fun onMachineEvent(event: FtmsControl.MachineEvent) {
        if (!phase.active) return
        when (event) {
            is FtmsControl.MachineEvent.TargetSpeedChanged -> {
                val engine = engine ?: return
                dispatch(engine.remoteSpeed(event.kmh))
                publish()
            }
            is FtmsControl.MachineEvent.StoppedOrPaused -> if (event.paused) {
                if (phase == RunPhase.Running || phase == RunPhase.Countdown) pause()
            } else {
                stop()
            }
            FtmsControl.MachineEvent.SafetyStop -> {
                message = "Stopped by the safety key."
                stop()
            }
            FtmsControl.MachineEvent.StartedOrResumed -> if (phase == RunPhase.Paused) {
                resume()
            }
        }
    }

    override fun onMetrics(metrics: LiveMetrics) {
        if (!phase.active || targetAddress == null || link.state.value.address != targetAddress) return
        liveSpeed = metrics.speedKmh ?: liveSpeed
        heartRate = metrics.heartRate ?: heartRate
        if (metrics.speedRange != null) speedRange = metrics.speedRange
        if (!advanceTime(metrics = metrics)) return
        if (phase != RunPhase.Running) {
            recorder?.onInactiveMetrics(metrics, runElapsedMs)
        }
        publish()
    }

    private fun reset(workout: Workout) {
        this.workout = workout
        plans = workout.intervals.map { it.toPlan() }
        recorder = RunRecorder(workout.id, workout.name, plans)
        engine = null
        message = null
        targetAddress = null
        speedRange = null
        controlled = false
        saved = false
        savedRunId = null
        startedAt = 0L
        liveSpeed = null
        heartRate = null
        controlQueue.clear()
        inflight = null
        handler.removeCallbacks(tick)
        handler.removeCallbacks(reconnect)
        handler.removeCallbacks(controlTimeout)
    }

    private fun beginCountdown() {
        val recorder = recorder ?: return
        // Use the machine's bounds for cues and the live profile. History retains the original plan.
        plans = plans.map { it.copy(speedKmh = FtmsControl.targetSpeedKmh(it.speedKmh, speedRange)) }
        val engine = RunEngine(plans, recorder::mark)
        this.engine = engine
        startedAt = System.currentTimeMillis()
        cues.beginRun(boostVolume)
        dispatch(engine.start())
        phase = RunPhase.Countdown
        startTicking()
        publish()
    }

    private fun restoreLink() {
        val engine = engine ?: return
        message = null
        dispatch(engine.linkRestored())
        syncPhase()
        startTickingIfNeeded()
        publish()
    }

    private fun dispatch(commands: List<EngineCommand>) {
        commands.forEach { command ->
            when (command) {
                EngineCommand.StartBelt -> enqueue(FtmsControl.startOrResume())
                is EngineCommand.SetSpeed -> enqueue(FtmsControl.setTargetSpeed(command.kmh, speedRange))
                EngineCommand.PauseBelt -> enqueue(FtmsControl.pause())
                EngineCommand.StopBelt -> enqueue(FtmsControl.stop())
                is EngineCommand.Announce -> if (voice) cues.speak(command.text)
                EngineCommand.Beep -> cues.beep()
            }
        }
    }

    private fun afterEngineChange() {
        val state = engine?.state
        if (state is EngineState.Finished) {
            finish(state.outcome)
            return
        }
        syncPhase()
        startTickingIfNeeded()
        publish()
    }

    private fun enqueue(payload: ByteArray) {
        val opcode = payload.firstOpcode()
        if (opcode == FtmsControl.STOP_OR_PAUSE) controlQueue.clear()
        if (opcode == FtmsControl.SET_TARGET_SPEED) {
            controlQueue.removeIf { it.firstOpcode() == FtmsControl.SET_TARGET_SPEED }
        }
        val requestQueued = inflight?.opcode == FtmsControl.REQUEST_CONTROL ||
            controlQueue.any { it.firstOpcode() == FtmsControl.REQUEST_CONTROL }
        if (!controlled && opcode != FtmsControl.REQUEST_CONTROL && !requestQueued) {
            controlQueue.addLast(FtmsControl.requestControl())
        }
        controlQueue.addLast(payload)
        pumpControl()
    }

    private fun pumpControl() {
        if (inflight != null || !link.isReady) return
        val payload = controlQueue.pollFirst() ?: return
        inflight = Inflight(payload.firstOpcode())
        link.writeControl(payload)
        handler.postDelayed(controlTimeout, CONTROL_TIMEOUT_MS)
    }

    private fun maybeAdvanceControl() {
        val current = inflight ?: return
        val response = current.response ?: return
        if (!current.writeDone) return
        inflight = null
        handler.removeCallbacks(controlTimeout)
        if (!response.success) {
            if (current.opcode == FtmsControl.REQUEST_CONTROL) {
                failControl(FtmsControl.resultMessage(response.result))
            } else {
                message = FtmsControl.resultMessage(response.result)
                publish()
                pumpControl()
            }
            return
        }
        if (current.opcode == FtmsControl.REQUEST_CONTROL) {
            controlled = true
            when (phase) {
                RunPhase.Preparing -> beginCountdown()
                RunPhase.Reconnecting -> restoreLink()
                else -> pumpControl()
            }
        } else {
            pumpControl()
        }
    }

    private fun failControl(text: String) {
        controlQueue.clear()
        inflight = null
        message = text
        when (phase) {
            RunPhase.Preparing -> {
                phase = RunPhase.Idle
                stopService()
                publish()
            }
            RunPhase.Countdown, RunPhase.Running, RunPhase.Paused, RunPhase.Reconnecting -> {
                phase = RunPhase.Reconnecting
                stopTicking()
                publish()
                scheduleReconnect()
            }
            else -> publish()
        }
    }

    private fun scheduleReconnect() {
        handler.removeCallbacks(reconnect)
        handler.postDelayed(reconnect, RECONNECT_MS)
    }

    private val reconnect = Runnable {
        val address = targetAddress ?: return@Runnable
        if (phase != RunPhase.Reconnecting) return@Runnable
        link.connect(address, link.state.value.identity.title)
    }

    private val controlTimeout = Runnable {
        val current = inflight ?: return@Runnable
        inflight = null
        if (current.opcode == FtmsControl.REQUEST_CONTROL) {
            failControl("The treadmill did not answer.")
        } else {
            message = "The treadmill did not answer."
            publish()
            pumpControl()
        }
    }

    private fun startTicking() {
        handler.removeCallbacks(tick)
        lastTick = SystemClock.elapsedRealtime()
        handler.postDelayed(tick, TICK_MS)
    }

    private fun startTickingIfNeeded() {
        if (phase == RunPhase.Countdown || phase == RunPhase.Running) startTicking() else stopTicking()
    }

    private fun stopTicking() {
        handler.removeCallbacks(tick)
    }

    // Settle time at the event, including the fraction since the last display tick.
    // A pause, stop or lost link supersedes any speed change due in that fraction.
    private fun advanceTime(interrupting: Boolean = false, metrics: LiveMetrics? = null): Boolean {
        if (phase != RunPhase.Countdown && phase != RunPhase.Running) return true
        val engine = engine ?: return false
        val now = SystemClock.elapsedRealtime()
        val commands = engine.tick(now - lastTick)
        lastTick = now
        val state = engine.state
        // A reading can itself advance the clock to the finish. Include it before saving.
        if (metrics != null && state !is EngineState.Countdown) {
            recorder?.onMetrics(metrics, engine.elapsedMs)
        }
        if (state is EngineState.Finished) {
            dispatch(commands)
            finish(state.outcome)
            return false
        }
        if (!interrupting) dispatch(commands)
        syncPhase()
        return true
    }

    private val tick = object : Runnable {
        override fun run() {
            if (phase != RunPhase.Countdown && phase != RunPhase.Running) return
            if (!advanceTime()) return
            publish()
            handler.postDelayed(this, TICK_MS)
        }
    }

    private fun finish(outcome: RunOutcome) {
        if (saved) return
        saved = true
        cues.endRun(waitForSpeech = outcome == RunOutcome.Completed && voice)
        stopTicking()
        handler.removeCallbacks(reconnect)
        val draft = recorder?.snapshot(
            startedAt = startedAt,
            endedAt = System.currentTimeMillis(),
            elapsedMs = runElapsedMs,
            outcome = outcome,
        )
        phase = RunPhase.Finished
        publish()
        if (draft == null) {
            stopService()
            return
        }
        val finishedEngine = engine
        scope.launch {
            val id = try {
                repository.saveRun(draft)
            } catch (_: Exception) {
                if (engine !== finishedEngine) return@launch
                message = "Could not save the run."
                null
            }
            if (engine !== finishedEngine) return@launch
            savedRunId = id
            publish()
            stopService()
        }
    }

    private fun syncPhase() {
        phase = when (val state = engine?.state) {
            is EngineState.Countdown -> RunPhase.Countdown
            is EngineState.Active -> RunPhase.Running
            is EngineState.Paused -> if (state.link) RunPhase.Reconnecting else RunPhase.Paused
            is EngineState.Finished -> RunPhase.Finished
            else -> phase
        }
    }

    private fun currentIndex(): Int = when (val state = engine?.state) {
        is EngineState.Active -> state.index
        is EngineState.Paused -> state.index
        is EngineState.Finished -> if (state.outcome == RunOutcome.Completed) plans.lastIndex else _ui.value.index
        else -> 0
    }

    private fun publish() {
        val workout = workout
        val state = engine?.state
        val index = currentIndex()
        val current = plans.getOrNull(index)
        val next = if (state is EngineState.Finished) null else plans.getOrNull(index + 1)
        val intervalRemaining = when (state) {
            is EngineState.Active -> state.remainingMs
            is EngineState.Paused -> if (state.countingDown) current?.durationMs ?: 0L else state.remainingMs
            is EngineState.Finished -> 0L
            else -> current?.durationMs ?: 0L
        }
        val countdown = when (state) {
            is EngineState.Countdown -> state.remainingMs
            is EngineState.Paused -> if (state.countingDown) state.remainingMs else 0L
            else -> 0L
        }
        val totalRemaining = if (state is EngineState.Finished) 0L else {
            intervalRemaining + (index + 1 until plans.size).sumOf { plans[it].durationMs }
        }
        _ui.value = RunUiState(
            phase = phase,
            workoutId = workout?.id,
            workoutName = workout?.name.orEmpty(),
            message = message,
            index = index,
            count = plans.size,
            stage = current?.stage,
            intervalRemainingMs = intervalRemaining,
            totalRemainingMs = totalRemaining,
            elapsedMs = runElapsedMs,
            countdownMs = countdown,
            targetSpeedKmh = engine?.overrideKmh ?: current?.speedKmh ?: 0.0,
            liveSpeedKmh = liveSpeed,
            heartRate = heartRate,
            nextStage = next?.stage,
            nextSpeedKmh = next?.speedKmh,
            distanceMeters = recorder?.distanceMeters() ?: 0.0,
            energyKcal = recorder?.energyKcal,
            intervals = plans,
            savedRunId = savedRunId,
        )
    }

    private fun startService() {
        if (serviceRunning) return
        serviceRunning = true
        androidx.core.content.ContextCompat.startForegroundService(app, serviceIntent)
    }

    private fun stopService() {
        if (!serviceRunning) return
        serviceRunning = false
        app.stopService(serviceIntent)
    }

    private class Inflight(
        val opcode: Int,
        var writeDone: Boolean = false,
        var response: FtmsControl.Response? = null,
    )

    private companion object {
        const val TICK_MS = 200L
        const val RECONNECT_MS = 2_000L
        const val CONTROL_TIMEOUT_MS = 4_000L
    }
}

private fun ByteArray.firstOpcode(): Int = if (isEmpty()) -1 else this[0].toInt() and 0xFF
