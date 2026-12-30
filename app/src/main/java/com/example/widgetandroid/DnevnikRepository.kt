package com.example.widgetandroid

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.text.Html
import android.view.Gravity
import android.view.View
import android.webkit.CookieManager
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLDecoder
import java.net.UnknownHostException
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.concurrent.Executors
import java.util.zip.GZIPInputStream
import javax.net.ssl.SSLException
import kotlin.math.abs
import kotlin.math.ceil

data class DnevnikPeriod(
    val id: String,
    val name: String,
    val shortName: String,
    val isDefault: Boolean
)

data class DnevnikProfile(
    val apiUrl: String,
    val personId: String,
    val schoolId: String,
    val groupId: String,
    val groupName: String,
    val studentName: String,
    val schoolName: String,
    val ratingsUrl: String,
    val periods: List<DnevnikPeriod>
)

data class DnevnikMarkEntry(
    val value: String,
    val numericValue: Int?,
    val mood: String,
    val dateEpochSec: Long,
    val workName: String,
    val lessonNumber: Int,
    val comment: String,
    val usedInAverage: Boolean,
    val discoveredAtMs: Long = 0L,
    val lessonTopic: String = ""
)

data class DnevnikCorrectedMark(
    val periodId: String,
    val subjectId: String,
    val subjectName: String,
    val oldValue: String,
    val newValue: String,
    val dateEpochSec: Long,
    val workName: String,
    val lessonNumber: Int,
    val changedAtMs: Long
)

data class DnevnikSubjectGrades(
    val id: String,
    val name: String,
    val averageText: String,
    val averageNumeric: Double?,
    val mood: String,
    val marks: List<DnevnikMarkEntry>,
    val absenceCount: Int,
    val lateCount: Int,
    val illCount: Int
)

data class DnevnikSubjectRatingChange(
    val subjectId: String,
    val subjectName: String,
    val changeValue: String,
    val trend: String
)

data class DnevnikRatingSummary(
    val isPro: Boolean,
    val groupPlace: Int,
    val parallelPlace: Int,
    val groupScalePercent: Int,
    val parallelScalePercent: Int,
    val neighborTrendText: String,
    val subjectChanges: Map<String, DnevnikSubjectRatingChange>
)

data class DnevnikSnapshot(
    val profile: DnevnikProfile,
    val selectedPeriodId: String,
    val subjects: List<DnevnikSubjectGrades>,
    val rating: DnevnikRatingSummary?,
    val lastSyncTimeMs: Long,
    val lastHwSyncCount: Int
)

sealed interface DnevnikSyncResult {
    data class Success(
        val snapshot: DnevnikSnapshot,
        val newHomeworkCount: Int,
        val updatedHomeworkCount: Int,
        val syncedScheduleDays: Int = 0,
        val scheduleChanged: Boolean = false,
        val newMarksCount: Int = 0,
        val correctedMarksCount: Int = 0
    ) : DnevnikSyncResult

    data class NeedReauth(val reason: String) : DnevnikSyncResult
    data class Error(val message: String) : DnevnikSyncResult
}

object SubjectMatcher {

    private val fullDateRegex = Regex("(\\d{1,2})\\.(\\d{2})\\.(\\d{4})")
    private val shortDateRegex = Regex("(\\d{1,2})\\.(\\d{2})")

    fun canonicalKey(raw: String): String {
        val clean = raw.lowercase()
            .replace('ё', 'е')
            .replace(Regex("[^a-zа-я0-9]+"), " ")
            .trim()
        return when {
            clean.contains("алг") -> "алгебра"
            clean.contains("геом") -> "геометрия"
            clean.contains("вероят") -> "вероятность"
            clean.contains("рус") -> "русский язык"
            clean.contains("лит") -> "литература"
            clean.contains("англ") || clean.contains("ин яз") || clean.contains("иностр") -> "английский язык"
            clean.contains("практикум") && clean.contains("инф") -> "практикум по инф"
            clean.contains("информ") -> "информатика"
            clean.contains("истор") -> "история"
            clean.contains("обществ") -> "обществознание"
            clean.contains("физкульт") || clean.contains("физическ") -> "физкультура"
            clean.contains("физик") -> "физика"
            clean.contains("хим") -> "химия"
            clean.contains("биолог") -> "биология"
            clean.contains("географ") -> "география"
            clean.contains("обзр") || clean.contains("обж") -> "обзр"
            clean.contains("проект") -> "инд проект"
            clean.contains("горизонт") -> "россия мои горизонты"
            clean.contains("разговор") -> "разговоры о важном"
            else -> clean
        }
    }

    fun resolveDueDate(item: HomeworkItem, referenceDate: LocalDate = LocalDate.now()): LocalDate? {
        val raw = item.dueLabel.trim().lowercase()
        if (raw.isBlank()) return null

        val createdDate = if (item.createdAt > 0L) {
            runCatching {
                Instant.ofEpochMilli(item.createdAt)
                    .atZone(ZoneId.systemDefault())
                    .toLocalDate()
            }.getOrDefault(referenceDate)
        } else {
            referenceDate
        }

        fullDateRegex.find(raw)?.let { m ->
            val d = m.groupValues[1].toIntOrNull() ?: return@let
            val mo = m.groupValues[2].toIntOrNull() ?: return@let
            val y = m.groupValues[3].toIntOrNull() ?: return@let
            runCatching { LocalDate.of(y, mo, d) }.getOrNull()?.let { return it }
        }

        shortDateRegex.find(raw)?.let { m ->
            val d = m.groupValues[1].toIntOrNull() ?: return@let
            val mo = m.groupValues[2].toIntOrNull() ?: return@let
            val baseYear = createdDate.year
            val candidates = listOf(baseYear - 1, baseYear, baseYear + 1).mapNotNull { y ->
                runCatching { LocalDate.of(y, mo, d) }.getOrNull()
            }
            val best = candidates.minByOrNull { abs(ChronoUnit.DAYS.between(createdDate, it)) }
            if (best != null) return best
        }

        fun hasDayToken(short: String, fullStem: String): Boolean =
            raw.contains(fullStem) || Regex("(^|[^а-яё])$short($|[^а-яё])").containsMatchIn(raw)

        return when {
            raw.contains("послезавтра") -> createdDate.plusDays(2)
            raw.contains("завтра") -> createdDate.plusDays(1)
            raw.contains("сегодня") -> createdDate
            raw.contains("вчера") -> createdDate.minusDays(1)
            hasDayToken("пн", "понедельник") -> createdDate.with(TemporalAdjusters.next(DayOfWeek.MONDAY))
            hasDayToken("вт", "вторник") -> createdDate.with(TemporalAdjusters.next(DayOfWeek.TUESDAY))
            hasDayToken("ср", "сред") -> createdDate.with(TemporalAdjusters.next(DayOfWeek.WEDNESDAY))
            hasDayToken("чт", "четверг") -> createdDate.with(TemporalAdjusters.next(DayOfWeek.THURSDAY))
            hasDayToken("пт", "пятниц") -> createdDate.with(TemporalAdjusters.next(DayOfWeek.FRIDAY))
            hasDayToken("сб", "суббот") -> createdDate.with(TemporalAdjusters.next(DayOfWeek.SATURDAY))
            hasDayToken("вс", "воскрес") -> createdDate.with(TemporalAdjusters.next(DayOfWeek.SUNDAY))
            else -> null
        }
    }

    fun findForLesson(
        activeHw: Map<String, List<HomeworkItem>>,
        lessonSubject: String,
        targetDate: LocalDate? = null
    ): List<HomeworkItem> {
        val exact = activeHw[lessonSubject.trim().lowercase()]
        val lessonCanonical = canonicalKey(lessonSubject)

        val merged = linkedMapOf<String, HomeworkItem>()
        exact?.forEach { merged[it.id] = it }
        if (lessonCanonical.isNotBlank()) {
            activeHw.forEach { (subjKey, list) ->
                if (canonicalKey(subjKey) == lessonCanonical) {
                    list.forEach { merged[it.id] = it }
                }
            }
        }

        val items = merged.values.toList()
        if (targetDate == null) return items

        val today = LocalDate.now()
        return items.filter { item ->
            val dueDate = resolveDueDate(item, targetDate)
            if (dueDate != null) {
                dueDate == targetDate
            } else {
                val createdDate = if (item.createdAt > 0L) {
                    runCatching {
                        Instant.ofEpochMilli(item.createdAt)
                            .atZone(ZoneId.systemDefault())
                            .toLocalDate()
                    }.getOrDefault(today)
                } else {
                    today
                }
                !targetDate.isBefore(createdDate)
            }
        }
    }

    fun resolveToScheduleSubject(
        context: Context,
        subgroup: Subgroup,
        rawDnevnikSubject: String
    ): String {
        val scheduleSubjects = linkedSetOf<String>()
        listOf(
            DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY,
            DayOfWeek.THURSDAY, DayOfWeek.FRIDAY, DayOfWeek.SATURDAY
        ).forEach { day ->
            ScheduleRepository.lessonsForDay(context, day, subgroup).forEach { lesson ->
                val s = lesson.subject.trim()
                if (s.isNotEmpty()) scheduleSubjects.add(s)
            }
        }
        val exact = scheduleSubjects.firstOrNull {
            it.equals(rawDnevnikSubject.trim(), ignoreCase = true)
        }
        if (exact != null) return exact

        val targetKey = canonicalKey(rawDnevnikSubject)
        return scheduleSubjects.firstOrNull { canonicalKey(it) == targetKey }
            ?: rawDnevnikSubject.trim()
    }
}

object DnevnikRepository {

    const val DNEVNIK_ID_PREFIX = "dnevnik:"
    const val URL_HOMEWORK_PAGE = "https://schools.dnevnik.ru/v2/r/omsk/homework"

    private const val PREFS_NAME = "dnevnik_prefs"
    private const val KEY_SNAPSHOT = "snapshot_json"
    private const val KEY_HW_STATUS_MAP = "hw_status_map"
    private const val KEY_DISMISSED_IDS = "dismissed_work_ids"
    private const val KEY_LOGGED_IN = "is_logged_in"

    private const val KEY_REAUTH_NOTIFIED = "reauth_notified"

    private const val KEY_LAST_AUTO_ATTEMPT_MS = "last_auto_attempt_ms"

    private const val KEY_PERIOD_CACHE_MAP = "period_snapshots_cache"
    private const val KEY_LESSON_THEMES = "diary_lesson_themes_json"
    private const val KEY_MARK_TOPICS = "diary_mark_topics_json"
    private const val KEY_FETCHED_DIARY_DATES = "fetched_diary_dates_json"
    private const val KEY_CORRECTED_MARKS = "corrected_marks_json"

    private const val SCHEDULE_DAYS_BACK = 14L
    private const val SCHEDULE_DAYS_FORWARD = 35L

    private const val URL_MARKS_PAGE = "https://dnevnik.ru/r/omsk/marks"

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val shortDateFmt = DateTimeFormatter.ofPattern("dd.MM")

    @Volatile
    private var cachedThemesJson: JSONObject? = null

    private val ruMonths = mapOf(
        "января" to 1, "февраля" to 2, "марта" to 3, "апреля" to 4,
        "мая" to 5, "июня" to 6, "июля" to 7, "августа" to 8,
        "сентября" to 9, "октября" to 10, "ноября" to 11, "декабря" to 12
    )

    private val fileExtRegex = Regex(
        "\\.(pdf|doc|docx|xls|xlsx|ppt|pptx|txt|rtf|csv|zip|rar|7z|jpg|jpeg|png|webp|mp3|mp4)(\\?|$)",
        RegexOption.IGNORE_CASE
    )

    fun isFromDnevnik(item: HomeworkItem): Boolean =
        item.id.startsWith(DNEVNIK_ID_PREFIX)

    fun isLoggedIn(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_LOGGED_IN, false)

