package com.example.studivasapp

enum class Kind { TEXT, NUMBER, DATE, TIME, DATETIME }

data class Field(
    val key: String, val label: String,
    val ref: String? = null,
    val options: List<Pair<String, String>> = emptyList(),
    val kind: Kind = Kind.TEXT,
    val required: Boolean = true,
    val filter: Boolean = false
)
data class Module(val path: String, val title: String, val titleKey: String, val fields: List<Field>)

private val course = Field("course_id", "Mata kuliah", ref = "courses", filter = true)
private val priority = Field("priority", "Prioritas",
    options = listOf("RENDAH" to "Rendah", "SEDANG" to "Sedang", "TINGGI" to "Tinggi"), filter = true)
private val status = Field("status", "Status",
    options = listOf("BELUM_SELESAI" to "Belum Selesai", "SELESAI" to "Selesai"), required = false, filter = true)
private val days = listOf("Senin", "Selasa", "Rabu", "Kamis", "Jumat", "Sabtu", "Minggu")
    .mapIndexed { i, d -> "${i + 1}" to d }

val modules = listOf(
    Module("semesters", "Semester", "name", listOf(Field("name", "Nama semester"),
        Field("academic_year", "Tahun ajaran"), Field("start_date", "Mulai", kind = Kind.DATE, required = false),
        Field("end_date", "Selesai", kind = Kind.DATE, required = false),
        Field("is_active", "Semester aktif", options = listOf("true" to "Ya", "false" to "Tidak"), required = false))),
    Module("grade-scales", "Skala Nilai", "grade_label", listOf(Field("grade_label", "Label (A, AB)"),
        Field("grade_point", "Bobot", kind = Kind.NUMBER),
        Field("score_min", "Angka minimum", kind = Kind.NUMBER, required = false),
        Field("score_max", "Angka maksimum", kind = Kind.NUMBER, required = false))),
    Module("courses", "Mata Kuliah", "course_name", listOf(
        Field("semester_id", "Semester", ref = "semesters", filter = true),
        Field("course_code", "Kode", required = false), Field("course_name", "Nama"),
        Field("credits", "SKS", kind = Kind.NUMBER), Field("lecturer", "Dosen", required = false),
        Field("final_grade_label", "Nilai huruf", required = false),
        Field("final_score", "Nilai angka", kind = Kind.NUMBER, required = false))),
    Module("schedules", "Jadwal", "start_time", listOf(course, Field("day", "Hari", options = days, filter = true),
        Field("start_time", "Jam mulai", kind = Kind.TIME), Field("end_time", "Jam selesai", kind = Kind.TIME),
        Field("room", "Ruang", required = false))),
    Module("tasks", "Tugas Kuliah", "title", listOf(course, Field("title", "Judul"),
        Field("description", "Deskripsi", required = false), priority,
        Field("deadline", "Deadline", kind = Kind.DATETIME), status)),
    Module("todos", "To Do List", "title", listOf(Field("title", "Judul"),
        Field("description", "Deskripsi", required = false),
        Field("due_date", "Target", kind = Kind.DATE, required = false, filter = false), priority, status,
        course.copy(required = false))),
    Module("notes", "Catatan", "title", listOf(course, Field("title", "Judul"),
        Field("content", "Isi"), Field("tags", "Tag", required = false)))
)
