package com.example.widgetandroid

import android.content.Context
import android.graphics.Color
import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter

enum class Subgroup(val key: String, val label: String) {
    REVENKO("revenko", "Ревенко Л.М. (каб. 28)"),
    ROMANOVSKAYA("romanovskaya", "Романовская А.А. (каб. 30)");

    companion object {
        fun fromKey(key: String?): Subgroup =
            entries.firstOrNull { it.key == key } ?: REVENKO
    }
}

enum class WidgetTheme(
    val key: String,
    val title: String,
    val previewColorHex: String,
    val cardBgRes: Int,
    val pillBgRes: Int,
    val breakPillBgRes: Int,
    val roomPillBgRes: Int,
    val progressLessonViewId: Int,
    val isLight: Boolean,
    val primaryHex: String,
    val secondaryHex: String,
    val footerHex: String,
    val accentHex: String,
    val pillTextHex: String,
    val breakPillTextHex: String,
    val roomTextHex: String,
    val dividerHex: String,
    val breakAccentHex: String
) {
    MY_BLUE(
        key = "my_blue", title = "Моя синяя", previewColorHex = "#38BDF8",
        cardBgRes = R.drawable.bg_widget_card, pillBgRes = R.drawable.bg_pill_lesson,
        breakPillBgRes = R.drawable.bg_pill_break, roomPillBgRes = R.drawable.bg_pill_room,
        progressLessonViewId = R.id.progress_lesson_my_blue, isLight = false,
        primaryHex = "#F8FAFC", secondaryHex = "#94A3B8", footerHex = "#CBD5E1",
        accentHex = "#7DD3FC", pillTextHex = "#BAE6FD", breakPillTextHex = "#FDE68A",
        roomTextHex = "#E2E8F0", dividerHex = "#263654", breakAccentHex = "#FCD34D"
    ),
    BLUE(
        key = "blue", title = "Синяя", previewColorHex = "#2563EB",
        cardBgRes = R.drawable.bg_card_blue, pillBgRes = R.drawable.bg_pill_blue,
        breakPillBgRes = R.drawable.bg_pill_break, roomPillBgRes = R.drawable.bg_pill_room,
        progressLessonViewId = R.id.progress_lesson_blue, isLight = false,
        primaryHex = "#EFF6FF", secondaryHex = "#93C5FD", footerHex = "#DBEAFE",
        accentHex = "#60A5FA", pillTextHex = "#DBEAFE", breakPillTextHex = "#FDE68A",
        roomTextHex = "#EFF6FF", dividerHex = "#1E40AF", breakAccentHex = "#FCD34D"
    ),
    RED(
        key = "red", title = "Красная", previewColorHex = "#E11D48",
        cardBgRes = R.drawable.bg_card_red, pillBgRes = R.drawable.bg_pill_red,
        breakPillBgRes = R.drawable.bg_pill_break, roomPillBgRes = R.drawable.bg_pill_room,
        progressLessonViewId = R.id.progress_lesson_red, isLight = false,
        primaryHex = "#FFF1F2", secondaryHex = "#FDA4AF", footerHex = "#FECDD3",
        accentHex = "#FB7185", pillTextHex = "#FECDD3", breakPillTextHex = "#FDE68A",
        roomTextHex = "#FFE4E6", dividerHex = "#7F1D1D", breakAccentHex = "#FDE047"
    ),
    AMBER(
        key = "amber", title = "Персик", previewColorHex = "#F59E0B",
        cardBgRes = R.drawable.bg_card_amber, pillBgRes = R.drawable.bg_pill_amber,
        breakPillBgRes = R.drawable.bg_pill_break_light, roomPillBgRes = R.drawable.bg_pill_room_light,
        progressLessonViewId = R.id.progress_lesson_amber, isLight = true,
        primaryHex = "#451A03", secondaryHex = "#92400E", footerHex = "#78350F",
        accentHex = "#D97706", pillTextHex = "#92400E", breakPillTextHex = "#B45309",
        roomTextHex = "#78350F", dividerHex = "#E6C78A", breakAccentHex = "#B45309"
    ),
    GREEN(
        key = "green", title = "Зелёная", previewColorHex = "#10B981",
        cardBgRes = R.drawable.bg_card_green, pillBgRes = R.drawable.bg_pill_finished,
        breakPillBgRes = R.drawable.bg_pill_break, roomPillBgRes = R.drawable.bg_pill_room,
        progressLessonViewId = R.id.progress_lesson_green, isLight = false,
        primaryHex = "#ECFDF5", secondaryHex = "#6EE7B7", footerHex = "#A7F3D0",
        accentHex = "#34D399", pillTextHex = "#A7F3D0", breakPillTextHex = "#FDE68A",
        roomTextHex = "#D1FAE5", dividerHex = "#14532D", breakAccentHex = "#FDE047"
    ),
    WHITE(
        key = "white", title = "Белая", previewColorHex = "#F8FAFC",
        cardBgRes = R.drawable.bg_card_white, pillBgRes = R.drawable.bg_pill_white,
        breakPillBgRes = R.drawable.bg_pill_break_light, roomPillBgRes = R.drawable.bg_pill_room_light,
        progressLessonViewId = R.id.progress_lesson_white, isLight = true,
        primaryHex = "#0F172A", secondaryHex = "#475569", footerHex = "#334155",
        accentHex = "#2563EB", pillTextHex = "#1D4ED8", breakPillTextHex = "#B45309",
        roomTextHex = "#1E293B", dividerHex = "#CBD5E1", breakAccentHex = "#D97706"
    ),
    BLACK(
        key = "black", title = "Чёрная", previewColorHex = "#18181B",
        cardBgRes = R.drawable.bg_card_black, pillBgRes = R.drawable.bg_pill_black,
        breakPillBgRes = R.drawable.bg_pill_break, roomPillBgRes = R.drawable.bg_pill_room,
        progressLessonViewId = R.id.progress_lesson_black, isLight = false,
        primaryHex = "#FAFAFA", secondaryHex = "#A1A1AA", footerHex = "#D4D4D8",
        accentHex = "#FFFFFF", pillTextHex = "#F4F4F5", breakPillTextHex = "#FDE68A",
        roomTextHex = "#E4E4E7", dividerHex = "#27272A", breakAccentHex = "#FCD34D"
    );

    fun primaryColor() = Color.parseColor(primaryHex)
    fun secondaryColor() = Color.parseColor(secondaryHex)
    fun footerColor() = Color.parseColor(footerHex)
    fun accentColor() = Color.parseColor(accentHex)
    fun pillTextColor() = Color.parseColor(pillTextHex)
    fun breakPillTextColor() = Color.parseColor(breakPillTextHex)
    fun roomTextColor() = Color.parseColor(roomTextHex)
    fun dividerColor() = Color.parseColor(dividerHex)
    fun breakAccentColor() = Color.parseColor(breakAccentHex)

    companion object {
        fun fromKey(key: String?): WidgetTheme =
            entries.firstOrNull { it.key == key } ?: MY_BLUE
    }
}

