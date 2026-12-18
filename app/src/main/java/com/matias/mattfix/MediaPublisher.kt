package com.matias.mattfix

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/**
 * Publica arquivos baixados nas pastas públicas Music/Movies respeitando
 * o scoped storage: no Android 10+ usa MediaStore com RELATIVE_PATH
 * (Music ou Movies, direto na raiz; playlist em Music/<playlist> ou
 * Movies/<playlist>), sem pedir
 * MANAGE_EXTERNAL_STORAGE. No Android 8/9 copia direto para a pasta
 * pública (requer WRITE_EXTERNAL_STORAGE, pedida só nessas versões).
 */
object MediaPublisher {

    data class Publicado(val nomeFinal: String, val caminhoPublico: String)

    /**
     * Publica [arquivo] (baixado numa pasta temporária do app).
     * [subpasta] é o nome da playlist, ou null para item avulso.
     * Não sobrescreve arquivo existente: renomeia para "nome (1).ext".
     */
    fun publicar(
        context: Context,
        arquivo: File,
        tipo: MattFixLogic.TipoDownload,
        subpasta: String?
    ): Publicado {
        // Direto na raiz pública: Music (áudio) ou Movies (vídeo).
        // Playlist inteira: subpasta com o nome dela dentro da raiz.
        val relativo = MattFixLogic.caminhoRelativo(tipo, subpasta)
        val mime = mimeDe(arquivo)

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            publicarViaMediaStore(context, arquivo, tipo, relativo, mime)
        } else {
            publicarDireto(arquivo, relativo)
        }
    }

    private fun publicarViaMediaStore(
        context: Context,
        arquivo: File,
        tipo: MattFixLogic.TipoDownload,
        relativo: String,
        mime: String
    ): Publicado {
        val resolver = context.contentResolver
        val colecao: Uri = if (tipo == MattFixLogic.TipoDownload.AUDIO) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        }

        val nomeFinal = MattFixLogic.nomeUnico(
            arquivo.name,
            nomesExistentes(context, colecao, relativo)
        )

        val valores = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, nomeFinal)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, relativo)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(colecao, valores)
            ?: throw IllegalStateException("O Android recusou criar o arquivo em $relativo")

        try {
            resolver.openOutputStream(uri)?.use { saida ->
                FileInputStream(arquivo).use { entrada -> entrada.copyTo(saida, 128 * 1024) }
            } ?: throw IllegalStateException("Não consegui abrir $nomeFinal para escrita")

            val liberar = ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }
            resolver.update(uri, liberar, null, null)
        } catch (e: Exception) {
            try {
                resolver.delete(uri, null, null)
            } catch (_: Exception) {
                // melhor esforço: não deixar arquivo pendente fantasma
            }
            throw e
        }
        return Publicado(nomeFinal, "$relativo/$nomeFinal")
    }

    /** Nomes já visíveis para o app naquela pasta (para não sobrescrever). */
    private fun nomesExistentes(context: Context, colecao: Uri, relativo: String): Set<String> {
        val nomes = mutableSetOf<String>()
        try {
            context.contentResolver.query(
                colecao,
                arrayOf(MediaStore.MediaColumns.DISPLAY_NAME),
                "(${MediaStore.MediaColumns.RELATIVE_PATH} = ? OR " +
                    "${MediaStore.MediaColumns.RELATIVE_PATH} = ?)",
                arrayOf("$relativo/", relativo),
                null
            )?.use { cursor ->
                val idx = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                while (idx >= 0 && cursor.moveToNext()) {
                    cursor.getString(idx)?.let { nomes.add(it) }
                }
            }
        } catch (_: Exception) {
            // Sem permissão de leitura a consulta pode vir vazia; nesse caso
            // o próprio MediaStore renomeia duplicados ao inserir.
        }
        return nomes
    }

    @Suppress("DEPRECATION")
    private fun publicarDireto(arquivo: File, relativo: String): Publicado {
        val destinoDir = File(Environment.getExternalStorageDirectory(), relativo)
        if (!destinoDir.exists()) destinoDir.mkdirs()
        val existentes = destinoDir.list()?.toSet() ?: emptySet()
        val nomeFinal = MattFixLogic.nomeUnico(arquivo.name, existentes)
        val destino = File(destinoDir, nomeFinal)
        FileInputStream(arquivo).use { entrada ->
            FileOutputStream(destino).use { saida -> entrada.copyTo(saida, 128 * 1024) }
        }
        return Publicado(nomeFinal, "$relativo/$nomeFinal")
    }

    private fun mimeDe(arquivo: File): String = when (arquivo.extension.lowercase()) {
        "mp3" -> "audio/mpeg"
        "m4a" -> "audio/mp4"
        "ogg", "opus" -> "audio/ogg"
        "mp4", "m4v" -> "video/mp4"
        "webm" -> "video/webm"
        "mkv" -> "video/x-matroska"
        "mov" -> "video/quicktime"
        else -> "application/octet-stream"
    }
}
