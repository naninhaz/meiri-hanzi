package br.com.meirihanzi

import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.work.WorkInfo
import androidx.work.WorkManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToInt

@Composable
internal fun SettingsScreen(p: Paper, settings: Options, voiceReady: Boolean, update: (Options) -> Unit,
                           permit: () -> Unit, revision: Int, study: Study, reload: () -> Unit, go: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var importing by remember { mutableStateOf<Uri?>(null) }
    var resetting by remember { mutableStateOf(false) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).bufferedWriter().use { it.write(study.backup()) } }
            }
            notice(context, if (result.isSuccess) "Backup salvo." else "Não foi possível salvar o backup.")
        }
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> importing = uri }
    val backupUri = importing
    if (backupUri != null) Confirm(p, "Mesclar o backup?", "O arquivo será combinado com seu progresso atual.", { importing = null }) {
        importing = null
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val input = requireNotNull(context.contentResolver.openInputStream(backupUri))
                    val bytes = input.use { source ->
                        val buffer = ByteArray(8192)
                        val output = java.io.ByteArrayOutputStream()
                        while (true) {
                            val count = source.read(buffer)
                            if (count < 0) break
                            require(output.size() + count <= 6_000_000)
                            output.write(buffer, 0, count)
                        }
                        output.toByteArray()
                    }
                    require(bytes.size <= 6_000_000)
                    study.import(bytes.toString(Charsets.UTF_8))
                }
            }
            if (result.isSuccess) reload()
            notice(context, if (result.isSuccess) "Backup importado." else "Arquivo incompatível ou muito grande.")
        }
    }
    if (resetting) Confirm(p, "Redefinir ajustes?", "O progresso, os favoritos e o histórico ficam no aparelho.", { resetting = false }) {
        resetting = false
        update(Options(ready = true))
    }
    Header("Ajustes", "Seu jeito de estudar", p)
    Section("Aparência", p)
    Choice("Tema", settings.paper, Paper.entries, { it.label }, p) { update(settings.copy(paper = it)) }
    Range("Tamanho do caractere", settings.size, 65..140, 5, p, "%") { update(settings.copy(size = it)) }
    Toggle("Mostrar pinyin", settings.pinyin, p) { update(settings.copy(pinyin = it)) }
    Toggle("Mostrar traduções", settings.translation, p) { update(settings.copy(translation = it)) }
    Toggle("Animações de escrita", settings.animate, p) { update(settings.copy(animate = it)) }
    Section("Estudo", p)
    Choice("Modo", settings.mode, Mode.entries, { it.label }, p) { update(settings.copy(mode = it)) }
    Range("Novos caracteres por dia", settings.daily, 1..15, 1, p) { update(settings.copy(daily = it)) }
    if (settings.mode == Mode.RANDOM) {
        Toggle("Sortear só entre os já estudados", settings.knownOnly, p) { update(settings.copy(knownOnly = it)) }
        if (settings.knownOnly) Text("A primeira lição aparece enquanto sua lista de estudados estiver vazia.", color = p.secondary, fontSize = 13.sp)
        Range("Chance de desafio no aleatório", settings.mix, 0..100, 10, p, "%") { update(settings.copy(mix = it)) }
    }
    Choice("Personalidade", settings.voice, Voice.entries, { it.label }, p) { update(settings.copy(voice = it)) }
    Toggle("Vibração ao responder", settings.vibrate, p) { update(settings.copy(vibrate = it)) }
    Section("Bloqueio e notificações", p)
    SettingLink("Prévia e posição do papel de parede", p) { go("preview") }
    Range("Atualizar a cada", settings.interval, 15..180, 15, p, " min") { update(settings.copy(interval = it)) }
    Toggle("Notificações e relatório diário", settings.notifications, p) {
        update(settings.copy(notifications = it))
        if (it) permit()
        if (it && settings.lock && LockSystem.allowed(context)) LockSystem.apply(context, study.slot())
    }
    val allowed = remember(revision) { LockSystem.allowed(context) }
    if (settings.notifications && !allowed) {
        Text("Autorize notificações do app e, no Android, permita exibi-las na tela de bloqueio.", color = p.secondary, fontSize = 13.sp)
        SettingLink("Abrir permissões de notificação", p) {
            open(context, Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName))
        }
    }
    val time = String.format(Locale.forLanguageTag("pt-BR"), "%02d:%02d", settings.hour, settings.minute)
    SettingLink("Hora do relatório  ·  $time", p) {
        TimePickerDialog(context, { _, h, m -> update(settings.copy(hour = h, minute = m)) }, settings.hour, settings.minute, true).show()
    }
    Text("Os horários seguem os limites de bateria do Android.", color = p.secondary, fontSize = 13.sp)
    Section("Pronúncia", p)
    Range("Velocidade normal", settings.speed, 50..120, 5, p, "%") { update(settings.copy(speed = it)) }
    SettingLink("Introdução aos tons", p) { go("tones") }
    if (!voiceReady) {
        Text("Para falar offline, instale mandarim (China) no mecanismo de voz do Android e reabra o app.", color = p.secondary, fontSize = 13.sp)
        SettingLink("Instalar dados da voz", p) {
            if (!open(context, Intent(android.speech.tts.TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA))) {
                open(context, Intent("com.android.settings.TTS_SETTINGS"))
            }
        }
    }
    Section("Dados locais", p)
    SettingLink("Exportar progresso", p) { export.launch("MeiriHanzi-progresso.json") }
    SettingLink("Importar progresso", p) { import.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }
    SettingLink("Redefinir ajustes", p) { resetting = true }
    Section("Créditos", p)
    Text("Fonte Noto Serif SC (SIL OFL). Dados de traços Hanzi Writer Data e Make Me a Hanzi (Arphic Public License).", color = p.secondary, fontSize = 13.sp)
}

