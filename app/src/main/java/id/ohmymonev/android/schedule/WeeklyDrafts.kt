package id.ohmymonev.android.schedule

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import id.ohmymonev.android.R
import id.ohmymonev.core.model.ReportDraft
import id.ohmymonev.core.schedule.ScheduleCalculator
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

/** Draf Senin-Sabtu buatan pengguna + pengingat 16.30 WIB. */
object WeeklyDrafts {
    private val TIME = LocalTime.of(16, 30)
    private fun prefs(c: Context) = c.getSharedPreferences("weekly_drafts", Context.MODE_PRIVATE)
    fun today(): LocalDate = LocalDate.now(ScheduleCalculator.asiaJakarta)

    /** Senin-Sabtu minggu ini; hari Minggu menampilkan minggu depan. */
    fun week(): List<LocalDate> {
        val monday = today().plusDays(1).with(DayOfWeek.MONDAY)
        return (0L..5L).map { monday.plusDays(it) }
    }

    fun load(c: Context, date: LocalDate): ReportDraft {
        fun get(part: String) = prefs(c).getString("$date.$part", "").orEmpty()
        return ReportDraft(get("a"), get("p"), get("k"))
    }

    fun save(c: Context, date: LocalDate, d: ReportDraft) {
        prefs(c).edit().putString("$date.a", d.aktivitas)
            .putString("$date.p", d.pelajaran).putString("$date.k", d.kendala).apply()
        arm(c)
    }

    fun arm(c: Context) {
        val alarm = c.getSystemService(AlarmManager::class.java) ?: return
        var next = ZonedDateTime.now(ScheduleCalculator.asiaJakarta).with(TIME)
        while (!next.isAfter(ZonedDateTime.now(ScheduleCalculator.asiaJakarta)) ||
            next.dayOfWeek == DayOfWeek.SUNDAY) next = next.plusDays(1)
        val pending = PendingIntent.getBroadcast(c, 1630, Intent(c, DraftReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val at = next.toInstant().toEpochMilli()
        if (android.os.Build.VERSION.SDK_INT < 31 || alarm.canScheduleExactAlarms())
            alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
        else alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
    }

    // Kiriman manual yang menunggu layanan; kedaluwarsa agar tidak terkirim belakangan.
    private var pending: Triple<LocalDate, ReportDraft, Long>? = null

    @Synchronized
    fun queue(date: LocalDate, d: ReportDraft) { pending = Triple(date, d, SystemClock.elapsedRealtime()) }

    @Synchronized
    fun take(): ReportDraft? {
        val p = pending.also { pending = null } ?: return null
        return p.second.takeIf { p.first == today() && SystemClock.elapsedRealtime() - p.third < 30_000 }
    }
}

class DraftReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        WeeklyDrafts.arm(context)
        val today = WeeklyDrafts.today()
        if (today.dayOfWeek == DayOfWeek.SUNDAY) return
        val factory = NotificationFactory(context)
        factory.ensureChannels()
        if (!factory.canPostNotifications()) return
        val draft = WeeklyDrafts.load(context, today)
        val text = draft.aktivitas.ifBlank { "Belum ada draf untuk hari ini. Ketuk untuk mengisi." }
        val open = PendingIntent.getActivity(context, 1631,
            Intent(context, DraftActivity::class.java).putExtra(DraftActivity.EXTRA_TODAY, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        NotificationManagerCompat.from(context).notify(1630,
            NotificationCompat.Builder(context, NotificationFactory.CHANNEL_REMINDER)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle("Draf laporan hari ini")
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(open).setAutoCancel(true).build())
    }
}
