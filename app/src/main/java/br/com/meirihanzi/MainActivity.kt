package br.com.meirihanzi

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.speech.tts.TextToSpeech
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.view.WindowCompat
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

private data class Route(val name: String, val id: String = "", val day: Long = -1L)

class MainActivity : ComponentActivity() {
    private var route by mutableStateOf(Route("home"))
    private var resumed by mutableIntStateOf(0)
    private var readyForVoice by mutableStateOf(false)
    private var tts: TextToSpeech? = null
    private var initializedTts = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        takeRoute(intent)
        tts = TextToSpeech(this) { status ->
            runOnUiThread {
                initializedTts = status == TextToSpeech.SUCCESS
                refreshVoice()
            }
        }
        val study = Study.from(this)
        LockSystem.setup(this)
        setContent {
            HanziApp(study, route, resumed, readyForVoice, ::speak) { paper ->
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = paper != Paper.NIGHT
                    isAppearanceLightNavigationBars = paper != Paper.NIGHT
                }
            }
        }
    }
    override fun onResume() {
        super.onResume()
        resumed++
        refreshVoice()
    }

    private fun refreshVoice() {
        val engine = tts ?: return
        if (!initializedTts) return
        val offline = engine.voices.orEmpty().filter {
            !it.isNetworkConnectionRequired && it.locale.language == "zh" &&
                it.locale.country == "CN" && TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty()
        }.maxByOrNull { it.quality }
        readyForVoice = offline != null && engine.setVoice(offline) == TextToSpeech.SUCCESS
    }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); takeRoute(intent) }
    private fun takeRoute(intent: Intent) {
        route = Route(intent.getStringExtra(LockSystem.ROUTE).orEmpty().ifEmpty { "home" },
            intent.getStringExtra(LockSystem.ID).orEmpty(), intent.getLongExtra("day", -1))
    }

    private fun speak(text: String, speed: Float) {
        val engine = tts
        if (!readyForVoice || engine == null || engine.voice?.isNetworkConnectionRequired != false) {
            Toast.makeText(this, "Baixe uma voz de mandarim (China) offline em Ajustes.", Toast.LENGTH_LONG).show()
            return
        }
        engine.setSpeechRate(speed)
        engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, System.nanoTime().toString())
    }
    override fun onDestroy() { tts?.shutdown(); tts = null; super.onDestroy() }
}

