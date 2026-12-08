package com.autoclickx.app

import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import java.util.ArrayDeque

class AutomationEngine(private val service: AutomationAccessibilityService) {

    private data class GestureRequest(
        val type: PointerType,
        val x1: Float,
        val y1: Float,
        val x2: Float,
        val y2: Float,
        val durationMs: Long,
        val onFinished: (() -> Unit)? = null
    )

    private val handler = Handler(Looper.getMainLooper())
    private val queue = ArrayDeque<GestureRequest>()
    private val uniqueTasks = mutableMapOf<Int, Runnable>()

    private var dispatching = false
    private var running = false
    private var sequenceRunnable: Runnable? = null

    fun isRunning(): Boolean = running

    fun startSingle(x: Float, y: Float, intervalMs: Long) {
        stop()
        running = true

        val task = object : Runnable {
            override fun run() {
                if (!running) return

                enqueue(
                    GestureRequest(
                        PointerType.CLICK,
                        x,
                        y,
                        x,
                        y,
                        60L
                    )
                )

                handler.postDelayed(
                    this,
                    intervalMs.coerceIn(100L, 86_400_000L)
                )
            }
        }

        sequenceRunnable = task
        handler.post(task)
    }

    fun startMulti(
        pointers: List<PointerConfig>,
        positions: Map<Int, Pair<Float, Float>>,
        mode: ExecutionMode
    ) {
        stop()

        if (pointers.isEmpty()) return

        running = true

        if (mode == ExecutionMode.SEQUENCE) {
            runSequence(pointers.sortedBy { it.id }, positions, 0)
        } else {
            pointers.forEach { pointer ->
                val point = positions[pointer.id] ?: return@forEach

                val task = object : Runnable {
                    override fun run() {
                        if (!running) return

                        enqueue(
                            requestFor(
                                pointer,
                                point.first,
                                point.second
                            )
                        )

                        handler.postDelayed(
                            this,
                            pointer.intervalMs.coerceIn(100L, 86_400_000L)
                        )
                    }
                }

                uniqueTasks[pointer.id] = task
                handler.post(task)
            }
        }
    }

    private fun runSequence(
        pointers: List<PointerConfig>,
        positions: Map<Int, Pair<Float, Float>>,
        index: Int
    ) {
        if (!running) return

        if (index >= pointers.size) {
            handler.postDelayed(
                { if (running) runSequence(pointers, positions, 0) },
                1L
            )
            return
        }

        val pointer = pointers[index]
        val point = positions[pointer.id]

        if (point == null) {
            runSequence(pointers, positions, index + 1)
            return
        }

        enqueue(
            requestFor(pointer, point.first, point.second) {
                handler.postDelayed(
                    {
                        if (running) {
                            runSequence(pointers, positions, index + 1)
                        }
                    },
                    pointer.intervalMs.coerceIn(1L, 86_400_000L)
                )
            }
        )
    }

    private fun requestFor(
        pointer: PointerConfig,
        x: Float,
        y: Float,
        finished: (() -> Unit)? = null
    ) = GestureRequest(
        type = pointer.type,
        x1 = x,
        y1 = y,
        x2 = x,
        y2 = y,
        durationMs = if (pointer.type == PointerType.CLICK) {
            60L
        } else {
            pointer.durationMs.coerceIn(1L, 60_000L)
        },
        onFinished = finished
    )

    fun playRecording(recording: SavedRecording) {
        stop()

        if (recording.actions.isEmpty()) return

        running = true
        playRecordingAction(recording.actions, 0)
    }

    private fun playRecordingAction(
        actions: List<RecordingAction>,
        index: Int
    ) {
        if (!running || index >= actions.size) {
            running = false
            return
        }

        val action = actions[index]
        val dm: DisplayMetrics = service.resources.displayMetrics

        val x1 = action.x1 * dm.widthPixels
        val y1 = action.y1 * dm.heightPixels
        val x2 = action.x2 * dm.widthPixels
        val y2 = action.y2 * dm.heightPixels

        // CORREÇÃO: o tipo da função agora é explicitamente () -> Unit.
        val next: () -> Unit = {
            if (index + 1 < actions.size) {
                handler.postDelayed(
                    {
                        playRecordingAction(actions, index + 1)
                    },
                    actions[index + 1].delayMs.coerceIn(0L, 60_000L)
                )
            } else {
                running = false
            }

            Unit
        }

        enqueue(
            GestureRequest(
                type = action.type,
                x1 = x1,
                y1 = y1,
                x2 = x2,
                y2 = y2,
                durationMs = if (action.type == PointerType.CLICK) {
                    60L
                } else {
                    action.durationMs.coerceIn(1L, 60_000L)
                },
                onFinished = next
            )
        )
    }

    private fun enqueue(request: GestureRequest) {
        if (!running) return

        // Evita crescimento ilimitado da fila.
        if (queue.size >= 100) {
            stop()
            service.onAutomationStopped(
                "Fila de gestos cheia. A automação foi interrompida."
            )
            return
        }

        queue.addLast(request)
        dispatchNext()
    }

    private fun dispatchNext() {
        if (!running || dispatching || queue.isEmpty()) return

        val request = queue.removeFirst()

        val path = Path().apply {
            moveTo(request.x1, request.y1)

            if (request.type == PointerType.SWIPE) {
                lineTo(request.x2, request.y2)
            } else {
                // Pequeno segmento para representar toque ou pressão.
                lineTo(
                    request.x1 + 0.1f,
                    request.y1 + 0.1f
                )
            }
        }

        val duration = request.durationMs.coerceIn(1L, 60_000L)

        val gesture = GestureDescription.Builder()
            .addStroke(
                GestureDescription.StrokeDescription(
                    path,
                    0L,
                    duration
                )
            )
            .build()

        dispatching = true

        val accepted = service.dispatchGesture(
            gesture,
            object : android.accessibilityservice.AccessibilityService.GestureResultCallback() {

                override fun onCompleted(
                    gestureDescription: GestureDescription?
                ) {
                    dispatching = false
                    request.onFinished?.invoke()
                    dispatchNext()
                }

                override fun onCancelled(
                    gestureDescription: GestureDescription?
                ) {
                    dispatching = false
                    stop()

                    service.onAutomationStopped(
                        "O Android cancelou um gesto. A automação foi interrompida."
                    )
                }
            },
            handler
        )

        if (!accepted) {
            dispatching = false
            stop()

            service.onAutomationStopped(
                "O Android não aceitou o gesto. A automação foi interrompida."
            )
        }
    }

    fun stop() {
        running = false

        sequenceRunnable?.let {
            handler.removeCallbacks(it)
        }

        sequenceRunnable = null

        uniqueTasks.values.forEach {
            handler.removeCallbacks(it)
        }

        uniqueTasks.clear()
        queue.clear()

        // Um gesto já enviado ao Android pode terminar ou ser cancelado
        // pelo próprio serviço.
    }
}