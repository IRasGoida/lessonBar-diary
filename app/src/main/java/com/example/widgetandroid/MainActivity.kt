package com.example.widgetandroid

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlarmManager
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.app.Dialog
import android.app.TimePickerDialog
import android.appwidget.AppWidgetManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.Settings
import android.text.InputType
import android.text.SpannableString
import android.text.Spanned
import android.text.TextUtils
import android.text.style.URLSpan
import android.text.util.Linkify
import android.util.LruCache
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.Window
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.animation.DecelerateInterpolator
import android.webkit.ValueCallback
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Executors
import kotlin.math.abs

class MainActivity : Activity() {

    private enum class Tab { LESSONS, HOMEWORK, GRADES, SETTINGS }
    private enum class SettingsSubTab { APP, WIDGET }
    private enum class HwFilter { TOMORROW, UPCOMING, OVERDUE, DONE }

    private inner class SwipeDayContainer(context: Context) : FrameLayout(context) {
        var onSwipeNext: (() -> Unit)? = null
        var onSwipePrev: (() -> Unit)? = null

        private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
        private var startX = 0f
        private var startY = 0f
        private var dragging = false

        override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = ev.x
                    startY = ev.y
                    dragging = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = ev.x - startX
                    val dy = ev.y - startY
                    if (!dragging && abs(dx) > touchSlop && abs(dx) > abs(dy) * 1.4f) {
                        dragging = true
                        parent?.requestDisallowInterceptTouchEvent(true)
                        return true
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> dragging = false
            }
            return super.onInterceptTouchEvent(ev)
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = event.x
                    startY = event.y
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.x - startX
                    val dy = event.y - startY
                    if (!dragging && abs(dx) > touchSlop && abs(dx) > abs(dy) * 1.3f) {
                        dragging = true
                        parent?.requestDisallowInterceptTouchEvent(true)
                    }
                    if (dragging) {
                        getChildAt(0)?.translationX = (dx * 0.35f).coerceIn(-dp(72).toFloat(), dp(72).toFloat())
                    }
                }
                MotionEvent.ACTION_UP -> {
                    val dx = event.x - startX
                    parent?.requestDisallowInterceptTouchEvent(false)
                    val child = getChildAt(0)
                    val threshold = dp(56).toFloat()
                    when {
                        dx < -threshold -> {
                            child?.translationX = 0f
                            onSwipeNext?.invoke()
                        }
                        dx > threshold -> {
                            child?.translationX = 0f
                            onSwipePrev?.invoke()
                        }
                        else -> child?.animate()?.translationX(0f)?.setDuration(150)?.start()
                    }
                    dragging = false
                }
                MotionEvent.ACTION_CANCEL -> {
                    parent?.requestDisallowInterceptTouchEvent(false)
                    getChildAt(0)?.animate()?.translationX(0f)?.setDuration(150)?.start()
                    dragging = false
                }
            }
            return true
        }
    }

    private lateinit var appTheme: AppTheme
    private lateinit var settings: WidgetSettings
    private var currentTab: Tab = Tab.LESSONS
    private var currentSettingsSubTab: SettingsSubTab = SettingsSubTab.APP
    private var showRecentGrades: Boolean = false
    private var hwFilter: HwFilter = HwFilter.TOMORROW
    private var isSyncingDnevnik: Boolean = false

    private var isUiBuilt: Boolean = false
    private lateinit var rootMainContainer: LinearLayout
    private lateinit var contentFrame: FrameLayout

    private var lessonsScroll: ScrollView? = null
    private var homeworkScroll: ScrollView? = null
    private var gradesScroll: ScrollView? = null
    private var settingsScroll: ScrollView? = null
    private var editorScroll: ScrollView? = null
    private var profileScroll: ScrollView? = null

    private var friendsScroll: ScrollView? = null
    private lateinit var friendsContentContainer: LinearLayout
    private val headerFriendsBadges = mutableListOf<View>()

    private lateinit var bottomNavBar: LinearLayout
    private lateinit var floatingTopActions: LinearLayout

    // Флаги отложенного обновления невидимых вкладок
    private var lessonsTabDirty: Boolean = true
    private var homeworkTabDirty: Boolean = true
    private var gradesTabDirty: Boolean = true
    private var previewCardDirty: Boolean = true
    private var sliderChipsDirty: Boolean = true

    private lateinit var navBtnLessons: Button
    private lateinit var navBtnHomework: Button
    private lateinit var navBtnGrades: Button
    private lateinit var navBtnSettings: Button

    // Личный кабинет
    private lateinit var profileContentContainer: LinearLayout
    private var selectedProfileChartSubjectId: String? = null
    private var pendingAvatarCameraFilePath: String? = null
    private val headerAvatarViews = mutableListOf<ProfileAvatarView>()

    // Вкладка "Уроки"
    private lateinit var upcomingDayTitle: TextView
    private lateinit var btnNearestDay: Button
    private lateinit var btnPrevDay: Button
    private lateinit var btnNextDay: Button
    private lateinit var dayChipsScroll: HorizontalScrollView
    private lateinit var dayChipsRow: LinearLayout
    private lateinit var upcomingSwipeContainer: SwipeDayContainer
    private lateinit var upcomingLessonsContainer: LinearLayout
    private lateinit var scheduleStatusText: TextView
    private var currentUpcoming: UpcomingDaySchedule? = null
    private var selectedLessonsDate: LocalDate? = null

    // Вкладка "Домашка"
    private lateinit var hwDnevnikStatusText: TextView
    private lateinit var hwDnevnikSyncBtn: Button
    private lateinit var hwDnevnikLogoutBtn: Button
    private lateinit var hwSummaryText: TextView
    private lateinit var hwClearDoneBtn: Button
    private lateinit var hwFilterTomorrowBtn: Button
    private lateinit var hwFilterUpcomingBtn: Button
    private lateinit var hwFilterOverdueBtn: Button
    private lateinit var hwFilterDoneBtn: Button
    private lateinit var hwListContainer: LinearLayout
    private var hwAutoCleanupBusy: Boolean = false

    // Вкладка "Оценки"
    private lateinit var gradesStudentText: TextView
    private lateinit var gradesSyncStatusText: TextView
    private lateinit var gradesSyncBtn: Button
    private lateinit var gradesLogoutBtn: Button
    private lateinit var gradesPeriodsScroll: HorizontalScrollView
    private lateinit var gradesPeriodsRow: LinearLayout
    private lateinit var gradesContentContainer: LinearLayout

    // Вложения и WebView chooser
    private var pendingCameraFilePath: String? = null
    private var dialogPhotos = mutableListOf<String>()
    private var dialogPhotosStrip: LinearLayout? = null
    private var dialogFiles = mutableListOf<HomeworkFile>()
    private var dialogFilesContainer: LinearLayout? = null
    private var dialogCurrentSubject: String = "Домашка"
    private var pendingWebFileCallback: ValueCallback<Array<Uri>>? = null

    // Вкладка "Настройки" (Приложение + Виджет)
    private lateinit var settingsSubAppBtn: Button
    private lateinit var settingsSubWidgetBtn: Button
    private lateinit var settingsAppContainer: LinearLayout
    private lateinit var settingsWidgetContainer: LinearLayout
    private val appThemeCards = mutableMapOf<AppTheme, LinearLayout>()
    private lateinit var switchAnimations: Switch
    private lateinit var switchDnevnikSchedule: Switch

    private lateinit var previewCard: LinearLayout
    private lateinit var previewPill: TextView
    private lateinit var previewHwBadge: TextView
    private lateinit var previewDnevnikBadge: TextView
    private lateinit var previewRoom: TextView
    private lateinit var previewSubject: TextView
    private lateinit var previewSub: TextView
    private lateinit var previewTimer: TextView
    private lateinit var previewProgressTrack: LinearLayout
    private lateinit var previewProgressFill: TextView
    private lateinit var previewProgressRest: TextView
    private lateinit var previewExtra: TextView
    private lateinit var switchLockscreen: Switch
    private lateinit var switchEveningHw: Switch
    private lateinit var eveningHwTimeRow: LinearLayout
    private lateinit var eveningHwTimeText: TextView
    private lateinit var vibrateMinutesRow: LinearLayout
    private val vibMinButtons = mutableMapOf<Int, Button>()
    private val themeButtons = mutableMapOf<WidgetTheme, Button>()
    private val alphaButtons = mutableMapOf<Int, Button>()

    // Редактор расписания
    private var isOverrideMode = false
    private var selectedDay: DayOfWeek = DayOfWeek.MONDAY
    private var selectedDate: LocalDate = LocalDate.now()
    private lateinit var btnModePermanent: Button
    private lateinit var btnModeOverride: Button
    private lateinit var permanentDaysRow: LinearLayout
    private lateinit var overrideDateRow: LinearLayout
    private lateinit var overrideStatusText: TextView
    private lateinit var btnClearOrRestoreDay: Button
    private var btnRestoreAutoDay: Button? = null
    private lateinit var editorLessonsContainer: LinearLayout
    private val dayButtons = mutableMapOf<DayOfWeek, Button>()

    private val timeFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    private val dateFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy")
    private val shortDateFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM")
    private val syncFmt = SimpleDateFormat("dd.MM в HH:mm", Locale.getDefault())

    // Кэши в памяти и фоновый декодер миниатюр
    private val imageExecutor = Executors.newFixedThreadPool(2)
    private val thumbCache: LruCache<String, Bitmap> by lazy {
        val maxKb = (Runtime.getRuntime().maxMemory() / 1024L).toInt()
        val cacheKb = (maxKb / 16).coerceIn(4096, 16384)
        object : LruCache<String, Bitmap>(cacheKb) {
            override fun sizeOf(key: String, value: Bitmap): Int =
                (value.byteCount / 1024).coerceAtLeast(1)
        }
    }
    private var cachedAvatarBitmap: Bitmap? = null
    private var avatarBitmapLoaded: Boolean = false
    private var avatarLoadInFlight: Boolean = false

    private var cachedDnevnikSnapshot: DnevnikSnapshot? = null
    private var dnevnikSnapshotLoaded: Boolean = false

    private var cachedAllHwList: List<HomeworkItem>? = null
    private var cachedActiveHwMap: Map<String, List<HomeworkItem>>? = null
    private var cachedAllHwMap: Map<String, List<HomeworkItem>>? = null
    private var lastHwLifecycleCheckMs: Long = 0L
    private var hwLifecycleForceCheck: Boolean = true
    private var cachedDoneAtMap: Map<String, Long> = emptyMap()

    private val cachedLessonsByDate = HashMap<LocalDate, List<Lesson>>()
    private val cachedDnSubByDate = HashMap<LocalDate, Boolean>()
    private var cachedUpcomingPair: Pair<Int, UpcomingDaySchedule>? = null
    private var cachedSubjectChips: List<String>? = null

    private data class DayChipHolder(
        val date: LocalDate,
        val root: LinearLayout,
        val dowTv: TextView,
        val domTv: TextView,
        val isToday: Boolean,
        val isWeekend: Boolean
    )
    private val dayChipHolders = HashMap<LocalDate, DayChipHolder>()
    private var cachedSliderWindow: Pair<LocalDate, LocalDate>? = null
    private var lastSelectedChipDate: LocalDate? = null

    // Кэш состояния живого превью-виджета
    private var lastPreviewMinuteKey: Int = -1
    private var lastPreviewThemeKey: String = ""
    private var lastPreviewAlpha: Int = -1
    private var cachedPreviewState: ScheduleState? = null
    private var cachedPreviewPersonalBadge: String? = null
    private var cachedPreviewDnevnikBadge: String? = null
    private var cachedPreviewExtra: String = ""

    private val liveHandler = Handler(Looper.getMainLooper())
    private var lastMinuteKey: Int = -1
    private val liveTicker = object : Runnable {
        override fun run() {
            val now = LocalDateTime.now()
            if (isPreviewCardVisible()) {
                updateLivePreviewCard(now)
            }
            val minuteKey = now.hour * 60 + now.minute
            if (minuteKey != lastMinuteKey) {
                lastMinuteKey = minuteKey
                previewCardDirty = true
                cachedUpcomingPair = null
                when {
                    isEditorVisible() -> refreshEditorUi(animateCards = false)
                    currentTab == Tab.LESSONS && !isProfileVisible() -> {
                        lessonsTabDirty = true
                        refreshUpcomingLessons()
                    }
                    else -> lessonsTabDirty = true
                }
            }
            liveHandler.postDelayed(this, 1000L)
        }
    }

    companion object {
        private const val REQ_POST_NOTIF = 501
        private const val REQ_DNEVNIK_NOTIF = 502
        private const val REQ_EVENING_NOTIF = 503
        private const val REQ_PICK_GALLERY = 601
        private const val REQ_TAKE_PHOTO = 602
        private const val REQ_PICK_FILES = 603
        private const val REQ_WEB_FILE_CHOOSER = 604
        private const val REQ_PICK_AVATAR = 605
        private const val REQ_TAKE_AVATAR = 606
    }

    // =========================================================================
    // ХЕЛПЕРЫ ОФОРМЛЕНИЯ И АНИМАЦИЙ
    // =========================================================================

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
    private fun dpF(value: Float): Float = value * resources.displayMetrics.density
    private fun animationsOn(): Boolean = AppThemeManager.isAnimationsEnabled(this)

    private fun dialogAlertThemeId(): Int =
        if (appTheme.isLight) android.R.style.Theme_DeviceDefault_Light_Dialog_Alert
        else android.R.style.Theme_DeviceDefault_Dialog_Alert

    private fun themedAlert(): AlertDialog.Builder = AlertDialog.Builder(this, dialogAlertThemeId())

    private fun roundedBg(
        fillHex: String,
        strokeHex: String,
        radiusDp: Int = 14,
        strokeDp: Int = 1
    ): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(radiusDp).toFloat()
        setColor(Color.parseColor(fillHex))
        if (strokeDp > 0) setStroke(dp(strokeDp), Color.parseColor(strokeHex))
    }

    private fun lpMatchWrap(bottomDp: Int = 0, topDp: Int = 0) = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply {
        bottomMargin = dp(bottomDp)
        topMargin = dp(topDp)
    }

    private fun lpWeight(weight: Float = 1f, endDp: Int = 0) =
        LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, weight).apply {
            marginEnd = dp(endDp)
        }

    private fun lpWrap(startDp: Int = 0, endDp: Int = 0) = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.WRAP_CONTENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply {
        marginStart = dp(startDp)
        marginEnd = dp(endDp)
    }

    private fun horizontalRow(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        isBaselineAligned = false
        gravity = Gravity.CENTER_VERTICAL
    }

    private fun cardColumn(
        fillHex: String = appTheme.bgCard,
        strokeHex: String = appTheme.border,
        radiusDp: Int = 16,
        padH: Int = 14,
        padV: Int = 13,
        bottomDp: Int = 10,
        strokeDp: Int = 1
    ): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = roundedBg(fillHex, strokeHex, radiusDp, strokeDp)
        setPadding(dp(padH), dp(padV), dp(padH), dp(padV))
        layoutParams = lpMatchWrap(bottomDp = bottomDp)
    }

    private fun sectionTitle(text: String): TextView = TextView(this).apply {
        this.text = text
        textSize = 13.5f
        setTypeface(null, Typeface.BOLD)
        setTextColor(Color.parseColor(appTheme.textSecondary))
        setPadding(0, dp(18), 0, dp(8))
    }

    private fun badgeView(
        label: String,
        textHex: String,
        fillHex: String,
        strokeHex: String,
        radiusDp: Int = 8,
        sizeSp: Float = 10f,
        startMarginDp: Int = 0,
        strokeDp: Int = 1
    ): TextView = TextView(this).apply {
        text = label
        textSize = sizeSp
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        setTypeface(null, Typeface.BOLD)
        setTextColor(Color.parseColor(textHex))
        background = roundedBg(fillHex, strokeHex, radiusDp, strokeDp)
        setPadding(dp(7), dp(2), dp(7), dp(2))
        if (startMarginDp > 0) layoutParams = lpWrap(startDp = startMarginDp)
    }

    private fun View.hapticTap(strong: Boolean = false) {
        performHapticFeedback(
            if (strong) HapticFeedbackConstants.LONG_PRESS else HapticFeedbackConstants.CLOCK_TICK
        )
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun View.enablePressFeedback(scaleDown: Float = 0.965f) {
        setOnTouchListener { v, event ->
            if (!animationsOn()) return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN ->
                    v.animate().scaleX(scaleDown).scaleY(scaleDown).setDuration(75).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                    v.animate().scaleX(1f).scaleY(1f).setDuration(120).setInterpolator(DecelerateInterpolator()).start()
            }
            false
        }
    }

    private fun animateViewIn(
        view: View,
        translateXDp: Float = 0f,
        translateYDp: Float = 10f,
        durationMs: Long = 210L
    ) {
        if (!animationsOn()) {
            view.alpha = 1f
            view.translationX = 0f
            view.translationY = 0f
            return
        }
        view.animate().cancel()
        view.alpha = 0f
        view.translationX = dpF(translateXDp)
        view.translationY = dpF(translateYDp)
        view.animate()
            .alpha(1f)
            .translationX(0f)
            .translationY(0f)
            .setDuration(durationMs)
            .setInterpolator(DecelerateInterpolator())
            .start()
    }

    private fun animateListChildren(container: ViewGroup, maxAnimated: Int = 8, stepDelayMs: Long = 24L) {
        if (!animationsOn()) return
        val interp = DecelerateInterpolator()
        val count = minOf(container.childCount, maxAnimated)
        for (i in 0 until count) {
            val child = container.getChildAt(i)
            child.animate().cancel()
            child.alpha = 0f
            child.translationY = dpF(10f)
            child.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(i * stepDelayMs)
                .setDuration(200L)
                .setInterpolator(interp)
                .start()
        }
    }

    private fun compactButton(
        label: String,
        textHex: String,
        fillHex: String,
        strokeHex: String,
        radiusDp: Int = 11,
        textSizeSp: Float = 13.5f,
        bold: Boolean = false,
        padH: Int = 12,
        padV: Int = 10,
        strokeDp: Int = 1,
        onClick: (() -> Unit)? = null
    ): Button = Button(this).apply {
        text = label
        isAllCaps = false
        textSize = textSizeSp
        minHeight = 0
        minimumHeight = 0
        minWidth = 0
        minimumWidth = 0
        gravity = Gravity.CENTER
        if (bold) setTypeface(null, Typeface.BOLD)
        setTextColor(Color.parseColor(textHex))
        background = roundedBg(fillHex, strokeHex, radiusDp, strokeDp)
        setPadding(dp(padH), dp(padV), dp(padH), dp(padV))
        enablePressFeedback(0.96f)
        if (onClick != null) {
            setOnClickListener {
                it.hapticTap()
                onClick()
            }
        }
    }

    private fun styleSelectableButton(
        btn: Button,
        selected: Boolean,
        selectedFill: String = appTheme.accentSoftBg,
        selectedStroke: String = appTheme.accent,
        selectedText: String = appTheme.accentText,
        unselectedFill: String = appTheme.bgSurface,
        unselectedStroke: String = appTheme.border,
        unselectedText: String = appTheme.textSecondary,
        radiusDp: Int = 12,
        strokeDp: Int = 1
    ) {
        if (selected) {
            btn.background = roundedBg(selectedFill, selectedStroke, radiusDp, strokeDp)
            btn.setTextColor(Color.parseColor(selectedText))
            btn.setTypeface(null, Typeface.BOLD)
        } else {
            btn.background = roundedBg(unselectedFill, unselectedStroke, radiusDp, strokeDp)
            btn.setTextColor(Color.parseColor(unselectedText))
            btn.setTypeface(null, Typeface.NORMAL)
        }
    }

    private fun styledInput(
        hintText: String,
        initialText: String = "",
        minLinesCount: Int = 1,
        maxLinesCount: Int = 1,
        inputTypeFlags: Int = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
    ): EditText = EditText(this).apply {
        hint = hintText
        setText(initialText)
        setTextColor(Color.parseColor(appTheme.textPrimary))
        setHintTextColor(Color.parseColor(appTheme.textMuted))
        textSize = 14f
        background = roundedBg(appTheme.inputBg, appTheme.inputBorder, 10)
        setPadding(dp(12), dp(10), dp(12), dp(10))
        inputType = if (maxLinesCount > 1) inputTypeFlags or InputType.TYPE_TEXT_FLAG_MULTI_LINE else inputTypeFlags
        if (minLinesCount > 1) minLines = minLinesCount
        if (maxLinesCount > 1) maxLines = maxLinesCount
    }

    private fun styleSwitch(sw: Switch) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
            sw.thumbTintList = ColorStateList(states, intArrayOf(Color.parseColor(appTheme.accent), Color.parseColor(appTheme.textMuted)))
            sw.trackTintList = ColorStateList(states, intArrayOf(Color.parseColor(appTheme.accentSoftBg), Color.parseColor(appTheme.borderStrong)))
        }
    }

    private fun getSnapshotCached(): DnevnikSnapshot? {
        if (!dnevnikSnapshotLoaded) {
            cachedDnevnikSnapshot = DnevnikRepository.getSnapshot(this)
            dnevnikSnapshotLoaded = true
        }
        return cachedDnevnikSnapshot
    }

    private fun invalidateDnevnikSnapshotCache() {
        dnevnikSnapshotLoaded = false
        cachedDnevnikSnapshot = null
    }

    private fun getAllHomeworkCached(): List<HomeworkItem> {
        cachedAllHwList?.let { return it }
        return HomeworkRepository.getAll(this).also { cachedAllHwList = it }
    }

    private fun getActiveHwMapCached(): Map<String, List<HomeworkItem>> {
        cachedActiveHwMap?.let { return it }
        return HomeworkRepository.getActiveBySubject(this).also { cachedActiveHwMap = it }
    }

    private fun getAllHwMapCached(): Map<String, List<HomeworkItem>> {
        cachedAllHwMap?.let { return it }
        return HomeworkRepository.getAllBySubject(this).also { cachedAllHwMap = it }
    }

    private fun invalidateHomeworkCaches(forceLifecycleCheck: Boolean = true) {
        cachedAllHwList = null
        cachedActiveHwMap = null
        cachedAllHwMap = null
        if (forceLifecycleCheck) hwLifecycleForceCheck = true
        homeworkTabDirty = true
        lessonsTabDirty = true
        sliderChipsDirty = true
        previewCardDirty = true
    }

    private fun getLessonsForDateCached(date: LocalDate): List<Lesson> {
        cachedLessonsByDate[date]?.let { return it }
        return ScheduleRepository.lessonsForDate(this, date, settings.subgroup).also {
            cachedLessonsByDate[date] = it
        }
    }

    private fun isDnevnikSubstitutionCached(date: LocalDate): Boolean {
        cachedDnSubByDate[date]?.let { return it }
        return ScheduleRepository.isDnevnikSubstitution(this, date, settings.subgroup).also {
            cachedDnSubByDate[date] = it
        }
    }

    private fun getUpcomingDayScheduleCached(now: LocalDateTime = LocalDateTime.now()): UpcomingDaySchedule {
        val key = now.toLocalDate().dayOfYear * 1440 + now.hour * 60 + now.minute
        cachedUpcomingPair?.let { (cachedKey, cachedVal) ->
            if (cachedKey == key) return cachedVal
        }
        return ScheduleRepository.getUpcomingDaySchedule(this, now, settings.subgroup).also {
            cachedUpcomingPair = key to it
        }
    }

    private fun invalidateScheduleCaches() {
        cachedLessonsByDate.clear()
        cachedDnSubByDate.clear()
        cachedUpcomingPair = null
        cachedSubjectChips = null
        lessonsTabDirty = true
        sliderChipsDirty = true
        previewCardDirty = true
    }

    private fun invalidateAvatarCache() {
        avatarBitmapLoaded = false
        cachedAvatarBitmap = null
    }

    private fun loadAvatarBitmapAsync() {
        if (avatarBitmapLoaded || avatarLoadInFlight) return
        avatarLoadInFlight = true
        imageExecutor.execute {
            val bmp = ProfileAvatarHelper.loadBitmap(this)
            liveHandler.post {
                avatarLoadInFlight = false
                if (!isDestroyed && !isFinishing) {
                    cachedAvatarBitmap = bmp
                    avatarBitmapLoaded = true
                    val initials = ProfileAvatarHelper.extractInitials(getSnapshotCached()?.profile?.studentName)
                    headerAvatarViews.forEach { it.bind(cachedAvatarBitmap, initials) }
                }
            }
        }
    }

    private fun bindThumbnailAsync(iv: ImageView, path: String) {
        val cached = thumbCache.get(path)
        if (cached != null && !cached.isRecycled) {
            iv.setImageBitmap(cached)
            return
        }
        iv.tag = path
        iv.setImageDrawable(null)
        imageExecutor.execute {
            val bmp = HomeworkRepository.loadThumbnail(path)
            if (bmp != null) {
                thumbCache.put(path, bmp)
                liveHandler.post {
                    if (!isDestroyed && !isFinishing && iv.tag == path) {
                        iv.setImageBitmap(bmp)
                    }
                }
            }
        }
    }

    private fun drawLineIcon(
        kind: String,
        colorHex: String,
        sizeDp: Int = 22,
        badgeCount: Int = 0
    ): android.graphics.drawable.BitmapDrawable {

        val px = dp(sizeDp).coerceAtLeast(16)
        val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(bmp)
        val s = px / 24f
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor(colorHex)
            style = Paint.Style.STROKE
            strokeWidth = 2.0f * s
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor(colorHex)
            style = Paint.Style.FILL
        }
        when (kind) {
            "friends" -> {
                // Основной силуэт
                c.drawCircle(9.5f * s, 8.2f * s, 3.0f * s, stroke)
                c.drawArc(android.graphics.RectF(4.0f * s, 13.0f * s, 15.0f * s, 22.5f * s), 185f, 170f, false, stroke)
                // Второй силуэт справа
                c.drawCircle(16.6f * s, 9.2f * s, 2.3f * s, stroke)
                c.drawArc(android.graphics.RectF(13.2f * s, 13.8f * s, 20.5f * s, 21.5f * s), 215f, 130f, false, stroke)
            }
            "lessons" -> {
                c.drawRoundRect(android.graphics.RectF(3.5f * s, 5.5f * s, 20.5f * s, 20.5f * s), 3f * s, 3f * s, stroke)
                c.drawLine(8f * s, 3.5f * s, 8f * s, 7.2f * s, stroke)
                c.drawLine(16f * s, 3.5f * s, 16f * s, 7.2f * s, stroke)
                c.drawLine(3.8f * s, 10f * s, 20.2f * s, 10f * s, stroke)
                c.drawCircle(8.5f * s, 14.2f * s, 1.1f * s, fill)
                c.drawCircle(12f * s, 14.2f * s, 1.1f * s, fill)
                c.drawCircle(15.5f * s, 14.2f * s, 1.1f * s, fill)
            }
            "homework" -> {
                c.drawRoundRect(android.graphics.RectF(4.5f * s, 3.5f * s, 19.5f * s, 20.5f * s), 2.8f * s, 2.8f * s, stroke)
                c.drawLine(8.2f * s, 9f * s, 15.8f * s, 9f * s, stroke)
                c.drawLine(8.2f * s, 13f * s, 15.8f * s, 13f * s, stroke)
                c.drawLine(8.2f * s, 16.8f * s, 12.6f * s, 16.8f * s, stroke)
            }
            "grades" -> {
                c.drawLine(4f * s, 19.5f * s, 20f * s, 19.5f * s, stroke)
                c.drawLine(7f * s, 19.5f * s, 7f * s, 12.5f * s, stroke)
                c.drawLine(12f * s, 19.5f * s, 12f * s, 6.5f * s, stroke)
                c.drawLine(17f * s, 19.5f * s, 17f * s, 10f * s, stroke)
            }
            "settings" -> {
                c.drawCircle(12f * s, 12f * s, 3.4f * s, stroke)
                c.drawCircle(12f * s, 12f * s, 7.2f * s, stroke)
                for (a in 0 until 8) {
                    val rad = Math.toRadians(a * 45.0)
                    val x1 = (12.0 + Math.cos(rad) * 7.2).toFloat() * s
                    val y1 = (12.0 + Math.sin(rad) * 7.2).toFloat() * s
                    val x2 = (12.0 + Math.cos(rad) * 9.5).toFloat() * s
                    val y2 = (12.0 + Math.sin(rad) * 9.5).toFloat() * s
                    c.drawLine(x1, y1, x2, y2, stroke)
                }
            }
        }

        if (badgeCount > 0) {
            val badgeBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor(appTheme.dangerText)
                style = Paint.Style.FILL
            }
            val badgeText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textAlign = Paint.Align.CENTER
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textSize = if (badgeCount > 9) 7.4f * s else 8.6f * s
            }
            val bx = 18.8f * s
            val by = 5.4f * s
            val br = 5.1f * s
            c.drawCircle(bx, by, br, badgeBg)
            val label = if (badgeCount > 9) "9+" else badgeCount.toString()
            val fm = badgeText.fontMetrics
            c.drawText(label, bx, by - (fm.ascent + fm.descent) / 2f, badgeText)
        }

        return android.graphics.drawable.BitmapDrawable(resources, bmp).apply {
            setBounds(0, 0, px, px)
        }
    }

    private fun createTopFriendsButton(): FrameLayout {
        val btn = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(36), dp(36)).apply { marginStart = dp(8) }
            background = roundedBg(appTheme.bgSurface, appTheme.borderStrong, 18)
            enablePressFeedback(0.92f)
            contentDescription = "Друзья"
            setOnClickListener {
                it.hapticTap()
                openFriendsScreen()
            }
        }
        val icon = ImageView(this).apply {
            setImageDrawable(drawLineIcon("friends", appTheme.textPrimary, 19))
            scaleType = ImageView.ScaleType.CENTER_INSIDE
        }
        btn.addView(icon, FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER))

        val badge = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor(appTheme.dangerText))
            }
            visibility = if (FriendsRepository.getIncomingCountHint(this@MainActivity) > 0) View.VISIBLE else View.GONE
        }
        btn.addView(badge, FrameLayout.LayoutParams(dp(8), dp(8), Gravity.TOP or Gravity.END).apply {
            topMargin = dp(4)
            marginEnd = dp(4)
        })
        headerFriendsBadges.add(badge)
        return btn
    }

    private fun refreshFriendsBadges(count: Int) {
        val vis = if (count > 0) View.VISIBLE else View.GONE
        headerFriendsBadges.forEach { it.visibility = vis }
    }

    private fun isFriendsVisible(): Boolean = friendsScroll?.visibility == View.VISIBLE

    private fun ensureFriendsScroll(): ScrollView {
        friendsScroll?.let { return it }
        return buildFriendsScreen().also {
            it.visibility = View.GONE
            friendsScroll = it
            contentFrame.addView(
                it,
                FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
            )
        }
    }

    private fun openFriendsScreen() {
        hideAllScreens()
        bottomNavBar.visibility = View.GONE
        val f = ensureFriendsScroll()
        f.visibility = View.VISIBLE
        refreshFriendsUi()
        animateViewIn(f, translateYDp = 16f, durationMs = 220L)
    }

    private fun closeFriendsScreen() {
        friendsScroll?.visibility = View.GONE
        bottomNavBar.visibility = View.VISIBLE
        switchTab(currentTab)
        animateViewIn(ensureTabScroll(currentTab), translateYDp = 8f, durationMs = 200L)
    }

    private fun buildFriendsScreen(): ScrollView {
        val scroll = ScrollView(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(30))
        }
        scroll.addView(root)

        val topBar = horizontalRow().apply { layoutParams = lpMatchWrap(bottomDp = 12) }
        topBar.addView(
            compactButton("← Назад", appTheme.textPrimary, appTheme.bgSurface, appTheme.borderStrong, 10, 13f, false, 10, 8) {
                closeFriendsScreen()
            }.apply {
                maxLines = 1
                layoutParams = lpWrap(endDp = 8)
            }
        )
        topBar.addView(TextView(this).apply {
            text = "Друзья"
            textSize = 19f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor(appTheme.textPrimary))
            layoutParams = lpWeight(1f, 8)
        })
        root.addView(topBar)

        friendsContentContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(friendsContentContainer)
        return scroll
    }

    private fun refreshFriendsUi() {
        if (friendsScroll == null || !::friendsContentContainer.isInitialized) return
        val snap = getSnapshotCached()
        val syncData = snap?.let {
            ProfileAnalyticsEngine.buildSyncData(this, it, getAllHomeworkCached())
        }
        FriendsUi.render(
            context = this,
            container = friendsContentContainer,
            syncData = syncData,
            localHomeworks = getAllHomeworkCached(),
            onHomeworkImported = { hw ->
                HomeworkRepository.upsert(this, hw)
                onHomeworkChanged()
            },
            onBadgeCountChanged = { count -> refreshFriendsBadges(count) }
        )
    }

    private fun createTopAvatarButton(): ProfileAvatarView {
        val initials = ProfileAvatarHelper.extractInitials(getSnapshotCached()?.profile?.studentName)
        val avatar = ProfileAvatarView(this, sizeDp = 36, showEditBadge = false).apply {
            layoutParams = LinearLayout.LayoutParams(dp(36), dp(36)).apply { marginStart = dp(8) }
            bind(cachedAvatarBitmap, initials)
            enablePressFeedback(0.92f)
            setOnClickListener {
                it.hapticTap()
                openProfileScreen()
            }
            setOnLongClickListener {
                openAvatarPickerDialog()
                true
            }
        }
        headerAvatarViews.add(avatar)
        if (!avatarBitmapLoaded) loadAvatarBitmapAsync()
        return avatar
    }

    private fun buildFloatingTopActions(): LinearLayout {
        val capsule = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundedBg(appTheme.bgCardElevated, appTheme.borderStrong, 22)
            setPadding(dp(5), dp(4), dp(5), dp(4))
            elevation = dp(6).toFloat()
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.END
            ).apply {
                topMargin = dp(12)
                marginEnd = dp(14)
            }
        }
        capsule.addView(createTopFriendsButton().apply {
            layoutParams = LinearLayout.LayoutParams(dp(36), dp(36))
        })
        capsule.addView(createTopAvatarButton().apply {
            layoutParams = LinearLayout.LayoutParams(dp(36), dp(36)).apply { marginStart = dp(6) }
        })
        return capsule
    }

    private fun refreshAvatarViews() {
        val initials = ProfileAvatarHelper.extractInitials(getSnapshotCached()?.profile?.studentName)
        headerAvatarViews.forEach { it.bind(cachedAvatarBitmap, initials) }
        if (!avatarBitmapLoaded) loadAvatarBitmapAsync()
    }

    private fun dayShortRu(day: DayOfWeek): String = when (day) {
        DayOfWeek.MONDAY -> "Пн"
        DayOfWeek.TUESDAY -> "Вт"
        DayOfWeek.WEDNESDAY -> "Ср"
        DayOfWeek.THURSDAY -> "Чт"
        DayOfWeek.FRIDAY -> "Пт"
        DayOfWeek.SATURDAY -> "Сб"
        DayOfWeek.SUNDAY -> "Вс"
    }

    private fun markPaletteFor(value: String): Triple<String, String, String> = when {
        value.startsWith("5") -> Triple(appTheme.successText, appTheme.successBg, appTheme.successBorder)
        value.startsWith("4") -> Triple(appTheme.infoText, appTheme.infoBg, appTheme.infoBorder)
        value.startsWith("3") -> Triple(appTheme.warnText, appTheme.warnBg, appTheme.warnBorder)
        value.startsWith("2") || value.startsWith("1") -> Triple(appTheme.dangerText, appTheme.dangerBg, appTheme.dangerBorder)
        else -> Triple(appTheme.textSecondary, appTheme.bgSurface, appTheme.border)
    }

    private fun markPaletteForNum(num: Int?, selected: Boolean = false): Triple<String, String, String> {
        val base = when (num) {
            5 -> Triple(appTheme.successText, appTheme.successBg, appTheme.successBorder)
            4 -> Triple(appTheme.infoText, appTheme.infoBg, appTheme.infoBorder)
            3 -> Triple(appTheme.warnText, appTheme.warnBg, appTheme.warnBorder)
            2, 1 -> Triple(appTheme.dangerText, appTheme.dangerBg, appTheme.dangerBorder)
            else -> Triple(appTheme.textMuted, appTheme.bgSurfaceDeep, appTheme.border)
        }
        return if (selected) Triple(base.first, base.second, appTheme.textPrimary) else base
    }

    // =========================================================================
    // ЖИЗНЕННЫЙ ЦИКЛ И СМЕНА ТЕМЫ ПРИЛОЖЕНИЯ
    // =========================================================================

    private fun buildStartupSplashOverlay(): FrameLayout = FrameLayout(this).apply {
        setBackgroundColor(Color.parseColor(appTheme.bgMain))
        isClickable = true
        isFocusable = true

        val box = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(24), dp(24), dp(24), dp(24))
        }

        val iconCard = FrameLayout(this@MainActivity).apply {
            background = roundedBg(appTheme.bgCard, appTheme.borderStrong, radiusDp = 24, strokeDp = 1)
            setPadding(dp(10), dp(10), dp(10), dp(10))
        }
        val iconView = ImageView(this@MainActivity).apply {
            setImageResource(R.mipmap.ic_launcher_round)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        iconCard.addView(iconView, FrameLayout.LayoutParams(dp(64), dp(64)))
        box.addView(iconCard, LinearLayout.LayoutParams(dp(84), dp(84)))

        val titleText = TextView(this@MainActivity).apply {
            text = getString(R.string.app_name).ifBlank { "Дневник" }
            textSize = 21f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor(appTheme.textPrimary))
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(16) }
        }
        box.addView(titleText)

        val subtitleText = TextView(this@MainActivity).apply {
            text = "Загружаем расписание и оценки..."
            textSize = 13f
            setTextColor(Color.parseColor(appTheme.textSecondary))
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6) }
        }
        box.addView(subtitleText)

        val loader = android.widget.ProgressBar(this@MainActivity).apply {
            isIndeterminate = true
            indeterminateTintList = ColorStateList.valueOf(Color.parseColor(appTheme.accent))
            layoutParams = LinearLayout.LayoutParams(dp(28), dp(28)).apply {
                topMargin = dp(20)
            }
        }
        box.addView(loader)

        addView(
            box,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = ScheduleRepository.getSettings(this)
        appTheme = AppThemeManager.getTheme(this)
        pendingCameraFilePath = savedInstanceState?.getString("cam_path")
        pendingAvatarCameraFilePath = savedInstanceState?.getString("avatar_cam_path")

        window.setBackgroundDrawable(ColorDrawable(Color.parseColor(appTheme.bgMain)))
        applySystemBarsTheme(appTheme)

        val splashOverlay = buildStartupSplashOverlay()
        setContentView(splashOverlay)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT
            ) {
                if (!isUiBuilt) {
                    finish()
                    return@registerOnBackInvokedCallback
                }
                when {
                    isFriendsVisible() -> closeFriendsScreen()
                    isProfileVisible() -> closeProfileScreen()
                    isEditorVisible() -> closeEditorScreen()
                    currentTab != Tab.LESSONS -> switchTab(Tab.LESSONS)
                    else -> finish()
                }
            }
        }

        splashOverlay.post {
            if (isFinishing || isDestroyed) return@post

            buildUiHierarchy(fadeReveal = false)
            isUiBuilt = true

            val contentParent = rootMainContainer.parent as? ViewGroup
            if (animationsOn() && contentParent != null) {
                contentParent.addView(
                    splashOverlay,
                    ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                )
                splashOverlay.animate()
                    .alpha(0f)
                    .setDuration(220L)
                    .setInterpolator(DecelerateInterpolator())
                    .withEndAction { contentParent.removeView(splashOverlay) }
                    .start()
            }

            FriendsRepository.checkIncomingInBackground(this) { count ->
                refreshFriendsBadges(count)
            }
            ScheduleRepository.cleanupExpiredQuickNotes(this)
            val now = LocalDateTime.now()
            lastMinuteKey = now.hour * 60 + now.minute
            liveHandler.removeCallbacks(liveTicker)
            liveHandler.postDelayed(liveTicker, 1000L)

            ensureDnevnikNotificationPermission()
            handleNotificationIntent(intent)
            if (!isSyncingDnevnik && DnevnikRepository.shouldAutoSync(this, 5)) {
                syncDnevnik(null, silent = true)
            }

            liveHandler.post {
                if (!isFinishing && !isDestroyed) {
                    DnevnikSyncJobService.schedule(this)
                    LessonWidgetProvider.updateAllWidgets(this)
                    LessonWidgetProvider.scheduleNextUpdate(this)
                }
            }
        }
    }

    private fun isEditorVisible(): Boolean = editorScroll?.visibility == View.VISIBLE
    private fun isProfileVisible(): Boolean = profileScroll?.visibility == View.VISIBLE
    private fun isPreviewCardVisible(): Boolean =
        currentTab == Tab.SETTINGS &&
                currentSettingsSubTab == SettingsSubTab.WIDGET &&
                !isEditorVisible() &&
                !isProfileVisible() &&
                settingsScroll != null &&
                ::previewCard.isInitialized

    @Suppress("DEPRECATION")
    private fun applySystemBarsTheme(theme: AppTheme) {
        val decor = window.decorView
        window.statusBarColor = Color.parseColor(theme.bgMain)
        window.navigationBarColor = Color.parseColor(theme.bgNavBar)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                    WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            val controller = decor.windowInsetsController ?: window.insetsController
            controller?.setSystemBarsAppearance(if (theme.isLight) mask else 0, mask)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            var flags = decor.systemUiVisibility
            val lightMask = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            flags = if (theme.isLight) (flags or lightMask) else (flags and lightMask.inv())
            decor.systemUiVisibility = flags
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            var flags = decor.systemUiVisibility
            flags = if (theme.isLight) (flags or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR)
            else (flags and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR.inv())
            decor.systemUiVisibility = flags
        }
    }

    private fun ensureTabScroll(tab: Tab): ScrollView {
        val existing = when (tab) {
            Tab.LESSONS -> lessonsScroll
            Tab.HOMEWORK -> homeworkScroll
            Tab.GRADES -> gradesScroll
            Tab.SETTINGS -> settingsScroll
        }
        if (existing != null) return existing
        val created = when (tab) {
            Tab.LESSONS -> buildLessonsTab().also { lessonsScroll = it; lessonsTabDirty = true; sliderChipsDirty = true }
            Tab.HOMEWORK -> buildHomeworkTab().also { homeworkScroll = it; homeworkTabDirty = true }
            Tab.GRADES -> buildGradesTab().also { gradesScroll = it; gradesTabDirty = true }
            Tab.SETTINGS -> buildSettingsTab().also { settingsScroll = it; previewCardDirty = true }
        }
        created.visibility = View.GONE
        contentFrame.addView(
            created,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )
        if (::floatingTopActions.isInitialized) floatingTopActions.bringToFront()
        return created
    }

    private fun ensureEditorScroll(): ScrollView {
        editorScroll?.let { return it }
        return buildEditorScreen().also {
            it.visibility = View.GONE
            editorScroll = it
            contentFrame.addView(
                it,
                FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
            )
        }
    }

    private fun ensureProfileScroll(): ScrollView {
        profileScroll?.let { return it }
        return buildProfileScreen().also {
            it.visibility = View.GONE
            profileScroll = it
            contentFrame.addView(
                it,
                FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
            )
        }
    }

    private fun buildUiHierarchy(fadeReveal: Boolean, restoreSettingsScrollY: Int = 0) {
        appTheme = AppThemeManager.getTheme(this)

        headerFriendsBadges.clear()
        friendsScroll = null

        headerAvatarViews.clear()
        appThemeCards.clear()
        vibMinButtons.clear()
        themeButtons.clear()
        alphaButtons.clear()
        dayButtons.clear()
        dayChipHolders.clear()
        cachedSliderWindow = null
        lastSelectedChipDate = null
        sliderChipsDirty = true
        btnRestoreAutoDay = null

        lessonsScroll = null
        homeworkScroll = null
        gradesScroll = null
        settingsScroll = null
        editorScroll = null
        profileScroll = null
        lessonsTabDirty = true
        homeworkTabDirty = true
        gradesTabDirty = true
        previewCardDirty = true

        rootMainContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor(appTheme.bgMain))
        }
        contentFrame = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        floatingTopActions = buildFloatingTopActions()
        contentFrame.addView(floatingTopActions)

        bottomNavBar = buildBottomNavBar()
        rootMainContainer.addView(contentFrame)
        rootMainContainer.addView(bottomNavBar)

        rootMainContainer.setOnApplyWindowInsetsListener { view, insets ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val bars = insets.getInsets(WindowInsets.Type.systemBars())
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            } else {
                @Suppress("DEPRECATION")
                view.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop, insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
            }
            insets
        }

        setContentView(rootMainContainer)
        applySystemBarsTheme(appTheme)

        ensureTabScroll(currentTab).visibility = View.VISIBLE
        floatingTopActions.visibility = View.VISIBLE
        floatingTopActions.bringToFront()
        refreshAllUi()

        if (restoreSettingsScrollY > 0) {
            settingsScroll?.post { settingsScroll?.scrollTo(0, restoreSettingsScrollY) }
        }
        if (fadeReveal && animationsOn()) {
            rootMainContainer.alpha = 0f
            rootMainContainer.animate().alpha(1f).setDuration(210L).setInterpolator(DecelerateInterpolator()).start()
        }
    }

    private fun applyAppThemeAndRebuild(newTheme: AppTheme) {
        if (newTheme == appTheme) return
        val savedScrollY = settingsScroll?.scrollY ?: 0
        AppThemeManager.setTheme(this, newTheme)
        buildUiHierarchy(fadeReveal = true, restoreSettingsScrollY = savedScrollY)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("cam_path", pendingCameraFilePath)
        outState.putString("avatar_cam_path", pendingAvatarCameraFilePath)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (isUiBuilt) handleNotificationIntent(intent)
    }

    private fun handleNotificationIntent(intent: Intent?) {
        when (intent?.getStringExtra("open_tab")) {
            "homework" -> switchTab(Tab.HOMEWORK)
            "grades" -> switchTab(Tab.GRADES)
            "profile" -> openProfileScreen()
            "settings" -> switchTab(Tab.SETTINGS)
        }
    }

    private fun ensureDnevnikNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            DnevnikRepository.isLoggedIn(this) &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_DNEVNIK_NOTIF)
        }
    }

    override fun onResume() {
        super.onResume()
        if (!isUiBuilt) return
        FriendsRepository.checkIncomingInBackground(this) { count ->
            refreshFriendsBadges(count)
        }
        ScheduleRepository.cleanupExpiredQuickNotes(this)
        invalidateDnevnikSnapshotCache()
        invalidateScheduleCaches()
        invalidateHomeworkCaches(forceLifecycleCheck = true)
        gradesTabDirty = true

        val now = LocalDateTime.now()
        lastMinuteKey = now.hour * 60 + now.minute
        when {
            isProfileVisible() -> refreshProfileUi()
            isEditorVisible() -> refreshEditorUi(animateCards = false)
            else -> refreshVisibleTabOnly(scrollChipIntoView = true)
        }
        updateHomeworkNavBadge()
        refreshAvatarViews()
        if (isPreviewCardVisible()) updateLivePreviewCard(now)
        liveHandler.removeCallbacks(liveTicker)
        liveHandler.postDelayed(liveTicker, 1000L)

        if (!isSyncingDnevnik && DnevnikRepository.shouldAutoSync(this, 5)) {
            syncDnevnik(null, silent = true)
        }
    }

    override fun onPause() {
        super.onPause()
        liveHandler.removeCallbacks(liveTicker)
    }

    override fun onDestroy() {
        liveHandler.removeCallbacks(liveTicker)
        imageExecutor.shutdownNow()
        super.onDestroy()
    }

    @SuppressLint("GestureBackNavigation")
    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (!isUiBuilt) {
            super.onBackPressed()
            return
        }
        when {
            isFriendsVisible() -> closeFriendsScreen()
            isProfileVisible() -> closeProfileScreen()
            isEditorVisible() -> closeEditorScreen()
            currentTab != Tab.LESSONS -> switchTab(Tab.LESSONS)
            else -> super.onBackPressed()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        val granted = grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED
        when (requestCode) {
            REQ_POST_NOTIF -> if (granted) {
                updateSettings(settings.copy(lockscreenNotif = true))
            } else {
                if (::switchLockscreen.isInitialized) switchLockscreen.isChecked = false
                updateSettings(settings.copy(lockscreenNotif = false))
                Toast.makeText(this, "Разрешите уведомления в настройках", Toast.LENGTH_SHORT).show()
            }
            REQ_EVENING_NOTIF -> if (granted) {
                NotificationHelper.setEveningReminderEnabled(this, true)
                if (::eveningHwTimeRow.isInitialized) eveningHwTimeRow.visibility = View.VISIBLE
            } else {
                if (::switchEveningHw.isInitialized) switchEveningHw.isChecked = false
                NotificationHelper.setEveningReminderEnabled(this, false)
                if (::eveningHwTimeRow.isInitialized) eveningHwTimeRow.visibility = View.GONE
                Toast.makeText(this, "Разрешите уведомления в настройках", Toast.LENGTH_SHORT).show()
            }
        }
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)

        if (requestCode == REQ_WEB_FILE_CHOOSER) {
            val callback = pendingWebFileCallback
            pendingWebFileCallback = null
            if (callback != null) {
                if (resultCode != RESULT_OK || data == null) {
                    callback.onReceiveValue(null)
                } else {
                    val uris = mutableListOf<Uri>()
                    val clip = data.clipData
                    if (clip != null) {
                        for (i in 0 until clip.itemCount) clip.getItemAt(i).uri?.let { uris.add(it) }
                    } else data.data?.let { uris.add(it) }
                    callback.onReceiveValue(if (uris.isEmpty()) null else uris.toTypedArray())
                }
            }
            return
        }

        if (resultCode != RESULT_OK) return
        when (requestCode) {
            REQ_PICK_GALLERY -> {
                val clip = data?.clipData
                if (clip != null) {
                    for (i in 0 until clip.itemCount) HomeworkRepository.importPhotoFromUri(this, clip.getItemAt(i).uri)?.let { dialogPhotos.add(it) }
                } else data?.data?.let { uri -> HomeworkRepository.importPhotoFromUri(this, uri)?.let { dialogPhotos.add(it) } }
                refreshDialogPhotosStrip()
            }
            REQ_TAKE_PHOTO -> {
                val path = pendingCameraFilePath ?: return
                HomeworkRepository.importPhotoFromFile(this, File(path))?.let { dialogPhotos.add(it) }
                pendingCameraFilePath = null
                refreshDialogPhotosStrip()
            }
            REQ_PICK_FILES -> {
                val clip = data?.clipData
                var added = 0
                if (clip != null) {
                    for (i in 0 until clip.itemCount) HomeworkRepository.importFileFromUri(this, clip.getItemAt(i).uri)?.let {
                        dialogFiles.add(it); added++
                    }
                } else data?.data?.let { uri ->
                    HomeworkRepository.importFileFromUri(this, uri)?.let { dialogFiles.add(it); added++ }
                }
                if (added > 0) refreshDialogFilesContainer()
                else Toast.makeText(this, "Не удалось прикрепить файл", Toast.LENGTH_SHORT).show()
            }
            REQ_PICK_AVATAR -> {
                val uri = data?.data ?: return
                if (ProfileAvatarHelper.importAvatarFromUri(this, uri)) {
                    invalidateAvatarCache()
                    refreshAvatarViews()
                    if (isProfileVisible()) refreshProfileUi()
                    Toast.makeText(this, "Фото профиля обновлено", Toast.LENGTH_SHORT).show()
                } else Toast.makeText(this, "Не удалось загрузить фото", Toast.LENGTH_SHORT).show()
            }
            REQ_TAKE_AVATAR -> {
                val path = pendingAvatarCameraFilePath ?: return
                pendingAvatarCameraFilePath = null
                if (ProfileAvatarHelper.importAvatarFromFile(this, File(path))) {
                    invalidateAvatarCache()
                    refreshAvatarViews()
                    if (isProfileVisible()) refreshProfileUi()
                    Toast.makeText(this, "Фото профиля обновлено", Toast.LENGTH_SHORT).show()
                } else Toast.makeText(this, "Не удалось сохранить фото", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // =========================================================================
    // НАВИГАЦИЯ И ЛИЧНЫЙ КАБИНЕТ
    // =========================================================================

    private fun buildBottomNavBar(): LinearLayout {
        val bar = horizontalRow().apply {
            setBackgroundColor(Color.parseColor(appTheme.bgNavBar))
            setPadding(dp(10), dp(8), dp(10), dp(10))
            layoutParams = lpMatchWrap()
        }

        fun navBtn(label: String, tab: Tab, endMarginDp: Int): Button = Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 12f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            minHeight = 0
            minimumHeight = 0
            minWidth = 0
            minimumWidth = 0
            gravity = Gravity.CENTER
            setPadding(dp(4), dp(10), dp(4), dp(10))
            layoutParams = lpWeight(1f, endMarginDp)
            enablePressFeedback(0.95f)
            setOnClickListener {
                it.hapticTap()
                switchTab(tab)
            }
        }

        navBtnLessons = navBtn("", Tab.LESSONS, 6).apply { contentDescription = "Уроки" }
        navBtnHomework = navBtn("", Tab.HOMEWORK, 6).apply { contentDescription = "Домашка" }
        navBtnGrades = navBtn("", Tab.GRADES, 6).apply { contentDescription = "Оценки" }
        navBtnSettings = navBtn("", Tab.SETTINGS, 0).apply { contentDescription = "Настройки" }

        bar.addView(navBtnLessons)
        bar.addView(navBtnHomework)
        bar.addView(navBtnGrades)
        bar.addView(navBtnSettings)
        return bar
    }

    private fun hideAllScreens() {
        friendsScroll?.visibility = View.GONE
        lessonsScroll?.visibility = View.GONE
        homeworkScroll?.visibility = View.GONE
        gradesScroll?.visibility = View.GONE
        settingsScroll?.visibility = View.GONE
        editorScroll?.visibility = View.GONE
        profileScroll?.visibility = View.GONE
        if (::floatingTopActions.isInitialized) floatingTopActions.visibility = View.GONE
    }

    private fun switchTab(tab: Tab) {
        val prevTab = currentTab
        currentTab = tab
        hideAllScreens()
        bottomNavBar.visibility = View.VISIBLE
        if (::floatingTopActions.isInitialized) {
            floatingTopActions.visibility = View.VISIBLE
            floatingTopActions.bringToFront()
        }
        val targetScroll = ensureTabScroll(tab)
        targetScroll.visibility = View.VISIBLE
        refreshNavBarSelection()
        refreshVisibleTabOnly(scrollChipIntoView = (tab == Tab.LESSONS))
        if (isPreviewCardVisible()) updateLivePreviewCard()
        if (prevTab != tab) {
            val dir = if (tab.ordinal > prevTab.ordinal) 14f else -14f
            animateViewIn(targetScroll, translateXDp = dir, translateYDp = 0f, durationMs = 200L)
        }
    }

    private fun openEditorScreen() {
        hideAllScreens()
        bottomNavBar.visibility = View.GONE
        val editor = ensureEditorScroll()
        editor.visibility = View.VISIBLE
        refreshEditorUi(animateCards = true)
        animateViewIn(editor, translateXDp = 18f, translateYDp = 0f, durationMs = 220L)
    }

    private fun closeEditorScreen() {
        editorScroll?.visibility = View.GONE
        bottomNavBar.visibility = View.VISIBLE
        switchTab(currentTab)
        animateViewIn(ensureTabScroll(currentTab), translateXDp = -14f, translateYDp = 0f, durationMs = 200L)
    }

    private fun openProfileScreen() {
        hideAllScreens()
        bottomNavBar.visibility = View.GONE
        val profile = ensureProfileScroll()
        profile.visibility = View.VISIBLE
        refreshProfileUi()
        animateViewIn(profile, translateYDp = 16f, durationMs = 220L)
    }

    private fun closeProfileScreen() {
        profileScroll?.visibility = View.GONE
        bottomNavBar.visibility = View.VISIBLE
        switchTab(currentTab)
        animateViewIn(ensureTabScroll(currentTab), translateYDp = 8f, durationMs = 200L)
    }

    private fun buildProfileScreen(): ScrollView {
        val scroll = ScrollView(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(30))
        }
        scroll.addView(root)

        val topBar = horizontalRow().apply { layoutParams = lpMatchWrap(bottomDp = 12) }
        topBar.addView(
            compactButton("← Назад", appTheme.textPrimary, appTheme.bgSurface, appTheme.borderStrong, 10, 13f, false, 10, 8) {
                closeProfileScreen()
            }.apply {
                maxLines = 1
                layoutParams = lpWrap(endDp = 8)
            }
        )
        topBar.addView(TextView(this).apply {
            text = "Личный кабинет"
            textSize = 18.5f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor(appTheme.textPrimary))
            layoutParams = lpWeight(1f, 8)
        })
        topBar.addView(
            compactButton("Фото", appTheme.infoText, appTheme.infoBg, appTheme.infoBorder, 10, 12.5f, true, 10, 7) {
                openAvatarPickerDialog()

            }.apply { maxLines = 1 }
        )
        root.addView(topBar)

        profileContentContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(profileContentContainer)
        return scroll
    }

    private fun refreshProfileUi() {
        if (profileScroll == null || !::profileContentContainer.isInitialized) return
        val snap = getSnapshotCached()
        if (snap != null) ProfileAnalyticsEngine.cachePeriodSnapshot(this, snap)
        val homeworks = getAllHomeworkCached()
        ProfileAnalyticsEngine.buildScreenContent(
            context = this,
            container = profileContentContainer,
            snap = snap,
            homeworks = homeworks,
            selectedChartSubjectId = selectedProfileChartSubjectId,
            onSelectChartSubject = { newId ->
                selectedProfileChartSubjectId = newId
                refreshProfileUi()
            },
            onOpenSubjectCalculator = { subj -> openGradeCalculatorDialog(subj) },
            onOpenHomeworkTab = { switchTab(Tab.HOMEWORK) },
            onSyncPeriodClick = { periodId -> selectDnevnikPeriod(periodId) },
            onSyncOrLoginClick = { startDnevnikLoginOrSync() },
            onEditAvatarClick = { openAvatarPickerDialog() }
        )
    }

    @Suppress("DEPRECATION")
    private fun openAvatarPickerDialog() {
        val hasCustom = ProfileAvatarHelper.hasCustomAvatar(this)
        val options = if (hasCustom) arrayOf("Выбрать из галереи", "Сделать фото", "Сбросить фото")
        else arrayOf("Выбрать из галереи", "Сделать фото")
        themedAlert()
            .setTitle("Фото профиля")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> runCatching {
                        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                            addCategory(Intent.CATEGORY_OPENABLE)
                            type = "image/*"
                        }, REQ_PICK_AVATAR)
                    }.onFailure { Toast.makeText(this, "Не удалось открыть галерею", Toast.LENGTH_SHORT).show() }
                    1 -> {
                        val tempFile = ProfileAvatarHelper.createTempCameraFile(this)
                        pendingAvatarCameraFilePath = tempFile.absolutePath
                        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", tempFile)
                        runCatching {
                            startActivityForResult(Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
                                putExtra(MediaStore.EXTRA_OUTPUT, uri)
                                addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }, REQ_TAKE_AVATAR)
                        }.onFailure { Toast.makeText(this, "Не удалось открыть камеру", Toast.LENGTH_SHORT).show() }
                    }
                    2 -> {
                        ProfileAvatarHelper.clearAvatar(this)
                        invalidateAvatarCache()
                        FriendsRepository.invalidateAvatarCache(this)
                        refreshAvatarViews()
                        if (isProfileVisible()) refreshProfileUi()
                        Toast.makeText(this, "Фото профиля сброшено", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    // =========================================================================
    // СИНХРОНИЗАЦИЯ ДНЕВНИК.РУ
    // =========================================================================

    private fun startDnevnikLoginOrSync() {
        if (isSyncingDnevnik) return
        if (DnevnikRepository.isLoggedIn(this)) syncDnevnik(null)
        else DnevnikLoginDialog.show(this) {
            ensureDnevnikNotificationPermission()
            syncDnevnik(null)
        }
    }

    private fun selectDnevnikPeriod(rawPeriodId: String) {
        val forceRefresh = rawPeriodId.startsWith("refresh:")
        val periodId = rawPeriodId.removePrefix("refresh:")
        if (periodId.isBlank()) return

        if (!forceRefresh && DnevnikRepository.isPeriodCached(this, periodId)) {
            val cached = DnevnikRepository.switchToCachedPeriod(this, periodId)
            if (cached != null) {
                invalidateDnevnikSnapshotCache()
                gradesTabDirty = true
                ProfileAnalyticsEngine.cachePeriodSnapshot(this, cached)
                refreshAllUi()
                val title = cached.profile.periods.firstOrNull { it.id == periodId }?.name ?: "Период"
                Toast.makeText(this, "Открыт период: $title", Toast.LENGTH_SHORT).show()
                return
            }
        }

        if (isSyncingDnevnik) return
        isSyncingDnevnik = true
        refreshDnevnikActionButtons()
        Toast.makeText(this, "Загружаю оценки за период...", Toast.LENGTH_SHORT).show()

        DnevnikRepository.fetchPeriodSnapshotAsync(this, periodId) { result ->
            isSyncingDnevnik = false
            when (result) {
                is DnevnikSyncResult.Success -> {
                    invalidateDnevnikSnapshotCache()
                    gradesTabDirty = true
                    ProfileAnalyticsEngine.cachePeriodSnapshot(this, result.snapshot)
                    refreshAllUi()
                    val title = result.snapshot.profile.periods.firstOrNull { it.id == periodId }?.name ?: "Период"
                    Toast.makeText(this, "Загружен период: $title (${result.snapshot.subjects.size} предм.)", Toast.LENGTH_SHORT).show()
                }
                is DnevnikSyncResult.NeedReauth -> {
                    refreshDnevnikActionButtons()
                    Toast.makeText(this, result.reason, Toast.LENGTH_SHORT).show()
                    DnevnikLoginDialog.show(this) { selectDnevnikPeriod("refresh:$periodId") }
                }
                is DnevnikSyncResult.Error -> {
                    refreshDnevnikActionButtons()
                    Toast.makeText(this, result.message, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun syncDnevnik(periodId: String?, silent: Boolean = false) {
        if (isSyncingDnevnik) return
        isSyncingDnevnik = true
        refreshDnevnikActionButtons()

        DnevnikRepository.syncAsync(this, periodId) { result ->
            isSyncingDnevnik = false
            when (result) {
                is DnevnikSyncResult.Success -> {
                    invalidateDnevnikSnapshotCache()
                    invalidateHomeworkCaches(forceLifecycleCheck = true)
                    if (result.scheduleChanged) invalidateScheduleCaches()
                    gradesTabDirty = true
                    ProfileAnalyticsEngine.cachePeriodSnapshot(this, result.snapshot)
                    val hwAdded = if (result.newHomeworkCount > 0) ", добавлено ДЗ" else ""
                    val corrText = if (result.correctedMarksCount > 0) ", исправлена оценка" else ""
                    val schedChanged = if (result.scheduleChanged) ", расписание обновлено" else ""
                    if (!silent || result.newHomeworkCount > 0 || result.correctedMarksCount > 0 || result.scheduleChanged) {
                        Toast.makeText(this, "Дневник обновлён$corrText$hwAdded$schedChanged", Toast.LENGTH_SHORT).show()
                    }
                    refreshAllUi()
                    if (isProfileVisible()) refreshProfileUi()
                    if (result.scheduleChanged) LessonWidgetProvider.scheduleNextUpdate(this)
                }
                is DnevnikSyncResult.NeedReauth -> {
                    refreshDnevnikActionButtons()
                    if (!silent) {
                        Toast.makeText(this, result.reason, Toast.LENGTH_SHORT).show()
                        DnevnikLoginDialog.show(this) {
                            ensureDnevnikNotificationPermission()
                            syncDnevnik(periodId)
                        }
                    }
                }
                is DnevnikSyncResult.Error -> {
                    refreshDnevnikActionButtons()
                    if (!silent) Toast.makeText(this, result.message, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun confirmDnevnikLogout() {
        themedAlert()
            .setTitle("Отключить Дневник.ру?")
            .setMessage("Сессия и сохранённые оценки будут очищены. Твоя личная домашка и файлы останутся.")
            .setPositiveButton("Выйти") { _, _ ->
                DnevnikRepository.logout(this)
                invalidateDnevnikSnapshotCache()
                invalidateScheduleCaches()
                gradesTabDirty = true
                onHomeworkChanged()
                if (currentTab == Tab.GRADES) refreshGradesUi()
                refreshAvatarViews()
                if (isProfileVisible()) refreshProfileUi()
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    private fun refreshDnevnikActionButtons() {
        val loggedIn = DnevnikRepository.isLoggedIn(this)
        val snap = getSnapshotCached()
        val statusLine = when {
            isSyncingDnevnik -> "Синхронизация с Дневник.ру..."
            !loggedIn -> "Дневник.ру не подключён (вход через Госуслуги)"
            snap != null && snap.lastSyncTimeMs > 0L -> "Дневник.ру • обновл. ${syncFmt.format(Date(snap.lastSyncTimeMs))}"
            else -> "Дневник.ру подключён — нажми «Обновить»"
        }

        if (::hwDnevnikStatusText.isInitialized) {
            hwDnevnikStatusText.text = statusLine
            hwDnevnikSyncBtn.isEnabled = !isSyncingDnevnik
            hwDnevnikSyncBtn.text = when {
                isSyncingDnevnik -> "Загрузка..."
                loggedIn -> "Обновить"
                else -> "Войти через Дневник.ру"
            }
            hwDnevnikLogoutBtn.visibility = if (loggedIn) View.VISIBLE else View.GONE
        }

        if (::gradesSyncStatusText.isInitialized) {
            gradesSyncStatusText.text = statusLine
            gradesSyncBtn.isEnabled = !isSyncingDnevnik
            gradesSyncBtn.text = when {
                isSyncingDnevnik -> "Загрузка..."
                loggedIn -> "Обновить"
                else -> "Войти через Дневник.ру"
            }
            gradesLogoutBtn.visibility = if (loggedIn) View.VISIBLE else View.GONE
        }
    }

    @Suppress("DEPRECATION")
    private fun openDnevnikAssignmentWeb(hw: HomeworkItem) {
        val url = hw.workUrl.ifBlank { DnevnikRepository.URL_HOMEWORK_PAGE }
        DnevnikWorkWebDialog.show(
            activity = this,
            targetUrl = url,
            titleText = hw.subject,
            onPickFiles = { callback, acceptTypes, allowMultiple ->
                pendingWebFileCallback?.onReceiveValue(null)
                pendingWebFileCallback = callback
                val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "*/*"
                    if (!acceptTypes.isNullOrEmpty()) {
                        val validMimes = acceptTypes.filter { it.contains("/") }
                        if (validMimes.size == 1) type = validMimes.first()
                        else if (validMimes.size > 1) putExtra(Intent.EXTRA_MIME_TYPES, validMimes.toTypedArray())
                    }
                    if (allowMultiple) putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                }
                runCatching { startActivityForResult(intent, REQ_WEB_FILE_CHOOSER) }.onFailure {
                    pendingWebFileCallback = null
                    callback.onReceiveValue(null)
                    Toast.makeText(this, "Не удалось открыть выбор файла", Toast.LENGTH_SHORT).show()
                }
            },
            onClosed = { if (DnevnikRepository.isLoggedIn(this)) syncDnevnik(null) }
        )
    }

    // =========================================================================
    // ВКЛАДКА 1: УРОКИ И СЛАЙДЕР ДНЕЙ
    // =========================================================================

    private fun buildLessonsTab(): ScrollView {
        val scroll = ScrollView(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(28))
        }
        scroll.addView(root)

        val topRow = horizontalRow().apply {
            layoutParams = lpMatchWrap(bottomDp = 12)
            setPadding(0, 0, dp(96), 0)
        }
        topRow.addView(TextView(this).apply {
            text = "Уроки"
            textSize = 24f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor(appTheme.textPrimary))
            layoutParams = lpWeight(1f, 8)
        })
        topRow.addView(
            compactButton("Скоп. расписание", appTheme.textSecondary, appTheme.bgSurface, appTheme.border, 10, 12f, false, 10, 7) {
                openCopyTextDialog()
            }.apply { maxLines = 1 }
        )
        root.addView(topRow)

        val sliderCard = cardColumn(appTheme.bgCard, appTheme.border, 16, 10, 10, 12)
        val navHeaderRow = horizontalRow().apply { setPadding(dp(2), 0, dp(2), dp(8)) }
        btnPrevDay = compactButton("‹", appTheme.textPrimary, appTheme.bgSurface, appTheme.borderStrong, 10, 16f, true, 12, 4) {
            shiftSelectedDay(-1)
        }.apply { layoutParams = lpWrap(endDp = 8) }

        upcomingDayTitle = TextView(this).apply {
            textSize = 14.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor(appTheme.textPrimary))
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = lpWeight(1f, 8)
            setOnClickListener { openScheduleDatePicker() }
        }

        btnNextDay = compactButton("›", appTheme.textPrimary, appTheme.bgSurface, appTheme.borderStrong, 10, 16f, true, 12, 4) {
            shiftSelectedDay(1)
        }

        navHeaderRow.addView(btnPrevDay)
        navHeaderRow.addView(upcomingDayTitle)
        navHeaderRow.addView(btnNextDay)
        sliderCard.addView(navHeaderRow)

        dayChipsScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        dayChipsRow = horizontalRow()
        dayChipsScroll.addView(dayChipsRow)
        sliderCard.addView(dayChipsScroll)

        btnNearestDay = compactButton("↩ Вернуться к ближайшему дню", appTheme.accentText, appTheme.accentSoftBg, appTheme.accent, 10, 12f, true, 10, 7) {
            selectUpcomingDay(null)
        }.apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            visibility = View.GONE
            layoutParams = lpMatchWrap(topDp = 8)
        }
        sliderCard.addView(btnNearestDay)
        root.addView(sliderCard)

        upcomingLessonsContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        upcomingSwipeContainer = SwipeDayContainer(this).apply {
            onSwipeNext = { shiftSelectedDay(1, animateDir = 1) }
            onSwipePrev = { shiftSelectedDay(-1, animateDir = -1) }
            addView(upcomingLessonsContainer)
        }
        root.addView(upcomingSwipeContainer)

        root.addView(sectionTitle("Расписание и замены"))
        scheduleStatusText = TextView(this).apply {
            textSize = 12.5f
            setTextColor(Color.parseColor(appTheme.textMuted))
            setPadding(0, 0, 0, dp(8))
        }
        updateScheduleStatusLabel()
        root.addView(scheduleStatusText)

        root.addView(
            compactButton(
                "Редактор расписания и замен на 1 день",
                appTheme.accentText, appTheme.accentSoftBg, appTheme.borderStrong, 14, 14f, true, 16, 13
            ) { openEditorScreen() }.apply { layoutParams = lpMatchWrap(bottomDp = 8) }
        )

        val transferRow = horizontalRow()
        transferRow.addView(
            compactButton("Экспорт кода", appTheme.textSecondary, appTheme.bgCard, appTheme.border, 12, 13f, false, 10, 11) {
                exportSchedule()
            }.apply { layoutParams = lpWeight(1f, 6) }
        )
        transferRow.addView(
            compactButton("Импорт кода", appTheme.textSecondary, appTheme.bgCard, appTheme.border, 12, 13f, false, 10, 11) {
                openImportDialog()
            }.apply { layoutParams = lpWeight(1f, 0) }
        )
        root.addView(transferRow)
        return scroll
    }

    private fun sliderDateWindow(today: LocalDate): Pair<LocalDate, LocalDate> =
        today.minusDays(14) to today.plusDays(20)

    private fun openScheduleDatePicker() {
        val today = LocalDate.now()
        val (minDate, maxDate) = sliderDateWindow(today)
        val current = currentUpcoming?.date ?: today
        val dlg = DatePickerDialog(
            this,
            dialogAlertThemeId(),
            { _, y, m, d ->
                val picked = LocalDate.of(y, m + 1, d).let { dt ->
                    when {
                        dt.isBefore(minDate) -> minDate
                        dt.isAfter(maxDate) -> maxDate
                        else -> dt
                    }
                }
                val defaultDate = getUpcomingDayScheduleCached(LocalDateTime.now()).date
                val dir = if (picked.isAfter(current)) 1 else if (picked.isBefore(current)) -1 else 0
                selectUpcomingDay(if (picked == defaultDate) null else picked, animateDir = dir)
            },
            current.year, current.monthValue - 1, current.dayOfMonth
        )
        val zone = ZoneId.systemDefault()
        dlg.datePicker.minDate = minDate.atStartOfDay(zone).toInstant().toEpochMilli()
        dlg.datePicker.maxDate = maxDate.atStartOfDay(zone).toInstant().toEpochMilli()
        dlg.show()
    }

    private fun selectUpcomingDay(targetDate: LocalDate?, animateDir: Int = 0) {
        selectedLessonsDate = targetDate
        refreshUpcomingLessons(scrollChipIntoView = true, animateDir = animateDir)
    }

    private fun shiftSelectedDay(deltaDays: Int, animateDir: Int = deltaDays) {
        val now = LocalDateTime.now()
        val (minDate, maxDate) = sliderDateWindow(now.toLocalDate())
        val defaultDate = getUpcomingDayScheduleCached(now).date
        val target = (selectedLessonsDate ?: defaultDate).plusDays(deltaDays.toLong())
        if (target.isBefore(minDate) || target.isAfter(maxDate)) return
        selectUpcomingDay(if (target == defaultDate) null else target, animateDir)
    }

    private fun applyDayChipStyle(holder: DayChipHolder, isSelected: Boolean) {
        holder.root.background = when {
            isSelected -> roundedBg(appTheme.accentSoftBg, appTheme.accent, 12, strokeDp = 2)
            holder.isToday -> roundedBg(appTheme.infoBg, appTheme.infoBorder, 12)
            holder.isWeekend -> roundedBg(appTheme.bgSurfaceDeep, appTheme.border, 12)
            else -> roundedBg(appTheme.bgSurface, appTheme.border, 12)
        }
        holder.dowTv.setTypeface(null, if (isSelected || holder.isToday) Typeface.BOLD else Typeface.NORMAL)
        holder.dowTv.setTextColor(
            Color.parseColor(
                when {
                    isSelected -> appTheme.accentText
                    holder.isToday -> appTheme.accent
                    holder.isWeekend -> appTheme.textMuted
                    else -> appTheme.textSecondary
                }
            )
        )
        holder.domTv.setTextColor(
            Color.parseColor(
                when {
                    isSelected -> appTheme.accentText
                    holder.isWeekend -> appTheme.textMuted
                    else -> appTheme.textPrimary
                }
            )
        )
    }

    private fun buildDaySliderChips(
        today: LocalDate,
        defaultDate: LocalDate,
        activeDate: LocalDate,
        activeHwMap: Map<String, List<HomeworkItem>>,
        scrollChipIntoView: Boolean
    ) {
        val window = sliderDateWindow(today)
        val (minDate, maxDate) = window

        if (!sliderChipsDirty && cachedSliderWindow == window && dayChipHolders.isNotEmpty()) {
            lastSelectedChipDate?.let { prev ->
                if (prev != activeDate) dayChipHolders[prev]?.let { applyDayChipStyle(it, false) }
            }
            val selectedHolder = dayChipHolders[activeDate]
            if (selectedHolder != null) applyDayChipStyle(selectedHolder, true)
            lastSelectedChipDate = activeDate
            if (scrollChipIntoView && selectedHolder != null) {
                val targetView = selectedHolder.root
                dayChipsScroll.post {
                    if (dayChipsScroll.width > 0 && targetView.width > 0) {
                        val centerX = targetView.left - (dayChipsScroll.width - targetView.width) / 2
                        dayChipsScroll.smoothScrollTo(centerX.coerceAtLeast(0), 0)
                    }
                }
            }
            return
        }

        dayChipsRow.removeAllViews()
        dayChipHolders.clear()
        val totalDays = ChronoUnit.DAYS.between(minDate, maxDate).toInt()
        var selectedChipView: View? = null

        for (i in 0..totalDays) {
            val d = minDate.plusDays(i.toLong())
            val isSelected = d == activeDate
            val isToday = d == today
            val lessons = getLessonsForDateCached(d)
            val isWeekend = lessons.isEmpty()

            val hasOverride = ScheduleRepository.hasDateOverride(this, d) ||
                    isDnevnikSubstitutionCached(d)
            val hasNote = lessons.any { it.note.isNotBlank() }
            val dayHw = if (lessons.isEmpty()) emptyList()
            else lessons.flatMap { SubjectMatcher.findForLesson(activeHwMap, it.subject, d) }
            val hasPersonalHw = dayHw.any { !DnevnikRepository.isFromDnevnik(it) }
            val hasDnevnikHw = dayHw.any { DnevnikRepository.isFromDnevnik(it) }

            val dowTv = TextView(this).apply {
                text = if (isToday) "Сег" else dayShortRu(d.dayOfWeek)
                textSize = 11f
                maxLines = 1
                gravity = Gravity.CENTER
                layoutParams = lpWrap()
            }
            val domTv = TextView(this).apply {
                text = d.dayOfMonth.toString()
                textSize = 14.5f
                maxLines = 1
                gravity = Gravity.CENTER
                layoutParams = lpWrap()
                setTypeface(null, Typeface.BOLD)
            }

            val chip = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(4), dp(7), dp(4), dp(6))
                layoutParams = LinearLayout.LayoutParams(dp(46), LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    marginEnd = if (i < totalDays) dp(6) else 0
                }
                enablePressFeedback(0.94f)
                setOnClickListener {
                    it.hapticTap()
                    val curActive = currentUpcoming?.date ?: activeDate
                    val dir = if (d.isAfter(curActive)) 1 else if (d.isBefore(curActive)) -1 else 0
                    selectUpcomingDay(if (d == defaultDate) null else d, animateDir = dir)
                }
            }
            chip.addView(dowTv)
            chip.addView(domTv)

            val dotsRow = horizontalRow().apply {
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(8)).apply { topMargin = dp(2) }
            }
            fun addDot(hex: String) {
                dotsRow.addView(View(this).apply {
                    background = roundedBg(hex, hex, 100, 0)
                    layoutParams = LinearLayout.LayoutParams(dp(5), dp(5)).apply { marginStart = dp(1); marginEnd = dp(1) }
                })
            }
            if (hasPersonalHw) addDot(appTheme.hwBorder)
            if (hasDnevnikHw) addDot(appTheme.dnBorder)
            if (hasOverride || hasNote) addDot(appTheme.warnBorder)
            if (!hasPersonalHw && !hasDnevnikHw && !hasOverride && !hasNote && !isWeekend) {
                dotsRow.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(dp(4), dp(4)) })
            }
            chip.addView(dotsRow)

            val holder = DayChipHolder(d, chip, dowTv, domTv, isToday, isWeekend)
            applyDayChipStyle(holder, isSelected)
            dayChipHolders[d] = holder
            if (isSelected) selectedChipView = chip
            dayChipsRow.addView(chip)
        }

        cachedSliderWindow = window
        lastSelectedChipDate = activeDate
        sliderChipsDirty = false

        if (scrollChipIntoView && selectedChipView != null) {
            val targetView = selectedChipView!!
            dayChipsScroll.post {
                if (dayChipsScroll.width > 0 && targetView.width > 0) {
                    val centerX = targetView.left - (dayChipsScroll.width - targetView.width) / 2
                    dayChipsScroll.smoothScrollTo(centerX.coerceAtLeast(0), 0)
                } else {
                    dayChipsScroll.viewTreeObserver.addOnGlobalLayoutListener(
                        object : ViewTreeObserver.OnGlobalLayoutListener {
                            override fun onGlobalLayout() {
                                if (dayChipsScroll.width > 0 && targetView.width > 0) {
                                    dayChipsScroll.viewTreeObserver.removeOnGlobalLayoutListener(this)
                                    val centerX = targetView.left - (dayChipsScroll.width - targetView.width) / 2
                                    dayChipsScroll.scrollTo(centerX.coerceAtLeast(0), 0)
                                }
                            }
                        }
                    )
                }
            }
        }
    }private fun refreshUpcomingLessons(scrollChipIntoView: Boolean = false, animateDir: Int = 0) {
        if (lessonsScroll == null || !::upcomingLessonsContainer.isInitialized) {
            lessonsTabDirty = true
            return
        }
        lessonsTabDirty = false
        val now = LocalDateTime.now()
        val today = now.toLocalDate()
        val nowTime = now.toLocalTime()
        val (minDate, maxDate) = sliderDateWindow(today)

        val defaultUpcoming = getUpcomingDayScheduleCached(now)
        val pickedDate = selectedLessonsDate
        val upcoming = if (pickedDate == null || pickedDate == defaultUpcoming.date) {
            selectedLessonsDate = null
            defaultUpcoming
        } else {
            ScheduleRepository.getDaySchedule(this, pickedDate, settings.subgroup, today)
        }

        val currentState = ScheduleRepository.getCurrentState(this, now, settings.subgroup)
        val activeHwMap = getActiveHwMapCached()
        val allHwMap = getAllHwMapCached()
        currentUpcoming = upcoming
        upcomingDayTitle.text = upcoming.title.removePrefix("Завтра • ") + " ▾"

        btnNearestDay.visibility = if (selectedLessonsDate != null) View.VISIBLE else View.GONE
        val canPrev = upcoming.date.isAfter(minDate)
        val canNext = upcoming.date.isBefore(maxDate)
        btnPrevDay.isEnabled = canPrev
        btnPrevDay.alpha = if (canPrev) 1f else 0.35f
        btnNextDay.isEnabled = canNext
        btnNextDay.alpha = if (canNext) 1f else 0.35f

        buildDaySliderChips(today, defaultUpcoming.date, upcoming.date, activeHwMap, scrollChipIntoView)

        upcomingLessonsContainer.removeAllViews()
        val isManualOverride = ScheduleRepository.hasDateOverride(this, upcoming.date)
        val isDnSub = !isManualOverride && isDnevnikSubstitutionCached(upcoming.date)

        if (isManualOverride || isDnSub) {
            upcomingLessonsContainer.addView(TextView(this).apply {
                text = if (isManualOverride) "✎ На этот день включена твоя замена"
                else "⚡ Расписание обновлено по Дневник.ру (есть замены)"
                textSize = 12f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor(if (isManualOverride) appTheme.warnText else appTheme.infoText))
                background = roundedBg(
                    if (isManualOverride) appTheme.warnBg else appTheme.infoBg,
                    if (isManualOverride) appTheme.warnBorder else appTheme.infoBorder,
                    11
                )
                setPadding(dp(12), dp(8), dp(12), dp(8))
                layoutParams = lpMatchWrap(bottomDp = 8)
            })
        }

        if (upcoming.lessons.isEmpty()) {
            val emptyCard = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                background = roundedBg(appTheme.bgCard, appTheme.border, 16)
                setPadding(dp(18), dp(26), dp(18), dp(26))
                minimumHeight = dp(400)
                layoutParams = lpMatchWrap(bottomDp = 8)
            }
            emptyCard.addView(TextView(this).apply {
                text = if (ScheduleRepository.hasDateOverride(this@MainActivity, upcoming.date)) "На этот день стоит выходной"
                else "Выходной — уроков нет"
                textSize = 15f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor(appTheme.textPrimary))
                gravity = Gravity.CENTER
            })
            emptyCard.addView(TextView(this).apply {
                text = "Свайпни влево или вправо для другого дня"
                textSize = 12.5f
                setTextColor(Color.parseColor(appTheme.textMuted))
                gravity = Gravity.CENTER
                setPadding(0, dp(4), 0, 0)
            })
            upcomingLessonsContainer.addView(emptyCard)
            if (animateDir != 0) animateViewIn(upcomingLessonsContainer, translateXDp = if (animateDir > 0) 36f else -36f, translateYDp = 0f, durationMs = 190L)
            return
        }

        val shownOnDayIds = HashSet<String>()

        upcoming.lessons.forEach { lesson ->
            val isNow = upcoming.isToday && !nowTime.isBefore(lesson.start) && nowTime.isBefore(lesson.end)
            val isNextOnBreak = upcoming.isToday &&
                    currentState is ScheduleState.OnBreak &&
                    currentState.next.number == lesson.number &&
                    currentState.next.start == lesson.start
            val quickNote = ScheduleRepository.getQuickNote(this, upcoming.date, lesson)
            val noteText = lesson.note
            val lessonTopic = DnevnikRepository.getLessonTopic(this, upcoming.date, lesson)

            val matchedAllHw = SubjectMatcher.findForLesson(allHwMap, lesson.subject, upcoming.date)
            matchedAllHw.forEach { shownOnDayIds.add(it.id) }
            val activeHw = matchedAllHw.filterNot { it.isDone }
            val doneHw = matchedAllHw.filter { it.isDone }

            val personalHw = activeHw.filter { !DnevnikRepository.isFromDnevnik(it) }
            val dnevnikHw = activeHw.filter { DnevnikRepository.isFromDnevnik(it) }
            val hasPersonal = personalHw.isNotEmpty()
            val hasDnevnik = dnevnikHw.isNotEmpty()
            val allHwDone = activeHw.isEmpty() && doneHw.isNotEmpty()

            val card = horizontalRow().apply {
                background = when {
                    isNow -> roundedBg(appTheme.nowBg, appTheme.nowBorder, 14, strokeDp = 2)
                    isNextOnBreak -> roundedBg(appTheme.infoBg, appTheme.infoBorder, 14)
                    hasPersonal -> roundedBg(appTheme.hwBg, appTheme.hwBorder, 14)
                    hasDnevnik -> roundedBg(appTheme.dnBg, appTheme.dnBorder, 14)
                    noteText.isNotBlank() -> roundedBg(appTheme.warnBg, appTheme.warnBorder, 14)
                    else -> roundedBg(appTheme.bgCard, appTheme.border, 14)
                }
                setPadding(dp(14), dp(11), dp(14), dp(11))
                layoutParams = lpMatchWrap(bottomDp = 8)
                enablePressFeedback(0.98f)
                setOnClickListener {
                    it.hapticTap()
                    openQuickNoteDialog(upcoming.date, lesson)
                }
            }

            val left = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = lpWeight(1f)
            }

            val titleRow = horizontalRow()
            titleRow.addView(TextView(this).apply {
                text = "${lesson.number}. ${lesson.subject}"
                textSize = 15f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor(if (isNow) appTheme.nowText else appTheme.textPrimary))
                layoutParams = lpWeight(1f)
            })
            if (isNow) titleRow.addView(badgeView("ИДЁТ", appTheme.primaryBtnText, appTheme.primaryBtnFill, appTheme.accent, 8, 10f, 6, 0))
            else if (isNextOnBreak) titleRow.addView(badgeView("СКОРО", appTheme.infoText, appTheme.infoBg, appTheme.infoBorder, 8, 10f, 6, 0))
            if (hasPersonal) titleRow.addView(badgeView(if (personalHw.size > 1) "Моё ДЗ · ${personalHw.size}" else "Моё ДЗ", appTheme.hwText, appTheme.hwBg, appTheme.hwBorder, 8, 10f, 6, 1))
            if (hasDnevnik) titleRow.addView(badgeView(if (dnevnikHw.size > 1) "Дневник · ${dnevnikHw.size}" else "Дневник", appTheme.dnText, appTheme.dnBg, appTheme.dnBorder, 8, 10f, 6, 1))
            if (allHwDone) titleRow.addView(badgeView("✓ ДЗ", appTheme.successText, appTheme.successBg, appTheme.successBorder, 8, 10f, 6, 1))
            left.addView(titleRow)

            val remainText = if (isNow) {
                val mins = Duration.between(nowTime, lesson.end).toMinutes().coerceAtLeast(0L)
                if (mins > 0) " • осталось $mins мин" else " • меньше минуты"
            } else ""

            left.addView(TextView(this).apply {
                text = buildString {
                    append("${lesson.startFormatted} – ${lesson.endFormatted}")
                    if (lesson.room.isNotBlank()) append(" • ${lesson.formattedRoom()}")
                    append(remainText)
                }
                textSize = 12f
                setTextColor(Color.parseColor(if (isNow) appTheme.accentText else appTheme.textSecondary))
                if (isNow) setTypeface(null, Typeface.BOLD)
                setPadding(0, dp(2), 0, 0)
            })

            if (isNow) {
                val totalSec = Duration.between(lesson.start, lesson.end).seconds.coerceAtLeast(1L)
                val elapsedSec = Duration.between(lesson.start, nowTime).seconds.coerceIn(0L, totalSec)
                val frac = (elapsedSec.toFloat() / totalSec.toFloat()).coerceIn(0.03f, 0.99f)
                val bar = horizontalRow().apply {
                    background = roundedBg(appTheme.bgSurfaceDeep, appTheme.bgSurfaceDeep, 100, 0)
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(4)).apply { topMargin = dp(6) }
                }
                bar.addView(TextView(this).apply {
                    background = roundedBg(appTheme.accent, appTheme.accent, 100, 0)
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, frac)
                })
                bar.addView(TextView(this).apply {
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, (1f - frac).coerceAtLeast(0.01f))
                })
                left.addView(bar)
            }

            if (lessonTopic.isNotBlank()) {
                left.addView(TextView(this).apply {
                    text = "Тема: $lessonTopic"
                    textSize = 12f
                    setTextColor(Color.parseColor(appTheme.dnText))
                    setPadding(0, dp(4), 0, 0)
                })
            }

            if (noteText.isNotBlank()) {
                left.addView(TextView(this).apply {
                    text = noteText
                    textSize = 12.5f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(Color.parseColor(appTheme.warnText))
                    setPadding(0, dp(4), 0, 0)
                })
            }

            activeHw.forEach { hw ->
                val isDn = DnevnikRepository.isFromDnevnik(hw)
                val hwBox = horizontalRow().apply {
                    background = if (isDn) roundedBg(appTheme.dnBg, appTheme.dnBorder, 10) else roundedBg(appTheme.hwBg, appTheme.hwBorder, 10)
                    setPadding(dp(10), dp(7), dp(8), dp(7))
                    layoutParams = lpMatchWrap(topDp = 6)
                    setOnClickListener { openHomeworkDialog(hw) }
                }
                hwBox.addView(TextView(this).apply {
                    text = buildString {
                        append(if (isDn) "Дневник: " else "Моё ДЗ: ")
                        append(
                            when {
                                hw.task.isNotBlank() -> hw.task
                                hw.files.isNotEmpty() -> "прикреплён файл (${hw.files.size})"
                                else -> "прикреплено фото"
                            }
                        )
                        if (hw.dueLabel.isNotBlank()) append(" (${hw.dueLabel})")
                    }
                    textSize = 12f
                    setTextColor(Color.parseColor(if (isDn) appTheme.dnText else appTheme.hwText))
                    layoutParams = lpWeight(1f)
                })
                if (hw.files.isNotEmpty()) {
                    hwBox.addView(badgeView("📎 ${hw.files.size}", appTheme.textPrimary, appTheme.bgSurface, appTheme.border, 8, 11f, 6, 0).apply {
                        setPadding(dp(7), dp(3), dp(7), dp(3))
                        setOnClickListener { handleHomeworkFileTap(hw, hw.files.first()) }
                    })
                }
                if (hw.photoPaths.isNotEmpty()) {
                    hwBox.addView(badgeView(if (hw.photoPaths.size > 1) "Фото (${hw.photoPaths.size})" else "Фото", appTheme.hwText, appTheme.hwBg, appTheme.hwBorder, 8, 11f, 6, 1).apply {
                        setPadding(dp(7), dp(3), dp(7), dp(3))
                        setOnClickListener { openPhotoViewer(hw.photoPaths.first(), hw) }
                    })
                }
                hwBox.addView(badgeView("✓", appTheme.successText, appTheme.successBg, appTheme.successBorder, 8, 11.5f, 6, 0).apply {
                    setPadding(dp(8), dp(3), dp(8), dp(3))
                    setOnClickListener {
                        it.hapticTap()
                        HomeworkRepository.toggleDone(this@MainActivity, hw.id)
                        onHomeworkChanged()
                    }
                })
                left.addView(hwBox)
            }

            doneHw.forEach { hw ->
                val doneBox = horizontalRow().apply {
                    background = roundedBg(appTheme.successBg, appTheme.successBorder, 9)
                    setPadding(dp(9), dp(5), dp(9), dp(5))
                    layoutParams = lpMatchWrap(topDp = 5)
                    setOnClickListener { openHomeworkDialog(hw) }
                }
                doneBox.addView(TextView(this).apply {
                    text = "✓"
                    textSize = 11.5f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(Color.parseColor(appTheme.successBorder))
                    layoutParams = lpWrap(endDp = 6)
                })
                doneBox.addView(TextView(this).apply {
                    text = hw.task.ifBlank {
                        when {
                            hw.files.isNotEmpty() -> "Файл (${hw.files.size})"
                            hw.photoPaths.isNotEmpty() -> "Фото (${hw.photoPaths.size})"
                            else -> "Домашнее задание"
                        }
                    }
                    textSize = 11.5f
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    paintFlags = paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
                    setTextColor(Color.parseColor(appTheme.textMuted))
                    layoutParams = lpWeight(1f)
                })
                doneBox.addView(TextView(this).apply {
                    text = "вернуть"
                    textSize = 10.5f
                    setTextColor(Color.parseColor(appTheme.textSecondary))
                    setPadding(dp(8), dp(1), dp(2), dp(1))
                    setOnClickListener {
                        HomeworkRepository.toggleDone(this@MainActivity, hw.id)
                        onHomeworkChanged()
                    }
                })
                left.addView(doneBox)
            }

            val shownHwIds = matchedAllHw.map { it.id }.toSet()
            val otherSubjectHw = SubjectMatcher.findForLesson(activeHwMap, lesson.subject, targetDate = null)
                .filter { it.id !in shownHwIds }
                .map { hw -> hw to SubjectMatcher.resolveDueDate(hw, upcoming.date) }
                .filter { (_, due) -> due == null || due.isAfter(upcoming.date) }
                .sortedWith(compareBy<Pair<HomeworkItem, LocalDate?>> { it.second ?: LocalDate.MAX }.thenByDescending { it.first.createdAt })

            if (otherSubjectHw.isNotEmpty()) {
                val (nearestHw, nearestDue) = otherSubjectHw.first()
                val dueText = when {
                    nearestDue != null -> "на ${nearestDue.format(shortDateFmt)}"
                    nearestHw.dueLabel.isNotBlank() -> nearestHw.dueLabel
                    else -> "без даты"
                }
                val extraSuffix = if (otherSubjectHw.size > 1) " (+${otherSubjectHw.size - 1})" else ""
                left.addView(TextView(this).apply {
                    text = "📌 Ещё есть ДЗ по предмету ($dueText)$extraSuffix"
                    textSize = 11.5f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(Color.parseColor(appTheme.hwText))
                    background = roundedBg(appTheme.hwBg, appTheme.hwBorder, 8)
                    setPadding(dp(9), dp(5), dp(9), dp(5))
                    layoutParams = lpMatchWrap(topDp = 6)
                    setOnClickListener { openHomeworkDialog(nearestHw) }
                })
            }

            card.addView(left)
            card.addView(TextView(this).apply {
                text = if (quickNote != null) "✎" else "+"
                textSize = 15f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor(if (quickNote != null) appTheme.warnText else appTheme.textMuted))
                setPadding(dp(10), dp(4), dp(2), dp(4))
            })
            upcomingLessonsContainer.addView(card)
        }

        val offScheduleForDay = getAllHomeworkCached().filter { hw ->
            !hw.isDone && hw.id !in shownOnDayIds && SubjectMatcher.resolveDueDate(hw, upcoming.date) == upcoming.date
        }
        if (offScheduleForDay.isNotEmpty()) {
            upcomingLessonsContainer.addView(TextView(this).apply {
                text = "ДЗ НА ЭТОТ ДЕНЬ (ВНЕ РАСПИСАНИЯ)"
                textSize = 11f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor(appTheme.textSecondary))
                setPadding(dp(2), dp(8), dp(2), dp(6))
            })
            offScheduleForDay.forEach { hw ->
                val isDn = DnevnikRepository.isFromDnevnik(hw)
                val box = horizontalRow().apply {
                    background = if (isDn) roundedBg(appTheme.dnBg, appTheme.dnBorder, 12) else roundedBg(appTheme.hwBg, appTheme.hwBorder, 12)
                    setPadding(dp(12), dp(10), dp(10), dp(10))
                    layoutParams = lpMatchWrap(bottomDp = 8)
                    setOnClickListener { openHomeworkDialog(hw) }
                }
                val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; layoutParams = lpWeight(1f, 8) }
                col.addView(TextView(this).apply {
                    text = hw.subject
                    textSize = 14f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(Color.parseColor(appTheme.textPrimary))
                })
                col.addView(TextView(this).apply {
                    text = hw.task.ifBlank {
                        when {
                            hw.files.isNotEmpty() -> "Прикреплён файл (${hw.files.size})"
                            hw.photoPaths.isNotEmpty() -> "Прикреплено фото"
                            else -> "Домашнее задание"
                        }
                    }
                    textSize = 12.5f
                    setTextColor(Color.parseColor(if (isDn) appTheme.dnText else appTheme.hwText))
                    setPadding(0, dp(2), 0, 0)
                    applyClickableLinks(this, appTheme.accent)
                })
                box.addView(col)
                box.addView(badgeView("✓", appTheme.successText, appTheme.successBg, appTheme.successBorder, 8, 12f, 0, 0).apply {
                    setPadding(dp(9), dp(5), dp(9), dp(5))
                    setOnClickListener {
                        HomeworkRepository.toggleDone(this@MainActivity, hw.id)
                        onHomeworkChanged()
                    }
                })
                upcomingLessonsContainer.addView(box)
            }
        }

        if (animateDir != 0) animateViewIn(upcomingLessonsContainer, translateXDp = if (animateDir > 0) 36f else -36f, translateYDp = 0f, durationMs = 190L)
    }

    // =========================================================================
    // ВКЛАДКА 2: ДОМАШКА
    // =========================================================================

    private fun onHomeworkChanged() {
        invalidateHomeworkCaches(forceLifecycleCheck = true)
        updateHomeworkNavBadge()
        when {
            isEditorVisible() -> refreshEditorUi(animateCards = false)
            isProfileVisible() -> refreshProfileUi()
            currentTab == Tab.HOMEWORK -> refreshHomeworkUi()
            currentTab == Tab.LESSONS -> refreshUpcomingLessons()
            isPreviewCardVisible() -> updateLivePreviewCard()
        }
        LessonWidgetProvider.updateAllWidgets(this)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun applyClickableLinks(tv: TextView, linkColorHex: String = appTheme.accent) {
        val raw = tv.text?.toString().orEmpty()
        if (raw.isBlank()) return
        val spannable = SpannableString(raw)
        Linkify.addLinks(spannable, Linkify.WEB_URLS)
        val spans = spannable.getSpans(0, spannable.length, URLSpan::class.java)
        if (spans.isEmpty()) return

        tv.text = spannable
        tv.setLinkTextColor(Color.parseColor(linkColorHex))
        tv.setOnTouchListener { v, event ->
            val widget = v as TextView
            val text = widget.text
            if (text is Spanned && (event.action == MotionEvent.ACTION_DOWN || event.action == MotionEvent.ACTION_UP)) {
                val layout = widget.layout ?: return@setOnTouchListener false
                val x = (event.x - widget.totalPaddingLeft + widget.scrollX).toInt()
                val y = (event.y - widget.totalPaddingTop + widget.scrollY).toInt()
                if (y < 0 || y > layout.height) return@setOnTouchListener false
                val line = layout.getLineForVertical(y)
                if (x < layout.getLineLeft(line) || x > layout.getLineRight(line)) return@setOnTouchListener false
                val off = layout.getOffsetForHorizontal(line, x.toFloat())
                val links = text.getSpans(off, off, URLSpan::class.java)
                if (links.isNotEmpty()) {
                    if (event.action == MotionEvent.ACTION_UP) {
                        val url = links[0].url
                        if (!url.isNullOrBlank()) {
                            runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                                .onFailure { Toast.makeText(this@MainActivity, "Не удалось открыть ссылку", Toast.LENGTH_SHORT).show() }
                        }
                    }
                    return@setOnTouchListener true
                }
            }
            false
        }
    }

    private fun handleHomeworkFileTap(item: HomeworkItem, file: HomeworkFile) {
        if (file.isDownloaded) {
            HomeworkRepository.openFileExternal(this, file)
            return
        }
        if (file.remoteUrl.isBlank()) {
            Toast.makeText(this, "Файл недоступен", Toast.LENGTH_SHORT).show()
            return
        }
        Toast.makeText(this, "Скачиваем файл...", Toast.LENGTH_SHORT).show()
        DnevnikRepository.downloadFileAsync(this, item.id, file) { res ->
            res.onSuccess { saved ->
                onHomeworkChanged()
                HomeworkRepository.openFileExternal(this, saved)
            }.onFailure { err ->
                Toast.makeText(this, err.message ?: "Не удалось скачать файл", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun buildHomeworkTab(): ScrollView {
        val scroll = ScrollView(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(28))
        }
        scroll.addView(root)

        val headerRow = horizontalRow().apply {
            setPadding(0, 0, dp(96), 0)
            layoutParams = lpMatchWrap(bottomDp = 4)
        }
        val titleCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; layoutParams = lpWeight(1f, 8) }
        titleCol.addView(TextView(this).apply {
            text = "Домашка"
            textSize = 24f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor(appTheme.textPrimary))
        })
        hwSummaryText = TextView(this).apply {
            textSize = 12.5f
            setTextColor(Color.parseColor(appTheme.textSecondary))
            setPadding(0, dp(3), 0, dp(10))
        }
        titleCol.addView(hwSummaryText)
        headerRow.addView(titleCol)
        root.addView(headerRow)

        val controlCard = cardColumn(appTheme.bgCard, appTheme.border, 18, 12, 12, 14)

        val dnRow = horizontalRow().apply { layoutParams = lpMatchWrap(bottomDp = 10) }
        hwDnevnikStatusText = TextView(this).apply {
            textSize = 11.5f
            setTextColor(Color.parseColor(appTheme.textSecondary))
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = lpWeight(1f, 8)
        }
        hwDnevnikSyncBtn = compactButton("Войти через Дневник.ру", appTheme.dnText, appTheme.dnBg, appTheme.dnBorder, 10, 12f, true, 11, 7, 1) {
            startDnevnikLoginOrSync()
        }
        hwDnevnikLogoutBtn = compactButton("Выйти", appTheme.dangerText, appTheme.dangerBg, appTheme.dangerBorder, 10, 11.5f, false, 10, 7, 0) {
            confirmDnevnikLogout()
        }.apply { visibility = View.GONE; layoutParams = lpWrap(startDp = 6) }
        dnRow.addView(hwDnevnikStatusText)
        dnRow.addView(hwDnevnikSyncBtn)
        dnRow.addView(hwDnevnikLogoutBtn)
        controlCard.addView(dnRow)

        controlCard.addView(View(this).apply {
            setBackgroundColor(Color.parseColor(appTheme.divider))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)).apply { bottomMargin = dp(10) }
        })

        val actionRow = horizontalRow().apply { layoutParams = lpMatchWrap(bottomDp = 10) }
        actionRow.addView(
            compactButton("+ Добавить ДЗ", appTheme.primaryBtnText, appTheme.primaryBtnFill, appTheme.primaryBtnStroke, 11, 13.5f, true, 12, 0, 0) {
                openHomeworkDialog(null)
            }.apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(0, dp(42), 1.3f).apply { marginEnd = dp(8) }
            }
        )
        hwClearDoneBtn = compactButton("Очистить", appTheme.textSecondary, appTheme.bgSurface, appTheme.border, 11, 12.5f, false, 10, 0, 0) {
            handleHomeworkBulkClearClick()
        }.apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, dp(42), 1.0f)
        }
        actionRow.addView(hwClearDoneBtn)
        controlCard.addView(actionRow)

        val tabsBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg(appTheme.bgSurfaceDeep, appTheme.border, 13)
            setPadding(dp(5), dp(5), dp(5), dp(5))
            layoutParams = lpMatchWrap()
        }

        fun filterBtn(label: String, filter: HwFilter, endDp: Int): Button = Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 12.5f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            minHeight = 0; minimumHeight = 0; minWidth = 0; minimumWidth = 0
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(10), dp(8), dp(10))
            layoutParams = lpWeight(1f, endDp)
            enablePressFeedback(0.96f)
            setOnClickListener {
                it.hapticTap()
                val changed = hwFilter != filter
                hwFilter = filter
                refreshHomeworkUi(animateCards = changed)
            }
        }

        hwFilterTomorrowBtn = filterBtn("На завтра", HwFilter.TOMORROW, 5)
        hwFilterUpcomingBtn = filterBtn("Предстоящие", HwFilter.UPCOMING, 0)
        hwFilterOverdueBtn = filterBtn("Просроч.", HwFilter.OVERDUE, 5)
        hwFilterDoneBtn = filterBtn("Готовые", HwFilter.DONE, 0)

        val rowTop = horizontalRow().apply { layoutParams = lpMatchWrap(bottomDp = 5) }
        rowTop.addView(hwFilterTomorrowBtn); rowTop.addView(hwFilterUpcomingBtn)
        val rowBottom = horizontalRow()
        rowBottom.addView(hwFilterOverdueBtn); rowBottom.addView(hwFilterDoneBtn)

        tabsBox.addView(rowTop); tabsBox.addView(rowBottom)
        controlCard.addView(tabsBox)
        root.addView(controlCard)

        hwListContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(hwListContainer)
        return scroll
    }

    private fun deleteHomeworkItemSafely(item: HomeworkItem) {
        item.photoPaths.forEach { thumbCache.remove(it) }
        if (DnevnikRepository.isFromDnevnik(item)) {
            DnevnikRepository.markWorkDismissed(this, item.id.removePrefix(DnevnikRepository.DNEVNIK_ID_PREFIX))
        }
        HomeworkRepository.delete(this, item.id)
    }

    private fun syncAndCleanupHomeworkLifecycle(): Pair<List<HomeworkItem>, Map<String, Long>> {
        val nowMs = System.currentTimeMillis()
        val all = getAllHomeworkCached()
        if (!hwLifecycleForceCheck && nowMs - lastHwLifecycleCheckMs < 60_000L) {
            return all to cachedDoneAtMap
        }
        hwLifecycleForceCheck = false
        lastHwLifecycleCheckMs = nowMs

        val prefs = getSharedPreferences("hw_lifecycle_prefs", Context.MODE_PRIVATE)
        val today = LocalDate.now()
        val existingIds = all.map { it.id }.toSet()

        val doneAtMap = mutableMapOf<String, Long>()
        prefs.all.forEach { (k, v) -> if (k.startsWith("done_") && v is Long) doneAtMap[k.removePrefix("done_")] = v }

        val editor = prefs.edit()
        var prefsDirty = false
        doneAtMap.keys.toList().forEach { id ->
            if (id !in existingIds) {
                doneAtMap.remove(id); editor.remove("done_$id"); prefsDirty = true
            }
        }

        val expiredDone = mutableListOf<HomeworkItem>()
        val expiredOverdue = mutableListOf<HomeworkItem>()

        all.forEach { item ->
            if (item.isDone) {
                val recorded = doneAtMap[item.id]
                val doneAt = if (recorded != null && recorded > 0L) recorded else {
                    doneAtMap[item.id] = nowMs; editor.putLong("done_${item.id}", nowMs); prefsDirty = true; nowMs
                }
                if ((nowMs - doneAt) / 86_400_000L >= 7L) {
                    expiredDone.add(item); doneAtMap.remove(item.id); editor.remove("done_${item.id}"); prefsDirty = true
                }
            } else {
                if (doneAtMap.remove(item.id) != null) { editor.remove("done_${item.id}"); prefsDirty = true }
                val due = SubjectMatcher.resolveDueDate(item, today)
                if (due != null && ChronoUnit.DAYS.between(due, today) >= 14L) expiredOverdue.add(item)
            }
        }
        if (prefsDirty) editor.apply()

        var removedAny = false
        if (!hwAutoCleanupBusy && (expiredDone.isNotEmpty() || expiredOverdue.isNotEmpty())) {
            hwAutoCleanupBusy = true
            try {
                (expiredDone + expiredOverdue).forEach { deleteHomeworkItemSafely(it) }
                removedAny = true
            } finally { hwAutoCleanupBusy = false }
        }

        cachedDoneAtMap = doneAtMap
        val finalAll = if (removedAny) {
            cachedAllHwList = null
            cachedActiveHwMap = null
            cachedAllHwMap = null
            lessonsTabDirty = true
            sliderChipsDirty = true
            previewCardDirty = true
            getAllHomeworkCached()
        } else all
        if (removedAny) {
            if (currentTab == Tab.LESSONS && !isEditorVisible() && !isProfileVisible()) refreshUpcomingLessons()
            if (isPreviewCardVisible()) updateLivePreviewCard()
            LessonWidgetProvider.updateAllWidgets(this)
        }
        return finalAll to cachedDoneAtMap
    }

    private fun handleHomeworkBulkClearClick() {
        val today = LocalDate.now()
        val all = getAllHomeworkCached()

        if (hwFilter == HwFilter.OVERDUE) {
            val overdueItems = all.filter { item -> !item.isDone && SubjectMatcher.resolveDueDate(item, today)?.isBefore(today) == true }
            if (overdueItems.isEmpty()) return
            themedAlert()
                .setTitle("Удалить все просроченные?")
                .setMessage("Будет удалено ${overdueItems.size} просроченных заданий (включая отметку скрытия для Дневник.ру).")
                .setPositiveButton("Удалить") { _, _ ->
                    overdueItems.forEach { deleteHomeworkItemSafely(it) }
                    onHomeworkChanged()
                }
                .setNegativeButton("Отмена", null)
                .show()
            return
        }

        val doneItems = all.filter { it.isDone }
        if (doneItems.isEmpty()) return
        doneItems.filter { DnevnikRepository.isFromDnevnik(it) }.forEach {
            DnevnikRepository.markWorkDismissed(this, it.id.removePrefix(DnevnikRepository.DNEVNIK_ID_PREFIX))
        }
        HomeworkRepository.clearCompleted(this)
        onHomeworkChanged()
    }

    private fun applyNavButtonIcon(btn: Button, tab: Tab, iconKind: String, badgeCount: Int = 0) {
        val selected = (tab == currentTab)
        styleSelectableButton(
            btn, selected,
            appTheme.accentSoftBg, appTheme.accent, appTheme.accentText,
            appTheme.navInactiveBg, appTheme.navInactiveBg, appTheme.navInactiveText,
            12
        )
        val tint = if (selected) appTheme.accentText else appTheme.navInactiveText
        val szDp = if (badgeCount > 0) 24 else 22
        val icon = drawLineIcon(iconKind, tint, szDp, badgeCount)
        val px = dp(szDp)
        btn.background = android.graphics.drawable.LayerDrawable(arrayOf(btn.background, icon)).apply {
            setLayerGravity(1, Gravity.CENTER)
            setLayerSize(1, px, px)
        }
        btn.setCompoundDrawables(null, null, null, null)
        btn.text = ""
        btn.contentDescription = when (tab) {
            Tab.LESSONS -> "Уроки"
            Tab.HOMEWORK -> if (badgeCount > 0) "Домашка ($badgeCount)" else "Домашка"
            Tab.GRADES -> "Оценки"
            Tab.SETTINGS -> "Настройки"
        }
        btn.minHeight = dp(44)
        btn.minimumHeight = dp(44)
        btn.setPadding(0, 0, 0, 0)
    }

    private fun refreshNavBarSelection() {
        val hwBadge = getAllHomeworkCached().count { !it.isDone }
        listOf(
            Triple(Tab.LESSONS, navBtnLessons, "lessons"),
            Triple(Tab.HOMEWORK, navBtnHomework, "homework"),
            Triple(Tab.GRADES, navBtnGrades, "grades"),
            Triple(Tab.SETTINGS, navBtnSettings, "settings")
        ).forEach { (tab, btn, iconKind) ->
            applyNavButtonIcon(btn, tab, iconKind, if (tab == Tab.HOMEWORK) hwBadge else 0)
        }
    }

    private fun updateHomeworkNavBadge() {
        if (!::navBtnHomework.isInitialized) return
        val activeCount = getAllHomeworkCached().count { !it.isDone }
        applyNavButtonIcon(navBtnHomework, Tab.HOMEWORK, "homework", activeCount)
    }

    private fun refreshHomeworkUi(animateCards: Boolean = false) {
        if (homeworkScroll == null || !::hwListContainer.isInitialized) {
            homeworkTabDirty = true
            updateHomeworkNavBadge()
            return
        }
        homeworkTabDirty = false
        refreshDnevnikActionButtons()

        val (all, doneAtMap) = syncAndCleanupHomeworkLifecycle()
        val today = LocalDate.now()
        val tomorrow = today.plusDays(1)
        val nowMs = System.currentTimeMillis()
        val withDue = all.map { it to SubjectMatcher.resolveDueDate(it, today) }

        val tomorrowList = withDue.filter { (item, d) -> !item.isDone && d == tomorrow }.sortedBy { it.first.subject }
        val upcomingList = withDue.filter { (item, d) -> !item.isDone && (d == null || !d.isBefore(today)) }
            .sortedWith(compareBy<Pair<HomeworkItem, LocalDate?>> { it.second ?: LocalDate.MAX }.thenBy { it.first.subject })
        val overdueList = withDue.filter { (item, d) -> !item.isDone && d != null && d.isBefore(today) }
            .sortedByDescending { it.second }
        val doneList = withDue.filter { (item, _) -> item.isDone }
            .sortedByDescending { (item, _) -> doneAtMap[item.id] ?: item.createdAt }

        updateHomeworkNavBadge()
        hwSummaryText.text = if (all.isEmpty()) "Заданий нет — добавь своё или синхронизируй Дневник.ру"
        else "Завтра: ${tomorrowList.size}  •  Предстоит: ${upcomingList.size}  •  Просроч.: ${overdueList.size}"

        hwFilterTomorrowBtn.text = if (tomorrowList.isNotEmpty()) "На завтра • ${tomorrowList.size}" else "На завтра"
        hwFilterUpcomingBtn.text = if (upcomingList.isNotEmpty()) "Предстоящие • ${upcomingList.size}" else "Предстоящие"
        hwFilterOverdueBtn.text = if (overdueList.isNotEmpty()) "Просроч. • ${overdueList.size}" else "Просроч."
        hwFilterDoneBtn.text = if (doneList.isNotEmpty()) "Готовые • ${doneList.size}" else "Готовые"

        styleSelectableButton(hwFilterTomorrowBtn, hwFilter == HwFilter.TOMORROW, appTheme.successBg, appTheme.successBorder, appTheme.successText, appTheme.bgSurfaceDeep, appTheme.border, appTheme.textMuted, 10)
        styleSelectableButton(hwFilterUpcomingBtn, hwFilter == HwFilter.UPCOMING, appTheme.infoBg, appTheme.infoBorder, appTheme.infoText, appTheme.bgSurfaceDeep, appTheme.border, appTheme.textMuted, 10)
        styleSelectableButton(hwFilterOverdueBtn, hwFilter == HwFilter.OVERDUE, appTheme.dangerBg, appTheme.dangerBorder, appTheme.dangerText, appTheme.bgSurfaceDeep, appTheme.border, appTheme.textMuted, 10)
        styleSelectableButton(hwFilterDoneBtn, hwFilter == HwFilter.DONE, appTheme.dnBg, appTheme.dnBorder, appTheme.dnText, appTheme.bgSurfaceDeep, appTheme.border, appTheme.textMuted, 10)

        val clearEnabled = (hwFilter == HwFilter.OVERDUE && overdueList.isNotEmpty()) || (hwFilter != HwFilter.OVERDUE && doneList.isNotEmpty())
        hwClearDoneBtn.text = if (hwFilter == HwFilter.OVERDUE) "Убрать все" else "Очистить"
        hwClearDoneBtn.isEnabled = clearEnabled
        hwClearDoneBtn.isClickable = clearEnabled
        if (clearEnabled) {
            hwClearDoneBtn.alpha = 1.0f
            hwClearDoneBtn.setTextColor(Color.parseColor(appTheme.dangerText))
            hwClearDoneBtn.background = roundedBg(appTheme.dangerBg, appTheme.dangerBorder, 11, 1)
        } else {
            hwClearDoneBtn.alpha = 0.45f
            hwClearDoneBtn.setTextColor(Color.parseColor(appTheme.textMuted))
            hwClearDoneBtn.background = roundedBg(appTheme.bgSurface, appTheme.border, 11, 0)
        }

        hwListContainer.removeAllViews()

        if (hwFilter == HwFilter.OVERDUE || hwFilter == HwFilter.DONE) {
            val isOverdueTab = hwFilter == HwFilter.OVERDUE
            hwListContainer.addView(LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = roundedBg(if (isOverdueTab) appTheme.dangerBg else appTheme.successBg, if (isOverdueTab) appTheme.dangerBorder else appTheme.successBorder, 12)
                setPadding(dp(12), dp(9), dp(12), dp(9))
                layoutParams = lpMatchWrap(bottomDp = 10)
                addView(TextView(this@MainActivity).apply {
                    text = if (isOverdueTab) "Просроченные задания автоматически удаляются через 14 дней после срока сдачи."
                    else "Выполненные задания автоматически удаляются через 7 дней после отметки."
                    textSize = 11.5f
                    setTextColor(Color.parseColor(if (isOverdueTab) appTheme.dangerText else appTheme.successText))
                })
            })
        }

        val currentPairs = when (hwFilter) {
            HwFilter.TOMORROW -> tomorrowList
            HwFilter.UPCOMING -> upcomingList
            HwFilter.OVERDUE -> overdueList
            HwFilter.DONE -> doneList
        }

        if (currentPairs.isEmpty()) {
            val emptyCard = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                background = roundedBg(appTheme.bgCard, appTheme.border, 16)
                setPadding(dp(18), dp(26), dp(18), dp(26))
                layoutParams = lpMatchWrap()
            }
            emptyCard.addView(TextView(this).apply {
                text = when (hwFilter) {
                    HwFilter.TOMORROW -> "На завтра (${tomorrow.format(shortDateFmt)}) домашки нет"
                    HwFilter.UPCOMING -> "Предстоящих заданий пока нет"
                    HwFilter.OVERDUE -> "Просроченных заданий нет — всё вовремя"
                    HwFilter.DONE -> "Выполненных заданий пока нет"
                }
                textSize = 14.5f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor(appTheme.textPrimary))
                gravity = Gravity.CENTER
            })
            emptyCard.addView(TextView(this).apply {
                text = when (hwFilter) {
                    HwFilter.TOMORROW -> if (upcomingList.isNotEmpty()) "Зато есть ${upcomingList.size} зад. в «Предстоящих»"
                    else "Можно немного отдохнуть или добавить свою заметку"
                    HwFilter.UPCOMING -> "Нажми «+ Добавить ДЗ» выше или обнови Дневник.ру"
                    HwFilter.OVERDUE -> "Все активные задания актуальны по срокам"
                    HwFilter.DONE -> "Когда отметишь задание выполненным, оно появится здесь на 7 дней"
                }
                textSize = 12.5f
                setTextColor(Color.parseColor(appTheme.textMuted))
                gravity = Gravity.CENTER
                setPadding(0, dp(5), 0, 0)
            })
            if (hwFilter == HwFilter.TOMORROW && upcomingList.isNotEmpty()) {
                emptyCard.addView(
                    compactButton("Открыть предстоящие →", appTheme.infoText, appTheme.infoBg, appTheme.infoBorder, 10, 12.5f, true, 14, 8) {
                        hwFilter = HwFilter.UPCOMING
                        refreshHomeworkUi(animateCards = true)
                    }.apply { layoutParams = lpWrap().apply { topMargin = dp(12) } }
                )
            }
            hwListContainer.addView(emptyCard)
            if (animateCards) animateListChildren(hwListContainer)
            return
        }

        if (hwFilter == HwFilter.UPCOMING) {
            data class HwGroup(val title: String, val colorHex: String, val items: List<Pair<HomeworkItem, LocalDate?>>)
            val groups = listOf(
                HwGroup("Сегодня • ${today.format(shortDateFmt)}", appTheme.warnText, upcomingList.filter { it.second == today }),
                HwGroup("Завтра • ${tomorrow.format(shortDateFmt)}", appTheme.successText, upcomingList.filter { it.second == tomorrow }),
                HwGroup("Позже по расписанию", appTheme.infoText, upcomingList.filter { it.second != null && it.second!!.isAfter(tomorrow) }),
                HwGroup("Без точной даты", appTheme.textSecondary, upcomingList.filter { it.second == null })
            ).filter { it.items.isNotEmpty() }

            groups.forEachIndexed { gIdx, group ->
                val hdr = horizontalRow().apply { setPadding(dp(4), if (gIdx == 0) 0 else dp(10), dp(4), dp(6)) }
                hdr.addView(TextView(this).apply {
                    text = group.title.uppercase()
                    textSize = 11.5f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(Color.parseColor(group.colorHex))
                    layoutParams = lpWeight(1f)
                })
                hdr.addView(badgeView("${group.items.size}", group.colorHex, appTheme.bgCard, appTheme.border, 8, 11f))
                hwListContainer.addView(hdr)
                group.items.forEach { (item, d) -> hwListContainer.addView(buildHomeworkCard(item, d, doneAtMap[item.id], today, nowMs)) }
            }
        } else {
            currentPairs.forEach { (item, d) -> hwListContainer.addView(buildHomeworkCard(item, d, doneAtMap[item.id], today, nowMs)) }
        }
        if (animateCards) animateListChildren(hwListContainer)
    }

    private fun buildHomeworkCard(
        item: HomeworkItem,
        resolvedDue: LocalDate? = SubjectMatcher.resolveDueDate(item, LocalDate.now()),
        doneAtMs: Long? = null,
        today: LocalDate = LocalDate.now(),
        nowMs: Long = System.currentTimeMillis()
    ): LinearLayout {
        val isDn = DnevnikRepository.isFromDnevnik(item)
        val dnStatus = if (isDn) DnevnikRepository.getHwStatus(this, item) else ""
        val isOverdue = !item.isDone && resolvedDue != null && resolvedDue.isBefore(today)
        val isToday = !item.isDone && resolvedDue == today
        val isTomorrow = !item.isDone && resolvedDue == today.plusDays(1)

        val accentHex = when {
            item.isDone -> appTheme.successBorder
            isOverdue -> appTheme.dangerBorder
            isToday -> appTheme.warnBorder
            isTomorrow -> appTheme.successBorder
            isDn -> appTheme.dnBorder
            else -> appTheme.hwBorder
        }
        val (cardFill, cardStroke) = when {
            item.isDone -> appTheme.successBg to appTheme.successBorder
            isOverdue -> appTheme.dangerBg to appTheme.dangerBorder
            isTomorrow -> appTheme.bgCardElevated to appTheme.successBorder
            else -> appTheme.bgCard to appTheme.border
        }

        val card = cardColumn(cardFill, cardStroke, 16, 14, 13, 10).apply {
            enablePressFeedback(0.985f)
            setOnClickListener { openHomeworkDialog(item) }
        }

        val topRow = horizontalRow()
        topRow.addView(View(this).apply {
            background = roundedBg(accentHex, accentHex, 100, 0)
            layoutParams = LinearLayout.LayoutParams(dp(4), dp(28)).apply { marginEnd = dp(10) }
        })

        val subjectCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; layoutParams = lpWeight(1f, 8) }
        subjectCol.addView(TextView(this).apply {
            text = item.subject
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor(if (item.isDone) appTheme.textSecondary else appTheme.textPrimary))
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        })

        val badgesRow = horizontalRow().apply { setPadding(0, dp(4), 0, 0) }
        badgesRow.addView(badgeView(if (isDn) "Дневник" else "Моё ДЗ", if (isDn) appTheme.dnText else appTheme.hwText, if (isDn) appTheme.dnBg else appTheme.hwBg, if (isDn) appTheme.dnBorder else appTheme.hwBorder, 7, 10f))

        var dateLabel = "Без срока"; var dateFg = appTheme.textMuted; var dateBg = appTheme.bgSurfaceDeep; var dateStroke = appTheme.border
        when {
            item.isDone -> {
                val elapsed = if (doneAtMs != null && doneAtMs > 0L) ((nowMs - doneAtMs) / 86_400_000L).coerceAtLeast(0L) else 0L
                dateLabel = "Удалится через ${(7L - elapsed).coerceAtLeast(1L)} дн."
                dateFg = appTheme.successText; dateBg = appTheme.successBg; dateStroke = appTheme.successBorder
            }
            isOverdue -> {
                val overdueDays = ChronoUnit.DAYS.between(resolvedDue, today).coerceAtLeast(1L)
                dateLabel = "Просроч. ${overdueDays}д • удал. через ${(14L - overdueDays).coerceAtLeast(1L)}д"
                dateFg = appTheme.dangerText; dateBg = appTheme.dangerBg; dateStroke = appTheme.dangerBorder
            }
            isToday -> { dateLabel = "Сегодня"; dateFg = appTheme.warnText; dateBg = appTheme.warnBg; dateStroke = appTheme.warnBorder }
            isTomorrow -> { dateLabel = "Завтра • ${resolvedDue!!.format(shortDateFmt)}"; dateFg = appTheme.successText; dateBg = appTheme.successBg; dateStroke = appTheme.successBorder }
            resolvedDue != null -> {
                val dLeft = ChronoUnit.DAYS.between(today, resolvedDue)
                dateLabel = if (dLeft in 2L..6L) "${resolvedDue.format(shortDateFmt)} (через $dLeft дн.)" else resolvedDue.format(shortDateFmt)
                dateFg = appTheme.infoText; dateBg = appTheme.infoBg; dateStroke = appTheme.infoBorder
            }
            item.dueLabel.isNotBlank() -> { dateLabel = item.dueLabel; dateFg = appTheme.textSecondary; dateBg = appTheme.bgSurface; dateStroke = appTheme.border }
        }

        badgesRow.addView(badgeView(dateLabel, dateFg, dateBg, dateStroke, 7, 10f, startMarginDp = 5))
        if (dnStatus.isNotBlank() && !item.isDone) badgesRow.addView(badgeView(dnStatus, appTheme.dnText, appTheme.dnBg, appTheme.dnBorder, 7, 10f, startMarginDp = 5))
        subjectCol.addView(badgesRow)

        val checkBtn = compactButton(
            if (item.isDone) "✓ Готово" else "Готово",
            if (item.isDone) appTheme.successText else appTheme.textPrimary,
            if (item.isDone) appTheme.successBg else appTheme.bgSurface,
            if (item.isDone) appTheme.successBorder else appTheme.borderStrong,
            10, 12f, true, 11, 7, 1
        ) {
            HomeworkRepository.toggleDone(this@MainActivity, item.id)
            onHomeworkChanged()
        }
        topRow.addView(subjectCol); topRow.addView(checkBtn)
        card.addView(topRow)

        if (item.task.isNotBlank()) {
            card.addView(TextView(this).apply {
                text = item.task
                textSize = 14.5f
                setLineSpacing(dp(2).toFloat(), 1f)
                setTextColor(Color.parseColor(if (item.isDone) appTheme.textMuted else appTheme.textPrimary))
                if (item.isDone) paintFlags = paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
                setPadding(dp(14), dp(9), 0, 0)
                applyClickableLinks(this, if (item.isDone) appTheme.textMuted else appTheme.accent)
            })
        }

        if (item.files.isNotEmpty()) {
            val filesBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(9), 0, 0) }
            item.files.forEach { file ->
                val fRow = horizontalRow().apply {
                    background = roundedBg(appTheme.bgSurfaceDeep, appTheme.border, 10)
                    setPadding(dp(10), dp(7), dp(8), dp(7))
                    layoutParams = lpMatchWrap(bottomDp = 5)
                    setOnClickListener { handleHomeworkFileTap(item, file) }
                }
                val icon = if (file.isDownloaded) "📄" else "⬇"
                val sizeSuffix = file.formattedSize().let { if (it.isNotBlank()) " • $it" else "" }
                val textCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; layoutParams = lpWeight(1f, 6) }
                textCol.addView(TextView(this).apply {
                    text = "$icon ${file.name}"
                    textSize = 12.5f; setTypeface(null, Typeface.BOLD)
                    setTextColor(Color.parseColor(appTheme.textPrimary))
                    maxLines = 1; ellipsize = TextUtils.TruncateAt.MIDDLE
                })
                textCol.addView(TextView(this).apply {
                    text = if (file.isDownloaded) "Открыть$sizeSuffix" else "Скачать из Дневника"
                    textSize = 11f
                    setTextColor(Color.parseColor(appTheme.textMuted))
                })
                fRow.addView(textCol)
                if (file.isDownloaded) {
                    fRow.addView(compactButton("↗", appTheme.textSecondary, appTheme.bgSurface, appTheme.border, 8, 12.5f, true, 9, 5, 0) {
                        HomeworkRepository.shareFileExternal(this@MainActivity, file)
                    })
                }
                filesBox.addView(fRow)
            }
            card.addView(filesBox)
        }

        if (item.photoPaths.isNotEmpty()) {
            val hScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; setPadding(dp(14), dp(9), 0, 0) }
            val thumbsRow = horizontalRow()
            item.photoPaths.forEach { path ->
                val thumbFrame = FrameLayout(this).apply {
                    background = roundedBg(appTheme.bgSurfaceDeep, appTheme.border, 10)
                    setPadding(dp(2), dp(2), dp(2), dp(2))
                    layoutParams = LinearLayout.LayoutParams(dp(78), dp(78)).apply { marginEnd = dp(8) }
                    setOnClickListener { openPhotoViewer(path, item) }
                }
                thumbFrame.addView(ImageView(this).apply {
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    bindThumbnailAsync(this, path)
                    layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
                })
                thumbsRow.addView(thumbFrame)
            }
            hScroll.addView(thumbsRow)
            card.addView(hScroll)
        }

        if (isDn && !item.isDone) {
            card.addView(horizontalRow().apply {
                setPadding(dp(14), dp(8), 0, 0)
                addView(compactButton("Открыть / сдать в Дневнике ↗", appTheme.dnText, appTheme.dnBg, appTheme.dnBorder, 9, 12f, false, 10, 6, 1) {
                    openDnevnikAssignmentWeb(item)
                })
            })
        }
        return card
    }

    // =========================================================================
    // ВКЛАДКА 3: ОЦЕНКИ И КАЛЬКУЛЯТОР
    // =========================================================================

    private fun buildGradesTab(): ScrollView {
        val scroll = ScrollView(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(28))
        }
        scroll.addView(root)

        val gradesTopRow = horizontalRow().apply {
            setPadding(0, 0, dp(96), 0)
            layoutParams = lpMatchWrap()
        }
        gradesTopRow.addView(TextView(this).apply {
            text = "Оценки"
            textSize = 24f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor(appTheme.textPrimary))
            layoutParams = lpWeight(1f, 8)
        })
        root.addView(gradesTopRow)

        gradesStudentText = TextView(this).apply {
            textSize = 13f
            setTextColor(Color.parseColor(appTheme.textSecondary))
            setPadding(0, dp(3), 0, dp(10))
        }
        root.addView(gradesStudentText)

        val syncCard = cardColumn(appTheme.bgCard, appTheme.border, 14, 14, 11, 12)
        gradesSyncStatusText = TextView(this).apply {
            textSize = 12f
            setTextColor(Color.parseColor(appTheme.textSecondary))
            setPadding(0, 0, 0, dp(8))
        }
        syncCard.addView(gradesSyncStatusText)

        val syncRow = horizontalRow()
        gradesSyncBtn = compactButton("Войти через Дневник.ру", appTheme.primaryBtnText, appTheme.primaryBtnFill, appTheme.primaryBtnStroke, 10, 13f, true, 12, 9, 0) {
            startDnevnikLoginOrSync()
        }.apply { layoutParams = lpWeight(1f, 6) }
        gradesLogoutBtn = compactButton("Выйти", appTheme.dangerText, appTheme.dangerBg, appTheme.dangerBorder, 10, 12.5f, false, 12, 9, 0) {
            confirmDnevnikLogout()
        }.apply { visibility = View.GONE }
        syncRow.addView(gradesSyncBtn); syncRow.addView(gradesLogoutBtn)
        syncCard.addView(syncRow)
        root.addView(syncCard)

        gradesPeriodsScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            visibility = View.GONE
            setPadding(0, 0, 0, dp(12))
        }
        gradesPeriodsRow = horizontalRow()
        gradesPeriodsScroll.addView(gradesPeriodsRow)
        root.addView(gradesPeriodsScroll)

        gradesContentContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(gradesContentContainer)
        return scroll
    }

    private fun refreshGradesUi(animateList: Boolean = false) {
        if (gradesScroll == null || !::gradesContentContainer.isInitialized) {
            gradesTabDirty = true
            return
        }
        gradesTabDirty = false
        refreshDnevnikActionButtons()
        val snap = getSnapshotCached()

        if (snap == null) {
            gradesStudentText.text = "Подключи Дневник.ру, чтобы видеть оценки, аналитику и калькулятор"
            gradesPeriodsScroll.visibility = View.GONE
            gradesContentContainer.removeAllViews()
            gradesContentContainer.addView(TextView(this).apply {
                text = "После входа оценки, домашние задания и файлы загрузятся автоматически.\nПароль в приложении не хранится — вход идёт через официальный сайт."
                textSize = 13.5f
                setTextColor(Color.parseColor(appTheme.textSecondary))
                gravity = Gravity.CENTER
                setPadding(dp(18), dp(26), dp(18), dp(26))
                background = roundedBg(appTheme.bgCard, appTheme.border, 16)
            })
            return
        }

        val profile = snap.profile
        gradesStudentText.text = buildString {
            append(profile.studentName.ifBlank { "Ученик" })
            if (profile.groupName.isNotBlank()) append(" • ${profile.groupName}")
            if (profile.schoolName.isNotBlank()) append(" • ${profile.schoolName}")
        }

        gradesPeriodsRow.removeAllViews()
        if (profile.periods.isNotEmpty()) {
            gradesPeriodsScroll.visibility = View.VISIBLE
            profile.periods.forEach { period ->
                val selected = period.id == snap.selectedPeriodId
                val cached = DnevnikRepository.isPeriodCached(this, period.id)
                val prefix = when {
                    selected -> ""
                    cached -> "✓ "
                    else -> "↓ "
                }
                gradesPeriodsRow.addView(
                    compactButton(
                        "$prefix${period.name}",
                        if (selected) appTheme.accentText else if (cached) appTheme.textSecondary else appTheme.textMuted,
                        if (selected) appTheme.accentSoftBg else appTheme.bgCard,
                        if (selected) appTheme.accent else if (cached) appTheme.borderStrong else appTheme.border,
                        10, 12.5f, selected, 12, 8
                    ) {
                        selectDnevnikPeriod(if (selected) "refresh:${period.id}" else period.id)
                    }.apply { layoutParams = lpWrap(endDp = 6) }
                )
            }
        } else gradesPeriodsScroll.visibility = View.GONE

        gradesContentContainer.removeAllViews()
        val defaultPeriod = profile.periods.firstOrNull { it.isDefault } ?: profile.periods.lastOrNull()
        val activePeriod = profile.periods.firstOrNull { it.id == snap.selectedPeriodId }
        if (defaultPeriod != null && activePeriod != null && activePeriod.id != defaultPeriod.id) {
            gradesContentContainer.addView(horizontalRow().apply {
                background = roundedBg(appTheme.warnBg, appTheme.warnBorder, 12)
                setPadding(dp(12), dp(8), dp(10), dp(8))
                layoutParams = lpMatchWrap(bottomDp = 10)
                addView(TextView(this@MainActivity).apply {
                    text = "Архив: ${activePeriod.name}"
                    textSize = 12f; setTypeface(null, Typeface.BOLD)
                    setTextColor(Color.parseColor(appTheme.warnText))
                    layoutParams = lpWeight(1f)
                })
                addView(compactButton("↻", appTheme.infoText, appTheme.infoBg, appTheme.infoBorder, 9, 12f, true, 10, 5) {
                    selectDnevnikPeriod("refresh:${activePeriod.id}")
                }.apply { layoutParams = lpWrap(endDp = 6) })
                addView(compactButton("К текущему", appTheme.primaryBtnText, appTheme.primaryBtnFill, appTheme.primaryBtnStroke, 9, 11.5f, true, 10, 5) {
                    selectDnevnikPeriod(defaultPeriod.id)
                })
            })
        }

        gradesContentContainer.addView(buildGradesDashboardCard(snap))

        val subjects = snap.subjects
        if (subjects.isEmpty()) {
            gradesContentContainer.addView(TextView(this).apply {
                text = "За выбранный период оценок пока нет"
                textSize = 14f; setTextColor(Color.parseColor(appTheme.textMuted))
                gravity = Gravity.CENTER; setPadding(dp(16), dp(24), dp(16), dp(24))
                background = roundedBg(appTheme.bgCard, appTheme.border, 14)
            })
            return
        }

        val correctedList = DnevnikRepository.getCorrectedMarks(this, snap.selectedPeriodId)
        val remainingCorrections = correctedList.toMutableList()
        val correctionByMark = java.util.IdentityHashMap<DnevnikMarkEntry, DnevnikCorrectedMark>()
        subjects.forEach { subj ->
            subj.marks.forEach { mark ->
                val matched = DnevnikRepository.matchCorrection(mark, subj, remainingCorrections)
                if (matched != null) {
                    correctionByMark[mark] = matched
                    remainingCorrections.remove(matched)
                }
            }
        }

        val zone = ZoneId.systemDefault()
        fun markLessonDate(m: DnevnikMarkEntry): LocalDate? =
            if (m.dateEpochSec > 0L) runCatching { Instant.ofEpochSecond(m.dateEpochSec).atZone(zone).toLocalDate() }.getOrNull() else null
        fun markSortTimeMs(m: DnevnikMarkEntry): Long =
            maxOf(m.discoveredAtMs, correctionByMark[m]?.changedAtMs ?: 0L, m.dateEpochSec * 1000L)
        fun effectiveMarkDate(m: DnevnikMarkEntry): LocalDate? {
            val sortMs = markSortTimeMs(m)
            return if (sortMs > 0L) runCatching { Instant.ofEpochMilli(sortMs).atZone(zone).toLocalDate() }.getOrNull() else null
        }
        fun isBackdatedNewMark(m: DnevnikMarkEntry): Boolean {
            if (m.discoveredAtMs <= 0L) return false
            val lessonDate = markLessonDate(m) ?: return false
            val discoveredDate = runCatching { Instant.ofEpochMilli(m.discoveredAtMs).atZone(zone).toLocalDate() }.getOrNull() ?: return false
            return lessonDate != discoveredDate
        }

        val allRecentMarks = subjects.flatMap { subj -> subj.marks.map { mark -> subj to mark } }
            .sortedWith(compareByDescending<Pair<DnevnikSubjectGrades, DnevnikMarkEntry>> { markSortTimeMs(it.second) }.thenByDescending { it.second.dateEpochSec })

        val modeBar = horizontalRow().apply {
            background = roundedBg(appTheme.bgSurfaceDeep, appTheme.border, 12)
            setPadding(dp(4), dp(4), dp(4), dp(4))
            layoutParams = lpMatchWrap(bottomDp = 12)
        }
        modeBar.addView(
            compactButton(
                "По предметам (${subjects.size})",
                if (!showRecentGrades) appTheme.accentText else appTheme.textSecondary,
                if (!showRecentGrades) appTheme.accentSoftBg else appTheme.bgSurfaceDeep,
                if (!showRecentGrades) appTheme.accent else appTheme.bgSurfaceDeep,
                9, 12.5f, !showRecentGrades, 8, 8
            ) {
                if (showRecentGrades) { showRecentGrades = false; refreshGradesUi(animateList = true) }
            }.apply { layoutParams = lpWeight(1f, 4) }
        )
        modeBar.addView(
            compactButton(
                "Последние (${allRecentMarks.size})",
                if (showRecentGrades) appTheme.accentText else appTheme.textSecondary,
                if (showRecentGrades) appTheme.accentSoftBg else appTheme.bgSurfaceDeep,
                if (showRecentGrades) appTheme.accent else appTheme.bgSurfaceDeep,
                9, 12.5f, showRecentGrades, 8, 8
            ) {
                if (!showRecentGrades) { showRecentGrades = true; refreshGradesUi(animateList = true) }
            }.apply { layoutParams = lpWeight(1f, 0) }
        )
        gradesContentContainer.addView(modeBar)

        if (showRecentGrades) {
            if (allRecentMarks.isEmpty()) {
                gradesContentContainer.addView(TextView(this).apply {
                    text = "За выбранный период оценок пока нет"
                    textSize = 14f; setTextColor(Color.parseColor(appTheme.textMuted))
                    gravity = Gravity.CENTER; setPadding(dp(16), dp(24), dp(16), dp(24))
                    background = roundedBg(appTheme.bgCard, appTheme.border, 14)
                })
                return
            }

            val today = LocalDate.now()
            val groupedByDate = linkedMapOf<LocalDate?, MutableList<Pair<DnevnikSubjectGrades, DnevnikMarkEntry>>>()
            allRecentMarks.forEach { pair -> groupedByDate.getOrPut(effectiveMarkDate(pair.second)) { mutableListOf() }.add(pair) }

            groupedByDate.forEach { (date, entries) ->
                val dayHeader = when (date) {
                    null -> "Без даты"
                    today -> "Сегодня • ${date.format(shortDateFmt)}"
                    today.minusDays(1) -> "Вчера • ${date.format(shortDateFmt)}"
                    else -> "${dayShortRu(date.dayOfWeek)} • ${date.format(shortDateFmt)}"
                }
                val hdrRow = horizontalRow().apply { setPadding(dp(2), dp(6), dp(2), dp(6)) }
                hdrRow.addView(TextView(this).apply {
                    text = dayHeader.uppercase()
                    textSize = 11.5f; setTypeface(null, Typeface.BOLD)
                    setTextColor(Color.parseColor(appTheme.textSecondary))
                    layoutParams = lpWeight(1f)
                })
                hdrRow.addView(TextView(this).apply {
                    text = "${entries.size} шт."
                    textSize = 11f
                    setTextColor(Color.parseColor(appTheme.textMuted))
                })
                gradesContentContainer.addView(hdrRow)

                entries.forEach { (subj, mark) ->
                    val corr = correctionByMark[mark]
                    val (fg, bg, border) = markPaletteForNum(mark.numericValue)
                    val lessonDateStr = DnevnikRepository.formatEpochDate(mark.dateEpochSec)
                    val backdatedNew = corr == null && isBackdatedNewMark(mark)

                    val row = horizontalRow().apply {
                        background = roundedBg(
                            appTheme.bgCard,
                            if (corr != null) appTheme.successBorder else appTheme.border,
                            13,
                            strokeDp = if (corr != null) 2 else 1
                        )
                        setPadding(dp(12), dp(10), dp(12), dp(10))
                        layoutParams = lpMatchWrap(bottomDp = 7)
                        enablePressFeedback(0.985f)
                        setOnClickListener { openMarkDetailsDialog(subj, mark, corr) }
                    }
                    row.addView(TextView(this).apply {
                        text = mark.value; textSize = 16f; setTypeface(null, Typeface.BOLD)
                        setTextColor(Color.parseColor(fg)); background = roundedBg(bg, border, 10)
                        gravity = Gravity.CENTER
                        layoutParams = LinearLayout.LayoutParams(dp(36), dp(36)).apply { marginEnd = dp(11) }
                    })

                    val infoCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; layoutParams = lpWeight(1f) }
                    val topLine = horizontalRow()
                    topLine.addView(TextView(this).apply {
                        text = subj.name; textSize = 14.5f; setTypeface(null, Typeface.BOLD)
                        setTextColor(Color.parseColor(appTheme.textPrimary))
                        maxLines = 1; ellipsize = TextUtils.TruncateAt.END
                        layoutParams = lpWeight(1f, 8)
                    })
                    if (corr != null) {
                        topLine.addView(badgeView("${corr.oldValue} → ${corr.newValue}", appTheme.successText, appTheme.successBg, appTheme.successBorder, 7, 10f, 0).apply {
                            layoutParams = lpWrap(endDp = 6)
                        })
                    } else if (backdatedNew && lessonDateStr.isNotBlank()) {
                        topLine.addView(badgeView("🆕 за $lessonDateStr", appTheme.infoText, appTheme.infoBg, appTheme.infoBorder, 7, 10f, 0).apply {
                            layoutParams = lpWrap(endDp = 6)
                        })
                    }
                    if (subj.averageText.isNotBlank()) {
                        topLine.addView(TextView(this).apply {
                            text = "ср. ${subj.averageText}"; textSize = 11.5f
                            setTextColor(Color.parseColor(appTheme.textSecondary))
                        })
                    }
                    infoCol.addView(topLine)
                    infoCol.addView(TextView(this).apply {
                        text = buildString {
                            append(mark.workName.ifBlank { "Оценка" })
                            if (mark.lessonTopic.isNotBlank()) append(" • Тема: ${mark.lessonTopic}")
                            if (mark.comment.isNotBlank()) append(" • ${mark.comment}")
                            if (!mark.usedInAverage) append(" • не учитывается")
                        }
                        textSize = 12f; setTextColor(Color.parseColor(appTheme.textSecondary))
                        maxLines = 3; ellipsize = TextUtils.TruncateAt.END
                        setPadding(0, dp(2), 0, 0)
                    })
                    row.addView(infoCol)
                    gradesContentContainer.addView(row)
                }
            }
            if (animateList) animateListChildren(gradesContentContainer)
            return
        }

        if (correctedList.isNotEmpty()) {
            val corrHeader = horizontalRow().apply { setPadding(dp(2), 0, dp(2), dp(6)) }
            corrHeader.addView(TextView(this).apply {
                text = "Исправленные оценки"; textSize = 12.5f; setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor(appTheme.successText)); layoutParams = lpWeight(1f)
            })
            corrHeader.addView(TextView(this).apply {
                text = "Очистить"; textSize = 12f; setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor(appTheme.textMuted))
                setOnClickListener {
                    DnevnikRepository.clearCorrectedMarks(this@MainActivity)
                    refreshGradesUi()
                }
            })
            gradesContentContainer.addView(corrHeader)

            val corrScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; layoutParams = lpMatchWrap(bottomDp = 12) }
            val corrStrip = horizontalRow()
            correctedList.take(12).forEachIndexed { idx, corr ->
                val matchedEntry = correctionByMark.entries.firstOrNull { it.value === corr }
                val matchedSubj = subjects.firstOrNull { s ->
                    (corr.subjectId.isNotBlank() && s.id == corr.subjectId) ||
                            s.name.equals(corr.subjectName, ignoreCase = true)
                }
                val chip = horizontalRow().apply {
                    background = roundedBg(appTheme.successBg, appTheme.successBorder, 12)
                    setPadding(dp(9), dp(7), dp(11), dp(7))
                    layoutParams = lpWrap(endDp = if (idx < correctedList.size - 1) 7 else 0)
                    enablePressFeedback(0.95f)
                    setOnClickListener {
                        if (matchedSubj != null && matchedEntry != null) {
                            openMarkDetailsDialog(matchedSubj, matchedEntry.key, corr)
                        } else if (matchedSubj != null) {
                            openGradeCalculatorDialog(matchedSubj)
                        }
                    }
                }
                chip.addView(TextView(this).apply {
                    text = "${corr.oldValue} → ${corr.newValue}"
                    textSize = 13f; setTypeface(null, Typeface.BOLD)
                    setTextColor(Color.parseColor(appTheme.successText))
                    background = roundedBg(appTheme.bgCard, appTheme.successBorder, 8)
                    setPadding(dp(7), dp(4), dp(7), dp(4))
                    layoutParams = lpWrap(endDp = 8)
                })
                val corrTextCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                corrTextCol.addView(TextView(this).apply {
                    text = corr.subjectName; textSize = 12f; setTypeface(null, Typeface.BOLD)
                    setTextColor(Color.parseColor(appTheme.textPrimary)); maxLines = 1; layoutParams = lpWrap()
                })
                val dLabel = DnevnikRepository.formatEpochDate(corr.dateEpochSec)
                corrTextCol.addView(TextView(this).apply {
                    text = buildString {
                        if (dLabel.isNotBlank()) append("за $dLabel")
                        if (corr.workName.isNotBlank()) {
                            if (isNotEmpty()) append(" • ")
                            append(corr.workName)
                        }
                    }.ifBlank { "Оценка исправлена" }
                    textSize = 10.5f; setTextColor(Color.parseColor(appTheme.successText))
                    maxLines = 1; ellipsize = TextUtils.TruncateAt.END; layoutParams = lpWrap()
                })
                chip.addView(corrTextCol)
                corrStrip.addView(chip)
            }
            corrScroll.addView(corrStrip)
            gradesContentContainer.addView(corrScroll)
        }

        if (allRecentMarks.isNotEmpty()) {
            val recentHeader = horizontalRow().apply { setPadding(dp(2), 0, dp(2), dp(6)) }
            recentHeader.addView(TextView(this).apply {
                text = "Последние оценки"; textSize = 12.5f; setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor(appTheme.textSecondary)); layoutParams = lpWeight(1f)
            })
            recentHeader.addView(TextView(this).apply {
                text = "Вся лента →"; textSize = 12f; setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor(appTheme.accent))
                setOnClickListener { showRecentGrades = true; refreshGradesUi(animateList = true) }
            })
            gradesContentContainer.addView(recentHeader)

            val recentScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; layoutParams = lpMatchWrap(bottomDp = 12) }
            val recentStrip = horizontalRow()
            allRecentMarks.take(10).forEachIndexed { idx, (subj, mark) ->
                val corr = correctionByMark[mark]
                val (fg, bg, border) = markPaletteForNum(mark.numericValue)
                val backdatedNew = corr == null && isBackdatedNewMark(mark)
                val chip = horizontalRow().apply {
                    background = roundedBg(
                        appTheme.bgCard,
                        when {
                            corr != null -> appTheme.successBorder
                            backdatedNew -> appTheme.accent
                            else -> appTheme.border
                        },
                        12
                    )
                    setPadding(dp(8), dp(7), dp(10), dp(7))
                    layoutParams = lpWrap(endDp = if (idx < 9) 7 else 0)
                    enablePressFeedback(0.95f)
                    setOnClickListener { openMarkDetailsDialog(subj, mark, corr) }
                }
                chip.addView(TextView(this).apply {
                    text = if (corr != null) "${corr.oldValue}→${corr.newValue}" else mark.value
                    textSize = if (corr != null) 12.5f else 14f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(Color.parseColor(if (corr != null) appTheme.successText else fg))
                    background = roundedBg(
                        if (corr != null) appTheme.successBg else bg,
                        if (corr != null) appTheme.successBorder else border,
                        8
                    )
                    gravity = Gravity.CENTER
                    if (corr != null) {
                        minimumWidth = dp(28)
                        setPadding(dp(7), dp(4), dp(7), dp(4))
                        layoutParams = lpWrap(endDp = 7)
                    } else {
                        layoutParams = LinearLayout.LayoutParams(dp(28), dp(28)).apply { marginEnd = dp(7) }
                    }
                })
                val chipTextCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                chipTextCol.addView(TextView(this).apply {
                    text = subj.name; textSize = 12f; setTypeface(null, Typeface.BOLD)
                    setTextColor(Color.parseColor(appTheme.textPrimary)); maxLines = 1; layoutParams = lpWrap()
                })
                val dLabel = DnevnikRepository.formatEpochDate(mark.dateEpochSec)
                chipTextCol.addView(TextView(this).apply {
                    text = when {
                        corr != null && dLabel.isNotBlank() -> "испр. за $dLabel"
                        corr != null -> "испр."
                        backdatedNew && dLabel.isNotBlank() -> "🆕 за $dLabel"
                        dLabel.isNotBlank() -> dLabel
                        else -> mark.workName
                    }
                    textSize = 10.5f
                    setTextColor(
                        Color.parseColor(
                            when {
                                corr != null -> appTheme.successText
                                backdatedNew -> appTheme.infoText
                                else -> appTheme.textMuted
                            }
                        )
                    )
                    maxLines = 1; layoutParams = lpWrap()
                })
                chip.addView(chipTextCol)
                recentStrip.addView(chip)
            }
            recentScroll.addView(recentStrip)
            gradesContentContainer.addView(recentScroll)
        }

        val trendsById = snap.rating?.subjectChanges.orEmpty()
        val trendsByName = trendsById.values.associateBy { SubjectMatcher.canonicalKey(it.subjectName) }

        gradesContentContainer.addView(TextView(this).apply {
            text = "Предметы (оценка — детали, карточка — калькулятор и исправление)"
            textSize = 12f; setTextColor(Color.parseColor(appTheme.textMuted)); setPadding(0, dp(2), 0, dp(10))
        })

        subjects.forEach { subj ->
            val trend = trendsById[subj.id] ?: trendsByName[SubjectMatcher.canonicalKey(subj.name)]
            gradesContentContainer.addView(buildSubjectGradesCard(subj, trend, correctionByMark))
        }
        if (animateList) animateListChildren(gradesContentContainer)
    }

    private fun buildGradesDashboardCard(snap: DnevnikSnapshot): LinearLayout {
        val card = cardColumn(appTheme.bgCardElevated, appTheme.borderStrong, 18, 16, 15, 12)
        val validAverages = snap.subjects.mapNotNull { it.averageNumeric }
        val overallAvg = if (validAverages.isNotEmpty()) validAverages.average() else null
        val countedMarks = snap.subjects.flatMap { s -> s.marks.filter { it.usedInAverage && it.numericValue != null }.map { it.numericValue!! } }
        val totalMarks = countedMarks.size
        val c5 = countedMarks.count { it == 5 }; val c4 = countedMarks.count { it == 4 }
        val c3 = countedMarks.count { it == 3 }; val c2 = countedMarks.count { it <= 2 }
        val qualityPercent = if (totalMarks > 0) ((c5 + c4) * 100) / totalMarks else 0

        val heroRow = horizontalRow()
        val avgCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; layoutParams = lpWeight(1f) }
        avgCol.addView(TextView(this).apply { text = "Сводка успеваемости"; textSize = 12f; setTextColor(Color.parseColor(appTheme.accentText)) })
        avgCol.addView(TextView(this).apply {
            text = overallAvg?.let { String.format(Locale.US, "%.2f", it) } ?: "—"
            textSize = 30f; setTypeface(null, Typeface.BOLD); setTextColor(Color.parseColor(appTheme.textPrimary))
        })
        heroRow.addView(avgCol)

        val statsCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.END }
        statsCol.addView(badgeView("Качество: $qualityPercent%", appTheme.successText, appTheme.successBg, appTheme.successBorder, 10, 12f).apply {
            setPadding(dp(10), dp(4), dp(10), dp(4))
        })
        statsCol.addView(TextView(this).apply {
            text = "Всего оценок: $totalMarks"; textSize = 12f
            setTextColor(Color.parseColor(appTheme.textSecondary)); setPadding(0, dp(5), 0, 0)
        })
        heroRow.addView(statsCol)
        card.addView(heroRow)

        if (totalMarks > 0) {
            val distBar = horizontalRow().apply {
                background = roundedBg(appTheme.bgSurfaceDeep, appTheme.border, 100, 0)
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(8)).apply { topMargin = dp(10); bottomMargin = dp(8) }
            }
            listOf(c5 to appTheme.successBorder, c4 to appTheme.infoBorder, c3 to appTheme.warnBorder, c2 to appTheme.dangerBorder).forEach { (count, hex) ->
                if (count > 0) distBar.addView(TextView(this).apply {
                    setBackgroundColor(Color.parseColor(hex))
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, count.toFloat())
                })
            }
            card.addView(distBar)

            val countsRow = horizontalRow()
            listOf(Triple("5", c5, appTheme.successText), Triple("4", c4, appTheme.infoText), Triple("3", c3, appTheme.warnText), Triple("2", c2, appTheme.dangerText))
                .forEachIndexed { idx, (label, cnt, fg) ->
                    countsRow.addView(TextView(this).apply {
                        text = "$label × $cnt"; textSize = 12f; setTypeface(null, Typeface.BOLD)
                        setTextColor(Color.parseColor(fg)); gravity = Gravity.CENTER
                        layoutParams = lpWeight(1f, if (idx < 3) 4 else 0)
                    })
                }
            card.addView(countsRow)
        }

        if (validAverages.isNotEmpty()) {
            val f5 = validAverages.count { it >= 4.5 }; val f4 = validAverages.count { it >= 3.5 && it < 4.5 }
            val f3 = validAverages.count { it >= 2.5 && it < 3.5 }; val f2 = validAverages.count { it < 2.5 }
            val parts = buildList { if (f5 > 0) add("«5»: $f5"); if (f4 > 0) add("«4»: $f4"); if (f3 > 0) add("«3»: $f3"); if (f2 > 0) add("«2»: $f2") }
            card.addView(TextView(this).apply {
                text = "Прогноз итоговых: ${parts.joinToString("  •  ")}"
                textSize = 12.5f; setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor(appTheme.textSecondary)); setPadding(0, dp(10), 0, 0)
            })
        }

        data class ActionTip(val subj: DnevnikSubjectGrades, val text: String, val isWarning: Boolean)
        val tips = mutableListOf<ActionTip>()
        snap.subjects.forEach { subj ->
            val avg = subj.averageNumeric ?: return@forEach
            if (avg < 3.60) {
                val needed = DnevnikRepository.marksNeededForTarget(subj.marks, 3.5, 5)
                val hint = if (avg < 3.5 && needed != null && needed <= 4) "${subj.name}: ${String.format(Locale.US, "%.2f", avg)} (до 4: +$needed×5)"
                else "${subj.name}: ${String.format(Locale.US, "%.2f", avg)}"
                tips.add(ActionTip(subj, hint, isWarning = true))
            } else if (avg in 4.15..4.499) {
                val needed = DnevnikRepository.marksNeededForTarget(subj.marks, 4.5, 5)
                if (needed != null && needed in 1..3) tips.add(ActionTip(subj, "${subj.name}: +$needed×5 до «5»", isWarning = false))
            }
        }

        if (tips.isNotEmpty()) {
            card.addView(TextView(this).apply {
                text = "Нажми на предмет для расчёта исправления:"
                textSize = 11.5f; setTextColor(Color.parseColor(appTheme.textMuted)); setPadding(0, dp(10), 0, dp(6))
            })
            val tipsScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
            val tipsRow = horizontalRow()
            tips.take(6).forEachIndexed { idx, tip ->
                val bg = if (tip.isWarning) appTheme.warnBg else appTheme.successBg
                val br = if (tip.isWarning) appTheme.warnBorder else appTheme.successBorder
                val fg = if (tip.isWarning) appTheme.warnText else appTheme.successText
                tipsRow.addView(compactButton(tip.text, fg, bg, br, 10, 12f, true, 10, 7) {
                    openGradeCalculatorDialog(tip.subj)
                }.apply { layoutParams = lpWrap(endDp = if (idx < tips.size - 1) 6 else 0) })
            }
            tipsScroll.addView(tipsRow); card.addView(tipsScroll)
        }

        card.addView(compactButton("📊 Личная статистика и слабые места →", appTheme.accentText, appTheme.accentSoftBg, appTheme.borderStrong, 10, 12.5f, true, 12, 8) {
            openProfileScreen()
        }.apply { layoutParams = lpMatchWrap(topDp = 10) })
        return card
    }

    private fun buildSubjectGradesCard(
        subj: DnevnikSubjectGrades,
        trend: DnevnikSubjectRatingChange?,
        correctionByMark: java.util.IdentityHashMap<DnevnikMarkEntry, DnevnikCorrectedMark>? = null
    ): LinearLayout {
        val avg = subj.averageNumeric
        val (avgFg, avgBg, avgBorder) = when {
            avg == null -> Triple(appTheme.textMuted, appTheme.bgSurface, appTheme.border)
            avg >= 4.5 -> Triple(appTheme.successText, appTheme.successBg, appTheme.successBorder)
            avg >= 3.5 -> Triple(appTheme.infoText, appTheme.infoBg, appTheme.infoBorder)
            avg >= 2.5 -> Triple(appTheme.warnText, appTheme.warnBg, appTheme.warnBorder)
            else -> Triple(appTheme.dangerText, appTheme.dangerBg, appTheme.dangerBorder)
        }

        val card = cardColumn(appTheme.bgCard, appTheme.border, 14, 14, 12, 9).apply {
            enablePressFeedback(0.985f)
            setOnClickListener { openGradeCalculatorDialog(subj) }
        }

        val topRow = horizontalRow()
        topRow.addView(TextView(this).apply {
            text = subj.name; textSize = 15.5f; setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor(appTheme.textPrimary)); layoutParams = lpWeight(1f)
        })

        if (trend != null && trend.trend.isNotBlank()) {
            val isUp = trend.trend.equals("Up", true) || trend.trend.contains("↑")
            val isDown = trend.trend.equals("Down", true) || trend.trend.contains("↓")
            if (isUp || isDown) {
                val arrow = if (isUp) "↑" else "↓"
                val label = if (trend.changeValue.isNotBlank()) "$arrow ${trend.changeValue}" else arrow
                topRow.addView(badgeView(label, if (isUp) appTheme.successText else appTheme.dangerText, if (isUp) appTheme.successBg else appTheme.dangerBg, if (isUp) appTheme.successBorder else appTheme.dangerBorder, 8, 11.5f, 6, 0))
            }
        }

        val avgLabel = subj.averageText.ifBlank { avg?.let { String.format(Locale.US, "%.2f", it) } ?: "—" }
        topRow.addView(badgeView(avgLabel, avgFg, avgBg, avgBorder, 10, 13.5f, 8).apply { setPadding(dp(10), dp(3), dp(10), dp(3)) })
        card.addView(topRow)

        if (subj.marks.isEmpty()) {
            card.addView(TextView(this).apply {
                text = "Оценок пока нет • нажми для калькулятора"; textSize = 12f
                setTextColor(Color.parseColor(appTheme.textMuted)); setPadding(0, dp(6), 0, 0)
            })
        } else {
            val hScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; setPadding(0, dp(8), 0, dp(4)) }
            val marksRow = horizontalRow()
            subj.marks.forEach { m ->
                val corr = correctionByMark?.get(m)
                val (mFg, mBg, mBr) = markPaletteFor(m.value)
                marksRow.addView(
                    badgeView(
                        if (corr != null) "${corr.oldValue}→${corr.newValue}" else m.value,
                        if (corr != null) appTheme.successText else mFg,
                        if (corr != null) appTheme.successBg else mBg,
                        if (corr != null) appTheme.successBorder else mBr,
                        8,
                        if (corr != null) 12.5f else 13.5f,
                        strokeDp = if (corr != null) 2 else 1
                    ).apply {
                        setPadding(dp(10), dp(5), dp(10), dp(5))
                        layoutParams = lpWrap(endDp = 6)
                        setOnClickListener { openMarkDetailsDialog(subj, m, corr) }
                    }
                )
            }
            hScroll.addView(marksRow); card.addView(hScroll)
        }

        val hintParts = mutableListOf<String>()
        if (avg != null) {
            val target = if (avg < 3.5) 3.5 else if (avg < 4.5) 4.5 else null
            if (target != null) {
                val needed = DnevnikRepository.marksNeededForTarget(subj.marks, target, 5)
                if (needed != null && needed in 1..15) {
                    hintParts.add("До ${if (target == 4.5) "5" else "4"} (%.1f): +$needed×5".format(Locale.US, target))
                }
            }
        }
        hintParts.add("Исправить / рассчитать →")

        card.addView(TextView(this).apply {
            text = hintParts.joinToString(" • "); textSize = 11.5f
            setTextColor(Color.parseColor(appTheme.textMuted)); setPadding(0, dp(4), 0, 0)
        })
        return card
    }

    private fun openMarkDetailsDialog(
        subj: DnevnikSubjectGrades,
        mark: DnevnikMarkEntry,
        correction: DnevnikCorrectedMark? = null
    ) {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg(appTheme.dialogBg, appTheme.borderStrong, 18)
            setPadding(dp(18), dp(16), dp(18), dp(16))
        }
        val (fg, bg, border) = markPaletteFor(mark.value)

        val topRow = horizontalRow().apply { layoutParams = lpMatchWrap(bottomDp = 12) }
        topRow.addView(TextView(this).apply {
            text = mark.value; textSize = 22f; setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor(fg)); background = roundedBg(bg, border, 12, 2); gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginEnd = dp(12) }
        })

        val headCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; layoutParams = lpWeight(1f) }
        headCol.addView(TextView(this).apply {
            text = subj.name; textSize = 17.5f; setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor(appTheme.textPrimary))
        })
        val dateStr = DnevnikRepository.formatEpochDate(mark.dateEpochSec)
        val metaLine = buildString {
            if (dateStr.isNotBlank()) append(dateStr)
            if (mark.lessonNumber > 0) { if (isNotEmpty()) append(" • "); append("${mark.lessonNumber} урок") }
            if (subj.averageText.isNotBlank()) { if (isNotEmpty()) append(" • "); append("ср. ${subj.averageText}") }
        }
        if (metaLine.isNotBlank()) {
            headCol.addView(TextView(this).apply {
                text = metaLine; textSize = 12.5f; setTextColor(Color.parseColor(appTheme.textSecondary)); setPadding(0, dp(2), 0, 0)
            })
        }
        topRow.addView(headCol); wrapper.addView(topRow)

        if (correction != null) {
            val corrBox = cardColumn(appTheme.successBg, appTheme.successBorder, 12, 12, 9, 8)
            corrBox.addView(TextView(this).apply {
                text = "Оценка исправлена"
                textSize = 11f
                setTextColor(Color.parseColor(appTheme.successText))
            })
            val changedLabel = if (correction.changedAtMs > 0L) " • заметили ${syncFmt.format(Date(correction.changedAtMs))}" else ""
            corrBox.addView(TextView(this).apply {
                text = "Было ${correction.oldValue} → стало ${correction.newValue}$changedLabel"
                textSize = 13.5f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor(appTheme.successText))
                setPadding(0, dp(2), 0, 0)
            })
            wrapper.addView(corrBox)
        }

        fun detailBlock(label: String, value: String, isTopic: Boolean = false) {
            if (value.isBlank()) return
            val box = cardColumn(if (isTopic) appTheme.dnBg else appTheme.bgSurface, if (isTopic) appTheme.dnBorder else appTheme.border, 12, 12, 9, 8)
            box.addView(TextView(this).apply { text = label; textSize = 11f; setTextColor(Color.parseColor(if (isTopic) appTheme.dnText else appTheme.textMuted)) })
            box.addView(TextView(this).apply {
                text = value; textSize = 13.5f; if (isTopic) setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor(if (isTopic) appTheme.dnText else appTheme.textPrimary)); setPadding(0, dp(2), 0, 0)
            })
            wrapper.addView(box)
        }

        detailBlock("Вид работы", mark.workName)
        detailBlock("Тема урока", mark.lessonTopic, isTopic = true)
        detailBlock("Комментарий учителя", mark.comment)

        if (!mark.usedInAverage) {
            wrapper.addView(TextView(this).apply {
                text = "Эта оценка не учитывается в расчёте среднего балла."; textSize = 12f
                setTextColor(Color.parseColor(appTheme.warnText)); setPadding(0, dp(2), 0, dp(8))
            })
        }

        val btnRow = horizontalRow().apply { setPadding(0, dp(6), 0, 0) }
        btnRow.addView(compactButton("Калькулятор", appTheme.accentText, appTheme.accentSoftBg, appTheme.accent, 11, 13f, true, 12, 10) {
            dialog.dismiss(); openGradeCalculatorDialog(subj)
        }.apply { layoutParams = lpWeight(1f, 8) })
        btnRow.addView(compactButton("Закрыть", appTheme.primaryBtnText, appTheme.primaryBtnFill, appTheme.primaryBtnStroke, 11, 13f, true, 12, 10) {
            dialog.dismiss()
        }.apply { layoutParams = lpWeight(1f, 0) })
        wrapper.addView(btnRow)

        val rootContainer = FrameLayout(this).apply { setPadding(dp(16), dp(16), dp(16), dp(16)); addView(wrapper) }
        dialog.setContentView(rootContainer)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        animateViewIn(wrapper, translateYDp = 12f, durationMs = 200L)
        dialog.show()
    }private fun openGradeCalculatorDialog(subj: DnevnikSubjectGrades) {
        val countedEntries = subj.marks.mapIndexedNotNull { index, entry ->
            if (entry.usedInAverage && entry.numericValue != null) index to entry else null
        }
        val editedMarks = mutableMapOf<Int, Int?>()
        val simulated = mutableListOf<Int>()
        var selectedMarkIndex: Int? = null

        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg(appTheme.dialogBg, appTheme.borderStrong, 18)
            setPadding(dp(18), dp(16), dp(18), dp(16))
        }

        wrapper.addView(TextView(this).apply {
            text = subj.name; textSize = 18f; setTypeface(null, Typeface.BOLD); setTextColor(Color.parseColor(appTheme.textPrimary))
        })
        val tvResult = TextView(this).apply {
            textSize = 16.5f; setTypeface(null, Typeface.BOLD); setTextColor(Color.parseColor(appTheme.accent)); setPadding(0, dp(6), 0, dp(2))
        }
        val tvForecast = TextView(this).apply {
            textSize = 12.5f; setTextColor(Color.parseColor(appTheme.textSecondary)); setPadding(0, 0, 0, dp(12))
        }
        wrapper.addView(tvResult); wrapper.addView(tvForecast)

        val currentMarksRow = horizontalRow()
        val editPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg(appTheme.bgSurface, appTheme.borderStrong, 12)
            setPadding(dp(10), dp(9), dp(10), dp(9))
            layoutParams = lpMatchWrap(topDp = 6, bottomDp = 8)
            visibility = View.GONE
        }
        val editTitle = TextView(this).apply {
            textSize = 12.5f; setTypeface(null, Typeface.BOLD); setTextColor(Color.parseColor(appTheme.accentText)); setPadding(0, 0, 0, dp(2))
        }
        val editSubtitle = TextView(this).apply {
            textSize = 11.5f; setTextColor(Color.parseColor(appTheme.textSecondary)); setPadding(0, 0, 0, dp(6)); visibility = View.GONE
        }
        val editButtonsRow = horizontalRow()
        val editSecondaryRow = horizontalRow().apply { setPadding(0, dp(6), 0, 0) }
        editPanel.addView(editTitle); editPanel.addView(editSubtitle); editPanel.addView(editButtonsRow); editPanel.addView(editSecondaryRow)

        val tvAdded = TextView(this).apply {
            textSize = 12.5f; setTextColor(Color.parseColor(appTheme.textSecondary)); setPadding(0, dp(4), 0, dp(8))
        }

        lateinit var refreshAll: () -> Unit

        fun buildEditPanelFor(entryIdx: Int, entry: DnevnikMarkEntry, originalVal: Int) {
            editTitle.text = "Исправить оценку (было $originalVal):"
            val meta = buildString {
                val d = DnevnikRepository.formatEpochDate(entry.dateEpochSec)
                if (d.isNotBlank()) append(d)
                if (entry.workName.isNotBlank()) { if (isNotEmpty()) append(" • "); append(entry.workName) }
                if (entry.lessonTopic.isNotBlank()) { if (isNotEmpty()) append("\n"); append("Тема: ${entry.lessonTopic}") }
            }
            if (meta.isNotBlank()) { editSubtitle.text = meta; editSubtitle.visibility = View.VISIBLE }
            else editSubtitle.visibility = View.GONE

            editButtonsRow.removeAllViews(); editSecondaryRow.removeAllViews()
            listOf(5, 4, 3, 2).forEachIndexed { idx, newVal ->
                val (fg, bg, br) = markPaletteForNum(newVal)
                editButtonsRow.addView(compactButton("На $newVal", fg, bg, br, 9, 13f, true, 6, 8) {
                    if (newVal == originalVal) editedMarks.remove(entryIdx) else editedMarks[entryIdx] = newVal
                    selectedMarkIndex = null; refreshAll()
                }.apply { layoutParams = lpWeight(1f, if (idx < 3) 5 else 0) })
            }
            editSecondaryRow.addView(compactButton("Убрать из расчёта", appTheme.dangerText, appTheme.dangerBg, appTheme.dangerBorder, 9, 12f, false, 8, 7) {
                editedMarks[entryIdx] = null; selectedMarkIndex = null; refreshAll()
            }.apply { layoutParams = lpWeight(1.3f, 6) })
            editSecondaryRow.addView(compactButton("Оставить $originalVal", appTheme.textSecondary, appTheme.bgSurfaceDeep, appTheme.border, 9, 12f, false, 8, 7) {
                editedMarks.remove(entryIdx); selectedMarkIndex = null; refreshAll()
            }.apply { layoutParams = lpWeight(1f, 0) })
        }

        refreshAll = {
            currentMarksRow.removeAllViews()
            countedEntries.forEach { (idx, entry) ->
                val orig = entry.numericValue!!
                val isEdited = editedMarks.containsKey(idx)
                val replacement = editedMarks[idx]
                val isSelected = selectedMarkIndex == idx
                val label = when { !isEdited -> "$orig"; replacement == null -> "×$orig"; else -> "$orig→$replacement" }
                val effVal = if (isEdited) replacement else orig
                val (fg, bg, br) = if (isEdited && replacement == null) {
                    Triple(appTheme.textMuted, appTheme.bgSurfaceDeep, if (isSelected) appTheme.accent else appTheme.border)
                } else markPaletteForNum(effVal, isSelected)

                currentMarksRow.addView(compactButton(label, fg, bg, br, 9, 13.5f, isEdited || isSelected, 10, 7, if (isSelected || isEdited) 2 else 1) {
                    if (selectedMarkIndex == idx) selectedMarkIndex = null
                    else { selectedMarkIndex = idx; buildEditPanelFor(idx, entry, orig) }
                    refreshAll()
                }.apply { layoutParams = lpWrap(endDp = 6) })
            }

            editPanel.visibility = if (selectedMarkIndex != null) View.VISIBLE else View.GONE
            val baseNums = countedEntries.map { it.second.numericValue!!.toDouble() }
            val modifiedExisting = countedEntries.mapNotNull { (idx, entry) ->
                if (editedMarks.containsKey(idx)) editedMarks[idx]?.toDouble() else entry.numericValue!!.toDouble()
            }
            val combined = modifiedExisting + simulated.map { it.toDouble() }
            val baseAvg = if (baseNums.isNotEmpty()) baseNums.average() else null
            val newAvg = if (combined.isNotEmpty()) combined.average() else null

            val curText = subj.averageText.ifBlank { baseAvg?.let { String.format(Locale.US, "%.2f", it) } ?: "—" }
            val simText = newAvg?.let { String.format(Locale.US, "%.2f", it) } ?: "—"
            val deltaText = if (baseAvg != null && newAvg != null && abs(newAvg - baseAvg) >= 0.005) String.format(Locale.US, " (%+.2f)", newAvg - baseAvg) else ""

            tvResult.text = "Было: $curText  →  Станет: $simText$deltaText"
            tvResult.setTextColor(Color.parseColor(when {
                baseAvg != null && newAvg != null && newAvg > baseAvg + 0.005 -> appTheme.successText
                baseAvg != null && newAvg != null && newAvg < baseAvg - 0.005 -> appTheme.dangerText
                else -> appTheme.accent
            }))

            val roundMark = when { newAvg == null -> "—"; newAvg >= 4.5 -> "5"; newAvg >= 3.5 -> "4"; newAvg >= 2.5 -> "3"; else -> "2" }
            tvForecast.text = buildString {
                append("Прогноз в триместре: «$roundMark»")
                if (editedMarks.isNotEmpty()) append(" • Исправлено оценок: ${editedMarks.size}")
            }
            tvAdded.text = if (simulated.isEmpty()) "Добавить новые оценки:" else "Добавлено (${simulated.size}): ${simulated.joinToString(", ")}"
        }

        if (countedEntries.isNotEmpty()) {
            wrapper.addView(TextView(this).apply {
                text = "Текущие оценки (нажми, чтобы исправить или убрать):"; textSize = 12f
                setTextColor(Color.parseColor(appTheme.textSecondary)); setPadding(0, 0, 0, dp(6))
            })
            wrapper.addView(HorizontalScrollView(this).apply {
                isHorizontalScrollBarEnabled = false; setPadding(0, 0, 0, dp(4)); addView(currentMarksRow)
            })
            wrapper.addView(editPanel)
        }

        wrapper.addView(tvAdded)
        val addRow = horizontalRow().apply { layoutParams = lpMatchWrap(bottomDp = 8) }
        listOf(5, 4, 3, 2).forEachIndexed { i, markVal ->
            val (fg, bg, br) = markPaletteForNum(markVal)
            addRow.addView(compactButton("+$markVal", fg, bg, br, 10, 15f, true, 8, 10) {
                simulated.add(markVal); refreshAll()
            }.apply { layoutParams = lpWeight(1f, if (i < 3) 6 else 0) })
        }
        wrapper.addView(addRow)

        val ctrlRow = horizontalRow().apply { layoutParams = lpMatchWrap(bottomDp = 12) }
        ctrlRow.addView(compactButton("Убрать добавленную", appTheme.textSecondary, appTheme.bgSurface, appTheme.border, 10, 12f, false, 8, 9) {
            if (simulated.isNotEmpty()) { simulated.removeAt(simulated.lastIndex); refreshAll() }
        }.apply { layoutParams = lpWeight(1.25f, 6) })
        ctrlRow.addView(compactButton("Сбросить всё", appTheme.dangerText, appTheme.dangerBg, appTheme.dangerBorder, 10, 12f, false, 8, 9) {
            editedMarks.clear(); simulated.clear(); selectedMarkIndex = null; refreshAll()
        }.apply { layoutParams = lpWeight(0.9f, 0) })
        wrapper.addView(ctrlRow)

        wrapper.addView(compactButton("Закрыть", appTheme.primaryBtnText, appTheme.primaryBtnFill, appTheme.primaryBtnStroke, 12, 14f, true, 12, 11) {
            dialog.dismiss()
        }.apply { layoutParams = lpMatchWrap() })

        refreshAll()

        val rootContainer = FrameLayout(this).apply { setPadding(dp(16), dp(16), dp(16), dp(16)); addView(wrapper) }
        dialog.setContentView(rootContainer)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        animateViewIn(wrapper, translateYDp = 12f, durationMs = 200L)
        dialog.show()
    }

    // =========================================================================
    // ПРОСМОТР ФОТО И ДИАЛОГ ДОМАШКИ
    // =========================================================================

    private fun openPhotoViewer(path: String, item: HomeworkItem) {
        val bitmap = HomeworkRepository.loadFullBitmap(path)
        if (bitmap == null) {
            Toast.makeText(this, "Не удалось открыть фото", Toast.LENGTH_SHORT).show()
            return
        }

        val dialog = Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }

        root.addView(ZoomableImageView(this).apply {
            setImageBitmap(bitmap)
            layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        })

        val topBar = horizontalRow().apply {
            setBackgroundColor(Color.parseColor("#B00B1120"))
            setPadding(dp(16), dp(14), dp(16), dp(14))
            layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP)
        }
        val titleCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; layoutParams = lpWeight(1f) }
        titleCol.addView(TextView(this).apply {
            text = item.subject + if (item.dueLabel.isNotBlank()) " • ${item.dueLabel}" else ""
            textSize = 15f; setTypeface(null, Typeface.BOLD); setTextColor(Color.WHITE)
        })
        titleCol.addView(TextView(this).apply {
            text = "Приближай двумя пальцами или двойным касанием"
            textSize = 11.5f; setTextColor(Color.parseColor("#94A3B8"))
        })
        topBar.addView(titleCol)
        topBar.addView(compactButton("Закрыть", "#FFFFFF", "#1E293B", "#475569", 10, 13f, false, 12, 8) { dialog.dismiss() })
        root.addView(topBar)

        if (item.task.isNotBlank()) {
            root.addView(TextView(this).apply {
                text = item.task; textSize = 13.5f; setTextColor(Color.parseColor("#F8FAFC"))
                setBackgroundColor(Color.parseColor("#B00B1120"))
                setPadding(dp(16), dp(12), dp(16), dp(16))
                layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM)
            })
        }
        dialog.setContentView(root)
        dialog.show()
    }

    private fun getScheduleSubjectChips(): List<String> {
        cachedSubjectChips?.let { return it }
        val result = linkedSetOf<String>()
        listOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY, DayOfWeek.SATURDAY).forEach { day ->
            ScheduleRepository.lessonsForDay(this, day, settings.subgroup).forEach { lesson ->
                val s = lesson.subject.trim()
                if (s.isNotEmpty() && !s.equals("Разговоры о важном", true) && !s.equals("Россия — мои горизонты", true)) {
                    result.add(s)
                }
            }
        }
        if (result.isEmpty()) {
            result.addAll(listOf("Алгебра", "Геометрия", "Информатика", "Русский язык", "Литература", "Английский язык", "Физика", "Химия", "История", "Обществознание", "Биология", "География"))
        }
        return result.toList().also { cachedSubjectChips = it }
    }

    private fun formatBytesRu(bytes: Long): String = when {
        bytes <= 0L -> ""
        bytes < 1024L -> "$bytes Б"
        bytes < 1024L * 1024L -> "${(bytes / 1024L).coerceAtLeast(1L)} КБ"
        else -> String.format(Locale.US, "%.1f МБ", bytes / (1024.0 * 1024.0))
    }

    private fun openHomeworkDialog(existing: HomeworkItem?) {
        dialogPhotos = (existing?.photoPaths ?: emptyList()).toMutableList()
        dialogFiles = (existing?.files ?: emptyList()).toMutableList()
        val initialPhotoPaths = dialogPhotos.toSet()
        val initialFilePaths = dialogFiles.mapNotNull { it.localPath.takeIf(String::isNotBlank) }.toSet()

        val initialSubject = existing?.subject ?: ""
        dialogCurrentSubject = initialSubject.ifBlank { "Домашка" }

        fun resolveNextLessonForSubject(subj: String): LocalDate {
            val targetCanon = SubjectMatcher.canonicalKey(subj.trim())
            val today = LocalDate.now()
            return (1L..30L).asSequence().map { today.plusDays(it) }.firstOrNull { d ->
                val dayLessons = getLessonsForDateCached(d)
                if (targetCanon.isBlank()) dayLessons.isNotEmpty()
                else dayLessons.any { SubjectMatcher.canonicalKey(it.subject) == targetCanon }
            } ?: today.plusDays(1)
        }

        var manualDuePicked = existing != null
        val initialDue = existing?.dueLabel ?: "На ${resolveNextLessonForSubject(initialSubject).format(shortDateFmt)}"

        var saved = false
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val outerFrame = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(20), dp(14), dp(20)) }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg(appTheme.dialogBg, appTheme.borderStrong, 18)
            setPadding(dp(16), dp(16), dp(16), dp(14))
        }
        outerFrame.addView(card)

        val dialogTitle = when {
            existing == null -> "Новое домашнее задание"
            DnevnikRepository.isFromDnevnik(existing) -> "Задание из Дневника.ру"
            else -> "Редактировать домашку"
        }
        val headerRow = horizontalRow().apply { layoutParams = lpMatchWrap(bottomDp = 10) }
        headerRow.addView(TextView(this).apply {
            text = dialogTitle; textSize = 17f; maxLines = 1; ellipsize = TextUtils.TruncateAt.END; setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor(appTheme.textPrimary)); layoutParams = lpWeight(1f, 8)
        })
        headerRow.addView(compactButton("✕", appTheme.textSecondary, appTheme.bgSurface, appTheme.border, 8, 13f, true, 10, 5) { dialog.cancel() })
        card.addView(headerRow)

        val scroll = ScrollView(this).apply { layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f) }
        val layout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(layout); card.addView(scroll)

        val etSubject = styledInput("Предмет (или выбери ниже)", initialSubject).apply { layoutParams = lpMatchWrap(bottomDp = 6) }
        layout.addView(etSubject)

        val etTask = styledInput("Что задано (например: §14, № 215-218)", existing?.task ?: "", 2, 5).apply { layoutParams = lpMatchWrap(bottomDp = 8) }
        val etDue = styledInput("Срок (например: На 11.12)", initialDue).apply { layoutParams = lpMatchWrap(bottomDp = 6) }

        val subjScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; setPadding(0, dp(2), 0, dp(10)) }
        val subjRow = horizontalRow()
        getScheduleSubjectChips().forEach { s ->
            subjRow.addView(compactButton(s, appTheme.infoText, appTheme.infoBg, appTheme.infoBorder, 10, 11.5f, false, 10, 6) {
                etSubject.setText(s); dialogCurrentSubject = s
                if (!manualDuePicked) etDue.setText("На ${resolveNextLessonForSubject(s).format(shortDateFmt)}")
            }.apply { layoutParams = lpWrap(endDp = 6) })
        }
        subjScroll.addView(subjRow); layout.addView(subjScroll)
        layout.addView(etTask)

        Regex("https?://[^\\s<>\"'()]+", RegexOption.IGNORE_CASE).findAll(existing?.task.orEmpty())
            .map { it.value.trimEnd('.', ',', ';', ')', '!') }.distinct().forEach { linkUrl ->
                layout.addView(TextView(this).apply {
                    text = "🔗 Открыть ссылку: $linkUrl"; textSize = 12f; maxLines = 1; ellipsize = TextUtils.TruncateAt.MIDDLE
                    setTypeface(null, Typeface.BOLD); setTextColor(Color.parseColor(appTheme.accent))
                    background = roundedBg(appTheme.infoBg, appTheme.infoBorder, 9)
                    setPadding(dp(10), dp(7), dp(10), dp(7)); layoutParams = lpMatchWrap(bottomDp = 6)
                    setOnClickListener {
                        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(linkUrl))) }
                            .onFailure { Toast.makeText(this@MainActivity, "Не удалось открыть ссылку", Toast.LENGTH_SHORT).show() }
                    }
                })
            }

        layout.addView(etDue)

        val dueRow = horizontalRow().apply { setPadding(0, 0, 0, dp(12)) }
        dueRow.addView(compactButton("След. урок", appTheme.textPrimary, appTheme.bgSurface, appTheme.border, 10, 11.5f, false, 8, 7) {
            manualDuePicked = false; etDue.setText("На ${resolveNextLessonForSubject(etSubject.text.toString()).format(shortDateFmt)}")
        }.apply { layoutParams = lpWeight(1f, 6) })
        dueRow.addView(compactButton("На завтра", appTheme.textPrimary, appTheme.bgSurface, appTheme.border, 10, 11.5f, false, 8, 7) {
            manualDuePicked = true; etDue.setText("На ${LocalDate.now().plusDays(1).format(shortDateFmt)}")
        }.apply { layoutParams = lpWeight(1f, 6) })
        dueRow.addView(compactButton("Календарь", appTheme.textPrimary, appTheme.bgSurface, appTheme.border, 10, 11.5f, false, 8, 7) {
            val today = LocalDate.now()
            DatePickerDialog(this@MainActivity, dialogAlertThemeId(), { _, y, m, d ->
                manualDuePicked = true; etDue.setText("На ${LocalDate.of(y, m + 1, d).format(shortDateFmt)}")
            }, today.year, today.monthValue - 1, today.dayOfMonth).show()
        }.apply { layoutParams = lpWeight(1f, 0) })
        layout.addView(dueRow)

        layout.addView(TextView(this).apply {
            text = "Файлы (документы, PDF, презентации)"; textSize = 13f; setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor(appTheme.textPrimary)); setPadding(0, dp(2), 0, dp(6))
        })

        val hasWorkLink = existing != null && (existing.workUrl.isNotBlank() || DnevnikRepository.isFromDnevnik(existing))
        val fileActionsRow = horizontalRow().apply { setPadding(0, 0, 0, dp(8)) }
        fileActionsRow.addView(compactButton("+ Прикрепить файл", appTheme.accentText, appTheme.accentSoftBg, appTheme.accent, 10, 12.5f, true, 10, 9) {
            launchFilesForHomework()
        }.apply { layoutParams = lpWeight(1f, if (hasWorkLink) 6 else 0) })
        if (hasWorkLink && existing != null) {
            fileActionsRow.addView(compactButton("Сдать в Дневник ↗", appTheme.dnText, appTheme.dnBg, appTheme.dnBorder, 10, 12.5f, true, 10, 9) {
                openDnevnikAssignmentWeb(existing)
            }.apply { layoutParams = lpWeight(1f, 0) })
        }
        layout.addView(fileActionsRow)

        dialogFilesContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; layoutParams = lpMatchWrap(bottomDp = 10) }
        layout.addView(dialogFilesContainer); refreshDialogFilesContainer()

        layout.addView(TextView(this).apply {
            text = "Фотографии задания"; textSize = 13f; setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor(appTheme.textPrimary)); setPadding(0, dp(2), 0, dp(6))
        })

        val photoButtonsRow = horizontalRow().apply { setPadding(0, 0, 0, dp(8)) }
        photoButtonsRow.addView(compactButton("📷 Сфоткать", appTheme.infoText, appTheme.infoBg, appTheme.infoBorder, 10, 12.5f, false, 10, 9) {
            launchCameraForHomework()
        }.apply { layoutParams = lpWeight(1f, 6) })
        photoButtonsRow.addView(compactButton("🖼️ Из галереи", appTheme.textPrimary, appTheme.bgSurface, appTheme.border, 10, 12.5f, false, 10, 9) {
            launchGalleryForHomework()
        }.apply { layoutParams = lpWeight(1f, 0) })
        layout.addView(photoButtonsRow)

        val photosScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; layoutParams = lpMatchWrap(bottomDp = 6) }
        dialogPhotosStrip = horizontalRow(); photosScroll.addView(dialogPhotosStrip); layout.addView(photosScroll)
        refreshDialogPhotosStrip()

        val bottomBar = horizontalRow().apply { setPadding(0, dp(10), 0, 0) }
        if (existing != null) {
            bottomBar.addView(compactButton("Удалить", appTheme.dangerText, appTheme.dangerBg, appTheme.dangerBorder, 10, 13f, false, 12, 10) {
                saved = true; deleteHomeworkItemSafely(existing); dialog.dismiss(); onHomeworkChanged()
            }.apply { layoutParams = lpWrap(endDp = 8) })
        }
        bottomBar.addView(TextView(this).apply { layoutParams = lpWeight(1f) })
        bottomBar.addView(compactButton("Отмена", appTheme.textSecondary, appTheme.bgSurface, appTheme.border, 10, 13f, false, 12, 10) { dialog.cancel() }.apply { layoutParams = lpWrap(endDp = 8) })
        bottomBar.addView(compactButton("Сохранить", appTheme.primaryBtnText, appTheme.primaryBtnFill, appTheme.primaryBtnStroke, 10, 13f, true, 16, 10) {
            val subj = etSubject.text.toString().trim().ifEmpty { "Домашка" }
            val taskText = etTask.text.toString().trim()
            if (taskText.isEmpty() && dialogPhotos.isEmpty() && dialogFiles.isEmpty()) {
                Toast.makeText(this, "Напиши задание, прикрепи фото или файл", Toast.LENGTH_SHORT).show()
                return@compactButton
            }
            saved = true
            HomeworkRepository.upsert(
                this,
                HomeworkItem(
                    id = existing?.id ?: UUID.randomUUID().toString(),
                    subject = subj, task = taskText, dueLabel = etDue.text.toString().trim(),
                    photoPaths = dialogPhotos.toList(), isDone = existing?.isDone ?: false,
                    createdAt = existing?.createdAt ?: System.currentTimeMillis(),
                    files = dialogFiles.toList(), workUrl = existing?.workUrl ?: ""
                )
            )
            dialog.dismiss(); onHomeworkChanged()
        })
        card.addView(bottomBar)

        dialog.setOnCancelListener {
            if (!saved) {
                dialogPhotos.filter { it !in initialPhotoPaths }.forEach { HomeworkRepository.deletePhotoFile(it) }
                dialogFiles.mapNotNull { it.localPath.takeIf(String::isNotBlank) }.filter { it !in initialFilePaths }.forEach { HomeworkRepository.deleteAttachedFile(it) }
            }
        }
        dialog.setOnDismissListener { dialogPhotosStrip = null; dialogFilesContainer = null }

        dialog.setContentView(outerFrame)
        dialog.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        animateViewIn(card, translateYDp = 14f, durationMs = 200L)
        dialog.show()
    }

    private fun refreshDialogFilesContainer() {
        val container = dialogFilesContainer ?: return
        container.removeAllViews()
        if (dialogFiles.isEmpty()) {
            container.addView(TextView(this).apply {
                text = "Нет прикреплённых файлов"; textSize = 12f
                setTextColor(Color.parseColor(appTheme.textMuted)); setPadding(dp(2), 0, 0, dp(2))
            })
            return
        }

        dialogFiles.forEachIndexed { idx, file ->
            val row = horizontalRow().apply {
                background = roundedBg(appTheme.bgSurfaceDeep, appTheme.border, 10)
                setPadding(dp(10), dp(8), dp(8), dp(8)); layoutParams = lpMatchWrap(bottomDp = 6)
            }
            val infoCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; layoutParams = lpWeight(1f, 6)
                setOnClickListener {
                    if (file.localPath.isNotBlank()) HomeworkRepository.openFileExternal(this@MainActivity, file)
                    else if (file.remoteUrl.isNotBlank()) handleHomeworkFileTap(
                        HomeworkItem("preview", dialogCurrentSubject, "", "", dialogPhotos.toList(), false, 0L, dialogFiles.toList()), file
                    )
                }
            }
            infoCol.addView(TextView(this).apply {
                text = "📎 ${file.name}"; textSize = 12.5f; setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor(appTheme.textPrimary)); maxLines = 1; ellipsize = TextUtils.TruncateAt.MIDDLE
            })
            val sizeLabel = formatBytesRu(file.sizeBytes)
            infoCol.addView(TextView(this).apply {
                text = buildString {
                    if (sizeLabel.isNotBlank()) append("$sizeLabel • ")
                    append(if (file.localPath.isNotBlank()) "На телефоне (открыть)" else "Дневник.ру (скачать)")
                }
                textSize = 11f
                setTextColor(Color.parseColor(if (file.localPath.isNotBlank()) appTheme.textSecondary else appTheme.accent))
            })
            row.addView(infoCol)
            if (file.localPath.isNotBlank()) {
                row.addView(compactButton("↗", appTheme.infoText, appTheme.infoBg, appTheme.infoBorder, 8, 12f, true, 9, 5) {
                    HomeworkRepository.shareFileExternal(this, file)
                }.apply { layoutParams = lpWrap(endDp = 5) })
            }
            row.addView(compactButton("✕", appTheme.dangerText, appTheme.dangerBg, appTheme.dangerBorder, 8, 11.5f, true, 9, 5) {
                dialogFiles.removeAt(idx); refreshDialogFilesContainer()
            })
            container.addView(row)
        }
    }

    private fun refreshDialogPhotosStrip() {
        val strip = dialogPhotosStrip ?: return
        strip.removeAllViews()
        dialogPhotos.forEachIndexed { idx, path ->
            val box = FrameLayout(this).apply {
                background = roundedBg(appTheme.bgSurfaceDeep, appTheme.border, 10)
                setPadding(dp(2), dp(2), dp(2), dp(2))
                layoutParams = LinearLayout.LayoutParams(dp(80), dp(80)).apply { marginEnd = dp(8) }
            }
            box.addView(ImageView(this).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                bindThumbnailAsync(this, path)
                layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                setOnClickListener {
                    openPhotoViewer(path, HomeworkItem("preview", dialogCurrentSubject, "", "", dialogPhotos.toList(), false, 0L, dialogFiles.toList()))
                }
            })
            box.addView(TextView(this).apply {
                text = "✕"; textSize = 11f; setTypeface(null, Typeface.BOLD); setTextColor(Color.WHITE)
                setBackgroundColor(Color.parseColor("#CC7F1D1D")); gravity = Gravity.CENTER
                setPadding(dp(6), dp(2), dp(6), dp(2))
                layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END)
                setOnClickListener { dialogPhotos.removeAt(idx); refreshDialogPhotosStrip() }
            })
            strip.addView(box)
        }
    }

    @Suppress("DEPRECATION")
    private fun launchFilesForHomework() {
        runCatching {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE); type = "*/*"; putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            }, REQ_PICK_FILES)
        }.onFailure { Toast.makeText(this, "Не удалось открыть выбор файлов", Toast.LENGTH_SHORT).show() }
    }

    @Suppress("DEPRECATION")
    private fun launchGalleryForHomework() {
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE); type = "image/*"; putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }, REQ_PICK_GALLERY)
    }

    @Suppress("DEPRECATION")
    private fun launchCameraForHomework() {
        val tempFile = HomeworkRepository.createTempCameraFile(this)
        pendingCameraFilePath = tempFile.absolutePath
        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", tempFile)
        runCatching {
            startActivityForResult(Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
                putExtra(MediaStore.EXTRA_OUTPUT, uri)
                addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }, REQ_TAKE_PHOTO)
        }.onFailure { Toast.makeText(this, "Не удалось открыть камеру", Toast.LENGTH_SHORT).show() }
    }

    // =========================================================================
    // ВКЛАДКА 4: НАСТРОЙКИ («ПРИЛОЖЕНИЕ» И «ВИДЖЕТ»)
    // =========================================================================

    private fun buildSettingsTab(): ScrollView {
        val scroll = ScrollView(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(28))
        }
        scroll.addView(root)

        val settingsTopRow = horizontalRow().apply {
            setPadding(0, 0, dp(94), 0)
            layoutParams = lpMatchWrap(bottomDp = 12)
        }
        settingsTopRow.addView(TextView(this).apply {
            text = "Настройки"; textSize = 24f; maxLines = 1; ellipsize = TextUtils.TruncateAt.END; setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor(appTheme.textPrimary)); layoutParams = lpWeight(1f, 8)
        })
        root.addView(settingsTopRow)

        val subTabBar = horizontalRow().apply {
            background = roundedBg(appTheme.bgSurfaceDeep, appTheme.border, 13)
            setPadding(dp(4), dp(4), dp(4), dp(4)); layoutParams = lpMatchWrap(bottomDp = 14)
        }
        settingsSubAppBtn = compactButton("Приложение", appTheme.accentText, appTheme.accentSoftBg, appTheme.accent, 10, 13f, true, 10, 9) {
            switchSettingsSubTab(SettingsSubTab.APP)
        }.apply { layoutParams = lpWeight(1f, 4) }

        settingsSubWidgetBtn = compactButton("Виджет", appTheme.textSecondary, appTheme.bgSurfaceDeep, appTheme.bgSurfaceDeep, 10, 13f, false, 10, 9) {
            switchSettingsSubTab(SettingsSubTab.WIDGET)
        }.apply { layoutParams = lpWeight(1f, 0) }

        subTabBar.addView(settingsSubAppBtn); subTabBar.addView(settingsSubWidgetBtn)
        root.addView(subTabBar)

        settingsAppContainer = buildSettingsAppSection().apply {
            visibility = if (currentSettingsSubTab == SettingsSubTab.APP) View.VISIBLE else View.GONE
        }
        settingsWidgetContainer = buildSettingsWidgetSection().apply {
            visibility = if (currentSettingsSubTab == SettingsSubTab.WIDGET) View.VISIBLE else View.GONE
        }
        root.addView(settingsAppContainer); root.addView(settingsWidgetContainer)
        return scroll
    }

    private fun switchSettingsSubTab(subTab: SettingsSubTab) {
        if (currentSettingsSubTab == subTab) return
        currentSettingsSubTab = subTab
        settingsAppContainer.visibility = if (subTab == SettingsSubTab.APP) View.VISIBLE else View.GONE
        settingsWidgetContainer.visibility = if (subTab == SettingsSubTab.WIDGET) View.VISIBLE else View.GONE
        refreshSettingsSubTabsStyle()
        if (subTab == SettingsSubTab.WIDGET) {
            previewCardDirty = true
            updateLivePreviewCard()
        }
        val target = if (subTab == SettingsSubTab.APP) settingsAppContainer else settingsWidgetContainer
        animateViewIn(target, translateXDp = if (subTab == SettingsSubTab.WIDGET) 16f else -16f, translateYDp = 0f, durationMs = 200L)
    }

    private fun refreshSettingsSubTabsStyle() {
        if (!::settingsSubAppBtn.isInitialized) return
        styleSelectableButton(settingsSubAppBtn, currentSettingsSubTab == SettingsSubTab.APP, appTheme.accentSoftBg, appTheme.accent, appTheme.accentText, appTheme.bgSurfaceDeep, appTheme.bgSurfaceDeep, appTheme.textSecondary, 10)
        styleSelectableButton(settingsSubWidgetBtn, currentSettingsSubTab == SettingsSubTab.WIDGET, appTheme.accentSoftBg, appTheme.accent, appTheme.accentText, appTheme.bgSurfaceDeep, appTheme.bgSurfaceDeep, appTheme.textSecondary, 10)
    }

    private fun buildSettingsAppSection(): LinearLayout {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        box.addView(sectionTitle("Тема оформления приложения").apply { setPadding(0, dp(4), 0, dp(8)) })
        val themes = AppTheme.entries
        var idx = 0
        while (idx < themes.size) {
            val row = horizontalRow().apply { layoutParams = lpMatchWrap(bottomDp = 8) }
            val first = themes[idx]; val second = themes.getOrNull(idx + 1)
            row.addView(buildAppThemePickerCard(first).apply { layoutParams = lpWeight(1f, if (second != null) 8 else 0) })
            if (second != null) row.addView(buildAppThemePickerCard(second).apply { layoutParams = lpWeight(1f, 0) })
            else row.addView(View(this).apply { layoutParams = lpWeight(1f, 0) })
            box.addView(row); idx += 2
        }

        box.addView(sectionTitle("Интерфейс"))
        box.addView(horizontalRow().apply {
            background = roundedBg(appTheme.bgCard, appTheme.border, 12)
            setPadding(dp(14), dp(8), dp(14), dp(8)); layoutParams = lpMatchWrap(bottomDp = 8)
            addView(TextView(this@MainActivity).apply {
                text = "Плавные анимации интерфейса"; textSize = 14f
                setTextColor(Color.parseColor(appTheme.textPrimary)); layoutParams = lpWeight(1f)
            })
            switchAnimations = Switch(this@MainActivity).apply {
                isChecked = AppThemeManager.isAnimationsEnabled(this@MainActivity); styleSwitch(this)
                setOnCheckedChangeListener { v, checked ->
                    v.hapticTap(); AppThemeManager.setAnimationsEnabled(this@MainActivity, checked)
                }
            }
            addView(switchAnimations)
        })

        box.addView(sectionTitle("Расписание и Дневник.ру"))
        box.addView(horizontalRow().apply {
            background = roundedBg(appTheme.bgCard, appTheme.border, 12)
            setPadding(dp(14), dp(8), dp(14), dp(8)); layoutParams = lpMatchWrap(bottomDp = 8)
            addView(TextView(this@MainActivity).apply {
                text = "Расписание и замены из Дневник.ру"; textSize = 14f
                setTextColor(Color.parseColor(appTheme.textPrimary)); layoutParams = lpWeight(1f)
            })
            switchDnevnikSchedule = Switch(this@MainActivity).apply {
                isChecked = ScheduleRepository.isDnevnikScheduleEnabled(this@MainActivity); styleSwitch(this)
                setOnCheckedChangeListener { v, checked ->
                    v.hapticTap(); ScheduleRepository.setDnevnikScheduleEnabled(this@MainActivity, checked); notifyScheduleChanged()
                }
            }
            addView(switchDnevnikSchedule)
        })

        box.addView(compactButton("Открыть редактор расписания", appTheme.accentText, appTheme.accentSoftBg, appTheme.borderStrong, 12, 14f, true, 14, 11) {
            openEditorScreen()
        }.apply { layoutParams = lpMatchWrap(bottomDp = 4) })

        box.addView(sectionTitle("Вечернее напоминание о ДЗ"))
        box.addView(horizontalRow().apply {
            background = roundedBg(appTheme.bgCard, appTheme.border, 12)
            setPadding(dp(14), dp(8), dp(14), dp(8)); layoutParams = lpMatchWrap(bottomDp = 8)
            addView(TextView(this@MainActivity).apply {
                text = "Напоминать вечером про ДЗ на завтра"; textSize = 14f
                setTextColor(Color.parseColor(appTheme.textPrimary)); layoutParams = lpWeight(1f, 8)
            })
            switchEveningHw = Switch(this@MainActivity).apply {
                isChecked = NotificationHelper.isEveningReminderEnabled(this@MainActivity); styleSwitch(this)
                setOnCheckedChangeListener { v, checked ->
                    v.hapticTap()
                    if (checked && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                    ) {
                        requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_EVENING_NOTIF)
                        return@setOnCheckedChangeListener
                    }
                    NotificationHelper.setEveningReminderEnabled(this@MainActivity, checked)
                    eveningHwTimeRow.visibility = if (checked) View.VISIBLE else View.GONE
                }
            }
            addView(switchEveningHw)
        })

        eveningHwTimeRow = horizontalRow().apply {
            background = roundedBg(appTheme.bgSurface, appTheme.border, 12)
            setPadding(dp(14), dp(10), dp(10), dp(10)); layoutParams = lpMatchWrap(bottomDp = 6)
            visibility = if (NotificationHelper.isEveningReminderEnabled(this@MainActivity)) View.VISIBLE else View.GONE
        }
        eveningHwTimeText = TextView(this).apply {
            text = "Время: ${NotificationHelper.getEveningReminderTimeFormatted(this@MainActivity)}"
            textSize = 14f; setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor(appTheme.accentText)); layoutParams = lpWeight(1f, 8)
        }
        eveningHwTimeRow.addView(eveningHwTimeText)
        eveningHwTimeRow.addView(compactButton("Изменить", appTheme.accentText, appTheme.accentSoftBg, appTheme.accent, 10, 12.5f, true, 12, 8) {
            TimePickerDialog(this, dialogAlertThemeId(), { _, h, m ->
                NotificationHelper.setEveningReminderTime(this, h, m)
                eveningHwTimeText.text = "Время: ${NotificationHelper.getEveningReminderTimeFormatted(this)}"
                Toast.makeText(this, "Напоминание на ${NotificationHelper.getEveningReminderTimeFormatted(this)} сохранено", Toast.LENGTH_SHORT).show()
            }, NotificationHelper.getEveningReminderHour(this), NotificationHelper.getEveningReminderMinute(this), true).show()
        }.apply { layoutParams = lpWrap(endDp = 6) })
        eveningHwTimeRow.addView(compactButton("Тест", appTheme.warnText, appTheme.warnBg, appTheme.warnBorder, 10, 12.5f, false, 11, 8) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_EVENING_NOTIF)
            else { NotificationHelper.sendTestEveningReminder(this); Toast.makeText(this, "Тестовое напоминание отправлено", Toast.LENGTH_SHORT).show() }
        })
        box.addView(eveningHwTimeRow)

        box.addView(sectionTitle("Экран блокировки и сигналы"))
        box.addView(horizontalRow().apply {
            background = roundedBg(appTheme.bgCard, appTheme.border, 12)
            setPadding(dp(14), dp(8), dp(14), dp(8)); layoutParams = lpMatchWrap(bottomDp = 8)
            addView(TextView(this@MainActivity).apply {
                text = "Таймер на экране блокировки"; textSize = 14f
                setTextColor(Color.parseColor(appTheme.textPrimary)); layoutParams = lpWeight(1f)
            })
            switchLockscreen = Switch(this@MainActivity).apply {
                isChecked = settings.lockscreenNotif; styleSwitch(this)
                setOnCheckedChangeListener { v, checked -> v.hapticTap(); onToggleLockscreen(checked) }
            }
            addView(switchLockscreen)
        })

        box.addView(buildSwitchRow("Вибрация перед звонком", settings.vibrateBeforeBell) { checked ->
            updateSettings(settings.copy(vibrateBeforeBell = checked))
            if (checked) NotificationHelper.testVibration(this)
        })

        vibrateMinutesRow = horizontalRow().apply { setPadding(0, 0, 0, dp(4)) }
        listOf(1 to "За 1 мин", 2 to "За 2 мин").forEach { (mins, label) ->
            val btn = compactButton(label, appTheme.textSecondary, appTheme.bgCard, appTheme.border, 12, 13f, false, 8, 10) {
                updateSettings(settings.copy(vibrateMinutes = mins))
            }.apply { layoutParams = lpWeight(1f, 6) }
            vibMinButtons[mins] = btn; vibrateMinutesRow.addView(btn)
        }
        vibrateMinutesRow.addView(compactButton("Тест", appTheme.warnText, appTheme.warnBg, appTheme.warnBorder, 12, 13f, false, 8, 10) {
            NotificationHelper.testVibration(this)
        }.apply { layoutParams = lpWeight(0.8f, 0) })
        box.addView(vibrateMinutesRow)
        return box
    }

    private fun buildAppThemePickerCard(theme: AppTheme): LinearLayout {
        val selected = theme == appTheme
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg(if (selected) appTheme.accentSoftBg else appTheme.bgCard, if (selected) appTheme.accent else appTheme.border, 14, if (selected) 2 else 1)
            setPadding(dp(11), dp(10), dp(11), dp(10))
            enablePressFeedback(0.96f)
            setOnClickListener { it.hapticTap(); applyAppThemeAndRebuild(theme) }
        }
        val swatchRow = horizontalRow().apply { layoutParams = lpMatchWrap(bottomDp = 7) }
        val previewBox = horizontalRow().apply {
            background = roundedBg(theme.bgMain, theme.borderStrong, 8)
            setPadding(dp(6), dp(5), dp(6), dp(5)); layoutParams = lpWeight(1f, 6)
        }
        previewBox.addView(View(this).apply { background = roundedBg(theme.bgCard, theme.border, 4); layoutParams = LinearLayout.LayoutParams(dp(16), dp(12)).apply { marginEnd = dp(4) } })
        previewBox.addView(View(this).apply { background = roundedBg(theme.accent, theme.accent, 100, 0); layoutParams = LinearLayout.LayoutParams(dp(10), dp(10)).apply { marginEnd = dp(4) } })
        previewBox.addView(View(this).apply { background = roundedBg(theme.textPrimary, theme.textPrimary, 4, 0); layoutParams = LinearLayout.LayoutParams(dp(14), dp(4)) })
        swatchRow.addView(previewBox)
        swatchRow.addView(TextView(this).apply {
            text = if (selected) "✓" else if (theme.isLight) "☀" else "●"
            textSize = 13f; setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor(if (selected) appTheme.accent else theme.accent))
        })
        card.addView(swatchRow)
        card.addView(TextView(this).apply {
            text = theme.title; textSize = 13f; setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor(appTheme.textPrimary)); maxLines = 1; ellipsize = TextUtils.TruncateAt.END
        })
        card.addView(TextView(this).apply {
            text = if (theme.isLight) "Светлая тема" else "Тёмная тема"; textSize = 10.5f
            setTextColor(Color.parseColor(if (selected) appTheme.accentText else appTheme.textMuted))
        })
        appThemeCards[theme] = card
        return card
    }

    private fun buildSettingsWidgetSection(): LinearLayout {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.addView(buildPreviewCard())

        box.addView(sectionTitle("Цветовая тема виджета"))
        val wThemes = WidgetTheme.entries
        var wIdx = 0
        while (wIdx < wThemes.size) {
            val row = horizontalRow().apply { layoutParams = lpMatchWrap(bottomDp = 6) }
            val first = wThemes[wIdx]
            val second = wThemes.getOrNull(wIdx + 1)
            fun makeThemeBtn(theme: WidgetTheme, endDp: Int): Button {
                val sb = android.text.SpannableStringBuilder("● ${theme.title}").apply {
                    setSpan(
                        android.text.style.ForegroundColorSpan(Color.parseColor(theme.previewColorHex)),
                        0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                }
                return compactButton("", appTheme.textSecondary, appTheme.bgCard, appTheme.border, 12, 13f, false, 10, 10) {
                    updateSettings(settings.copy(theme = theme))
                }.apply {
                    text = sb
                    layoutParams = lpWeight(1f, endDp)
                    themeButtons[theme] = this
                }
            }
            row.addView(makeThemeBtn(first, 6))
            if (second != null) row.addView(makeThemeBtn(second, 0))
            else row.addView(View(this).apply { layoutParams = lpWeight(1f, 0) })
            box.addView(row)
            wIdx += 2
        }

        box.addView(sectionTitle("Прозрачность фона виджета"))
        val alphaRow = horizontalRow()
        listOf(255 to "100%", 215 to "85%", 165 to "65%").forEachIndexed { i, (alpha, label) ->
            val btn = compactButton(label, appTheme.textSecondary, appTheme.bgCard, appTheme.border, 12, 13f, false, 8, 10) {
                updateSettings(settings.copy(bgAlpha = alpha))
            }.apply { layoutParams = lpWeight(1f, if (i < 2) 6 else 0) }
            alphaButtons[alpha] = btn; alphaRow.addView(btn)
        }
        box.addView(alphaRow)

        box.addView(sectionTitle("Элементы на виджете"))
        box.addView(buildSwitchRow("Подсвечивать домашку в виджете", settings.highlightHomework) { updateSettings(settings.copy(highlightHomework = it)) })
        box.addView(buildSwitchRow("Показывать учителя", settings.showTeacher) { updateSettings(settings.copy(showTeacher = it)) })
        box.addView(buildSwitchRow("Показывать прогресс-бар", settings.showProgress) { updateSettings(settings.copy(showProgress = it)) })
        box.addView(buildSwitchRow("Крупный таймер", settings.largeTimer) { updateSettings(settings.copy(largeTimer = it)) })

        box.addView(compactButton("Добавить виджет на экран", appTheme.primaryBtnText, appTheme.primaryBtnFill, appTheme.primaryBtnStroke, 14, 15f, true, 16, 14) {
            val manager = AppWidgetManager.getInstance(this)
            val provider = ComponentName(this, LessonWidgetProvider::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && manager.isRequestPinAppWidgetSupported) manager.requestPinAppWidget(provider, null, null)
        }.apply { layoutParams = lpMatchWrap(topDp = 14, bottomDp = 8) })

        box.addView(compactButton("Добавить мини-виджет (только таймер)", appTheme.accentText, appTheme.accentSoftBg, appTheme.accent, 14, 14f, true, 16, 12) {
            val manager = AppWidgetManager.getInstance(this)
            val provider = ComponentName(this, MiniTimerWidgetProvider::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && manager.isRequestPinAppWidgetSupported) manager.requestPinAppWidget(provider, null, null)
        }.apply { layoutParams = lpMatchWrap(bottomDp = 10) })

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val alarmManager = getSystemService(Context.ALARM_SERVICE) as AlarmManager
            if (!alarmManager.canScheduleExactAlarms()) {
                box.addView(compactButton("Разрешить точные обновления (по звонку)", appTheme.warnText, appTheme.warnBg, appTheme.warnBorder, 14, 14f, false, 16, 12) {
                    startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply { data = Uri.parse("package:$packageName") })
                }.apply { layoutParams = lpMatchWrap() })
            }
        }
        return box
    }

    // =========================================================================
    // ДИАЛОГИ, ЭКСПОРТ И ИМПОРТ
    // =========================================================================

    private fun openCopyTextDialog() {
        val upcoming = currentUpcoming ?: getUpcomingDayScheduleCached(LocalDateTime.now())
        themedAlert().setTitle("Копировать расписание текстом")
            .setItems(arrayOf("Скопировать этот день", "Скопировать всю неделю")) { _, which ->
                val text = if (which == 0) ScheduleRepository.formatLessonsAsText(upcoming.title, upcoming.lessons)
                else ScheduleRepository.exportWeekAsText(this, settings.subgroup)
                (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("schedule_text", text))
                Toast.makeText(this, "Расписание скопировано текстом", Toast.LENGTH_SHORT).show()
            }.setNegativeButton("Отмена", null).show()
    }

    private fun openQuickNoteDialog(date: LocalDate, lesson: Lesson) {
        val existing = ScheduleRepository.getQuickNote(this, date, lesson)
        val dnTopic = DnevnikRepository.getLessonTopic(this, date, lesson)
        var selectedTag = existing?.tag ?: ""
        val tags = listOf("Контрольная", "Самостоятельная", "Тест / Зачёт", "Сдать ДЗ", "Проект")
        val tagButtons = mutableMapOf<String, Button>()

        val layout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(12), dp(18), dp(4)) }
        layout.addView(TextView(this).apply {
            text = "${lesson.number}. ${lesson.subject} (${lesson.startFormatted})"; textSize = 14f; setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor(appTheme.textPrimary)); setPadding(0, 0, 0, dp(if (dnTopic.isNotBlank()) 4 else 10))
        })
        if (dnTopic.isNotBlank()) {
            layout.addView(TextView(this).apply {
                text = "Тема в Дневнике: $dnTopic"; textSize = 12.5f
                setTextColor(Color.parseColor(appTheme.dnText)); setPadding(0, 0, 0, dp(10))
            })
        }
        layout.addView(TextView(this).apply {
            text = "Быстрый выбор типа (нажми ещё раз, чтобы снять):"; textSize = 12f
            setTextColor(Color.parseColor(appTheme.textSecondary)); setPadding(0, 0, 0, dp(6))
        })

        val row1 = horizontalRow(); val row2 = horizontalRow().apply { setPadding(0, dp(6), 0, dp(10)) }
        fun refreshTagChips() {
            tagButtons.forEach { (tag, btn) -> styleSelectableButton(btn, tag == selectedTag, radiusDp = 10) }
        }
        tags.forEachIndexed { idx, tag ->
            val btn = compactButton(tag, appTheme.textSecondary, appTheme.bgSurface, appTheme.border, 10, 12f, false, 6, 8) {
                selectedTag = if (selectedTag == tag) "" else tag; refreshTagChips()
            }.apply { layoutParams = lpWeight(1f, 5) }
            tagButtons[tag] = btn
            if (idx < 2) row1.addView(btn) else row2.addView(btn)
        }
        layout.addView(row1); layout.addView(row2); refreshTagChips()

        val etTopic = styledInput("Тема или напоминание (например: Логарифмы, §12)", existing?.topic ?: "")
        layout.addView(etTopic)

        val builder = themedAlert().setTitle("Заметка к уроку").setView(layout)
            .setPositiveButton("Сохранить") { _, _ ->
                ScheduleRepository.saveQuickNote(this, date, lesson, QuickNote(selectedTag, etTopic.text.toString().trim()))
                invalidateScheduleCaches()
                refreshUpcomingLessons()
                if (isPreviewCardVisible()) updateLivePreviewCard()
                LessonWidgetProvider.updateAllWidgets(this)
            }.setNegativeButton("Отмена", null)
        if (existing != null) {
            builder.setNeutralButton("Удалить") { _, _ ->
                ScheduleRepository.clearQuickNote(this, date, lesson)
                invalidateScheduleCaches()
                refreshUpcomingLessons()
                if (isPreviewCardVisible()) updateLivePreviewCard()
                LessonWidgetProvider.updateAllWidgets(this)
            }
        }
        builder.show()
    }

    private fun onToggleLockscreen(checked: Boolean) {
        if (checked && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_POST_NOTIF); return
        }
        updateSettings(settings.copy(lockscreenNotif = checked))
    }

    private fun exportSchedule() {
        val json = ScheduleRepository.exportScheduleJson(this)
        (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("schedule", json))
        Toast.makeText(this, "Код расписания скопирован в буфер", Toast.LENGTH_SHORT).show()
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, json) }, "Отправить расписание"))
    }

    private fun openImportDialog() {
        val et = styledInput("Вставь скопированный код расписания...", "", 4, 8, InputType.TYPE_CLASS_TEXT).apply { layoutParams = lpMatchWrap(bottomDp = 10) }
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(12), dp(20), dp(4))
            addView(et)
            addView(compactButton("Вставить из буфера обмена", appTheme.infoText, appTheme.infoBg, appTheme.infoBorder, 10, 13f, false, 12, 9) {
                val clip = (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip?.getItemAt(0)?.text?.toString()
                if (!clip.isNullOrBlank()) et.setText(clip)
            })
        }
        themedAlert().setTitle("Импорт расписания").setView(layout)
            .setPositiveButton("Загрузить") { _, _ ->
                ScheduleRepository.importScheduleJson(this, et.text.toString())
                    .onSuccess { count -> Toast.makeText(this, "Загружено уроков: $count", Toast.LENGTH_SHORT).show(); notifyScheduleChanged() }
                    .onFailure { Toast.makeText(this, "Не удалось прочитать формат расписания", Toast.LENGTH_SHORT).show() }
            }.setNegativeButton("Отмена", null).show()
    }

    // =========================================================================
    // РЕДАКТОР РАСПИСАНИЯ И ЗАМЕН
    // =========================================================================

    private fun buildEditorScreen(): ScrollView {
        val scroll = ScrollView(this)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(18), dp(20), dp(32)) }
        scroll.addView(root)

        val topBar = horizontalRow()
        topBar.addView(compactButton("← Назад", appTheme.textPrimary, appTheme.bgSurface, appTheme.borderStrong, 10, 13f, false, 12, 8) { closeEditorScreen() })
        topBar.addView(TextView(this).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
        topBar.addView(compactButton("Сбросить всё", appTheme.dangerText, appTheme.dangerBg, appTheme.dangerBorder, 10, 13f, false, 12, 8) { confirmResetSchedule() })
        root.addView(topBar)

        root.addView(TextView(this).apply {
            text = "Редактор расписания"; textSize = 20f; maxLines = 1; ellipsize = TextUtils.TruncateAt.END; setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor(appTheme.textPrimary)); setPadding(0, dp(16), 0, dp(10))
        })

        val modeRow = horizontalRow().apply { layoutParams = lpMatchWrap(bottomDp = 12) }
        btnModePermanent = compactButton("Постоянное (Пн–Сб)", appTheme.textSecondary, appTheme.bgCard, appTheme.border, 12, 13f, false, 8, 10) {
            isOverrideMode = false; refreshEditorUi(animateCards = true)
        }.apply { layoutParams = lpWeight(1f, 6) }
        btnModeOverride = compactButton("Замена на 1 день", appTheme.textSecondary, appTheme.bgCard, appTheme.border, 12, 13f, false, 8, 10) {
            isOverrideMode = true; refreshEditorUi(animateCards = true)
        }.apply { layoutParams = lpWeight(1f, 0) }
        modeRow.addView(btnModePermanent); modeRow.addView(btnModeOverride); root.addView(modeRow)

        permanentDaysRow = horizontalRow().apply { layoutParams = lpMatchWrap(bottomDp = 10) }
        listOf(DayOfWeek.MONDAY to "Пн", DayOfWeek.TUESDAY to "Вт", DayOfWeek.WEDNESDAY to "Ср", DayOfWeek.THURSDAY to "Чт", DayOfWeek.FRIDAY to "Пт", DayOfWeek.SATURDAY to "Сб")
            .forEachIndexed { idx, (day, label) ->
                val btn = compactButton(label, appTheme.textSecondary, appTheme.bgCard, appTheme.border, 10, 13f, false, 4, 10) {
                    selectedDay = day; refreshEditorUi(animateCards = true)
                }.apply { layoutParams = lpWeight(1f, if (idx < 5) 4 else 0) }
                dayButtons[day] = btn; permanentDaysRow.addView(btn)
            }
        root.addView(permanentDaysRow)

        overrideDateRow = horizontalRow().apply { layoutParams = lpMatchWrap(bottomDp = 8) }
        overrideDateRow.addView(compactButton("Сегодня", appTheme.textPrimary, appTheme.bgSurface, appTheme.border, 10, 13f, false, 6, 10) {
            selectedDate = LocalDate.now(); refreshEditorUi(animateCards = true)
        }.apply { layoutParams = lpWeight(1f, 6) })
        overrideDateRow.addView(compactButton("Завтра", appTheme.textPrimary, appTheme.bgSurface, appTheme.border, 10, 13f, false, 6, 10) {
            selectedDate = LocalDate.now().plusDays(1); refreshEditorUi(animateCards = true)
        }.apply { layoutParams = lpWeight(1f, 6) })
        overrideDateRow.addView(compactButton("Дата...", appTheme.accentText, appTheme.accentSoftBg, appTheme.accent, 10, 13f, false, 6, 10) {
            DatePickerDialog(this, dialogAlertThemeId(), { _, y, m, d ->
                selectedDate = LocalDate.of(y, m + 1, d); refreshEditorUi(animateCards = true)
            }, selectedDate.year, selectedDate.monthValue - 1, selectedDate.dayOfMonth).show()
        }.apply { layoutParams = lpWeight(1f, 0) })
        root.addView(overrideDateRow)

        overrideStatusText = TextView(this).apply {
            textSize = 13f; setTextColor(Color.parseColor(appTheme.textSecondary)); setPadding(0, 0, 0, dp(10))
        }
        root.addView(overrideStatusText)

        val actionsRow = horizontalRow().apply { layoutParams = lpMatchWrap(bottomDp = 8) }
        actionsRow.addView(compactButton("+ Добавить урок", appTheme.primaryBtnText, appTheme.primaryBtnFill, appTheme.primaryBtnStroke, 12, 14f, true, 12, 11) {
            openLessonDialog(null, null)
        }.apply { layoutParams = lpWeight(1.3f, 8) })
        btnClearOrRestoreDay = compactButton("Очистить день", appTheme.textSecondary, appTheme.bgSurface, appTheme.border, 12, 13f, false, 10, 11) {
            if (isOverrideMode && ScheduleRepository.hasDateOverride(this, selectedDate)) {
                ScheduleRepository.clearDateOverride(this, selectedDate)
            } else {
                saveCurrentContextLessons(emptyList())
            }
            notifyScheduleChanged()
        }.apply { layoutParams = lpWeight(1f, 0) }
        actionsRow.addView(btnClearOrRestoreDay); root.addView(actionsRow)

        val secondaryRow = horizontalRow().apply { layoutParams = lpMatchWrap(bottomDp = 12) }
        secondaryRow.addView(compactButton("Копировать день...", appTheme.textSecondary, appTheme.bgCard, appTheme.border, 11, 12.5f, false, 10, 8) {
            openCopyEditorDayDialog()
        }.apply { layoutParams = lpWeight(1f, 6) })
        btnRestoreAutoDay = compactButton("Вернуть авто (Дневник)", appTheme.infoText, appTheme.infoBg, appTheme.infoBorder, 11, 12.5f, true, 10, 8) {
            ScheduleRepository.clearCustomDay(this, selectedDay)
            Toast.makeText(this, "День сброшен на авторасписание", Toast.LENGTH_SHORT).show()
            notifyScheduleChanged()
        }.apply { layoutParams = lpWeight(1.1f, 0); visibility = View.GONE }
        secondaryRow.addView(btnRestoreAutoDay)
        root.addView(secondaryRow)

        editorLessonsContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(editorLessonsContainer)
        return scroll
    }

    private fun openCopyEditorDayDialog() {
        val days = listOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY, DayOfWeek.SATURDAY)
        val labels = mutableListOf<String>()
        val sources = mutableListOf<() -> List<Lesson>>()
        if (!isOverrideMode) {
            val dn = ScheduleRepository.latestDnevnikLessonsForDayOfWeek(this, selectedDay)
            if (dn != null) {
                labels.add("Из Дневника.ру (${dayShortRu(selectedDay)})")
                sources.add { dn }
            }
        }
        days.forEach { d ->
            labels.add("Скопировать из ${dayShortRu(d)}")
            sources.add { ScheduleRepository.lessonsForDay(this, d, settings.subgroup) }
        }
        themedAlert().setTitle("Скопировать уроки")
            .setItems(labels.toTypedArray()) { _, which ->
                saveCurrentContextLessons(sources[which].invoke())
                notifyScheduleChanged()
            }.setNegativeButton("Отмена", null).show()
    }

    private fun getCurrentEditorLessons(): List<Lesson> = if (isOverrideMode) {
        getLessonsForDateCached(selectedDate)
    } else {
        ScheduleRepository.editorLessonsForDay(this, selectedDay, settings.subgroup)
    }

    private fun saveCurrentContextLessons(lessons: List<Lesson>) {
        if (isOverrideMode) ScheduleRepository.saveDateOverride(this, selectedDate, lessons)
        else ScheduleRepository.saveDayLessons(this, selectedDay, lessons)
    }

    private fun refreshEditorUi(animateCards: Boolean = false) {
        if (editorScroll == null || !::editorLessonsContainer.isInitialized) return
        if (isOverrideMode) {
            styleSelectableButton(btnModeOverride, true, appTheme.warnBg, appTheme.warnBorder, appTheme.warnText, appTheme.bgCard, appTheme.border, appTheme.textSecondary, 12)
            styleSelectableButton(btnModePermanent, false, appTheme.accentSoftBg, appTheme.accent, appTheme.accentText, appTheme.bgCard, appTheme.border, appTheme.textSecondary, 12)
            permanentDaysRow.visibility = View.GONE; overrideDateRow.visibility = View.VISIBLE; overrideStatusText.visibility = View.VISIBLE
            btnRestoreAutoDay?.visibility = View.GONE

            val hasOverride = ScheduleRepository.hasDateOverride(this, selectedDate)
            overrideStatusText.text = if (hasOverride) "Дата: ${selectedDate.format(dateFmt)} — активна замена на 1 день"
            else "Дата: ${selectedDate.format(dateFmt)} — пока обычное расписание"
            overrideStatusText.setTextColor(Color.parseColor(if (hasOverride) appTheme.warnText else appTheme.textSecondary))
            btnClearOrRestoreDay.text = if (hasOverride) "Отменить замену" else "Выходной"
        } else {
            styleSelectableButton(btnModePermanent, true, appTheme.accentSoftBg, appTheme.accent, appTheme.accentText, appTheme.bgCard, appTheme.border, appTheme.textSecondary, 12)
            styleSelectableButton(btnModeOverride, false, appTheme.warnBg, appTheme.warnBorder, appTheme.warnText, appTheme.bgCard, appTheme.border, appTheme.textSecondary, 12)
            permanentDaysRow.visibility = View.VISIBLE; overrideDateRow.visibility = View.GONE; overrideStatusText.visibility = View.VISIBLE

            val hasCustom = ScheduleRepository.hasCustomDay(this, selectedDay)
            overrideStatusText.text = if (hasCustom) "Своё постоянное расписание (Дневник.ру не перезапишет)"
            else "Авто: из Дневник.ру / встроенного расписания"
            overrideStatusText.setTextColor(Color.parseColor(if (hasCustom) appTheme.accentText else appTheme.textSecondary))
            btnRestoreAutoDay?.visibility = if (hasCustom) View.VISIBLE else View.GONE
            btnClearOrRestoreDay.text = "Очистить день"
        }

        dayButtons.forEach { (day, btn) ->
            styleSelectableButton(btn, day == selectedDay, appTheme.accentSoftBg, appTheme.accent, appTheme.accentText, appTheme.bgCard, appTheme.border, appTheme.textSecondary, 10)
        }

        editorLessonsContainer.removeAllViews()
        val lessons = getCurrentEditorLessons()
        val activeHwMap = getActiveHwMapCached()
        val now = LocalDateTime.now(); val today = now.toLocalDate(); val nowTime = now.toLocalTime()
        val isViewingToday = (isOverrideMode && selectedDate == today) || (!isOverrideMode && selectedDay == today.dayOfWeek)
        val targetDate = if (isOverrideMode) selectedDate else null

        if (lessons.isEmpty()) {
            editorLessonsContainer.addView(TextView(this).apply {
                text = "Уроков нет — этот день считается выходным."; textSize = 14f
                setTextColor(Color.parseColor(appTheme.textMuted)); gravity = Gravity.CENTER
                setPadding(dp(16), dp(28), dp(16), dp(28))
                background = roundedBg(appTheme.bgCard, appTheme.border, 14)
            })
            return
        }

        lessons.forEachIndexed { index, lesson ->
            val isNow = isViewingToday && !nowTime.isBefore(lesson.start) && nowTime.isBefore(lesson.end)
            val matchedHw = SubjectMatcher.findForLesson(activeHwMap, lesson.subject, targetDate)
            val hasPersonal = matchedHw.any { !DnevnikRepository.isFromDnevnik(it) }
            val hasDnevnik = matchedHw.any { DnevnikRepository.isFromDnevnik(it) }

            val card = horizontalRow().apply {
                background = when {
                    isNow -> roundedBg(appTheme.nowBg, appTheme.nowBorder, 14, strokeDp = 2)
                    hasPersonal -> roundedBg(appTheme.hwBg, appTheme.hwBorder, 14)
                    hasDnevnik -> roundedBg(appTheme.dnBg, appTheme.dnBorder, 14)
                    else -> roundedBg(appTheme.bgCard, appTheme.border, 14)
                }
                setPadding(dp(14), dp(12), dp(14), dp(12)); layoutParams = lpMatchWrap(bottomDp = 8)
                enablePressFeedback(0.985f)
                setOnClickListener { openLessonDialog(index, lesson) }
            }

            val left = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; layoutParams = lpWeight(1f) }
            val titleRow = horizontalRow()
            titleRow.addView(TextView(this).apply {
                text = "${lesson.number}. ${lesson.subject}"; textSize = 15f; setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor(appTheme.textPrimary)); layoutParams = lpWeight(1f)
            })
            if (isNow) titleRow.addView(badgeView("● ИДЁТ", appTheme.primaryBtnText, appTheme.primaryBtnFill, appTheme.accent, 8, 10f, 8, 0))
            if (hasPersonal) titleRow.addView(badgeView("Моё ДЗ", appTheme.hwText, appTheme.hwBg, appTheme.hwBorder, 8, 10f, 6))
            if (hasDnevnik) titleRow.addView(badgeView("Дневник", appTheme.dnText, appTheme.dnBg, appTheme.dnBorder, 8, 10f, 6))
            left.addView(titleRow)

            left.addView(TextView(this).apply {
                text = buildString {
                    append("${lesson.startFormatted} – ${lesson.endFormatted}")
                    if (lesson.room.isNotBlank()) append(" • ${lesson.formattedRoom()}")
                    if (lesson.teacher.isNotBlank()) append(" • ${lesson.teacher}")
                }
                textSize = 12.5f; setTextColor(Color.parseColor(if (isNow) appTheme.accentText else appTheme.textSecondary))
                setPadding(0, dp(3), 0, 0)
            })
            if (lesson.note.isNotBlank()) {
                left.addView(TextView(this).apply {
                    text = "Заметка: ${lesson.note}"; textSize = 12f
                    setTextColor(Color.parseColor(appTheme.warnText)); setPadding(0, dp(2), 0, 0)
                })
            }
            if (matchedHw.isNotEmpty()) {
                val firstHw = matchedHw.first(); val isDn = DnevnikRepository.isFromDnevnik(firstHw)
                left.addView(TextView(this).apply {
                    text = "${if (isDn) "Дневник" else "Моё ДЗ"}: ${firstHw.task.ifBlank { "вложение" }}"
                    textSize = 12f; setTextColor(Color.parseColor(if (isDn) appTheme.dnText else appTheme.hwText))
                    setPadding(0, dp(2), 0, 0)
                })
            }
            card.addView(left)
            card.addView(TextView(this).apply {
                text = "Изменить"; textSize = 12f; setTextColor(Color.parseColor(appTheme.accent)); setPadding(dp(10), 0, 0, 0)
            })
            editorLessonsContainer.addView(card)
        }
        if (animateCards) animateListChildren(editorLessonsContainer)
    }

    private fun openLessonDialog(existingIndex: Int?, existingLesson: Lesson?) {
        val currentLessons = getCurrentEditorLessons()
        val targetDayOfWeek = if (isOverrideMode) selectedDate.dayOfWeek else selectedDay
        val defaultNum = existingLesson?.number ?: ((currentLessons.maxOfOrNull { it.number } ?: 0) + 1)
        val defaultSlot = ScheduleRepository.defaultBellSlot(targetDayOfWeek, defaultNum)
        var startTime = existingLesson?.start ?: defaultSlot.first
        var endTime = existingLesson?.end ?: defaultSlot.second

        val scroll = ScrollView(this)
        val layout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(12), dp(20), dp(4)) }
        scroll.addView(layout)

        val etNumber = styledInput("Номер урока (1, 2, 3...)", defaultNum.toString(), inputTypeFlags = InputType.TYPE_CLASS_NUMBER).apply {
            layoutParams = lpMatchWrap(bottomDp = 6)
        }
        val etSubject = styledInput("Название предмета", existingLesson?.subject ?: "").apply { layoutParams = lpMatchWrap(bottomDp = 6) }
        val etTeacher = styledInput("Учитель (необязательно)", existingLesson?.teacher ?: "").apply { layoutParams = lpMatchWrap(bottomDp = 8) }
        val etRoom = styledInput("Кабинет (например: 28 или спортзал)", existingLesson?.room ?: "").apply { layoutParams = lpMatchWrap(bottomDp = 8) }
        val etNote = styledInput("Постоянная заметка (необязательно)", existingLesson?.note ?: "").apply { layoutParams = lpMatchWrap(bottomDp = 8) }

        lateinit var btnStart: Button; lateinit var btnEnd: Button
        btnStart = compactButton("Начало: ${startTime.format(timeFmt)}", appTheme.textPrimary, appTheme.bgSurface, appTheme.border, 10, 12.5f, false, 8, 9) {
            TimePickerDialog(this, dialogAlertThemeId(), { _, hour, minute ->
                startTime = LocalTime.of(hour, minute); btnStart.text = "Начало: ${startTime.format(timeFmt)}"
                if (existingLesson == null || !endTime.isAfter(startTime)) {
                    endTime = startTime.plusMinutes(40); btnEnd.text = "Конец: ${endTime.format(timeFmt)}"
                }
            }, startTime.hour, startTime.minute, true).show()
        }.apply { layoutParams = lpWeight(1f, 6) }

        btnEnd = compactButton("Конец: ${endTime.format(timeFmt)}", appTheme.textPrimary, appTheme.bgSurface, appTheme.border, 10, 12.5f, false, 8, 9) {
            TimePickerDialog(this, dialogAlertThemeId(), { _, hour, minute ->
                val picked = LocalTime.of(hour, minute)
                if (picked.isAfter(startTime)) { endTime = picked; btnEnd.text = "Конец: ${endTime.format(timeFmt)}" }
            }, endTime.hour, endTime.minute, true).show()
        }.apply { layoutParams = lpWeight(1f, 0) }

        val numStrip = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; setPadding(0, 0, 0, dp(8)) }
        val numRow = horizontalRow()
        (1..8).forEach { n ->
            numRow.addView(compactButton("$n", appTheme.accentText, appTheme.accentSoftBg, appTheme.borderStrong, 8, 12f, true, 10, 5) {
                etNumber.setText(n.toString())
                if (existingLesson == null) {
                    val slot = ScheduleRepository.defaultBellSlot(targetDayOfWeek, n)
                    startTime = slot.first; endTime = slot.second
                    btnStart.text = "Начало: ${startTime.format(timeFmt)}"; btnEnd.text = "Конец: ${endTime.format(timeFmt)}"
                }
            }.apply { layoutParams = lpWrap(endDp = 5) })
        }
        numStrip.addView(numRow)

        val subjStrip = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; setPadding(0, 0, 0, dp(8)) }
        val subjRow = horizontalRow()
        getScheduleSubjectChips().forEach { s ->
            subjRow.addView(compactButton(s, appTheme.infoText, appTheme.infoBg, appTheme.infoBorder, 9, 11.5f, false, 9, 5) {
                etSubject.setText(s)
                if (etTeacher.text.isBlank()) {
                    val guessed = ScheduleRepository.guessTeacherForLesson(this, s, etRoom.text.toString(), settings.subgroup)
                    if (guessed.isNotBlank()) etTeacher.setText(guessed)
                }
            }.apply { layoutParams = lpWrap(endDp = 5) })
        }
        subjStrip.addView(subjRow)

        layout.addView(etNumber); layout.addView(numStrip); layout.addView(etSubject); layout.addView(subjStrip)
        layout.addView(etTeacher); layout.addView(etRoom); layout.addView(etNote)
        layout.addView(horizontalRow().apply { setPadding(0, dp(4), 0, dp(4)); addView(btnStart); addView(btnEnd) })

        val builder = themedAlert().setTitle(if (existingLesson == null) "Новый урок" else "Редактировать урок").setView(scroll)
            .setPositiveButton("Сохранить") { _, _ ->
                val subjectText = etSubject.text.toString().trim()
                if (subjectText.isEmpty()) return@setPositiveButton
                val roomText = etRoom.text.toString().trim()
                val teacherText = etTeacher.text.toString().trim().ifEmpty {
                    ScheduleRepository.guessTeacherForLesson(this, subjectText, roomText, settings.subgroup)
                }
                val updatedLesson = Lesson(
                    number = etNumber.text.toString().toIntOrNull() ?: 1,
                    subject = subjectText, teacher = teacherText, room = roomText,
                    start = startTime, end = if (endTime.isAfter(startTime)) endTime else startTime.plusMinutes(40),
                    note = etNote.text.toString().trim()
                )
                val mutable = currentLessons.toMutableList()
                if (existingIndex != null && existingIndex in mutable.indices) mutable[existingIndex] = updatedLesson
                else mutable.add(updatedLesson)
                saveCurrentContextLessons(mutable); notifyScheduleChanged()
            }.setNegativeButton("Отмена", null)

        if (existingIndex != null) {
            builder.setNeutralButton("Удалить") { _, _ ->
                val mutable = currentLessons.toMutableList()
                if (existingIndex in mutable.indices) {
                    mutable.removeAt(existingIndex); saveCurrentContextLessons(mutable); notifyScheduleChanged()
                }
            }
        }
        builder.show()
    }

    private fun confirmResetSchedule() {
        themedAlert().setTitle("Сбросить расписание?")
            .setMessage("Все твои ручные правки и замены на дни будут удалены, вернётся авторасписание.")
            .setPositiveButton("Сбросить") { _, _ ->
                ScheduleRepository.resetCustomSchedule(this)
                ScheduleRepository.resetAllDateOverrides(this)
                notifyScheduleChanged()
            }.setNegativeButton("Отмена", null).show()
    }

    private fun notifyScheduleChanged() {
        invalidateScheduleCaches()
        if (isEditorVisible()) refreshEditorUi(animateCards = false)
        if (currentTab == Tab.LESSONS && !isEditorVisible() && !isProfileVisible()) {
            refreshUpcomingLessons(scrollChipIntoView = true)
        }
        if (::scheduleStatusText.isInitialized) updateScheduleStatusLabel()
        if (isPreviewCardVisible()) updateLivePreviewCard()
        LessonWidgetProvider.updateAllWidgets(this)
        LessonWidgetProvider.scheduleNextUpdate(this)
    }

    // =========================================================================
    // ЖИВОЙ ВИДЖЕТ ПРЕВЬЮ И ОБНОВЛЕНИЕ ИНТЕРФЕЙСА
    // =========================================================================

    private fun buildPreviewCard(): LinearLayout {
        previewCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(14), dp(16), dp(14))
            layoutParams = lpMatchWrap(topDp = 4); enablePressFeedback(0.985f)
            setOnClickListener { switchTab(Tab.LESSONS) }
        }
        val topRow = horizontalRow()
        previewPill = TextView(this).apply { textSize = 10.5f; setTypeface(null, Typeface.BOLD); setPadding(dp(10), dp(3), dp(10), dp(3)) }
        previewHwBadge = TextView(this).apply { text = "Моё ДЗ"; textSize = 10f; setTypeface(null, Typeface.BOLD); setPadding(dp(7), dp(3), dp(7), dp(3)); visibility = View.GONE; layoutParams = lpWrap(endDp = 5) }
        previewDnevnikBadge = TextView(this).apply { text = "Дневник"; textSize = 10f; setTypeface(null, Typeface.BOLD); setPadding(dp(7), dp(3), dp(7), dp(3)); visibility = View.GONE; layoutParams = lpWrap(endDp = 5) }
        previewRoom = TextView(this).apply { textSize = 11f; setTypeface(null, Typeface.BOLD); setPadding(dp(8), dp(3), dp(8), dp(3)) }
        topRow.addView(previewPill); topRow.addView(TextView(this).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
        topRow.addView(previewHwBadge); topRow.addView(previewDnevnikBadge); topRow.addView(previewRoom)

        val midRow = horizontalRow().apply { setPadding(0, dp(10), 0, dp(8)) }
        val leftCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; layoutParams = lpWeight(1f) }
        previewSubject = TextView(this).apply { textSize = 18f; setTypeface(null, Typeface.BOLD) }
        previewSub = TextView(this).apply { textSize = 11.5f; setPadding(0, dp(2), dp(8), 0) }
        leftCol.addView(previewSubject); leftCol.addView(previewSub)
        previewTimer = TextView(this).apply { setTypeface(null, Typeface.BOLD) }
        midRow.addView(leftCol); midRow.addView(previewTimer)

        previewProgressTrack = horizontalRow().apply { layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(6)) }
        previewProgressFill = TextView(this).apply { layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 0.55f) }
        previewProgressRest = TextView(this).apply { layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 0.45f) }
        previewProgressTrack.addView(previewProgressFill); previewProgressTrack.addView(previewProgressRest)

        previewExtra = TextView(this).apply { textSize = 11.5f; setPadding(0, dp(8), 0, 0); visibility = View.GONE }
        previewCard.addView(topRow); previewCard.addView(midRow); previewCard.addView(previewProgressTrack); previewCard.addView(previewExtra)
        return previewCard
    }

    private fun formatCountdown(totalSeconds: Long): String {
        val safe = totalSeconds.coerceAtLeast(0L)
        val h = safe / 3600; val m = (safe % 3600) / 60; val s = safe % 60
        return if (h > 0) String.format("%d:%02d:%02d", h, m, s) else String.format("%02d:%02d", m, s)
    }

    private fun setPreviewProgress(fraction: Float) {
        val f = fraction.coerceIn(0.02f, 0.99f)
        (previewProgressFill.layoutParams as LinearLayout.LayoutParams).weight = f
        (previewProgressRest.layoutParams as LinearLayout.LayoutParams).weight = (1f - f).coerceAtLeast(0.01f)
        previewProgressTrack.requestLayout()
    }

    private fun buildLiveExtraLine(lesson: Lesson, nextLesson: Lesson?, activeHwMap: Map<String, List<HomeworkItem>>, targetDate: LocalDate): String {
        val parts = mutableListOf<String>()
        if (lesson.note.isNotBlank()) parts.add("★ ${lesson.note}")
        if (settings.highlightHomework) {
            val hwList = SubjectMatcher.findForLesson(activeHwMap, lesson.subject, targetDate)
            if (hwList.isNotEmpty()) {
                val first = hwList.first()
                parts.add("${if (DnevnikRepository.isFromDnevnik(first)) "Дн.ру" else "Моё ДЗ"}: ${first.task.ifBlank { "вложение" }}")
            }
        }
        if (nextLesson != null) {
            val nextHw = if (settings.highlightHomework) SubjectMatcher.findForLesson(activeHwMap, nextLesson.subject, targetDate) else emptyList()
            val tags = buildList {
                if (nextHw.any { !DnevnikRepository.isFromDnevnik(it) }) add("Моё ДЗ")
                if (nextHw.any { DnevnikRepository.isFromDnevnik(it) }) add("Дн")
            }
            val hwMark = if (tags.isNotEmpty()) " [${tags.joinToString("+")}]" else ""
            parts.add("След: ${nextLesson.subject}$hwMark (${nextLesson.shortRoom()})")
        }
        return parts.joinToString(" • ")
    }

    private fun updateLivePreviewCard(now: LocalDateTime = LocalDateTime.now()) {
        if (settingsScroll == null || !::previewCard.isInitialized) {
            previewCardDirty = true
            return
        }
        val theme = settings.theme
        val today = now.toLocalDate(); val nowTime = now.toLocalTime()
        val minuteKey = today.dayOfYear * 1440 + now.hour * 60 + now.minute

        val needFullBind = previewCardDirty ||
                cachedPreviewState == null ||
                lastPreviewMinuteKey != minuteKey ||
                lastPreviewThemeKey != theme.key ||
                lastPreviewAlpha != settings.bgAlpha

        if (!needFullBind) {
            when (val st = cachedPreviewState) {
                is ScheduleState.BeforeLessons -> {
                    val remainSec = Duration.between(nowTime, st.firstLesson.start).seconds.coerceAtLeast(0L)
                    previewTimer.text = formatCountdown(remainSec)
                    previewTimer.textSize = when { remainSec >= 3600 -> 20f; settings.largeTimer -> 28f; else -> 24f }
                }
                is ScheduleState.InLesson -> {
                    val cur = st.current
                    val totalSec = Duration.between(cur.start, cur.end).seconds.coerceAtLeast(1L)
                    val elapsedSec = Duration.between(cur.start, nowTime).seconds.coerceIn(0L, totalSec)
                    val remainSec = Duration.between(nowTime, cur.end).seconds.coerceAtLeast(0L)
                    previewTimer.text = formatCountdown(remainSec)
                    previewTimer.textSize = when { remainSec >= 3600 -> 20f; settings.largeTimer -> 28f; else -> 24f }
                    if (settings.showProgress) setPreviewProgress(elapsedSec.toFloat() / totalSec.toFloat())
                }
                is ScheduleState.OnBreak -> {
                    val totalSec = Duration.between(st.previous.end, st.next.start).seconds.coerceAtLeast(1L)
                    val elapsedSec = Duration.between(st.previous.end, nowTime).seconds.coerceIn(0L, totalSec)
                    val remainSec = Duration.between(nowTime, st.next.start).seconds.coerceAtLeast(0L)
                    previewTimer.text = formatCountdown(remainSec)
                    previewTimer.textSize = when { remainSec >= 3600 -> 20f; settings.largeTimer -> 28f; else -> 24f }
                    if (settings.showProgress) setPreviewProgress(elapsedSec.toFloat() / totalSec.toFloat())
                }
                else -> {}
            }
            return
        }

        previewCardDirty = false
        lastPreviewMinuteKey = minuteKey
        lastPreviewThemeKey = theme.key
        lastPreviewAlpha = settings.bgAlpha

        val state = ScheduleRepository.getCurrentState(this, now, settings.subgroup)
        cachedPreviewState = state
        val activeHwMap = if (settings.highlightHomework) getActiveHwMapCached() else emptyMap()

        previewCard.setBackgroundResource(theme.cardBgRes)
        previewCard.background?.mutate()?.alpha = settings.bgAlpha
        previewProgressTrack.background = roundedBg(theme.dividerHex, theme.dividerHex, 100)
        previewProgressFill.background = roundedBg(theme.accentHex, theme.accentHex, 100)
        previewCard.background.alpha = settings.bgAlpha
        previewRoom.setBackgroundResource(theme.roomPillBgRes)
        previewRoom.setTextColor(theme.roomTextColor())
        previewSubject.setTextColor(theme.primaryColor())
        previewSub.setTextColor(theme.secondaryColor())
        previewTimer.setTextColor(theme.primaryColor())
        previewExtra.setTextColor(theme.footerColor())

        previewProgressTrack.background = roundedBg(if (theme.isLight) "#E2E8F0" else "#26334A", if (theme.isLight) "#CBD5E1" else "#26334A", 100)
        previewProgressFill.background = roundedBg(theme.accentHex, theme.accentHex, 100)
        previewHwBadge.background = roundedBg(if (theme.isLight) "#EDE9FE" else "#4C1D95", if (theme.isLight) "#7C3AED" else "#A78BFA", 100)
        previewHwBadge.setTextColor(Color.parseColor(if (theme.isLight) "#6D28D9" else "#EDE9FE"))
        previewDnevnikBadge.background = roundedBg(if (theme.isLight) "#CFFAFE" else "#083344", if (theme.isLight) "#0891B2" else "#22D3EE", 100)
        previewDnevnikBadge.setTextColor(Color.parseColor(if (theme.isLight) "#0E7490" else "#A5F3FC"))

        var personalBadge: String? = null; var dnevnikBadge: String? = null; var extraText = ""
        fun applySubjectHwBadges(subject: String, targetDate: LocalDate) {
            val matched = SubjectMatcher.findForLesson(activeHwMap, subject, targetDate)
            val myCount = matched.count { !DnevnikRepository.isFromDnevnik(it) }
            val dnCount = matched.count { DnevnikRepository.isFromDnevnik(it) }
            if (myCount > 0) personalBadge = if (myCount > 1) "Моё ДЗ ($myCount)" else "Моё ДЗ"
            if (dnCount > 0) dnevnikBadge = if (dnCount > 1) "Дн.ру ($dnCount)" else "Дн.ру"
        }

        when (state) {
            is ScheduleState.BeforeLessons -> {
                val first = state.firstLesson
                val remainSec = Duration.between(nowTime, first.start).seconds.coerceAtLeast(0L)
                previewPill.setBackgroundResource(theme.breakPillBgRes); previewPill.setTextColor(theme.breakPillTextColor()); previewPill.text = "СКОРО УРОК"
                previewRoom.visibility = if (first.room.isNotBlank()) View.VISIBLE else View.GONE; previewRoom.text = first.formattedRoom()
                previewSubject.text = "${first.number}. ${first.subject}"
                previewSub.text = buildString { append("Начало в ${first.startFormatted} – ${first.endFormatted}"); if (settings.showTeacher && first.teacher.isNotBlank()) append(" • ${first.teacher}") }
                previewTimer.visibility = View.VISIBLE; previewTimer.text = formatCountdown(remainSec)
                previewTimer.textSize = when { remainSec >= 3600 -> 20f; settings.largeTimer -> 28f; else -> 24f }
                previewProgressTrack.visibility = View.GONE
                applySubjectHwBadges(first.subject, today); extraText = buildLiveExtraLine(first, state.secondLesson, activeHwMap, today)
            }
            is ScheduleState.InLesson -> {
                val cur = state.current
                val totalSec = Duration.between(cur.start, cur.end).seconds.coerceAtLeast(1L)
                val elapsedSec = Duration.between(cur.start, nowTime).seconds.coerceIn(0L, totalSec)
                val remainSec = Duration.between(nowTime, cur.end).seconds.coerceAtLeast(0L)
                previewPill.setBackgroundResource(theme.pillBgRes); previewPill.setTextColor(theme.pillTextColor()); previewPill.text = "${cur.number} УРОК • ИДЁТ"
                previewRoom.visibility = if (cur.room.isNotBlank()) View.VISIBLE else View.GONE; previewRoom.text = cur.formattedRoom()
                previewSubject.text = cur.subject
                previewSub.text = buildString { append("${cur.startFormatted} – ${cur.endFormatted}"); if (settings.showTeacher && cur.teacher.isNotBlank()) append(" • ${cur.teacher}") }
                previewTimer.visibility = View.VISIBLE; previewTimer.text = formatCountdown(remainSec)
                previewTimer.textSize = when { remainSec >= 3600 -> 20f; settings.largeTimer -> 28f; else -> 24f }
                previewProgressTrack.visibility = if (settings.showProgress) View.VISIBLE else View.GONE
                if (settings.showProgress) setPreviewProgress(elapsedSec.toFloat() / totalSec.toFloat())
                applySubjectHwBadges(cur.subject, today); extraText = buildLiveExtraLine(cur, state.next, activeHwMap, today)
            }
            is ScheduleState.OnBreak -> {
                val prev = state.previous; val next = state.next
                val totalSec = Duration.between(prev.end, next.start).seconds.coerceAtLeast(1L)
                val elapsedSec = Duration.between(prev.end, nowTime).seconds.coerceIn(0L, totalSec)
                val remainSec = Duration.between(nowTime, next.start).seconds.coerceAtLeast(0L)
                previewPill.setBackgroundResource(theme.breakPillBgRes); previewPill.setTextColor(theme.breakPillTextColor()); previewPill.text = "ПЕРЕМЕНА"
                previewRoom.visibility = if (next.room.isNotBlank()) View.VISIBLE else View.GONE; previewRoom.text = next.formattedRoom()
                previewSubject.text = "Дальше: ${next.subject}"
                previewSub.text = buildString { append("${next.number} урок в ${next.startFormatted}"); if (settings.showTeacher && next.teacher.isNotBlank()) append(" • ${next.teacher}") }
                previewTimer.visibility = View.VISIBLE; previewTimer.text = formatCountdown(remainSec)
                previewTimer.textSize = when { remainSec >= 3600 -> 20f; settings.largeTimer -> 28f; else -> 24f }
                previewProgressTrack.visibility = if (settings.showProgress) View.VISIBLE else View.GONE
                if (settings.showProgress) setPreviewProgress(elapsedSec.toFloat() / totalSec.toFloat())
                applySubjectHwBadges(next.subject, today); extraText = buildLiveExtraLine(next, null, activeHwMap, today)
            }
            is ScheduleState.Finished -> {
                previewPill.setBackgroundResource(theme.pillBgRes); previewPill.setTextColor(theme.pillTextColor())
                previewPill.text = if (state.isWeekend) "ВЫХОДНОЙ" else "УРОКИ ОКОНЧЕНЫ"
                val nextList = state.nextDayLessons; val targetDate = state.nextDayDate
                previewRoom.visibility = if (nextList.isNotEmpty()) View.VISIBLE else View.GONE; previewRoom.text = "${nextList.size} ур."
                previewSubject.text = state.nextDayName
                previewSub.text = if (nextList.isEmpty()) "Уроков нет — можно отдыхать"
                else "С ${nextList.first().startFormatted} до ${nextList.last().endFormatted}"
                previewTimer.visibility = View.GONE; previewProgressTrack.visibility = View.GONE
                if (nextList.isNotEmpty()) {
                    val allMatched = nextList.flatMap { SubjectMatcher.findForLesson(activeHwMap, it.subject, targetDate) }
                    if (allMatched.any { !DnevnikRepository.isFromDnevnik(it) }) personalBadge = "Есть ДЗ"
                    if (allMatched.any { DnevnikRepository.isFromDnevnik(it) }) dnevnikBadge = "Дн.ру"
                    extraText = nextList.joinToString(" • ") { l ->
                        val matched = SubjectMatcher.findForLesson(activeHwMap, l.subject, targetDate)
                        val tags = buildList {
                            if (matched.any { !DnevnikRepository.isFromDnevnik(it) }) add("Моё ДЗ")
                            if (matched.any { DnevnikRepository.isFromDnevnik(it) }) add("Дн")
                        }
                        "${l.number}. ${l.subject}${if (tags.isNotEmpty()) " [${tags.joinToString("+")}]" else ""}"
                    }
                }
            }
        }

        cachedPreviewPersonalBadge = personalBadge
        cachedPreviewDnevnikBadge = dnevnikBadge
        cachedPreviewExtra = extraText

        previewHwBadge.visibility = if (personalBadge != null) View.VISIBLE else View.GONE
        previewHwBadge.text = personalBadge ?: "Моё ДЗ"
        previewDnevnikBadge.visibility = if (dnevnikBadge != null) View.VISIBLE else View.GONE
        previewDnevnikBadge.text = dnevnikBadge ?: "Дн.ру"
        previewExtra.visibility = if (extraText.isNotBlank()) View.VISIBLE else View.GONE
        previewExtra.text = extraText
    }

    private fun buildSwitchRow(label: String, initial: Boolean, onToggle: (Boolean) -> Unit): LinearLayout =
        horizontalRow().apply {
            background = roundedBg(appTheme.bgCard, appTheme.border, 12)
            setPadding(dp(14), dp(8), dp(14), dp(8)); layoutParams = lpMatchWrap(bottomDp = 8)
            addView(TextView(this@MainActivity).apply {
                text = label; textSize = 14f; setTextColor(Color.parseColor(appTheme.textPrimary)); layoutParams = lpWeight(1f)
            })
            addView(Switch(this@MainActivity).apply {
                isChecked = initial; styleSwitch(this)
                setOnCheckedChangeListener { view, isChecked -> view.hapticTap(); onToggle(isChecked) }
            })
        }

    private fun updateSettings(newSettings: WidgetSettings) {
        val subgroupChanged = newSettings.subgroup != settings.subgroup
        settings = newSettings
        ScheduleRepository.saveSettings(this, settings)
        if (subgroupChanged) invalidateScheduleCaches()
        previewCardDirty = true
        refreshSettingsControlsUi()
        if (isPreviewCardVisible()) updateLivePreviewCard()
        LessonWidgetProvider.updateAllWidgets(this)
        LessonWidgetProvider.scheduleNextUpdate(this)
    }



    private fun updateScheduleStatusLabel() {
        if (!::scheduleStatusText.isInitialized) return
        val (dnSyncMs, dnMaxDate) = ScheduleRepository.getDnevnikScheduleSyncInfo(this)
        val useDn = ScheduleRepository.isDnevnikScheduleEnabled(this) && DnevnikRepository.isLoggedIn(this) && dnSyncMs > 0L
        scheduleStatusText.text = when {
            useDn -> buildString {
                append("Дневник.ру: расписание и замены")
                if (dnMaxDate != null) append(" до ${dnMaxDate.format(shortDateFmt)}")
                append(" • обновл. ${syncFmt.format(Date(dnSyncMs))}")
            }
            ScheduleRepository.hasCustomSchedule(this) -> "Активно: своё расписание (можно изменить или сбросить)"
            else -> "Активно: встроенное расписание 5/2"
        }
    }

    private fun refreshSettingsControlsUi() {
        if (settingsScroll == null) return
        val theme = settings.theme
        refreshSettingsSubTabsStyle()
        if (::vibrateMinutesRow.isInitialized) {
            vibrateMinutesRow.visibility = if (settings.vibrateBeforeBell) View.VISIBLE else View.GONE
        }
        vibMinButtons.forEach { (mins, btn) ->
            styleSelectableButton(btn, mins == settings.vibrateMinutes, appTheme.accentSoftBg, appTheme.accent, appTheme.accentText, appTheme.bgCard, appTheme.border, appTheme.textSecondary, 12)
        }
        themeButtons.forEach { (t, btn) ->
            styleSelectableButton(btn, t == theme, appTheme.accentSoftBg, appTheme.accent, appTheme.accentText, appTheme.bgCard, appTheme.border, appTheme.textSecondary, 12)
        }
        alphaButtons.forEach { (alpha, btn) ->
            styleSelectableButton(btn, alpha == settings.bgAlpha, appTheme.accentSoftBg, appTheme.accent, appTheme.accentText, appTheme.bgCard, appTheme.border, appTheme.textSecondary, 12)
        }
    }

    private fun refreshVisibleTabOnly(scrollChipIntoView: Boolean = false) {
        when (currentTab) {
            Tab.LESSONS -> if (lessonsTabDirty) refreshUpcomingLessons(scrollChipIntoView = scrollChipIntoView)
            Tab.HOMEWORK -> if (homeworkTabDirty) refreshHomeworkUi()
            Tab.GRADES -> if (gradesTabDirty) refreshGradesUi()
            Tab.SETTINGS -> {
                refreshSettingsControlsUi()
                if (isPreviewCardVisible()) updateLivePreviewCard()
            }
        }
    }

    private fun refreshAllUi() {
        refreshNavBarSelection()
        updateHomeworkNavBadge()
        getSnapshotCached()?.let { ProfileAnalyticsEngine.cachePeriodSnapshot(this, it) }
        refreshAvatarViews()

        lessonsTabDirty = true
        homeworkTabDirty = true
        gradesTabDirty = true
        previewCardDirty = true

        refreshVisibleTabOnly(scrollChipIntoView = true)
        if (::scheduleStatusText.isInitialized) updateScheduleStatusLabel()
        if (isProfileVisible()) refreshProfileUi()
    }
}