internal val HanFont = FontFamily(Font(R.font.hanzi_serif))
internal val Editorial = FontFamily.Serif
internal val Edge = 24.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HanziApp(study: Study, route: Route, resume: Int, voiceReady: Boolean, say: (String, Float) -> Unit, systemBars: (Paper) -> Unit) {
    val context = LocalContext.current
    var options by remember { mutableStateOf(study.options()) }
    var page by rememberSaveable { mutableStateOf(if (options.ready) "home" else "welcome") }
    var selected by rememberSaveable { mutableStateOf("") }
    var notificationDay by rememberSaveable { mutableStateOf(-1L) }
    var pinnedSlot by remember { mutableStateOf<Slot?>(null) }
    var active by remember { mutableStateOf(study.slot()) }
    var revision by remember { mutableIntStateOf(0) }
    val messages = remember { Messages(context) }
    val stack = remember { mutableStateListOf<String>() }
    val mainTabs = listOf("home", "library", "progress", "settings")
    val requestNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted && options.lock) LockSystem.apply(context, study.slot())
        revision++
    }
    fun permit() {
        if (Build.VERSION.SDK_INT >= 33 && !LockSystem.allowed(context)) requestNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    fun update(new: Options) {
        val before = options
        val oldSlot = active
        study.configure(new)
        options = new
        active = study.slot()
        if (before.interval != new.interval || before.lock != new.lock || before.hour != new.hour ||
            before.minute != new.minute || before.notifications != new.notifications || before.ready != new.ready) {
            LockSystem.setup(context, refreshReport = true)
        }
        if (before.lock && new.lock && (oldSlot.id != active.id || before.paper != new.paper || before.voice != new.voice ||
                before.pinyin != new.pinyin || before.translation != new.translation || before.notifications != new.notifications)) {
            LockSystem.apply(context, active)
        }
        revision++
    }
    fun changePage(name: String) {
        if (name == page) return
        if (name in mainTabs) {
            stack.clear()
            pinnedSlot = null
        } else if (page != "welcome") {
            stack.add(page)
        }
        if (name == "report") notificationDay = -1L
        page = name
    }
    fun navigate(name: String, han: String) { selected = han; changePage(name) }
    fun rotate(direct: Character? = null, quiz: Boolean? = null) {
        active = study.slot(rotate = true, direct = direct, challenge = quiz)
        pinnedSlot = null
        if (options.lock) LockSystem.apply(context, active)
        revision++
    }
    LaunchedEffect(route) {
        if (route.name == "home") return@LaunchedEffect
        stack.clear()
        if (route.name == "report") {
            notificationDay = route.day
            stack.add("progress")
            page = "report"
        } else if (route.name == "lock") {
            pinnedSlot = study.lookupSlot(route.id)
            stack.add("home")
            page = "current"
        }
    }
    LaunchedEffect(resume) { active = study.slot(); revision++ }

    val p = options.paper
    SideEffect { systemBars(p) }
    val colors = if (p == Paper.NIGHT) darkColorScheme() else lightColorScheme()
    MaterialTheme(colorScheme = colors.copy(
        primary = p.foreground, onPrimary = p.background, secondary = p.highlight, onSecondary = p.background,
        surface = p.background, onSurface = p.foreground, onSurfaceVariant = p.secondary,
        background = p.background, onBackground = p.foreground, outline = p.secondary,
        surfaceVariant = p.foreground.copy(alpha = .08f), secondaryContainer = p.foreground.copy(alpha = .09f),
        onSecondaryContainer = p.foreground, primaryContainer = p.foreground.copy(alpha = .09f),
        onPrimaryContainer = p.foreground
    ), shapes = Shapes(extraSmall = RoundedCornerShape(6.dp), small = RoundedCornerShape(10.dp),
        medium = RoundedCornerShape(14.dp), large = RoundedCornerShape(20.dp))) {
        val bottomPage = when (page) {
            "library", "favorites", "detail", "writing" -> "library"
            "progress", "report", "history", "achievements" -> "progress"
            "settings", "preview", "tones" -> "settings"
            else -> "home"
        }
        val isMain = page in mainTabs
        val slot = pinnedSlot ?: active
        val result = remember(slot, revision) { study.attempt(slot.id) }
        val card = study.card(slot.han)
        val chosen = study.card(selected.ifBlank { card.han })
        val learned = remember(revision) { study.progress() }
        val daily = remember(revision) { study.stats(today()) }
        val lesson = remember(revision) { study.lesson() }
        fun record(answer: String?) {
            val first = study.attempt(slot.id) == null
            val entry = study.answer(slot, answer, pinnedSlot != null) ?: return
            if (first && options.vibrate) {
                @Suppress("DEPRECATION")
                val v = context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
                v.vibrate(VibrationEffect.createOneShot(if (entry.correct) 28L else 55L, VibrationEffect.DEFAULT_AMPLITUDE))
            }
            if (options.lock && active.id == slot.id) LockSystem.apply(context, slot)
            revision++
        }
        fun star(c: Character) { study.mark(c.han, favorite = learned[c.han]?.star != true); revision++ }
        fun mark(c: Character, success: Boolean?) {
            study.mark(c.han, success)
            revision++
            if (success != null) Toast.makeText(context, if (success) "Progresso salvo" else "Revisão agendada", Toast.LENGTH_SHORT).show()
        }
        val audio: (String, Boolean) -> Unit = { text, slow -> say(text, options.speed / 100f * if (slow) .68f else 1f) }
        fun back() {
            page = if (stack.isEmpty()) bottomPage else stack.removeAt(stack.lastIndex)
            if (page in mainTabs) pinnedSlot = null
        }
        androidx.activity.compose.BackHandler(enabled = !isMain && page != "welcome", onBack = ::back)
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = p.background,
            bottomBar = {
                if (isMain) TabBar(page, p, ::changePage)
            }
        ) { padding ->
            key(page) {
                Column(
                    Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState())
                        .padding(horizontal = Edge).padding(top = 13.dp, bottom = 26.dp)
                ) {
                    if (!isMain && page != "welcome") TextButton(onClick = ::back, contentPadding = PaddingValues(0.dp)) {
                        Text("‹  Voltar", color = p.secondary)
                    }
                    when (page) {
                        "welcome" -> Welcome(p, voiceReady, onStart = {
                            update(options.copy(ready = true))
                            permit()
                            changePage("home")
                        })
                        "home" -> Home(p, options, slot, card, result, lesson, daily, learned,
                            onCurrent = { changePage("current") }, onLesson = { changePage("lesson") },
                            onNext = { rotate() }, onGuess = { rotate(card, true); changePage("current") },
                            onReview = { changePage("review") }, onPreview = { changePage("preview") }, onListen = { audio(card.han, false) })
                        "current" -> Current(p, options, slot, card, result, learned[card.han], messages, audio,
                            ::record, { star(card) }, { mark(card, it) }, { navigate("writing", card.han) }, { rotate() })
                        "lesson" -> {
                            Header("Aula de hoje", "Prática diária", p)
                            Text("Leia, escute e marque os caracteres para acompanhar a lição.", color = p.secondary)
                            Space(15)
                            lesson.forEach { c ->
                                CharacterRow(c, p, learned[c.han]?.first == today(), options.pinyin, options.translation) {
                                    rotate(c, false); changePage("current")
                                }
                            }
                        }
                        "review" -> {
                            Header("Revisão", "Memória em dia", p)
                            val due = remember(revision) { study.due() }
                            if (due.isEmpty()) {
                                Text("Você está em dia. Os caracteres entram na fila depois do primeiro estudo.", color = p.secondary)
                                Space(17)
                                Primary("Abrir a lição", p) { changePage("lesson") }
                            }
                            due.forEach { c -> CharacterRow(c, p, false, options.pinyin, options.translation) {
                                rotate(c, false); changePage("current")
                            } }
                        }
                        "library", "favorites" -> Library(p, options, study.cards, learned, page == "favorites",
                            { changePage("favorites") }, { navigate("detail", it.han) })
                        "detail" -> {
                            Header("Ficha do caractere", chosen.difficulty, p)
                            Glyph(chosen.han, if (options.pinyin) chosen.pinyin else "", options, p)
                            Details(chosen, p, options, learned[chosen.han], audio, { star(chosen) }, { mark(chosen, it) }, { navigate("writing", chosen.han) })
                        }
                        "writing" -> Writing(chosen, options, p, audio)
                        "progress" -> ProgressScreen(p, study, learned, revision, { changePage(it) })
                        "report" -> ReportScreen(p, options, study, messages, notificationDay.takeIf { it in 18000..today() } ?: today(), revision)
                        "history" -> HistoryScreen(p, study, options, revision) { navigate("detail", it.han) }
                        "achievements" -> Achievements(p, study, learned, revision)
                        "settings" -> SettingsScreen(p, options, voiceReady, ::update, ::permit, revision, study, { revision++ }, ::changePage)
                        "tones" -> Tones(p, audio)
                        "preview" -> Preview(p, options, slot, study, revision, ::update, ::permit)
                    }
                }
            }
        }
    }
}