@Composable
private fun Confirm(p: Paper, title: String, message: String, cancel: () -> Unit, confirm: () -> Unit) {
    AlertDialog(onDismissRequest = cancel, title = { Text(title) }, text = { Text(message) },
        containerColor = p.background, confirmButton = { TextButton(onClick = confirm) { Text("Confirmar") } },
        dismissButton = { TextButton(onClick = cancel) { Text("Cancelar") } })
}

@Composable
internal fun SettingLink(text: String, p: Paper, action: () -> Unit) {
    TextButton(onClick = action, modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 0.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text(text, Modifier.weight(1f), color = p.foreground, fontWeight = FontWeight.Medium)
            Text("›", color = p.highlight, fontSize = 21.sp)
        }
    }
    Rule(p)
}

@Composable
private fun <T> Choice(label: String, value: T, all: List<T>, title: (T) -> String, p: Paper, change: (T) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        SettingLink("$label  ·  ${title(value)}", p) { expanded = true }
        DropdownMenu(expanded, { expanded = false }, containerColor = p.background) {
            all.forEach { item ->
                DropdownMenuItem(text = { Text(title(item)) }, onClick = { expanded = false; change(item) },
                    trailingIcon = if (item == value) { { Text("✓") } } else null)
            }
        }
    }
}

@Composable
private fun Toggle(text: String, value: Boolean, p: Paper, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 50.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f).padding(end = 12.dp), color = p.foreground)
        Switch(value, change, modifier = Modifier.semanticsLabel(text))
    }
    Rule(p)
}

private fun Modifier.semanticsLabel(name: String): Modifier = semantics { contentDescription = name }

