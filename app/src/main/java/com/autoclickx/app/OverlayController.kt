package com.autoclickx.app

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.ArrayAdapter
import android.widget.TextView
import android.widget.Toast
import kotlin.math.roundToInt

class OverlayController(
    private val service: AutomationAccessibilityService,
    private val engine: AutomationEngine
) {

    private val windowManager =
        service.getSystemService(Context.WINDOW_SERVICE) as WindowManager

    private val handler = Handler(Looper.getMainLooper())

    private val pointerViews = mutableMapOf<Int, View>()
    private val pointerLayouts = mutableMapOf<Int, WindowManager.LayoutParams>()
    private val pointerCenters = mutableMapOf<Int, Pair<Float, Float>>()

    private var toolbar: View? = null
    private var toolbarParams: WindowManager.LayoutParams? = null

    private var quickButton: View? = null
    private var quickParams: WindowManager.LayoutParams? = null

    private var modal: View? = null
    private var modalParams: WindowManager.LayoutParams? = null

    private var activeMode: AppMode? = null
    private var playButton: TextView? = null

    private val blue = Color.rgb(20, 103, 158)
    private val darkBlue = Color.rgb(7, 27, 45)
    private val silver = Color.rgb(208, 220, 228)

    // =========================================================
    // ALVO ÚNICO
    // =========================================================

    fun showSingle() {
        hideAll()

        activeMode = AppMode.SINGLE

        val row = makeToolbar().apply {
            orientation = LinearLayout.VERTICAL
        }

        row.addView(
            button("▶", 48) {
                if (engine.isRunning()) {
                    engine.stop()
                    updatePlayState(false)
                } else {
                    service.startSingle(AppStore.getSingleInterval(service))
                    updatePlayState(true)
                }
            }.also {
                playButton = it
            }
        )

        row.addView(
            button("⚙", 48) {
                showSingleConfig()
            }
        )

        row.addView(
            button("×", 48) {
                service.deactivateCurrentMode()
            }
        )

        row.addView(
            button("↕", 48) {
                Toast.makeText(
                    service,
                    "Segure e arraste o painel para reposicioná-lo.",
                    Toast.LENGTH_SHORT
                ).show()
            }
        )

        toolbar = row

        addToolbar(row)
        addSinglePointer()
    }

    // =========================================================
    // MÚLTIPLOS ALVOS
    // =========================================================

    fun showMulti() {
        hideAll()

        activeMode = AppMode.MULTI

        val row = makeToolbar()

        row.addView(
            button("▶", 44) {
                if (engine.isRunning()) {
                    engine.stop()
                    updatePlayState(false)
                } else {
                    service.startMulti()
                    updatePlayState(true)
                }
            }.also {
                playButton = it
            }
        )

        row.addView(
            button("+", 42) {
                addPointer(PointerType.CLICK)
            }
        )

        row.addView(
            button("−", 42) {
                removeLastPointer()
            }
        )

        row.addView(
            button("⇆", 46) {
                addPointer(PointerType.SWIPE)
            }
        )

        row.addView(
            button("☝", 46) {
                addPointer(PointerType.PRESS)
            }
        )

        toolbar = row

        addToolbar(row)
        refreshPointers()
    }

    // =========================================================
    // REC-CLICK
    // =========================================================

    fun showRecClick() {
        hideAll()

        activeMode = AppMode.REC_CLICK

        val row = makeToolbar()

        row.addView(
            button("●", 52) {
                if (serviceIsRecording()) {
                    val actions = service.stopRecording()

                    updateRecordingCounter(0L)
                    showSaveDialog(actions)
                    updateRecButton(false)

                } else {
                    engine.stop()
                    service.startRecording()
                    updateRecButton(true)
                }
            }.also {
                playButton = it
            }
        )

        row.addView(
            button("Carregar", 86) {
                service.showRecordingLibrary()
            }
        )

        row.addView(
            button("×", 42) {
                service.deactivateCurrentMode()
            }
        )

        toolbar = row

        addToolbar(row)
        addQuickPlayButton()
        refreshQuickPlayAvailability()
    }

    private fun serviceIsRecording(): Boolean {
        return service.isRecordingActive()
    }

    // =========================================================
    // PAINEL FLUTUANTE
    // =========================================================

    private fun makeToolbar(): LinearLayout {
        return LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL

            setPadding(
                dp(6),
                dp(6),
                dp(6),
                dp(6)
            )

            background = gradient(darkBlue, blue, 16)
            elevation = dp(10).toFloat()
        }
    }

    private fun button(
        label: String,
        widthDp: Int,
        action: () -> Unit
    ): TextView {

        return TextView(service).apply {
            text = label
            textSize = if (label.length > 2) 13f else 20f

            setTextColor(Color.WHITE)

            gravity = Gravity.CENTER

            minWidth = dp(widthDp)
            minHeight = dp(42)

            setPadding(
                dp(5),
                dp(4),
                dp(5),
                dp(4)
            )

            background = gradient(
                Color.rgb(42, 125, 177),
                Color.rgb(12, 68, 112),
                10
            )

            setOnClickListener {
                action()
            }

            val params = LinearLayout.LayoutParams(
                dp(widthDp),
                dp(42)
            )

            params.marginEnd = dp(4)
            layoutParams = params
        }
    }

    private fun addToolbar(view: View) {

        val params = overlayParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT
        ).apply {

            gravity = Gravity.TOP or Gravity.START

            x = dp(12)
            y = dp(120)
        }

        toolbarParams = params

        try {
            windowManager.addView(view, params)

            installDrag(view, params)

            if (view is LinearLayout) {
                installToolbarChildDrag(view, params)
            }

        } catch (_: Exception) {
            Toast.makeText(
                service,
                "Não foi possível exibir o painel flutuante.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun installToolbarChildDrag(
        row: LinearLayout,
        params: WindowManager.LayoutParams
    ) {

        for (index in 0 until row.childCount) {

            val child = row.getChildAt(index)

            var downX = 0f
            var downY = 0f

            var startX = 0
            var startY = 0

            var downAt = 0L
            var dragging = false

            child.setOnTouchListener { view, event ->

                when (event.action) {

                    MotionEvent.ACTION_DOWN -> {
                        downX = event.rawX
                        downY = event.rawY

                        startX = params.x
                        startY = params.y

                        downAt = event.eventTime
                        dragging = false

                        true
                    }

                    MotionEvent.ACTION_MOVE -> {

                        val dx = event.rawX - downX
                        val dy = event.rawY - downY

                        if (
                            event.eventTime - downAt >= 300L &&
                            (
                                kotlin.math.abs(dx) > dp(4) ||
                                kotlin.math.abs(dy) > dp(4)
                            )
                        ) {

                            dragging = true

                            params.x = startX + dx.roundToInt()
                            params.y = startY + dy.roundToInt()

                            safeUpdate(row, params)
                        }

                        true
                    }

                    MotionEvent.ACTION_UP -> {
                        if (!dragging) {
                            view.performClick()
                        }

                        true
                    }

                    MotionEvent.ACTION_CANCEL -> true

                    else -> true
                }
            }
        }
    }

    private fun installDrag(
        view: View,
        params: WindowManager.LayoutParams,
        onTap: (() -> Unit)? = null
    ) {

        var downX = 0f
        var downY = 0f

        var startX = 0
        var startY = 0

        var moved = false

        view.setOnTouchListener { _, event ->

            when (event.action) {

                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY

                    startX = params.x
                    startY = params.y

                    moved = false

                    true
                }

                MotionEvent.ACTION_MOVE -> {

                    val dx = (event.rawX - downX).roundToInt()
                    val dy = (event.rawY - downY).roundToInt()

                    if (
                        kotlin.math.abs(dx) > dp(4) ||
                        kotlin.math.abs(dy) > dp(4)
                    ) {
                        moved = true
                    }

                    if (moved) {
                        params.x = startX + dx
                        params.y = startY + dy

                        safeUpdate(view, params)
                    }

                    true
                }

                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        onTap?.invoke()
                    }

                    true
                }

                MotionEvent.ACTION_CANCEL -> true

                else -> true
            }
        }
    }

    // =========================================================
    // PONTEIRO ÚNICO
    // =========================================================

    private fun addSinglePointer() {

        val marker = TextView(service).apply {

            text = "●"
            textSize = 31f

            gravity = Gravity.CENTER

            setTextColor(
                Color.rgb(72, 190, 255)
            )

            background = oval(
                Color.argb(90, 4, 40, 75),
                Color.rgb(70, 180, 245)
            )
        }

        val size = dp(54)

        val params = pointerOverlayParams(size, size).apply {

            if (engine.isRunning()) {
                flags = flags or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            }

            gravity = Gravity.TOP or Gravity.START

            x = service.resources.displayMetrics.widthPixels / 2 - size / 2
            y = service.resources.displayMetrics.heightPixels / 2 - size / 2
        }

        try {

            windowManager.addView(marker, params)

            pointerViews[-1] = marker
            pointerLayouts[-1] = params

            updateSingleCenter(params, size)

            installPointerDrag(marker, -1, size)

        } catch (_: Exception) {
        }
    }

    fun getSinglePointerPosition(): Pair<Float, Float>? {
        return pointerCenters[-1]
    }

    private fun updateSingleCenter(
        params: WindowManager.LayoutParams,
        size: Int
    ) {

        pointerCenters[-1] = Pair(
            (params.x + size / 2).toFloat(),
            (params.y + size / 2).toFloat()
        )
    }

    // =========================================================
    // PONTEIROS MÚLTIPLOS
    // =========================================================

    private fun addPointer(type: PointerType) {

        val config = AppStore.addPointer(service, type)

        addPointerView(config)
    }

    private fun removeLastPointer() {

        val removed = AppStore.removeLastPointer(service) ?: return

        if (engine.isRunning()) {
            engine.stop()
            updatePlayState(false)
        }

        removePointerView(removed.id)
    }

    fun refreshPointers() {

        if (activeMode != AppMode.MULTI) return

        pointerViews.keys
            .filter { it > 0 }
            .toList()
            .forEach {
                removePointerView(it)
            }

        AppStore.getPointers(service).forEach {
            addPointerView(it)
        }
    }

    private fun addPointerView(config: PointerConfig) {

        val size = dp(52)

        val bubble = FrameLayout(service)

        val imageUri = config.customImageUri

        if (imageUri != null) {

            val image = ImageView(service).apply {

                scaleType = ImageView.ScaleType.FIT_CENTER

                try {
                    setImageURI(Uri.parse(imageUri))
                } catch (_: Exception) {
                }
            }

            bubble.addView(
                image,
                FrameLayout.LayoutParams(-1, -1)
            )

        } else {

            val bg = TextView(service).apply {

                background = oval(
                    Color.rgb(17, 93, 147),
                    Color.rgb(125, 210, 255)
                )
            }

            bubble.addView(
                bg,
                FrameLayout.LayoutParams(-1, -1)
            )
        }

        val number = TextView(service).apply {

            text = config.id.toString()
            textSize = 16f

            gravity = Gravity.CENTER

            setTextColor(Color.WHITE)
            setShadowLayer(3f, 1f, 1f, Color.BLACK)
        }

        bubble.addView(
            number,
            FrameLayout.LayoutParams(-1, -1)
        )

        val offset = (config.id - 1).coerceAtLeast(0)

        val params = pointerOverlayParams(size, size).apply {

            if (engine.isRunning()) {
                flags = flags or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            }

            gravity = Gravity.TOP or Gravity.START

            x = service.resources.displayMetrics.widthPixels / 2 -
                size / 2 +
                dp(18 * offset)

            y = service.resources.displayMetrics.heightPixels / 2 -
                size / 2 +
                dp(28 * offset)
        }

        try {

            windowManager.addView(bubble, params)

            pointerViews[config.id] = bubble
            pointerLayouts[config.id] = params

            pointerCenters[config.id] = Pair(
                (params.x + size / 2).toFloat(),
                (params.y + size / 2).toFloat()
            )

            installPointerDrag(bubble, config.id, size)

        } catch (_: Exception) {
        }
    }

    // =========================================================
    // MOVIMENTAÇÃO DOS PONTEIROS
    // =========================================================

    private fun installPointerDrag(
        view: View,
        id: Int,
        size: Int
    ) {

        var downX = 0f
        var downY = 0f

        var startX = 0
        var startY = 0

        var downAt = 0L
        var dragging = false

        view.setOnTouchListener { v, event ->

            val params = pointerLayouts[id]
                ?: return@setOnTouchListener true

            when (event.action) {

                MotionEvent.ACTION_DOWN -> {

                    downX = event.rawX
                    downY = event.rawY

                    startX = params.x
                    startY = params.y

                    downAt = event.eventTime
                    dragging = false

                    true
                }

                MotionEvent.ACTION_MOVE -> {

                    val dx = event.rawX - downX
                    val dy = event.rawY - downY

                    if (
                        event.eventTime - downAt >= 250L &&
                        (
                            kotlin.math.abs(dx) > dp(3) ||
                            kotlin.math.abs(dy) > dp(3)
                        )
                    ) {

                        dragging = true

                        params.x = startX + dx.roundToInt()
                        params.y = startY + dy.roundToInt()

                        pointerCenters[id] = Pair(
                            (params.x + size / 2).toFloat(),
                            (params.y + size / 2).toFloat()
                        )

                        safeUpdate(v, params)
                    }

                    true
                }

                MotionEvent.ACTION_UP -> {

                    // Não abre configurações durante a automação.
                    if (!dragging && !engine.isRunning()) {

                        if (id == -1) {
                            showSingleConfig()
                        } else {
                            showPointerConfig(id)
                        }
                    }

                    true
                }

                MotionEvent.ACTION_CANCEL -> true

                else -> true
            }
        }
    }

    private fun removePointerView(id: Int) {

        pointerViews.remove(id)?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Exception) {
            }
        }

        pointerLayouts.remove(id)
        pointerCenters.remove(id)
    }

    fun getPointerPositions(): Map<Int, Pair<Float, Float>> {
        return pointerCenters
            .filterKeys { it > 0 }
            .toMap()
    }

    // =========================================================
    // BLOQUEIO DE TOQUE NOS PONTEIROS
    // =========================================================

    fun updatePlayState(running: Boolean) {

        if (activeMode == AppMode.REC_CLICK) return

        playButton?.text = if (running) "⏸" else "▶"

        setPointerTouchEnabled(!running)
    }

    private fun setPointerTouchEnabled(enabled: Boolean) {

        pointerLayouts.forEach { (id, params) ->

            val pointer = pointerViews[id]
                ?: return@forEach

            val touchFlag =
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE

            params.flags = if (enabled) {

                params.flags and touchFlag.inv()

            } else {

                params.flags or touchFlag
            }

            safeUpdate(pointer, params)
        }
    }

    // =========================================================
    // CONFIGURAÇÃO DE TEMPO
    // =========================================================

    private data class TimeField(
        val input: EditText,
        val spinner: Spinner
    )

    private fun createTimeField(
        container: LinearLayout,
        label: String,
        currentMs: Long,
        allowHours: Boolean
    ): TimeField {

        val title = TextView(service).apply {

            text = label
            textSize = 13f

            setTextColor(silver)

            setPadding(
                0,
                dp(8),
                0,
                dp(4)
            )
        }

        container.addView(title)

        val row = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        val input = EditText(service).apply {

            inputType = InputType.TYPE_CLASS_NUMBER

            setText(
                timeValue(
                    currentMs,
                    currentUnit(currentMs, allowHours)
                ).toString()
            )

            setTextColor(Color.WHITE)
            setHintTextColor(Color.LTGRAY)

            hint = "Tempo"

            setPadding(
                dp(10),
                dp(4),
                dp(10),
                dp(4)
            )

            background = rounded(
                Color.rgb(18, 51, 75),
                8
            )
        }

        val units = if (allowHours) {
            listOf("ms", "s", "min", "h")
        } else {
            listOf("ms", "s", "min")
        }

        val spinner = Spinner(service).apply {

            adapter = ArrayAdapter(
                service,
                android.R.layout.simple_spinner_dropdown_item,
                units
            )

            setSelection(
                units.indexOf(
                    currentUnit(currentMs, allowHours)
                ).coerceAtLeast(0)
            )
        }

        row.addView(
            input,
            LinearLayout.LayoutParams(0, dp(46), 1f)
        )

        row.addView(
            spinner,
            LinearLayout.LayoutParams(dp(90), dp(46))
        )

        container.addView(row)

        return TimeField(input, spinner)
    }

    private fun currentUnit(
        ms: Long,
        allowHours: Boolean
    ): String {

        return when {

            allowHours &&
                ms >= 3_600_000L &&
                ms % 3_600_000L == 0L -> "h"

            ms >= 60_000L &&
                ms % 60_000L == 0L -> "min"

            ms >= 1_000L &&
                ms % 1_000L == 0L -> "s"

            else -> "ms"
        }
    }

    private fun timeValue(
        ms: Long,
        unit: String
    ): Long {

        return when (unit) {

            "h" -> ms / 3_600_000L
            "min" -> ms / 60_000L
            "s" -> ms / 1_000L

            else -> ms
        }
    }

    private fun fieldToMs(field: TimeField): Long {

        val number = field.input.text
            .toString()
            .toLongOrNull() ?: 1L

        val unit = field.spinner.selectedItem
            ?.toString() ?: "ms"

        val multiplier = when (unit) {

            "h" -> 3_600_000L
            "min" -> 60_000L
            "s" -> 1_000L

            else -> 1L
        }

        return (
            number.coerceAtLeast(1L) * multiplier
        ).coerceIn(1L, 86_400_000L)
    }

    // =========================================================
    // CONFIGURAÇÃO DO ALVO ÚNICO
    // =========================================================

    private fun showSingleConfig() {

        val card = modalCard(
            "Configurações — Alvo Único"
        )

        val interval = createTimeField(
            card,
            "Intervalo entre cliques",
            AppStore.getSingleInterval(service),
            true
        )

        addModalButtons(
            card,
            "Cancelar",
            "Salvar",
            { closeModal() }
        ) {

            AppStore.setSingleInterval(
                service,
                fieldToMs(interval)
            )

            closeModal()

            Toast.makeText(
                service,
                "Intervalo atualizado.",
                Toast.LENGTH_SHORT
            ).show()
        }

        showModal(card, focusable = true)
    }

    // =========================================================
    // CONFIGURAÇÃO DOS PONTEIROS
    // =========================================================

    private fun showPointerConfig(id: Int) {

        val pointer = AppStore.getPointers(service)
            .firstOrNull { it.id == id }
            ?: return

        val card = modalCard(
            "Ponteiro ${pointer.id} — ${pointer.type.label}"
        )

        val duration = if (
            pointer.type != PointerType.CLICK
        ) {

            createTimeField(
                card,
                if (pointer.type == PointerType.SWIPE) {
                    "Tempo de Deslize"
                } else {
                    "Tempo de Pressionamento"
                },
                pointer.durationMs,
                false
            )

        } else {
            null
        }

        val intervalLabel =
            if (
                AppStore.getExecutionMode(service) ==
                ExecutionMode.SEQUENCE
            ) {

                "Inicia próximo ponteiro depois de"

            } else {

                when (pointer.type) {

                    PointerType.CLICK -> "Próximo Click em"

                    PointerType.SWIPE ->
                        "Próximo Deslize depois de"

                    PointerType.PRESS ->
                        "Próximo Pressionamento depois de"
                }
            }

        val interval = createTimeField(
            card,
            intervalLabel,
            pointer.intervalMs,
            true
        )

        val pngButton = button(
            "Escolher PNG",
            130
        ) {

            closeModal()
            service.requestPngForPointer(id)
        }

        card.addView(pngButton)

        addModalButtons(
            card,
            "Cancelar",
            "Salvar",
            { closeModal() }
        ) {

            val updated = pointer.copy(

                durationMs = duration
                    ?.let {
                        fieldToMs(it).coerceAtMost(60_000L)
                    }
                    ?: pointer.durationMs,

                intervalMs = fieldToMs(interval)
            )

            AppStore.updatePointer(
                service,
                updated
            )

            closeModal()

            Toast.makeText(
                service,
                "Ponteiro atualizado.",
                Toast.LENGTH_SHORT
            ).show()
        }

        showModal(card, focusable = true)
    }

    // =========================================================
    // JANELAS DE CONFIGURAÇÃO
    // =========================================================

    private fun modalCard(title: String): LinearLayout {

        return LinearLayout(service).apply {

            orientation = LinearLayout.VERTICAL

            setPadding(
                dp(16),
                dp(14),
                dp(16),
                dp(14)
            )

            background = gradient(
                Color.rgb(12, 38, 58),
                Color.rgb(23, 78, 115),
                16
            )

            val heading = TextView(service).apply {

                text = title
                textSize = 17f

                setTextColor(Color.WHITE)

                setPadding(
                    0,
                    0,
                    0,
                    dp(8)
                )
            }

            addView(heading)
        }
    }

    private fun addModalButtons(
        card: LinearLayout,
        cancelText: String,
        saveText: String,
        cancel: () -> Unit,
        save: () -> Unit
    ) {

        val row = LinearLayout(service).apply {

            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END

            setPadding(
                0,
                dp(12),
                0,
                0
            )
        }

        row.addView(
            button(cancelText, 82, cancel)
        )

        row.addView(
            button(saveText, 82, save)
        )

        card.addView(row)
    }

    // =========================================================
    // SALVAR GRAVAÇÃO
    // =========================================================

    fun showSaveDialog(actions: List<RecordingAction>) {

        val card = modalCard("Nome do Save")

        val note = TextView(service).apply {

            text =
                "${actions.size} evento(s) de acessibilidade registrados. " +
                "A captura pode ser incompleta em jogos e interfaces personalizadas."

            textSize = 12f

            setTextColor(silver)
        }

        card.addView(note)

        val input = EditText(service).apply {

            hint = "Digite o nome da gravação"

            setTextColor(Color.WHITE)
            setHintTextColor(Color.LTGRAY)

            inputType =
                InputType.TYPE_CLASS_TEXT or
                    InputType.TYPE_TEXT_FLAG_CAP_SENTENCES

            background = rounded(
                Color.rgb(18, 51, 75),
                8
            )

            setPadding(
                dp(10),
                dp(6),
                dp(10),
                dp(6)
            )
        }

        card.addView(input)

        addModalButtons(
            card,
            "Cancelar",
            "Salvar",
            { closeModal() }
        ) {

            val name = input.text
                .toString()
                .trim()

            service.saveCurrentRecording(
                name,
                actions
            )

            closeModal()
        }

        showModal(card, focusable = true)

        input.requestFocus()
    }

    // =========================================================
    // BIBLIOTECA DE GRAVAÇÕES
    // =========================================================

    fun showRecordingLibrary() {

        closeModal()

        val card = modalCard(
            "Biblioteca de gravações"
        )

        val list = ScrollView(service)

        val content = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
        }

        val recordings = AppStore.getRecordings(service)

        if (recordings.isEmpty()) {

            content.addView(
                TextView(service).apply {

                    text = "Nenhum Save armazenado."

                    setTextColor(silver)

                    setPadding(
                        0,
                        dp(12),
                        0,
                        dp(12)
                    )
                }
            )
        }

        recordings.forEach { recording ->

            val item = button(
                "▶  ${recording.name}",
                220
            ) {

                closeModal()

                service.playRecording(recording.id)
            }

            item.textSize = 14f

            item.gravity =
                Gravity.START or Gravity.CENTER_VERTICAL

            content.addView(item)
        }

        list.addView(content)

        card.addView(
            list,
            LinearLayout.LayoutParams(-1, dp(260))
        )

        card.addView(
            button("Fechar", 90) {
                closeModal()
            }
        )

        showModal(card, focusable = true)
    }

    // =========================================================
    // EXIBIÇÃO E FECHAMENTO DE JANELAS
    // =========================================================

    private fun showModal(
        view: View,
        focusable: Boolean
    ) {

        closeModal()

        val flags = if (focusable) {

            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN

        } else {

            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
        }

        val params = overlayParams(
            dp(300),
            WindowManager.LayoutParams.WRAP_CONTENT,
            flags
        ).apply {

            gravity = Gravity.CENTER

            softInputMode =
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        }

        modal = view
        modalParams = params

        try {

            windowManager.addView(view, params)

        } catch (_: Exception) {

            modal = null
        }
    }

    private fun closeModal() {

        modal?.let {

            try {
                windowManager.removeView(it)
            } catch (_: Exception) {
            }
        }

        modal = null
        modalParams = null
    }

    // =========================================================
    // BOTÃO RÁPIDO DO REC-CLICK
    // =========================================================

    fun addQuickPlayButton() {

        val quick = TextView(service).apply {

            text = "▶"
            textSize = 22f

            gravity = Gravity.CENTER

            setTextColor(Color.WHITE)

            background = oval(
                Color.rgb(16, 111, 175),
                Color.rgb(127, 211, 255)
            )

            elevation = dp(8).toFloat()
        }

        val size = dp(54)

        val params = overlayParams(size, size).apply {

            gravity = Gravity.TOP or Gravity.START

            x = service.resources.displayMetrics.widthPixels -
                size -
                dp(20)

            y = service.resources.displayMetrics.heightPixels / 2
        }

        quickButton = quick
        quickParams = params

        try {

            windowManager.addView(quick, params)

            installDrag(quick, params) {
                service.quickPlayLastSave()
            }

        } catch (_: Exception) {

            quickButton = null
        }
    }

    fun refreshQuickPlayAvailability() {

        quickButton?.alpha =
            if (AppStore.getLastLoadedRecording(service) != null) {
                1f
            } else {
                0.65f
            }
    }

    // =========================================================
    // CONTADOR DO REC-CLICK
    // =========================================================

    fun updateRecordingCounter(elapsedMs: Long) {

        val seconds = elapsedMs / 1000L

        val formatted = String.format(
            java.util.Locale.US,
            "%02d:%02d",
            seconds / 60,
            seconds % 60
        )

        if (serviceIsRecording()) {
            updateRecButton(true, formatted)
        }
    }

    private fun updateRecButton(
        recording: Boolean,
        counter: String? = null
    ) {

        playButton?.text =
            if (recording) {
                "⏸ ${counter ?: "REC"}"
            } else {
                "●"
            }
    }

    // =========================================================
    // ENCERRAMENTO DA AUTOMAÇÃO
    // =========================================================

    fun hideAll() {

        engine.stop()

        closeModal()

        toolbar?.let {

            try {
                windowManager.removeView(it)
            } catch (_: Exception) {
            }
        }

        toolbar = null
        toolbarParams = null
        playButton = null

        quickButton?.let {

            try {
                windowManager.removeView(it)
            } catch (_: Exception) {
            }
        }

        quickButton = null
        quickParams = null

        pointerViews.keys
            .toList()
            .forEach {
                removePointerView(it)
            }

        activeMode = null
    }

    fun destroy() {
        hideAll()
    }

    // =========================================================
    // ATUALIZAÇÃO SEGURA DAS JANELAS
    // =========================================================

    private fun safeUpdate(
        view: View,
        params: WindowManager.LayoutParams
    ) {

        try {
            windowManager.updateViewLayout(view, params)
        } catch (_: Exception) {
        }
    }

    // =========================================================
    // PARÂMETROS DAS JANELAS
    // =========================================================

    // Usado exclusivamente pelos ponteiros de automação.
    // A janela pertence ao AccessibilityService.
    private fun pointerOverlayParams(
        width: Int,
        height: Int
    ): WindowManager.LayoutParams {

        return WindowManager.LayoutParams(
            width,
            height,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )
    }

    // Usado pelas barras, botões e janelas normais.
    private fun overlayParams(
        width: Int,
        height: Int,
        flags: Int =
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
    ): WindowManager.LayoutParams {

        val type =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                WindowManager.LayoutParams.TYPE_PHONE
            }

        return WindowManager.LayoutParams(
            width,
            height,
            type,
            flags,
            PixelFormat.TRANSLUCENT
        )
    }

    // =========================================================
    // UTILITÁRIOS VISUAIS
    // =========================================================

    private fun dp(value: Int): Int {

        return (
            value *
                service.resources.displayMetrics.density
            ).roundToInt()
    }

    private fun gradient(
        top: Int,
        bottom: Int,
        radius: Int
    ): GradientDrawable {

        return GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(top, bottom)
        ).apply {

            cornerRadius = dp(radius).toFloat()

            setStroke(
                dp(1),
                Color.argb(170, 135, 190, 220)
            )
        }
    }

    private fun rounded(
        color: Int,
        radius: Int
    ): GradientDrawable {

        return GradientDrawable().apply {

            setColor(color)

            cornerRadius = dp(radius).toFloat()

            setStroke(
                dp(1),
                Color.rgb(93, 155, 190)
            )
        }
    }

    private fun oval(
        color: Int,
        stroke: Int
    ): GradientDrawable {

        return GradientDrawable().apply {

            shape = GradientDrawable.OVAL

            setColor(color)

            setStroke(
                dp(2),
                stroke
            )
        }
    }
}