@Composable internal fun Space(height: Int) = Spacer(Modifier.height(height.dp))

@Composable internal fun Kicker(text: String, p: Paper, modifier: Modifier = Modifier) {
    Text(text.uppercase(Locale.forLanguageTag("pt-BR")), modifier, color = p.highlight, fontSize = 11.sp,
        fontWeight = FontWeight.Bold, letterSpacing = 2.1.sp)
}

@Composable internal fun Header(title: String, caption: String, p: Paper) {
    Kicker(caption, p)
    Space(7)
    Text(title, fontFamily = Editorial, fontSize = 39.sp, lineHeight = 43.sp, letterSpacing = (-1.2).sp)
    Space(16)
    Rule(p)
    Space(20)
}

@Composable internal fun Rule(p: Paper) = HorizontalDivider(color = Color(p.tint).copy(alpha = .30f))

@Composable internal fun Primary(text: String, p: Paper, enabled: Boolean = true, action: () -> Unit) {
    Button(onClick = action, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
        shape = RoundedCornerShape(9.dp), colors = ButtonDefaults.buttonColors(containerColor = p.foreground, contentColor = p.background)) {
        Text(text, fontWeight = FontWeight.SemiBold)
    }
}
@Composable internal fun Secondary(text: String, p: Paper, modifier: Modifier = Modifier, action: () -> Unit) {
    OutlinedButton(onClick = action, modifier = modifier.heightIn(min = 46.dp), shape = RoundedCornerShape(9.dp),
        border = BorderStroke(1.dp, p.foreground.copy(alpha = .25f))) { Text(text, color = p.foreground) }
}
@Composable internal fun Section(text: String, p: Paper) {
    Space(22)
    Kicker(text, p)
    Space(9)
}

