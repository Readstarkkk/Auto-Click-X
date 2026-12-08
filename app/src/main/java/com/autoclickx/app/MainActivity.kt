package com.autoclickx.app

import android.app.Activity
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private val bg = Color.rgb(7, 27, 45)
    private val panel = Color.rgb(13, 48, 73)
    private val blue = Color.rgb(19, 110, 166)
    private val light = Color.rgb(222, 235, 243)
    private var statusView: TextView? = null
    private var receiverRegistered = false

    private val pngReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            openPngPicker()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildScreen()
        if (intent?.action == AutomationAccessibilityService.ACTION_PICK_POINTER_PNG) {
            window.decorView.post { openPngPicker() }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action == AutomationAccessibilityService.ACTION_PICK_POINTER_PNG) {
            window.decorView.post { openPngPicker() }
        }
    }

    override fun onStart() {
        super.onStart()
        if (!receiverRegistered) {
            val filter = IntentFilter(AutomationAccessibilityService.ACTION_PICK_POINTER_PNG)
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(pngReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("DEPRECATION")
                registerReceiver(pngReceiver, filter)
            }
            receiverRegistered = true
        }
    }

    override fun onStop() {
        if (receiverRegistered) {
            try { unregisterReceiver(pngReceiver) } catch (_: Exception) { }
            receiverRegistered = false
        }
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        updateStatus()
    }

    private fun buildScreen() {
        val scroll = ScrollView(this).apply {
            setBackgroundColor(bg)
            isFillViewport = true
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(24), dp(18), dp(30))
        }
        scroll.addView(content)

        val title = TextView(this).apply {
            text = "AUTO CLICK-X"
            textSize = 30f
            letterSpacing = 0.08f
            setTextColor(Color.rgb(105, 195, 245))
            typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
        }
        content.addView(title)
        content.addView(label("Precisão em suas mãos.", 16f, light, true))
        content.addView(label("AUTOMAÇÃO DE INTERAÇÕES • ANDROID", 10f, Color.rgb(135, 174, 199), false).apply {
            setPadding(0, dp(5), 0, dp(18))
        })

        val status = label("Verificando permissões...", 12f, Color.WHITE, false)
        status.background = rounded(Color.rgb(15, 55, 82), 10)
        status.setPadding(dp(12), dp(12), dp(12), dp(12))
        statusView = status
        content.addView(status, matchWrap())

        content.addView(sectionTitle("ACESSOS NECESSÁRIOS"))
        content.addView(actionButton("Permitir exibição sobre outros aplicativos") {
            openOverlayPermission()
        })
        content.addView(actionButton("Ativar serviço de acessibilidade") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })
        content.addView(label("O Android solicitará esses acessos nas próprias configurações. O aplicativo não solicita câmera, microfone, localização ou contatos.", 11f, Color.LTGRAY, false).apply {
            setPadding(0, dp(7), 0, dp(12))
        })

        content.addView(sectionTitle("01 — ALVO ÚNICO"))
        val singleCard = card()
        singleCard.addView(label("Automatize um único ponto da tela.", 13f, light, false))
        singleCard.addView(actionButton("Configurações") { showSingleSettings() })
        singleCard.addView(actionButton("Habilitar Alvo Único", primary = true) { activate(AppMode.SINGLE) })
        content.addView(singleCard, matchWrap())

        content.addView(sectionTitle("02 — MÚLTIPLOS ALVOS"))
        val multiCard = card()
        multiCard.addView(label("Crie ponteiros Click, Deslizar e Pressionar. Cada ponteiro possui configuração própria.", 13f, light, false))
        multiCard.addView(actionButton("Configurações") { showMultiSettings() })
        multiCard.addView(actionButton("Instruções") { showInstructions() })
        multiCard.addView(actionButton("Gerenciador de configurações") { showPointerManager() })
        val mode = AppStore.getExecutionMode(this)
        multiCard.addView(actionButton("Modo atual: ${if (mode == ExecutionMode.UNIQUE) "Único" else "Sequência"}  •  Toque para alternar") {
            val next = if (AppStore.getExecutionMode(this) == ExecutionMode.UNIQUE) ExecutionMode.SEQUENCE else ExecutionMode.UNIQUE
            AppStore.setExecutionMode(this, next)
            buildScreen()
        })
        multiCard.addView(actionButton("Habilitar Múltiplos Alvos", primary = true) { activate(AppMode.MULTI) })
        content.addView(multiCard, matchWrap())

        content.addView(sectionTitle("03 — REC-CLICK"))
        val recCard = card()
        recCard.addView(label("Grave eventos de interface disponibilizados pelo Android e reproduza os Saves carregados.", 13f, light, false))
        recCard.addView(label("Aviso: a captura inicial é experimental. Muitos jogos e telas personalizadas não expõem eventos de toque ao serviço de acessibilidade. Não equivale a gravar todos os movimentos físicos do dedo.", 11f, Color.rgb(255, 214, 150), false).apply {
            setPadding(0, dp(8), 0, dp(8))
        })
        recCard.addView(actionButton("Habilitar Rec-Click", primary = true) { activate(AppMode.REC_CLICK) })
        content.addView(recCard, matchWrap())

        content.addView(label("Auto Click-X • versão inicial 0.1.0", 10f, Color.GRAY, false).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(24), 0, 0)
        })

        setContentView(scroll)
        updateStatus()
    }

    private fun updateStatus() {
        val overlay = Settings.canDrawOverlays(this)
        val accessibility = isAccessibilityEnabled()
        val message = "Sobreposição: ${if (overlay) "autorizada" else "pendente"}\nAcessibilidade: ${if (accessibility) "ativada" else "pendente"}"
        statusView?.text = message
    }

    private fun activate(mode: AppMode) {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Autorize a exibição sobre outros aplicativos e tente novamente.", Toast.LENGTH_LONG).show()
            openOverlayPermission()
            return
        }
        if (!isAccessibilityEnabled()) {
            Toast.makeText(this, "Ative Auto Click-X na lista de serviços de acessibilidade.", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            return
        }
        val service = AutomationAccessibilityService.instance
        if (service == null) {
            Toast.makeText(this, "O serviço ainda está iniciando. Volte e tente novamente.", Toast.LENGTH_LONG).show()
            return
        }
        when (mode) {
            AppMode.SINGLE -> service.activateSingle()
            AppMode.MULTI -> service.activateMulti()
            AppMode.REC_CLICK -> service.activateRecClick()
        }
        Toast.makeText(this, "${modeLabel(mode)} habilitado.", Toast.LENGTH_SHORT).show()
    }

    private fun modeLabel(mode: AppMode): String = when (mode) {
        AppMode.SINGLE -> "Alvo Único"
        AppMode.MULTI -> "Múltiplos Alvos"
        AppMode.REC_CLICK -> "Rec-Click"
    }

    private fun isAccessibilityEnabled(): Boolean {
        val expected = ComponentName(this, AutomationAccessibilityService::class.java).flattenToString()
        val enabled = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        return enabled.split(':').any { it.equals(expected, ignoreCase = true) }
    }

    private fun openOverlayPermission() {
        if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this)) {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }
    }

    private fun openPngPicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/png"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        try { startActivityForResult(intent, REQUEST_PNG) }
        catch (_: Exception) { Toast.makeText(this, "Não foi possível abrir o seletor de imagens.", Toast.LENGTH_SHORT).show() }
    }

    @Deprecated("Compatibilidade com o seletor de arquivos Android")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_PNG && resultCode == Activity.RESULT_OK) {
            val uri = data?.data ?: return
            try { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) { }
            val id = AppStore.getPointerBeingEdited(this)
            val pointer = AppStore.getPointers(this).firstOrNull { it.id == id } ?: return
            AppStore.updatePointer(this, pointer.copy(customImageUri = uri.toString()))
            AutomationAccessibilityService.instance?.refreshPointerViews()
            Toast.makeText(this, "Imagem PNG aplicada ao ponteiro ${pointer.id}.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showSingleSettings() {
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(AppStore.getSingleInterval(this@MainActivity).toString())
            hint = "Milissegundos"
        }
        AlertDialog.Builder(this)
            .setTitle("Alvo Único — Intervalo")
            .setMessage("Informe o intervalo em milissegundos. O padrão definido é 1000 ms.")
            .setView(input)
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Salvar") { _, _ ->
                val value = input.text.toString().toLongOrNull() ?: 1000L
                AppStore.setSingleInterval(this, value)
            }
            .show()
    }

    private fun showMultiSettings() {
        AlertDialog.Builder(this)
            .setTitle("Configurações — Múltiplos Alvos")
            .setMessage(
                "Os tempos individuais são configurados tocando em cada ponteiro do painel flutuante.\n\n" +
                    "Click: intervalo até o próximo clique.\n" +
                    "Deslizar: duração do movimento e intervalo.\n" +
                    "Pressionar: duração da pressão e intervalo.\n\n" +
                    "As posições não são salvas; os ponteiros e suas configurações são."
            )
            .setPositiveButton("Entendi", null)
            .show()
    }

    private fun showInstructions() {
        AlertDialog.Builder(this)
            .setTitle("Instruções — Múltiplos Alvos")
            .setMessage(
                "• Toque em + para adicionar Click.\n" +
                    "• Use ⇆ para adicionar Deslizar.\n" +
                    "• Use ☝ para adicionar Pressionar.\n" +
                    "• Segure e arraste um ponteiro para reposicioná-lo.\n" +
                    "• Toque no ponteiro para abrir suas configurações.\n" +
                    "• O botão − remove o ponteiro de maior número.\n\n" +
                    "Sequência executa pela numeração. Único mantém um agendamento individual para cada ponteiro, mas o Android recebe os gestos por uma fila central para evitar cancelamentos."
            )
            .setPositiveButton("Fechar", null)
            .show()
    }

    private fun showPointerManager() {
        val pointers = AppStore.getPointers(this)
        val description = if (pointers.isEmpty()) "Nenhum ponteiro criado ainda." else pointers.joinToString("\n") {
            "${it.id}. ${it.type.label} — duração ${it.durationMs} ms — intervalo ${it.intervalMs} ms"
        }
        AlertDialog.Builder(this)
            .setTitle("Gerenciador de configurações")
            .setMessage(description + "\n\nPara editar, toque diretamente no ponteiro do painel flutuante.")
            .setPositiveButton("Fechar", null)
            .show()
    }

    private fun sectionTitle(text: String): TextView = label(text, 12f, Color.rgb(110, 190, 232), true).apply {
        setPadding(0, dp(20), 0, dp(8))
        letterSpacing = 0.05f
    }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(13), dp(13), dp(13), dp(13))
        background = rounded(panel, 14)
    }

    private fun actionButton(text: String, primary: Boolean = false, action: () -> Unit): Button =
        Button(this).apply {
            this.text = text
            textSize = 13f
            setTextColor(Color.WHITE)
            isAllCaps = false
            background = rounded(if (primary) blue else Color.rgb(25, 72, 101), 10)
            setOnClickListener { action() }
            val params = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48))
            params.topMargin = dp(7)
            layoutParams = params
        }

    private fun label(text: String, size: Float, color: Int, bold: Boolean): TextView = TextView(this).apply {
        this.text = text
        textSize = size
        setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }

    private fun rounded(color: Int, radius: Int): GradientDrawable = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
        setStroke(dp(1), Color.rgb(74, 131, 166))
    }

    private fun matchWrap() = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object { private const val REQUEST_PNG = 8142 }
}