data class WidgetSettings(
    val subgroup: Subgroup,
    val theme: WidgetTheme,
    val bgAlpha: Int,
    val showTeacher: Boolean,
    val showProgress: Boolean,
    val largeTimer: Boolean,
    val lockscreenNotif: Boolean,
    val vibrateBeforeBell: Boolean,
    val vibrateMinutes: Int,
    val highlightHomework: Boolean
)

data class QuickNote(
    val tag: String,
    val topic: String
) {
    fun formatted(): String = when {
        tag.isNotBlank() && topic.isNotBlank() -> "$tag: $topic"
        tag.isNotBlank() -> tag
        else -> topic
    }
}

data class UpcomingDaySchedule(
    val date: LocalDate,
    val title: String,
    val lessons: List<Lesson>,
    val isToday: Boolean
)

data class Lesson(
    val number: Int,
    val subject: String,
    val teacher: String,
    val room: String,
    val start: LocalTime,
    val end: LocalTime,
    val note: String = ""
) {
    private val fmt: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    val startFormatted: String get() = start.format(fmt)
    val endFormatted: String get() = end.format(fmt)

    fun formattedRoom(): String = when {
        room.isBlank() -> "—"
        room.all { it.isDigit() } -> "каб. $room"
        else -> room
    }

    fun shortRoom(): String = when {
        room.isBlank() -> "—"
        room.all { it.isDigit() } -> room
        room.lowercase().contains("спорт") -> "зал"
        else -> room
    }
}

sealed interface ScheduleState {
    data class BeforeLessons(val firstLesson: Lesson, val secondLesson: Lesson?) : ScheduleState
    data class InLesson(val current: Lesson, val next: Lesson?) : ScheduleState
    data class OnBreak(val previous: Lesson, val next: Lesson) : ScheduleState
    data class Finished(
        val isWeekend: Boolean,
        val nextDayName: String,
        val nextDayLessons: List<Lesson>,
        val nextDayDate: LocalDate = LocalDate.now().plusDays(1)
    ) : ScheduleState
}

object ScheduleRepository {
    fun cleanupExpiredQuickNotes(context: Context) {
        val prefs = context.getSharedPreferences(QUICK_NOTES_PREFS_NAME, Context.MODE_PRIVATE)
        val today = LocalDate.now()
        var editor: android.content.SharedPreferences.Editor? = null
        prefs.all.keys.forEach { k ->
            val datePart = k.substringBefore("_")
            val d = runCatching { LocalDate.parse(datePart) }.getOrNull()
            if (d != null && d.isBefore(today)) {
                if (editor == null) editor = prefs.edit()
                editor?.remove(k)
            }
        }
        editor?.apply()
    }

    private const val PREFS_NAME = "widget_prefs"
    private const val CUSTOM_PREFS_NAME = "custom_schedule_prefs"
    private const val OVERRIDE_PREFS_NAME = "date_overrides_prefs"
    private const val DNEVNIK_SCHEDULE_PREFS_NAME = "dnevnik_schedule_prefs"
    private const val QUICK_NOTES_PREFS_NAME = "quick_notes_prefs"