@Composable
private fun TabBar(page: String, p: Paper, go: (String) -> Unit) {
    Column(Modifier.background(p.background)) {
        Rule(p)
        Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 11.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.SpaceEvenly) {
            listOf(Triple("home", "日", "Hoje"), Triple("library", "字", "Biblioteca"),
                Triple("progress", "上", "Progresso"), Triple("settings", "文", "Ajustes")).forEach { (id, mark, label) ->
                val selected = page == id
                Column(Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).clickable { go(id) }
                    .background(if (selected) p.foreground.copy(alpha = .08f) else Color.Transparent).padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(mark, fontFamily = HanFont, fontSize = 20.sp, color = if (selected) p.highlight else p.secondary)
                    Text(label, color = p.foreground, fontSize = 11.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
                }
            }
        }
    }
}

@Composable
private fun Welcome(p: Paper, voiceReady: Boolean, onStart: () -> Unit) {
    Space(36)
    Header("Měirì Hànzì", "Seu mandarim de bolso", p)
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("字", fontFamily = HanFont, fontSize = 130.sp, color = p.foreground)
        Text("Um caractere de cada vez.", fontFamily = Editorial, fontSize = 27.sp, textAlign = TextAlign.Center)
    }
    Space(29)
    Text("Estude cinco caracteres por dia e responda aos desafios pelo celular.", color = p.secondary, lineHeight = 24.sp)
    Space(12)
    Text("As notificações mostram o desafio na tela de bloqueio e lembram do relatório diário. Você pode ativar o papel de parede em Ajustes.", color = p.secondary, lineHeight = 22.sp)
    if (!voiceReady) {
        Space(12)
        Text("Para ouvir a pronúncia offline, baixe a voz de mandarim (China) nas configurações de voz do Android.", color = p.secondary)
    }
    Space(25)
    Primary("Começar", p, action = onStart)
}

@Composable
internal fun Glyph(han: String, pinyin: String, options: Options, p: Paper, compact: Boolean = false) {
    val size = (if (compact) 112f else 126f) * options.size / 100f
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(han, fontFamily = HanFont, fontSize = size.sp, lineHeight = (size * 1.2f).sp, color = p.foreground)
        if (pinyin.isNotBlank()) Text(pinyin, fontFamily = Editorial, fontSize = 26.sp, color = p.highlight)
    }
}

@Composable
private fun Home(p: Paper, options: Options, slot: Slot, c: Character, result: Attempt?, lesson: List<Character>,
                 daily: DayStats, learned: Map<String, Progress>, onCurrent: () -> Unit, onLesson: () -> Unit,
                 onNext: () -> Unit, onGuess: () -> Unit, onReview: () -> Unit, onPreview: () -> Unit, onListen: () -> Unit) {
    val date = java.time.LocalDate.now().format(java.time.format.DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM", Locale.forLanguageTag("pt-BR")))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Kicker("Měirì Hànzì", p)
        Text(date.replaceFirstChar { it.titlecase(Locale.forLanguageTag("pt-BR")) }, fontSize = 11.sp, color = p.secondary)
    }
    Space(8)
    Text("Mandarim todo dia.", fontFamily = Editorial, fontSize = 36.sp, lineHeight = 39.sp, letterSpacing = (-1.2).sp)
    Space(17)
    Rule(p)
    Space(14)
    val known = lesson.count { (learned[it.han]?.first ?: -1) >= 0 }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Kicker(if (slot.quiz && result == null) "Desafio aberto" else "Caractere atual", p)
        TextButton(onClick = onNext, contentPadding = PaddingValues(0.dp)) { Text("Próximo  ›", color = p.secondary) }
    }
    Glyph(c.han, if (options.pinyin) c.pinyin else "", options, p, compact = true)
    Space(7)
    if ((!slot.quiz || result != null) && options.translation) {
        Text(c.meaning, Modifier.fillMaxWidth(), textAlign = TextAlign.Center, fontSize = 17.sp, color = p.secondary)
    }
    Space(12)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
        TextButton(onClick = onListen) { Text("▷  Ouvir pronúncia", color = p.secondary) }
    }
    Space(7)
    Primary(if (slot.quiz && result == null) "Responder desafio" else "Abrir caractere", p, action = onCurrent)
    if (result == null && !slot.quiz) {
        Space(7)
        TextButton(onClick = onGuess, modifier = Modifier.fillMaxWidth()) { Text("Testar meu palpite") }
    }
    Space(14)
    Rule(p)
    Space(15)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Column {
            Kicker("Lição de hoje", p)
            Space(3)
            Text("$known de ${lesson.size} caracteres vistos", color = p.secondary, fontSize = 13.sp)
        }
        TextButton(onClick = onLesson) { Text("Ver lição ›") }
    }
    if (daily.new >= options.daily) { Space(6); Text("Meta de novos caracteres cumprida! ✦", color = p.highlight) }
    Space(12)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        Secondary("Revisar", p, Modifier.weight(1f), onReview)
        Secondary("Tela de bloqueio", p, Modifier.weight(1f), onPreview)
    }
}

