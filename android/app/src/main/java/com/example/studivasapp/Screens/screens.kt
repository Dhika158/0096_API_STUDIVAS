package com.example.studivasapp

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.*
import com.google.gson.*
import java.text.SimpleDateFormat
import java.util.*

@Composable
fun AppNav() {
    val loggedIn by Repo.loggedIn.collectAsState()
    if (!loggedIn) { AuthScreen(); return }
    val nav = rememberNavController()
    NavHost(nav, "home", Modifier.safeDrawingPadding().padding(16.dp)) {
        composable("home") { HomeScreen { nav.navigate(it) } }
        modules.forEach { m -> composable(m.path) { CrudScreen(m) } }
        composable("progress") { ProgressScreen() }
        composable("statistics") { StatisticsScreen() }
        composable("profile") { InfoScreen("profile", "Profil") }
        composable("files") { FileScreen() }
    }
}

@Composable
fun Status(s: UiState) {
    if (s.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
    s.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
}

@Composable
fun Input(label: String, value: String, secret: Boolean = false, onChange: (String) -> Unit) =
    OutlinedTextField(value, onChange, Modifier.fillMaxWidth(), label = { Text(label) },
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None)

@Composable
fun AuthScreen(vm: AuthViewModel = viewModel()) {
    val s by vm.state.collectAsState()
    var register by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf<String?>(null) }
    Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("STUDIVA", style = MaterialTheme.typography.headlineLarge)
        Text(if (register) "Buat akun baru" else "Masuk ke akun Anda")
        if (register) Input("Nama lengkap", name) { name = it }
        Input("Email", email) { email = it }
        Input("Kata sandi", pass, true) { pass = it }
        if (register) Input("Konfirmasi kata sandi", confirm, true) { confirm = it }
        problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Status(s)
        Button({
            problem = when {
                register && name.isBlank() -> "Nama wajib diisi"
                !android.util.Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches() -> "Format email tidak valid"
                pass.isEmpty() -> "Kata sandi wajib diisi"
                register && pass.length < 8 -> "Kata sandi minimal 8 karakter"
                register && pass != confirm -> "Konfirmasi kata sandi tidak sama"
                else -> null
            }
            if (problem == null) vm.submit(register, name, email.trim(), pass, confirm)
        }, Modifier.fillMaxWidth(), enabled = !s.loading) { Text(if (register) "Daftar" else "Masuk") }
        TextButton({ register = !register; problem = null }) { Text(if (register) "Sudah punya akun" else "Buat akun") }
    }
}

fun pretty(e: JsonElement, indent: String = ""): String = when {
    e.isJsonArray -> e.asJsonArray.joinToString("\n\n") { pretty(it, indent) }.ifEmpty { "$indent-" }
    e.isJsonObject -> e.asJsonObject.entrySet()
        .filterNot { it.key == "id" || it.key.endsWith("_id") }
        .joinToString("\n") { (k, v) ->
            val label = indent + k.replace('_', ' ')
            if (v.isJsonPrimitive) "$label: ${v.asString}" else if (v.isJsonNull) "$label: -"
            else "$label:\n${pretty(v, "$indent  ")}"
        }
    e.isJsonNull -> "$indent-"
    else -> indent + e.asString
}

// Waktu dari server (UTC) ditampilkan dalam WIB
fun localTime(value: String): String = if (!value.endsWith("Z")) value else runCatching {
    val input = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
    val output = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).apply { timeZone = TimeZone.getTimeZone("Asia/Jakarta") }
    output.format(input.parse(value)!!)
}.getOrDefault(value)

fun pickDate(context: Context, done: (String) -> Unit) {
    val c = Calendar.getInstance()
    DatePickerDialog(context, { _, y, m, d -> done("%04d-%02d-%02d".format(Locale.US, y, m + 1, d)) },
        c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
}

fun pickTime(context: Context, done: (String) -> Unit) =
    TimePickerDialog(context, { _, h, m -> done("%02d:%02d".format(Locale.US, h, m)) }, 8, 0, true).show()

@Composable
fun InfoScreen(path: String, title: String) {
    val vm = viewModel { InfoViewModel(path) }
    val s by vm.state.collectAsState()
    LaunchedEffect(Unit) { vm.load() }
    Column(Modifier.verticalScroll(rememberScrollState())) {
        Text(title, style = MaterialTheme.typography.headlineMedium)
        Status(s)
        s.data?.let { Text(pretty(it)) }
    }
}

@Composable
fun Picker(label: String, options: List<Pair<String, String>>, value: String, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton({ open = true }, Modifier.fillMaxWidth()) {
            Text("$label: ${options.firstOrNull { it.first == value }?.second ?: "pilih"}")
        }
        DropdownMenu(open, { open = false }) {
            options.forEach { (v, t) -> DropdownMenuItem({ Text(t) }, { onPick(v); open = false }) }
        }
    }
}

fun optionsOf(f: Field, s: UiState): List<Pair<String, String>> = f.ref?.let { r ->
    s.refs[r].orEmpty().map { it.str("id")!! to (it.str("course_name") ?: it.str("name") ?: "-") }
} ?: f.options

