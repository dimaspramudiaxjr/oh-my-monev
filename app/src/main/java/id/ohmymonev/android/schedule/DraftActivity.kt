package id.ohmymonev.android.schedule

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import id.ohmymonev.android.OhMyMonevApp
import id.ohmymonev.android.ui.OhMyMonevTheme
import id.ohmymonev.core.model.ReportDraft
import id.ohmymonev.core.validator.DeliveryGate
import java.time.LocalDate

class DraftActivity : ComponentActivity() {
    override fun onResume() { super.onResume(); visible = true }
    override fun onPause() { visible = false; super.onPause() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        (application as? OhMyMonevApp)?.ensureAutomationStarted(fromMainActivity = true)
        WeeklyDrafts.arm(this)
        val todayOnly = intent.getBooleanExtra(EXTRA_TODAY, false)
        val dates = if (todayOnly) listOf(WeeklyDrafts.today()) else WeeklyDrafts.week()
        setContent {
            OhMyMonevTheme(darkTheme = isSystemInDarkTheme()) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(if (todayOnly) "Cek lalu kirim" else "Draf minggu ini",
                            style = MaterialTheme.typography.titleLarge)
                        Text("Tiap kolom 100-5000 karakter. Tersimpan otomatis.")
                        dates.forEach { DayEditor(it, todayOnly) }
                    }
                }
            }
        }
    }

    @Composable
    private fun DayEditor(date: LocalDate, canSend: Boolean) {
        var draft by remember { mutableStateOf(WeeklyDrafts.load(this, date)) }
        var message by remember { mutableStateOf("") }
        fun update(d: ReportDraft) { draft = d; WeeklyDrafts.save(this, date, d) }
        val days = listOf("Senin", "Selasa", "Rabu", "Kamis", "Jumat", "Sabtu", "Minggu")
        Text("${days[date.dayOfWeek.value - 1]}, $date", style = MaterialTheme.typography.titleMedium)
        Field("Aktivitas", draft.aktivitas) { update(draft.copy(aktivitas = it)) }
        Field("Pelajaran", draft.pelajaran) { update(draft.copy(pelajaran = it)) }
        Field("Kendala", draft.kendala) { update(draft.copy(kendala = it)) }
        if (canSend) {
            id.ohmymonev.android.ui.GradientButton("Kirim", Modifier.fillMaxWidth()) {
                message = when {
                    date != WeeklyDrafts.today() -> "Tanggal sudah berganti. Buka lagi aplikasinya."
                    !DeliveryGate().validate(draft).violations.isEmpty() -> "Tiap kolom harus 100-5000 karakter."
                    !FeatureReadiness.read(this).ready -> "Periksa sesi dan izin di aplikasi utama."
                    else -> {
                        WeeklyDrafts.queue(date, draft)
                        AutoFillService.start(this)
                        "Sedang dikirim. Tunggu notifikasi hasilnya."
                    }
                }
            }
            Text(message)
        }
    }

    @Composable
    private fun Field(label: String, value: String, onChange: (String) -> Unit) {
        OutlinedTextField(value, onChange, Modifier.fillMaxWidth(), minLines = 3,
            label = { Text(label) }, supportingText = { Text("${value.length} karakter") })
    }

    companion object {
        const val EXTRA_TODAY = "today"
        @Volatile var visible = false
            private set
    }
}
