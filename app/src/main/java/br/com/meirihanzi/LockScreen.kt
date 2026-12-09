package br.com.meirihanzi

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.app.WallpaperManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.res.ResourcesCompat
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import java.time.Duration
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

object LockDesign {
    fun bitmap(context: Context, s: Slot, width: Int, height: Int, options: Options): Bitmap {
        val store = Study.from(context)
        val c = store.card(s.han)
        val answered = store.attempt(s.id) != null
        val reveal = !s.quiz || answered
        val background = options.paper.bg.toInt()
        val ink = options.paper.ink.toInt()
        val mute = options.paper.mute.toInt()
        val accent = options.paper.accent.toInt()
        val serif = ResourcesCompat.getFont(context, R.font.hanzi_serif) ?: Typeface.SERIF
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(background)
        val scale = width / 400f
        val lineWidth = (width * .78).toInt()
        var y = height * (options.position.coerceAtMost(if (reveal) 66 else 73) / 100f)
        fun text(value: String, font: Typeface, size: Float, color: Int, gap: Float) {
            val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                this.typeface = font
                this.textSize = size * scale
                this.color = color
            }
            val layout = StaticLayout.Builder.obtain(value, 0, value.length, paint, lineWidth)
                .setAlignment(Layout.Alignment.ALIGN_CENTER).setIncludePad(false)
                .setLineSpacing(2 * scale, 1f).build()
            canvas.save()
            canvas.translate((width - lineWidth) / 2f, y)
            layout.draw(canvas)
            canvas.restore()
            y += layout.height + gap * scale
        }
        y -= (options.size * .45f + 40) * scale
        text("MĚIRÌ HÀNZÌ", Typeface.DEFAULT_BOLD, 11f, accent, 17f)
        text(c.han, serif, options.size * .95f, ink, 7f)
        if (options.pinyin) text(c.pinyin, Typeface.SERIF, 25f, ink, 8f)
        if (reveal) {
            if (options.translation) text(c.meaning, Typeface.DEFAULT, 16f, ink, 9f)
            val divider = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent; strokeWidth = scale }
            canvas.drawLine(width * .45f, y, width * .55f, y, divider)
            y += 10f * scale
            text(c.example, serif, 17f, ink, 4f)
            if (options.pinyin) text(c.reading, Typeface.DEFAULT, 12f, mute, 3f)
            if (options.translation) text(c.translation, Typeface.DEFAULT, 12f, mute, 9f)
            if (c.han in s.lesson) text("LIÇÃO DE HOJE  ·  ${s.lesson.indexOf(c.han) + 1}/${s.lesson.size}", Typeface.DEFAULT_BOLD, 9f, accent, 0f)
        } else {
            text(Messages(context).prompt(options.voice, s.id.hashCode()), Typeface.DEFAULT, 14f, mute, 7f)
            text("RESPONDA PELA NOTIFICAÇÃO", Typeface.DEFAULT_BOLD, 9f, accent, 0f)
        }
        return bitmap
    }
}

object LockSystem {
    private const val ROTATE = "hanzi_rotation"
    private const val REPORT = "hanzi_report"
    private const val APPLY = "hanzi_wallpaper_apply"
    private const val STUDY_CHANNEL = "hanzi_characters"
    private const val REPORT_CHANNEL = "hanzi_daily_report"
    private const val STUDY_NOTICE = 1001
    private const val REPORT_NOTICE = 1002
    const val ROUTE = "route"
    const val ID = "challenge"
    const val KEY = "meaning_reply"

    fun allowed(context: Context) = context.getSystemService(NotificationManager::class.java).areNotificationsEnabled()

    fun setup(context: Context, refreshReport: Boolean = false) {
        val options = Study.from(context).options()
        val manager = WorkManager.getInstance(context)
        if (options.lock) {
            manager.enqueueUniquePeriodicWork(ROTATE, ExistingPeriodicWorkPolicy.UPDATE,
                PeriodicWorkRequestBuilder<RotationWorker>(options.interval.toLong(), TimeUnit.MINUTES)
                    .setInitialDelay(options.interval.toLong(), TimeUnit.MINUTES).build())
        } else {
            manager.cancelUniqueWork(ROTATE)
            manager.cancelUniqueWork(APPLY)
            context.getSystemService(NotificationManager::class.java).cancel(STUDY_NOTICE)
        }
        if (!options.ready || !options.notifications) {
            manager.cancelUniqueWork(REPORT)
            context.getSystemService(NotificationManager::class.java).apply {
                cancel(REPORT_NOTICE)
                cancel(STUDY_NOTICE)
            }
        } else {
            scheduleReport(context, if (refreshReport) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP)
        }
    }