@Composable
private fun Range(text: String, value: Int, range: IntRange, jump: Int, p: Paper, suffix: String = "", preview: (Int) -> Unit = {}, change: (Int) -> Unit) {
    var draft by remember(value) { mutableFloatStateOf(value.toFloat()) }
    Space(11)
    Text("$text  ·  ${draft.roundToInt()}$suffix", color = p.foreground)
    Slider(value = draft, onValueChange = {
        draft = it
        preview(it.roundToInt())
    }, valueRange = range.first.toFloat()..range.last.toFloat(), steps = ((range.last - range.first) / jump - 1).coerceAtLeast(0),
        onValueChangeFinished = { change(draft.roundToInt()) }, modifier = Modifier.semanticsLabel(text))
    Rule(p)
}

@Composable
internal fun Preview(p: Paper, options: Options, slot: Slot, study: Study, revision: Int, update: (Options) -> Unit, permit: () -> Unit) {
    val context = LocalContext.current
    var offset by remember(options.position) { mutableIntStateOf(options.position) }
    var size by remember(options.size) { mutableIntStateOf(options.size) }
    var work by remember { mutableStateOf<UUID?>(null) }
    var state by remember { mutableStateOf<WorkInfo.State?>(null) }
    LaunchedEffect(work) {
        val id = work ?: return@LaunchedEffect
        WorkManager.getInstance(context).getWorkInfoByIdFlow(id).collect { state = it?.state }
    }
    Header("Tela de bloqueio", "Prévia do papel de parede", p)
    Text("Ajuste a altura para deixar espaço para o relógio e os controles do Android. O recorte pode variar no seu aparelho.", color = p.secondary, fontSize = 14.sp)
    Space(15)
    val bitmap = remember(slot.id, offset, size, options, revision) {
        LockDesign.bitmap(context, slot, 350, 780, options.copy(position = offset, size = size))
    }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.width(205.dp).aspectRatio(350f / 780f).clip(RoundedCornerShape(22.dp))
            .border(2.dp, p.foreground.copy(alpha = .4f), RoundedCornerShape(22.dp))) {
            Image(bitmap.asImageBitmap(), "Prévia do papel de parede", Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
            Text("08:30", Modifier.align(Alignment.TopCenter).padding(top = 33.dp),
                fontSize = 34.sp, fontFamily = Editorial, color = p.secondary.copy(alpha = .83f))
        }
    }
    Range("Posição vertical", options.position, 36..73, 1, p, "%", { offset = it }) { update(options.copy(position = it)) }
    Range("Tamanho do caractere", options.size, 65..140, 5, p, "%", { size = it }) { update(options.copy(size = it)) }
    Space(15)
    Primary(if (options.lock) "Atualizar papel de parede" else "Ativar papel de parede", p) {
        update(options.copy(lock = true))
        if (options.notifications) permit()
        state = WorkInfo.State.ENQUEUED
        work = LockSystem.apply(context, study.slot())
    }
    if (options.lock) {
        Space(8)
        Secondary("Desativar próximas atualizações", p, Modifier.fillMaxWidth()) {
            update(options.copy(lock = false))
            work = null
            state = null
        }
        Text("Para trocar a imagem que já está no bloqueio, use Papel de parede nos ajustes do Android.", color = p.secondary, fontSize = 13.sp)
    }
    val status = when (state) {
        WorkInfo.State.SUCCEEDED -> "Papel de parede aplicado. Confira ao bloquear a tela."
        WorkInfo.State.FAILED -> "O Android recusou o papel de parede. Confira as permissões e tente novamente."
        WorkInfo.State.ENQUEUED, WorkInfo.State.RUNNING -> "Aplicando…"
        else -> ""
    }
    if (status.isNotEmpty()) {
        Space(9)
        Text(status, color = p.highlight, fontSize = 14.sp)
    }
    Space(10)
    Text("Ao ativar, o app substitui a imagem atual do bloqueio. Para responder, expanda a notificação ou toque nela e desbloqueie o aparelho.", color = p.secondary, fontSize = 13.sp)
}

private fun notice(context: Context, message: String) = Toast.makeText(context, message, Toast.LENGTH_LONG).show()

private fun open(context: Context, intent: Intent): Boolean = runCatching { context.startActivity(intent) }.isSuccess
