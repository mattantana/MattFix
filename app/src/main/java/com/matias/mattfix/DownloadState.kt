package com.matias.mattfix

import android.os.Handler
import android.os.Looper

/**
 * Estado compartilhado entre o DownloadService (quem trabalha) e a
 * MainActivity (quem mostra). Mesmo processo, sem IPC complicado.
 */
object DownloadState {

    data class Estado(
        val executando: Boolean = false,
        val atualizando: Boolean = false,
        val progresso: Float? = null,      // 0..100, null = indeterminado
        val etaSegundos: Long = -1,
        val status: String = "Pronto. Cole um link e toque em Baixar.",
        val log: List<String> = emptyList()
    )

    @Volatile
    var atual: Estado = Estado()
        private set

    private val ouvintes = mutableSetOf<(Estado) -> Unit>()
    private val mainHandler = Handler(Looper.getMainLooper())

    fun observar(ouvinte: (Estado) -> Unit) {
        synchronized(ouvintes) { ouvintes.add(ouvinte) }
        ouvinte(atual)
    }

    fun pararDeObservar(ouvinte: (Estado) -> Unit) {
        synchronized(ouvintes) { ouvintes.remove(ouvinte) }
    }

    fun atualizar(transformar: (Estado) -> Estado) {
        val novo: Estado
        synchronized(this) {
            novo = transformar(atual)
            atual = novo
        }
        val copia: List<(Estado) -> Unit>
        synchronized(ouvintes) { copia = ouvintes.toList() }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            copia.forEach { it(novo) }
        } else {
            mainHandler.post { copia.forEach { it(novo) } }
        }
    }

    fun acrescentarLog(linha: String) {
        val limpa = linha.trim()
        if (limpa.isEmpty()) return
        atualizar { estado ->
            estado.copy(log = (estado.log + limpa).takeLast(60))
        }
    }
}