    fun markLoggedIn(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_LOGGED_IN, true)
            .putBoolean(KEY_REAUTH_NOTIFIED, false)
            .putLong(KEY_LAST_AUTO_ATTEMPT_MS, 0L)
            .apply()
        runCatching { CookieManager.getInstance().flush() }
        DnevnikSyncJobService.schedule(context)
    }

    fun shouldAutoSync(context: Context, minIntervalMinutes: Int = 5): Boolean {
        if (!isLoggedIn(context)) return false
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val nowMs = System.currentTimeMillis()
        val intervalMs = minIntervalMinutes.coerceAtLeast(1) * 60_000L
        val lastAttemptMs = prefs.getLong(KEY_LAST_AUTO_ATTEMPT_MS, 0L)
        if (lastAttemptMs > 0L && (nowMs - lastAttemptMs) < intervalMs) {
            return false
        }
        val snap = getSnapshot(context) ?: return true
        val elapsedMs = nowMs - snap.lastSyncTimeMs
        return elapsedMs >= intervalMs
    }

    fun getSnapshot(context: Context): DnevnikSnapshot? {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_SNAPSHOT, null) ?: return null
        return runCatching { deserializeSnapshot(JSONObject(raw)) }.getOrNull()
    }

    fun getCorrectedMarks(context: Context, periodId: String = ""): List<DnevnikCorrectedMark> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_CORRECTED_MARKS, "[]") ?: "[]"
        val arr = runCatching { JSONArray(raw) }.getOrElse { return emptyList() }
        val list = mutableListOf<DnevnikCorrectedMark>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val pId = o.optString("periodId", "")
            if (periodId.isNotBlank() && pId.isNotBlank() && pId != periodId) continue
            val subjName = o.optString("subjectName", "")
            val oldVal = o.optString("oldValue", "")
            val newVal = o.optString("newValue", "")
            if (subjName.isBlank() || oldVal.isBlank() || newVal.isBlank()) continue
            list.add(
                DnevnikCorrectedMark(
                    periodId = pId,
                    subjectId = o.optString("subjectId", ""),
                    subjectName = subjName,
                    oldValue = oldVal,
                    newValue = newVal,
                    dateEpochSec = o.optLong("dateEpochSec", 0L),
                    workName = o.optString("workName", ""),
                    lessonNumber = o.optInt("lessonNumber", 0),
                    changedAtMs = o.optLong("changedAtMs", 0L)
                )
            )
        }
        return list.sortedByDescending { it.changedAtMs }
    }

    fun clearCorrectedMarks(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_CORRECTED_MARKS)
            .apply()
    }

    fun matchCorrection(
        mark: DnevnikMarkEntry,
        subj: DnevnikSubjectGrades,
        corrections: List<DnevnikCorrectedMark>
    ): DnevnikCorrectedMark? {
        return corrections.firstOrNull { c ->
            c.newValue == mark.value &&
                    c.dateEpochSec == mark.dateEpochSec &&
                    c.workName == mark.workName &&
                    c.lessonNumber == mark.lessonNumber &&
                    ((c.subjectId.isNotBlank() && c.subjectId == subj.id) ||
                            c.subjectName.equals(subj.name, ignoreCase = true))
        }
    }

    private fun saveCorrectedMarksList(context: Context, list: List<DnevnikCorrectedMark>) {
        val arr = JSONArray()
        list.sortedByDescending { it.changedAtMs }.take(60).forEach { c ->
            arr.put(JSONObject().apply {
                put("periodId", c.periodId)
                put("subjectId", c.subjectId)
                put("subjectName", c.subjectName)
                put("oldValue", c.oldValue)
                put("newValue", c.newValue)
                put("dateEpochSec", c.dateEpochSec)
                put("workName", c.workName)
                put("lessonNumber", c.lessonNumber)
                put("changedAtMs", c.changedAtMs)
            })
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_CORRECTED_MARKS, arr.toString())
            .apply()
    }

    private fun recordCorrectedMarks(context: Context, incoming: List<DnevnikCorrectedMark>) {
        if (incoming.isEmpty()) return
        val existing = getCorrectedMarks(context).toMutableList()
        incoming.forEach { inc ->
            val chainIdx = existing.indexOfFirst { old ->
                old.periodId == inc.periodId &&
                        old.dateEpochSec == inc.dateEpochSec &&
                        old.workName == inc.workName &&
                        old.lessonNumber == inc.lessonNumber &&
                        old.newValue == inc.oldValue &&
                        ((old.subjectId.isNotBlank() && old.subjectId == inc.subjectId) ||
                                old.subjectName.equals(inc.subjectName, ignoreCase = true))
            }
            if (chainIdx >= 0) {
                val prev = existing.removeAt(chainIdx)
                if (prev.oldValue != inc.newValue) {
                    existing.add(0, prev.copy(newValue = inc.newValue, changedAtMs = inc.changedAtMs))
                }
            } else {
                existing.add(0, inc)
            }
        }
        saveCorrectedMarksList(context, existing)
    }

    private fun saveSnapshotToPeriodCache(prefs: android.content.SharedPreferences, snap: DnevnikSnapshot) {
        if (snap.selectedPeriodId.isBlank()) return
        val cacheRoot = runCatching {
            JSONObject(prefs.getString(KEY_PERIOD_CACHE_MAP, "{}") ?: "{}")
        }.getOrElse { JSONObject() }
        cacheRoot.put(snap.selectedPeriodId, serializeSnapshot(snap))
        prefs.edit().putString(KEY_PERIOD_CACHE_MAP, cacheRoot.toString()).apply()
    }

    fun getCachedPeriodSnapshot(context: Context, periodId: String): DnevnikSnapshot? {
        if (periodId.isBlank()) return null
        val current = getSnapshot(context)
        if (current != null && current.selectedPeriodId == periodId) return current
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_PERIOD_CACHE_MAP, "{}") ?: "{}"
        val obj = runCatching { JSONObject(raw).optJSONObject(periodId) }.getOrNull() ?: return null
        return runCatching { deserializeSnapshot(obj) }.getOrNull()
    }

    fun isPeriodCached(context: Context, periodId: String): Boolean =
        getCachedPeriodSnapshot(context, periodId) != null

    fun switchToCachedPeriod(context: Context, periodId: String): DnevnikSnapshot? {
        val cached = getCachedPeriodSnapshot(context, periodId) ?: return null
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(KEY_SNAPSHOT, serializeSnapshot(cached).toString())
            .apply()
        return cached
    }

    fun fetchPeriodSnapshotAsync(
        context: Context,
        periodId: String,
        onComplete: (DnevnikSyncResult) -> Unit
    ) {
        val appCtx = context.applicationContext
        val userAgent = runCatching { WebSettings.getDefaultUserAgent(appCtx) }
            .getOrDefault("Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/120.0.0.0 Mobile Safari/537.36")

        executor.execute {
            val result = try {
                val cm = CookieManager.getInstance()
                runCatching { cm.flush() }
                if (cm.getCookie("https://dnevnik.ru").orEmpty().isBlank()) {
                    DnevnikSyncResult.NeedReauth("Нужно войти в аккаунт Дневник.ру")
                } else {
                    val marksPage = httpGet(URL_MARKS_PAGE, userAgent)
                    val marksStateJson = extractBalancedJson(marksPage.body, "window.__MARKS__INITIAL__STATE__")
                    if (marksPage.isLoginRedirect() || marksStateJson == null) {
                        DnevnikSyncResult.NeedReauth("Сессия истекла — войди в Дневник.ру снова")
                    } else {
                        val profile = parseMarksInitialState(marksStateJson)
                        if (profile == null) {
                            DnevnikSyncResult.Error("Не найден профиль ученика в Дневнике")
                        } else {
                            val ts = System.currentTimeMillis() / 1000L
                            val baseApi = profile.apiUrl.trimEnd('/')
                            val url = "$baseApi/marks/school/${profile.schoolId}/person/${profile.personId}" +
                                    "?groupId=${profile.groupId}&periodId=$periodId&timestamp=$ts"
                            val resp = httpGet(url, userAgent, acceptJson = true)
                            if (resp.isLoginRedirect()) {
                                DnevnikSyncResult.NeedReauth("Сессия оценок истекла — войди заново")
                            } else if (resp.code !in 200..299) {
                                DnevnikSyncResult.Error("Ошибка загрузки периода (HTTP ${resp.code})")
                            } else {
                                val root = JSONObject(resp.body)
                                val resolvedId = root.optString("periodId", periodId).ifBlank { periodId }
                                val subjects = parseSubjectsGradesRaw(root).map { it.base }
                                val oldSnap = getSnapshot(appCtx)
                                val snap = DnevnikSnapshot(
                                    profile = profile,
                                    selectedPeriodId = resolvedId,
                                    subjects = subjects,
                                    rating = oldSnap?.rating,
                                    lastSyncTimeMs = System.currentTimeMillis(),
                                    lastHwSyncCount = oldSnap?.lastHwSyncCount ?: 0
                                )
                                val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                                prefs.edit()
                                    .putBoolean(KEY_LOGGED_IN, true)
                                    .putBoolean(KEY_REAUTH_NOTIFIED, false)
                                    .putString(KEY_SNAPSHOT, serializeSnapshot(snap).toString())
                                    .apply()
                                saveSnapshotToPeriodCache(prefs, snap)
                                DnevnikSyncResult.Success(snap, 0, 0, 0, false)
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                DnevnikSyncResult.Error(formatSyncError(e))
            }
            mainHandler.post { onComplete(result) }
        }
    }

    fun getHwStatus(context: Context, item: HomeworkItem): String {
        if (!isFromDnevnik(item)) return ""
        val workId = item.id.removePrefix(DNEVNIK_ID_PREFIX)
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_HW_STATUS_MAP, "{}") ?: "{}"
        return runCatching { JSONObject(raw).optString(workId, "") }.getOrDefault("")
    }

    fun getLessonTopic(context: Context, date: LocalDate, lesson: Lesson): String {
        val map = getOrLoadThemesJson(context)
        val dateKey = date.toString()
        val canon = SubjectMatcher.canonicalKey(lesson.subject)
        if (canon.isBlank()) return ""
        val exact = map.optString("$dateKey|${lesson.number}|$canon", "").trim()
        if (exact.isNotBlank()) return exact
        return map.optString("$dateKey|subj|$canon", "").trim()
    }

    private fun getOrLoadThemesJson(context: Context): JSONObject {
        cachedThemesJson?.let { return it }
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LESSON_THEMES, "{}") ?: "{}"
        val loaded = runCatching { JSONObject(raw) }.getOrElse { JSONObject() }
        cachedThemesJson = loaded
        return loaded
    }

    fun markWorkDismissed(context: Context, workId: String) {
        if (workId.isBlank()) return
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val arr = runCatching {
            JSONArray(prefs.getString(KEY_DISMISSED_IDS, "[]") ?: "[]")
        }.getOrElse { JSONArray() }

        val list = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val v = arr.optString(i)
            if (v.isNotBlank() && v != workId) list.add(v)
        }
        list.add(workId)
        val out = JSONArray()
        list.takeLast(200).forEach { out.put(it) }
        prefs.edit().putString(KEY_DISMISSED_IDS, out.toString()).apply()
    }

    private fun getDismissedWorkIds(context: Context): Set<String> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_DISMISSED_IDS, "[]") ?: "[]"
        val arr = runCatching { JSONArray(raw) }.getOrElse { JSONArray() }
        val set = HashSet<String>()
        for (i in 0 until arr.length()) {
            val id = arr.optString(i)
            if (id.isNotBlank()) set.add(id)
        }
        return set
    }

    fun logout(context: Context) {
        DnevnikSyncJobService.cancel(context)
        ScheduleRepository.clearDnevnikSchedule(context)
        cachedThemesJson = null
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().clear().apply()
        runCatching {
            val cm = CookieManager.getInstance()
            cm.removeAllCookies(null)
            cm.flush()
        }
    }

    fun syncAsync(
        context: Context,
        periodIdOverride: String? = null,
        onComplete: (DnevnikSyncResult) -> Unit
    ) {
        val appCtx = context.applicationContext
        val userAgent = runCatching { WebSettings.getDefaultUserAgent(appCtx) }
            .getOrDefault("Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/120.0.0.0 Mobile Safari/537.36")

        executor.execute {
            val result = syncBlocking(
                appCtx,
                userAgent,
                periodIdOverride,
                notifyChanges = (periodIdOverride == null)
            )
            mainHandler.post { onComplete(result) }
        }
    }

    fun syncBackgroundBlocking(context: Context): Boolean {
        val appCtx = context.applicationContext
        if (!isLoggedIn(appCtx)) return false
        val userAgent = runCatching { WebSettings.getDefaultUserAgent(appCtx) }
            .getOrDefault("Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/120.0.0.0 Mobile Safari/537.36")
        val result = syncBlocking(appCtx, userAgent, periodIdOverride = null, notifyChanges = true)
        return result !is DnevnikSyncResult.Error
    }

    fun downloadFileAsync(
        context: Context,
        homeworkId: String,
        remoteFile: HomeworkFile,
        onComplete: (Result<HomeworkFile>) -> Unit
    ) {
        val appCtx = context.applicationContext
        val userAgent = runCatching { WebSettings.getDefaultUserAgent(appCtx) }
            .getOrDefault("Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/120.0.0.0 Mobile Safari/537.36")

        executor.execute {
            val res = runCatching {
                val downloaded = httpDownloadBytes(remoteFile.remoteUrl, userAgent)
                val resolvedName = downloaded.fileName.ifBlank { remoteFile.name }
                val saved = HomeworkRepository.saveDownloadedFile(
                    context = appCtx,
                    fileName = resolvedName,
                    mimeType = downloaded.mimeType.ifBlank { remoteFile.mimeType },
                    bytes = downloaded.bytes,
                    remoteUrl = remoteFile.remoteUrl
                ) ?: error("Не удалось сохранить файл")

                val hw = HomeworkRepository.getAll(appCtx).firstOrNull { it.id == homeworkId }
                if (hw != null) {
                    val updatedFiles = hw.files.map { f ->
                        if (f.remoteUrl == remoteFile.remoteUrl) saved else f
                    }
                    HomeworkRepository.upsert(appCtx, hw.copy(files = updatedFiles))
                }
                saved
            }
            mainHandler.post { onComplete(res) }
        }
    }

    private fun notifyReauthOnce(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_REAUTH_NOTIFIED, false)) {
            prefs.edit().putBoolean(KEY_REAUTH_NOTIFIED, true).apply()
            NotificationHelper.notifyReauthNeeded(context)
        }
    }

    private fun formatSyncError(e: Exception): String {
        val msg = e.message.orEmpty()
        val isNetDrop = e is EOFException ||
                e is SocketException ||
                e is SSLException ||
                e is SocketTimeoutException ||
                e is UnknownHostException ||
                msg.contains("Connection closed", ignoreCase = true) ||
                msg.contains("reset", ignoreCase = true) ||
                msg.contains("timed out", ignoreCase = true)
        return if (isNetDrop) {
            "Дневник.ру оборвал соединение — проверь интернет или отключи VPN для приложения"
        } else {
            msg.ifBlank { "Ошибка сети при обращении к Дневнику" }
        }
    }

    private data class MarkMergeResult(
        val subjects: List<DnevnikSubjectGrades>,
        val newMarks: List<Pair<DnevnikSubjectGrades, DnevnikMarkEntry>>,
        val correctedMarks: List<DnevnikCorrectedMark>
    )

    private fun mergeDiscoveredAndFindNewMarks(
        oldSnap: DnevnikSnapshot?,
        resolvedPeriodId: String,
        newSubjects: List<DnevnikSubjectGrades>,
        nowMs: Long
    ): MarkMergeResult {
        fun sig(m: DnevnikMarkEntry): String =
            "${m.value}|${m.dateEpochSec}|${m.workName}|${m.lessonNumber}"

        fun workKey(m: DnevnikMarkEntry): String =
            "${m.dateEpochSec}|${m.workName}|${m.lessonNumber}"

        fun fallbackDiscoveredMs(m: DnevnikMarkEntry): Long =
            if (m.dateEpochSec > 0L) m.dateEpochSec * 1000L else 0L

        if (oldSnap == null || oldSnap.selectedPeriodId != resolvedPeriodId) {
            val initialSubjects = newSubjects.map { subj ->
                subj.copy(
                    marks = subj.marks.map { m ->
                        val baseMs = fallbackDiscoveredMs(m)
                        if (m.discoveredAtMs > 0L) m else m.copy(discoveredAtMs = baseMs)
                    }
                )
            }
            return MarkMergeResult(initialSubjects, emptyList(), emptyList())
        }

        val added = mutableListOf<Pair<DnevnikSubjectGrades, DnevnikMarkEntry>>()
        val corrected = mutableListOf<DnevnikCorrectedMark>()

        val updatedSubjects = newSubjects.map { subj ->
            val oldSubj = oldSnap.subjects.firstOrNull { it.id.isNotBlank() && it.id == subj.id }
                ?: oldSnap.subjects.firstOrNull { it.name.equals(subj.name, ignoreCase = true) }

            if (oldSubj == null) {
                val createdMarks = subj.marks.map { m -> m.copy(discoveredAtMs = nowMs) }
                val updatedSubj = subj.copy(marks = createdMarks)
                createdMarks.forEach { added.add(updatedSubj to it) }
                return@map updatedSubj
            }

            val oldQueues = HashMap<String, MutableList<DnevnikMarkEntry>>()
            oldSubj.marks.forEach { m ->
                oldQueues.getOrPut(sig(m)) { mutableListOf() }.add(m)
            }

            // Проход 1: точные совпадения
            val resolved = arrayOfNulls<DnevnikMarkEntry>(subj.marks.size)
            val unmatchedNewIndices = mutableListOf<Int>()
            subj.marks.forEachIndexed { idx, m ->
                val list = oldQueues[sig(m)]
                val oldMatch = if (!list.isNullOrEmpty()) list.removeAt(0) else null
                if (oldMatch != null) {
                    val keptMs = if (oldMatch.discoveredAtMs > 0L) oldMatch.discoveredAtMs else fallbackDiscoveredMs(m)
                    val keptTopic = m.lessonTopic.ifBlank { oldMatch.lessonTopic }
                    resolved[idx] = m.copy(discoveredAtMs = keptMs, lessonTopic = keptTopic)
                } else {
                    unmatchedNewIndices.add(idx)
                }
            }

            // Неиспользованные старые оценки группируем по работе (дата + название + номер урока)
            val leftoverByWorkKey = HashMap<String, MutableList<DnevnikMarkEntry>>()
            oldQueues.values.forEach { queue ->
                queue.forEach { leftover ->
                    if (leftover.dateEpochSec > 0L || leftover.workName.isNotBlank()) {
                        leftoverByWorkKey.getOrPut(workKey(leftover)) { mutableListOf() }.add(leftover)
                    }
                }
            }

            // Проход 2: ищем исправления на той же работе; остальное — новые оценки
            val newOnesInSubj = mutableListOf<DnevnikMarkEntry>()
            unmatchedNewIndices.forEach { idx ->
                val m = subj.marks[idx]
                val wKey = workKey(m)
                val candidates = if (m.dateEpochSec > 0L || m.workName.isNotBlank()) {
                    leftoverByWorkKey[wKey]
                } else null
                val oldEdited = if (!candidates.isNullOrEmpty()) candidates.removeAt(0) else null

                if (oldEdited != null && oldEdited.value != m.value) {
                    val keptTopic = m.lessonTopic.ifBlank { oldEdited.lessonTopic }
                    resolved[idx] = m.copy(discoveredAtMs = nowMs, lessonTopic = keptTopic)
                    corrected.add(
                        DnevnikCorrectedMark(
                            periodId = resolvedPeriodId,
                            subjectId = subj.id,
                            subjectName = subj.name,
                            oldValue = oldEdited.value,
                            newValue = m.value,
                            dateEpochSec = m.dateEpochSec,
                            workName = m.workName,
                            lessonNumber = m.lessonNumber,
                            changedAtMs = nowMs
                        )
                    )
                } else {
                    val created = m.copy(discoveredAtMs = nowMs)
                    resolved[idx] = created
                    newOnesInSubj.add(created)
                }
            }

            val updatedSubj = subj.copy(marks = resolved.mapNotNull { it })
            newOnesInSubj.forEach { added.add(updatedSubj to it) }
            updatedSubj
        }
        return MarkMergeResult(updatedSubjects, added, corrected)
    }

    private data class RawMarkRef(
        val markId: String,
        val workId: String,
        val canonicalSubj: String,
        val entry: DnevnikMarkEntry
    )

    private data class RawSubjectGrades(
        val base: DnevnikSubjectGrades,
        val markRefs: List<RawMarkRef>
    )

    private fun syncBlocking(
        context: Context,
        userAgent: String,
        periodIdOverride: String?,
        notifyChanges: Boolean
    ): DnevnikSyncResult {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putLong(KEY_LAST_AUTO_ATTEMPT_MS, System.currentTimeMillis()).apply()

        return try {
            val cm = CookieManager.getInstance()
            runCatching { cm.flush() }
            val cookies = cm.getCookie("https://dnevnik.ru").orEmpty()
            if (cookies.isBlank()) {
                if (notifyChanges) notifyReauthOnce(context)
                return DnevnikSyncResult.NeedReauth("Нужно войти в аккаунт Дневник.ру")
            }

            val oldSnap = getSnapshot(context)

            val marksPage = httpGet(URL_MARKS_PAGE, userAgent)
            if (marksPage.isLoginRedirect()) {
                if (notifyChanges) notifyReauthOnce(context)
                return DnevnikSyncResult.NeedReauth("Сессия истекла — войди в Дневник.ру снова")
            }
            val marksStateJson = extractBalancedJson(marksPage.body, "window.__MARKS__INITIAL__STATE__")
            if (marksStateJson == null) {
                if (notifyChanges) notifyReauthOnce(context)
                return DnevnikSyncResult.NeedReauth("Не удалось прочитать профиль (нужен повторный вход)")
            }

            val profile = parseMarksInitialState(marksStateJson)
                ?: return DnevnikSyncResult.Error("Не найден профиль ученика в Дневнике")

            val activePeriodId = when {
                !periodIdOverride.isNullOrBlank() -> periodIdOverride
                else -> profile.periods.firstOrNull { it.isDefault }?.id
                    ?: profile.periods.firstOrNull()?.id
                    ?: ""
            }

            val ts = System.currentTimeMillis() / 1000L
            val baseApi = profile.apiUrl.trimEnd('/')
            val marksApiUrl = "$baseApi/marks/school/${profile.schoolId}/person/${profile.personId}" +
                    "?groupId=${profile.groupId}&periodId=$activePeriodId&timestamp=$ts"
            val marksResp = httpGet(marksApiUrl, userAgent, acceptJson = true)
            if (marksResp.isLoginRedirect()) {
                if (notifyChanges) notifyReauthOnce(context)
                return DnevnikSyncResult.NeedReauth("Сессия оценок истекла — войди заново")
            }
            if (marksResp.code !in 200..299) {
                return DnevnikSyncResult.Error("Ошибка загрузки оценок (HTTP ${marksResp.code})")
            }
            val marksRoot = JSONObject(marksResp.body)
            val resolvedPeriodId = marksRoot.optString("periodId", activePeriodId).ifBlank { activePeriodId }
            val rawSubjects = parseSubjectsGradesRaw(marksRoot)

            val rating = runCatching {
                val rUrl = profile.ratingsUrl.ifBlank {
                    "https://dnevnik.ru/r/omsk/statistics?childPersonId=${profile.personId}&groupId=${profile.groupId}"
                }
                val ratingPage = httpGet(rUrl, userAgent)
                val ratingJson = extractBalancedJson(ratingPage.body, "window.__RATINGS__INITIAL__STATE__")
                if (ratingJson != null) parseRatingsState(ratingJson) else null
            }.getOrNull()

            val today = LocalDate.now()
            val schedStart = today.minusDays(SCHEDULE_DAYS_BACK)
            val schedMid = today.plusDays(14)
            val schedFinish = today.plusDays(SCHEDULE_DAYS_FORWARD)

            val nearbyDays = runCatching {
                fetchDiaryDaysRange(
                    profile = profile,
                    userAgent = userAgent,
                    ranges = listOf(schedStart to schedMid, schedMid.plusDays(1) to schedFinish)
                )
            }.getOrDefault(emptyList())

            val rawWithTopics = runCatching {
                enrichSubjectsWithLessonTopics(
                    context = context,
                    profile = profile,
                    userAgent = userAgent,
                    rawSubjects = rawSubjects,
                    nearbyDays = nearbyDays,
                    nearbyStart = schedStart,
                    today = today
                )
            }.getOrElse { rawSubjects.map { it.base } }

            val nowMs = System.currentTimeMillis()
            val mergeResult = mergeDiscoveredAndFindNewMarks(
                oldSnap = oldSnap,
                resolvedPeriodId = resolvedPeriodId,
                newSubjects = rawWithTopics,
                nowMs = nowMs
            )
            val subjects = mergeResult.subjects
            val newMarks = mergeResult.newMarks
            val correctedMarks = mergeResult.correctedMarks

            if (correctedMarks.isNotEmpty()) {
                recordCorrectedMarks(context, correctedMarks)
            }

            val (syncedDaysCount, scheduleChanged) = runCatching {
                syncDiaryScheduleFromDays(
                    context = context,
                    dayObjects = nearbyDays,
                    startDate = schedStart,
                    finishDate = schedFinish
                )
            }.getOrDefault(0 to false)

            val hwRes = syncHomeworkBlocking(context, profile, userAgent, nearbyDays)

            val snapshot = DnevnikSnapshot(
                profile = profile,
                selectedPeriodId = resolvedPeriodId,
                subjects = subjects,
                rating = rating,
                lastSyncTimeMs = nowMs,
                lastHwSyncCount = hwRes.totalParsed
            )

            prefs.edit()
                .putBoolean(KEY_LOGGED_IN, true)
                .putBoolean(KEY_REAUTH_NOTIFIED, false)
                .putString(KEY_SNAPSHOT, serializeSnapshot(snapshot).toString())
                .apply()
            saveSnapshotToPeriodCache(prefs, snapshot)

            runCatching { cm.flush() }

            if (notifyChanges && oldSnap != null) {
                if (newMarks.isNotEmpty()) {
                    NotificationHelper.notifyNewMarks(context, newMarks)
                }
                if (correctedMarks.isNotEmpty()) {
                    NotificationHelper.notifyCorrectedMarks(context, correctedMarks)
                }
                if (hwRes.newItems.isNotEmpty()) {
                    NotificationHelper.notifyNewHomework(context, hwRes.newItems)
                }
            }
            if (newMarks.isNotEmpty() || correctedMarks.isNotEmpty() || hwRes.newCount > 0 || hwRes.updatedCount > 0 || scheduleChanged) {
                LessonWidgetProvider.updateAllWidgets(context)
                if (scheduleChanged) {
                    LessonWidgetProvider.scheduleNextUpdate(context)
                }
            }

            DnevnikSyncResult.Success(
                snapshot = snapshot,
                newHomeworkCount = hwRes.newCount,
                updatedHomeworkCount = hwRes.updatedCount,
                syncedScheduleDays = syncedDaysCount,
                scheduleChanged = scheduleChanged,
                newMarksCount = newMarks.size,
                correctedMarksCount = correctedMarks.size
            )
        } catch (e: Exception) {
            DnevnikSyncResult.Error(formatSyncError(e))
        }
    }

    private fun fetchDiaryDaysChunk(
        profile: DnevnikProfile,
        userAgent: String,
        startDate: LocalDate,
        finishDate: LocalDate
    ): List<JSONObject> {
        if (finishDate.isBefore(startDate)) return emptyList()
        val startSec = startDate.atStartOfDay(ZoneOffset.UTC).toEpochSecond()
        val finishSec = finishDate.atStartOfDay(ZoneOffset.UTC).toEpochSecond()
        val ts = System.currentTimeMillis() / 1000L

        val baseApi = profile.apiUrl.trimEnd('/')
        val url = "$baseApi/marks/diary?personId=${profile.personId}" +
                "&schoolId=${profile.schoolId}&startDate=$startSec&finishDate=$finishSec&timestamp=$ts"

        val resp = httpGet(url, userAgent, acceptJson = true)
        if (resp.isLoginRedirect() || resp.code !in 200..299 || resp.body.isBlank()) {
            return emptyList()
        }

        val root = JSONObject(resp.body)
        val daysArr = root.optJSONArray("days") ?: return emptyList()
        val list = ArrayList<JSONObject>(daysArr.length())
        for (i in 0 until daysArr.length()) {
            daysArr.optJSONObject(i)?.let { list.add(it) }
        }
        return list
    }

    private fun fetchDiaryDaysRange(
        profile: DnevnikProfile,
        userAgent: String,
        ranges: List<Pair<LocalDate, LocalDate>>
    ): List<JSONObject> {
        val byDateEpoch = linkedMapOf<Long, JSONObject>()
        ranges.forEach { (start, end) ->
            val chunk = runCatching {
                fetchDiaryDaysChunk(profile, userAgent, start, end)
            }.getOrDefault(emptyList())
            chunk.forEach { dayObj ->
                val dateSec = optNullableLong(dayObj, "date")
                if (dateSec != null) {
                    byDateEpoch[dateSec] = dayObj
                }
            }
        }
        return byDateEpoch.values.toList()
    }

    private fun ingestDiaryTopics(
        dayObjects: List<JSONObject>,
        themesJson: JSONObject,
        markTopicsJson: JSONObject
    ) {
        for (dayObj in dayObjects) {
            val dateSec = optNullableLong(dayObj, "date") ?: continue
            val dateStr = Instant.ofEpochSecond(dateSec).atZone(ZoneOffset.UTC).toLocalDate().toString()
            val lessonsArr = dayObj.optJSONArray("lessons") ?: continue

            val subjectTopicsPerDay = HashMap<String, MutableList<String>>()

            for (j in 0 until lessonsArr.length()) {
                val lo = lessonsArr.optJSONObject(j) ?: continue
                if (lo.optBoolean("isCanceled", false) || lo.optBoolean("isEmpty", false)) continue

                val theme = optNullableString(lo, "theme")
                if (theme.isBlank()) continue

                val subjObj = lo.optJSONObject("subject")
                val rawSubjName = optNullableString(subjObj, "name")
                val canon = SubjectMatcher.canonicalKey(rawSubjName)
                val number = lo.optInt("number", 0)

                if (canon.isNotBlank()) {
                    if (number > 0) {
                        themesJson.put("$dateStr|$number|$canon", theme)
                    }
                    subjectTopicsPerDay.getOrPut(canon) { mutableListOf() }.add(theme)
                }

                val workMarksArr = lo.optJSONArray("workMarks")
                if (workMarksArr != null) {
                    for (wIdx in 0 until workMarksArr.length()) {
                        val wmObj = workMarksArr.optJSONObject(wIdx) ?: continue
                        val wmWorkId = optNullableString(wmObj, "workId")
                        if (wmWorkId.isNotBlank()) {
                            markTopicsJson.put("w:$wmWorkId", theme)
                        }
                        val mArr = wmObj.optJSONArray("marks")
                        if (mArr != null) {
                            for (mIdx in 0 until mArr.length()) {
                                val mObj = mArr.optJSONObject(mIdx) ?: continue
                                val mId = optNullableString(mObj, "id")
                                if (mId.isNotBlank()) {
                                    markTopicsJson.put("m:$mId", theme)
                                }
                            }
                        }
                    }
                }
            }

            subjectTopicsPerDay.forEach { (canon, topics) ->
                val distinct = topics.distinct()
                if (distinct.size == 1) {
                    themesJson.put("$dateStr|subj|$canon", distinct.first())
                }
            }
        }
    }

    private fun enrichSubjectsWithLessonTopics(
        context: Context,
        profile: DnevnikProfile,
        userAgent: String,
        rawSubjects: List<RawSubjectGrades>,
        nearbyDays: List<JSONObject>,
        nearbyStart: LocalDate,
        today: LocalDate
    ): List<DnevnikSubjectGrades> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val themesJson = runCatching {
            JSONObject(prefs.getString(KEY_LESSON_THEMES, "{}") ?: "{}")
        }.getOrElse { JSONObject() }
        val markTopicsJson = runCatching {
            JSONObject(prefs.getString(KEY_MARK_TOPICS, "{}") ?: "{}")
        }.getOrElse { JSONObject() }
        val fetchedDatesSet = HashSet<String>().apply {
            val arr = runCatching {
                JSONArray(prefs.getString(KEY_FETCHED_DIARY_DATES, "[]") ?: "[]")
            }.getOrElse { JSONArray() }
            for (i in 0 until arr.length()) {
                val v = arr.optString(i)
                if (v.isNotBlank()) add(v)
            }
        }

        if (nearbyDays.isNotEmpty()) {
            ingestDiaryTopics(nearbyDays, themesJson, markTopicsJson)
            var d = nearbyStart
            while (!d.isAfter(today)) {
                fetchedDatesSet.add(d.toString())
                d = d.plusDays(1)
            }
        }

        fun lookupTopic(ref: RawMarkRef): String {
            if (ref.markId.isNotBlank()) {
                val byMark = markTopicsJson.optString("m:${ref.markId}", "").trim()
                if (byMark.isNotBlank()) return byMark
            }
            if (ref.workId.isNotBlank()) {
                val byWork = markTopicsJson.optString("w:${ref.workId}", "").trim()
                if (byWork.isNotBlank()) return byWork
            }
            val sec = ref.entry.dateEpochSec
            if (sec > 0L && ref.canonicalSubj.isNotBlank()) {
                val utcDate = Instant.ofEpochSecond(sec).atZone(ZoneOffset.UTC).toLocalDate().toString()
                if (ref.entry.lessonNumber > 0) {
                    val byLesson = themesJson.optString("$utcDate|${ref.entry.lessonNumber}|${ref.canonicalSubj}", "").trim()
                    if (byLesson.isNotBlank()) return byLesson
                }
                val bySubj = themesJson.optString("$utcDate|subj|${ref.canonicalSubj}", "").trim()
                if (bySubj.isNotBlank()) return bySubj
            }
            return ""
        }

        val earliestCutoff = today.minusDays(210)
        val missingPastDates = sortedSetOf<LocalDate>(compareByDescending { it })
        rawSubjects.forEach { subj ->
            subj.markRefs.forEach { ref ->
                val sec = ref.entry.dateEpochSec
                if (sec <= 0L) return@forEach
                if (lookupTopic(ref).isNotBlank()) return@forEach
                val utcDate = Instant.ofEpochSecond(sec).atZone(ZoneOffset.UTC).toLocalDate()
                if (!utcDate.isAfter(today) && !utcDate.isBefore(earliestCutoff) && !fetchedDatesSet.contains(utcDate.toString())) {
                    missingPastDates.add(utcDate)
                }
            }
        }

        if (missingPastDates.isNotEmpty()) {
            val dateQueue = missingPastDates.toMutableList()
            var chunksFetched = 0
            while (dateQueue.isNotEmpty() && chunksFetched < 6) {
                val chunkEnd = dateQueue.first()
                val minAllowed = chunkEnd.minusDays(20)
                var chunkStart = chunkEnd
                while (dateQueue.isNotEmpty() && !dateQueue.first().isBefore(minAllowed)) {
                    chunkStart = dateQueue.removeAt(0)
                }
                val days = runCatching {
                    fetchDiaryDaysChunk(profile, userAgent, chunkStart, chunkEnd)
                }.getOrDefault(emptyList())

                if (days.isNotEmpty()) {
                    ingestDiaryTopics(days, themesJson, markTopicsJson)
                    var cur = chunkStart
                    while (!cur.isAfter(chunkEnd)) {
                        fetchedDatesSet.add(cur.toString())
                        cur = cur.plusDays(1)
                    }
                }
                chunksFetched++
            }
        }

        val pruneCutoff = today.minusDays(220)
        val prunedThemes = JSONObject()
        val themeKeys = themesJson.keys()
        while (themeKeys.hasNext()) {
            val k = themeKeys.next()
            val datePart = k.substringBefore('|')
            val parsedDate = runCatching { LocalDate.parse(datePart) }.getOrNull()
            if (parsedDate == null || !parsedDate.isBefore(pruneCutoff)) {
                prunedThemes.put(k, themesJson.optString(k))
            }
        }

        val prunedDates = JSONArray()
        fetchedDatesSet
            .filter { runCatching { !LocalDate.parse(it).isBefore(pruneCutoff) }.getOrDefault(false) }
            .sorted()
            .forEach { prunedDates.put(it) }

        cachedThemesJson = prunedThemes
        prefs.edit()
            .putString(KEY_LESSON_THEMES, prunedThemes.toString())
            .putString(KEY_MARK_TOPICS, markTopicsJson.toString())
            .putString(KEY_FETCHED_DIARY_DATES, prunedDates.toString())
            .apply()

        return rawSubjects.map { raw ->
            val hydratedMarks = raw.markRefs.map { ref ->
                val resolvedTopic = lookupTopic(ref)
                if (resolvedTopic.isNotBlank()) ref.entry.copy(lessonTopic = resolvedTopic) else ref.entry
            }
            raw.base.copy(marks = hydratedMarks)
        }
    }

    private fun optNullableInt(obj: JSONObject?, key: String): Int? {
        if (obj == null || !obj.has(key) || obj.isNull(key)) return null
        val raw = obj.optString(key, "").trim()
        if (raw.isEmpty() || raw.equals("null", ignoreCase = true)) return null
        return raw.toIntOrNull()
    }

    private fun optNullableLong(obj: JSONObject?, key: String): Long? {
        if (obj == null || !obj.has(key) || obj.isNull(key)) return null
        val raw = obj.optString(key, "").trim()
        if (raw.isEmpty() || raw.equals("null", ignoreCase = true)) return null
        return raw.toLongOrNull()
    }

    private fun optNullableString(obj: JSONObject?, key: String): String {
        if (obj == null || !obj.has(key) || obj.isNull(key)) return ""
        val raw = obj.optString(key, "").trim()
        return if (raw.equals("null", ignoreCase = true)) "" else raw
    }

    private fun resolveDiarySubjectName(
        context: Context,
        subgroup: Subgroup,
        rawName: String
    ): String {
        val mapped = SubjectMatcher.resolveToScheduleSubject(context, subgroup, rawName)
        if (!mapped.equals(rawName.trim(), ignoreCase = true)) return mapped
        return when (SubjectMatcher.canonicalKey(rawName)) {
            "алгебра" -> "Алгебра"
            "геометрия" -> "Геометрия"
            "вероятность" -> "Вероятность"
            "русский язык" -> "Русский язык"
            "литература" -> "Литература"
            "английский язык" -> "Английский язык"
            "информатика" -> "Информатика"
            "практикум по инф" -> "Практикум по инф."
            "история" -> "История"
            "обществознание" -> "Обществознание"
            "физкультура" -> "Физкультура"
            "физика" -> "Физика"
            "химия" -> "Химия"
            "биология" -> "Биология"
            "география" -> "География"
            "обзр" -> "ОБЗР"
            "инд проект" -> "Инд. проект"
            "россия мои горизонты" -> "Россия — мои горизонты"
            "разговоры о важном" -> "Разговоры о важном"
            else -> rawName.trim()
        }
    }

    private fun syncDiaryScheduleFromDays(
        context: Context,
        dayObjects: List<JSONObject>,
        startDate: LocalDate,
        finishDate: LocalDate
    ): Pair<Int, Boolean> {
        if (dayObjects.isEmpty()) return 0 to false

        val settings = ScheduleRepository.getSettings(context)
        val parsedDays = linkedMapOf<LocalDate, List<Lesson>>()

        for (dayObj in dayObjects) {
            val dateSec = optNullableLong(dayObj, "date") ?: continue
            val date = Instant.ofEpochSecond(dateSec).atZone(ZoneOffset.UTC).toLocalDate()
            val utcOffsetMin = dayObj.optInt("utcOffset", 360)
            val dayZone = ZoneOffset.ofTotalSeconds(utcOffsetMin * 60)

            val lessonsArr = dayObj.optJSONArray("lessons") ?: JSONArray()
            val dayLessons = mutableListOf<Lesson>()

            for (j in 0 until lessonsArr.length()) {
                val lo = lessonsArr.getJSONObject(j)
                if (lo.optBoolean("isCanceled", false) || lo.optBoolean("isEmpty", false)) continue

                val subjObj = lo.optJSONObject("subject") ?: continue
                val rawSubjName = optNullableString(subjObj, "name")
                if (rawSubjName.isBlank()) continue

                val number = lo.optInt("number", j + 1).coerceAtLeast(1)
                val rawPlace = optNullableString(lo, "place")
                val room = if (rawPlace.equals("спортивный зал", ignoreCase = true)) {
                    "спортзал"
                } else {
                    rawPlace
                }

                val subjectName = resolveDiarySubjectName(context, settings.subgroup, rawSubjName)
                val teacher = ScheduleRepository.guessTeacherForLesson(
                    context, subjectName, room, settings.subgroup
                )

                val hoursObj = lo.optJSONObject("hours")
                val sh = optNullableInt(hoursObj, "startHour")
                val sm = optNullableInt(hoursObj, "startMinute")
                val eh = optNullableInt(hoursObj, "endHour")
                val em = optNullableInt(hoursObj, "endMinute")

                val hoursPair = if (sh != null && sm != null && eh != null && em != null &&
                    sh in 0..23 && sm in 0..59 && eh in 0..23 && em in 0..59
                ) {
                    LocalTime.of(sh, sm) to LocalTime.of(eh, em)
                } else {
                    val stEpoch = optNullableLong(lo, "startTime")
                    val etEpoch = optNullableLong(lo, "endTime")
                    if (stEpoch != null && etEpoch != null && stEpoch > 0L && etEpoch > stEpoch) {
                        val sTime = Instant.ofEpochSecond(stEpoch).atZone(dayZone).toLocalTime()
                        val eTime = Instant.ofEpochSecond(etEpoch).atZone(dayZone).toLocalTime()
                        sTime to eTime
                    } else {
                        ScheduleRepository.defaultBellSlot(date.dayOfWeek, number)
                    }
                }

                val startTime = hoursPair.first
                val endTime = if (hoursPair.second.isAfter(startTime)) {
                    hoursPair.second
                } else {
                    startTime.plusMinutes(40)
                }

                dayLessons.add(
                    Lesson(
                        number = number,
                        subject = subjectName,
                        teacher = teacher,
                        room = room,
                        start = startTime,
                        end = endTime
                    )
                )
            }

            parsedDays[date] = dayLessons.sortedWith(compareBy<Lesson> { it.number }.thenBy { it.start })
        }

        if (parsedDays.isEmpty()) return 0 to false

        val lastPublishedDate = parsedDays.keys.maxOrNull()
        val tailLimitDate = if (lastPublishedDate != null && lastPublishedDate.dayOfWeek == DayOfWeek.FRIDAY) {
            lastPublishedDate.plusDays(2)
        } else {
            lastPublishedDate
        }

        val finalDays = linkedMapOf<LocalDate, List<Lesson>>()
        var cursor = startDate
        while (!cursor.isAfter(finishDate)) {
            when {
                parsedDays.containsKey(cursor) -> {
                    finalDays[cursor] = parsedDays[cursor] ?: emptyList()
                }
                tailLimitDate != null && !cursor.isAfter(tailLimitDate) -> {
                    finalDays[cursor] = emptyList()
                }
            }
            cursor = cursor.plusDays(1)
        }

        val changed = ScheduleRepository.saveDnevnikScheduleDays(context, finalDays)
        return finalDays.size to changed
    }

    private data class ParsedHwRow(
        val workId: String,
        val rawSubject: String,
        val task: String,
        val dueLabel: String,
        val status: String,
        val workUrl: String,
        val attachments: List<HomeworkFile>
    )

    private data class HwSyncResult(
        val newCount: Int,
        val updatedCount: Int,
        val totalParsed: Int,
        val newItems: List<HomeworkItem>
    )

    private fun isEmptyHomeworkPlaceholder(raw: String): Boolean {
        val norm = raw.lowercase()
            .replace('ё', 'е')
            .trim('.', ' ', '!', '-', '—', ';', ':')
        return norm.isBlank() ||
                norm == "не задано" ||
                norm == "нет" ||
                norm == "без дз" ||
                norm == "без домашнего задания" ||
                norm == "без задания"
    }

    private fun cleanDiaryHomeworkText(raw: String): String {
        val parts = raw.split(';')
            .map { it.trim() }
            .filter { it.isNotBlank() && !isEmptyHomeworkPlaceholder(it) }
            .distinct()
        return parts.joinToString("; ")
    }

    private fun parseDiaryHomeworkRows(dayObjects: List<JSONObject>): List<ParsedHwRow> {
        val today = LocalDate.now()
        val result = mutableListOf<ParsedHwRow>()
        val seenIds = HashSet<String>()

        for (dayObj in dayObjects) {
            val dayEpoch = dayObj.optString("date", "").toLongOrNull() ?: continue
            val dayDate = Instant.ofEpochSecond(dayEpoch)
                .atZone(ZoneOffset.UTC)
                .toLocalDate()
            if (dayDate.isBefore(today)) continue

            val dateStr = dayDate.format(shortDateFmt)
            val lessonsArr = dayObj.optJSONArray("lessons") ?: continue

            for (lIdx in 0 until lessonsArr.length()) {
                val lessonObj = lessonsArr.optJSONObject(lIdx) ?: continue
                if (lessonObj.optBoolean("isCanceled", false) || lessonObj.optBoolean("isEmpty", false)) {
                    continue
                }
                val hwObj = lessonObj.optJSONObject("homework") ?: continue
                val rawText = if (hwObj.isNull("text")) "" else hwObj.optString("text", "")
                val cleanText = cleanDiaryHomeworkText(rawText)
                if (cleanText.isBlank()) continue

                val subjObj = lessonObj.optJSONObject("subject") ?: continue
                val rawSubject = if (subjObj.isNull("name")) "" else subjObj.optString("name", "").trim()
                if (rawSubject.isBlank()) continue

                val number = lessonObj.optInt("number", 0)
                val lessonId = if (lessonObj.isNull("id")) "" else lessonObj.optString("id", "").trim()
                val rawHwId = if (hwObj.isNull("id")) "" else hwObj.optString("id", "").trim()
                val workId = if (rawHwId.isNotBlank() && rawHwId != "0") {
                    rawHwId
                } else {
                    val key = "${dateStr}_${lessonId.ifBlank { number.toString() }}_${SubjectMatcher.canonicalKey(rawSubject)}"
                    "d0_${key.hashCode()}"
                }
                if (!seenIds.add(workId)) continue

                val isCompleted = hwObj.optBoolean("isCompleted", false)
                val status = if (isCompleted) "Выполнено" else "Не выполнено"
                val dueLabel = if (number > 0) "$dateStr • $number ур." else dateStr
                val lessonUrl = if (lessonObj.isNull("url")) "" else lessonObj.optString("url", "").trim()

                val atts = mutableListOf<HomeworkFile>()
                val seenAttKeys = HashSet<String>()
                val attArr = hwObj.optJSONArray("attachments")
                if (attArr != null) {
                    for (aIdx in 0 until attArr.length()) {
                        val aObj = attArr.optJSONObject(aIdx) ?: continue
                        val link = if (aObj.isNull("fileLink")) "" else aObj.optString("fileLink", "").trim()
                        if (link.isBlank()) continue

                        val rawName = if (aObj.isNull("fileName")) "" else aObj.optString("fileName", "").trim()
                        val ext = if (aObj.isNull("fileExtension")) "" else aObj.optString("fileExtension", "").trim()
                        val size = aObj.optLong("size", 0L)
                        val fileName = when {
                            rawName.isBlank() -> "Файл из Дневника" + if (ext.isNotBlank()) ".$ext" else ""
                            ext.isNotBlank() && !rawName.endsWith(".$ext", ignoreCase = true) -> "$rawName.$ext"
                            else -> rawName
                        }
                        val dedupKey = "${fileName.lowercase()}|$size"
                        if (!seenAttKeys.add(dedupKey)) continue

                        atts.add(
                            HomeworkFile(
                                name = fileName,
                                localPath = "",
                                remoteUrl = link,
                                mimeType = HomeworkRepository.guessMimeType(fileName.ifBlank { link }),
                                sizeBytes = size
                            )
                        )
                    }
                }

                result.add(
                    ParsedHwRow(
                        workId = workId,
                        rawSubject = rawSubject,
                        task = cleanText,
                        dueLabel = dueLabel,
                        status = status,
                        workUrl = lessonUrl,
                        attachments = atts
                    )
                )
            }
        }
        return result
    }

    private fun syncHomeworkBlocking(
        context: Context,
        profile: DnevnikProfile,
        userAgent: String,
        nearbyDays: List<JSONObject>
    ): HwSyncResult {
        val diaryRows = runCatching { parseDiaryHomeworkRows(nearbyDays) }
            .getOrDefault(emptyList())

        val htmlRows = runCatching {
            val hwPage = httpGet(URL_HOMEWORK_PAGE, userAgent)
            if (hwPage.isLoginRedirect() || hwPage.code !in 200..299) {
                emptyList()
            } else {
                parseHomeworkHtml(hwPage.body, hwPage.finalUrl)
            }
        }.getOrDefault(emptyList())

        if (diaryRows.isEmpty() && htmlRows.isEmpty()) {
            return HwSyncResult(0, 0, 0, emptyList())
        }

        val today = LocalDate.now()
        val mergedMap = linkedMapOf<String, ParsedHwRow>()
        diaryRows.forEach { mergedMap[it.workId] = it }

        fun rowDueDay(due: String): LocalDate? =
            SubjectMatcher.resolveDueDate(
                HomeworkItem("", "", "", due, emptyList(), false, System.currentTimeMillis()),
                today
            )

        htmlRows.forEach { hRow ->
            val existingDiary = mergedMap[hRow.workId]
            if (existingDiary != null) {
                val mergedAtts = if (existingDiary.attachments.isNotEmpty()) existingDiary.attachments else hRow.attachments
                mergedMap[hRow.workId] = existingDiary.copy(
                    workUrl = hRow.workUrl.ifBlank { existingDiary.workUrl },
                    attachments = mergedAtts
                )
                return@forEach
            }

            val hCanon = SubjectMatcher.canonicalKey(hRow.rawSubject)
            val hDay = rowDueDay(hRow.dueLabel)
            val matchingZeroId = mergedMap.entries.firstOrNull { (id, dRow) ->
                id.startsWith("d0_") &&
                        SubjectMatcher.canonicalKey(dRow.rawSubject) == hCanon &&
                        rowDueDay(dRow.dueLabel) == hDay &&
                        (dRow.task.contains(hRow.task, ignoreCase = true) ||
                                hRow.task.contains(dRow.task, ignoreCase = true))
            }
            if (matchingZeroId != null) {
                val dRow = matchingZeroId.value
                mergedMap[matchingZeroId.key] = dRow.copy(
                    workUrl = hRow.workUrl.ifBlank { dRow.workUrl },
                    attachments = if (dRow.attachments.isNotEmpty()) dRow.attachments else hRow.attachments
                )
            } else {
                mergedMap[hRow.workId] = hRow
            }
        }

        val parsedRows = mergedMap.values.toList()
        val settings = ScheduleRepository.getSettings(context)
        val dismissed = getDismissedWorkIds(context)
        val existingMap = HomeworkRepository.getAll(context).associateBy { it.id }

        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val statusJson = runCatching {
            JSONObject(prefs.getString(KEY_HW_STATUS_MAP, "{}") ?: "{}")
        }.getOrElse { JSONObject() }

        var newCount = 0
        var updatedCount = 0
        var workPageFetches = 0
        val newItems = mutableListOf<HomeworkItem>()

        parsedRows.forEach { row ->
            statusJson.put(row.workId, row.status)
            if (dismissed.contains(row.workId)) return@forEach

            val isServerDone = row.status.equals("Выполнено", ignoreCase = true) ||
                    row.status.equals("Проверено", ignoreCase = true)

            val itemId = "$DNEVNIK_ID_PREFIX${row.workId}"
            val existing = existingMap[itemId]
            val mappedSubject = SubjectMatcher.resolveToScheduleSubject(
                context, settings.subgroup, row.rawSubject
            )

            var remoteFiles = row.attachments
            if (remoteFiles.isEmpty() &&
                row.workUrl.isNotBlank() &&
                !isServerDone &&
                workPageFetches < 12 &&
                (row.task.contains("файл", ignoreCase = true) ||
                        row.task.contains("прикреп", ignoreCase = true) ||
                        row.task.contains("документ", ignoreCase = true))
            ) {
                workPageFetches++
                runCatching {
                    val workPage = httpGet(row.workUrl, userAgent)
                    if (workPage.code in 200..299 && !workPage.isLoginRedirect()) {
                        remoteFiles = parseAttachmentsFromHtml(workPage.body, workPage.finalUrl)
                    }
                }
            }

            val existingRemoteMap = existing?.files?.associateBy { it.remoteUrl }.orEmpty()
            val mergedRemoteFiles = remoteFiles.map { rf ->
                val savedLocal = existingRemoteMap[rf.remoteUrl]
                if (savedLocal != null && savedLocal.isDownloaded) savedLocal else rf
            }
            val customLocalFiles = existing?.files?.filter { it.remoteUrl.isBlank() }.orEmpty()
            val finalFiles = mergedRemoteFiles + customLocalFiles

            if (existing == null) {
                if (isServerDone) return@forEach
                val newItem = HomeworkItem(
                    id = itemId,
                    subject = mappedSubject,
                    task = row.task,
                    dueLabel = row.dueLabel,
                    photoPaths = emptyList(),
                    isDone = false,
                    createdAt = System.currentTimeMillis(),
                    files = finalFiles,
                    workUrl = row.workUrl
                )
                HomeworkRepository.upsert(context, newItem)
                newItems.add(newItem)
                newCount++
            } else {
                val updated = existing.copy(
                    subject = mappedSubject,
                    task = row.task,
                    dueLabel = row.dueLabel,
                    files = if (finalFiles.isNotEmpty()) finalFiles else existing.files,
                    workUrl = row.workUrl.ifBlank { existing.workUrl }
                )
                if (updated != existing) {
                    HomeworkRepository.upsert(context, updated)
                    updatedCount++
                }
            }
        }

        prefs.edit().putString(KEY_HW_STATUS_MAP, statusJson.toString()).apply()
        runCatching { CookieManager.getInstance().flush() }
        return HwSyncResult(newCount, updatedCount, parsedRows.size, newItems)
    }

    private fun parseHomeworkHtml(html: String, baseUrl: String): List<ParsedHwRow> {
        val tableRegex = Regex(
            "<table[^>]*class=\"[^\"]*\\bhmw\\b[^\"]*\"[^>]*>([\\s\\S]*?)</table>",
            RegexOption.IGNORE_CASE
        )
        val tableBody = tableRegex.find(html)?.groupValues?.get(1) ?: return emptyList()

        val trRegex = Regex("<tr[^>]*>([\\s\\S]*?)</tr>", RegexOption.IGNORE_CASE)
        val tdRegex = Regex("<td[^>]*>([\\s\\S]*?)</td>", RegexOption.IGNORE_CASE)
        val anchorRegex = Regex("<a[^>]*href=[\"']([^\"']+)[\"'][^>]*>([\\s\\S]*?)</a>", RegexOption.IGNORE_CASE)
        val workIdRegex = Regex("work=(\\d+)")

        val result = mutableListOf<ParsedHwRow>()
        val seenIds = HashSet<String>()

        trRegex.findAll(tableBody).forEach { trMatch ->
            val rowHtml = trMatch.groupValues[1]
            val cells = tdRegex.findAll(rowHtml).map { it.groupValues[1] }.toList()
            if (cells.size < 6) return@forEach

            val taskCell = cells[0]
            val taskText = cleanHtmlText(taskCell)
            val rawSubject = cleanHtmlText(cells[2])
            val statusText = cleanHtmlText(cells[5])
            if (taskText.isBlank() || rawSubject.isBlank()) return@forEach

            var workUrl = ""
            anchorRegex.findAll(taskCell).forEach { aMatch ->
                val href = Html.fromHtml(aMatch.groupValues[1], Html.FROM_HTML_MODE_COMPACT).toString().trim()
                if (href.contains("work=") || href.contains("homework", ignoreCase = true)) {
                    if (workUrl.isBlank()) {
                        workUrl = runCatching { URL(URL(baseUrl), href).toString() }.getOrDefault("")
                    }
                }
            }

            val rawWorkId = workIdRegex.find(taskCell)?.groupValues?.get(1)
            val dueFormatted = formatHomeworkDue(cells[3])
            val fallbackId = "${rawSubject}_${dueFormatted}_${taskText.hashCode()}"
            val workId = rawWorkId ?: "h_${fallbackId.hashCode()}"
            if (!seenIds.add(workId)) return@forEach

            val rowAttachments = parseAttachmentsFromHtml(rowHtml, baseUrl)

            result.add(
                ParsedHwRow(
                    workId = workId,
                    rawSubject = rawSubject,
                    task = taskText,
                    dueLabel = dueFormatted,
                    status = statusText,
                    workUrl = workUrl,
                    attachments = rowAttachments
                )
            )
        }
        return result
    }

    private fun parseAttachmentsFromHtml(htmlFragment: String, baseUrl: String): List<HomeworkFile> {
        val anchorRegex = Regex(
            "<a[^>]*href=[\"']([^\"']+)[\"'][^>]*>([\\s\\S]*?)</a>",
            RegexOption.IGNORE_CASE
        )
        val found = linkedMapOf<String, HomeworkFile>()
        val base = runCatching { URL(baseUrl) }.getOrNull() ?: return emptyList()

        anchorRegex.findAll(htmlFragment).forEach { m ->
            val rawHref = Html.fromHtml(m.groupValues[1], Html.FROM_HTML_MODE_COMPACT).toString().trim()
            if (rawHref.isBlank() || rawHref.startsWith("#") || rawHref.startsWith("javascript:", true)) return@forEach

            val absUrl = runCatching { URL(base, rawHref).toString() }.getOrNull() ?: return@forEach
            val lower = absUrl.lowercase()

            val isAttachment = lower.contains("files.dnevnik") ||
                    lower.contains("/download") ||
                    lower.contains("/attachment") ||
                    lower.contains("file=") ||
                    lower.contains("attach") ||
                    fileExtRegex.containsMatchIn(lower)

            if (!isAttachment) return@forEach

            val linkLabel = cleanHtmlText(m.groupValues[2])
            val nameFromUrl = runCatching {
                URLDecoder.decode(URL(absUrl).path.substringAfterLast('/'), "UTF-8")
            }.getOrDefault("")
            val name = linkLabel.ifBlank { nameFromUrl.ifBlank { "Файл из Дневника" } }

            found[absUrl] = HomeworkFile(
                name = name,
                localPath = "",
                remoteUrl = absUrl,
                mimeType = HomeworkRepository.guessMimeType(name.ifBlank { absUrl }),
                sizeBytes = 0L
            )
        }
        return found.values.toList()
    }

    private fun formatHomeworkDue(lessonHtml: String): String {
        val text = cleanHtmlText(lessonHtml)
        val dateMatch = Regex("(\\d{1,2})\\s+([а-яА-ЯёЁ]+)\\s+(\\d{4})").find(text)
        val lessonNumMatch = Regex("(\\d{1,2})\\s*урок", RegexOption.IGNORE_CASE).find(text)

        val datePart = if (dateMatch != null) {
            val day = dateMatch.groupValues[1].toIntOrNull()
            val month = ruMonths[dateMatch.groupValues[2].lowercase()]
            val year = dateMatch.groupValues[3].toIntOrNull()
            if (day != null && month != null && year != null) {
                runCatching { LocalDate.of(year, month, day).format(shortDateFmt) }
                    .getOrDefault("${dateMatch.groupValues[1]} ${dateMatch.groupValues[2]}")
            } else {
                "${dateMatch.groupValues[1]} ${dateMatch.groupValues[2]}"
            }
        } else {
            ""
        }

        val lessonPart = lessonNumMatch?.let { "${it.groupValues[1]} ур." }.orEmpty()
        return listOf(datePart, lessonPart).filter { it.isNotBlank() }.joinToString(" • ")
    }

    private fun cleanHtmlText(rawHtml: String): String {
        val spanned = Html.fromHtml(rawHtml, Html.FROM_HTML_MODE_COMPACT).toString()
        return spanned
            .replace('\u00A0', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private data class HttpResult(
        val finalUrl: String,
        val code: Int,
        val body: String
    ) {
        fun isLoginRedirect(): Boolean {
            val low = finalUrl.lowercase()
            return low.contains("login.dnevnik") ||
                    low.contains("esia.gosuslugi") ||
                    low.contains("/oauth") ||
                    low.contains("auth.")
        }
    }

    private data class HttpBinaryResult(
        val fileName: String,
        val mimeType: String,
        val bytes: ByteArray
    )

    private fun httpDownloadBytes(urlString: String, userAgent: String): HttpBinaryResult {
        var currentUrl = urlString
        val cm = CookieManager.getInstance()

        for (step in 0 until 8) {
            val url = URL(currentUrl)
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = 20000
                readTimeout = 25000
                setRequestProperty("User-Agent", userAgent)
                val cookieHeader = cm.getCookie(currentUrl)
                if (!cookieHeader.isNullOrBlank()) {
                    setRequestProperty("Cookie", cookieHeader)
                }
            }

            try {
                val code = conn.responseCode
                conn.headerFields?.forEach { (key, values) ->
                    if (key != null && key.equals("Set-Cookie", ignoreCase = true)) {
                        values?.forEach { cookieVal -> cm.setCookie(currentUrl, cookieVal) }
                    }
                }

                if (code in 300..399) {
                    val loc = conn.getHeaderField("Location") ?: break
                    currentUrl = URL(url, loc).toString()
                    continue
                }

                if (code !in 200..299) {
                    error("Ошибка загрузки файла (HTTP $code)")
                }

                val cd = conn.getHeaderField("Content-Disposition").orEmpty()
                val nameFromCd = Regex("filename\\*?=(?:UTF-8''|\"?)([^\";]+)\"?", RegexOption.IGNORE_CASE)
                    .find(cd)?.groupValues?.get(1)
                    ?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrDefault(it) }
                    .orEmpty()
                val nameFromUrl = runCatching {
                    URLDecoder.decode(url.path.substringAfterLast('/'), "UTF-8")
                }.getOrDefault("")

                val mime = conn.contentType?.substringBefore(';')?.trim().orEmpty()
                val rawStream = conn.inputStream
                val decodedStream = if ("gzip".equals(conn.contentEncoding, ignoreCase = true)) {
                    GZIPInputStream(rawStream)
                } else {
                    rawStream
                }
                val bytes = decodedStream.use { input ->
                    val bos = ByteArrayOutputStream()
                    val buf = ByteArray(8192)
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        bos.write(buf, 0, read)
                    }
                    bos.toByteArray()
                }
                return HttpBinaryResult(
                    fileName = nameFromCd.ifBlank { nameFromUrl },
                    mimeType = mime,
                    bytes = bytes
                )
            } finally {
                conn.disconnect()
                runCatching { cm.flush() }
            }
        }
        error("Слишком много перенаправлений при скачивании файла")
    }

    private fun httpGet(
        urlString: String,
        userAgent: String,
        acceptJson: Boolean = false
    ): HttpResult {
        var currentUrl = urlString
        val cm = CookieManager.getInstance()

        for (step in 0 until 8) {
            val url = URL(currentUrl)
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = 15000
                readTimeout = 15000
                setRequestProperty("User-Agent", userAgent)
                setRequestProperty("Accept-Encoding", "gzip")
                setRequestProperty(
                    "Accept",
                    if (acceptJson) "application/json, text/plain, */*"
                    else "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8"
                )
                val cookieHeader = cm.getCookie(currentUrl)
                if (!cookieHeader.isNullOrBlank()) {
                    setRequestProperty("Cookie", cookieHeader)
                }
            }

            try {
                val code = conn.responseCode
                conn.headerFields?.forEach { (key, values) ->
                    if (key != null && key.equals("Set-Cookie", ignoreCase = true)) {
                        values?.forEach { cookieVal ->
                            cm.setCookie(currentUrl, cookieVal)
                        }
                    }
                }

                if (code in 300..399) {
                    val loc = conn.getHeaderField("Location") ?: break
                    currentUrl = URL(url, loc).toString()
                    continue
                }

                val rawStream = if (code in 200..299) conn.inputStream else (conn.errorStream ?: conn.inputStream)
                val decodedStream = if ("gzip".equals(conn.contentEncoding, ignoreCase = true)) {
                    GZIPInputStream(rawStream)
                } else {
                    rawStream
                }
                val body = BufferedReader(InputStreamReader(decodedStream, Charsets.UTF_8)).use { it.readText() }
                return HttpResult(currentUrl, code, body)
            } finally {
                conn.disconnect()
                runCatching { cm.flush() }
            }
        }
        return HttpResult(currentUrl, 0, "")
    }

    private fun extractBalancedJson(source: String, marker: String): JSONObject? {
        val markerIdx = source.indexOf(marker)
        if (markerIdx < 0) return null
        val startIdx = source.indexOf('{', markerIdx)
        if (startIdx < 0) return null

        var depth = 0
        var inString = false
        var escaped = false

        for (i in startIdx until source.length) {
            val c = source[i]
            if (escaped) {
                escaped = false
                continue
            }
            if (inString) {
                when (c) {
                    '\\' -> escaped = true
                    '"' -> inString = false
                }
                continue
            }
            when (c) {
                '"' -> inString = true
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) {
                        return runCatching {
                            JSONObject(source.substring(startIdx, i + 1))
                        }.getOrNull()
                    }
                }
            }
        }
        return null
    }

    private fun parseMarksInitialState(root: JSONObject): DnevnikProfile? {
        val apiUrl = root.optString("apiUrl", "https://dnevnik.ru/r/omsk/api/v2")
        val contextObj = root.optJSONObject("context") ?: return null
        val memberships = contextObj.optJSONArray("schoolMemberships") ?: return null
        if (memberships.length() == 0) return null

        var membership = memberships.getJSONObject(0)
        for (i in 0 until memberships.length()) {
            val cand = memberships.getJSONObject(i)
            val groups = cand.optJSONArray("groups")
            if (groups != null && groups.length() > 0) {
                membership = cand
                break
            }
        }

        val personId = membership.optString("personId", "")
        val schoolId = membership.optString("schoolId", "")
        if (personId.isBlank() || schoolId.isBlank()) return null

        val firstName = membership.optString("firstName", "")
        val lastName = membership.optString("lastName", "")
        val studentName = "$firstName $lastName".trim().ifBlank { "Ученик" }
        val schoolName = membership.optString("schoolName", "")
        val ratingsUrl = membership.optString("ratingsUrl", "")

        val groups = membership.optJSONArray("groups")
        val currentGroup = if (groups != null && groups.length() > 0) groups.getJSONObject(0) else null
        var groupId = currentGroup?.optString("groupId", "").orEmpty()
        var groupName = currentGroup?.optString("groupName", "").orEmpty()

        val periods = mutableListOf<DnevnikPeriod>()
        val history = membership.optJSONArray("groupHistory")
        if (history != null && history.length() > 0) {
            var matchedGroupObj: JSONObject? = null
            for (i in 0 until history.length()) {
                val g = history.getJSONObject(i)
                if (groupId.isNotBlank() && g.optString("id") == groupId) {
                    matchedGroupObj = g
                    break
                }
            }
            if (matchedGroupObj == null) {
                matchedGroupObj = history.getJSONObject(history.length() - 1)
                if (groupId.isBlank()) groupId = matchedGroupObj.optString("id", "")
                if (groupName.isBlank()) groupName = matchedGroupObj.optString("name", "")
            }

            val pArr = matchedGroupObj.optJSONArray("periods")
            if (pArr != null) {
                for (i in 0 until pArr.length()) {
                    val p = pArr.getJSONObject(i)
                    periods.add(
                        DnevnikPeriod(
                            id = p.optString("id", ""),
                            name = p.optString("name", "Период ${i + 1}"),
                            shortName = p.optString("shortName", ""),
                            isDefault = p.optBoolean("isDefault", false)
                        )
                    )
                }
            }
        }

        if (groupId.isBlank()) return null
        return DnevnikProfile(
            apiUrl = apiUrl,
            personId = personId,
            schoolId = schoolId,
            groupId = groupId,
            groupName = groupName,
            studentName = studentName,
            schoolName = schoolName,
            ratingsUrl = ratingsUrl,
            periods = periods
        )
    }

    private fun parseSubjectsGradesRaw(root: JSONObject): List<RawSubjectGrades> {
        val arr = root.optJSONArray("subjects") ?: return emptyList()
        val list = mutableListOf<RawSubjectGrades>()

        for (i in 0 until arr.length()) {
            val sObj = arr.getJSONObject(i)
            val id = sObj.optString("id", "")
            val name = sObj.optString("name", "Предмет")
            val canonSubj = SubjectMatcher.canonicalKey(name)
            val avgObj = sObj.optJSONObject("average") ?: sObj.optJSONObject("weightedAverage")
            val avgText = avgObj?.optString("value", "")?.trim().orEmpty()
            val avgNumeric = avgText.replace(',', '.').toDoubleOrNull()
            val mood = avgObj?.optString("mood", "").orEmpty()

            val refs = mutableListOf<RawMarkRef>()
            val worksArr = sObj.optJSONArray("works")
            if (worksArr != null) {
                for (wIdx in 0 until worksArr.length()) {
                    val w = worksArr.getJSONObject(wIdx)
                    if (w.optBoolean("isHidden", false)) continue
                    val workId = optNullableString(w, "workId")
                    val workName = w.optString("name", "Оценка")
                    val dateSec = w.optString("date", "0").toLongOrNull() ?: 0L
                    val lessonNum = w.optInt("lessonNumber", 0)
                    val usedInAvg = w.optJSONObject("type")
                        ?.optBoolean("isUsedAtAverageMarkCalculation", true) ?: true

                    val mArr = w.optJSONArray("marks") ?: continue
                    for (mIdx in 0 until mArr.length()) {
                        val m = mArr.getJSONObject(mIdx)
                        val markId = optNullableString(m, "id")
                        val valStr = m.optString("value", "").trim()
                        if (valStr.isBlank()) continue
                        val numVal = valStr.firstOrNull { it in '1'..'5' }?.digitToIntOrNull()
                        refs.add(
                            RawMarkRef(
                                markId = markId,
                                workId = workId,
                                canonicalSubj = canonSubj,
                                entry = DnevnikMarkEntry(
                                    value = valStr,
                                    numericValue = numVal,
                                    mood = m.optString("mood", ""),
                                    dateEpochSec = dateSec,
                                    workName = workName,
                                    lessonNumber = lessonNum,
                                    comment = m.optString("comment", ""),
                                    usedInAverage = usedInAvg
                                )
                            )
                        )
                    }
                }
            }

            refs.sortBy { it.entry.dateEpochSec }
            val marks = refs.map { it.entry }

            val computedAvg = if (avgNumeric != null) {
                avgNumeric
            } else {
                val counted = marks.filter { it.usedInAverage && it.numericValue != null }
                if (counted.isNotEmpty()) counted.sumOf { it.numericValue!! }.toDouble() / counted.size else null
            }
            val displayAvg = avgText.ifBlank {
                computedAvg?.let { String.format("%.2f", it).replace('.', ',') }.orEmpty()
            }

            list.add(
                RawSubjectGrades(
                    base = DnevnikSubjectGrades(
                        id = id,
                        name = name,
                        averageText = displayAvg,
                        averageNumeric = computedAvg,
                        mood = mood,
                        marks = marks,
                        absenceCount = sObj.optInt("countAbsence", 0),
                        lateCount = sObj.optInt("countBeingLate", 0),
                        illCount = sObj.optInt("countIllAbsence", 0)
                    ),
                    markRefs = refs
                )
            )
        }

        return list.sortedWith(
            compareByDescending<RawSubjectGrades> { it.markRefs.isNotEmpty() || it.base.averageNumeric != null }
                .thenBy { it.base.name }
        )
    }

    private fun parseRatingsState(root: JSONObject): DnevnikRatingSummary {
        val isPro = root.optBoolean("isPro", false)
        val commonInfo = root.optJSONObject("commonInformation")
        val groupPlace = commonInfo?.optInt("groupRatingPlace", -1) ?: -1
        val parallelPlace = commonInfo?.optInt("parallelRatingPlace", -1) ?: -1

        var groupScale = -1
        var neighborTrend = ""
        val groupPlaces = root.optJSONObject("groupRating")?.optJSONArray("rankingPlaces")
        if (groupPlaces != null) {
            for (i in 0 until groupPlaces.length()) {
                val p = groupPlaces.getJSONObject(i)
                if (p.optJSONObject("contextPerson") != null) {
                    groupScale = p.optInt("scalePercent", -1)
                    val ch = p.optJSONObject("averageMarkChange")
                    if (ch != null) {
                        val arrow = if (ch.optString("trend") == "Up") "↑" else "↓"
                        neighborTrend = "$arrow ${ch.optString("value")}".trim()
                    }
                } else if (neighborTrend.isBlank()) {
                    val ch = p.optJSONObject("averageMarkChange")
                    if (ch != null) {
                        val arrow = if (ch.optString("trend") == "Up") "↑" else "↓"
                        neighborTrend = "соседи: $arrow ${ch.optString("value")}".trim()
                    }
                }
            }
        }

        var parallelScale = -1
        val parallelPlaces = root.optJSONObject("parallelRating")?.optJSONArray("rankingPlaces")
        if (parallelPlaces != null) {
            for (i in 0 until parallelPlaces.length()) {
                val p = parallelPlaces.getJSONObject(i)
                if (p.optJSONObject("contextPerson") != null) {
                    parallelScale = p.optInt("scalePercent", -1)
                }
            }
        }

        val subjectChanges = mutableMapOf<String, DnevnikSubjectRatingChange>()
        val subjArr = root.optJSONObject("subjectTop")?.optJSONArray("subjects")
        if (subjArr != null) {
            for (i in 0 until subjArr.length()) {
                val item = subjArr.getJSONObject(i)
                val sObj = item.optJSONObject("subject") ?: continue
                val chObj = item.optJSONObject("averageMarkChange") ?: continue
                val sid = sObj.optString("id", "")
                val sname = sObj.optString("name", "")
                val changeVal = chObj.optString("value", "")
                val trend = chObj.optString("trend", "")
                if (sid.isNotBlank() && changeVal.isNotBlank()) {
                    subjectChanges[sid] = DnevnikSubjectRatingChange(sid, sname, changeVal, trend)
                }
            }
        }

        return DnevnikRatingSummary(
            isPro = isPro,
            groupPlace = groupPlace,
            parallelPlace = parallelPlace,
            groupScalePercent = groupScale,
            parallelScalePercent = parallelScale,
            neighborTrendText = neighborTrend,
            subjectChanges = subjectChanges
        )
    }

    fun marksNeededForTarget(marks: List<DnevnikMarkEntry>, targetAvg: Double, markToAdd: Int = 5): Int? {
        val counted = marks.filter { it.usedInAverage && it.numericValue != null }
        if (counted.isEmpty()) return null
        val sum = counted.sumOf { it.numericValue!! }.toDouble()
        val count = counted.size.toDouble()
        if (sum / count + 1e-9 >= targetAvg) return 0
        if (markToAdd <= targetAvg) return null
        val needed = ceil(((targetAvg * count) - sum - 1e-9) / (markToAdd - targetAvg)).toInt()
        return needed.coerceAtLeast(1)
    }

    fun formatEpochDate(epochSec: Long): String {
        if (epochSec <= 0L) return ""
        return runCatching {
            Instant.ofEpochSecond(epochSec)
                .atZone(ZoneId.systemDefault())
                .toLocalDate()
                .format(shortDateFmt)
        }.getOrDefault("")
    }

    private fun serializeSnapshot(s: DnevnikSnapshot): JSONObject {
        val root = JSONObject()
        root.put("selectedPeriodId", s.selectedPeriodId)
        root.put("lastSyncTimeMs", s.lastSyncTimeMs)
        root.put("lastHwSyncCount", s.lastHwSyncCount)

        root.put("profile", JSONObject().apply {
            put("apiUrl", s.profile.apiUrl)
            put("personId", s.profile.personId)
            put("schoolId", s.profile.schoolId)
            put("groupId", s.profile.groupId)
            put("groupName", s.profile.groupName)
            put("studentName", s.profile.studentName)
            put("schoolName", s.profile.schoolName)
            put("ratingsUrl", s.profile.ratingsUrl)
            put("periods", JSONArray().apply {
                s.profile.periods.forEach { p ->
                    put(JSONObject().apply {
                        put("id", p.id)
                        put("name", p.name)
                        put("shortName", p.shortName)
                        put("isDefault", p.isDefault)
                    })
                }
            })
        })

        root.put("subjects", JSONArray().apply {
            s.subjects.forEach { subj ->
                put(JSONObject().apply {
                    put("id", subj.id)
                    put("name", subj.name)
                    put("averageText", subj.averageText)
                    if (subj.averageNumeric != null) put("averageNumeric", subj.averageNumeric)
                    put("mood", subj.mood)
                    put("absenceCount", subj.absenceCount)
                    put("lateCount", subj.lateCount)
                    put("illCount", subj.illCount)
                    put("marks", JSONArray().apply {
                        subj.marks.forEach { m ->
                            put(JSONObject().apply {
                                put("value", m.value)
                                if (m.numericValue != null) put("numericValue", m.numericValue)
                                put("mood", m.mood)
                                put("dateEpochSec", m.dateEpochSec)
                                put("workName", m.workName)
                                put("lessonNumber", m.lessonNumber)
                                put("comment", m.comment)
                                put("usedInAverage", m.usedInAverage)
                                put("discoveredAtMs", m.discoveredAtMs)
                                if (m.lessonTopic.isNotBlank()) put("lessonTopic", m.lessonTopic)
                            })
                        }
                    })
                })
            }
        })

        if (s.rating != null) {
            val r = s.rating
            root.put("rating", JSONObject().apply {
                put("isPro", r.isPro)
                put("groupPlace", r.groupPlace)
                put("parallelPlace", r.parallelPlace)
                put("groupScalePercent", r.groupScalePercent)
                put("parallelScalePercent", r.parallelScalePercent)
                put("neighborTrendText", r.neighborTrendText)
                put("subjectChanges", JSONArray().apply {
                    r.subjectChanges.values.forEach { ch ->
                        put(JSONObject().apply {
                            put("subjectId", ch.subjectId)
                            put("subjectName", ch.subjectName)
                            put("changeValue", ch.changeValue)
                            put("trend", ch.trend)
                        })
                    }
                })
            })
        }
        return root
    }

    private fun deserializeSnapshot(root: JSONObject): DnevnikSnapshot {
        val pObj = root.getJSONObject("profile")
        val periodsArr = pObj.optJSONArray("periods") ?: JSONArray()
        val periods = mutableListOf<DnevnikPeriod>()
        for (i in 0 until periodsArr.length()) {
            val po = periodsArr.getJSONObject(i)
            periods.add(
                DnevnikPeriod(
                    id = po.getString("id"),
                    name = po.getString("name"),
                    shortName = po.optString("shortName", ""),
                    isDefault = po.optBoolean("isDefault", false)
                )
            )
        }
        val profile = DnevnikProfile(
            apiUrl = pObj.getString("apiUrl"),
            personId = pObj.getString("personId"),
            schoolId = pObj.getString("schoolId"),
            groupId = pObj.getString("groupId"),
            groupName = pObj.optString("groupName", ""),
            studentName = pObj.optString("studentName", ""),
            schoolName = pObj.optString("schoolName", ""),
            ratingsUrl = pObj.optString("ratingsUrl", ""),
            periods = periods
        )

        val subjArr = root.optJSONArray("subjects") ?: JSONArray()
        val subjects = mutableListOf<DnevnikSubjectGrades>()
        for (i in 0 until subjArr.length()) {
            val so = subjArr.getJSONObject(i)
            val mArr = so.optJSONArray("marks") ?: JSONArray()
            val marks = mutableListOf<DnevnikMarkEntry>()
            for (j in 0 until mArr.length()) {
                val mo = mArr.getJSONObject(j)
                marks.add(
                    DnevnikMarkEntry(
                        value = mo.getString("value"),
                        numericValue = if (mo.has("numericValue")) mo.getInt("numericValue") else null,
                        mood = mo.optString("mood", ""),
                        dateEpochSec = mo.optLong("dateEpochSec", 0L),
                        workName = mo.optString("workName", ""),
                        lessonNumber = mo.optInt("lessonNumber", 0),
                        comment = mo.optString("comment", ""),
                        usedInAverage = mo.optBoolean("usedInAverage", true),
                        discoveredAtMs = mo.optLong("discoveredAtMs", 0L),
                        lessonTopic = mo.optString("lessonTopic", "")
                    )
                )
            }
            subjects.add(
                DnevnikSubjectGrades(
                    id = so.getString("id"),
                    name = so.getString("name"),
                    averageText = so.optString("averageText", ""),
                    averageNumeric = if (so.has("averageNumeric")) so.getDouble("averageNumeric") else null,
                    mood = so.optString("mood", ""),
                    marks = marks,
                    absenceCount = so.optInt("absenceCount", 0),
                    lateCount = so.optInt("lateCount", 0),
                    illCount = so.optInt("illCount", 0)
                )
            )
        }

        val ratingObj = root.optJSONObject("rating")
        val rating = if (ratingObj != null) {
            val chMap = mutableMapOf<String, DnevnikSubjectRatingChange>()
            val chArr = ratingObj.optJSONArray("subjectChanges") ?: JSONArray()
            for (i in 0 until chArr.length()) {
                val co = chArr.getJSONObject(i)
                val ch = DnevnikSubjectRatingChange(
                    subjectId = co.getString("subjectId"),
                    subjectName = co.optString("subjectName", ""),
                    changeValue = co.optString("changeValue", ""),
                    trend = co.optString("trend", "")
                )
                chMap[ch.subjectId] = ch
            }
            DnevnikRatingSummary(
                isPro = ratingObj.optBoolean("isPro", false),
                groupPlace = ratingObj.optInt("groupPlace", -1),
                parallelPlace = ratingObj.optInt("parallelPlace", -1),
                groupScalePercent = ratingObj.optInt("groupScalePercent", -1),
                parallelScalePercent = ratingObj.optInt("parallelScalePercent", -1),
                neighborTrendText = ratingObj.optString("neighborTrendText", ""),
                subjectChanges = chMap
            )
        } else null

        return DnevnikSnapshot(
            profile = profile,
            selectedPeriodId = root.optString("selectedPeriodId", ""),
            subjects = subjects,
            rating = rating,
            lastSyncTimeMs = root.optLong("lastSyncTimeMs", 0L),
            lastHwSyncCount = root.optInt("lastHwSyncCount", 0)
        )
    }
}

