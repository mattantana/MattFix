package com.matias.mattfix

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Histórico simples dos últimos downloads, guardado em SharedPreferences. */
object HistoryStore {

    private const val PREFS = "mattfix"
    private const val CHAVE = "historico"
    private const val MAXIMO = 20

    data class Item(
        val nome: String,
        val tipo: String,
        val status: String,
        val quandoMs: Long
    ) {
        fun linha(): String {
            val data = SimpleDateFormat("dd/MM HH:mm", Locale("pt", "BR")).format(Date(quandoMs))
            return "$status · $tipo · $data\n$nome"
        }
    }

    @Synchronized
    fun adicionar(context: Context, nome: String, tipo: String, status: String) {
        val itens = listar(context).toMutableList()
        itens.add(0, Item(nome, tipo, status, System.currentTimeMillis()))
        val cortados = itens.take(MAXIMO)
        val array = JSONArray()
        for (item in cortados) {
            array.put(
                JSONObject()
                    .put("nome", item.nome)
                    .put("tipo", item.tipo)
                    .put("status", item.status)
                    .put("quando", item.quandoMs)
            )
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(CHAVE, array.toString())
            .apply()
    }

    fun listar(context: Context): List<Item> {
        val bruto = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(CHAVE, null) ?: return emptyList()
        return try {
            val array = JSONArray(bruto)
            (0 until array.length()).map { i ->
                val obj = array.getJSONObject(i)
                Item(
                    nome = obj.optString("nome"),
                    tipo = obj.optString("tipo"),
                    status = obj.optString("status"),
                    quandoMs = obj.optLong("quando")
                )
            }
        } catch (e: Exception) {
            emptyList()
        }
    }
}
