package br.com.meirihanzi

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.PathParser
import kotlinx.coroutines.delay
import org.json.JSONObject
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
internal fun Writing(card: Character, options: Options, p: Paper, audio: (String, Boolean) -> Unit) {
    val context = LocalContext.current
    val data = remember(card.han) {
        context.assets.open("strokes/${card.han}.json").bufferedReader().use { JSONObject(it.readText()) }
    }
    val outlines = remember(data) {
        data.getJSONArray("strokes").let { source ->
            (0 until source.length()).map { i ->
                val native = PathParser.createPathFromPathData(source.getString(i))
                val path = Path()
                path.asAndroidPath().set(native)
                path
            }
        }
    }
    val starts = remember(data) {
        data.getJSONArray("medians").let { source ->
            (0 until source.length()).map { i ->
                val first = source.getJSONArray(i).getJSONArray(0)
                Offset(first.getDouble(0).toFloat(), first.getDouble(1).toFloat())
            }
        }
    }
    var visible by remember(card.han) { mutableIntStateOf(outlines.size) }
    var animation by remember(card.han) { mutableIntStateOf(0) }
    var guide by remember { mutableStateOf(true) }
    val drawn = remember(card.han) { mutableStateListOf<List<Offset>>() }
    var pending by remember(card.han) { mutableStateOf<List<Offset>>(emptyList()) }
    LaunchedEffect(animation) {
        if (animation > 0 && options.animate) {
            visible = 0
            repeat(outlines.size) { delay(490); visible++ }
        }
    }
    Header("Prática de escrita", "${outlines.size} traços · ${card.pinyin}", p)
    Text("Observe a ordem dos traços e desenhe por cima da guia.", color = p.secondary)
    AudioButtons(card.han, p, audio)
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val side = maxWidth.coerceAtMost(470.dp)
        Canvas(Modifier.size(side).clip(RoundedCornerShape(13.dp))
            .background(p.foreground.copy(alpha = .06f)).semantics { contentDescription = "Área para desenhar o caractere com o dedo" }
            .pointerInput(card.han) {
                detectDragGestures(
                    onDragStart = { pending = listOf(it) },
                    onDragEnd = { if (pending.isNotEmpty()) drawn.add(pending); pending = emptyList() },
                    onDragCancel = { pending = emptyList() }
                ) { change, _ ->
                    change.consume()
                    if (pending.size < 2000) pending = pending + change.position
                }
            }) {
            val mid = size.width / 2
            val grid = p.foreground.copy(alpha = .15f)
            drawLine(grid, Offset(mid, 0f), Offset(mid, size.height), strokeWidth = 1.dp.toPx())
            drawLine(grid, Offset(0f, mid), Offset(size.width, mid), strokeWidth = 1.dp.toPx())
            if (guide) {
                val factor = size.width * .82f / 1024f
                val margin = size.width * .09f
                val baseline = margin + 900f * factor
                withTransform({ translate(margin, baseline); scale(factor, -factor, Offset.Zero) }) {
                    outlines.forEachIndexed { i, path ->
                        val color = if (animation == 0 || !options.animate) p.foreground.copy(alpha = .19f)
                            else if (i < visible) p.foreground.copy(alpha = .68f) else p.foreground.copy(alpha = .08f)
                        drawPath(path, color)
                    }
                }
                val ink = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    color = p.accent.toInt()
                    textSize = 13.sp.toPx()
                    textAlign = android.graphics.Paint.Align.CENTER
                    typeface = android.graphics.Typeface.DEFAULT_BOLD
                }
                starts.forEachIndexed { i, point ->
                    val center = Offset(margin + point.x * factor, baseline - point.y * factor)
                    drawCircle(p.background, 9.dp.toPx(), center)
                    drawContext.canvas.nativeCanvas.drawText("${i + 1}", center.x, center.y + 4.dp.toPx(), ink)
                }
            }
            (drawn + listOf(pending)).forEach { points ->
                if (points.size == 1) drawCircle(p.foreground, 2.dp.toPx(), points[0])
                points.zipWithNext().forEach { (a, b) -> drawLine(p.foreground, a, b, strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round) }
            }
        }
    }
    Space(14)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Secondary("Limpar", p, Modifier.weight(1f)) { drawn.clear(); pending = emptyList() }
        Secondary(if (guide) "Ocultar guia" else "Mostrar guia", p, Modifier.weight(1f)) { guide = !guide }
    }
    if (options.animate) {
        Space(8)
        Primary("Animar a ordem", p) { guide = true; animation++ }
    }
    Space(10)
    Text("Use a guia para comparar seus traços visualmente.", color = p.secondary, fontSize = 13.sp)
}

