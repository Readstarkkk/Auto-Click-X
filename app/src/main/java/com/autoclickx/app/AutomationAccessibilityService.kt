package com.autoclickx.app

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.Rect
import android.os.Build
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast

class AutomationAccessibilityService : AccessibilityService() {
    companion object {
        @Volatile
        var instance: AutomationAccessibilityService? = null
            private set

        const val ACTION_PICK_POINTER_PNG = "com.autoclickx.app.PICK_POINTER_PNG"
    }

    private lateinit var engine: AutomationEngine
    private lateinit var overlays: OverlayController
    private var recording = false
    private var recordingStartTime = 0L
    private var lastEventTime = 0L
    private val capturedActions = mutableListOf<RecordingAction>()
    private val recordingHandler by lazy { android.os.Handler(mainLooper) }
    private val recordingTicker = object : Runnable {
        override fun run() {
            if (!recording) return
            if (::overlays.isInitialized) overlays.updateRecordingCounter(System.currentTimeMillis() - recordingStartTime)
            recordingHandler.postDelayed(this, 1000L)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        engine = AutomationEngine(this)
        overlays = OverlayController(this, engine)
        serviceInfo = serviceInfo.apply {
            eventTypes = AccessibilityEvent.TYPE_VIEW_CLICKED or
                AccessibilityEvent.TYPE_VIEW_LONG_CLICKED or
                AccessibilityEvent.TYPE_VIEW_SCROLLED
            feedbackType = android.accessibilityservice.AccessibilityServiceInfo.FEEDBACK_GENERIC
            notificationTimeout = 80L
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (!recording || event == null) return
        if (event.packageName?.toString() == packageName) return

        val eventType = event.eventType
        if (eventType != AccessibilityEvent.TYPE_VIEW_CLICKED &&
            eventType != AccessibilityEvent.TYPE_VIEW_LONG_CLICKED &&
            eventType != AccessibilityEvent.TYPE_VIEW_SCROLLED
        ) return

        val node = event.source ?: return
        try {
            val bounds = Rect()
            node.getBoundsInScreen(bounds)
            if (bounds.width() <= 0 || bounds.height() <= 0) return

            val metrics = resources.displayMetrics
            val screenWidth = metrics.widthPixels.coerceAtLeast(1)
            val screenHeight = metrics.heightPixels.coerceAtLeast(1)
            val centerX = bounds.exactCenterX().coerceIn(0f, screenWidth.toFloat())
            val centerY = bounds.exactCenterY().coerceIn(0f, screenHeight.toFloat())
            val x = (centerX / screenWidth).coerceIn(0f, 1f)
            val y = (centerY / screenHeight).coerceIn(0f, 1f)
            val now = event.eventTime
            val delay = if (lastEventTime == 0L) 0L else (now - lastEventTime).coerceIn(0L, 60_000L)
            lastEventTime = now

            when (eventType) {
                AccessibilityEvent.TYPE_VIEW_CLICKED -> {
                    capturedActions.add(
                        RecordingAction(PointerType.CLICK, x, y, delayMs = delay, durationMs = 60L)
                    )
                }
                AccessibilityEvent.TYPE_VIEW_LONG_CLICKED -> {
                    // O evento de acessibilidade informa que houve um clique longo,
                    // mas não fornece a duração física exata do dedo pressionado.
                    capturedActions.add(
                        RecordingAction(PointerType.PRESS, x, y, delayMs = delay, durationMs = 700L)
                    )
                }
                AccessibilityEvent.TYPE_VIEW_SCROLLED -> {
                    // A rolagem é convertida em um deslize aproximado usando a área do elemento.
                    // Muitos jogos/telas personalizadas não emitem esse evento.
                    var dx = 0f
                    var dy = 0f
                    if (Build.VERSION.SDK_INT >= 28) {
                        dx = event.scrollDeltaX.toFloat()
                        dy = event.scrollDeltaY.toFloat()
                    }
                    val distanceX = (bounds.width() * 0.25f).coerceAtLeast(60f)
                    val distanceY = (bounds.height() * 0.25f).coerceAtLeast(60f)
                    val endX = (centerX - if (dx == 0f) 0f else kotlin.math.sign(dx) * distanceX)
                        .coerceIn(0f, screenWidth.toFloat()) / screenWidth
                    val endY = (centerY - if (dy == 0f) distanceY else kotlin.math.sign(dy) * distanceY)
                        .coerceIn(0f, screenHeight.toFloat()) / screenHeight
                    capturedActions.add(
                        RecordingAction(
                            PointerType.SWIPE,
                            x,
                            y,
                            endX,
                            endY,
                            delayMs = delay,
                            durationMs = 450L
                        )
                    )
                }
            }
        } catch (_: Exception) {
            // Eventos de alguns aplicativos não expõem uma origem legível.
        } finally {
            // AccessibilityNodeInfo é gerenciado pelo framework nas versões atuais.
        }
        overlays.updateRecordingCounter(System.currentTimeMillis() - recordingStartTime)
    }

    override fun onInterrupt() {
        stopAll("O Android interrompeu o serviço de acessibilidade.")
    }

    override fun onDestroy() {
        recording = false
        recordingHandler.removeCallbacks(recordingTicker)
        if (::engine.isInitialized) engine.stop()
        if (::overlays.isInitialized) overlays.destroy()
        instance = null
        super.onDestroy()
    }

    fun activateSingle() {
        if (!::overlays.isInitialized) return
        overlays.showSingle()
    }

    fun activateMulti() {
        if (!::overlays.isInitialized) return
        overlays.showMulti()
    }

    fun activateRecClick() {
        if (!::overlays.isInitialized) return
        overlays.showRecClick()
    }

    fun deactivateCurrentMode() {
        stopAll(null)
        if (::overlays.isInitialized) overlays.hideAll()
    }

    fun startSingle(intervalMs: Long) {
        val point = overlays.getSinglePointerPosition() ?: return
        engine.startSingle(point.first, point.second, intervalMs)
    }

    fun startMulti() {
        val pointers = AppStore.getPointers(this)
        val positions = overlays.getPointerPositions()
        engine.startMulti(pointers, positions, AppStore.getExecutionMode(this))
    }

    fun isRecordingActive(): Boolean = recording

    fun startRecording() {
        capturedActions.clear()
        recording = true
        recordingStartTime = System.currentTimeMillis()
        lastEventTime = 0L
        overlays.updateRecordingCounter(0L)
        recordingHandler.removeCallbacks(recordingTicker)
        recordingHandler.post(recordingTicker)
    }

    fun stopRecording(): List<RecordingAction> {
        recording = false
        recordingHandler.removeCallbacks(recordingTicker)
        return capturedActions.toList()
    }

    fun saveCurrentRecording(name: String, actions: List<RecordingAction>) {
        if (name.isBlank()) {
            Toast.makeText(this, "Informe um nome para o Save.", Toast.LENGTH_SHORT).show()
            return
        }
        if (actions.isEmpty()) {
            Toast.makeText(this, "Nenhum evento de acessibilidade foi capturado.", Toast.LENGTH_LONG).show()
            return
        }
        AppStore.saveRecording(this, name, actions)
        Toast.makeText(this, "Save armazenado.", Toast.LENGTH_SHORT).show()
    }

    fun playRecording(id: String) {
        val recording = AppStore.getRecordings(this).firstOrNull { it.id == id }
        if (recording == null) {
            Toast.makeText(this, "Gravação não encontrada.", Toast.LENGTH_SHORT).show()
            return
        }
        AppStore.setLastLoadedRecording(this, recording.id)
        engine.playRecording(recording)
        overlays.refreshQuickPlayAvailability()
    }

    fun quickPlayLastSave() {
        val recording = AppStore.getLastLoadedRecording(this)
        if (recording == null) {
            Toast.makeText(this, "Carregue um Save primeiro.", Toast.LENGTH_SHORT).show()
            return
        }
        engine.playRecording(recording)
    }

    fun showSaveDialog(actions: List<RecordingAction>) {
        overlays.showSaveDialog(actions)
    }

    fun showRecordingLibrary() {
        overlays.showRecordingLibrary()
    }

    fun requestPngForPointer(pointerId: Int) {
        AppStore.setPointerBeingEdited(this, pointerId)
        val intent = Intent(this, MainActivity::class.java).apply {
            action = ACTION_PICK_POINTER_PNG
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        try {
            startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(this, "Abra o Auto Click-X para escolher a imagem PNG.", Toast.LENGTH_LONG).show()
        }
    }

    fun refreshPointerViews() {
        if (::overlays.isInitialized) overlays.refreshPointers()
    }

    fun onAutomationStopped(message: String) {
        runOnMainThread {
            Toast.makeText(this, message, Toast.LENGTH_LONG).show()
            if (::overlays.isInitialized) overlays.updatePlayState(false)
        }
    }

    private fun stopAll(message: String?) {
        if (::engine.isInitialized) engine.stop()
        recording = false
        recordingHandler.removeCallbacks(recordingTicker)
        if (message != null) runOnMainThread {
            Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        }
    }

    private fun runOnMainThread(action: () -> Unit) {
        android.os.Handler(mainLooper).post(action)
    }
}