@Composable
fun CrudScreen(m: Module) {
    val vm = viewModel { CrudViewModel(m) }
    val s by vm.state.collectAsState()
    var query by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<JsonObject?>(null) }
    var deleting by remember { mutableStateOf<String?>(null) }
    val filters = remember { mutableStateMapOf<String, String>() }
    LaunchedEffect(Unit) { vm.load() }
    val rows = s.data?.asJsonArray?.map { it.asJsonObject }.orEmpty()
        .filter { row -> filters.all { (k, v) -> v.isEmpty() || row.str(k) == v } }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(m.title, style = MaterialTheme.typography.headlineMedium)
        Input("Cari", query) { query = it; vm.load(it) }
        m.fields.filter { it.filter }.forEach { f ->
            Picker("Filter ${f.label}", listOf("" to "Semua") + optionsOf(f, s), filters[f.key] ?: "") { filters[f.key] = it }
        }
        Button({ editing = JsonObject() }, Modifier.fillMaxWidth()) { Text("+ Tambah") }
        Status(s)
        if (rows.isEmpty() && !s.loading) Text("Belum ada data")
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(rows) { row ->
                Card(Modifier.fillMaxWidth().clickable { editing = row }) {
                    Column(Modifier.padding(12.dp)) {
                        Text(row.str(m.titleKey) ?: "-", style = MaterialTheme.typography.titleMedium)
                        m.fields.filter { it.key != m.titleKey }.forEach { f ->
                            val raw = row.str(f.key) ?: return@forEach
                            val shown = optionsOf(f, s).firstOrNull { it.first == raw }?.second ?: localTime(raw)
                            Text("${f.label}: $shown")
                        }
                        row.str("deadline_label")?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
                        TextButton({ deleting = row.str("id") }) { Text("Hapus") }
                    }
                }
            }
        }
    }

    editing?.let { row -> FormDialog(m, row, s, { editing = null }) { body ->
        vm.save(row.str("id"), body) { editing = null }
    } }
    deleting?.let { id ->
        AlertDialog(onDismissRequest = { deleting = null }, title = { Text("Hapus data ini?") },
            text = { Text("Data yang terhubung dengannya bisa ikut terhapus.") },
            confirmButton = { TextButton({ vm.delete(id); deleting = null }) { Text("Hapus") } },
            dismissButton = { TextButton({ deleting = null }) { Text("Batal") } })
    }
}

fun validate(m: Module, v: Map<String, String>): String? {
    m.fields.forEach { f ->
        val value = v[f.key]?.trim().orEmpty()
        if (f.required && value.isEmpty()) return "${f.label} wajib diisi"
        if (f.kind == Kind.NUMBER && value.isNotEmpty() && (value.toDoubleOrNull() ?: -1.0) < 0) return "${f.label} harus angka positif"
    }
    fun bad(a: String, b: String, strict: Boolean): Boolean {
        val x = v[a].orEmpty().take(10); val y = v[b].orEmpty().take(10)
        return x.isNotEmpty() && y.isNotEmpty() && if (strict) y.take(5) <= x.take(5) else y < x
    }
    if (bad("start_time", "end_time", true)) return "Jam selesai harus setelah jam mulai"
    if (bad("start_date", "end_date", false)) return "Tanggal selesai tidak boleh sebelum mulai"
    return null
}

@Composable
fun FormDialog(m: Module, row: JsonObject, s: UiState, close: () -> Unit, save: (JsonObject) -> Unit) {
    val context = LocalContext.current
    var problem by remember { mutableStateOf<String?>(null) }
    val values = remember(row) {
        mutableStateMapOf<String, String>().apply { m.fields.forEach { f -> row.str(f.key)?.let { put(f.key, localTime(it)) } } }
    }
    AlertDialog(onDismissRequest = close,
        title = { Text(m.title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                Status(s)
                m.fields.forEach { f ->
                    val value = values[f.key].orEmpty()
                    val label = if (f.required) "${f.label} *" else f.label
                    val set = { v: String -> values[f.key] = v }
                    when {
                        f.ref != null || f.options.isNotEmpty() -> Picker(label, optionsOf(f, s), value, set)
                        f.kind == Kind.DATE || f.kind == Kind.TIME || f.kind == Kind.DATETIME ->
                            OutlinedButton({
                                when (f.kind) {
                                    Kind.DATE -> pickDate(context, set)
                                    Kind.TIME -> pickTime(context, set)
                                    else -> pickDate(context) { d -> pickTime(context) { t -> set("$d $t") } }
                                }
                            }, Modifier.fillMaxWidth()) { Text("$label: ${value.ifEmpty { "pilih" }}") }
                        else -> Input(label, value, onChange = set)
                    }
                }
            }
        },
        confirmButton = {
            TextButton({
                problem = validate(m, values)
                if (problem == null) {
                    val body = JsonObject()
                    m.fields.forEach { f ->
                        val v = values[f.key]?.trim()
                        if (!v.isNullOrEmpty()) body.addProperty(f.key, v)
                        else if (row.str(f.key) != null) body.add(f.key, JsonNull.INSTANCE)
                    }
                    save(body)
                }
            }, enabled = !s.loading) { Text("Simpan") }
        },
        dismissButton = { TextButton(close) { Text("Batal") } })
}
