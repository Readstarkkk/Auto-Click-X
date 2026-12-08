package com.autoclickx.app

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.Rect
import android.os.Build
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast

class AutomationAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: AutomationAccessibilityService? = null
            private set

        const val ACTION_PICK_POINTER_PNG =
            "com.autoclickx.app.PICK_POINTER_PNG"

        private const val LOG_TAG = "REC_CLICK"
    }

    private lateinit var engine: AutomationEngine
    private lateinit var overlays: OverlayController

    private var recording = false
    private var recordingStartTime = 0L
    private var lastEventTime = 0L

    private val capturedActions = mutableListOf<RecordingAction>()

    private val recordingHandler by lazy {
        android.os.Handler(mainLooper)
    }

    private val recordingTicker = object : Runnable {
        override fun run() {
            if (!recording) return

            if (::overlays.isInitialized) {
                overlays.updateRecordingCounter(
                    System.currentTimeMillis() - recordingStartTime
                )
            }

            recordingHandler.postDelayed(this, 1000L)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()

        Log.d(
            LOG_TAG,
            "SERVIÇO CONECTADO. Gravando=$recording, ações=${capturedActions.size}"
        )

        instance = this

        engine = AutomationEngine(this)
        overlays = OverlayController(this, engine)

        serviceInfo = serviceInfo.apply {
            eventTypes =
                AccessibilityEvent.TYPE_VIEW_CLICKED or
                AccessibilityEvent.TYPE_VIEW_LONG_CLICKED or
                AccessibilityEvent.TYPE_VIEW_SCROLLED

            feedbackType =
                android.accessibilityservice.AccessibilityServiceInfo.FEEDBACK_GENERIC

            notificationTimeout = 80L
        }

        Log.d(LOG_TAG, "Configuração do serviço aplicada.")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (!recording || event == null) return

        val eventPackage = event.packageName?.toString() ?: "desconhecido"

        if (eventPackage == packageName) return

        val eventType = event.eventType

        if (
            eventType != AccessibilityEvent.TYPE_VIEW_CLICKED &&
            eventType != AccessibilityEvent.TYPE_VIEW_LONG_CLICKED &&
            eventType != AccessibilityEvent.TYPE_VIEW_SCROLLED
        ) {
            return
        }

        Log.d(
            LOG_TAG,
            "EVENTO RECEBIDO: tipo=$eventType, pacote=$eventPackage"
        )

        val node = event.source

        if (node == null) {
            Log.d(
                LOG_TAG,
                "EVENTO IGNORADO: event.source é null. Tipo=$eventType, pacote=$eventPackage"
            )
            return
        }

        try {
            val bounds = Rect()
            node.getBoundsInScreen(bounds)

            if (bounds.width() <= 0 || bounds.height() <= 0) {
                Log.d(
                    LOG_TAG,
                    "EVENTO IGNORADO: elemento sem dimensões válidas."
                )
                return
            }

            val metrics = resources.displayMetrics

            val screenWidth = metrics.widthPixels.coerceAtLeast(1)
            val screenHeight = metrics.heightPixels.coerceAtLeast(1)

            val centerX = bounds.exactCenterX()
                .coerceIn(0f, screenWidth.toFloat())

            val centerY = bounds.exactCenterY()
                .coerceIn(0f, screenHeight.toFloat())

            val x = (centerX / screenWidth).coerceIn(0f, 1f)
            val y = (centerY / screenHeight).coerceIn(0f, 1f)

            val now = event.eventTime

            val delay = if (lastEventTime == 0L) {
                0L
            } else {
                (now - lastEventTime).coerceIn(0L, 60_000L)
            }

            lastEventTime = now

            when (eventType) {

                AccessibilityEvent.TYPE_VIEW_CLICKED -> {
                    capturedActions.add(
                        RecordingAction(
                            PointerType.CLICK,
                            x,
                            y,
                            delayMs = delay,
                            durationMs = 60L
                        )
                    )
                }

                AccessibilityEvent.TYPE_VIEW_LONG_CLICKED -> {
                    capturedActions.add(
                        RecordingAction(
                            PointerType.PRESS,
                            x,
                            y,
                            delayMs = delay,
                            durationMs = 700L
                        )
                    )
                }

                AccessibilityEvent.TYPE_VIEW_SCROLLED -> {
                    var dx = 0f
                    var dy = 0f

                    if (Build.VERSION.SDK_INT >= 28) {
                        dx = event.scrollDeltaX.toFloat()
                        dy = event.scrollDeltaY.toFloat()
                    }

                    val distanceX =
                        (bounds.width() * 0.25f).coerceAtLeast(60f)

                    val distanceY =
                        (bounds.height() * 0.25f).coerceAtLeast(60f)

                    val endX = (
                        centerX -
                            if (dx == 0f) {
                                0f
                            } else {
                                kotlin.math.sign(dx) * distanceX
                            }
                        )
                        .coerceIn(0f, screenWidth.toFloat()) / screenWidth

                    val endY = (
                        centerY -
                            if (dy == 0f) {
                                distanceY
                            } else {
                                kotlin.math.sign(dy) * distanceY
                            }
                        )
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

            Log.d(
                LOG_TAG,
                "AÇÃO CAPTURADA: tipo=$eventType, total=${capturedActions.size}"
            )

        } catch (e: Exception) {
            Log.e(
                LOG_TAG,
                "ERRO AO CAPTURAR EVENTO",
                e
            )
        }

        overlays.updateRecordingCounter(
            System.currentTimeMillis() - recordingStartTime
        )
    }

    override fun onInterrupt() {
        Log.w(LOG_TAG, "ANDROID INTERROMPEU O SERVIÇO.")

        stopAll(
            "O Android interrompeu o serviço de acessibilidade."
        )
    }

    override fun onDestroy() {
        Log.w(
            LOG_TAG,
            "SERVIÇO DESTRUÍDO. Gravando=$recording, ações=${capturedActions.size}"
        )

        recording = false
        recordingHandler.removeCallbacks(recordingTicker)

        if (::engine.isInitialized) {
            engine.stop()
        }

        if (::overlays.isInitialized) {
            overlays.destroy()
        }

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

        if (::overlays.isInitialized) {
            overlays.hideAll()
        }
    }

    fun startSingle(intervalMs: Long) {
        val point = overlays.getSinglePointerPosition() ?: return

        engine.startSingle(
            point.first,
            point.second,
            intervalMs
        )
    }

    fun startMulti() {
        val pointers = AppStore.getPointers(this)
        val positions = overlays.getPointerPositions()

        engine.startMulti(
            pointers,
            positions,
            AppStore.getExecutionMode(this)
        )
    }

    fun isRecordingActive(): Boolean = recording

    fun startRecording() {
        Log.w(
            LOG_TAG,
            "GRAVAÇÃO INICIADA. A lista anterior tinha ${capturedActions.size} ações."
        )

        capturedActions.clear()

        Log.d(
            LOG_TAG,
            "LISTA LIMPA. Total atual=${capturedActions.size}"
        )

        recording = true
        recordingStartTime = System.currentTimeMillis()
        lastEventTime = 0L

        overlays.updateRecordingCounter(0L)

        recordingHandler.removeCallbacks(recordingTicker)
        recordingHandler.post(recordingTicker)

        Log.d(LOG_TAG, "GRAVAÇÃO ATIVA.")
    }

    fun stopRecording(): List<RecordingAction> {
        recording = false

        recordingHandler.removeCallbacks(recordingTicker)

        val result = capturedActions.toList()

        Log.w(
            LOG_TAG,
            "GRAVAÇÃO PARADA. AÇÕES CAPTURADAS=${result.size}"
        )

        return result
    }

    fun saveCurrentRecording(
        name: String,
        actions: List<RecordingAction>
    ) {
        if (name.isBlank()) {
            Toast.makeText(
                this,
                "Informe um nome para o Save.",
                Toast.LENGTH_SHORT
            ).show()

            return
        }

        if (actions.isEmpty()) {
            Toast.makeText(
                this,
                "Nenhum evento de acessibilidade foi capturado.",
                Toast.LENGTH_LONG
            ).show()

            return
        }

        AppStore.saveRecording(this, name, actions)

        Toast.makeText(
            this,
            "Save armazenado.",
            Toast.LENGTH_SHORT
        ).show()
    }

    fun playRecording(id: String) {
        val recording = AppStore.getRecordings(this)
            .firstOrNull { it.id == id }

        if (recording == null) {
            Toast.makeText(
                this,
                "Gravação não encontrada.",
                Toast.LENGTH_SHORT
            ).show()

            return
        }

        AppStore.setLastLoadedRecording(this, recording.id)

        engine.playRecording(recording)

        overlays.refreshQuickPlayAvailability()
    }

    fun quickPlayLastSave() {
        val recording = AppStore.getLastLoadedRecording(this)

        if (recording == null) {
            Toast.makeText(
                this,
                "Carregue um Save primeiro.",
                Toast.LENGTH_SHORT
            ).show()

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

        val intent = Intent(
            this,
            MainActivity::class.java
        ).apply {
            action = ACTION_PICK_POINTER_PNG

            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
        }

        try {
            startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(
                this,
                "Abra o Auto Click-X para escolher a imagem PNG.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    fun refreshPointerViews() {
        if (::overlays.isInitialized) {
            overlays.refreshPointers()
        }
    }

    fun onAutomationStopped(message: String) {
        runOnMainThread {
            Toast.makeText(
                this,
                message,
                Toast.LENGTH_LONG
            ).show()

            if (::overlays.isInitialized) {
                overlays.updatePlayState(false)
            }
        }
    }

    private fun stopAll(message: String?) {
        Log.w(
            LOG_TAG,
            "STOP ALL. Motivo=$message, gravando=$recording, ações=${capturedActions.size}"
        )

        if (::engine.isInitialized) {
            engine.stop()
        }

        recording = false

        recordingHandler.removeCallbacks(recordingTicker)

        if (message != null) {
            runOnMainThread {
                Toast.makeText(
                    this,
                    message,
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun runOnMainThread(action: () -> Unit) {
        android.os.Handler(mainLooper).post(action)
    }
}