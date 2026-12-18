package com.matias.mattfix

import android.content.Context
import java.io.File

/**
 * Limpeza automática de resíduos temporários do MattFix.
 *
 * Cada download trabalha numa pasta temporária própria em
 * filesDir/mattfix-downloads/<timestamp>, apagada ao terminar (sucesso,
 * erro ou cancelamento). Se o app for morto ou o celular reiniciar no
 * meio de um download, essa pasta fica órfã. Esta limpeza apaga essas
 * pastas órfãs e o conteúdo do cacheDir do próprio app (área temporária
 * do motor yt-dlp/FFmpeg), sem nunca tocar em:
 * - MP3/MP4 já publicados em Music/Movies;
 * - histórico local;
 * - motor/yt-dlp atualizado em noBackupFilesDir.
 *
 * Proteção contra corrida: uma trava única serializa limpeza e registro
 * da pasta temporária ativa. A limpeza ao abrir o app só roda se não
 * houver tarefa em andamento (rechecado já com a trava na mão) e nunca
 * apaga a pasta registrada como ativa.
 */
object LimpezaResiduos {

    data class Resultado(val bytesRemovidos: Long, val itensRemovidos: Int)

    private val trava = Any()

    /** Caminho canônico da pasta temporária do download em andamento. */
    @Volatile
    private var pastaAtiva: String? = null

    /** O serviço registra a pasta do download antes de criá-la. */
    fun registrarPastaAtiva(pasta: File) {
        synchronized(trava) {
            pastaAtiva = caminhoCanonico(pasta)
        }
    }

    /** Libera o registro ao fim do download (a pasta já foi apagada). */
    fun liberarPastaAtiva(pasta: File) {
        synchronized(trava) {
            if (pastaAtiva == caminhoCanonico(pasta)) {
                pastaAtiva = null
            }
        }
    }

    /**
     * Limpeza ao abrir o app: só se não houver download/atualização em
     * andamento. Retorna null se pulou por estar ocupado.
     * Registra no log da tela se removeu algo.
     */
    fun limparSeOcioso(context: Context): Resultado? {
        synchronized(trava) {
            // Recheca já com a trava: uma tarefa pode ter começado
            // entre a decisão de limpar e a aquisição da trava.
            if (DownloadState.atual.executando) return null
            val resultado = limparInterno(context)
            registrarNoLog(resultado)
            return resultado
        }
    }

    /**
     * Limpeza antes de iniciar um download/atualização, chamada pelo
     * serviço já com a tarefa reservada (ocupado via compareAndSet, sem
     * outra tarefa concorrente e ainda sem pasta temporária ativa).
     * Não registra no log: quem chama mostra a mensagem depois de
     * montar o log inicial da tarefa, para ela não ser sobrescrita.
     */
    fun limparAntesDaTarefa(context: Context): Resultado {
        synchronized(trava) {
            return limparInterno(context)
        }
    }

    fun registrarNoLog(resultado: Resultado) {
        if (resultado.itensRemovidos > 0) {
            DownloadState.acrescentarLog(
                MattFixLogic.mensagemLimpeza(
                    resultado.bytesRemovidos,
                    resultado.itensRemovidos
                )
            )
        }
    }

    /** Deve ser chamado com [trava] adquirida. */
    private fun limparInterno(context: Context): Resultado {
        val candidatos = mutableListOf<File>()
        val baseDownloads = File(context.filesDir, "mattfix-downloads")
        baseDownloads.listFiles()?.let { candidatos.addAll(it) }
        // cacheDir é a área temporária do próprio app (TMPDIR do motor);
        // com nenhuma tarefa rodando, o conteúdo dele é resíduo seguro.
        context.cacheDir.listFiles()?.let { candidatos.addAll(it) }

        // Snapshot dos caminhos, excluindo a pasta do download ativo.
        val porCaminho = candidatos.associateBy { caminhoCanonico(it) }
        val selecionados = MattFixLogic.selecionarResiduos(
            porCaminho.keys.toList(),
            pastaAtiva
        )

        var bytesRemovidos = 0L
        var itensRemovidos = 0
        for (caminho in selecionados) {
            val arquivo = porCaminho[caminho] ?: continue
            val antes = tamanhoTotal(arquivo)
            val apagou = try {
                arquivo.deleteRecursively()
            } catch (_: Exception) {
                false
            }
            val depois = if (arquivo.exists()) tamanhoTotal(arquivo) else 0L
            val removidos = (antes - depois).coerceAtLeast(0L)
            if (apagou || removidos > 0) {
                bytesRemovidos += removidos
                itensRemovidos++
            }
        }

        // Se a base ficou vazia, remove a própria pasta também.
        try {
            if (baseDownloads.isDirectory && baseDownloads.list().isNullOrEmpty()) {
                baseDownloads.delete()
            }
        } catch (_: Exception) {
        }

        return Resultado(bytesRemovidos, itensRemovidos)
    }

    private fun tamanhoTotal(arquivo: File): Long = try {
        if (arquivo.isFile) {
            arquivo.length()
        } else {
            arquivo.walkTopDown()
                .filter { it.isFile }
                .sumOf { it.length() }
        }
    } catch (_: Exception) {
        0L
    }

    private fun caminhoCanonico(arquivo: File): String = try {
        arquivo.canonicalPath
    } catch (_: Exception) {
        arquivo.absolutePath
    }
}
