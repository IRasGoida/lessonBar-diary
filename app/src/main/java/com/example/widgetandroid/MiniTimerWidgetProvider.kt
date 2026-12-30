package com.example.widgetandroid

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

class MiniTimerWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val now = LocalDateTime.now()
        val settings = ScheduleRepository.getSettings(context)
        val state = ScheduleRepository.getCurrentState(context, now, settings.subgroup)
        for (appWidgetId in appWidgetIds) {
            updateAppWidget(context, appWidgetManager, appWidgetId, now, settings, state)
        }
        LessonWidgetProvider.scheduleNextUpdate(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_UPDATE_MINI_WIDGET) {
            updateAllWidgets(context)
            LessonWidgetProvider.scheduleNextUpdate(context)
        }
    }

    companion object {
        const val ACTION_UPDATE_MINI_WIDGET = "com.example.widgetandroid.ACTION_UPDATE_MINI_WIDGET"

        private val allMiniProgressIds = listOf(
            R.id.mini_progress_lesson_my_blue,
            R.id.mini_progress_lesson_red,
            R.id.mini_progress_lesson_blue,
            R.id.mini_progress_lesson_green,
            R.id.mini_progress_lesson_amber,
            R.id.mini_progress_lesson_white,
            R.id.mini_progress_lesson_black,
            R.id.mini_progress_break_dark,
            R.id.mini_progress_break_light
        )

        fun updateAllWidgets(context: Context) {
            val now = LocalDateTime.now()
            val settings = ScheduleRepository.getSettings(context)
            val state = ScheduleRepository.getCurrentState(context, now, settings.subgroup)
            NotificationHelper.sync(context, now, state, settings)
            updateOnly(context, now, settings, state)
        }

        fun updateOnly(
            context: Context,
            now: LocalDateTime,
            settings: WidgetSettings,
            state: ScheduleState
        ) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, MiniTimerWidgetProvider::class.java))
            if (ids.isEmpty()) return
            for (id in ids) {
                updateAppWidget(context, manager, id, now, settings, state)
            }
        }

        private fun miniProgressIdFor(lessonProgressId: Int): Int = when (lessonProgressId) {
            R.id.progress_lesson_red -> R.id.mini_progress_lesson_red
            R.id.progress_lesson_blue -> R.id.mini_progress_lesson_blue
            R.id.progress_lesson_green -> R.id.mini_progress_lesson_green
            R.id.progress_lesson_amber -> R.id.mini_progress_lesson_amber
            R.id.progress_lesson_white -> R.id.mini_progress_lesson_white
            R.id.progress_lesson_black -> R.id.mini_progress_lesson_black
            else -> R.id.mini_progress_lesson_my_blue
        }

        private fun showProgress(views: RemoteViews, activeId: Int, progress: Int) {
            for (id in allMiniProgressIds) {
                views.setViewVisibility(id, if (id == activeId) View.VISIBLE else View.GONE)
            }
            views.setProgressBar(activeId, 100, progress, false)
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
            views.setViewVisibility(R.id.mini_chronometer, View.VISIBLE)
            views.setViewVisibility(R.id.mini_finished_title, View.GONE)
            views.setChronometerCountDown(R.id.mini_chronometer, true)
            views.setChronometer(R.id.mini_chronometer, base, null, shouldTick)
            if (!shouldTick) {
                views.setTextViewText(R.id.mini_chronometer, "00:00")
            }
        }

        private fun shortSubject(raw: String): String {
            val s = raw.trim()
            val low = s.lowercase()
            return when {
                low.contains("разговор") -> "Разговоры"
                low.contains("горизонт") -> "Горизонты"
                low.contains("вероят") -> "Вероятн."
                low.contains("физкульт") || low.contains("физическ") -> "Физ-ра"
                low.contains("общество") -> "Обществ."
                low.contains("англий") || low.contains("иностр") -> "Англ."
                low.contains("информ") -> "Информ."
                low.contains("литерат") -> "Литер."
                low.contains("геометр") -> "Геометр."
                low.contains("биологи") -> "Биология"
                low.contains("истори") -> "История"
                s.length > 10 -> s.take(9).trimEnd() + "."
                else -> s
            }
        }

        private fun shortDayLabel(raw: String): String {
            val low = raw.lowercase()
            return when {
                low.contains("понед") -> "Пн"
                low.contains("втор") -> "Вт"
                low.contains("сред") -> "Ср"
                low.contains("четв") -> "Чт"
                low.contains("пятн") -> "Пт"
                low.contains("субб") -> "Сб"
                low.contains("воскр") -> "Вс"
                else -> "Завтра"
            }
        }

        private fun roomOrEmpty(lesson: Lesson): String =
            if (lesson.room.isBlank()) "" else "к.${lesson.shortRoom()}"

        private fun updateAppWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int,
            now: LocalDateTime,
            settings: WidgetSettings,
            state: ScheduleState
        ) {
            val views = RemoteViews(context.packageName, R.layout.widget_mini_timer)
            val theme = settings.theme

            views.setImageViewResource(R.id.mini_bg_image, theme.cardBgRes)
            views.setInt(R.id.mini_bg_image, "setImageAlpha", settings.bgAlpha)
            views.setInt(R.id.mini_btn_refresh, "setColorFilter", theme.secondaryColor())

            val openIntent = PendingIntent.getActivity(
                context,
                1012,
                Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val refreshIntent = PendingIntent.getBroadcast(
                context,
                1011,
                Intent(context, MiniTimerWidgetProvider::class.java).apply {
                    action = ACTION_UPDATE_MINI_WIDGET
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.mini_widget_root, openIntent)
            views.setOnClickPendingIntent(R.id.mini_btn_refresh, refreshIntent)

            views.setTextColor(R.id.mini_chronometer, theme.primaryColor())
            views.setTextColor(R.id.mini_finished_title, theme.primaryColor())
            views.setTextViewTextSize(
                R.id.mini_chronometer,
                TypedValue.COMPLEX_UNIT_SP,
                if (settings.largeTimer) 23f else 21f
            )

            when (state) {
                is ScheduleState.BeforeLessons -> {
                    val first = state.firstLesson
                    views.setInt(R.id.mini_status_pill, "setBackgroundResource", theme.pillBgRes)
                    views.setTextColor(R.id.mini_status_pill, theme.pillTextColor())
                    views.setTextViewText(R.id.mini_status_pill, "ДО ${first.number} УР • ${shortSubject(first.subject)}")
                    views.setTextColor(R.id.mini_timer_caption, theme.accentColor())
                    val rm = roomOrEmpty(first)
                    views.setTextViewText(
                        R.id.mini_timer_caption,
                        if (rm.isNotEmpty()) "$rm\nв ${first.startFormatted}" else "начало\nв ${first.startFormatted}"
                    )
                    setCountdown(views, now, first.start)

                    val minutesLeft = Duration.between(now.toLocalTime(), first.start).toMinutes().coerceAtLeast(0)
                    val progress = if (minutesLeft <= 60) (((60 - minutesLeft) * 100) / 60).toInt() else 0
                    views.setViewVisibility(R.id.mini_progress_container, if (settings.showProgress) View.VISIBLE else View.GONE)
                    showProgress(views, miniProgressIdFor(theme.progressLessonViewId), progress)
                }

                is ScheduleState.InLesson -> {
                    val cur = state.current
                    views.setInt(R.id.mini_status_pill, "setBackgroundResource", theme.pillBgRes)
                    views.setTextColor(R.id.mini_status_pill, theme.pillTextColor())
                    views.setTextViewText(R.id.mini_status_pill, "${cur.number} УР • ${shortSubject(cur.subject)}")
                    views.setTextColor(R.id.mini_timer_caption, theme.accentColor())
                    val rm = roomOrEmpty(cur)
                    views.setTextViewText(
                        R.id.mini_timer_caption,
                        if (rm.isNotEmpty()) "$rm\nдо ${cur.endFormatted}" else "до конца\nв ${cur.endFormatted}"
                    )
                    setCountdown(views, now, cur.end)

                    val totalSec = Duration.between(cur.start, cur.end).seconds.coerceAtLeast(1)
                    val elapsedSec = Duration.between(cur.start, now.toLocalTime()).seconds.coerceIn(0, totalSec)
                    val progress = ((elapsedSec * 100) / totalSec).toInt()
                    views.setViewVisibility(R.id.mini_progress_container, if (settings.showProgress) View.VISIBLE else View.GONE)
                    showProgress(views, miniProgressIdFor(theme.progressLessonViewId), progress)
                }

                is ScheduleState.OnBreak -> {
                    val next = state.next
                    views.setInt(R.id.mini_status_pill, "setBackgroundResource", theme.breakPillBgRes)
                    views.setTextColor(R.id.mini_status_pill, theme.breakPillTextColor())
                    views.setTextViewText(R.id.mini_status_pill, "ПЕРЕМЕНА → ${shortSubject(next.subject)}")
                    views.setTextColor(R.id.mini_timer_caption, theme.breakAccentColor())
                    val rm = roomOrEmpty(next)
                    views.setTextViewText(
                        R.id.mini_timer_caption,
                        if (rm.isNotEmpty()) "$rm\nв ${next.startFormatted}" else "звонок\nв ${next.startFormatted}"
                    )
                    setCountdown(views, now, next.start)

                    val totalSec = Duration.between(state.previous.end, next.start).seconds.coerceAtLeast(1)
                    val elapsedSec = Duration.between(state.previous.end, now.toLocalTime()).seconds.coerceIn(0, totalSec)
                    val progress = ((elapsedSec * 100) / totalSec).toInt()
                    val breakBarId = if (theme.isLight) R.id.mini_progress_break_light else R.id.mini_progress_break_dark
                    views.setViewVisibility(R.id.mini_progress_container, if (settings.showProgress) View.VISIBLE else View.GONE)
                    showProgress(views, breakBarId, progress)
                }

                is ScheduleState.Finished -> {
                    val nextFirst = state.nextDayLessons.firstOrNull()
                    views.setInt(R.id.mini_status_pill, "setBackgroundResource", theme.pillBgRes)
                    views.setTextColor(R.id.mini_status_pill, theme.pillTextColor())
                    views.setTextViewText(R.id.mini_status_pill, if (state.isWeekend) "ВЫХОДНОЙ" else "УРОКИ ВСЁ")
                    views.setChronometer(R.id.mini_chronometer, SystemClock.elapsedRealtime(), null, false)
                    views.setViewVisibility(R.id.mini_chronometer, View.GONE)
                    views.setViewVisibility(R.id.mini_finished_title, View.VISIBLE)
                    if (nextFirst != null) {
                        val day = shortDayLabel(state.nextDayName)
                        val rm = roomOrEmpty(nextFirst)
                        views.setTextViewText(R.id.mini_finished_title, "К ${nextFirst.startFormatted}")
                        views.setTextColor(R.id.mini_timer_caption, theme.secondaryColor())
                        views.setTextViewText(
                            R.id.mini_timer_caption,
                            "$day • ${state.nextDayLessons.size} ур" + if (rm.isNotEmpty()) "\n$rm" else ""
                        )
                    } else {
                        views.setTextViewText(R.id.mini_finished_title, "Отдых")
                        views.setTextColor(R.id.mini_timer_caption, theme.secondaryColor())
                        views.setTextViewText(R.id.mini_timer_caption, "уроков нет")
                    }
                    views.setViewVisibility(R.id.mini_progress_container, View.GONE)
                }
            }

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}