    private const val KEY_SUBGROUP = "subgroup"
    private const val KEY_THEME = "theme"
    private const val KEY_ALPHA = "bg_alpha"
    private const val KEY_SHOW_TEACHER = "show_teacher"
    private const val KEY_SHOW_PROGRESS = "show_progress"
    private const val KEY_LARGE_TIMER = "large_timer"
    private const val KEY_LOCKSCREEN_NOTIF = "lockscreen_notif"
    private const val KEY_VIBRATE_BELL = "vibrate_bell"
    private const val KEY_VIBRATE_MIN = "vibrate_min"
    private const val KEY_HIGHLIGHT_HOMEWORK = "highlight_homework"
    private const val KEY_USE_DNEVNIK_SCHEDULE = "use_dnevnik_schedule"

    private const val KEY_DN_LAST_SYNC_MS = "meta_last_sync_ms"
    private const val KEY_DN_MAX_DATE = "meta_max_date"

    private val timeFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    private val shortDateFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM")

    fun getSettings(context: Context): WidgetSettings {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return WidgetSettings(
            subgroup = Subgroup.fromKey(prefs.getString(KEY_SUBGROUP, Subgroup.REVENKO.key)),
            theme = WidgetTheme.fromKey(prefs.getString(KEY_THEME, WidgetTheme.MY_BLUE.key)),
            bgAlpha = prefs.getInt(KEY_ALPHA, 255),
            showTeacher = prefs.getBoolean(KEY_SHOW_TEACHER, true),
            showProgress = prefs.getBoolean(KEY_SHOW_PROGRESS, true),
            largeTimer = prefs.getBoolean(KEY_LARGE_TIMER, false),
            lockscreenNotif = prefs.getBoolean(KEY_LOCKSCREEN_NOTIF, false),
            vibrateBeforeBell = prefs.getBoolean(KEY_VIBRATE_BELL, false),
            vibrateMinutes = prefs.getInt(KEY_VIBRATE_MIN, 1).coerceIn(1, 2),
            highlightHomework = prefs.getBoolean(KEY_HIGHLIGHT_HOMEWORK, true)
        )
    }

