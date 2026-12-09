package br.com.meirihanzi

import android.content.Context
import androidx.compose.ui.graphics.Color
import org.json.JSONArray
import org.json.JSONObject
import java.text.Normalizer
import java.time.LocalDate
import java.util.Locale
import kotlin.math.abs

const val APP_NAME = "每日汉字"
enum class Mode(val label: String) { LEARN("Aprendizado"), GUESS("Desafio"), REVIEW("Revisão"), RANDOM("Aleatório") }
enum class Voice(val label: String) { BOLD("Debochada"), SOFT("Fofinha"), PLAIN("Séria") }
enum class Paper(val label: String, val bg: Long, val ink: Long, val mute: Long, val accent: Long, val tint: Long) {
    JADE("Jade", 0xFFEAECE2, 0xFF29483B, 0xFF536B5C, 0xFF9E3E2B, 0xFF647B6D),
    PAPER("Papel", 0xFFF4E9D5, 0xFF583B2E, 0xFF735746, 0xFF8D3D2B, 0xFF987963),
    NIGHT("Noturno", 0xFF171C24, 0xFFE5E9F0, 0xFFA2ACBD, 0xFFF29D86, 0xFFA2ACBD);
    val background get() = Color(bg)
    val foreground get() = Color(ink)
    val secondary get() = Color(mute)
    val highlight get() = Color(accent)
}

data class Character(
    val index: Int, val han: String, val pinyin: String, val answers: List<String>,
    val compound: List<String>, val example: String, val reading: String,
    val translation: String, val note: String
) {
    val meaning get() = answers.take(2).joinToString(" · ").replaceFirstChar { it.titlecase(Locale.forLanguageTag("pt-BR")) }
    val difficulty get() = when (index) { in 0..34 -> "Primeiros passos"; in 35..74 -> "Básico"; else -> "Básico em contexto" }
}

data class Options(
    val paper: Paper = Paper.JADE, val voice: Voice = Voice.BOLD, val mode: Mode = Mode.LEARN,
    val daily: Int = 5, val interval: Int = 30, val position: Int = 53, val size: Int = 100,
    val pinyin: Boolean = true, val translation: Boolean = true, val mix: Int = 50,
    val knownOnly: Boolean = false, val hour: Int = 21, val minute: Int = 0,
    val notifications: Boolean = true, val lock: Boolean = false, val speed: Int = 100,
    val animate: Boolean = true, val vibrate: Boolean = false, val ready: Boolean = false
) {
    fun write() = JSONObject().apply {
        put("paper", paper.name); put("voice", voice.name); put("mode", mode.name)
        put("daily", daily); put("interval", interval); put("position", position); put("size", size)
        put("pinyin", pinyin); put("translation", translation); put("mix", mix); put("knownOnly", knownOnly)
        put("hour", hour); put("minute", minute); put("notifications", notifications); put("lock", lock)
        put("speed", speed); put("animate", animate); put("vibrate", vibrate); put("ready", ready)
    }
    companion object {
        fun read(j: JSONObject) = Options(
            enumOr(j.optString("paper"), Paper.JADE), enumOr(j.optString("voice"), Voice.BOLD),
            enumOr(j.optString("mode"), Mode.LEARN), j.optInt("daily", 5).coerceIn(1, 15),
            j.optInt("interval", 30).coerceIn(15, 180), j.optInt("position", 53).coerceIn(36, 73),
            j.optInt("size", 100).coerceIn(65, 140), j.optBoolean("pinyin", true),
            j.optBoolean("translation", true), j.optInt("mix", 50).coerceIn(0, 100),
            j.optBoolean("knownOnly"), j.optInt("hour", 21).coerceIn(0, 23),
            j.optInt("minute", 0).coerceIn(0, 59), j.optBoolean("notifications", true),
            j.optBoolean("lock"), j.optInt("speed", 100).coerceIn(50, 120),
            j.optBoolean("animate", true), j.optBoolean("vibrate"), j.optBoolean("ready")
        )
    }
}

private inline fun <reified E : Enum<E>> enumOr(name: String, fallback: E) =
    enumValues<E>().find { it.name == name } ?: fallback

data class Slot(val id: String, val han: String, val quiz: Boolean, val lesson: List<String>, val review: Boolean)
data class Attempt(val id: String, val han: String, val time: Long, val answer: String, val status: String, val familiar: Boolean) {
    val correct get() = status == "correct"
    val skipped get() = status == "skip"
}
data class Progress(val first: Long, val last: Long, val due: Long, val stage: Int, val star: Boolean)
data class DayStats(val entries: List<Attempt>, val new: Int, val reviewed: Int) {
    val guesses get() = entries.filterNot { it.familiar }
    val reviews get() = entries.filter { it.familiar }
    val answered get() = entries.filterNot { it.skipped }
    val errors get() = answered.count { !it.correct }
}