@Composable
private fun Current(p: Paper, options: Options, slot: Slot, c: Character, attempt: Attempt?, progress: Progress?,
                    messages: Messages, listen: (String, Boolean) -> Unit, record: (String?) -> Unit, star: () -> Unit,
                    mark: (Boolean?) -> Unit, writing: () -> Unit, next: () -> Unit) {
    val hidden = slot.quiz && attempt == null
    Header(when { hidden -> "Qual é o sentido?"; attempt != null -> "Resultado"; slot.review -> "Hora de revisar"; else -> "Caractere atual" },
        when { hidden -> "Desafio"; attempt != null -> if (attempt.familiar) "Memorização" else "Palpite inédito"; else -> c.difficulty }, p)
    Glyph(c.han, if (options.pinyin) c.pinyin else "", options, p)
    AudioButtons(c.han, p, listen)
    Space(11)
    if (hidden) {
        var answer by rememberSaveable(slot.id) { mutableStateOf("") }
        val focus = LocalFocusManager.current
        val keyboard = LocalSoftwareKeyboardController.current
        fun submit(value: String?) {
            focus.clearFocus()
            keyboard?.hide()
            record(value)
        }
        Text(messages.prompt(options.voice, slot.id.hashCode()), color = p.secondary, fontSize = 17.sp)
        Space(14)
        OutlinedTextField(answer, { answer = it.take(130) }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text("Seu palpite em português") }, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { if (answer.isNotBlank()) submit(answer) }))
        Space(12)
        Primary("Confirmar resposta", p, answer.isNotBlank()) { submit(answer) }
        Space(8)
        Secondary("Não faço a menor ideia", p, Modifier.fillMaxWidth()) { submit(null) }
    } else {
        if (attempt != null) {
            Text(messages.feedback(options.voice, attempt), color = p.highlight, fontFamily = Editorial, fontSize = 25.sp, lineHeight = 29.sp)
            if (attempt.answer.isNotBlank()) { Space(7); Text("Seu palpite  ·  ${attempt.answer}", color = p.secondary) }
            Space(17)
        }
        Details(c, p, options, progress, listen, star, mark, writing, forceMeaning = attempt != null)
        Space(18)
        Primary("Próximo caractere  ›", p, action = next)
    }
}

@Composable
internal fun AudioButtons(value: String, p: Paper, listen: (String, Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
        TextButton(onClick = { listen(value, false) }) { Text("▷  Ouvir", color = p.foreground) }
        TextButton(onClick = { listen(value, true) }) { Text("▷  Devagar", color = p.secondary) }
    }
}

@Composable
private fun Details(c: Character, p: Paper, options: Options, progress: Progress?, listen: (String, Boolean) -> Unit,
                    star: () -> Unit, mark: (Boolean?) -> Unit, write: () -> Unit, forceMeaning: Boolean = false) {
    if (options.translation || forceMeaning) {
        Text(c.meaning, fontFamily = Editorial, fontSize = 29.sp, lineHeight = 34.sp)
        if (c.answers.size > 2) {
            Space(4)
            Text("Outros sentidos e respostas: ${c.answers.drop(2).joinToString(", ")}", color = p.secondary, fontSize = 13.sp)
        }
        Space(9)
        Text(c.note, lineHeight = 22.sp)
    }
    Section("Em uma frase", p)
    Text(c.example, fontFamily = HanFont, fontSize = 24.sp, lineHeight = 32.sp)
    if (options.pinyin) Text(c.reading, color = p.secondary, lineHeight = 20.sp, fontSize = 14.sp)
    if (options.translation || forceMeaning) Text(c.translation, lineHeight = 22.sp)
    AudioButtons(c.example, p, listen)
    Section("No vocabulário", p)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Column(Modifier.weight(1f)) {
            Text(c.compound[0], fontFamily = HanFont, fontSize = 23.sp)
            if (options.pinyin) Text(c.compound[1], color = p.secondary)
            if (options.translation || forceMeaning) Text(c.compound[2], color = p.secondary)
        }
        TextButton(onClick = { listen(c.compound[0], false) }) { Text("▷  Ouvir") }
    }
    Space(20)
    Rule(p)
    Space(12)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        Secondary(if (progress?.star == true) "★ Favorito" else "☆ Favoritar", p, Modifier.weight(1f), star)
        Secondary("Praticar escrita", p, Modifier.weight(1f), write)
    }
    Space(6)
    if ((progress?.first ?: -1) < 0) {
        TextButton(onClick = { mark(null) }) { Text("Marcar como estudado") }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        Secondary("Aprendi", p, Modifier.weight(1f)) { mark(true) }
        Secondary("Preciso praticar", p, Modifier.weight(1f)) { mark(false) }
    }
}

