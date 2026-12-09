package br.com.meirihanzi

import android.app.NotificationManager
import android.app.RemoteInput
import android.app.WallpaperManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-hdpi")
class AndroidStudyTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val study get() = Study.from(context)

    @Before fun useFreshStore() {
        Study::class.java.getDeclaredField("instance").apply {
            isAccessible = true
            set(null, null)
        }
    }

    @Test fun firstAttemptAndClassificationSurviveStorageReload() {
        val water = study.card("水")
        val first = study.slot(direct = water, challenge = true)
        val wrong = requireNotNull(study.answer(first, "fogo"))
        assertFalse(wrong.familiar)
        assertFalse(wrong.correct)
        assertEquals(wrong, study.answer(first, "água"))
        val second = study.slot(direct = water, challenge = true)
        val right = requireNotNull(study.answer(second, " ÁGUA "))
        assertTrue(right.familiar)
        assertTrue(right.correct)

        val stored = reloadStore()
        val stats = stored.stats(today())
        assertEquals(2, stored.attempts().size)
        assertEquals(0, percentage(stats.guesses))
        assertEquals(100, percentage(stats.reviews))
        assertEquals(today() + 1, stored.progress().getValue(water.han).due)
    }

    @Test fun lessonPersonalizationAndBackupUseLocalState() {
        assertEquals(5, study.lesson().size)
        study.configure(study.options().copy(paper = Paper.NIGHT, voice = Voice.SOFT, daily = 7))
        assertEquals(7, study.lesson().size)
        study.mark("水", success = true)
        study.mark("水", favorite = true)
        val backup = study.backup()
        val stored = reloadStore()
        assertEquals(Paper.NIGHT, stored.options().paper)
        assertEquals(Voice.SOFT, stored.options().voice)
        assertTrue(stored.progress().getValue("水").star)

        context.getSharedPreferences("study_v1", Context.MODE_PRIVATE).edit().clear().commit()
        stored.import(backup)
        assertEquals(1, stored.stats(today()).new)
        assertTrue(stored.progress().getValue("水").star)
    }

    @Test fun lockUsesSeparateWallpaperAndInteractiveNotification() {
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        study.configure(study.options().copy(lock = true, mode = Mode.GUESS, ready = true))
        val slot = study.slot(direct = study.card("水"), challenge = true)
        assertTrue(LockSystem.publish(context, slot))
        val wallpaper = context.getSystemService(WallpaperManager::class.java)
        assertTrue(wallpaper.getWallpaperId(WallpaperManager.FLAG_LOCK) > 0)
        assertEquals(0, wallpaper.getWallpaperId(WallpaperManager.FLAG_SYSTEM).coerceAtLeast(0))

        val notificationManager = shadowOf(context.getSystemService(NotificationManager::class.java))
        val notification = requireNotNull(notificationManager.getNotification(1001))
        assertEquals(2, notification.actions.size)
        val reply = notification.actions.first()
        assertEquals(LockSystem.KEY, reply.remoteInputs.single().resultKey)

        val intent = Intent().putExtra(LockSystem.ID, slot.id).putExtra("operation", "reply")
        RemoteInput.addResultsToIntent(reply.remoteInputs, intent, Bundle().apply {
            putCharSequence(LockSystem.KEY, "agua")
        })
        StudyReceiver().onReceive(context, intent)
        assertTrue(requireNotNull(study.attempt(slot.id)).correct)
        StudyReceiver().onReceive(context, intent)
        assertEquals(1, study.attempts().size)
    }

    @Test fun deniedNotificationsKeepStudyAndWallpaperUsable() {
        val manager = shadowOf(context.getSystemService(NotificationManager::class.java))
        manager.setNotificationsEnabled(false)
        study.configure(study.options().copy(lock = true, ready = true))
        val slot = study.slot()
        assertTrue(LockSystem.publish(context, slot))
        LockSystem.dailyReport(context, today())
        assertEquals(0, manager.size())
        study.mark(slot.han, success = true)
        assertEquals(1, study.stats(today()).new)
    }

    @Test fun dailyReportIsDeduplicatedAndLinksToDailyRoute() {
        study.configure(study.options().copy(ready = true))
        study.mark("水", success = true)
        val slot = study.slot(direct = study.card("水"), challenge = true)
        study.answer(slot, "água")

        LockSystem.dailyReport(context, today())
        val manager = shadowOf(context.getSystemService(NotificationManager::class.java))
        val report = requireNotNull(manager.getNotification(1002))
        val target = shadowOf(report.contentIntent).savedIntent
        assertEquals("report", target.getStringExtra(LockSystem.ROUTE))
        assertEquals(today(), target.getLongExtra("day", -1))
        context.getSystemService(NotificationManager::class.java).cancelAll()
        LockSystem.dailyReport(context, today())
        assertEquals(0, manager.size())
    }

    @Test fun bootRecreatesTheSavedSchedules() {
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        study.configure(study.options().copy(lock = true, ready = true, interval = 45, hour = 19))
        StudyReceiver().onReceive(context, Intent(Intent.ACTION_BOOT_COMPLETED))
        val manager = WorkManager.getInstance(context)
        assertTrue(manager.getWorkInfosForUniqueWork("hanzi_rotation").get(5, TimeUnit.SECONDS).isNotEmpty())
        assertTrue(manager.getWorkInfosForUniqueWork("hanzi_report").get(5, TimeUnit.SECONDS).isNotEmpty())
    }

    @Test fun messagesMatchPersonalityAndActivity() {
        val messages = Messages(context)
        val empty = DayStats(emptyList(), 0, 0)
        assertEquals("Dia sem atividade registrada.", messages.report(Voice.PLAIN, empty, today()))
        assertEquals(30, (0..29).map { messages.prompt(Voice.BOLD, it) }.toSet().size)
        val inedito = Attempt("a", "水", 0, "fogo", "wrong", false)
        assertTrue(messages.feedback(Voice.PLAIN, inedito).contains("inédito"))
        assertNotEquals(messages.feedback(Voice.SOFT, inedito), messages.feedback(Voice.BOLD, inedito))
    }

    private fun reloadStore(): Study {
        val constructor = Study::class.java.getDeclaredConstructor(Context::class.java)
        constructor.isAccessible = true
        return constructor.newInstance(context)
    }
}