    fun saveSettings(context: Context, settings: WidgetSettings) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SUBGROUP, settings.subgroup.key)
            .putString(KEY_THEME, settings.theme.key)
            .putInt(KEY_ALPHA, settings.bgAlpha)
            .putBoolean(KEY_SHOW_TEACHER, settings.showTeacher)
            .putBoolean(KEY_SHOW_PROGRESS, settings.showProgress)
            .putBoolean(KEY_LARGE_TIMER, settings.largeTimer)
            .putBoolean(KEY_LOCKSCREEN_NOTIF, settings.lockscreenNotif)
            .putBoolean(KEY_VIBRATE_BELL, settings.vibrateBeforeBell)
            .putInt(KEY_VIBRATE_MIN, settings.vibrateMinutes)
            .putBoolean(KEY_HIGHLIGHT_HOMEWORK, settings.highlightHomework)
            .apply()
    }

    fun isDnevnikScheduleEnabled(context: Context): Boolean {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_USE_DNEVNIK_SCHEDULE, true)
    }

    fun setDnevnikScheduleEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_USE_DNEVNIK_SCHEDULE, enabled)
            .apply()
    }

    fun hasCustomSchedule(context: Context): Boolean {
        return context.getSharedPreferences(CUSTOM_PREFS_NAME, Context.MODE_PRIVATE).all.isNotEmpty()
    }

    fun hasCustomDay(context: Context, day: DayOfWeek): Boolean {
        return context.getSharedPreferences(CUSTOM_PREFS_NAME, Context.MODE_PRIVATE)
            .contains(day.name)
    }

    fun clearCustomDay(context: Context, day: DayOfWeek) {
        context.getSharedPreferences(CUSTOM_PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(day.name)
            .apply()
    }

    fun resetAllDateOverrides(context: Context) {
        context.getSharedPreferences(OVERRIDE_PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .apply()
    }

    private fun serializeLessons(lessons: List<Lesson>): JSONArray {
        val arr = JSONArray()
        lessons.sortedWith(compareBy<Lesson> { it.start }.thenBy { it.number }).forEach { l ->
            arr.put(JSONObject().apply {
                put("number", l.number)
                put("subject", l.subject)
                put("teacher", l.teacher)
                put("room", l.room)
                put("start", l.start.format(timeFmt))
                put("end", l.end.format(timeFmt))
                if (l.note.isNotBlank()) put("note", l.note)
            })
        }
        return arr
    }

    private fun deserializeLessons(arr: JSONArray): List<Lesson> {
        val result = mutableListOf<Lesson>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            result.add(
                Lesson(
                    number = o.optInt("number", i + 1),
                    subject = o.optString("subject", "Урок"),
                    teacher = o.optString("teacher", ""),
                    room = o.optString("room", ""),
                    start = LocalTime.parse(o.getString("start"), timeFmt),
                    end = LocalTime.parse(o.getString("end"), timeFmt),
                    note = o.optString("note", "")
                )
            )
        }
        return result.sortedWith(compareBy<Lesson> { it.start }.thenBy { it.number })
    }

    fun saveDayLessons(context: Context, day: DayOfWeek, lessons: List<Lesson>) {
        context.getSharedPreferences(CUSTOM_PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(day.name, serializeLessons(lessons).toString())
            .apply()
    }

    fun resetCustomSchedule(context: Context) {
        context.getSharedPreferences(CUSTOM_PREFS_NAME, Context.MODE_PRIVATE).edit().clear().apply()
    }

    // Временные замены на конкретную дату (ручной редактор)
    fun hasDateOverride(context: Context, date: LocalDate): Boolean {
        return context.getSharedPreferences(OVERRIDE_PREFS_NAME, Context.MODE_PRIVATE)
            .contains(date.toString())
    }

    fun saveDateOverride(context: Context, date: LocalDate, lessons: List<Lesson>) {
        val prefs = context.getSharedPreferences(OVERRIDE_PREFS_NAME, Context.MODE_PRIVATE)
        val editor = prefs.edit()
        val cutoff = LocalDate.now().minusDays(1)
        prefs.all.keys.forEach { key ->
            runCatching { LocalDate.parse(key) }.getOrNull()?.let { d ->
                if (d.isBefore(cutoff)) editor.remove(key)
            }
        }
        editor.putString(date.toString(), serializeLessons(lessons).toString()).apply()
    }

    fun clearDateOverride(context: Context, date: LocalDate) {
        context.getSharedPreferences(OVERRIDE_PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(date.toString())
            .apply()
    }

    // Синхронизированное расписание из Дневник.ру (по конкретным датам)
    fun saveDnevnikScheduleDays(
        context: Context,
        days: Map<LocalDate, List<Lesson>>,
        syncTimeMs: Long = System.currentTimeMillis()
    ): Boolean {
        val prefs = context.getSharedPreferences(DNEVNIK_SCHEDULE_PREFS_NAME, Context.MODE_PRIVATE)
        val editor = prefs.edit()
        val cutoff = LocalDate.now().minusDays(5)
        var changed = false

        prefs.all.keys.forEach { key ->
            runCatching { LocalDate.parse(key) }.getOrNull()?.let { d ->
                if (d.isBefore(cutoff)) editor.remove(key)
            }
        }

        days.forEach { (date, lessons) ->
            val key = date.toString()
            val serialized = serializeLessons(lessons).toString()
            if (prefs.getString(key, null) != serialized) {
                changed = true
            }
            editor.putString(key, serialized)
        }

        val maxDate = days.keys.maxOrNull()
        editor.putLong(KEY_DN_LAST_SYNC_MS, syncTimeMs)
        if (maxDate != null) editor.putString(KEY_DN_MAX_DATE, maxDate.toString())
        editor.apply()
        return changed
    }

    fun clearDnevnikSchedule(context: Context) {
        context.getSharedPreferences(DNEVNIK_SCHEDULE_PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .apply()
    }

    fun hasDnevnikScheduleForDate(context: Context, date: LocalDate): Boolean {
        return context.getSharedPreferences(DNEVNIK_SCHEDULE_PREFS_NAME, Context.MODE_PRIVATE)
            .contains(date.toString())
    }

    fun getDnevnikScheduleSyncInfo(context: Context): Pair<Long, LocalDate?> {
        val prefs = context.getSharedPreferences(DNEVNIK_SCHEDULE_PREFS_NAME, Context.MODE_PRIVATE)
        val syncMs = prefs.getLong(KEY_DN_LAST_SYNC_MS, 0L)
        val maxDate = prefs.getString(KEY_DN_MAX_DATE, null)?.let {
            runCatching { LocalDate.parse(it) }.getOrNull()
        }
        return syncMs to maxDate
    }

    fun latestDnevnikLessonsForDayOfWeek(context: Context, day: DayOfWeek): List<Lesson>? {
        val prefs = context.getSharedPreferences(DNEVNIK_SCHEDULE_PREFS_NAME, Context.MODE_PRIVATE)
        val today = LocalDate.now()
        val entries = mutableListOf<Pair<LocalDate, List<Lesson>>>()

        prefs.all.forEach { (k, v) ->
            val date = runCatching { LocalDate.parse(k) }.getOrNull() ?: return@forEach
            if (date.dayOfWeek != day) return@forEach
            val raw = v as? String ?: return@forEach
            val parsed = runCatching { deserializeLessons(JSONArray(raw)) }.getOrNull() ?: return@forEach
            entries.add(date to parsed)
        }

        if (entries.isEmpty()) return null

        val upcoming = entries.filter { !it.first.isBefore(today) }.sortedBy { it.first }
        val past = entries.filter { it.first.isBefore(today) }.sortedByDescending { it.first }

        upcoming.firstOrNull { it.second.isNotEmpty() }?.let { return it.second }
        past.firstOrNull { it.second.isNotEmpty() }?.let { return it.second }
        return upcoming.firstOrNull()?.second ?: past.firstOrNull()?.second
    }

    fun editorLessonsForDay(context: Context, day: DayOfWeek, subgroup: Subgroup): List<Lesson> {
        if (hasCustomDay(context, day)) {
            return lessonsForDay(context, day, subgroup)
        }
        if (isDnevnikScheduleEnabled(context)) {
            latestDnevnikLessonsForDayOfWeek(context, day)?.let { return it }
        }
        return lessonsForDay(context, day, subgroup)
    }

    fun isDnevnikSubstitution(context: Context, date: LocalDate, subgroup: Subgroup): Boolean {
        if (!isDnevnikScheduleEnabled(context)) return false
        if (hasDateOverride(context, date)) return false
        if (hasCustomDay(context, date.dayOfWeek)) return false
        val prefs = context.getSharedPreferences(DNEVNIK_SCHEDULE_PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(date.toString(), null) ?: return false

        val dnLessons = runCatching { deserializeLessons(JSONArray(raw)) }.getOrNull() ?: return false
        val regular = lessonsForDay(context, date.dayOfWeek, subgroup)

        if (dnLessons.size != regular.size) return true
        for (i in dnLessons.indices) {
            val a = dnLessons[i]
            val b = regular[i]
            if (a.number != b.number ||
                SubjectMatcher.canonicalKey(a.subject) != SubjectMatcher.canonicalKey(b.subject) ||
                a.start != b.start ||
                a.end != b.end ||
                !a.room.trim().equals(b.room.trim(), ignoreCase = true)
            ) {
                return true
            }
        }
        return false
    }

    fun guessTeacherForLesson(
        context: Context,
        subject: String,
        room: String,
        subgroup: Subgroup
    ): String {
        val key = SubjectMatcher.canonicalKey(subject)
        val cleanRoom = room.trim()
        if (key == "информатика" || key == "практикум по инф") {
            return when (cleanRoom) {
                "28" -> "Ревенко Л.М."
                "30" -> "Романовская А.А."
                else -> if (subgroup == Subgroup.ROMANOVSKAYA) "Романовская А.А." else "Ревенко Л.М."
            }
        }

        listOf(
            DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY,
            DayOfWeek.THURSDAY, DayOfWeek.FRIDAY, DayOfWeek.SATURDAY
        ).forEach { day ->
            editorLessonsForDay(context, day, subgroup).forEach { l ->
                if (l.teacher.isNotBlank() && SubjectMatcher.canonicalKey(l.subject) == key) {
                    return l.teacher
                }
            }
            lessonsForDay(context, day, subgroup).forEach { l ->
                if (l.teacher.isNotBlank() && SubjectMatcher.canonicalKey(l.subject) == key) {
                    return l.teacher
                }
            }
        }

        baseSchedule.values.flatten().forEach { l ->
            if (l.teacher.isNotBlank() && SubjectMatcher.canonicalKey(l.subject) == key) {
                return l.teacher
            }
        }
        return ""
    }

    fun defaultBellSlot(dayOfWeek: DayOfWeek, lessonNumber: Int): Pair<LocalTime, LocalTime> {
        baseSchedule[dayOfWeek]?.firstOrNull { it.number == lessonNumber }?.let {
            return it.start to it.end
        }
        return when (lessonNumber) {
            1 -> t(8, 0) to t(8, 40)
            2 -> t(8, 50) to t(9, 30)
            3 -> t(9, 45) to t(10, 25)
            4 -> t(10, 40) to t(11, 20)
            5 -> t(11, 35) to t(12, 15)
            6 -> t(12, 25) to t(13, 5)
            7 -> t(13, 15) to t(13, 55)
            8 -> t(14, 0) to t(14, 40)
            else -> {
                val safeNum = lessonNumber.coerceAtLeast(1)
                val start = t(14, 0).plusMinutes(((safeNum - 8) * 50).toLong())
                start to start.plusMinutes(40)
            }
        }
    }

    // Быстрые заметки к урокам на конкретную дату
    private fun quickNoteKey(date: LocalDate, lesson: Lesson): String =
        "${date}_${lesson.startFormatted}"

    fun getQuickNote(context: Context, date: LocalDate, lesson: Lesson): QuickNote? {
        val prefs = context.getSharedPreferences(QUICK_NOTES_PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(quickNoteKey(date, lesson), null) ?: return null
        return runCatching {
            val obj = JSONObject(raw)
            QuickNote(
                tag = obj.optString("tag", ""),
                topic = obj.optString("topic", "")
            )
        }.getOrNull()
    }

    fun saveQuickNote(context: Context, date: LocalDate, lesson: Lesson, note: QuickNote) {
        val prefs = context.getSharedPreferences(QUICK_NOTES_PREFS_NAME, Context.MODE_PRIVATE)
        val editor = prefs.edit()
        val cutoff = LocalDate.now().minusDays(1)
        prefs.all.keys.forEach { k ->
            val datePart = k.substringBefore("_")
            runCatching { LocalDate.parse(datePart) }.getOrNull()?.let { d ->
                if (d.isBefore(cutoff)) editor.remove(k)
            }
        }
        val key = quickNoteKey(date, lesson)
        if (note.tag.isBlank() && note.topic.isBlank()) {
            editor.remove(key)
        } else {
            val json = JSONObject().apply {
                put("tag", note.tag.trim())
                put("topic", note.topic.trim())
            }
            editor.putString(key, json.toString())
        }
        editor.apply()
    }

    fun clearQuickNote(context: Context, date: LocalDate, lesson: Lesson) {
        context.getSharedPreferences(QUICK_NOTES_PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(quickNoteKey(date, lesson))
            .apply()
    }

    // Экспорт и импорт (код)
    fun exportScheduleJson(context: Context): String {
        val subgroup = getSettings(context).subgroup
        val daysObj = JSONObject()
        listOf(
            DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY,
            DayOfWeek.THURSDAY, DayOfWeek.FRIDAY, DayOfWeek.SATURDAY
        ).forEach { day ->
            daysObj.put(day.name, serializeLessons(editorLessonsForDay(context, day, subgroup)))
        }
        val root = JSONObject().apply {
            put("v", 1)
            put("days", daysObj)
        }
        return root.toString()
    }

    fun importScheduleJson(context: Context, rawText: String): Result<Int> {
        return runCatching {
            val trimmed = rawText.trim()
            val startIdx = trimmed.indexOf('{')
            val endIdx = trimmed.lastIndexOf('}')
            require(startIdx >= 0 && endIdx > startIdx) { "Неверный формат данных" }

            val root = JSONObject(trimmed.substring(startIdx, endIdx + 1))
            val daysObj = root.getJSONObject("days")
            val editor = context.getSharedPreferences(CUSTOM_PREFS_NAME, Context.MODE_PRIVATE).edit()
            var totalLessons = 0

            val validDays = listOf(
                DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY,
                DayOfWeek.THURSDAY, DayOfWeek.FRIDAY, DayOfWeek.SATURDAY
            )
            validDays.forEach { day ->
                if (daysObj.has(day.name)) {
                    val lessons = deserializeLessons(daysObj.getJSONArray(day.name))
                    totalLessons += lessons.size
                    editor.putString(day.name, serializeLessons(lessons).toString())
                }
            }
            editor.apply()
            totalLessons
        }
    }

    // Экспорт читаемым текстом
    fun formatLessonsAsText(title: String, lessons: List<Lesson>): String {
        val sb = StringBuilder()
        sb.append(title).append(":\n")
        if (lessons.isEmpty()) {
            sb.append("Выходной (уроков нет)")
            return sb.toString()
        }
        lessons.forEach { l ->
            sb.append("${l.number}. ${l.startFormatted}–${l.endFormatted} — ${l.subject}")
            if (l.room.isNotBlank()) sb.append(" (${l.formattedRoom()})")
            if (l.note.isNotBlank()) sb.append(" [${l.note}]")
            sb.append("\n")
        }
        return sb.toString().trimEnd()
    }

    fun exportWeekAsText(context: Context, subgroup: Subgroup): String {
        val days = listOf(
            DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY,
            DayOfWeek.THURSDAY, DayOfWeek.FRIDAY, DayOfWeek.SATURDAY
        )
        val sb = StringBuilder()
        days.forEach { day ->
            val lessons = editorLessonsForDay(context, day, subgroup)
            if (lessons.isNotEmpty()) {
                if (sb.isNotEmpty()) sb.append("\n\n")
                sb.append(formatLessonsAsText(dayNameRu(day), lessons))
            }
        }
        return if (sb.isEmpty()) "Расписание пусто" else sb.toString()
    }

    private fun t(h: Int, m: Int): LocalTime = LocalTime.of(h, m)

    private val baseSchedule: Map<DayOfWeek, List<Lesson>> = mapOf(
        DayOfWeek.MONDAY to listOf(
            Lesson(1, "Разговоры о важном", "Серегина А.О.", "49", t(8, 0), t(8, 30)),
            Lesson(2, "Литература", "Агапова М.А.", "46", t(8, 35), t(9, 15)),
            Lesson(3, "Английский язык", "Серегина А.О.", "49", t(9, 20), t(10, 0)),
            Lesson(4, "Литература", "Агапова М.А.", "46", t(10, 15), t(10, 55)),
            Lesson(5, "Алгебра", "Первых О.В.", "5", t(11, 10), t(11, 50)),
            Lesson(6, "История", "Маджанова Ж.Б.", "80", t(12, 5), t(12, 45)),
            Lesson(7, "Химия", "Кавлакан Л.Е.", "58", t(12, 50), t(13, 30)),
            Lesson(8, "ОБЗР", "Павленко Д.К.", "59", t(13, 35), t(14, 15))
        ),
        DayOfWeek.TUESDAY to listOf(
            Lesson(2, "Обществознание", "Сарф Г.В.", "84", t(8, 50), t(9, 30)),
            Lesson(3, "История", "Маджанова Ж.Б.", "80", t(9, 45), t(10, 25)),
            Lesson(4, "Обществознание", "Сарф Г.В.", "84", t(10, 40), t(11, 20)),
            Lesson(5, "Информатика", "Ревенко Л.М.", "28", t(11, 35), t(12, 15)),
            Lesson(6, "Геометрия", "Первых О.В.", "5", t(12, 25), t(13, 5)),
            Lesson(7, "Информатика", "Ревенко Л.М.", "28", t(13, 15), t(13, 55)),
            Lesson(8, "Геометрия", "Первых О.В.", "5", t(14, 0), t(14, 40))
        ),
        DayOfWeek.WEDNESDAY to listOf(
            Lesson(2, "Физкультура", "Кавлакан М.П.", "спортзал", t(8, 50), t(9, 30)),
            Lesson(3, "Русский язык", "Агапова М.А.", "46", t(9, 45), t(10, 25)),
            Lesson(4, "Алгебра", "Первых О.В.", "5", t(10, 40), t(11, 20)),
            Lesson(5, "Вероятность", "Первых О.В.", "5", t(11, 35), t(12, 15)),
            Lesson(6, "Биология", "Микитюк Е.Н.", "7", t(12, 25), t(13, 5)),
            Lesson(7, "Информатика", "Ревенко Л.М.", "28", t(13, 15), t(13, 55)),
            Lesson(8, "Английский язык", "Серегина А.О.", "49", t(14, 0), t(14, 40))
        ),
        DayOfWeek.THURSDAY to listOf(
            Lesson(1, "Россия — мои горизонты", "Серегина А.О.", "49", t(8, 0), t(8, 30)),
            Lesson(2, "Русский язык", "Агапова М.А.", "46", t(8, 35), t(9, 15)),
            Lesson(3, "Информатика", "Ревенко Л.М.", "28", t(9, 20), t(10, 0)),
            Lesson(4, "Физика", "Исмагилова Д.Г.", "35", t(10, 15), t(10, 55)),
            Lesson(5, "Инд. проект", "Султанкина Н.Е.", "35", t(11, 10), t(11, 50)),
            Lesson(6, "Практикум по инф.", "Ревенко Л.М.", "28", t(12, 5), t(12, 45)),
            Lesson(7, "Геометрия", "Первых О.В.", "5", t(12, 50), t(13, 30))
        ),
        DayOfWeek.FRIDAY to listOf(
            Lesson(1, "Алгебра", "Первых О.В.", "5", t(8, 0), t(8, 40)),
            Lesson(2, "Английский язык", "Серегина А.О.", "49", t(8, 50), t(9, 30)),
            Lesson(3, "Физкультура", "Кавлакан М.П.", "спортзал", t(9, 45), t(10, 25)),
            Lesson(4, "Физика", "Исмагилова Д.Г.", "35", t(10, 40), t(11, 20)),
            Lesson(5, "География", "Баранова Н.В.", "20", t(11, 35), t(12, 15)),
            Lesson(6, "Алгебра", "Первых О.В.", "5", t(12, 25), t(13, 5)),
            Lesson(7, "Литература", "Агапова М.А.", "46", t(13, 15), t(13, 55))
        )
    )

    fun lessonsForDay(context: Context, day: DayOfWeek, subgroup: Subgroup): List<Lesson> {
        val customPrefs = context.getSharedPreferences(CUSTOM_PREFS_NAME, Context.MODE_PRIVATE)
        if (customPrefs.contains(day.name)) {
            val raw = customPrefs.getString(day.name, "[]") ?: "[]"
            return deserializeLessons(JSONArray(raw))
        }
        val list = baseSchedule[day] ?: return emptyList()
        if (subgroup == Subgroup.REVENKO) return list
        return list.map { lesson ->
            if (lesson.subject == "Информатика" || lesson.subject == "Практикум по инф.") {
                lesson.copy(teacher = "Романовская А.А.", room = "30")
            } else {
                lesson
            }
        }
    }

    fun lessonsForDate(context: Context, date: LocalDate, subgroup: Subgroup): List<Lesson> {
        val overridePrefs = context.getSharedPreferences(OVERRIDE_PREFS_NAME, Context.MODE_PRIVATE)
        val key = date.toString()

        val rawList = when {
            // 1. Ручная замена на конкретную дату (самый высокий приоритет)
            overridePrefs.contains(key) -> {
                val raw = overridePrefs.getString(key, "[]") ?: "[]"
                deserializeLessons(JSONArray(raw))
            }
            // 2. Постоянное расписание, отредактированное пользователем (не затирается Дневником)
            hasCustomDay(context, date.dayOfWeek) -> {
                lessonsForDay(context, date.dayOfWeek, subgroup)
            }
            // 3. Автоматическое расписание из Дневник.ру
            isDnevnikScheduleEnabled(context) -> {
                val dnPrefs = context.getSharedPreferences(DNEVNIK_SCHEDULE_PREFS_NAME, Context.MODE_PRIVATE)
                if (dnPrefs.contains(key)) {
                    val raw = dnPrefs.getString(key, "[]") ?: "[]"
                    runCatching { deserializeLessons(JSONArray(raw)) }
                        .getOrElse { lessonsForDay(context, date.dayOfWeek, subgroup) }
                } else {
                    lessonsForDay(context, date.dayOfWeek, subgroup)
                }
            }
            // 4. Встроенное базовое расписание
            else -> lessonsForDay(context, date.dayOfWeek, subgroup)
        }

        return rawList.map { lesson ->
            val quick = getQuickNote(context, date, lesson)?.formatted().orEmpty()
            val combinedNote = when {
                quick.isNotBlank() && lesson.note.isNotBlank() -> "$quick • ${lesson.note}"
                quick.isNotBlank() -> quick
                else -> lesson.note
            }
            if (combinedNote == lesson.note) lesson else lesson.copy(note = combinedNote)
        }
    }

    fun getDaySchedule(
        context: Context,
        date: LocalDate,
        subgroup: Subgroup = Subgroup.REVENKO,
        today: LocalDate = LocalDate.now()
    ): UpcomingDaySchedule {
        val lessons = lessonsForDate(context, date, subgroup)
        val dayName = dayNameRu(date.dayOfWeek)
        val dateStr = date.format(shortDateFmt)
        val prefix = when (date) {
            today -> "Сегодня"
            today.plusDays(1) -> "Завтра"
            today.minusDays(1) -> "Вчера"
            else -> null
        }
        val title = if (prefix != null) {
            "$prefix • $dayName ($dateStr)"
        } else {
            "$dayName • $dateStr"
        }
        return UpcomingDaySchedule(
            date = date,
            title = title,
            lessons = lessons,
            isToday = date == today
        )
    }

    fun getUpcomingDaySchedule(
        context: Context,
        now: LocalDateTime = LocalDateTime.now(),
        subgroup: Subgroup = Subgroup.REVENKO
    ): UpcomingDaySchedule {
        val today = now.toLocalDate()
        val todayLessons = lessonsForDate(context, today, subgroup)
        if (todayLessons.isNotEmpty() && now.toLocalTime().isBefore(todayLessons.last().end)) {
            return UpcomingDaySchedule(
                date = today,
                title = "Сегодня • ${dayNameRu(today.dayOfWeek)} (${today.format(shortDateFmt)})",
                lessons = todayLessons,
                isToday = true
            )
        }

        for (offset in 1..14) {
            val candidate = today.plusDays(offset.toLong())
            val lessons = lessonsForDate(context, candidate, subgroup)
            if (lessons.isNotEmpty()) {
                val prefix = if (offset == 1) "Завтра" else "Ближайший день"
                return UpcomingDaySchedule(
                    date = candidate,
                    title = "$prefix • ${dayNameRu(candidate.dayOfWeek)} (${candidate.format(shortDateFmt)})",
                    lessons = lessons,
                    isToday = false
                )
            }
        }

        return UpcomingDaySchedule(today, "Расписание не задано", emptyList(), false)
    }

    fun getCurrentState(
        context: Context,
        now: LocalDateTime = LocalDateTime.now(),
        subgroup: Subgroup = Subgroup.REVENKO
    ): ScheduleState {
        val date = now.toLocalDate()
        val time = now.toLocalTime()
        val todayLessons = lessonsForDate(context, date, subgroup)

        if (todayLessons.isEmpty()) {
            val (nextTitle, nextLessons, nextDate) = getNextSchoolDay(context, date, subgroup)
            return ScheduleState.Finished(
                isWeekend = true,
                nextDayName = nextTitle,
                nextDayLessons = nextLessons,
                nextDayDate = nextDate
            )
        }

        val first = todayLessons.first()
        if (time.isBefore(first.start)) {
            return ScheduleState.BeforeLessons(first, todayLessons.getOrNull(1))
        }

        for (i in todayLessons.indices) {
            val lesson = todayLessons[i]
            val next = todayLessons.getOrNull(i + 1)

            if (!time.isBefore(lesson.start) && time.isBefore(lesson.end)) {
                return ScheduleState.InLesson(lesson, next)
            }
            if (next != null && !time.isBefore(lesson.end) && time.isBefore(next.start)) {
                return ScheduleState.OnBreak(lesson, next)
            }
        }

        val (nextTitle, nextLessons, nextDate) = getNextSchoolDay(context, date, subgroup)
        return ScheduleState.Finished(false, nextTitle, nextLessons, nextDate)
    }

    private fun dayNameRu(day: DayOfWeek): String = when (day) {
        DayOfWeek.MONDAY -> "Понедельник"
        DayOfWeek.TUESDAY -> "Вторник"
        DayOfWeek.WEDNESDAY -> "Среда"
        DayOfWeek.THURSDAY -> "Четверг"
        DayOfWeek.FRIDAY -> "Пятница"
        DayOfWeek.SATURDAY -> "Суббота"
        DayOfWeek.SUNDAY -> "Воскресенье"
    }

    private fun dayGenitiveTitle(day: DayOfWeek, isTomorrow: Boolean): String {
        val name = dayNameRu(day)
        return if (isTomorrow) "Завтра ($name)" else "Расписание: $name"
    }

    private fun getNextSchoolDay(
        context: Context,
        date: LocalDate,
        subgroup: Subgroup
    ): Triple<String, List<Lesson>, LocalDate> {
        for (offset in 1..14) {
            val candidateDate = date.plusDays(offset.toLong())
            val lessons = lessonsForDate(context, candidateDate, subgroup)
            if (lessons.isNotEmpty()) {
                return Triple(
                    dayGenitiveTitle(candidateDate.dayOfWeek, isTomorrow = offset == 1),
                    lessons,
                    candidateDate
                )
            }
        }
        return Triple("Расписание пусто", emptyList(), date.plusDays(1))
    }
}