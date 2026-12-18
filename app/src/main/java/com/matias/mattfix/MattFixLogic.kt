package com.matias.mattfix

import java.util.Locale

/**
 * Lógica pura do MattFix (sem Android), equivalente às regras do script 2.0.
 * Fica separada para poder ser testada em testes unitários na JVM.
 */
object MattFixLogic {

    enum class TipoDownload { AUDIO, VIDEO }

    // Índices dos Spinners da tela.
    // Áudio: 0 = melhor, 1 = equilibrada, 2 = menor arquivo.
    // Vídeo: 0 = melhor automática, 1 = até 1080p, 2 = até 720p, 3 = até 480p.

    private val URL_REGEX = Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE)

    /**
     * Extrai a primeira URL http/https de um texto qualquer
     * (por exemplo o texto inteiro de um compartilhamento).
     * Retorna null se não houver link válido.
     */
    fun extrairUrl(texto: String?): String? {
        if (texto.isNullOrBlank()) return null
        val match = URL_REGEX.find(texto) ?: return null
        var url = match.value
        // Remove pontuação que costuma vir grudada no fim do link.
        while (url.isNotEmpty() && url.last() in charArrayOf(')', ']', '}', '.', ',', ';')) {
            url = url.dropLast(1)
        }
        return url.takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }
    }

    /** True se o link parece ser de playlist (contém list=). */
    fun temPlaylist(url: String): Boolean = url.contains("list=", ignoreCase = true)

    /** Valor de --audio-quality do yt-dlp para cada opção da tela. */
    fun qualidadeAudio(indiceSpinner: Int): String = when (indiceSpinner) {
        0 -> "0"   // melhor possível
        2 -> "9"   // menor arquivo
        else -> "5" // equilibrada (padrão, igual ao script)
    }

    /** Seletor de formato (-f) do yt-dlp para cada opção de vídeo da tela. */
    fun seletorVideo(indiceSpinner: Int): String = when (indiceSpinner) {
        1 -> "bv*[height<=1080][ext=mp4]+ba[ext=m4a]/bv*[height<=1080]+ba/b[height<=1080][ext=mp4]/b[height<=1080]"
        2 -> "bv*[height<=720][ext=mp4]+ba[ext=m4a]/bv*[height<=720]+ba/b[height<=720][ext=mp4]/b[height<=720]"
        3 -> "bv*[height<=480][ext=mp4]+ba[ext=m4a]/bv*[height<=480]+ba/b[height<=480][ext=mp4]/b[height<=480]"
        else -> "bv*[ext=mp4]+ba[ext=m4a]/b[ext=mp4]/bv*+ba/b"
    }

    /** Modelo de nome de saída (-o), sem a pasta (a pasta entra separada). */
    fun modeloNome(playlistInteira: Boolean): String =
        if (playlistInteira) {
            "%(playlist_title)s/%(playlist_index)02d - %(title)s [%(id)s].%(ext)s"
        } else {
            "%(title)s [%(id)s].%(ext)s"
        }

    /**
     * Limpa um nome para virar um segmento de caminho seguro
     * (usado no nome da subpasta da playlist no MediaStore).
     */
    fun sanitizarSegmento(nome: String): String {
        val limpo = nome
            .replace(Regex("""[/\\:*?"<>|\u0000-\u001F]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .trim('.')
            .trim()
        val cortado = if (limpo.length > 80) limpo.take(80).trim() else limpo
        return cortado.ifBlank { "Playlist" }
    }

    /**
     * Dado um nome desejado e o conjunto de nomes já existentes na pasta,
     * devolve um nome livre, sem sobrescrever: "a.mp3", "a (1).mp3", ...
     */
    fun nomeUnico(nomeDesejado: String, existentes: Set<String>): String {
        if (nomeDesejado !in existentes) return nomeDesejado
        val ponto = nomeDesejado.lastIndexOf('.')
        val base = if (ponto > 0) nomeDesejado.substring(0, ponto) else nomeDesejado
        val extensao = if (ponto > 0) nomeDesejado.substring(ponto) else ""
        var i = 1
        while (true) {
            val candidato = "$base ($i)$extensao"
            if (candidato !in existentes) return candidato
            i++
        }
    }

    /**
     * Caminho relativo público de destino (RELATIVE_PATH do MediaStore):
     * áudio direto em "Music", vídeo direto em "Movies", sem subpasta
     * MattFix. Playlist inteira ganha subpasta própria com o nome dela,
     * direto dentro de Music/Movies: "Music/Nome da Playlist".
     */
    fun caminhoRelativo(tipo: TipoDownload, subpastaPlaylist: String?): String {
        val base = if (tipo == TipoDownload.AUDIO) "Music" else "Movies"
        return if (subpastaPlaylist.isNullOrBlank()) {
            base
        } else {
            "$base/${sanitizarSegmento(subpastaPlaylist)}"
        }
    }

    /**
     * Da lista de caminhos temporários candidatos a resíduo, devolve os
     * que podem ser apagados: todos, menos a pasta do download ativo
     * (se houver). Quem chama garante que não há tarefa em andamento
     * ou que a pasta ativa está registrada aqui.
     */
    fun selecionarResiduos(candidatos: List<String>, pastaAtiva: String?): List<String> =
        candidatos.filter { it != pastaAtiva }

    /** Formata bytes de forma legível: "512 B", "12,3 KB", "45,6 MB". */
    fun formatarBytes(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        val unidades = arrayOf("KB", "MB", "GB", "TB")
        var valor = bytes.toDouble()
        var indice = -1
        while (valor >= 1024 && indice < unidades.lastIndex) {
            valor /= 1024
            indice++
        }
        return String.format(Locale("pt", "BR"), "%.1f %s", valor, unidades[indice])
    }

    /** Linha de log da limpeza automática de resíduos. */
    fun mensagemLimpeza(bytesRemovidos: Long, itensRemovidos: Int): String =
        if (bytesRemovidos > 0) {
            "Limpeza automática: ${formatarBytes(bytesRemovidos)} de resíduos removidos."
        } else {
            "Limpeza automática: $itensRemovidos resíduo(s) temporário(s) removido(s)."
        }

    /** Formata segundos restantes como "1:23" ou "1:02:03". */
    fun formatarEta(segundos: Long): String {
        if (segundos < 0) return ""
        val h = segundos / 3600
        val m = (segundos % 3600) / 60
        val s = segundos % 60
        return if (h > 0) {
            "%d:%02d:%02d".format(h, m, s)
        } else {
            "%d:%02d".format(m, s)
        }
    }
}