fun percentage(list: List<Attempt>): Int? {
    val answered = list.filterNot { it.skipped }
    return if (answered.isEmpty()) null else (100.0 * answered.count { it.correct } / answered.size).toInt()
}
fun today() = LocalDate.now().toEpochDay()

object Answers {
    fun normalize(text: String): String = Normalizer.normalize(text.trim().lowercase(Locale.ROOT), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").replace(Regex("[^\\p{L}\\p{N} ]"), " ")
        .trim().replace(Regex("\\s+"), " ")

    fun accepts(input: String, accepted: List<String>, otherMeanings: Set<String> = emptySet()): Boolean {
        val guess = normalize(input)
        val valid = accepted.map(::normalize)
        if (guess in valid) return true
        if (guess.length < 5 || guess in otherMeanings) return false
        return valid.any { word ->
            word.length >= 5 && guess.count { it == ' ' } == word.count { it == ' ' } &&
                oneEdit(guess, word)
        }
    }

    private fun oneEdit(a: String, b: String): Boolean {
        if (abs(a.length - b.length) > 1) return false
        val first = a.indices.firstOrNull { it >= b.length || a[it] != b[it] } ?: minOf(a.length, b.length)
        if (a.length > b.length) return a.drop(first + 1) == b.drop(first)
        if (b.length > a.length) return b.drop(first + 1) == a.drop(first)
        if (first == a.length) return true
        val swapped = first + 1 < a.length && a[first] == b[first + 1] && a[first + 1] == b[first] &&
            a.drop(first + 2) == b.drop(first + 2)
        return swapped || a.drop(first + 1) == b.drop(first + 1)
    }
}

object Schedule {
    private val spacing = listOf(1, 2, 4, 7, 14, 30, 60)
    fun next(stage: Int, success: Boolean, day: Long): Pair<Int, Long> {
        val level = if (success) (stage + 1).coerceIn(1, spacing.size) else 0
        return level to (day + if (level == 0) 1 else spacing[level - 1])
    }
}

class Study private constructor(private val context: Context) {
    private val prefs = context.getSharedPreferences("study_v1", Context.MODE_PRIVATE)
    val cards = context.assets.open("hanzi.txt").bufferedReader().useLines { lines ->
        lines.filter { it.isNotBlank() }.mapIndexed { i, row ->
            val v = row.split('|')
            Character(i, v[0], v[1], v[2].split(';'), v[3].split('·'), v[4], v[5], v[6], v[7])
        }.toList()
    }
    private val index = cards.associateBy { it.han }
    private val meanings = cards.flatMap { it.answers }.map(Answers::normalize).toSet()
    fun card(han: String) = index[han] ?: cards.first()

    private fun read(key: String) = JSONObject(prefs.getString(key, "{}") ?: "{}")
    private fun write(key: String, json: JSONObject) = prefs.edit().putString(key, json.toString()).commit()
    @Synchronized fun options() = Options.read(read("options"))
    @Synchronized fun configure(options: Options) {
        val previous = options()
        val editor = prefs.edit().putString("options", options.write().toString())
        if (previous.mode != options.mode || previous.knownOnly != options.knownOnly || previous.mix != options.mix) {
            editor.remove("slot")
        }
        editor.commit()
    }
    private fun unpack(j: JSONObject) = Progress(j.optLong("first", -1L), j.optLong("last", -1L),
        j.optLong("due", -1L), j.optInt("stage"), j.optBoolean("star"))
    @Synchronized fun progress(): Map<String, Progress> = read("progress").let { all ->
        all.keys().asSequence().associateWith { unpack(all.getJSONObject(it)) }
    }

    @Synchronized fun mark(han: String, success: Boolean? = null, favorite: Boolean? = null) {
        if (han !in index) return
        val editor = prefs.edit()
        stageProgress(editor, han, success, favorite)
        editor.commit()
    }

    private fun stageProgress(editor: android.content.SharedPreferences.Editor, han: String, success: Boolean?, favorite: Boolean?) {
        val all = read("progress")
        val entry = all.optJSONObject(han) ?: JSONObject()
        val old = unpack(entry)
        val now = today()
        if (favorite != null) entry.put("star", favorite)
        else {
            if (old.first < 0) {
                entry.put("first", now)
                entry.put("due", now + 1)
            }
            if (success != null) {
                val canAdvance = old.last != now || entry.optLong("rated", -1) != now
                if (canAdvance || !success) {
                    val (stage, due) = Schedule.next(old.stage, success, now)
                    entry.put("stage", stage).put("due", due).put("rated", now)
                }
            }
            entry.put("last", now)
        }
        all.put(han, entry)
        val days = read("days")
        if (favorite == null) {
            val record = days.optJSONObject(now.toString()) ?: JSONObject()
            record.put(han, old.first < 0 || record.optBoolean(han))
            days.put(now.toString(), record)
        }
        editor.putString("progress", all.toString()).putString("days", days.toString())
    }