    fun scheduleReport(context: Context, policy: ExistingWorkPolicy, fromDay: Long = today()) {
        val study = Study.from(context)
        val options = study.options()
        if (!options.ready || !options.notifications) return
        val now = ZonedDateTime.now()
        val target = java.time.LocalDate.ofEpochDay(fromDay).atTime(options.hour, options.minute).atZone(now.zone)
        val delay = Duration.between(now, target).toMillis().coerceAtLeast(0)
        val request = OneTimeWorkRequestBuilder<ReportWorker>().setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .setInputData(workDataOf("day" to fromDay)).build()
        WorkManager.getInstance(context).enqueueUniqueWork(REPORT, policy, request)
    }

    fun apply(context: Context, slot: Slot): java.util.UUID {
        val study = Study.from(context)
        study.pinLockSlot(slot)
        val request = OneTimeWorkRequestBuilder<WallpaperWorker>().setInputData(workDataOf(ID to slot.id)).build()
        WorkManager.getInstance(context).enqueueUniqueWork(APPLY, ExistingWorkPolicy.REPLACE, request)
        return request.id
    }

    @Synchronized fun publish(context: Context, slot: Slot): Boolean {
        val study = Study.from(context)
        val options = study.options()
        if (!options.lock || study.slot().id != slot.id) return false
        val wall = WallpaperManager.getInstance(context)
        var applied = false
        if (wall.isWallpaperSupported && wall.isSetWallpaperAllowed) {
            val metrics = context.resources.displayMetrics
            val point = android.graphics.Point()
            @Suppress("DEPRECATION")
            context.getSystemService(android.view.WindowManager::class.java).defaultDisplay.getRealSize(point)
            val w = (point.x.takeIf { it > 0 } ?: metrics.widthPixels).coerceAtMost(1440)
            val h = (point.y.takeIf { it > 0 } ?: metrics.heightPixels).coerceAtMost(3200)
            val bitmap = LockDesign.bitmap(context, slot, w, h, options)
            try {
                wall.setBitmap(bitmap, null, false, WallpaperManager.FLAG_LOCK)
                applied = true
            } catch (_: java.io.IOException) {
            } catch (_: SecurityException) {
            } catch (_: IllegalArgumentException) {
            } finally { bitmap.recycle() }
        }
        study.pinLockSlot(slot)
        if (options.notifications && allowed(context)) studyNotice(context, slot, study, options)
        else context.getSystemService(NotificationManager::class.java).cancel(STUDY_NOTICE)
        return applied
    }