object DnevnikLoginDialog {

    @SuppressLint("SetJavaScriptEnabled")
    fun show(activity: Activity, onAuthenticated: () -> Unit) {
        val density = activity.resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()

        val dialog = Dialog(activity, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0B1120"))
        }

        val topBar = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#0F172A"))
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }

        val btnClose = Button(activity).apply {
            text = "Закрыть"
            isAllCaps = false
            textSize = 13f
            minHeight = 0
            minimumHeight = 0
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(Color.parseColor("#1E293B"))
            }
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setOnClickListener { dialog.dismiss() }
        }

        val statusLabel = TextView(activity).apply {
            text = "Вход в Дневник.ру"
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                .apply { marginStart = dp(8); marginEnd = dp(8) }
        }

        val btnDone = Button(activity).apply {
            text = "Готово ✓"
            isAllCaps = false
            textSize = 13f
            minHeight = 0
            minimumHeight = 0
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(Color.parseColor("#0284C7"))
            }
            setPadding(dp(12), dp(8), dp(12), dp(8))
            visibility = View.GONE
        }

        topBar.addView(btnClose)
        topBar.addView(statusLabel)
        topBar.addView(btnDone)
        root.addView(topBar)

        val progressBar = ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = true
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(3)
            )
        }
        root.addView(progressBar)

        val webView = WebView(activity).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.databaseEnabled = true
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
        }

        val cm = CookieManager.getInstance()
        cm.setAcceptCookie(true)
        cm.setAcceptThirdPartyCookies(webView, true)

        var warmedHomework = false
        var finished = false

        fun finishAuth() {
            if (finished) return
            finished = true
            cm.flush()
            DnevnikRepository.markLoggedIn(activity)
            dialog.dismiss()
            onAuthenticated()
        }

        btnDone.setOnClickListener { finishAuth() }

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val uri = request.url ?: return false
                val scheme = uri.scheme?.lowercase().orEmpty()
                if (scheme == "http" || scheme == "https") return false
                runCatching {
                    activity.startActivity(Intent(Intent.ACTION_VIEW, uri))
                }
                return true
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                progressBar.visibility = View.VISIBLE
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                progressBar.visibility = View.GONE
                cm.flush()
                val u = url?.lowercase().orEmpty()
                val isAuthPage = u.contains("login") || u.contains("esia") ||
                        u.contains("gosuslugi") || u.contains("oauth") || u.isBlank()

                if (!isAuthPage && (u.contains("dnevnik.ru/r/") || u.contains("dnevnik.ru/userfeed"))) {
                    btnDone.visibility = View.VISIBLE
                    if (!warmedHomework) {
                        warmedHomework = true
                        statusLabel.text = "Подключаем ДЗ и оценки..."
                        view?.loadUrl("https://schools.dnevnik.ru/v2/r/omsk/homework")
                    } else if (u.contains("schools.dnevnik.ru")) {
                        statusLabel.text = "Готово! Загружаем..."
                        finishAuth()
                    } else {
                        finishAuth()
                    }
                } else if (u.contains("schools.dnevnik.ru") && !isAuthPage) {
                    finishAuth()
                }
            }
        }

        root.addView(webView)
        dialog.setContentView(root)
        dialog.setOnDismissListener {
            runCatching { webView.destroy() }
        }
        dialog.show()
        webView.loadUrl("https://dnevnik.ru/r/omsk/marks")
    }
}