@Composable
internal fun CharacterRow(c: Character, p: Paper, checked: Boolean, showPinyin: Boolean, showTranslation: Boolean, open: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = open).padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(c.han, Modifier.width(58.dp), fontFamily = HanFont, fontSize = 34.sp, color = p.foreground)
        Column(Modifier.weight(1f)) {
            if (showPinyin) Text(c.pinyin, fontFamily = Editorial, fontSize = 19.sp)
            if (showTranslation) Text(c.meaning, color = p.secondary, fontSize = 13.sp)
            if (!showPinyin && !showTranslation) Text(c.difficulty, color = p.secondary, fontSize = 13.sp)
        }
        Text(if (checked) "✓" else "›", color = p.highlight, fontSize = 21.sp)
    }
    Rule(p)
}

@Composable
private fun Library(p: Paper, options: Options, cards: List<Character>, progress: Map<String, Progress>, starsOnly: Boolean,
                    favorites: () -> Unit, open: (Character) -> Unit) {
    Header(if (starsOnly) "Favoritos" else "Biblioteca", if (starsOnly) "Sua coleção" else "${cards.size} caracteres simplificados", p)
    var query by rememberSaveable { mutableStateOf("") }
    if (!starsOnly) {
        Secondary("☆  Abrir favoritos", p, Modifier.fillMaxWidth(), favorites)
        Space(10)
    }
    OutlinedTextField(query, { query = it.take(80) }, modifier = Modifier.fillMaxWidth(), singleLine = true,
        label = { Text("Buscar hanzi, pinyin ou significado") })
    Space(12)
    val clean = Answers.normalize(query)
    val found = cards.filter {
        (!starsOnly || progress[it.han]?.star == true) &&
            (query.isBlank() || it.han.contains(query.trim()) || (clean.isNotBlank() &&
                (Answers.normalize(it.pinyin).contains(clean) || it.answers.any { meaning -> Answers.normalize(meaning).contains(clean) })))
    }
    if (found.isEmpty()) Text(if (starsOnly && query.isBlank()) "Os caracteres que você favoritar aparecem aqui." else "Nenhum caractere encontrado.", color = p.secondary)
    found.forEach { c -> CharacterRow(c, p, progress[c.han]?.star == true, options.pinyin, options.translation) { open(c) } }
}

@Composable
internal fun Tones(p: Paper, listen: (String, Boolean) -> Unit) {
    Header("Tons do mandarim", "Escute e repita", p)
    Text("O tom muda o sentido da sílaba. Escute as cinco versões de ma e observe a altura da voz.", color = p.secondary, lineHeight = 23.sp)
    Space(10)
    val tones = listOf(
        Triple("妈", "mā  ·  1º tom", "Alto e constante. 妈 quer dizer mãe."),
        Triple("麻", "má  ·  2º tom", "A voz sobe, como numa pergunta. 麻 pode significar cânhamo."),
        Triple("马", "mǎ  ·  3º tom", "A voz desce e pode subir no fim. 马 quer dizer cavalo."),
        Triple("骂", "mà  ·  4º tom", "A voz desce de forma breve e firme. 骂 quer dizer xingar."),
        Triple("吗", "ma  ·  tom neutro", "É breve e leve. Em 你好吗？, 吗 marca a pergunta.")
    )
    tones.forEach { (han, label, text) ->
        Section(label, p)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(han, fontFamily = HanFont, fontSize = 39.sp, modifier = Modifier.width(63.dp))
            Text(text, Modifier.weight(1f), lineHeight = 21.sp)
        }
        AudioButtons(if (han == "吗") "你好吗？" else han, p, listen)
        Rule(p)
    }
}