@Composable
internal fun ProgressScreen(p: Paper, study: Study, learned: Map<String, Progress>, revision: Int, go: (String) -> Unit) {
    val known = learned.values.count { it.first >= 0 }
    val mastered = learned.values.count { it.stage >= 4 }
    val due = remember(revision) { study.due().size }
    val attempts = remember(revision) { study.attempts() }
    val days = remember(revision) { study.days() }
    val (current, best) = streak(days)
    val xp = known * 5 + attempts.count { it.correct } * 10 + days.size * 3
    val level = xp / 80 + 1
    val titles = listOf("Turista perdida", "Aprendiz de caracteres", "Diva do pinyin", "Sobrevivente dos quatro tons",
        "Chinesa em treinamento", "Lenda dos caracteres", "Pesadelo do HSK")
    Header("Seu progresso", "Nível $level · $xp XP", p)
    Text(titles[(level - 1).coerceAtMost(titles.lastIndex)], fontFamily = Editorial, fontSize = 25.sp, color = p.highlight)
    Space(12)
    LinearProgressIndicator(progress = { xp % 80 / 80f }, modifier = Modifier.fillMaxWidth(), color = p.foreground,
        trackColor = p.foreground.copy(alpha = .12f))
    Space(15)
    MetricRow(p, "$known/${study.cards.size}" to "Estudados", "$mastered" to "Dominados", "$due" to "Para revisar")
    MetricRow(p, "$current" to "Dias seguidos", "$best" to "Recorde", "${learned.values.count { it.star }}" to "Favoritos")
    Space(12)
    val right = attempts.count { it.correct }
    val wrong = attempts.count { !it.correct && !it.skipped }
    val skipped = attempts.count { it.skipped }
    MetricRow(p, "${attempts.size}" to "Desafios", "$right" to "Acertos", "$wrong" to "Erros")
    Text("Aproveitamento geral  ·  ${fraction(attempts)}", color = p.secondary, fontSize = 13.sp)
    if (skipped > 0) Text("$skipped revelados sem palpite", color = p.secondary, fontSize = 13.sp)
    Space(12)
    val now = today()
    Section("Memorização e palpites", p)
    listOf("Hoje" to 1L, "Últimos 7 dias" to 7L, "Últimos 30 dias" to 30L).forEach { (label, window) ->
        val stats = remember(revision, window, now) { study.stats(now - window + 1, now) }
        Text(label, fontWeight = FontWeight.SemiBold)
        Text("Memorização ${fraction(stats.reviews)}  ·  Inéditos ${fraction(stats.guesses)}", color = p.secondary, fontSize = 13.sp)
        Space(10)
    }
    Chart(p, study, revision)
    Space(13)
    SettingLink("Relatório diário", p) { go("report") }
    SettingLink("Histórico de desafios", p) { go("history") }
    SettingLink("Conquistas", p) { go("achievements") }
}

private fun fraction(attempts: List<Attempt>): String {
    val answered = attempts.filterNot { it.skipped }
    return percentage(attempts)?.let { "${answered.count { a -> a.correct }}/${answered.size} · $it%" } ?: "—"
}