    @Synchronized fun lesson(): List<Character> {
        val day = today()
        val options = options()
        val saved = read("lesson")
        val existing = if (saved.optLong("day") == day) saved.optString("chars").map { it.toString() } else emptyList()
        val known = progress()
        val new = cards.filter { (known[it.han]?.first ?: -1) < 0 && it.han !in existing }.map { it.han }
        val list = (existing + new.take((options.daily - existing.size).coerceAtLeast(0))).ifEmpty {
            cards.filter { (known[it.han]?.first ?: -1) >= 0 }.sortedBy { known[it.han]?.due }
                .take(options.daily).map { it.han }
        }
        write("lesson", JSONObject().put("day", day).put("chars", list.joinToString("")))
        return list.take(options.daily).map(::card)
    }

    @Synchronized fun due(): List<Character> {
        val p = progress()
        return cards.filter { p[it.han]?.let { entry -> entry.first >= 0 && entry.due <= today() } == true }
            .sortedWith(compareBy({ p[it.han]?.stage }, { p[it.han]?.due }))
    }

    @Synchronized fun slot(rotate: Boolean = false, direct: Character? = null, challenge: Boolean? = null): Slot {
        val old = read("slot")
        val d = today()
        if (!rotate && direct == null && challenge == null && old.optLong("day") == d && old.optString("han") in index) {
            return Slot(old.getString("id"), old.getString("han"), old.optBoolean("quiz"), old.optString("lesson")
                .map { it.toString() }, old.optBoolean("review"))
        }
        val options = options()
        val lesson = lesson().map { it.han }
        val known = progress().filterValues { it.first >= 0 }
        val due = due()
        val mode = if (challenge != null) (if (challenge) Mode.GUESS else Mode.LEARN) else options.mode
        val pool = when (mode) {
            Mode.LEARN -> lesson
            Mode.REVIEW -> due.map { it.han }.ifEmpty { known.keys.toList() }.ifEmpty { lesson }
            Mode.GUESS -> (due.map { it.han } + lesson).distinct()
            Mode.RANDOM -> if (options.knownOnly) known.keys.toList().ifEmpty { lesson } else (lesson + known.keys).distinct()
        }.ifEmpty { cards.take(1).map { it.han } }
        val sameDay = old.optLong("day", -1L) == d
        val previous = if (sameDay) old.optString("han") else ""
        val position = pool.indexOf(previous)
        val han = direct?.han ?: if (mode == Mode.RANDOM) pool.filterNot { it == previous }.randomOrNull() ?: pool.first()
            else pool[(position + 1) % pool.size]
        val quiz = challenge ?: when (mode) {
            Mode.GUESS -> true
            Mode.RANDOM -> (0..99).random() < options.mix
            else -> false
        }
        val id = java.util.UUID.randomUUID().toString()
        write("slot", JSONObject().put("day", d).put("id", id).put("han", han).put("quiz", quiz)
            .put("review", mode == Mode.REVIEW).put("lesson", lesson.joinToString("")))
        return Slot(id, han, quiz, lesson, mode == Mode.REVIEW)
    }

    @Synchronized fun lookupSlot(id: String): Slot? = read("lockSlots").optJSONObject(id)?.let {
        Slot(id, it.getString("han"), it.optBoolean("quiz"), emptyList(), false)
    }

    @Synchronized fun pinLockSlot(s: Slot) {
        val pins = read("lockSlots")
        pins.put(s.id, JSONObject().put("han", s.han).put("quiz", s.quiz).put("time", System.currentTimeMillis()))
        val ids = pins.keys().asSequence().toList().sortedByDescending { pins.getJSONObject(it).optLong("time") }
        ids.drop(20).forEach { pins.remove(it) }
        write("lockSlots", pins)
    }

    private fun unpackAttempt(id: String, j: JSONObject) = Attempt(id, j.getString("han"), j.getLong("time"),
        j.optString("answer"), j.getString("status"), j.optBoolean("familiar"))
    @Synchronized fun attempt(id: String) = read("attempts").optJSONObject(id)?.let { unpackAttempt(id, it) }
    @Synchronized fun attempts(): List<Attempt> = read("attempts").let { a ->
        a.keys().asSequence().map { unpackAttempt(it, a.getJSONObject(it)) }.sortedByDescending { it.time }.toList()
    }

