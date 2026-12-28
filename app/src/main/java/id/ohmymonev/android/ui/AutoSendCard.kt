package id.ohmymonev.android.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import id.ohmymonev.android.schedule.WeeklyDrafts
import java.time.DayOfWeek
import java.time.LocalTime

/** Kartu pengiriman otomatis Draf Mingguan. */
@Composable
internal fun AutoSendCard() {
    val context = LocalContext.current
    var on by remember { mutableStateOf(WeeklyDrafts.enabled(context)) }
    var weekday by remember { mutableStateOf(WeeklyDrafts.sendTime(context, DayOfWeek.MONDAY)) }
    var saturday by remember { mutableStateOf(WeeklyDrafts.sendTime(context, DayOfWeek.SATURDAY)) }
    var editing by remember { mutableStateOf(false) }

    AlarmCard(
        title = "Pengisian otomatis",
        time = weekday,
        days = DayOfWeek.entries.filter { it != DayOfWeek.SUNDAY }.toSet(),
        enabled = on,
        effective = on,
        controlsEnabled = true,
        inactiveSubtitle = "Kirim Draf Mingguan otomatis",
        detail = "Sabtu terkirim $saturday",
        onToggle = { on = it; WeeklyDrafts.configure(context, it, weekday, saturday) },
        onOpen = { editing = true },
    )

    if (!editing) return
    var h by remember { mutableStateOf(weekday.hour.toString().padStart(2, '0')) }
    var m by remember { mutableStateOf(weekday.minute.toString().padStart(2, '0')) }
    var sh by remember { mutableStateOf(saturday.hour.toString().padStart(2, '0')) }
    var sm by remember { mutableStateOf(saturday.minute.toString().padStart(2, '0')) }
    val first: LocalTime? = parseTimeParts(h, m)
    val second: LocalTime? = parseTimeParts(sh, sm)
    AlertDialog(
        onDismissRequest = { editing = false },
        title = { Text("Jam kirim otomatis") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Senin - Jumat")
                TimeWheels(h, m, { h = it }, { m = it })
                Text("Sabtu")
                TimeWheels(sh, sm, { sh = it }, { sm = it })
            }
        },
        confirmButton = {
            TextButton(
                enabled = first != null && second != null,
                onClick = {
                    if (first != null && second != null) {
                        weekday = first
                        saturday = second
                        WeeklyDrafts.configure(context, on, first, second)
                        editing = false
                    }
                },
            ) { Text("Simpan") }
        },
        dismissButton = { TextButton(onClick = { editing = false }) { Text("Batal") } },
    )
}