    private fun route(context: Context, address: String, slotId: String = "", day: Long = -1L): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).setAction("br.com.meirihanzi.$address.$slotId.$day")
            .putExtra(ROUTE, address).putExtra(ID, slotId).putExtra("day", day)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun action(context: Context, slot: Slot, action: String, mutable: Boolean): PendingIntent {
        val intent = Intent(context, StudyReceiver::class.java).setAction("br.com.meirihanzi.$action.${slot.id}")
            .putExtra(ID, slot.id).putExtra("operation", action)
        return PendingIntent.getBroadcast(context, 0, intent,
            if (mutable) PendingIntent.FLAG_MUTABLE else PendingIntent.FLAG_IMMUTABLE)
    }

    private fun channels(context: Context): NotificationManager {
        return context.getSystemService(NotificationManager::class.java).apply {
            createNotificationChannel(NotificationChannel(STUDY_CHANNEL, "Caractere na tela de bloqueio", NotificationManager.IMPORTANCE_LOW)
                .apply { lockscreenVisibility = Notification.VISIBILITY_PUBLIC })
            createNotificationChannel(NotificationChannel(REPORT_CHANNEL, "Relatório diário", NotificationManager.IMPORTANCE_DEFAULT)
                .apply { lockscreenVisibility = Notification.VISIBILITY_PRIVATE })
        }
    }

    private fun studyNotice(context: Context, slot: Slot, study: Study, options: Options) {
        val c = study.card(slot.han)
        val attempt = study.attempt(slot.id)
        val title = if (options.pinyin) "${c.han}  ·  ${c.pinyin}" else c.han
        val detail = when {
            attempt != null -> if (options.translation) c.meaning else "Resultado disponível no app"
            slot.quiz -> Messages(context).prompt(options.voice, slot.id.hashCode())
            options.translation -> c.meaning
            else -> c.example
        }
        val builder = Notification.Builder(context, STUDY_CHANNEL).setSmallIcon(R.drawable.ic_notice)
            .setContentTitle(title).setContentText(detail).setStyle(Notification.BigTextStyle().bigText(detail))
            .setContentIntent(route(context, "lock", slot.id)).setShowWhen(false).setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
        if (slot.quiz && attempt == null) {
            builder.addAction(Notification.Action.Builder(null, "Responder", action(context, slot, "reply", true))
                .addRemoteInput(RemoteInput.Builder(KEY).setLabel("Palpite em português").build())
                .setAllowGeneratedReplies(false).build())
            builder.addAction(Notification.Action.Builder(null, "Não sei", action(context, slot, "skip", false)).build())
        } else if (attempt == null) {
            builder.addAction(Notification.Action.Builder(null, "Abrir caractere", route(context, "lock", slot.id)).build())
        }
        channels(context).notify(STUDY_NOTICE, builder.build())
    }

    fun dailyReport(context: Context, day: Long) {
        if (!allowed(context)) return
        val study = Study.from(context)
        if (!study.options().notifications || !study.claimReport(day)) return
        val stats = study.stats(day)
        fun line(label: String, attempts: List<Attempt>): String {
            val answered = attempts.filterNot { it.skipped }
            val correct = answered.count { it.correct }
            val rate = percentage(attempts)?.let { " · $it%" }.orEmpty()
            return "$label: $correct/${answered.size} acertos$rate"
        }
        val detail = buildString {
            appendLine(Messages(context).report(study.options().voice, stats, day))
            appendLine("${stats.answered.size} respondidos · ${stats.answered.count { it.correct }} acertos · ${stats.errors} erros")
            percentage(stats.entries)?.let { appendLine("Aproveitamento geral · $it%") }
            appendLine(line("Memorização", stats.reviews))
            appendLine(line("Inéditos", stats.guesses))
            append("${stats.new} novos · ${stats.reviewed} revisados")
        }
        channels(context).notify(REPORT_NOTICE, Notification.Builder(context, REPORT_CHANNEL)
            .setSmallIcon(R.drawable.ic_notice).setContentTitle("每日汉字 · Seu desempenho de hoje")
            .setContentText(detail.lineSequence().first()).setStyle(Notification.BigTextStyle().bigText(detail))
            .setContentIntent(route(context, "report", day = day)).setAutoCancel(true)
            .setVisibility(Notification.VISIBILITY_PRIVATE).build())
    }
}

class WallpaperWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        val s = Study.from(applicationContext).lookupSlot(inputData.getString(LockSystem.ID).orEmpty()) ?: return Result.failure()
        return if (LockSystem.publish(applicationContext, s)) Result.success() else Result.failure()
    }
}
class RotationWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        val study = Study.from(applicationContext)
        if (study.options().lock) LockSystem.publish(applicationContext, study.slot(rotate = true))
        return Result.success()
    }
}
class ReportWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        val now = today()
        if (inputData.getLong("day", -1) == now) LockSystem.dailyReport(applicationContext, now)
        LockSystem.scheduleReport(applicationContext, ExistingWorkPolicy.APPEND_OR_REPLACE, now + 1)
        return Result.success()
    }
}
class StudyReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED -> {
                LockSystem.setup(context, refreshReport = true)
                val study = Study.from(context)
                if (study.options().lock) LockSystem.apply(context, study.slot())
            }
            else -> {
                val study = Study.from(context)
                if (!study.options().lock || !study.options().notifications) return
                val id = intent.getStringExtra(LockSystem.ID).orEmpty()
                val slot = study.lookupSlot(id) ?: return
                val operation = intent.getStringExtra("operation")
                val answer = when (operation) {
                    "reply" -> RemoteInput.getResultsFromIntent(intent)?.getCharSequence(LockSystem.KEY)?.toString()?.takeIf { it.isNotBlank() } ?: return
                    "skip" -> null
                    else -> return
                }
                study.answer(slot, answer, pinned = true) ?: return
                if (study.slot().id == slot.id) LockSystem.apply(context, slot)
            }
        }
    }
}
