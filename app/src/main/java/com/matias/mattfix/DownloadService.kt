package com.matias.mattfix

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Serviço em primeiro plano que executa o yt-dlp.
 * Sobrevive à saída da tela, mostra progresso em notificação e
 * permite cancelar matando o processo do yt-dlp.
 */
class DownloadService : Service() {

    companion object {
        const val ACAO_BAIXAR = "com.matias.mattfix.BAIXAR"
        const val ACAO_CANCELAR = "com.matias.mattfix.CANCELAR"
        const val ACAO_ATUALIZAR = "com.matias.mattfix.ATUALIZAR"

        const val EXTRA_URL = "url"
        const val EXTRA_TIPO = "tipo"               // "AUDIO" ou "VIDEO"
        const val EXTRA_QUALIDADE = "qualidade"     // índice do spinner
        const val EXTRA_PLAYLIST = "playlist"       // Boolean

        private const val CANAL_PROGRESSO = "mattfix_progresso"
        private const val CANAL_AVISOS = "mattfix_avisos"
        private const val ID_NOTIFICACAO_PROGRESSO = 1001
        private const val ID_NOTIFICACAO_AVISO = 1002

        fun baixar(
            context: Context,
            url: String,
            tipo: MattFixLogic.TipoDownload,
            indiceQualidade: Int,
            playlistInteira: Boolean
        ) {
            val intent = Intent(context, DownloadService::class.java).apply {
                action = ACAO_BAIXAR
                putExtra(EXTRA_URL, url)
                putExtra(EXTRA_TIPO, tipo.name)
                putExtra(EXTRA_QUALIDADE, indiceQualidade)
                putExtra(EXTRA_PLAYLIST, playlistInteira)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun cancelar(context: Context) {
            val intent = Intent(context, DownloadService::class.java).apply {
                action = ACAO_CANCELAR
            }
            context.startService(intent)
        }

        fun atualizarYtDlp(context: Context) {
            val intent = Intent(context, DownloadService::class.java).apply {
                action = ACAO_ATUALIZAR
            }
            ContextCompat.startForegroundService(context, intent)
        }
    }

    private data class Pedido(
        val url: String,
        val tipo: MattFixLogic.TipoDownload,
        val indiceQualidade: Int,
        val playlistInteira: Boolean
    )

    private val executor = Executors.newSingleThreadExecutor()
    private val ocupado = AtomicBoolean(false)
    private val cancelado = AtomicBoolean(false)

    @Volatile
    private var processoAtualId: String? = null

    @Volatile
    private var motorPronto = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        criarCanais()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACAO_CANCELAR -> cancelarAtual()
            ACAO_ATUALIZAR -> {
                iniciarForeground("Atualizando o yt-dlp…", null)
                if (!ocupado.compareAndSet(false, true)) {
                    // Já está em foreground pela outra tarefa; só avisa na tela.
                    iniciarForeground("MattFix trabalhando…", null)
                    DownloadState.atualizar {
                        it.copy(status = "Já há uma tarefa em andamento. Aguarde terminar.")
                    }
                } else {
                    executor.execute { executarAtualizacao() }
                }
            }
            ACAO_BAIXAR -> {
                iniciarForeground("Preparando o download…", null)
                val pedido = Pedido(
                    url = intent.getStringExtra(EXTRA_URL).orEmpty(),
                    tipo = try {
                        MattFixLogic.TipoDownload.valueOf(
                            intent.getStringExtra(EXTRA_TIPO) ?: "AUDIO"
                        )
                    } catch (e: Exception) {
                        MattFixLogic.TipoDownload.AUDIO
                    },
                    indiceQualidade = intent.getIntExtra(EXTRA_QUALIDADE, 0),
                    playlistInteira = intent.getBooleanExtra(EXTRA_PLAYLIST, false)
                )
                if (!ocupado.compareAndSet(false, true)) {
                    // Não encerrar o foreground: ele é do download em andamento.
                    iniciarForeground("MattFix trabalhando…", null)
                    DownloadState.atualizar {
                        it.copy(status = "Já há um download em andamento. Cancele ou aguarde.")
                    }
                } else {
                    cancelado.set(false)
                    executor.execute { executarDownload(pedido) }
                }
            }
            else -> {
                // Sem ação conhecida: não deixar serviço fantasma.
                if (!ocupado.get()) stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        executor.shutdownNow()
        super.onDestroy()
    }

    // ---------------------------------------------------------------
    // Cancelamento
    // ---------------------------------------------------------------
    private fun cancelarAtual() {
        if (!ocupado.get()) {
            stopSelf()
            return
        }
        cancelado.set(true)
        DownloadState.atualizar { it.copy(status = "Cancelando…") }
        val id = processoAtualId
        if (id != null) {
            Thread {
                try {
                    YoutubeDL.getInstance().destroyProcessById(id)
                } catch (_: Exception) {
                    // O processo pode já ter terminado; o fluxo principal
                    // percebe o cancelamento pela flag.
                }
            }.start()
        }
    }

    // ---------------------------------------------------------------
    // Motor yt-dlp + FFmpeg
    // ---------------------------------------------------------------
    @Synchronized
    private fun garantirMotor() {
        if (motorPronto) return
        DownloadState.acrescentarLog("Iniciando o motor yt-dlp + FFmpeg…")
        YoutubeDL.getInstance().init(applicationContext)
        FFmpeg.getInstance().init(applicationContext)
        motorPronto = true
        DownloadState.acrescentarLog("Motor pronto.")
    }

    // ---------------------------------------------------------------
    // Atualização do yt-dlp (canal estável)
    // ---------------------------------------------------------------
    private fun executarAtualizacao() {
        val wakeLock = adquirirWakeLock()
        try {
            // Garantia extra: limpa resíduos órfãos antes da tarefa
            // (a tarefa já está reservada, nenhuma outra está rodando).
            val limpeza = LimpezaResiduos.limparAntesDaTarefa(this)
            DownloadState.atualizar {
                it.copy(
                    executando = true,
                    atualizando = true,
                    progresso = null,
                    etaSegundos = -1,
                    status = "Atualizando o yt-dlp (canal estável)…",
                    log = listOf("Verificando atualização do yt-dlp…")
                )
            }
            LimpezaResiduos.registrarNoLog(limpeza)
            garantirMotor()
            val resultado = YoutubeDL.getInstance()
                .updateYoutubeDL(applicationContext, YoutubeDL.UpdateChannel.STABLE)
            val mensagem = when (resultado?.name) {
                "DONE" -> "yt-dlp atualizado para a versão estável mais recente."
                "ALREADY_UP_TO_DATE" -> "O yt-dlp já estava na versão estável mais recente."
                else -> "Atualização concluída (${resultado?.name ?: "ok"})."
            }
            DownloadState.acrescentarLog(mensagem)
            DownloadState.atualizar {
                it.copy(executando = false, atualizando = false, progresso = 100f, status = mensagem)
            }
            notificarAviso("MattFix", mensagem)
        } catch (e: Exception) {
            val mensagem = "Não consegui atualizar o yt-dlp: ${e.message ?: e.javaClass.simpleName}"
            DownloadState.acrescentarLog(mensagem)
            DownloadState.atualizar {
                it.copy(executando = false, atualizando = false, progresso = null, status = mensagem)
            }
            notificarAviso("MattFix", mensagem)
        } finally {
            wakeLock?.release()
            ocupado.set(false)
            encerrarForeground()
            stopSelf()
        }
    }

    // ---------------------------------------------------------------
    // Download
    // ---------------------------------------------------------------
    private fun executarDownload(pedido: Pedido) {
        val wakeLock = adquirirWakeLock()
        // filesDir (não cacheDir): o sistema pode limpar o cache no
        // meio de um download grande.
        val pastaTemp = File(
            filesDir,
            "mattfix-downloads/${System.currentTimeMillis()}"
        )
        var publicados: List<MediaPublisher.Publicado> = emptyList()
        var manterTemp = false

        try {
            // Garantia extra: limpa resíduos órfãos antes da tarefa
            // (a tarefa já está reservada, nenhuma outra está rodando e
            // a pasta temporária deste download ainda não existe).
            val limpeza = LimpezaResiduos.limparAntesDaTarefa(this)
            val tipoTexto = if (pedido.tipo == MattFixLogic.TipoDownload.AUDIO) "Áudio MP3" else "Vídeo MP4"
            DownloadState.atualizar {
                it.copy(
                    executando = true,
                    atualizando = false,
                    progresso = null,
                    etaSegundos = -1,
                    status = "Preparando $tipoTexto…",
                    log = listOf("Link: ${pedido.url}", "Tipo: $tipoTexto")
                )
            }
            LimpezaResiduos.registrarNoLog(limpeza)
            iniciarForeground("Baixando $tipoTexto…", null)
            garantirMotor()
            // Registra a pasta como ativa antes de criá-la, para a
            // limpeza ao abrir o app nunca apagá-la no meio do download.
            LimpezaResiduos.registrarPastaAtiva(pastaTemp)
            pastaTemp.mkdirs()

            val processoId = "mattfix-${System.currentTimeMillis()}"
            processoAtualId = processoId

            val requisicao = montarRequisicao(pedido, pastaTemp)

            var ultimoEnvioUi = 0L
            var ultimaNotificacao = 0L
            YoutubeDL.getInstance().execute(requisicao, processoId) { progresso, etaSegundos, linha ->
                val agora = System.currentTimeMillis()
                val linhaLimpa = linha?.trim().orEmpty()
                val ehLinhaDeProgresso = linhaLimpa.contains("% of") ||
                    linhaLimpa.startsWith("[download]") && linhaLimpa.contains("%")

                if (agora - ultimoEnvioUi >= 250 || progresso >= 100f) {
                    ultimoEnvioUi = agora
                    DownloadState.atualizar { estado ->
                        estado.copy(
                            progresso = if (progresso in 0f..100f) progresso else estado.progresso,
                            etaSegundos = etaSegundos,
                            status = montarStatusProgresso(progresso, etaSegundos)
                        )
                    }
                }
                if (linhaLimpa.isNotEmpty() && !ehLinhaDeProgresso) {
                    DownloadState.acrescentarLog(linhaLimpa)
                }
                if (agora - ultimaNotificacao >= 1000) {
                    ultimaNotificacao = agora
                    val pct = progresso.toInt().coerceIn(0, 100)
                    atualizarNotificacaoProgresso(
                        "Baixando $tipoTexto — $pct%" +
                            if (etaSegundos > 0) " · faltam ${MattFixLogic.formatarEta(etaSegundos)}" else "",
                        pct
                    )
                }
            }

            if (cancelado.get()) {
                throw InterruptedException("Download cancelado pelo usuário")
            }

            DownloadState.atualizar {
                it.copy(progresso = 100f, etaSegundos = -1, status = "Publicando na pasta pública…")
            }
            publicados = publicarArquivos(pastaTemp, pedido)
            if (publicados.isEmpty()) {
                throw IllegalStateException(
                    "O download terminou, mas nenhum arquivo " +
                        (if (pedido.tipo == MattFixLogic.TipoDownload.AUDIO) "MP3" else "MP4") +
                        " foi gerado."
                )
            }

            for (item in publicados) {
                HistoryStore.adicionar(this, item.nomeFinal, tipoTexto, "Concluído")
                DownloadState.acrescentarLog("Salvo em: ${item.caminhoPublico}")
            }
            val resumo = if (publicados.size == 1) {
                "Download concluído: ${publicados[0].nomeFinal}"
            } else {
                "Download concluído: ${publicados.size} arquivos salvos."
            }
            DownloadState.atualizar {
                it.copy(executando = false, progresso = 100f, etaSegundos = -1, status = resumo)
            }
            notificarAviso("MattFix — download concluído", resumo)
        } catch (e: Exception) {
            val foiCancelamento = cancelado.get() ||
                e is InterruptedException ||
                (e.message?.contains("destroyed", ignoreCase = true) == true && cancelado.get())

            // Mesmo com erro/cancelamento, aproveita o que já baixou por completo
            // (importante em playlist: os itens prontos não se perdem).
            try {
                publicados = publicarArquivos(pastaTemp, pedido)
            } catch (erroPublicacao: Exception) {
                manterTemp = true
                DownloadState.acrescentarLog(
                    "Também não consegui publicar os arquivos prontos: ${erroPublicacao.message}"
                )
            }

            val tipoTexto = if (pedido.tipo == MattFixLogic.TipoDownload.AUDIO) "Áudio MP3" else "Vídeo MP4"
            if (foiCancelamento) {
                val mensagem = if (publicados.isEmpty()) {
                    "Download cancelado."
                } else {
                    "Download cancelado. ${publicados.size} arquivo(s) já pronto(s) foi(foram) salvo(s)."
                }
                for (item in publicados) {
                    HistoryStore.adicionar(this, item.nomeFinal, tipoTexto, "Parcial (cancelado)")
                }
                DownloadState.acrescentarLog(mensagem)
                DownloadState.atualizar {
                    it.copy(executando = false, progresso = null, etaSegundos = -1, status = mensagem)
                }
                notificarAviso("MattFix", mensagem)
            } else {
                val detalhe = (e.message ?: e.javaClass.simpleName).take(500)
                val mensagem = "Erro no download: $detalhe"
                DownloadState.acrescentarLog(mensagem)
                DownloadState.acrescentarLog(
                    "Dica: confira o link e a conexão. Se repetir, toque em \"Atualizar yt-dlp\"."
                )
                HistoryStore.adicionar(this, pedido.url, tipoTexto, "Erro")
                for (item in publicados) {
                    HistoryStore.adicionar(this, item.nomeFinal, tipoTexto, "Parcial (erro depois)")
                }
                DownloadState.atualizar {
                    it.copy(executando = false, progresso = null, etaSegundos = -1, status = mensagem)
                }
                notificarAviso("MattFix — erro no download", detalhe.take(180))
            }
        } finally {
            processoAtualId = null
            if (!manterTemp) {
                try {
                    pastaTemp.deleteRecursively()
                } catch (_: Exception) {
                }
            }
            // Se manterTemp (falha ao publicar), a pasta vira resíduo
            // órfão e a limpeza automática a remove na próxima abertura
            // ou antes da próxima tarefa.
            LimpezaResiduos.liberarPastaAtiva(pastaTemp)
            wakeLock?.release()
            ocupado.set(false)
            encerrarForeground()
            stopSelf()
        }
    }

    private fun montarRequisicao(pedido: Pedido, pastaTemp: File): YoutubeDLRequest {
        val requisicao = YoutubeDLRequest(pedido.url)

        // Opções comuns (equivalentes ao script 2.0).
        requisicao.addOption("--continue")
        requisicao.addOption("--retries", "10")
        requisicao.addOption("--fragment-retries", "10")
        requisicao.addOption("--concurrent-fragments", "4")
        requisicao.addOption("--trim-filenames", "180")
        requisicao.addOption("--newline")
        requisicao.addOption(if (pedido.playlistInteira) "--yes-playlist" else "--no-playlist")

        when (pedido.tipo) {
            MattFixLogic.TipoDownload.AUDIO -> {
                requisicao.addOption("--extract-audio")
                requisicao.addOption("--audio-format", "mp3")
                requisicao.addOption(
                    "--audio-quality",
                    MattFixLogic.qualidadeAudio(pedido.indiceQualidade)
                )
                requisicao.addOption("--embed-metadata")
                requisicao.addOption("--embed-thumbnail")
            }
            MattFixLogic.TipoDownload.VIDEO -> {
                requisicao.addOption("-f", MattFixLogic.seletorVideo(pedido.indiceQualidade))
                requisicao.addOption("--merge-output-format", "mp4")
                requisicao.addOption("--embed-metadata")
            }
        }

        val modelo = File(pastaTemp, MattFixLogic.modeloNome(pedido.playlistInteira)).absolutePath
        requisicao.addOption("-o", modelo)
        return requisicao
    }

    /**
     * Publica todos os arquivos prontos da pasta temporária.
     * Em playlist, a subpasta temporária vira subpasta pública própria.
     */
    private fun publicarArquivos(
        pastaTemp: File,
        pedido: Pedido
    ): List<MediaPublisher.Publicado> {
        if (!pastaTemp.exists()) return emptyList()
        val extensoes = if (pedido.tipo == MattFixLogic.TipoDownload.AUDIO) {
            setOf("mp3")
        } else {
            setOf("mp4", "m4v", "webm", "mkv", "mov")
        }
        val arquivos = pastaTemp.walkTopDown()
            .filter { it.isFile && it.length() > 0 }
            .filter { it.extension.lowercase() in extensoes }
            .filter { !it.name.endsWith(".part", ignoreCase = true) }
            .sortedBy { it.absolutePath }
            .toList()

        return arquivos.map { arquivo ->
            val pai = arquivo.parentFile
            val subpasta = if (pedido.playlistInteira && pai != null &&
                pai.absolutePath != pastaTemp.absolutePath
            ) {
                pai.name
            } else {
                null
            }
            MediaPublisher.publicar(this, arquivo, pedido.tipo, subpasta)
        }
    }

    private fun montarStatusProgresso(progresso: Float, etaSegundos: Long): String {
        val pct = progresso.toInt().coerceIn(0, 100)
        val eta = if (etaSegundos > 0) {
            " · tempo restante estimado: ${MattFixLogic.formatarEta(etaSegundos)}"
        } else {
            ""
        }
        return "Baixando… $pct%$eta"
    }

    // ---------------------------------------------------------------
    // Notificações / foreground
    // ---------------------------------------------------------------
    private fun criarCanais() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(
                CANAL_PROGRESSO,
                "Progresso do download",
                NotificationManager.IMPORTANCE_LOW
            ).apply { description = "Mostra o andamento do download do MattFix" }
        )
        manager.createNotificationChannel(
            NotificationChannel(
                CANAL_AVISOS,
                "Avisos do MattFix",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply { description = "Download concluído, erro e atualização do yt-dlp" }
        )
    }

    private fun intencaoAbrirApp(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun notificacaoProgresso(texto: String, progresso: Int?): Notification {
        val builder = NotificationCompat.Builder(this, CANAL_PROGRESSO)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setContentTitle("MattFix")
            .setContentText(texto)
            .setContentIntent(intencaoAbrirApp())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
        if (progresso == null) {
            builder.setProgress(0, 0, true)
        } else {
            builder.setProgress(100, progresso.coerceIn(0, 100), false)
        }
        return builder.build()
    }

    private fun iniciarForeground(texto: String, progresso: Int?) {
        val notificacao = notificacaoProgresso(texto, progresso)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    ID_NOTIFICACAO_PROGRESSO,
                    notificacao,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                )
            } else {
                startForeground(ID_NOTIFICACAO_PROGRESSO, notificacao)
            }
        } catch (_: Exception) {
            // Se o sistema recusar o foreground (ex.: restrição de início em
            // segundo plano), o trabalho continua na thread do serviço.
            try {
                startForeground(ID_NOTIFICACAO_PROGRESSO, notificacao)
            } catch (_: Exception) {
            }
        }
    }

    private fun atualizarNotificacaoProgresso(texto: String, progresso: Int) {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        try {
            manager.notify(ID_NOTIFICACAO_PROGRESSO, notificacaoProgresso(texto, progresso))
        } catch (_: Exception) {
        }
    }

    private fun notificarAviso(titulo: String, texto: String) {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val notificacao = NotificationCompat.Builder(this, CANAL_AVISOS)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setContentTitle(titulo)
            .setContentText(texto)
            .setStyle(NotificationCompat.BigTextStyle().bigText(texto))
            .setContentIntent(intencaoAbrirApp())
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        try {
            manager.notify(ID_NOTIFICACAO_AVISO, notificacao)
        } catch (_: Exception) {
        }
    }

    private fun encerrarForeground() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
        } catch (_: Exception) {
        }
    }

    private fun adquirirWakeLock(): PowerManager.WakeLock? {
        return try {
            val pm = getSystemService(PowerManager::class.java)
            pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MattFix::download")?.apply {
                setReferenceCounted(false)
                acquire(2 * 60 * 60 * 1000L) // no máximo 2 horas
            }
        } catch (_: Exception) {
            null
        }
    }
}