@Composable
private fun MetricRow(p: Paper, first: Pair<String, String>, second: Pair<String, String>, third: Pair<String, String>) {
    Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(first, second, third).forEach { (value, label) ->
            Column(Modifier.weight(1f)) {
                Text(value, fontFamily = Editorial, fontSize = 25.sp, color = p.foreground)
                Text(label, color = p.secondary, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun Chart(p: Paper, study: Study, revision: Int) {
    Section("Memorização em 7 dias", p)
    val now = today()
    val trend = remember(revision, now) { (now - 6..now).map { day -> day to percentage(study.stats(day).reviews) } }
    Row(Modifier.fillMaxWidth().height(125.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        trend.forEach { (day, accuracy) ->
            val label = LocalDate.ofEpochDay(day).dayOfMonth.toString()
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(accuracy?.let { "$it%" } ?: "—", fontSize = 10.sp, color = p.secondary)
                Box(Modifier.height(80.dp).width(13.dp).clip(RoundedCornerShape(3.dp)).background(p.foreground.copy(alpha = .08f)),
                    contentAlignment = Alignment.BottomCenter) {
                    if (accuracy != null) Box(Modifier.fillMaxWidth().height((accuracy * .8f).coerceAtLeast(2f).dp)
                        .background(if (accuracy < 50) p.highlight else p.foreground))
                }
                Text(label, color = p.secondary, fontSize = 11.sp)
            }
        }
    }
}

@Composable
internal fun ReportScreen(p: Paper, options: Options, study: Study, messages: Messages, day: Long, revision: Int) {
    val stats = remember(revision, day) { study.stats(day) }
    Header("Relatório diário", date(day), p)
    Text(messages.report(options.voice, stats, day), fontFamily = Editorial, fontSize = 27.sp, lineHeight = 32.sp, color = p.highlight)
    Space(12)
    MetricRow(p, "${stats.answered.size}" to "Respondidos", "${stats.answered.count { it.correct }}" to "Acertos", "${stats.errors}" to "Erros")
    MetricRow(p, "${stats.new}" to "Novos", "${stats.reviewed}" to "Revisados", "${stats.entries.count { it.skipped }}" to "Revelados")
    Text("Aproveitamento geral  ·  ${fraction(stats.entries)}", color = p.secondary, fontSize = 13.sp)
    Section("Memorização", p)
    Text(fraction(stats.reviews), fontFamily = Editorial, fontSize = 22.sp)
    Section("Palpites em inéditos", p)
    Text(fraction(stats.guesses), fontFamily = Editorial, fontSize = 22.sp)
    if (stats.entries.isNotEmpty()) {
        Section("Desafios do dia", p)
        stats.entries.forEach { a ->
            val c = study.card(a.han)
            Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(c.han, Modifier.width(58.dp), fontFamily = HanFont, fontSize = 28.sp)
                Column(Modifier.weight(1f)) {
                    Text(if (options.pinyin) c.pinyin else c.han)
                    Text(if (a.familiar) "Memorização" else "Inédito", fontSize = 12.sp, color = p.secondary)
                }
                Text(status(a), color = p.secondary, fontSize = 12.sp)
            }
            Rule(p)
        }
    }
}

@Composable
internal fun HistoryScreen(p: Paper, study: Study, options: Options, revision: Int, open: (Character) -> Unit) {
    Header("Histórico", "Primeiras tentativas", p)
    val attempts = remember(revision) { study.attempts() }
    if (attempts.isEmpty()) Text("Suas primeiras tentativas aparecem aqui.", color = p.secondary)
    attempts.take(100).groupBy { dayOf(it.time) }.forEach { (day, entries) ->
        Section(date(day), p)
        entries.forEach { a ->
            val c = study.card(a.han)
            SettingLink("${c.han}  ${if (options.pinyin) c.pinyin else ""}  ·  ${status(a)}", p) { open(c) }
            Text(if (a.familiar) "Memorização" else "Inédito", color = p.secondary, fontSize = 12.sp)
        }
    }
    if (attempts.size > 100) Text("Últimos 100 desafios. Os totais incluem todo o histórico.", color = p.secondary, fontSize = 12.sp)
}

@Composable
internal fun Achievements(p: Paper, study: Study, learned: Map<String, Progress>, revision: Int) {
    val known = learned.values.count { it.first >= 0 }
    val attempts = remember(revision) { study.attempts() }
    val reviews = attempts.filter { it.familiar && !it.skipped }
    val (_, best) = streak(remember(revision) { study.days() })
    val entries = listOf(
        Triple("Primeiro traço", "Estude o primeiro caractere.", known >= 1),
        Triple("Mandou bem", "Acerte o primeiro desafio.", attempts.any { it.correct }),
        Triple("Dez no bolso", "Estude dez caracteres.", known >= 10),
        Triple("Biblioteca viva", "Estude cem caracteres.", known >= 100),
        Triple("Uma semana e contando", "Estude sete dias seguidos.", best >= 7),
        Triple("Gabaritou", "Acerte todos os desafios de memorização de um dia.",
            reviews.groupBy { dayOf(it.time) }.values.any { group -> group.all { it.correct } }),
        Triple("Volta por cima", "Acerte um desafio de memorização após dois erros seguidos.",
            reviews.asReversed().windowed(3).any { !it[0].correct && !it[1].correct && it[2].correct })
    )
    Header("Conquistas", "${entries.count { it.third }} de ${entries.size} desbloqueadas", p)
    entries.forEach { (name, description, won) ->
        Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (won) "✦" else "◇", color = p.highlight, fontSize = 21.sp, modifier = Modifier.width(39.dp))
            Column(Modifier.weight(1f)) {
                Text(name, fontFamily = Editorial, fontSize = 20.sp)
                Text(description, color = p.secondary, fontSize = 13.sp)
            }
        }
        Rule(p)
    }
}

private fun date(day: Long) = LocalDate.ofEpochDay(day).format(DateTimeFormatter.ofPattern("d 'de' MMMM 'de' uuuu", Locale.forLanguageTag("pt-BR")))
private fun status(a: Attempt) = when { a.correct -> "Acerto"; a.skipped -> "Revelado"; else -> "Erro" }