object DnevnikWorkWebDialog {

    @SuppressLint("SetJavaScriptEnabled")
    fun show(
        activity: Activity,
        targetUrl: String,
        titleText: String,
        onPickFiles: (ValueCallback<Array<Uri>>, Array<String>?, Boolean) -> Unit,
        onClosed: () -> Unit
    ) {
        val density = activity.resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()

        val dialog = Dialog(activity, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0B1120"))
        }

        val topBar = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#0F172A"))
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }

        val btnClose = Button(activity).apply {
            text = "Готово / Закрыть"
            isAllCaps = false
            textSize = 13f
            minHeight = 0
            minimumHeight = 0
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(Color.parseColor("#0284C7"))
            }
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setOnClickListener { dialog.dismiss() }
        }

        val statusLabel = TextView(activity).apply {
            text = titleText.ifBlank { "Задание в Дневник.ру" }
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER_VERTICAL
            maxLines = 1
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                .apply { marginEnd = dp(8) }
        }

        topBar.addView(statusLabel)
        topBar.addView(btnClose)
        root.addView(topBar)

        val progressBar = ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = true
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(3)
            )
        }
        root.addView(progressBar)

        val webView = WebView(activity).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.databaseEnabled = true
            settings.allowFileAccess = true
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
        }

        val cm = CookieManager.getInstance()
        cm.setAcceptCookie(true)
        cm.setAcceptThirdPartyCookies(webView, true)

        webView.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                webView: WebView?,
                filePathCallback: ValueCallback<Array<Uri>>,
                fileChooserParams: FileChooserParams?
            ): Boolean {
                val allowMultiple = fileChooserParams?.mode == FileChooserParams.MODE_OPEN_MULTIPLE
                onPickFiles(filePathCallback, fileChooserParams?.acceptTypes, allowMultiple)
                return true
            }
        }

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val uri = request.url ?: return false
                val scheme = uri.scheme?.lowercase().orEmpty()
                if (scheme == "http" || scheme == "https") return false
                runCatching { activity.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                return true
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                progressBar.visibility = View.VISIBLE
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                progressBar.visibility = View.GONE
                cm.flush()
            }
        }

        root.addView(webView)
        dialog.setContentView(root)
        dialog.setOnDismissListener {
            runCatching { webView.destroy() }
            onClosed()
        }
        dialog.show()
        webView.loadUrl(targetUrl.ifBlank { DnevnikRepository.URL_HOMEWORK_PAGE })
    }
}