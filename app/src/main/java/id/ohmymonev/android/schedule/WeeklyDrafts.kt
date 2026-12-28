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
import id.ohmymonev.core.validator.DeliveryGate
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

/** Draf Senin-Sabtu: muncul 08.00, terkirim otomatis pada jam pilihan (bawaan 16.00, Sabtu 12.00; cadangan +30 menit). */
object WeeklyDrafts {
    const val SEND = "send"
    private val SHOW = LocalTime.of(8, 0)
    private fun prefs(c: Context) = c.getSharedPreferences("weekly_drafts", Context.MODE_PRIVATE)
    fun enabled(c: Context) = prefs(c).getBoolean("auto.enabled", true)
    fun sendTime(c: Context, d: DayOfWeek): LocalTime {
        val saturday = d == DayOfWeek.SATURDAY
        val minutes = prefs(c).getInt(if (saturday) "auto.saturday" else "auto.weekday", (if (saturday) 12 else 16) * 60)
        return LocalTime.of(minutes / 60, minutes % 60)
    }

    fun configure(c: Context, on: Boolean, weekday: LocalTime, saturday: LocalTime) {
        prefs(c).edit().putBoolean("auto.enabled", on)
            .putInt("auto.weekday", weekday.hour * 60 + weekday.minute)
            .putInt("auto.saturday", saturday.hour * 60 + saturday.minute).apply()
        arm(c)
    }

    // Cadangan tidak boleh melewati tengah malam.
    private fun backupTime(c: Context, d: DayOfWeek): LocalTime =
        sendTime(c, d).let { if (it < LocalTime.of(23, 30)) it.plusMinutes(30) else it }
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
        schedule(c, 1630, { SHOW }, null)
        schedule(c, 1600, { sendTime(c, it) }, SEND)
        schedule(c, 1601, { backupTime(c, it) }, SEND)
    }

    private fun schedule(c: Context, code: Int, time: (DayOfWeek) -> LocalTime, action: String?) {
        val alarm = c.getSystemService(AlarmManager::class.java) ?: return
        var next = ZonedDateTime.now(ScheduleCalculator.asiaJakarta)
        while (!next.with(time(next.dayOfWeek)).isAfter(ZonedDateTime.now(ScheduleCalculator.asiaJakarta)) ||
            next.dayOfWeek == DayOfWeek.SUNDAY) next = next.plusDays(1)
        val pending = PendingIntent.getBroadcast(c, code,
            Intent(c, DraftReceiver::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val at = next.with(time(next.dayOfWeek)).toInstant().toEpochMilli()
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
        val draft = WeeklyDrafts.load(context, today)
        if (intent.action == WeeklyDrafts.SEND) {
            if (!WeeklyDrafts.enabled(context)) return
            // Draf kosong = sengaja tidak dikirim. Status "sudah terisi" dicek sebelum mengirim.
            if (DeliveryGate().validate(draft).violations.isEmpty()) {
                WeeklyDrafts.queue(today, draft)
                AutoFillService.start(context)
            } else if (factory.canPostNotifications()) {
                NotificationManagerCompat.from(context).notify(1630, factory.info(
                    "Draf tidak dikirim", "Draf hari ini kosong atau kurang dari 100 karakter per kolom."))
            }
            return
        }
        if (!factory.canPostNotifications()) return
        val text = draft.aktivitas.ifBlank { "Belum ada draf untuk hari ini. Ketuk untuk mengisi." }
        val open = PendingIntent.getActivity(context, 1631,
            Intent(context, DraftActivity::class.java).putExtra(DraftActivity.EXTRA_TODAY, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        NotificationManagerCompat.from(context).notify(1630,
            NotificationCompat.Builder(context, NotificationFactory.CHANNEL_REMINDER)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle(if (WeeklyDrafts.enabled(context))
                    "Cek draf, terkirim otomatis ${WeeklyDrafts.sendTime(context, today.dayOfWeek)}"
                    else "Cek draf hari ini")
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(open).setAutoCancel(true).build())
    }
}
