package com.example.studivasapp

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.google.gson.JsonObject
import kotlinx.coroutines.launch

private fun JsonObject.obj(key: String) = get(key)?.takeIf { it.isJsonObject }?.asJsonObject
private fun JsonObject.list(key: String) = getAsJsonArray(key)?.map { it.asJsonObject }.orEmpty()

@Composable
private fun InfoCard(title: String, vararg lines: String) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            lines.forEach { Text(it) }
        }
    }
}

@Composable
private fun Page(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.headlineMedium)
        content()
    }
}

@Composable
fun HomeScreen(go: (String) -> Unit) {
    val vm = viewModel { InfoViewModel("dashboard") }
    val s by vm.state.collectAsState()
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { vm.load() }
    Page("Dashboard") {
        Status(s)
        s.data?.asJsonObject?.let { d ->
            val semester = d.obj("active_semester")
            InfoCard("Semester Aktif",
                semester?.let { "${it.str("name")} ${it.str("academic_year")}" } ?: "Belum ada",
                "${semester?.str("course_count") ?: 0} mata kuliah, ${semester?.str("credits") ?: 0} SKS")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.weight(1f)) { InfoCard("IPS", d.str("semester_gpa") ?: "-") }
                Box(Modifier.weight(1f)) { InfoCard("IPK", d.str("gpa") ?: "-") }
            }
            InfoCard("Jadwal Hari Ini", *d.list("today_schedules").map {
                "${it.str("start_time")?.take(5)} - ${it.str("end_time")?.take(5)}  ${it.str("course_name")}"
            }.ifEmpty { listOf("Tidak ada jadwal") }.toTypedArray())
            val next = d.obj("nearest_task")
            InfoCard("Tugas", "${d.str("open_tasks")} tugas belum selesai, ${d.str("open_todos")} To Do",
                next?.let { "Terdekat: ${it.str("title")} (${localTime(it.str("deadline") ?: "")})" } ?: "Tidak ada deadline")
            d.obj("productivity")?.let {
                InfoCard("Produktivitas 30 Hari", it.str("category") ?: "-", "Skor: ${it.str("score") ?: "-"}")
            }
        }
        val menu = modules.map { it.path to it.title } + listOf("progress" to "Progres Akademik",
            "statistics" to "Statistik", "files" to "Ekspor / Baca File", "profile" to "Profil")
        menu.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { (route, title) ->
                    FilledTonalButton({ go(route) }, Modifier.weight(1f)) { Text(title, maxLines = 1) }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        OutlinedButton({ scope.launch { Repo.logout() } }, Modifier.fillMaxWidth()) { Text("Logout") }
    }
}

@Composable
fun ProgressScreen() {
    val vm = viewModel { InfoViewModel("progress") }
    val s by vm.state.collectAsState()
    LaunchedEffect(Unit) { vm.load() }
    Page("Progres Akademik") {
        Status(s)
        s.data?.asJsonObject?.let { d ->
            InfoCard("IPK Kumulatif", d.str("gpa") ?: "-", "${d.str("total_credits")} SKS sudah bernilai")
            d.list("semesters").forEach {
                InfoCard("${it.str("name")} ${it.str("academic_year")}",
                    "IPS: ${it.str("semester_gpa") ?: "-"}  |  IPK: ${it.str("cumulative_gpa") ?: "-"}",
                    "${it.str("total_credits")} SKS")
            }
        }
    }
}

@Composable
fun StatisticsScreen() {
    val context = LocalContext.current
    var from by remember { mutableStateOf("") }
    var to by remember { mutableStateOf("") }
    val path = "statistics?from=$from&to=$to"
    val vm = viewModel(key = path) { InfoViewModel(path) }
    val s by vm.state.collectAsState()
    LaunchedEffect(path) { vm.load() }
    Page("Statistik Produktivitas") {
        OutlinedButton({ pickDate(context) { from = it } }) { Text("Dari: ${from.ifEmpty { "30 hari lalu" }}") }
        OutlinedButton({ pickDate(context) { to = it } }) { Text("Sampai: ${to.ifEmpty { "hari ini" }}") }
        Status(s)
        s.data?.asJsonObject?.let { d ->
            InfoCard(d.str("category") ?: "-", "Skor: ${d.str("score") ?: "-"}")
            InfoCard("Rincian", "Penyelesaian: ${d.str("completion") ?: "-"}%",
                "Tepat waktu: ${d.str("ontime") ?: "-"}%", "Konsistensi: ${d.str("consistency") ?: "-"}%",
                d.str("note") ?: "")
        }
    }
}
