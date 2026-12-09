package br.com.meirihanzi

import android.content.Context
import java.util.Locale

class Messages(context: Context) {
    private val lines = mutableMapOf<String, MutableList<String>>()
    init {
        var key = ""
        context.assets.open("humor.txt").bufferedReader().useLines { source ->
            source.filter(String::isNotBlank).forEach { line ->
                if (line.startsWith("[")) key = line.trim('[', ']')
                else lines.getOrPut(key) { mutableListOf() }.add(line)
            }
        }
    }
    private fun pick(key: String, seed: Int) = lines.getValue(key).let { it[Math.floorMod(seed, it.size)] }

    fun prompt(voice: Voice, seed: Int) = when (voice) {
        Voice.BOLD -> pick("encourage", seed)
        Voice.SOFT -> listOf("O que esse caractere quer dizer?", "Uma descoberta por vez 💚", "Vai no seu tempo. Qual é seu palpite?")[Math.floorMod(seed, 3)]
        Voice.PLAIN -> "Digite o significado em português."
    }

    fun feedback(voice: Voice, attempt: Attempt): String {
        if (attempt.skipped) return when (voice) {
            Voice.BOLD -> "Mistério resolvido. Bora guardar o significado?"
            Voice.SOFT -> "Agora você tem mais um significado para descobrir. 💚"
            Voice.PLAIN -> "Resposta revelada."
        }
        if (!attempt.familiar && !attempt.correct) return when (voice) {
            Voice.BOLD -> "Plot twist do dia. Esse caractere é novo no elenco."
            Voice.SOFT -> "Era novo! Agora vocês já se conhecem. 💚"
            Voice.PLAIN -> "Este era um caractere inédito. Veja o significado."
        }
        return when (voice) {
            Voice.BOLD -> pick(if (attempt.correct) "correct" else "wrong", attempt.id.hashCode())
            Voice.SOFT -> if (attempt.correct) "Você acertou! Que bonito ver sua evolução. 💚" else "Tudo bem errar. Leia a resposta e pratique no seu tempo."
            Voice.PLAIN -> if (attempt.correct) "Resposta correta." else "Resposta incorreta. Consulte a explicação."
        }
    }

    fun report(voice: Voice, stats: DayStats, day: Long): String {
        val accuracy = percentage(stats.reviews)
        val active = stats.entries.isNotEmpty() || stats.new + stats.reviewed > 0
        return when (voice) {
            Voice.BOLD -> if (!active) pick("idle", day.toInt()) else if (accuracy == null) pick("encourage", day.toInt())
            else pick("daily${band(accuracy)}", day.toInt())
            Voice.SOFT -> when {
                !active -> "Hora de descansar. Quando quiser voltar, tem um caractere esperando."
                accuracy == null -> "Que bom que você estudou hoje! 💚"
                accuracy >= 60 -> "Sua memória brilhou hoje. Celebre cada acerto! 💚"
                else -> "Você apareceu e praticou. A memória cresce com o tempo. 💚"
            }
            Voice.PLAIN -> when {
                !active -> "Dia sem atividade registrada."
                accuracy == null -> "Atividade registrada. Nenhuma tentativa de memorização pontuada."
                else -> String.format(Locale.forLanguageTag("pt-BR"), "Aproveitamento de memorização: %d%%.", accuracy)
            }
        }
    }
    private fun band(percent: Int) = when (percent) {
        0 -> 0
        in 1..29 -> 1
        in 30..59 -> 2
        in 60..89 -> 3
        in 90..99 -> 4
        else -> 5
    }
}
