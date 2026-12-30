package com.example.widgetandroid

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale

object NotificationHelper {

    const val ACTION_EVENING_HW_REMINDER = "com.example.widgetandroid.ACTION_EVENING_HW_REMINDER"

    private const val CHANNEL_ID = "lesson_live_timer"
    private const val CHANNEL_EVENING_HW = "evening_homework_reminder"
    private const val CHANNEL_DNEVNIK = "dnevnik_updates"

    private const val NOTIF_ID = 7001
    private const val NOTIF_ID_EVENING_HW = 7002
    private const val NOTIF_ID_REAUTH = 7010
    private const val NOTIF_ID_NEW_MARKS = 7011
    private const val NOTIF_ID_NEW_HW = 7012
    private const val NOTIF_ID_CORRECTED_MARKS = 7013

    private const val REQ_CODE_EVENING_ALARM = 1003

    private const val PREFS_NAME = "notif_vibrate_prefs"
    private const val KEY_LAST_VIBRATED = "last_vibrated_event"

    private const val PREFS_EVENING = "evening_hw_reminder_prefs"
    private const val KEY_EVENING_ENABLED = "evening_enabled"
    private const val KEY_EVENING_HOUR = "evening_hour"
    private const val KEY_EVENING_MINUTE = "evening_minute"
    private const val KEY_EVENING_LAST_DATE = "evening_last_fired_date"

    fun sync(
        context: Context,
        now: LocalDateTime,
        state: ScheduleState,
        settings: WidgetSettings
    ) {
        updateLockscreenNotification(context, now, state, settings)
        checkPreBellVibration(context, now, state, settings)
    }

    fun testVibration(context: Context) {
        vibrateOnce(context)
    }

    // =========================================================================
    // УВЕДОМЛЕНИЯ ДНЕВНИКА.РУ (оценки, исправления, ДЗ и обновление входа)
    // =========================================================================