    @Synchronized fun answer(s: Slot, guess: String?, pinned: Boolean = false): Attempt? {
        if (!s.quiz || (guess != null && guess.isBlank())) return null
        val active = read("slot").optString("id") == s.id
        if (!active && (!pinned || lookupSlot(s.id)?.han != s.han)) return null
        attempt(s.id)?.let { return it }
        val t = System.currentTimeMillis()
        val known = (progress()[s.han]?.first ?: -1) >= 0
        val status = when {
            guess == null -> "skip"
            Answers.accepts(guess, card(s.han).answers, meanings) -> "correct"
            else -> "wrong"
        }
        val value = JSONObject().put("han", s.han).put("time", t).put("answer", guess.orEmpty().take(130))
            .put("status", status).put("familiar", known)
        val all = read("attempts").put(s.id, value)
        val editor = prefs.edit().putString("attempts", all.toString())
        stageProgress(editor, s.han, if (known) status == "correct" else null, null)
        editor.commit()
        return unpackAttempt(s.id, value)
    }

    @Synchronized fun days(): List<Long> = (read("days").keys().asSequence().mapNotNull { it.toLongOrNull() }.toList() +
        attempts().map { dayOf(it.time) }).distinct().sorted()
    @Synchronized fun stats(start: Long, end: Long = start): DayStats {
        val log = read("days")
        val new = mutableSetOf<String>()
        val reviewed = mutableSetOf<String>()
        for (day in start..end) {
            val j = log.optJSONObject(day.toString()) ?: continue
            j.keys().forEach { if (j.getBoolean(it)) new.add(it) else reviewed.add(it) }
        }
        return DayStats(attempts().filter { dayOf(it.time) in start..end }, new.size, reviewed.size)
    }
    @Synchronized fun claimReport(day: Long): Boolean {
        if (prefs.getLong("report", -1) == day) return false
        prefs.edit().putLong("report", day).commit()
        return true
    }
    @Synchronized fun backup() = JSONObject().put("version", 1).put("progress", read("progress"))
        .put("days", read("days")).put("attempts", read("attempts")).toString(2)

    @Synchronized fun import(raw: String) {
        require(raw.length <= 6_000_000)
        val root = JSONObject(raw)
        require(root.optInt("version") == 1)
        val p = root.getJSONObject("progress")
        val days = root.getJSONObject("days")
        val attempts = root.getJSONObject("attempts")
        p.keys().forEach { h ->
            require(h in index)
            val value = unpack(p.getJSONObject(h))
            require(value.stage in 0..7 && value.first in -1..today() && value.last in -1..today() && value.due in -1..(today() + 365))
        }
        days.keys().forEach { day ->
            require(day.toLong() in 18000..today())
            val row = days.getJSONObject(day)
            row.keys().forEach { require(it in index); row.getBoolean(it) }
        }
        attempts.keys().forEach { id ->
            val a = unpackAttempt(id, attempts.getJSONObject(id))
            require(a.han in index && a.status in setOf("correct", "wrong", "skip") &&
                a.time in 0..(System.currentTimeMillis() + 60_000))
        }
        fun merge(local: JSONObject, imported: JSONObject): JSONObject {
            imported.keys().forEach { id -> if (!local.has(id)) local.put(id, imported.getJSONObject(id)) }
            return local
        }
        val localDays = read("days")
        days.keys().forEach { day ->
            val incoming = days.getJSONObject(day)
            val dest = localDays.optJSONObject(day) ?: JSONObject()
            incoming.keys().forEach { han -> dest.put(han, incoming.getBoolean(han) || dest.optBoolean(han)) }
            localDays.put(day, dest)
        }
        val localProgress = read("progress")
        p.keys().forEach { han ->
            val incoming = p.getJSONObject(han)
            val local = localProgress.optJSONObject(han)
            val choice = if (local == null || incoming.optLong("last", -1) > local.optLong("last", -1)) incoming else local
            val first = listOfNotNull(local?.optLong("first", -1), incoming.optLong("first", -1)).filter { it >= 0 }.minOrNull()
            if (first != null) choice.put("first", first)
            choice.put("star", incoming.optBoolean("star") || local?.optBoolean("star") == true)
            localProgress.put(han, choice)
        }
        prefs.edit().putString("progress", localProgress.toString())
            .putString("days", localDays.toString()).putString("attempts", merge(read("attempts"), attempts).toString()).commit()
    }

    companion object {
        @Volatile private var instance: Study? = null
        fun from(context: Context): Study = instance ?: synchronized(this) {
            instance ?: Study(context.applicationContext).also { instance = it }
        }
    }
}

fun dayOf(time: Long) = java.time.Instant.ofEpochMilli(time).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toEpochDay()
fun streak(days: List<Long>, now: Long = today()): Pair<Int, Int> {
    var run = 0
    var record = 0
    var previous = Long.MIN_VALUE
    for (day in days.distinct().sorted()) {
        run = if (day == previous + 1) run + 1 else 1
        record = maxOf(record, run)
        previous = day
    }
    return (if (previous >= now - 1) run else 0) to record
}
