package com.example.widgetandroid

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.util.Log
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

class LessonWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (appWidgetId in appWidgetIds) {
            updateAppWidget(context, appWidgetManager, appWidgetId)
        }
        scheduleNextUpdate(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)

        if (intent.action == NotificationHelper.ACTION_EVENING_HW_REMINDER) {
            NotificationHelper.onEveningReminderFired(context)
            return
        }

        when (intent.action) {
            ACTION_UPDATE_WIDGET,
            ACTION_BELL_TRANSITION,
            ACTION_PRE_BELL_VIBRATE,
            ACTION_WATCHDOG_UPDATE,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_DATE_CHANGED -> {
                updateAllWidgets(context)
                scheduleNextUpdate(context)
            }
        }
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        val miniIds = AppWidgetManager.getInstance(context)
            .getAppWidgetIds(ComponentName(context, MiniTimerWidgetProvider::class.java))
        if (miniIds.isEmpty()) {
            cancelScheduledUpdate(context)
        }
    }

    companion object {
        private const val TAG = "LessonWidget"
        const val ACTION_UPDATE_WIDGET = "com.example.widgetandroid.ACTION_UPDATE_WIDGET"
        private const val ACTION_BELL_TRANSITION = "com.example.widgetandroid.ACTION_BELL_TRANSITION"
        private const val ACTION_PRE_BELL_VIBRATE = "com.example.widgetandroid.ACTION_PRE_BELL_VIBRATE"
        private const val ACTION_WATCHDOG_UPDATE = "com.example.widgetandroid.ACTION_WATCHDOG_UPDATE"

        private const val REQ_CODE_TICK = 1001
        private const val REQ_CODE_OPEN_APP = 1002
        private const val REQ_CODE_BOUNDARY = 1004
        private const val REQ_CODE_WATCHDOG = 1005
        private const val REQ_CODE_VIBRATE = 1006
        private const val REQ_CODE_REFRESH_BTN = 1007

        private val allProgressIds = listOf(
            R.id.progress_lesson_my_blue,
            R.id.progress_lesson_red,
            R.id.progress_lesson_blue,
            R.id.progress_lesson_green,
            R.id.progress_lesson_amber,
            R.id.progress_lesson_white,
            R.id.progress_lesson_black,
            R.id.progress_break_dark,
            R.id.progress_break_light
        )

        fun updateAllWidgets(context: Context) {
            try {
                val manager = AppWidgetManager.getInstance(context)
                val component = ComponentName(context, LessonWidgetProvider::class.java)
                val ids = manager.getAppWidgetIds(component)

                val now = LocalDateTime.now()
                val settings = ScheduleRepository.getSettings(context)
                val state = ScheduleRepository.getCurrentState(context, now, settings.subgroup)
                val activeHw = if (settings.highlightHomework) {
                    HomeworkRepository.getActiveBySubject(context)
                } else {
                    emptyMap()
                }

                runCatching { NotificationHelper.sync(context, now, state, settings) }
                    .onFailure { Log.e(TAG, "NotificationHelper.sync error", it) }

                for (id in ids) {
                    updateAppWidget(context, manager, id, now, settings, state, activeHw)
                }
                MiniTimerWidgetProvider.updateOnly(context, now, settings, state)
            } catch (t: Throwable) {
                Log.e(TAG, "updateAllWidgets error", t)
            }
        }

        private fun updateAppWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int,
            nowArg: LocalDateTime? = null,
            settingsArg: WidgetSettings? = null,
            stateArg: ScheduleState? = null,
            activeHwArg: Map<String, List<HomeworkItem>>? = null
        ) {
            try {
                val now = nowArg ?: LocalDateTime.now()
                val settings = settingsArg ?: ScheduleRepository.getSettings(context)
                val state = stateArg ?: ScheduleRepository.getCurrentState(context, now, settings.subgroup)
                val activeHw = activeHwArg ?: if (settings.highlightHomework) {
                    HomeworkRepository.getActiveBySubject(context)
                } else {
                    emptyMap()
                }

                val views = RemoteViews(context.packageName, R.layout.widget_lesson)
                val theme = settings.theme

                views.setImageViewResource(R.id.bg_image, theme.cardBgRes)
                views.setInt(R.id.bg_image, "setImageAlpha", settings.bgAlpha)

                val refreshPendingIntent = getRefreshButtonPendingIntent(context)
                val openAppPendingIntent = getOpenAppPendingIntent(context)
                views.setOnClickPendingIntent(R.id.widget_root, openAppPendingIntent)
                views.setOnClickPendingIntent(R.id.btn_refresh, refreshPendingIntent)
                views.setOnClickPendingIntent(R.id.btn_refresh_finished, refreshPendingIntent)

                views.setInt(R.id.btn_refresh, "setColorFilter", theme.secondaryColor())
                views.setInt(R.id.btn_refresh_finished, "setColorFilter", theme.secondaryColor())
                views.setTextViewTextSize(
                    R.id.chronometer,
                    TypedValue.COMPLEX_UNIT_SP,
                    if (settings.largeTimer) 30f else 25f
                )

                when (state) {
                    is ScheduleState.BeforeLessons -> bindBeforeLessons(views, now, state, settings, activeHw)
                    is ScheduleState.InLesson -> bindInLesson(views, now, state, settings, activeHw)
                    is ScheduleState.OnBreak -> bindOnBreak(views, now, state, settings, activeHw)
                    is ScheduleState.Finished -> bindFinished(views, state, theme, activeHw, settings.highlightHomework)
                }

                appWidgetManager.updateAppWidget(appWidgetId, views)
            } catch (t: Throwable) {
                Log.e(TAG, "updateAppWidget failed for id=$appWidgetId", t)
                runCatching {
                    val errViews = RemoteViews(context.packageName, R.layout.widget_lesson)
                    errViews.setViewVisibility(R.id.layout_active, View.VISIBLE)
                    errViews.setViewVisibility(R.id.layout_finished, View.GONE)
                    errViews.setViewVisibility(R.id.tv_room_badge, View.GONE)
                    errViews.setViewVisibility(R.id.layout_progress_row, View.GONE)
                    errViews.setViewVisibility(R.id.tv_lesson_note, View.GONE)
                    errViews.setTextViewText(R.id.tv_status_pill, "ОШИБКА")
                    errViews.setTextViewText(
                        R.id.tv_subject,
                        "${t.javaClass.simpleName}: ${t.message ?: "без текста"}"
                    )
                    val where = t.stackTrace.firstOrNull { it.className.startsWith(context.packageName) }
                    errViews.setTextViewText(
                        R.id.tv_time_teacher,
                        where?.let { "${it.fileName}:${it.lineNumber}" } ?: "см. Logcat"
                    )
                    errViews.setTextViewText(R.id.tv_timer_label, "")
                    errViews.setTextViewText(R.id.tv_next_lesson, "Нажми, чтобы открыть приложение")
                    errViews.setOnClickPendingIntent(R.id.widget_root, getOpenAppPendingIntent(context))
                    appWidgetManager.updateAppWidget(appWidgetId, errViews)
                }
            }
        }

        private fun applyCommonActiveTheme(views: RemoteViews, settings: WidgetSettings, isBreak: Boolean) {
            val theme = settings.theme
            views.setViewVisibility(R.id.layout_active, View.VISIBLE)
            views.setViewVisibility(R.id.layout_finished, View.GONE)

            if (isBreak) {
                views.setInt(R.id.tv_status_pill, "setBackgroundResource", theme.breakPillBgRes)
                views.setTextColor(R.id.tv_status_pill, theme.breakPillTextColor())
                views.setTextColor(
                    R.id.tv_timer_label,
                    Color.parseColor(if (theme.isLight) "#D97706" else "#FCD34D")
                )
            } else {
                views.setInt(R.id.tv_status_pill, "setBackgroundResource", theme.pillBgRes)
                views.setTextColor(R.id.tv_status_pill, theme.pillTextColor())
                views.setTextColor(R.id.tv_timer_label, theme.accentColor())
            }

            views.setInt(R.id.tv_room_badge, "setBackgroundResource", theme.roomPillBgRes)
            views.setTextColor(R.id.tv_room_badge, theme.roomTextColor())

            views.setTextColor(R.id.tv_subject, theme.primaryColor())
            views.setTextColor(R.id.tv_time_teacher, theme.secondaryColor())
            views.setTextColor(R.id.chronometer, theme.primaryColor())
            views.setTextColor(R.id.tv_progress_text, theme.secondaryColor())
            views.setTextColor(R.id.tv_lesson_note, theme.accentColor())
            views.setTextColor(R.id.tv_next_lesson, theme.footerColor())

            views.setViewVisibility(
                R.id.layout_progress_row,
                if (settings.showProgress) View.VISIBLE else View.GONE
            )
        }

        private fun bindRoomBadge(views: RemoteViews, lesson: Lesson) {
            if (lesson.room.isBlank()) {
                views.setViewVisibility(R.id.tv_room_badge, View.GONE)
            } else {
                views.setViewVisibility(R.id.tv_room_badge, View.VISIBLE)
                views.setTextViewText(R.id.tv_room_badge, lesson.formattedRoom())
            }
        }

        private fun appendSpanBadge(
            sb: SpannableStringBuilder,
            label: String,
            bgColor: Int,
            fgColor: Int
        ) {
            val start = sb.length
            sb.append(label)
            sb.setSpan(BackgroundColorSpan(bgColor), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            sb.setSpan(ForegroundColorSpan(fgColor), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            sb.setSpan(StyleSpan(Typeface.BOLD), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }

        private fun bindNoteAndHomework(
            views: RemoteViews,
            lesson: Lesson,
            theme: WidgetTheme,
            activeHw: Map<String, List<HomeworkItem>>,
            highlightHw: Boolean,
            prefix: String = "",
            targetDate: LocalDate = LocalDate.now()
        ) {
            val hwList = if (highlightHw) {
                SubjectMatcher.findForLesson(activeHw, lesson.subject, targetDate)
            } else {
                emptyList()
            }

            val manualHw = hwList.filter { !DnevnikRepository.isFromDnevnik(it) }
            val dnevnikHw = hwList.filter { DnevnikRepository.isFromDnevnik(it) }

            if (lesson.note.isBlank() && hwList.isEmpty()) {
                views.setViewVisibility(R.id.tv_lesson_note, View.GONE)
                return
            }

            val sb = SpannableStringBuilder()
            if (lesson.note.isNotBlank()) {
                sb.append("Заметка$prefix: ${lesson.note}")
            }

            val manualBg = Color.parseColor(if (theme.isLight) "#EDE9FE" else "#4C1D95")
            val manualFg = Color.parseColor(if (theme.isLight) "#5B21B6" else "#F5F3FF")
            val dnevnikBg = Color.parseColor(if (theme.isLight) "#DBEAFE" else "#0369A1")
            val dnevnikFg = Color.parseColor(if (theme.isLight) "#1D4ED8" else "#E0F2FE")

            if (manualHw.isNotEmpty()) {
                if (sb.isNotEmpty()) sb.append(" • ")
                appendSpanBadge(sb, " МОЁ ДЗ$prefix ", manualBg, manualFg)
                val first = manualHw.first()
                val summary = when {
                    first.task.isNotBlank() -> first.task
                    first.files.isNotEmpty() -> "файл (${first.files.size})"
                    first.photoPaths.isNotEmpty() -> "фото (${first.photoPaths.size})"
                    else -> "задано"
                }
                val extra = if (manualHw.size > 1) " (+${manualHw.size - 1})" else ""
                sb.append(" $summary$extra")
            }

            if (dnevnikHw.isNotEmpty()) {
                if (sb.isNotEmpty()) sb.append(" • ")
                appendSpanBadge(sb, " ДНЕВНИК$prefix ", dnevnikBg, dnevnikFg)
                val first = dnevnikHw.first()
                val summary = first.task.ifBlank { "задано" }
                val extra = if (dnevnikHw.size > 1) " (+${dnevnikHw.size - 1})" else ""
                sb.append(" $summary$extra")
            }

            views.setViewVisibility(R.id.tv_lesson_note, View.VISIBLE)
            views.setTextViewText(R.id.tv_lesson_note, sb)
        }

        private fun formatNextLine(
            next: Lesson?,
            fallback: String,
            theme: WidgetTheme,
            activeHw: Map<String, List<HomeworkItem>>,
            highlightHw: Boolean,
            targetDate: LocalDate = LocalDate.now()
        ): CharSequence {
            if (next == null) return fallback
            val room = if (next.room.isBlank()) "" else " (${next.formattedRoom()})"
            val baseText = "Далее: ${next.number}. ${next.subject} в ${next.startFormatted}$room"
            if (!highlightHw) return baseText

            val hwList = SubjectMatcher.findForLesson(activeHw, next.subject, targetDate)
            if (hwList.isEmpty()) return baseText

            val hasManual = hwList.any { !DnevnikRepository.isFromDnevnik(it) }
            val hasDnevnik = hwList.any { DnevnikRepository.isFromDnevnik(it) }

            val sb = SpannableStringBuilder(baseText)
            if (hasManual) {
                sb.append(" ")
                val bg = Color.parseColor(if (theme.isLight) "#EDE9FE" else "#4C1D95")
                val fg = Color.parseColor(if (theme.isLight) "#5B21B6" else "#F5F3FF")
                appendSpanBadge(sb, "ДЗ", bg, fg)
            }
            if (hasDnevnik) {
                sb.append(" ")
                val bg = Color.parseColor(if (theme.isLight) "#DBEAFE" else "#0369A1")
                val fg = Color.parseColor(if (theme.isLight) "#1D4ED8" else "#E0F2FE")
                appendSpanBadge(sb, "ДН", bg, fg)
            }
            return sb
        }

        private fun showProgress(views: RemoteViews, activeId: Int, progress: Int) {
            for (id in allProgressIds) {
                views.setViewVisibility(id, if (id == activeId) View.VISIBLE else View.GONE)
            }
            views.setProgressBar(activeId, 100, progress, false)
        }

        private fun buildSubtitle(lesson: Lesson, showTeacher: Boolean): String {
            val timePart = "Начало в ${lesson.startFormatted} • до ${lesson.endFormatted}"
            return if (showTeacher && lesson.teacher.isNotBlank()) {
                "$timePart • ${lesson.teacher}"
            } else {
                timePart
            }
        }

        private fun bindBeforeLessons(
            views: RemoteViews,
            now: LocalDateTime,
            state: ScheduleState.BeforeLessons,
            settings: WidgetSettings,
            activeHw: Map<String, List<HomeworkItem>>
        ) {
            val today = now.toLocalDate()
            val first = state.firstLesson
            applyCommonActiveTheme(views, settings, isBreak = false)

            views.setTextViewText(R.id.tv_status_pill, "ДО ${first.number}-ГО УРОКА")
            bindRoomBadge(views, first)
            views.setTextViewText(R.id.tv_subject, first.subject)
            views.setTextViewText(R.id.tv_time_teacher, buildSubtitle(first, settings.showTeacher))
            bindNoteAndHomework(views, first, settings.theme, activeHw, settings.highlightHomework, targetDate = today)

            setCountdown(views, now, first.start)
            views.setTextViewText(R.id.tv_timer_label, "до начала")

            val minutesLeft = Duration.between(now.toLocalTime(), first.start).toMinutes().coerceAtLeast(0)
            val progress = if (minutesLeft <= 60) (((60 - minutesLeft) * 100) / 60).toInt() else 0
            showProgress(views, settings.theme.progressLessonViewId, progress)
            views.setTextViewText(R.id.tv_progress_text, "в ${first.startFormatted}")

            views.setTextViewText(
                R.id.tv_next_lesson,
                formatNextLine(state.secondLesson, "Первый урок сегодня", settings.theme, activeHw, settings.highlightHomework, today)
            )
        }

        private fun bindInLesson(
            views: RemoteViews,
            now: LocalDateTime,
            state: ScheduleState.InLesson,
            settings: WidgetSettings,
            activeHw: Map<String, List<HomeworkItem>>
        ) {
            val today = now.toLocalDate()
            val lesson = state.current
            applyCommonActiveTheme(views, settings, isBreak = false)

            views.setTextViewText(R.id.tv_status_pill, "${lesson.number} УРОК • ИДЁТ")
            bindRoomBadge(views, lesson)
            views.setTextViewText(R.id.tv_subject, lesson.subject)
            views.setTextViewText(R.id.tv_time_teacher, buildSubtitle(lesson, settings.showTeacher))
            bindNoteAndHomework(views, lesson, settings.theme, activeHw, settings.highlightHomework, targetDate = today)

            setCountdown(views, now, lesson.end)
            views.setTextViewText(R.id.tv_timer_label, "до конца урока")

            val totalSec = Duration.between(lesson.start, lesson.end).seconds.coerceAtLeast(1)
            val elapsedSec = Duration.between(lesson.start, now.toLocalTime()).seconds.coerceIn(0, totalSec)
            val progress = ((elapsedSec * 100) / totalSec).toInt()
            showProgress(views, settings.theme.progressLessonViewId, progress)
            views.setTextViewText(R.id.tv_progress_text, "${elapsedSec / 60} / ${totalSec / 60} мин")

            views.setTextViewText(
                R.id.tv_next_lesson,
                formatNextLine(state.next, "Последний урок сегодня", settings.theme, activeHw, settings.highlightHomework, today)
            )
        }

        private fun bindOnBreak(
            views: RemoteViews,
            now: LocalDateTime,
            state: ScheduleState.OnBreak,
            settings: WidgetSettings,
            activeHw: Map<String, List<HomeworkItem>>
        ) {
            val today = now.toLocalDate()
            val next = state.next
            applyCommonActiveTheme(views, settings, isBreak = true)

            views.setTextViewText(R.id.tv_status_pill, "ПЕРЕМЕНА")
            bindRoomBadge(views, next)
            views.setTextViewText(R.id.tv_subject, "Следующий: ${next.subject}")
            views.setTextViewText(R.id.tv_time_teacher, buildSubtitle(next, settings.showTeacher))
            bindNoteAndHomework(views, next, settings.theme, activeHw, settings.highlightHomework, " (след.)", today)

            setCountdown(views, now, next.start)
            views.setTextViewText(R.id.tv_timer_label, "до звонка")

            val totalSec = Duration.between(state.previous.end, next.start).seconds.coerceAtLeast(1)
            val elapsedSec = Duration.between(state.previous.end, now.toLocalTime()).seconds.coerceIn(0, totalSec)
            val progress = ((elapsedSec * 100) / totalSec).toInt()
            val breakBarId = if (settings.theme.isLight) R.id.progress_break_light else R.id.progress_break_dark
            showProgress(views, breakBarId, progress)
            views.setTextViewText(R.id.tv_progress_text, "${elapsedSec / 60} / ${totalSec / 60} мин")

            val room = if (next.room.isBlank()) "" else " • ${next.formattedRoom()}"
            views.setTextViewText(R.id.tv_next_lesson, "Готовься к ${next.number}-му уроку$room")
        }

        private fun bindFinished(
            views: RemoteViews,
            state: ScheduleState.Finished,
            theme: WidgetTheme,
            activeHw: Map<String, List<HomeworkItem>>,
            highlightHw: Boolean
        ) {
            views.setViewVisibility(R.id.layout_active, View.GONE)
            views.setViewVisibility(R.id.layout_finished, View.VISIBLE)

            views.setInt(R.id.tv_finished_pill, "setBackgroundResource", theme.pillBgRes)
            views.setTextColor(R.id.tv_finished_pill, theme.pillTextColor())
            views.setTextViewText(
                R.id.tv_finished_pill,
                if (state.isWeekend) "ВЫХОДНОЙ" else "УРОКИ ОКОНЧЕНЫ"
            )

            views.setTextColor(R.id.tv_tomorrow_title, theme.primaryColor())
            views.setTextViewText(R.id.tv_tomorrow_title, state.nextDayName)
            views.setTextColor(R.id.tv_tomorrow_subtitle, theme.secondaryColor())

            val dividerColor = if (theme.isLight) {
                Color.parseColor("#CBD5E1")
            } else {
                Color.parseColor("#2A3A57")
            }
            views.setInt(R.id.v_finished_divider, "setBackgroundColor", dividerColor)

            val lessons = state.nextDayLessons
            val targetDate = state.nextDayDate

            if (lessons.isEmpty()) {
                views.setViewVisibility(R.id.tv_finished_meta_badge, View.GONE)
                views.setViewVisibility(R.id.tv_tomorrow_hw_pill, View.GONE)
                views.setViewVisibility(R.id.tv_tomorrow_right, View.GONE)
                views.setViewVisibility(R.id.tv_finished_footer, View.GONE)
                views.setTextViewText(R.id.tv_tomorrow_subtitle, "Уроков нет — можно отдыхать")
                views.setTextViewText(R.id.tv_tomorrow_left, "")
                return
            }

            val first = lessons.first()
            val last = lessons.last()

            views.setViewVisibility(R.id.tv_finished_meta_badge, View.VISIBLE)
            views.setInt(R.id.tv_finished_meta_badge, "setBackgroundResource", theme.roomPillBgRes)
            views.setTextColor(R.id.tv_finished_meta_badge, theme.roomTextColor())
            views.setTextViewText(
                R.id.tv_finished_meta_badge,
                "${lessons.size} ур • ${first.startFormatted}–${last.endFormatted}"
            )

            views.setTextViewText(
                R.id.tv_tomorrow_subtitle,
                buildString {
                    append("Начало в ${first.startFormatted}")
                    if (first.number > 1) append(" (${first.number} ур.)")
                    if (first.room.isNotBlank()) append(" • ${first.formattedRoom()}")
                }
            )

            val subjectsWithHw = if (highlightHw) {
                lessons.mapNotNull { l ->
                    val list = SubjectMatcher.findForLesson(activeHw, l.subject, targetDate)
                    if (list.isNotEmpty()) shortSubjectForWidget(l.subject) else null
                }.distinct()
            } else emptyList()

            val totalHwCount = if (highlightHw) {
                lessons.flatMap { SubjectMatcher.findForLesson(activeHw, it.subject, targetDate) }
                    .distinctBy { it.id }
                    .size
            } else 0

            if (highlightHw) {
                views.setViewVisibility(R.id.tv_tomorrow_hw_pill, View.VISIBLE)
                if (totalHwCount > 0) {
                    views.setInt(R.id.tv_tomorrow_hw_pill, "setBackgroundResource", theme.breakPillBgRes)
                    views.setTextColor(R.id.tv_tomorrow_hw_pill, theme.breakPillTextColor())
                    views.setTextViewText(R.id.tv_tomorrow_hw_pill, "ДЗ: $totalHwCount")
                } else {
                    views.setInt(R.id.tv_tomorrow_hw_pill, "setBackgroundResource", theme.roomPillBgRes)
                    views.setTextColor(R.id.tv_tomorrow_hw_pill, theme.accentColor())
                    views.setTextViewText(R.id.tv_tomorrow_hw_pill, "✓ ДЗ нет")
                }
            } else {
                views.setViewVisibility(R.id.tv_tomorrow_hw_pill, View.GONE)
            }

            val splitIndex = (lessons.size + 1) / 2
            val leftLessons = lessons.take(splitIndex)
            val rightLessons = lessons.drop(splitIndex)

            views.setTextColor(R.id.tv_tomorrow_left, theme.primaryColor())
            views.setTextColor(R.id.tv_tomorrow_right, theme.primaryColor())
            views.setTextViewText(
                R.id.tv_tomorrow_left,
                formatScheduleColumn(leftLessons, theme, activeHw, highlightHw, targetDate)
            )
            if (rightLessons.isEmpty()) {
                views.setViewVisibility(R.id.tv_tomorrow_right, View.GONE)
            } else {
                views.setViewVisibility(R.id.tv_tomorrow_right, View.VISIBLE)
                views.setTextViewText(
                    R.id.tv_tomorrow_right,
                    formatScheduleColumn(rightLessons, theme, activeHw, highlightHw, targetDate)
                )
            }

            val notedLessons = lessons.filter { it.note.isNotBlank() }
            val footerParts = mutableListOf<String>()
            if (notedLessons.isNotEmpty()) {
                footerParts.add("★ " + notedLessons.joinToString(", ") {
                    "${shortSubjectForWidget(it.subject)}: ${it.note}"
                })
            }
            if (subjectsWithHw.isNotEmpty()) {
                footerParts.add("ДЗ: ${subjectsWithHw.joinToString(", ")}")
            }

            if (footerParts.isNotEmpty()) {
                views.setViewVisibility(R.id.tv_finished_footer, View.VISIBLE)
                views.setTextColor(R.id.tv_finished_footer, theme.footerColor())
                views.setTextViewText(R.id.tv_finished_footer, footerParts.joinToString(" • "))
            } else {
                views.setViewVisibility(R.id.tv_finished_footer, View.GONE)
            }
        }

        private fun shortSubjectForWidget(raw: String): String {
            val s = raw.trim()
            val low = s.lowercase()
            return when {
                low.contains("разговор") -> "Разговоры"
                low.contains("горизонт") -> "Мои горизонты"
                low.contains("вероят") -> "Вероятность"
                low.contains("физкульт") || low.contains("физическ") -> "Физкультура"
                low.contains("общество") -> "Обществозн."
                low.contains("англий") || low.contains("иностр") -> "Английский"
                low.contains("русский") -> "Русский"
                low.contains("информ") -> "Информатика"
                low.contains("литерат") -> "Литература"
                low.contains("алг") -> "Алгебра"
                low.contains("геом") -> "Геометрия"
                low.contains("проект") -> "Инд. проект"
                s.length > 14 -> s.take(12).trimEnd() + "."
                else -> s
            }
        }

        private fun formatScheduleColumn(
            lessons: List<Lesson>,
            theme: WidgetTheme,
            activeHw: Map<String, List<HomeworkItem>>,
            highlightHw: Boolean,
            targetDate: LocalDate
        ): CharSequence {
            val sb = SpannableStringBuilder()
            val manualHighlightColor = Color.parseColor(if (theme.isLight) "#7C3AED" else "#C4B5FD")
            val dnevnikHighlightColor = Color.parseColor(if (theme.isLight) "#0284C7" else "#7DD3FC")

            val manualBg = Color.parseColor(if (theme.isLight) "#EDE9FE" else "#4C1D95")
            val manualFg = Color.parseColor(if (theme.isLight) "#5B21B6" else "#F5F3FF")
            val dnevnikBg = Color.parseColor(if (theme.isLight) "#DBEAFE" else "#0369A1")
            val dnevnikFg = Color.parseColor(if (theme.isLight) "#1D4ED8" else "#E0F2FE")

            lessons.forEachIndexed { index, lesson ->
                if (index > 0) sb.append("\n")

                val hwList = if (highlightHw) {
                    SubjectMatcher.findForLesson(activeHw, lesson.subject, targetDate)
                } else {
                    emptyList()
                }
                val hasManual = hwList.any { !DnevnikRepository.isFromDnevnik(it) }
                val hasDnevnik = hwList.any { DnevnikRepository.isFromDnevnik(it) }

                val numStart = sb.length
                sb.append("${lesson.number}. ")
                sb.setSpan(ForegroundColorSpan(theme.accentColor()), numStart, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                sb.setSpan(StyleSpan(Typeface.BOLD), numStart, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)

                val subjStart = sb.length
                sb.append(shortSubjectForWidget(lesson.subject))
                sb.setSpan(StyleSpan(Typeface.BOLD), subjStart, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                if (hasManual) {
                    sb.setSpan(ForegroundColorSpan(manualHighlightColor), subjStart, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                } else if (hasDnevnik) {
                    sb.setSpan(ForegroundColorSpan(dnevnikHighlightColor), subjStart, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }

                if (lesson.room.isNotBlank()) {
                    val roomStart = sb.length
                    sb.append(" ${lesson.shortRoom()}")
                    sb.setSpan(ForegroundColorSpan(theme.secondaryColor()), roomStart, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }

                if (hasManual) {
                    sb.append(" ")
                    appendSpanBadge(sb, "ДЗ", manualBg, manualFg)
                }
                if (hasDnevnik) {
                    sb.append(" ")
                    appendSpanBadge(sb, "ДН", dnevnikBg, dnevnikFg)
                }

                if (lesson.note.isNotBlank()) {
                    val markStart = sb.length
                    sb.append(" ★")
                    sb.setSpan(ForegroundColorSpan(Color.parseColor("#FBBF24")), markStart, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            }
            return sb
        }

        private fun setCountdown(views: RemoteViews, now: LocalDateTime, targetTime: LocalTime) {
            val zone = ZoneId.systemDefault()
            val remainingMillis = Duration.between(
                now.atZone(zone),
                now.toLocalDate().atTime(targetTime).atZone(zone)
            ).toMillis()
            val safeRemaining = remainingMillis.coerceAtLeast(0L)
            val shouldTick = remainingMillis > 0L
            val base = SystemClock.elapsedRealtime() + safeRemaining
            views.setChronometerCountDown(R.id.chronometer, true)
            views.setChronometer(R.id.chronometer, base, null, shouldTick)
            if (!shouldTick) {
                views.setTextViewText(R.id.chronometer, "00:00")
            }
        }

        private fun scheduleAlarmSafe(
            alarmManager: AlarmManager,
            type: Int,
            triggerMillis: Long,
            pendingIntent: PendingIntent,
            canExact: Boolean,
            allowWhileIdle: Boolean
        ) {
            runCatching {
                when {
                    canExact && allowWhileIdle ->
                        alarmManager.setExactAndAllowWhileIdle(type, triggerMillis, pendingIntent)
                    canExact ->
                        alarmManager.setExact(type, triggerMillis, pendingIntent)
                    allowWhileIdle ->
                        alarmManager.setAndAllowWhileIdle(type, triggerMillis, pendingIntent)
                    else ->
                        alarmManager.set(type, triggerMillis, pendingIntent)
                }
            }.onFailure {
                Log.e(TAG, "scheduleAlarmSafe failed (type=$type, exact=$canExact)", it)
            }
        }

        fun scheduleNextUpdate(context: Context) {
            runCatching {
                val now = LocalDateTime.now()
                val zone = ZoneId.systemDefault()
                val settings = ScheduleRepository.getSettings(context)
                val state = ScheduleRepository.getCurrentState(context, now, settings.subgroup)
                val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
                val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
                val screenOn = pm?.isInteractive ?: true

                val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    alarmManager.canScheduleExactAlarms()
                } else true

                val tickPi = getBroadcastPendingIntent(context, ACTION_UPDATE_WIDGET, REQ_CODE_TICK)
                val boundaryPi = getBroadcastPendingIntent(context, ACTION_BELL_TRANSITION, REQ_CODE_BOUNDARY)
                val vibratePi = getBroadcastPendingIntent(context, ACTION_PRE_BELL_VIBRATE, REQ_CODE_VIBRATE)
                val watchdogPi = getBroadcastPendingIntent(context, ACTION_WATCHDOG_UPDATE, REQ_CODE_WATCHDOG)

                val leadMin = settings.vibrateMinutes.toLong()
                val nextMin = now.plusMinutes(1).withSecond(0).withNano(0)

                val boundaryTime: LocalDateTime
                val vibrateTime: LocalDateTime?
                val needMinuteTick: Boolean

                when (state) {
                    is ScheduleState.InLesson -> {
                        val end = now.toLocalDate().atTime(state.current.end)
                        boundaryTime = end.plusSeconds(1)
                        vibrateTime = if (settings.vibrateBeforeBell) end.minusMinutes(leadMin).takeIf { it.isAfter(now) } else null
                        needMinuteTick = screenOn
                    }
                    is ScheduleState.OnBreak -> {
                        val start = now.toLocalDate().atTime(state.next.start)
                        boundaryTime = start.plusSeconds(1)
                        vibrateTime = if (settings.vibrateBeforeBell) start.minusMinutes(leadMin).takeIf { it.isAfter(now) } else null
                        needMinuteTick = screenOn
                    }
                    is ScheduleState.BeforeLessons -> {
                        val start = now.toLocalDate().atTime(state.firstLesson.start)
                        val minutesUntil = Duration.between(now, start).toMinutes()
                        if (minutesUntil <= 65) {
                            boundaryTime = start.plusSeconds(1)
                            vibrateTime = if (settings.vibrateBeforeBell) start.minusMinutes(leadMin).takeIf { it.isAfter(now) } else null
                            needMinuteTick = screenOn
                        } else {
                            boundaryTime = start.minusMinutes(60)
                            vibrateTime = null
                            needMinuteTick = false
                        }
                    }
                    is ScheduleState.Finished -> {
                        boundaryTime = now.toLocalDate().plusDays(1).atTime(0, 1)
                        vibrateTime = null
                        needMinuteTick = false
                    }
                }

                // 1. Отдельный будильник строго на смену урока/перемены (RTC_WAKEUP, переживает Doze)
                val safeBoundary = if (boundaryTime.isAfter(now)) boundaryTime else now.plusSeconds(5)
                scheduleAlarmSafe(
                    alarmManager = alarmManager,
                    type = AlarmManager.RTC_WAKEUP,
                    triggerMillis = safeBoundary.atZone(zone).toInstant().toEpochMilli(),
                    pendingIntent = boundaryPi,
                    canExact = canExact,
                    allowWhileIdle = true
                )

                // 2. Вибрация перед звонком — отдельный редкий RTC_WAKEUP
                if (vibrateTime != null) {
                    scheduleAlarmSafe(
                        alarmManager = alarmManager,
                        type = AlarmManager.RTC_WAKEUP,
                        triggerMillis = vibrateTime.atZone(zone).toInstant().toEpochMilli(),
                        pendingIntent = vibratePi,
                        canExact = canExact,
                        allowWhileIdle = true
                    )
                } else {
                    alarmManager.cancel(vibratePi)
                }

                // 3. Ежеминутное обновление прогресс-бара — только при включённом экране и через RTC
                if (needMinuteTick && nextMin.isBefore(safeBoundary)) {
                    scheduleAlarmSafe(
                        alarmManager = alarmManager,
                        type = AlarmManager.RTC,
                        triggerMillis = nextMin.atZone(zone).toInstant().toEpochMilli(),
                        pendingIntent = tickPi,
                        canExact = canExact,
                        allowWhileIdle = false
                    )
                } else {
                    alarmManager.cancel(tickPi)
                }

                // 4. Страховочный watchdog раз в 15 минут (самовосстановление после заморозки системой)
                val intervalMs = 15L * 60_000L
                runCatching {
                    alarmManager.setInexactRepeating(
                        AlarmManager.RTC,
                        System.currentTimeMillis() + intervalMs,
                        intervalMs,
                        watchdogPi
                    )
                }
            }.onFailure {
                Log.e(TAG, "scheduleNextUpdate error", it)
            }

            runCatching { NotificationHelper.scheduleEveningHomeworkReminder(context) }
        }

        private fun cancelScheduledUpdate(context: Context) {
            runCatching {
                val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
                alarmManager.cancel(getBroadcastPendingIntent(context, ACTION_UPDATE_WIDGET, REQ_CODE_TICK))
                alarmManager.cancel(getBroadcastPendingIntent(context, ACTION_BELL_TRANSITION, REQ_CODE_BOUNDARY))
                alarmManager.cancel(getBroadcastPendingIntent(context, ACTION_PRE_BELL_VIBRATE, REQ_CODE_VIBRATE))
                alarmManager.cancel(getBroadcastPendingIntent(context, ACTION_WATCHDOG_UPDATE, REQ_CODE_WATCHDOG))
            }.onFailure {
                Log.e(TAG, "cancelScheduledUpdate error", it)
            }
        }

        private fun getBroadcastPendingIntent(
            context: Context,
            actionName: String,
            requestCode: Int
        ): PendingIntent {
            val intent = Intent(context, LessonWidgetProvider::class.java).apply {
                action = actionName
                addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            }
            return PendingIntent.getBroadcast(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        private fun getRefreshButtonPendingIntent(context: Context): PendingIntent =
            getBroadcastPendingIntent(context, ACTION_UPDATE_WIDGET, REQ_CODE_REFRESH_BTN)

        private fun getOpenAppPendingIntent(context: Context): PendingIntent {
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            return PendingIntent.getActivity(
                context,
                REQ_CODE_OPEN_APP,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }
}