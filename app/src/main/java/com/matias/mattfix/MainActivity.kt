package com.matias.mattfix

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.text.method.ScrollingMovementMethod
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {

    private lateinit var editLink: EditText
    private lateinit var btnLimpar: Button
    private lateinit var cardAudio: LinearLayout
    private lateinit var cardVideo: LinearLayout
    private lateinit var labelQualidade: TextView
    private lateinit var groupQualidadeAudio: LinearLayout
    private lateinit var groupQualidadeVideo: LinearLayout
    private lateinit var botoesQualidadeAudio: List<Button>
    private lateinit var botoesQualidadeVideo: List<Button>
    private lateinit var checkPlaylist: CheckBox
    private lateinit var btnBaixar: Button
    private lateinit var btnCancelar: Button
    private lateinit var btnAtualizar: ImageButton
    private lateinit var btnDetalhes: Button
    private lateinit var containerLog: LinearLayout
    private lateinit var textStatus: TextView
    private lateinit var textPercentual: TextView
    private lateinit var textEta: TextView
    private lateinit var progressBar: ProgressBar
    private lateinit var textLog: TextView
    private lateinit var textHistoricoVazio: TextView
    private lateinit var containerHistorico: LinearLayout

    private var audioSelecionado = true
    private var qualidadeAudioSelecionada = 1 // Equilibrada, igual à v1.1.
    private var qualidadeVideoSelecionada = 0 // Melhor automática, igual à v1.1.
    private var detalhesAbertos = false

    private val observadorEstado: (DownloadState.Estado) -> Unit = { estado ->
        aplicarEstado(estado)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        restaurarSelecoes(savedInstanceState)
        ligarViews()
        configurarAcoes()
        atualizarSelecaoFormato()
        atualizarSelecaoQualidade()
        atualizarDetalhes()
        pedirPermissoesSePreciso()
        iniciarLimpezaAutomatica()
        tratarIntent(intent)
        atualizarVisibilidadePlaylist()
        atualizarVisibilidadeLimpar()
        atualizarHistorico()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        tratarIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        DownloadState.observar(observadorEstado)
        atualizarHistorico()
    }

    override fun onPause() {
        DownloadState.pararDeObservar(observadorEstado)
        super.onPause()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(CHAVE_AUDIO, audioSelecionado)
        outState.putInt(CHAVE_QUALIDADE_AUDIO, qualidadeAudioSelecionada)
        outState.putInt(CHAVE_QUALIDADE_VIDEO, qualidadeVideoSelecionada)
        outState.putBoolean(CHAVE_DETALHES, detalhesAbertos)
    }

    private fun restaurarSelecoes(savedInstanceState: Bundle?) {
        if (savedInstanceState == null) return
        audioSelecionado = savedInstanceState.getBoolean(CHAVE_AUDIO, true)
        qualidadeAudioSelecionada =
            savedInstanceState.getInt(CHAVE_QUALIDADE_AUDIO, 1).coerceIn(0, 2)
        qualidadeVideoSelecionada =
            savedInstanceState.getInt(CHAVE_QUALIDADE_VIDEO, 0).coerceIn(0, 3)
        detalhesAbertos = savedInstanceState.getBoolean(CHAVE_DETALHES, false)
    }

    /**
     * Ao abrir o app, apaga resíduos temporários órfãos (download
     * interrompido por morte do app/reinício). Roda fora da thread da
     * tela e só se não houver tarefa em andamento; a pasta do download
     * ativo é protegida dentro de LimpezaResiduos.
     */
    private fun iniciarLimpezaAutomatica() {
        val contexto = applicationContext
        Thread {
            try {
                LimpezaResiduos.limparSeOcioso(contexto)
            } catch (_: Exception) {
                // Limpeza é manutenção: nunca deve atrapalhar a abertura.
            }
        }.start()
    }

    private fun ligarViews() {
        editLink = findViewById(R.id.editLink)
        btnLimpar = findViewById(R.id.btnLimpar)
        cardAudio = findViewById(R.id.cardAudio)
        cardVideo = findViewById(R.id.cardVideo)
        labelQualidade = findViewById(R.id.labelQualidade)
        groupQualidadeAudio = findViewById(R.id.groupQualidadeAudio)
        groupQualidadeVideo = findViewById(R.id.groupQualidadeVideo)
        botoesQualidadeAudio = listOf(
            findViewById(R.id.btnQualidadeAudio0),
            findViewById(R.id.btnQualidadeAudio1),
            findViewById(R.id.btnQualidadeAudio2)
        )
        botoesQualidadeVideo = listOf(
            findViewById(R.id.btnQualidadeVideo0),
            findViewById(R.id.btnQualidadeVideo1),
            findViewById(R.id.btnQualidadeVideo2),
            findViewById(R.id.btnQualidadeVideo3)
        )
        checkPlaylist = findViewById(R.id.checkPlaylist)
        btnBaixar = findViewById(R.id.btnBaixar)
        btnCancelar = findViewById(R.id.btnCancelar)
        btnAtualizar = findViewById(R.id.btnAtualizar)
        btnDetalhes = findViewById(R.id.btnDetalhes)
        containerLog = findViewById(R.id.containerLog)
        textStatus = findViewById(R.id.textStatus)
        textPercentual = findViewById(R.id.textPercentual)
        textEta = findViewById(R.id.textEta)
        progressBar = findViewById(R.id.progressBar)
        textLog = findViewById(R.id.textLog)
        textHistoricoVazio = findViewById(R.id.textHistoricoVazio)
        containerHistorico = findViewById(R.id.containerHistorico)
        textLog.movementMethod = ScrollingMovementMethod()
    }

    private fun configurarAcoes() {
        cardAudio.setOnClickListener {
            audioSelecionado = true
            atualizarSelecaoFormato()
        }
        cardVideo.setOnClickListener {
            audioSelecionado = false
            atualizarSelecaoFormato()
        }

        botoesQualidadeAudio.forEachIndexed { indice, botao ->
            botao.setOnClickListener {
                qualidadeAudioSelecionada = indice
                atualizarSelecaoQualidade()
            }
        }
        botoesQualidadeVideo.forEachIndexed { indice, botao ->
            botao.setOnClickListener {
                qualidadeVideoSelecionada = indice
                atualizarSelecaoQualidade()
            }
        }

        editLink.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                atualizarVisibilidadePlaylist()
                atualizarVisibilidadeLimpar()
            }

            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        })

        findViewById<Button>(R.id.btnColar).setOnClickListener { colarDaAreaDeTransferencia() }
        btnLimpar.setOnClickListener {
            editLink.setText("")
            editLink.requestFocus()
        }
        btnBaixar.setOnClickListener { iniciarDownload() }
        btnCancelar.setOnClickListener {
            DownloadService.cancelar(this)
            Toast.makeText(this, "Cancelando…", Toast.LENGTH_SHORT).show()
        }
        btnAtualizar.setOnClickListener {
            pedirPermissaoNotificacaoSePreciso()
            DownloadService.atualizarYtDlp(this)
        }
        btnDetalhes.setOnClickListener {
            detalhesAbertos = !detalhesAbertos
            atualizarDetalhes()
        }
    }

    private fun atualizarSelecaoFormato() {
        cardAudio.isSelected = audioSelecionado
        cardVideo.isSelected = !audioSelecionado
        cardAudio.setBackgroundResource(
            if (audioSelecionado) R.drawable.bg_format_selected
            else R.drawable.bg_format_unselected
        )
        cardVideo.setBackgroundResource(
            if (audioSelecionado) R.drawable.bg_format_unselected
            else R.drawable.bg_format_selected
        )
        groupQualidadeAudio.visibility = if (audioSelecionado) View.VISIBLE else View.GONE
        groupQualidadeVideo.visibility = if (audioSelecionado) View.GONE else View.VISIBLE
        labelQualidade.text =
            if (audioSelecionado) "QUALIDADE DO MP3" else "QUALIDADE DO VÍDEO"
    }

    private fun atualizarSelecaoQualidade() {
        atualizarBotoesQualidade(botoesQualidadeAudio, qualidadeAudioSelecionada)
        atualizarBotoesQualidade(botoesQualidadeVideo, qualidadeVideoSelecionada)
    }

    private fun atualizarBotoesQualidade(botoes: List<Button>, selecionado: Int) {
        botoes.forEachIndexed { indice, botao ->
            val ativo = indice == selecionado
            botao.isSelected = ativo
            botao.setTextColor(
                getColor(if (ativo) android.R.color.white else R.color.mattfix_muted)
            )
            botao.typeface = if (ativo) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
    }

    private fun atualizarDetalhes() {
        containerLog.visibility = if (detalhesAbertos) View.VISIBLE else View.GONE
        btnDetalhes.text =
            if (detalhesAbertos) "Detalhes técnicos  ▾" else "Detalhes técnicos  ▸"
    }

    private fun atualizarVisibilidadeLimpar() {
        btnLimpar.visibility =
            if (editLink.text.isNullOrEmpty()) View.GONE else View.VISIBLE
    }

    private fun atualizarVisibilidadePlaylist() {
        val url = MattFixLogic.extrairUrl(editLink.text?.toString())
        val mostrar = url != null && MattFixLogic.temPlaylist(url)
        checkPlaylist.visibility = if (mostrar) View.VISIBLE else View.GONE
        if (!mostrar) checkPlaylist.isChecked = false
    }

    /** Preenche o campo a partir de compartilhamento (SEND) ou link aberto (VIEW). */
    private fun tratarIntent(intent: Intent?) {
        if (intent == null) return
        val textoRecebido = when (intent.action) {
            Intent.ACTION_SEND -> {
                val extra = intent.getStringExtra(Intent.EXTRA_TEXT)
                    ?: intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
                val assunto = intent.getStringExtra(Intent.EXTRA_SUBJECT)
                listOfNotNull(assunto, extra).joinToString("\n")
            }
            Intent.ACTION_VIEW -> intent.dataString.orEmpty()
            else -> ""
        }
        if (textoRecebido.isBlank()) return
        val url = MattFixLogic.extrairUrl(textoRecebido)
        if (url != null) {
            editLink.setText(url)
            editLink.setSelection(url.length)
            textStatus.text = "Link recebido. Escolha o formato e toque em Baixar."
            atualizarVisibilidadePlaylist()
            atualizarVisibilidadeLimpar()
        }
    }

    private fun colarDaAreaDeTransferencia() {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val clip: ClipData? = clipboard?.primaryClip
        val texto = if (clip != null && clip.itemCount > 0) {
            clip.getItemAt(0).coerceToText(this)?.toString().orEmpty()
        } else {
            ""
        }
        if (texto.isBlank()) {
            Toast.makeText(this, "A área de transferência está vazia.", Toast.LENGTH_SHORT).show()
            return
        }
        val url = MattFixLogic.extrairUrl(texto)
        editLink.setText(url ?: texto.trim())
        editLink.setSelection(editLink.text.length)
        atualizarVisibilidadePlaylist()
        atualizarVisibilidadeLimpar()
        if (url == null) {
            Toast.makeText(
                this,
                "Colei o texto, mas não achei um link http/https nele.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun iniciarDownload() {
        val url = MattFixLogic.extrairUrl(editLink.text?.toString())
        if (url == null) {
            Toast.makeText(
                this,
                "Não encontrei um link válido. Cole um link http/https.",
                Toast.LENGTH_LONG
            ).show()
            editLink.requestFocus()
            return
        }
        editLink.setText(url)
        pedirPermissaoNotificacaoSePreciso()
        pedirPermissaoArmazenamentoAntigoSePreciso()

        DownloadService.baixar(
            context = this,
            url = url,
            tipo = if (audioSelecionado) MattFixLogic.TipoDownload.AUDIO
            else MattFixLogic.TipoDownload.VIDEO,
            indiceQualidade = if (audioSelecionado) qualidadeAudioSelecionada
            else qualidadeVideoSelecionada,
            playlistInteira = checkPlaylist.visibility == View.VISIBLE && checkPlaylist.isChecked
        )
    }

    private fun aplicarEstado(estado: DownloadState.Estado) {
        textStatus.text = estado.status

        val progresso = estado.progresso
        when {
            estado.executando && progresso == null -> {
                progressBar.visibility = View.VISIBLE
                progressBar.isIndeterminate = true
                textPercentual.visibility = View.GONE
            }
            progresso != null -> {
                progressBar.visibility = View.VISIBLE
                progressBar.isIndeterminate = false
                progressBar.progress = progresso.toInt().coerceIn(0, 100)
                textPercentual.visibility = View.VISIBLE
                textPercentual.text = "${progresso.toInt().coerceIn(0, 100)}%"
            }
            else -> {
                progressBar.visibility = View.GONE
                textPercentual.visibility = View.GONE
            }
        }

        if (estado.executando && estado.etaSegundos > 0) {
            textEta.visibility = View.VISIBLE
            textEta.text =
                "Tempo restante estimado: ${MattFixLogic.formatarEta(estado.etaSegundos)}"
        } else {
            textEta.visibility = View.GONE
        }

        btnBaixar.isEnabled = !estado.executando
        btnAtualizar.isEnabled = !estado.executando
        btnAtualizar.alpha = if (estado.executando) 0.45f else 1f
        val podeCancelar = estado.executando && !estado.atualizando
        btnCancelar.isEnabled = podeCancelar
        btnCancelar.visibility = if (podeCancelar) View.VISIBLE else View.GONE

        if (estado.log.isNotEmpty()) {
            val textoLog = estado.log.joinToString("\n")
            if (textLog.text.toString() != textoLog) {
                textLog.text = textoLog
                // Rola para o fim do registro.
                textLog.post {
                    val layout = textLog.layout ?: return@post
                    val fim = layout.getLineTop(textLog.lineCount) - textLog.height
                    textLog.scrollTo(0, maxOf(0, fim))
                }
            }
        }
        if (!estado.executando) {
            atualizarHistorico()
        }
    }

    private fun atualizarHistorico() {
        val itens = HistoryStore.listar(this)
        containerHistorico.removeAllViews()
        textHistoricoVazio.visibility = if (itens.isEmpty()) View.VISIBLE else View.GONE
        itens.forEachIndexed { indice, item ->
            if (indice > 0) containerHistorico.addView(criarDivisorHistorico())
            containerHistorico.addView(criarLinhaHistorico(item))
        }
    }

    private fun criarLinhaHistorico(item: HistoryStore.Item): View {
        val linha = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(11), 0, dp(11))
            contentDescription = "${item.tipo}, ${item.status}: ${item.nome}"
        }

        val ehAudio = item.tipo.contains("MP3", ignoreCase = true)
        val selo = TextView(this).apply {
            text = if (ehAudio) "MP3" else "MP4"
            gravity = Gravity.CENTER
            setBackgroundResource(R.drawable.bg_badge)
            setTextColor(getColor(R.color.mattfix_primary_dark))
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
        }
        linha.addView(selo, LinearLayout.LayoutParams(dp(46), dp(46)))

        val textos = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        val nome = TextView(this).apply {
            text = item.nome
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            setTextColor(getColor(R.color.mattfix_text))
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
        }
        val data = SimpleDateFormat("dd/MM HH:mm", Locale("pt", "BR"))
            .format(Date(item.quandoMs))
        val destino = if (ehAudio) "Music" else "Movies"
        val meta = TextView(this).apply {
            text = "${item.status} · $destino · $data"
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setTextColor(getColor(R.color.mattfix_muted))
            textSize = 12f
        }
        textos.addView(nome)
        textos.addView(meta)
        val paramsTextos = LinearLayout.LayoutParams(
            0,
            LinearLayout.LayoutParams.WRAP_CONTENT,
            1f
        ).apply { marginStart = dp(12) }
        linha.addView(textos, paramsTextos)

        val marcador = TextView(this).apply {
            text = when {
                item.status.startsWith("Concluído") -> "✓"
                item.status.startsWith("Erro") -> "!"
                else -> "•"
            }
            gravity = Gravity.CENTER
            setTextColor(
                getColor(
                    when {
                        item.status.startsWith("Concluído") -> R.color.mattfix_primary
                        item.status.startsWith("Erro") -> R.color.mattfix_error
                        else -> R.color.mattfix_warning
                    }
                )
            )
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
        }
        linha.addView(marcador, LinearLayout.LayoutParams(dp(28), dp(46)))
        return linha
    }

    private fun criarDivisorHistorico(): View {
        return View(this).apply {
            setBackgroundColor(getColor(R.color.mattfix_border))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                maxOf(1, dp(1) / 2)
            )
        }
    }

    private fun dp(valor: Int): Int =
        (valor * resources.displayMetrics.density).toInt()

    private fun pedirPermissoesSePreciso() {
        pedirPermissaoNotificacaoSePreciso()
    }

    private fun pedirPermissaoNotificacaoSePreciso() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1001)
        }
    }

    /** Só Android 8/9: publicação direta na pasta pública precisa dessa permissão. */
    private fun pedirPermissaoArmazenamentoAntigoSePreciso() {
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
            checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), 1002)
        }
    }

    private companion object {
        const val CHAVE_AUDIO = "audioSelecionado"
        const val CHAVE_QUALIDADE_AUDIO = "qualidadeAudioSelecionada"
        const val CHAVE_QUALIDADE_VIDEO = "qualidadeVideoSelecionada"
        const val CHAVE_DETALHES = "detalhesAbertos"
    }
}