    fun notifyReauthNeeded(context: Context) {
        if (!hasPostNotifPermission(context)) return
        val manager = ensureDnevnikChannel(context)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("open_tab", "grades")
        }
        val pendingOpen = PendingIntent.getActivity(
            context,
            2010,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notif = Notification.Builder(context, CHANNEL_DNEVNIK)
            .setSmallIcon(R.drawable.ic_notif_clock)
            .setContentTitle("Нужно войти в Дневник.ру")
            .setContentText("Открой приложение, чтобы обновить доступ")
            .setContentIntent(pendingOpen)
            .setAutoCancel(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .build()

        manager.notify(NOTIF_ID_REAUTH, notif)
    }

    fun notifyNewMarks(context: Context, marks: List<Pair<DnevnikSubjectGrades, DnevnikMarkEntry>>) {
        if (marks.isEmpty() || !hasPostNotifPermission(context)) return
        val manager = ensureDnevnikChannel(context)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("open_tab", "grades")
        }
        val pendingOpen = PendingIntent.getActivity(
            context,
            2011,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title: String
        val shortText: String
        val bigText: String

        if (marks.size == 1) {
            val (subj, mark) = marks.first()
            title = "${subj.name}: ${mark.value}"
            shortText = mark.workName.trim().ifBlank { "Открыть оценки" }
            bigText = shortText
        } else {
            val lines = marks.groupBy { it.first.name }.entries.map { (subjectName, entries) ->
                "$subjectName: ${entries.joinToString(", ") { it.second.value }}"
            }
            title = "Оценки в дневнике"
            shortText = lines.joinToString(", ")
            bigText = lines.joinToString("\n")
        }

        val notif = Notification.Builder(context, CHANNEL_DNEVNIK)
            .setSmallIcon(R.drawable.ic_notif_clock)
            .setContentTitle(title)
            .setContentText(shortText)
            .setStyle(Notification.BigTextStyle().bigText(bigText))
            .setContentIntent(pendingOpen)
            .setAutoCancel(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .build()

        manager.notify(NOTIF_ID_NEW_MARKS, notif)
    }

    fun notifyCorrectedMarks(context: Context, corrections: List<DnevnikCorrectedMark>) {
        if (corrections.isEmpty() || !hasPostNotifPermission(context)) return
        val manager = ensureDnevnikChannel(context)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("open_tab", "grades")
        }
        val pendingOpen = PendingIntent.getActivity(
            context,
            2013,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title: String
        val shortText: String
        val bigText: String

        if (corrections.size == 1) {
            val c = corrections.first()
            title = "${c.subjectName}: ${c.oldValue} → ${c.newValue}"
            val work = c.workName.trim()
            shortText = if (work.isNotBlank()) "Оценка исправлена, $work" else "Оценка исправлена"
            bigText = shortText
        } else {
            val lines = corrections.map { "${it.subjectName}: ${it.oldValue} → ${it.newValue}" }
            title = "Исправлены оценки"
            shortText = lines.joinToString(", ")
            bigText = lines.joinToString("\n")
        }

        val notif = Notification.Builder(context, CHANNEL_DNEVNIK)
            .setSmallIcon(R.drawable.ic_notif_clock)
            .setContentTitle(title)
            .setContentText(shortText)
            .setStyle(Notification.BigTextStyle().bigText(bigText))
            .setContentIntent(pendingOpen)
            .setAutoCancel(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .build()

        manager.notify(NOTIF_ID_CORRECTED_MARKS, notif)
    }

    fun notifyNewHomework(context: Context, items: List<HomeworkItem>) {
        if (items.isEmpty() || !hasPostNotifPermission(context)) return
        val manager = ensureDnevnikChannel(context)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("open_tab", "homework")
        }
        val pendingOpen = PendingIntent.getActivity(
            context,
            2012,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title: String
        val shortText: String
        val bigText: String

        if (items.size == 1) {
            val hw = items.first()
            title = "Домашнее задание: ${hw.subject}"
            val taskClean = hw.task.trim().replace("\n", " ")
            shortText = taskClean.ifBlank { "Открыть задание" }
            bigText = shortText
        } else {
            title = "Домашние задания"
            shortText = items.map { it.subject }.distinct().joinToString(", ")
            bigText = items.joinToString("\n") { hw ->
                val taskClean = hw.task.trim().replace("\n", " ")
                if (taskClean.isNotBlank()) "${hw.subject}: $taskClean" else hw.subject
            }
        }

        val notif = Notification.Builder(context, CHANNEL_DNEVNIK)
            .setSmallIcon(R.drawable.ic_notif_clock)
            .setContentTitle(title)
            .setContentText(shortText)
            .setStyle(Notification.BigTextStyle().bigText(bigText))
            .setContentIntent(pendingOpen)
            .setAutoCancel(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .build()

        manager.notify(NOTIF_ID_NEW_HW, notif)
    }

    private fun hasPostNotifPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
                    PackageManager.PERMISSION_GRANTED
        }
        return true
    }

    private fun ensureDnevnikChannel(context: Context): NotificationManager {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_DNEVNIK,
            "Дневник.ру",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Оценки, домашние задания и уведомления о входе"
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        manager.createNotificationChannel(channel)
        return manager
    }

    // =========================================================================
    // ВЕЧЕРНЕЕ НАПОМИНАНИЕ О ДЗ НА ЗАВТРА
    // =========================================================================

    fun isEveningReminderEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_EVENING, Context.MODE_PRIVATE)
            .getBoolean(KEY_EVENING_ENABLED, true)

    fun setEveningReminderEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_EVENING, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_EVENING_ENABLED, enabled)
            .apply()
        if (enabled) {
            scheduleEveningHomeworkReminder(context)
        } else {
            cancelEveningHomeworkReminder(context)
        }
    }

    fun getEveningReminderHour(context: Context): Int =
        context.getSharedPreferences(PREFS_EVENING, Context.MODE_PRIVATE)
            .getInt(KEY_EVENING_HOUR, 19)
            .coerceIn(0, 23)

    fun getEveningReminderMinute(context: Context): Int =
        context.getSharedPreferences(PREFS_EVENING, Context.MODE_PRIVATE)
            .getInt(KEY_EVENING_MINUTE, 30)
            .coerceIn(0, 59)

    fun getEveningReminderTimeFormatted(context: Context): String =
        String.format(
            Locale.getDefault(),
            "%02d:%02d",
            getEveningReminderHour(context),
            getEveningReminderMinute(context)
        )

    fun setEveningReminderTime(context: Context, hour: Int, minute: Int) {
        context.getSharedPreferences(PREFS_EVENING, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_EVENING_HOUR, hour.coerceIn(0, 23))
            .putInt(KEY_EVENING_MINUTE, minute.coerceIn(0, 59))
            .remove(KEY_EVENING_LAST_DATE)
            .apply()
        if (isEveningReminderEnabled(context)) {
            scheduleEveningHomeworkReminder(context)
        }
    }

    fun scheduleEveningHomeworkReminder(context: Context) {
        if (!isEveningReminderEnabled(context)) {
            cancelEveningHomeworkReminder(context)
            return
        }

        val hour = getEveningReminderHour(context)
        val minute = getEveningReminderMinute(context)
        val now = LocalDateTime.now()
        var target = LocalDate.now().atTime(hour, minute)
        if (!target.isAfter(now.plusSeconds(15))) {
            target = target.plusDays(1)
        }

        val triggerMs = target.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pending = getEveningAlarmPendingIntent(context)

        val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else true

        if (canExact) {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pending)
        } else {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pending)
        }
    }

    fun cancelEveningHomeworkReminder(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarmManager.cancel(getEveningAlarmPendingIntent(context))
    }

    fun onEveningReminderFired(context: Context) {
        if (!isEveningReminderEnabled(context)) return

        val todayStr = LocalDate.now().toString()
        val prefs = context.getSharedPreferences(PREFS_EVENING, Context.MODE_PRIVATE)
        if (prefs.getString(KEY_EVENING_LAST_DATE, null) != todayStr) {
            prefs.edit().putString(KEY_EVENING_LAST_DATE, todayStr).apply()
            postEveningHomeworkNotification(context, isTest = false)
        }

        scheduleEveningHomeworkReminder(context)
    }

    fun sendTestEveningReminder(context: Context): Boolean {
        return postEveningHomeworkNotification(context, isTest = true)
    }

    private fun postEveningHomeworkNotification(context: Context, isTest: Boolean): Boolean {
        if (!hasPostNotifPermission(context)) return false

        val today = LocalDate.now()
        val tomorrow = today.plusDays(1)
        val tomorrowTodo = HomeworkRepository.getAll(context)
            .filter { !it.isDone && SubjectMatcher.resolveDueDate(it, today) == tomorrow }

        if (tomorrowTodo.isEmpty() && !isTest) {
            return false
        }

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_EVENING_HW,
            "Вечернее напоминание о ДЗ",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Напоминает вечером, какие задания остались не сделаны на завтра"
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        manager.createNotificationChannel(channel)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("open_tab", "homework")
            putExtra("open_tomorrow_hw", true)
        }
        val pendingOpen = PendingIntent.getActivity(
            context,
            2005,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title: String
        val shortText: String
        val bigText: String

        if (tomorrowTodo.isEmpty()) {
            title = "На завтра всё готово"
            shortText = "Незакрытых заданий на завтра нет"
            bigText = "Если на завтра останутся задания, они появятся здесь."
        } else {
            title = "ДЗ на завтра"
            shortText = tomorrowTodo.map { it.subject }.distinct().joinToString(", ")
            bigText = tomorrowTodo.joinToString("\n") { hw ->
                val taskClean = hw.task.trim().replace("\n", " ")
                if (taskClean.isNotBlank()) "${hw.subject}: $taskClean" else hw.subject
            }
        }

        val notification = Notification.Builder(context, CHANNEL_EVENING_HW)
            .setSmallIcon(R.drawable.ic_notif_clock)
            .setContentTitle(title)
            .setContentText(shortText)
            .setStyle(Notification.BigTextStyle().bigText(bigText))
            .setContentIntent(pendingOpen)
            .setAutoCancel(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .build()

        manager.notify(NOTIF_ID_EVENING_HW, notification)
        return true
    }

    private fun getEveningAlarmPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, LessonWidgetProvider::class.java).apply {
            action = ACTION_EVENING_HW_REMINDER
        }
        return PendingIntent.getBroadcast(
            context,
            REQ_CODE_EVENING_ALARM,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    // =========================================================================
    // ЖИВОЙ ТАЙМЕР И ВИБРАЦИЯ ПЕРЕД ЗВОНКОМ
    // =========================================================================

    private fun updateLockscreenNotification(
        context: Context,
        now: LocalDateTime,
        state: ScheduleState,
        settings: WidgetSettings
    ) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (!settings.lockscreenNotif) {
            manager.cancel(NOTIF_ID)
            return
        }

        if (!hasPostNotifPermission(context)) return

        val channel = NotificationChannel(
            CHANNEL_ID,
            "Таймер урока на экране блокировки",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Показывает текущий урок и обратный отсчёт до звонка"
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        manager.createNotificationChannel(channel)

        val openAppIntent = PendingIntent.getActivity(
            context,
            2001,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif_clock)
            .setContentIntent(openAppIntent)
            .setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)

        val zone = ZoneId.systemDefault()
        val nowMs = now.atZone(zone).toInstant().toEpochMilli()

        val applyCountdown: (Long) -> Unit = { targetMs ->
            val remainingMs = targetMs - nowMs
            if (remainingMs > 0L) {
                builder
                    .setShowWhen(true)
                    .setWhen(targetMs)
                    .setUsesChronometer(true)
                    .setChronometerCountDown(true)
                    .setTimeoutAfter(remainingMs + 5_000L)
            } else {
                builder
                    .setShowWhen(false)
                    .setUsesChronometer(false)
                    .setChronometerCountDown(false)
            }
        }

        when (state) {
            is ScheduleState.BeforeLessons -> {
                val first = state.firstLesson
                val targetMs = now.toLocalDate().atTime(first.start).atZone(zone).toInstant().toEpochMilli()
                val room = if (first.room.isBlank()) "" else " (${first.formattedRoom()})"
                val notePart = if (first.note.isNotBlank()) " • ${first.note}" else ""
                builder
                    .setContentTitle("Скоро ${first.number} урок: ${first.subject}$room")
                    .setContentText("Начало в ${first.startFormatted}$notePart")
                    .setOngoing(true)
                applyCountdown(targetMs)
            }

            is ScheduleState.InLesson -> {
                val cur = state.current
                val targetMs = now.toLocalDate().atTime(cur.end).atZone(zone).toInstant().toEpochMilli()
                val room = if (cur.room.isBlank()) "" else " (${cur.formattedRoom()})"
                val notePart = if (cur.note.isNotBlank()) " • ${cur.note}" else ""
                builder
                    .setContentTitle("${cur.number} урок: ${cur.subject}$room")
                    .setContentText("${cur.startFormatted} – ${cur.endFormatted}$notePart")
                    .setOngoing(true)
                applyCountdown(targetMs)
            }

            is ScheduleState.OnBreak -> {
                val next = state.next
                val targetMs = now.toLocalDate().atTime(next.start).atZone(zone).toInstant().toEpochMilli()
                val room = if (next.room.isBlank()) "" else " (${next.formattedRoom()})"
                val notePart = if (next.note.isNotBlank()) " • ${next.note}" else ""
                builder
                    .setContentTitle("Перемена • Далее: ${next.subject}$room")
                    .setContentText("${next.number} урок в ${next.startFormatted}$notePart")
                    .setOngoing(true)
                applyCountdown(targetMs)
            }

            is ScheduleState.Finished -> {
                val title = if (state.isWeekend) "Выходной • Уроки закончились" else "Уроки закончились"
                builder
                    .setContentTitle(title)
                    .setContentText(state.nextDayName)
                    .setOngoing(false)
                    .setShowWhen(false)
                    .setUsesChronometer(false)
            }
        }

        manager.notify(NOTIF_ID, builder.build())
    }

    private fun checkPreBellVibration(
        context: Context,
        now: LocalDateTime,
        state: ScheduleState,
        settings: WidgetSettings
    ) {
        if (!settings.vibrateBeforeBell) return

        val lead = settings.vibrateMinutes.toLong()
        val (targetTime: LocalTime, eventKey: String) = when (state) {
            is ScheduleState.InLesson ->
                state.current.end to "${now.toLocalDate()}_END_${state.current.number}"
            is ScheduleState.OnBreak ->
                state.next.start to "${now.toLocalDate()}_START_${state.next.number}"
            is ScheduleState.BeforeLessons ->
                state.firstLesson.start to "${now.toLocalDate()}_START_${state.firstLesson.number}"
            is ScheduleState.Finished -> return
        }

        val secondsLeft = Duration.between(now.toLocalTime(), targetTime).seconds
        if (secondsLeft in 1..(lead * 60)) {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            if (prefs.getString(KEY_LAST_VIBRATED, null) != eventKey) {
                prefs.edit().putString(KEY_LAST_VIBRATED, eventKey).apply()
                vibrateOnce(context)
            }
        }
    }

    private fun vibrateOnce(context: Context) {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
            vm.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
        if (vibrator.hasVibrator()) {
            vibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 130, 80, 190), -1))
        }
    }
}