package com.example.widgetandroid

import android.animation.ValueAnimator
import android.app.AlertDialog
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.ExifInterface
import android.net.Uri
import android.text.InputType
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.animation.DecelerateInterpolator
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// =========================================================================
// ХРАНИЛИЩЕ И ОТОБРАЖЕНИЕ АВАТАРКИ ПРОФИЛЯ
// =========================================================================

object ProfileAvatarHelper {
    private const val DIR_NAME = "profile_avatar"
    private const val FILE_NAME = "avatar.jpg"

    fun getAvatarFile(context: Context): File {
        val dir = File(context.filesDir, DIR_NAME)
        if (!dir.exists()) dir.mkdirs()
        return File(dir, FILE_NAME)
    }

    @Volatile private var cachedBmp: Bitmap? = null
    @Volatile private var cachedStamp: String? = null

    fun invalidateMemoryCache() {
        cachedBmp = null
        cachedStamp = null
    }

    fun loadBitmap(context: Context, maxSidePx: Int = 360): Bitmap? {
        val file = getAvatarFile(context)
        if (!file.exists()) {
            invalidateMemoryCache()
            return null
        }
        val stamp = "${file.length()}_${file.lastModified()}_$maxSidePx"
        val mem = cachedBmp
        if (mem != null && !mem.isRecycled && cachedStamp == stamp) return mem

        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            val maxDim = max(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
            var sample = 1
            while (maxDim / sample > maxSidePx * 2) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeFile(file.absolutePath, opts)?.also {
                cachedBmp = it
                cachedStamp = stamp
            }
        }.getOrNull()
    }

    fun saveFromUri(context: Context, uri: Uri): Boolean {
        return runCatching {
            val temp = File(context.cacheDir, "tmp_avatar_pick.jpg")
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(temp).use { output -> input.copyTo(output) }
            } ?: return false
            val ok = saveCompressedFile(temp, getAvatarFile(context))
            temp.delete()
            if (ok) invalidateMemoryCache()
            ok
        }.getOrDefault(false)
    }

    fun saveFromFile(context: Context, file: File): Boolean {
        if (!file.exists()) return false
        val ok = saveCompressedFile(file, getAvatarFile(context))
        file.delete()
        if (ok) invalidateMemoryCache()
        return ok
    }

    fun createTempCameraFile(context: Context): File {
        val dir = File(context.cacheDir, "camera_cache")
        if (!dir.exists()) dir.mkdirs()
        return File(dir, "avatar_cam_${System.currentTimeMillis()}.jpg")
    }

    fun hasCustomAvatar(context: Context): Boolean = getAvatarFile(context).exists()

    fun importAvatarFromUri(context: Context, uri: Uri): Boolean = saveFromUri(context, uri)

    fun importAvatarFromFile(context: Context, file: File): Boolean = saveFromFile(context, file)

    fun clearAvatar(context: Context) = clear(context)

    fun clear(context: Context) {
        getAvatarFile(context).delete()
        invalidateMemoryCache()
    }

    fun extractInitials(studentName: String?): String {
        val clean = studentName?.trim().orEmpty()
        if (clean.isBlank()) return "ЛК"
        val parts = clean.split(Regex("\\s+")).filter { it.isNotBlank() }
        return when {
            parts.size >= 2 -> "${parts[0].first().uppercaseChar()}${parts[1].first().uppercaseChar()}"
            parts.size == 1 -> parts[0].take(2).uppercase()
            else -> "ЛК"
        }
    }

    private fun saveCompressedFile(src: File, dst: File): Boolean {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(src.absolutePath, bounds)
        val maxDim = max(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
        var sample = 1
        while (maxDim / sample > 900) sample *= 2

        val decoded = BitmapFactory.decodeFile(
            src.absolutePath,
            BitmapFactory.Options().apply { inSampleSize = sample }
        ) ?: return false

        val oriented = applyExifOrientation(src.absolutePath, decoded)
        val size = min(oriented.width, oriented.height)
        val x = (oriented.width - size) / 2
        val y = (oriented.height - size) / 2
        val cropped = Bitmap.createBitmap(oriented, x, y, size, size)
        if (cropped !== oriented) oriented.recycle()

        val scaled = if (size > 512) {
            Bitmap.createScaledBitmap(cropped, 512, 512, true).also {
                if (it !== cropped) cropped.recycle()
            }
        } else cropped

        FileOutputStream(dst).use { out ->
            scaled.compress(Bitmap.CompressFormat.JPEG, 90, out)
        }
        scaled.recycle()
        return true
    }

    private fun applyExifOrientation(path: String, bmp: Bitmap): Bitmap {
        val exif = runCatching { ExifInterface(path) }.getOrNull() ?: return bmp
        val orientation = exif.getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL
        )
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
            else -> return bmp
        }
        val rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, matrix, true)
        if (rotated !== bmp) bmp.recycle()
        return rotated
    }
}

class ProfileAvatarView @JvmOverloads constructor(
    context: Context,
    private val sizeDp: Int = 40,
    private val showEditBadge: Boolean = false
) : View(context) {
    private var avatarBitmap: Bitmap? = null
    private var initialsText: String = "ЛК"
    private var isActiveTab: Boolean = false

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val badgeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#2563EB") }
    private val badgeStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#0B1120")
        style = Paint.Style.STROKE
    }
    private val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    private val clipPath = Path()
    private val destRect = RectF()
    private var bitmapShader: BitmapShader? = null
    private var fallbackGradient: LinearGradient? = null
    private val shaderMatrix = Matrix()
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        fallbackGradient = if (w > 0 && h > 0) {
            LinearGradient(
                0f, 0f, w.toFloat(), h.toFloat(),
                Color.parseColor("#2563EB"),
                Color.parseColor("#7C3AED"),
                Shader.TileMode.CLAMP
            )
        } else null
    }

    fun setAvatar(bitmap: Bitmap?, initials: String) {
        avatarBitmap = bitmap
        initialsText = initials.ifBlank { "ЛК" }
        bitmapShader = bitmap?.let { BitmapShader(it, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
        invalidate()
    }

    fun bind(studentName: String? = null) {
        val name = studentName ?: DnevnikRepository.getSnapshot(context)?.profile?.studentName
        setAvatar(ProfileAvatarHelper.loadBitmap(context), ProfileAvatarHelper.extractInitials(name))
    }

    fun bind(ctx: Context, studentName: String? = null) {
        val name = studentName ?: DnevnikRepository.getSnapshot(ctx)?.profile?.studentName
        setAvatar(ProfileAvatarHelper.loadBitmap(ctx), ProfileAvatarHelper.extractInitials(name))
    }

    fun bind(bitmap: Bitmap?, initials: String) {
        setAvatar(bitmap, initials)
    }

    fun setActive(active: Boolean) {
        isActiveTab = active
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val desired = (sizeDp * resources.displayMetrics.density).roundToInt()
        setMeasuredDimension(
            resolveSize(desired, widthMeasureSpec),
            resolveSize(desired, heightMeasureSpec)
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        val cx = w / 2f
        val cy = h / 2f
        val strokeW = resources.displayMetrics.density * if (isActiveTab) 2.2f else 1.5f
        val r = min(w, h) / 2f - strokeW

        val shader = bitmapShader
        val bmp = avatarBitmap
        if (shader != null && bmp != null) {
            val scale = max((r * 2f) / bmp.width, (r * 2f) / bmp.height)
            val dx = cx - (bmp.width * scale) / 2f
            val dy = cy - (bmp.height * scale) / 2f
            shaderMatrix.reset()
            shaderMatrix.setScale(scale, scale)
            shaderMatrix.postTranslate(dx, dy)
            shader.setLocalMatrix(shaderMatrix)
            bitmapPaint.shader = shader
            clipPath.reset()
            clipPath.addCircle(cx, cy, r, Path.Direction.CW)
            canvas.drawPath(clipPath, bitmapPaint)
        } else {
            bgPaint.shader = fallbackGradient
            destRect.set(cx - r, cy - r, cx + r, cy + r)
            canvas.drawOval(destRect, bgPaint)
            textPaint.textSize = r * 0.78f
            val fm = textPaint.fontMetrics
            val textY = cy - (fm.ascent + fm.descent) / 2f
            canvas.drawText(initialsText, cx, textY, textPaint)
        }

        val theme = AppThemeManager.getTheme(context)
        ringPaint.strokeWidth = strokeW
        ringPaint.color = Color.parseColor(if (isActiveTab) theme.accent else theme.textMuted)
        canvas.drawCircle(cx, cy, r, ringPaint)

        if (showEditBadge) {
            val br = (r * 0.34f).coerceAtLeast(resources.displayMetrics.density * 7f)
            val bx = cx + r * 0.68f
            val by = cy + r * 0.68f
            badgeBgPaint.color = Color.parseColor(theme.accent)
            badgeStrokePaint.color = Color.parseColor(theme.bgCard)
            badgeStrokePaint.strokeWidth = resources.displayMetrics.density * 1.6f
            canvas.drawCircle(bx, by, br, badgeBgPaint)
            canvas.drawCircle(bx, by, br, badgeStrokePaint)
            badgeTextPaint.textSize = br * 1.15f
            val bfm = badgeTextPaint.fontMetrics
            canvas.drawText("✎", bx, by - (bfm.ascent + bfm.descent) / 2f, badgeTextPaint)
        }
    }
}

// =========================================================================
// МОДЕЛИ АНАЛИТИКИ
// =========================================================================

data class CachedPeriodSummary(
    val periodId: String,
    val periodName: String,
    val shortName: String,
    val overallAvg: Double,
    val markCount: Int,
    val fivesCount: Int,
    val foursCount: Int,
    val threesCount: Int,
    val twosCount: Int,
    val absences: Int,
    val updatedAtMs: Long
)

data class TrendPoint(
    val label: String,
    val avg: Double,
    val count: Int
)

data class SubjectAvgPoint(
    val subjectId: String,
    val subjectName: String,
    val avg: Double,
    val markCount: Int,
    val subject: DnevnikSubjectGrades
)

data class WeakSubjectInsight(
    val subject: DnevnikSubjectGrades,
    val reason: String,
    val actionHint: String,
    val severity: Int
)

data class StrongSubjectInsight(
    val subject: DnevnikSubjectGrades,
    val summary: String
)

data class FormFactorSlice(
    val shortLabel: String,
    val fullTitle: String,
    val earned: Double,
    val max: Int,
    val colorHex: String,
    val improveHint: String
) {
    val missing: Double get() = (max - earned).coerceAtLeast(0.0)
    val ratio: Float get() = if (max > 0) (earned / max.toDouble()).toFloat().coerceIn(0f, 1f) else 0f
}

data class PersonalStatsReport(
    val overallAvg: Double?,
    val totalMarks: Int,
    val fives: Int,
    val fours: Int,
    val threes: Int,
    val twosAndLower: Int,
    val qualityPercent: Int,
    val avg14d: Double?,
    val prev14d: Double?,
    val delta14d: Double?,
    val recent14MarkCount: Int,
    val prev14MarkCount: Int,
    val recent14Fives: Int,
    val recent14Fours: Int,
    val recent14Lower: Int,
    val recent14QualityPct: Int,
    val recent14FormScore: Int,
    val recent14FormLabel: String,
    val recent14FormAdvice: String,
    val hwDoneCount: Int,
    val hwTotalCount: Int,
    val hwCompletionPct: Int,
    val hwOverdueCount: Int,
    val hw14dDone: Int,
    val hw14dTotal: Int,
    val hw14dPct: Int,
    val totalAbsences: Int,
    val totalLate: Int,
    val totalIll: Int,
    val formScore: Int,
    val formLabel: String,
    val formAdvice: String,
    val generalFactors: List<FormFactorSlice>,
    val recent14Factors: List<FormFactorSlice>,
    val activePeriod: DnevnikPeriod?,
    val previousPeriodSummary: CachedPeriodSummary?,
    val subjectAverages: List<SubjectAvgPoint>,
    val overallWeeklyTrend: List<TrendPoint>,
    val subjectWeeklyTrends: Map<String, List<TrendPoint>>,
    val weakSubjects: List<WeakSubjectInsight>,
    val strongSubjects: List<StrongSubjectInsight>
)

// =========================================================================
// КАСТОМНЫЕ ГРАФИКИ (С АНИМАЦИЯМИ И ТАКТИЛЬНЫМ ОТКЛИКОМ)
// =========================================================================

class SubjectAveragesAxisView(context: Context) : View(context) {
    private val d = resources.displayMetrics.density
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#94A3B8")
        textSize = 10f * d
        textAlign = Paint.Align.RIGHT
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        textPaint.color = Color.parseColor(AppThemeManager.getTheme(context).textMuted)
        val w = width.toFloat()
        val topPad = 24f * d
        val bottomPad = 42f * d
        val chartH = (height - topPad - bottomPad).coerceAtLeast(10f)
        for (tick in listOf(2.0, 3.0, 4.0, 5.0)) {
            val y = topPad + chartH * (1f - ((tick - 2.0) / 3.0).toFloat())
            canvas.drawText(tick.toInt().toString(), w - 6f * d, y + 3.5f * d, textPaint)
        }
    }
}

class SubjectAveragesChartView(context: Context) : View(context) {
    private val d = resources.displayMetrics.density
    private var items: List<SubjectAvgPoint> = emptyList()
    private var onBarClick: ((SubjectAvgPoint) -> Unit)? = null
    private val barRects = mutableListOf<Pair<RectF, SubjectAvgPoint>>()
    private val tempBarRect = RectF()
    private var barShaders: List<LinearGradient> = emptyList()
    private var barLabelColors: IntArray = IntArray(0)
    private var cachedBarsW: Int = 0
    private var cachedBarsH: Int = 0
    private var cachedBarsAccent: String = ""
    private var cachedBarsLight: Boolean? = null
    private var selectedIndex: Int = -1
    private var animProgress: Float = 1f
    private var revealAnim: ValueAnimator? = null

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#24324B")
        strokeWidth = 1f * d
    }
    private val threshGoodPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#5510B981")
        strokeWidth = 1.1f * d
        pathEffect = DashPathEffect(floatArrayOf(6f * d, 5f * d), 0f)
    }
    private val threshMidPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#55F59E0B")
        strokeWidth = 1.1f * d
        pathEffect = DashPathEffect(floatArrayOf(6f * d, 5f * d), 0f)
    }
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val highlightStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * d
        color = Color.parseColor("#E0F2FE")
    }
    private val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 10.5f * d
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#CBD5E1")
        textSize = 9.8f * d
        textAlign = Paint.Align.CENTER
    }
    private val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#64748B")
        textSize = 8.5f * d
        textAlign = Paint.Align.CENTER
    }

    fun setData(data: List<SubjectAvgPoint>, animate: Boolean = true, onClick: (SubjectAvgPoint) -> Unit) {
        items = data
        onBarClick = onClick
        selectedIndex = -1
        requestLayout()
        revealAnim?.cancel()
        if (animate && data.isNotEmpty()) {
            animProgress = 0f
            revealAnim = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 520L
                interpolator = DecelerateInterpolator(1.7f)
                addUpdateListener {
                    animProgress = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
        } else {
            animProgress = 1f
            invalidate()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val parentMin = MeasureSpec.getSize(widthMeasureSpec)
        val slotW = (58f * d).toInt()
        val desiredW = max(parentMin, items.size * slotW + (16f * d).toInt())
        val h = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(desiredW, h)
    }

    private fun shortSubjectName(name: String): String {
        val clean = name.trim()
        return when {
            clean.contains("Алгебра", true) -> "Алгебра"
            clean.contains("Геометр", true) -> "Геомет."
            clean.contains("Вероятн", true) -> "Вероятн."
            clean.contains("Русский", true) -> "Русский"
            clean.contains("Литерат", true) -> "Лит-ра"
            clean.contains("Англий", true) -> "Англ."
            clean.contains("Практикум", true) -> "Практ.И."
            clean.contains("Информ", true) -> "Информ."
            clean.contains("Истор", true) -> "История"
            clean.contains("Обществ", true) -> "Общест."
            clean.contains("Физкульт", true) -> "Физ-ра"
            clean.contains("Физик", true) -> "Физика"
            clean.contains("Хими", true) -> "Химия"
            clean.contains("Биолог", true) -> "Биолог."
            clean.contains("Географ", true) -> "Геогр."
            clean.contains("ОБЗР", true) -> "ОБЗР"
            clean.contains("проект", true) -> "Проект"
            else -> if (clean.length <= 8) clean else clean.take(7) + "."
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        barRects.clear()
        if (items.isEmpty()) return
        val theme = AppThemeManager.getTheme(context)
        gridPaint.color = Color.parseColor(theme.border)
        highlightStrokePaint.color = Color.parseColor(theme.textPrimary)
        labelPaint.color = Color.parseColor(theme.textSecondary)
        subPaint.color = Color.parseColor(theme.textMuted)

        val w = width.toFloat()
        val topPad = 24f * d
        val bottomPad = 42f * d
        val chartH = (height - topPad - bottomPad).coerceAtLeast(10f)
        fun yFor(v: Double): Float {
            val norm = ((v.coerceIn(2.0, 5.0) - 2.0) / 3.0).toFloat()
            return topPad + chartH * (1f - norm)
        }

        val yBase = yFor(2.0)
        for (tick in listOf(2.0, 3.0, 4.0, 5.0)) {
            val y = yFor(tick)
            canvas.drawLine(0f, y, w, y, gridPaint)
        }
        canvas.drawLine(0f, yFor(4.5), w, yFor(4.5), threshGoodPaint)
        canvas.drawLine(0f, yFor(3.5), w, yFor(3.5), threshMidPaint)

        if (barShaders.size != items.size || cachedBarsW != width || cachedBarsH != height ||
            cachedBarsAccent != theme.accent || cachedBarsLight != theme.isLight) {
            cachedBarsW = width
            cachedBarsH = height
            cachedBarsAccent = theme.accent
            cachedBarsLight = theme.isLight
            barLabelColors = IntArray(items.size)
            barShaders = items.mapIndexed { idx, item ->
                val targetTopY = yFor(item.avg)
                val (topHex, botHex, labelHex) = when {
                    item.avg >= 4.5 -> Triple("#34D399", "#059669", theme.successText)
                    item.avg >= 3.6 -> Triple(theme.accent, if (theme.isLight) "#0284C7" else "#1D4ED8", theme.infoText)
                    else -> Triple("#FB7185", "#BE123C", theme.dangerText)
                }
                barLabelColors[idx] = Color.parseColor(labelHex)
                LinearGradient(
                    0f, targetTopY, 0f, yBase,
                    Color.parseColor(topHex),
                    Color.parseColor(botHex),
                    Shader.TileMode.CLAMP
                )
            }
        }

        val padX = 8f * d
        val slotW = ((w - padX * 2f) / items.size.coerceAtLeast(1)).coerceAtLeast(48f * d)
        val barW = min(30f * d, slotW * 0.56f)

        items.forEachIndexed { idx, item ->
            val cx = padX + slotW * idx + slotW / 2f
            val targetTopY = yFor(item.avg)
            val curTopY = yBase - (yBase - targetTopY) * animProgress
            val left = cx - barW / 2f
            val right = cx + barW / 2f

            barPaint.shader = barShaders[idx]

            val r = 7f * d
            tempBarRect.set(left, min(curTopY, yBase - 4f * d), right, yBase)
            canvas.drawRoundRect(tempBarRect, r, r, barPaint)
            if (idx == selectedIndex) {
                canvas.drawRoundRect(tempBarRect, r, r, highlightStrokePaint)
            }

            barRects.add(RectF(left - 10f * d, topPad, right + 10f * d, height.toFloat()) to item)

            valuePaint.alpha = (255 * animProgress).roundToInt()
            valuePaint.color = barLabelColors[idx]
            canvas.drawText(String.format("%.2f", item.avg), cx, curTopY - 6f * d, valuePaint)

            canvas.drawText(shortSubjectName(item.subjectName), cx, yBase + 16f * d, labelPaint)
            canvas.drawText("${item.markCount} оц.", cx, yBase + 29f * d, subPaint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                selectedIndex = barRects.indexOfFirst { it.first.contains(event.x, event.y) }
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP -> {
                val hit = barRects.firstOrNull { it.first.contains(event.x, event.y) }?.second
                selectedIndex = -1
                invalidate()
                if (hit != null) {
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    onBarClick?.invoke(hit)
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                selectedIndex = -1
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}

class TrendLineChartView(context: Context) : View(context) {
    private var points: List<TrendPoint> = emptyList()
    private val d = resources.displayMetrics.density
    private var animProgress: Float = 1f
    private var revealAnim: ValueAnimator? = null

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#24324B")
        strokeWidth = 1f * d
    }
    private val threshGoodPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#5510B981")
        strokeWidth = 1.1f * d
        pathEffect = DashPathEffect(floatArrayOf(6f * d, 5f * d), 0f)
    }
    private val threshMidPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#55F59E0B")
        strokeWidth = 1.1f * d
        pathEffect = DashPathEffect(floatArrayOf(6f * d, 5f * d), 0f)
    }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#38BDF8")
        strokeWidth = 2.6f * d
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val dotOuterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0B1120") }
    private val dotInnerPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val axisPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#94A3B8")
        textSize = 10f * d
    }
    private val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#E0F2FE")
        textSize = 10f * d
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    private val linePath = Path()
    private val fillPath = Path()
    private var cachedFillShader: LinearGradient? = null
    private var cachedFillH: Float = -1f
    private var cachedFillAccent: String = ""

    fun setData(data: List<TrendPoint>, animate: Boolean = true) {
        points = data
        revealAnim?.cancel()
        if (animate && data.isNotEmpty()) {
            animProgress = 0f
            revealAnim = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 460L
                interpolator = DecelerateInterpolator(1.5f)
                addUpdateListener {
                    animProgress = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
        } else {
            animProgress = 1f
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val theme = AppThemeManager.getTheme(context)
        gridPaint.color = Color.parseColor(theme.border)
        linePaint.color = Color.parseColor(theme.accent)
        dotOuterPaint.color = Color.parseColor(theme.bgCard)
        axisPaint.color = Color.parseColor(theme.textMuted)
        valuePaint.color = Color.parseColor(theme.textPrimary)
        val w = width.toFloat()
        val h = height.toFloat()
        val leftPad = 26f * d
        val rightPad = 14f * d
        val topPad = 24f * d
        val bottomPad = 26f * d
        val chartW = (w - leftPad - rightPad).coerceAtLeast(10f)
        val chartH = (h - topPad - bottomPad).coerceAtLeast(10f)

        fun yFor(v: Double): Float {
            val clamped = v.coerceIn(2.0, 5.0)
            val norm = ((clamped - 2.0) / 3.0).toFloat()
            return topPad + chartH * (1f - norm)
        }

        axisPaint.textAlign = Paint.Align.RIGHT
        for (tick in listOf(2.0, 3.0, 4.0, 5.0)) {
            val y = yFor(tick)
            canvas.drawLine(leftPad, y, w - rightPad, y, gridPaint)
            canvas.drawText(tick.toInt().toString(), leftPad - 6f * d, y + 3.5f * d, axisPaint)
        }
        canvas.drawLine(leftPad, yFor(4.5), w - rightPad, yFor(4.5), threshGoodPaint)
        canvas.drawLine(leftPad, yFor(3.5), w - rightPad, yFor(3.5), threshMidPaint)

        if (points.isEmpty()) {
            axisPaint.textAlign = Paint.Align.CENTER
            canvas.drawText("Недостаточно данных по датам оценок", leftPad + chartW / 2f, topPad + chartH / 2f, axisPaint)
            return
        }

        val coords = points.mapIndexed { idx, pt ->
            val x = if (points.size == 1) leftPad + chartW / 2f else leftPad + (chartW * idx / (points.size - 1))
            val y = yFor(pt.avg)
            x to y
        }

        val clipRight = leftPad + chartW * animProgress + 8f * d
        canvas.save()
        canvas.clipRect(0f, 0f, clipRight, h)

        if (coords.size >= 2) {
            linePath.reset()
            fillPath.reset()
            coords.forEachIndexed { idx, (x, y) ->
                if (idx == 0) {
                    linePath.moveTo(x, y)
                    fillPath.moveTo(x, topPad + chartH)
                    fillPath.lineTo(x, y)
                } else {
                    linePath.lineTo(x, y)
                    fillPath.lineTo(x, y)
                }
            }
            fillPath.lineTo(coords.last().first, topPad + chartH)
            fillPath.close()
            if (cachedFillShader == null || cachedFillH != chartH || cachedFillAccent != theme.accent) {
                cachedFillH = chartH
                cachedFillAccent = theme.accent
                val accentColor = Color.parseColor(theme.accent)
                val ar = Color.red(accentColor)
                val ag = Color.green(accentColor)
                val ab = Color.blue(accentColor)
                cachedFillShader = LinearGradient(
                    0f, topPad, 0f, topPad + chartH,
                    Color.argb(68, ar, ag, ab),
                    Color.argb(0, ar, ag, ab),
                    Shader.TileMode.CLAMP
                )
            }
            fillPaint.shader = cachedFillShader
            canvas.drawPath(fillPath, fillPaint)
            canvas.drawPath(linePath, linePaint)
        }

        coords.forEachIndexed { idx, (x, y) ->
            val pt = points[idx]
            val dotColor = when {
                pt.avg >= 4.5 -> theme.successText
                pt.avg >= 3.6 -> theme.accent
                else -> theme.dangerText
            }
            canvas.drawCircle(x, y, 4.8f * d, dotOuterPaint)
            dotInnerPaint.color = Color.parseColor(dotColor)
            canvas.drawCircle(x, y, 3.4f * d, dotInnerPaint)

            val showLabel = idx == 0 || idx == coords.lastIndex || points.size <= 5 || idx % 2 == 0
            if (showLabel) {
                canvas.drawText(String.format("%.2f", pt.avg), x, y - 9f * d, valuePaint)
            }
        }
        canvas.restore()

        axisPaint.textAlign = Paint.Align.CENTER
        coords.forEachIndexed { idx, (x, _) ->
            val showLabel = idx == 0 || idx == coords.lastIndex || points.size <= 5 || idx % 2 == 0
            if (showLabel) {
                canvas.drawText(points[idx].label, x, h - 6f * d, axisPaint)
            }
        }
    }
}

class DistributionSegmentedBarView(context: Context) : View(context) {
    private var segments: List<Pair<Int, Int>> = emptyList()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val clipPath = Path()
    private val rect = RectF()
    private val d = resources.displayMetrics.density
    private var animProgress: Float = 1f
    private var revealAnim: ValueAnimator? = null

    fun setSegments(data: List<Pair<Int, String>>, animate: Boolean = true) {
        segments = data.filter { it.first > 0 }.map { it.first to Color.parseColor(it.second) }
        revealAnim?.cancel()
        if (animate && segments.isNotEmpty()) {
            animProgress = 0f
            revealAnim = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 450L
                interpolator = DecelerateInterpolator(1.6f)
                addUpdateListener {
                    animProgress = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
        } else {
            animProgress = 1f
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        val total = segments.sumOf { it.first }.coerceAtLeast(1)
        rect.set(0f, 0f, w, h)
        clipPath.reset()
        clipPath.addRoundRect(rect, h / 2f, h / 2f, Path.Direction.CW)
        canvas.clipPath(clipPath)

        paint.color = Color.parseColor(AppThemeManager.getTheme(context).bgSurfaceDeep)
        canvas.drawRect(rect, paint)
        if (segments.isEmpty()) return

        var curX = 0f
        val gap = 2f * d
        val targetTotalW = w * animProgress
        segments.forEachIndexed { idx, (count, col) ->
            val partW = (targetTotalW * count / total.toFloat())
            paint.color = col
            val right = if (idx == segments.lastIndex) targetTotalW else (curX + partW - gap).coerceAtLeast(curX)
            canvas.drawRect(curX, 0f, right, h, paint)
            curX += partW
        }
    }
}

class FormBreakdownBarView(context: Context) : View(context) {
    private var factors: List<FormFactorSlice> = emptyList()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#E2E8F0")
    }
    private val clipPath = Path()
    private val rect = RectF()
    private val d = resources.displayMetrics.density
    private var animProgress: Float = 1f
    private var revealAnim: ValueAnimator? = null

    fun setFactors(data: List<FormFactorSlice>, animate: Boolean = true) {
        factors = data
        revealAnim?.cancel()
        if (animate && data.isNotEmpty()) {
            animProgress = 0f
            revealAnim = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 560L
                interpolator = DecelerateInterpolator(1.7f)
                addUpdateListener {
                    animProgress = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
        } else {
            animProgress = 1f
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        rect.set(0f, 0f, w, h)
        clipPath.reset()
        clipPath.addRoundRect(rect, h / 2f, h / 2f, Path.Direction.CW)
        canvas.clipPath(clipPath)

        val theme = AppThemeManager.getTheme(context)
        paint.color = Color.parseColor(theme.bgSurfaceDeep)
        paint.alpha = 255
        canvas.drawRect(rect, paint)
        if (factors.isEmpty()) return

        val totalMax = factors.sumOf { it.max }.coerceAtLeast(1).toFloat()
        val gap = 2f * d
        val earnedItems = factors.filter { it.earned > 0.05 }
        val totalEarned = earnedItems.sumOf { it.earned }.coerceIn(0.0, totalMax.toDouble()).toFloat()
        val earnedFullW = w * (totalEarned / totalMax)
        val drawnEarnedW = earnedFullW * animProgress

        // Заполненная часть: вклад каждого фактора в набранный балл
        var curX = 0f
        if (totalEarned > 0.05f && drawnEarnedW > 0.5f) {
            earnedItems.forEachIndexed { idx, item ->
                val partW = drawnEarnedW * (item.earned.toFloat() / totalEarned)
                val right = if (idx == earnedItems.lastIndex) drawnEarnedW else (curX + partW - gap).coerceAtLeast(curX)
                paint.color = Color.parseColor(item.colorHex)
                paint.alpha = 255
                canvas.drawRect(curX, 0f, right, h, paint)
                curX += partW
            }
        }

        // Незаполненный остаток до 100: приглушённые сегменты того, чего не хватает (от самой большой потери)
        val missingItems = factors.filter { it.missing > 0.2 }.sortedByDescending { it.missing }
        val totalMissing = missingItems.sumOf { it.missing }.toFloat()
        val remainingW = (w - earnedFullW).coerceAtLeast(0f)
        if (totalMissing > 0.2f && remainingW > 1f) {
            var missX = earnedFullW
            val maxGhost = if (theme.isLight) 56 else 44
            val ghostAlpha = (maxGhost * animProgress).roundToInt().coerceIn(0, maxGhost)
            missingItems.forEachIndexed { idx, item ->
                val partW = remainingW * (item.missing.toFloat() / totalMissing)
                val left = if (idx == 0) missX + (gap * 0.5f) else missX
                val right = if (idx == missingItems.lastIndex) w else (missX + partW - gap).coerceAtLeast(left)
                if (right > left) {
                    val base = Color.parseColor(item.colorHex)
                    paint.color = base
                    paint.alpha = ghostAlpha
                    canvas.drawRect(left, 0f, right, h, paint)
                }
                missX += partW
            }
        }

        // Тонкая светлая риска на границе «набрано / не хватает»
        if (totalEarned > 0.5f && totalEarned < totalMax - 0.5f) {
            val markerW = 1.4f * d
            dividerPaint.color = Color.parseColor(theme.bgCard)
            dividerPaint.alpha = (255 * animProgress).roundToInt().coerceIn(0, 255)
            canvas.drawRect(
                (drawnEarnedW - markerW / 2f).coerceIn(0f, w - markerW),
                0f,
                (drawnEarnedW + markerW / 2f).coerceIn(markerW, w),
                h,
                dividerPaint
            )
        }
    }
}
// =========================================================================
// ОСНОВНОЙ ДВИЖОК ЛИЧНОГО КАБИНЕТА
// =========================================================================

object ProfileAnalyticsEngine {

    private fun theme(context: Context): AppTheme = AppThemeManager.getTheme(context)

    private fun dialogThemeId(context: Context): Int =
        if (theme(context).isLight) android.R.style.Theme_DeviceDefault_Light_Dialog_Alert
        else android.R.style.Theme_DeviceDefault_Dialog_Alert

    private const val PREF_HISTORY = "profile_period_history_prefs"
    private const val KEY_SUMMARIES = "summaries_json"
    private const val PREF_SUBJECT_GOALS = "profile_subject_goals_prefs"

    private val shortDateFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM")
    private val fullDateFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy")

    var savedChartMode: Int = 0
    var savedWeeklySubjectId: String? = null
    var hasUserSelectedWeeklySubject: Boolean = false
    var savedFormPage: Int = 0

    private fun hapticTap(view: View, strong: Boolean = false) {
        view.performHapticFeedback(
            if (strong) HapticFeedbackConstants.LONG_PRESS else HapticFeedbackConstants.CLOCK_TICK
        )
    }

    private fun attachPressBounce(view: View, scaleDown: Float = 0.965f) {
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN ->
                    v.animate().scaleX(scaleDown).scaleY(scaleDown).setDuration(75).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                    v.animate().scaleX(1f).scaleY(1f).setDuration(110).start()
            }
            false
        }
    }

    fun loadSubjectGoal(context: Context, subjectName: String): Double? {
        val key = "goal_${SubjectMatcher.canonicalKey(subjectName)}"
        val prefs = context.getSharedPreferences(PREF_SUBJECT_GOALS, Context.MODE_PRIVATE)
        if (!prefs.contains(key)) return null
        val v = prefs.getFloat(key, -1f).toDouble()
        return if (v in 2.0..5.0) v else null
    }

    fun saveSubjectGoal(context: Context, subjectName: String, target: Double?) {
        val key = "goal_${SubjectMatcher.canonicalKey(subjectName)}"
        val editor = context.getSharedPreferences(PREF_SUBJECT_GOALS, Context.MODE_PRIVATE).edit()
        if (target == null) editor.remove(key) else editor.putFloat(key, target.toFloat())
        editor.apply()
    }

    fun loadAllSubjectGoals(context: Context): Map<String, Double> {
        val prefs = context.getSharedPreferences(PREF_SUBJECT_GOALS, Context.MODE_PRIVATE)
        val out = linkedMapOf<String, Double>()
        prefs.all.forEach { (k, v) ->
            if (k.startsWith("goal_") && v is Float && v in 2.0f..5.0f) {
                out[k.removePrefix("goal_")] = v.toDouble()
            }
        }
        return out
    }

    fun cachePeriodSnapshot(context: Context, snap: DnevnikSnapshot) {
        saveCurrentPeriodSummary(context, snap)
    }

    fun saveCurrentPeriodSummary(context: Context, snap: DnevnikSnapshot) {
        val activePeriod = snap.profile.periods.firstOrNull { it.id == snap.selectedPeriodId }
            ?: snap.profile.periods.firstOrNull { it.isDefault } ?: return
        val allMarks = snap.subjects.flatMap { it.marks }.filter { it.usedInAverage && it.numericValue != null }
        val overall = if (allMarks.isNotEmpty()) allMarks.mapNotNull { it.numericValue }.average()
        else {
            val avgs = snap.subjects.mapNotNull { it.averageNumeric }
            if (avgs.isNotEmpty()) avgs.average() else return
        }

        val prefs = context.getSharedPreferences(PREF_HISTORY, Context.MODE_PRIVATE)
        val root = runCatching { JSONObject(prefs.getString(KEY_SUMMARIES, "{}") ?: "{}") }.getOrElse { JSONObject() }
        root.put(activePeriod.id, JSONObject().apply {
            put("periodId", activePeriod.id)
            put("periodName", activePeriod.name)
            put("shortName", activePeriod.shortName)
            put("overallAvg", overall)
            put("markCount", allMarks.size)
            put("fivesCount", allMarks.count { it.numericValue == 5 })
            put("foursCount", allMarks.count { it.numericValue == 4 })
            put("threesCount", allMarks.count { it.numericValue == 3 })
            put("twosCount", allMarks.count { (it.numericValue ?: 5) <= 2 })
            put("absences", snap.subjects.sumOf { it.absenceCount })
            put("updatedAtMs", System.currentTimeMillis())
        })
        prefs.edit().putString(KEY_SUMMARIES, root.toString()).apply()
    }

    fun loadSavedSummaries(context: Context): Map<String, CachedPeriodSummary> {
        val raw = context.getSharedPreferences(PREF_HISTORY, Context.MODE_PRIVATE).getString(KEY_SUMMARIES, "{}") ?: "{}"
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return emptyMap()
        val out = linkedMapOf<String, CachedPeriodSummary>()
        root.keys().forEach { k ->
            val o = root.optJSONObject(k) ?: return@forEach
            out[k] = CachedPeriodSummary(
                periodId = o.optString("periodId", k),
                periodName = o.optString("periodName", k),
                shortName = o.optString("shortName", k),
                overallAvg = o.optDouble("overallAvg", 0.0),
                markCount = o.optInt("markCount", 0),
                fivesCount = o.optInt("fivesCount", 0),
                foursCount = o.optInt("foursCount", 0),
                threesCount = o.optInt("threesCount", 0),
                twosCount = o.optInt("twosCount", 0),
                absences = o.optInt("absences", 0),
                updatedAtMs = o.optLong("updatedAtMs", 0L)
            )
        }
        return out
    }

    fun clearAll(context: Context) {
        context.getSharedPreferences(PREF_HISTORY, Context.MODE_PRIVATE).edit().clear().apply()
        context.getSharedPreferences(PREF_SUBJECT_GOALS, Context.MODE_PRIVATE).edit().clear().apply()
        ProfileAvatarHelper.clear(context)
    }

    fun buildSyncData(context: Context, snap: DnevnikSnapshot, homeworks: List<HomeworkItem>): MyProfileSyncData {
        val report = buildReport(context, snap, homeworks)
        ProfileStyleStore.saveLastFormScore(context, report.formScore)
        return MyProfileSyncData(
            displayName = snap.profile.studentName.ifBlank { "Ученик" },
            schoolName = snap.profile.schoolName,
            groupName = snap.profile.groupName,
            formScore = report.formScore,
            form14dScore = report.recent14FormScore,
            hwPct = report.hwCompletionPct,
            overallAvg = report.overallAvg
        )
    }

    private fun buildReport(context: Context, snap: DnevnikSnapshot, homeworks: List<HomeworkItem>): PersonalStatsReport {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now()
        val recentCutoff = today.minusDays(13)
        val prevCutoff = today.minusDays(27)
        val recentCutoffSec = recentCutoff.atStartOfDay(zone).toEpochSecond()
        val prevCutoffSec = prevCutoff.atStartOfDay(zone).toEpochSecond()

        val subjects = snap.subjects
        val countedMarks = subjects.flatMap { s ->
            s.marks.filter { it.usedInAverage && it.numericValue != null }.map { s to it }
        }
        val nums = countedMarks.mapNotNull { it.second.numericValue }
        val overallAvg = if (nums.isNotEmpty()) nums.average()
        else subjects.mapNotNull { it.averageNumeric }.takeIf { it.isNotEmpty() }?.average()

        val fives = nums.count { it == 5 }
        val fours = nums.count { it == 4 }
        val threes = nums.count { it == 3 }
        val twosAndLower = nums.count { it <= 2 }
        val qualityPct = if (nums.isNotEmpty()) (((fives + fours) * 100.0) / nums.size).roundToInt() else 0

        val recentMarks = mutableListOf<Int>()
        val prevMarks = mutableListOf<Int>()
        countedMarks.forEach { (_, m) ->
            if (m.dateEpochSec <= 0L) return@forEach
            val v = m.numericValue ?: return@forEach
            when {
                m.dateEpochSec >= recentCutoffSec -> recentMarks.add(v)
                m.dateEpochSec >= prevCutoffSec -> prevMarks.add(v)
            }
        }
        val avg14d = recentMarks.takeIf { it.isNotEmpty() }?.average()
        val prev14d = prevMarks.takeIf { it.isNotEmpty() }?.average()
        val delta14d = if (avg14d != null && prev14d != null) avg14d - prev14d else null

        val r14Fives = recentMarks.count { it == 5 }
        val r14Fours = recentMarks.count { it == 4 }
        val r14Lower = recentMarks.count { it <= 3 }
        val r14QualityPct = if (recentMarks.isNotEmpty()) {
            (((r14Fives + r14Fours) * 100.0) / recentMarks.size).roundToInt()
        } else 0

        val hwTotal = homeworks.size
        val hwDone = homeworks.count { it.isDone }
        val hwPct = if (hwTotal > 0) ((hwDone * 100.0) / hwTotal).roundToInt() else 100
        val hwOverdue = homeworks.count {
            if (it.isDone) return@count false
            val due = SubjectMatcher.resolveDueDate(it, today)
            due != null && due.isBefore(today)
        }

        // Статистика ДЗ за последние 14 дней
        val hw14Items = homeworks.filter { hw ->
            val refDate = SubjectMatcher.resolveDueDate(hw, today) ?: run {
                val ms = if (hw.createdAt > 0L) hw.createdAt else System.currentTimeMillis()
                Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
            }
            !refDate.isBefore(recentCutoff) && !refDate.isAfter(today.plusDays(1))
        }
        val hw14Total = hw14Items.size
        val hw14Done = hw14Items.count { it.isDone }
        val hw14Pct = if (hw14Total > 0) ((hw14Done * 100.0) / hw14Total).roundToInt() else hwPct

        val totalAbs = subjects.sumOf { it.absenceCount }
        val totalLate = subjects.sumOf { it.lateCount }
        val totalIll = subjects.sumOf { it.illCount }

        // Общий индекс формы (0..100)
        val scoreGrades = (((overallAvg ?: 4.0) - 2.0) / 3.0).coerceIn(0.0, 1.0) * 55.0
        val scoreTrend = if (delta14d != null) (15.0 + delta14d * 20.0).coerceIn(0.0, 20.0) else 14.0
        val scoreHw = (hwPct / 100.0) * 15.0
        val scoreQuality = (qualityPct / 100.0) * 10.0
        val formScore = (scoreGrades + scoreTrend + scoreHw + scoreQuality).roundToInt().coerceIn(0, 100)
        val (formLabel, formAdvice) = when {
            formScore >= 86 -> "Пиковая форма" to "Отличный баланс оценок, стабильный темп и почти без долгов."
            formScore >= 72 -> "Хорошая форма" to "Идёшь уверенно. Добей слабые предметы и не откладывай ДЗ."
            formScore >= 56 -> "Рабочий ритм" to "Есть запас роста: закрой просроченные ДЗ и подтяни пограничные предметы."
            else -> "Нужен рывок" to "Сфокусируйся на 2–3 самых проседающих предметах."
        }

        // Индекс формы строго за последние 14 дней (единая формула 55 / 20 / 15 / 10)
        val r14BaseAvg = avg14d ?: overallAvg ?: 4.0
        val r14GradePts = ((r14BaseAvg - 2.0) / 3.0).coerceIn(0.0, 1.0) * 55.0
        val r14TrendPts = if (delta14d != null) (15.0 + delta14d * 20.0).coerceIn(0.0, 20.0) else 14.0
        val r14HwPts = (hw14Pct / 100.0) * 15.0
        val r14BaseQualPct = if (recentMarks.isNotEmpty()) r14QualityPct else qualityPct
        val r14QualPts = (r14BaseQualPct / 100.0) * 10.0
        val r14Score = (r14GradePts + r14TrendPts + r14HwPts + r14QualPts).roundToInt().coerceIn(0, 100)
        val (r14Label, r14Advice) = when {
            recentMarks.isEmpty() -> "За 14 дн. мало оценок" to "Оценки за последние 2 недели ещё не накопились — показана сводка по ДЗ и периоду."
            r14Score >= 86 -> "Топ-форма за 14 дней" to "За последние две недели ты держишь высокий средний балл и долю «4» и «5»."
            r14Score >= 72 -> "Крепкие 2 недели" to "Хорошая динамика: удерживай этот темп на контрольных."
            r14Score >= 56 -> "Ровные 14 дней" to "Есть куда ускориться: 2–3 пятёрки заметно поднимут срез."
            else -> "Спад за 14 дней" to "Последние 2 недели дались сложнее обычного — самое время отыграться."
        }

        val isLight = theme(context).isLight
        val fColorGrade = if (isLight) "#0284C7" else "#38BDF8"
        val fColorTrend = if (isLight) "#D97706" else "#F59E0B"
        val fColorHw = if (isLight) "#059669" else "#34D399"
        val fColorQual = if (isLight) "#7C3AED" else "#A78BFA"

        val generalFactors = listOf(
            FormFactorSlice("Средний", "Средний балл (2.00→0, 5.00→55)", scoreGrades, 55, fColorGrade, "подними средний балл по слабым предметам"),
            FormFactorSlice("Динамика", "Динамика за последние 14 дн.", scoreTrend, 20, fColorTrend, "выровняй или ускорь темп оценок к прошлым 2 неделям"),
            FormFactorSlice("ДЗ", "Выполнение домашки", scoreHw, 15, fColorHw, "закрой оставшиеся и просроченные ДЗ"),
            FormFactorSlice("4 и 5", "Доля оценок «4» и «5»", scoreQuality, 10, fColorQual, "больше «4» и «5», меньше «3» и ниже")
        )
        val recent14Factors = listOf(
            FormFactorSlice("Средний", "Средний балл за 14 дн. (2.00→0, 5.00→55)", r14GradePts, 55, fColorGrade, "подтяни оценки в ближайшие дни"),
            FormFactorSlice("Динамика", "Сдвиг к прошлым 14 дн.", r14TrendPts, 20, fColorTrend, "выйди в плюс относительно прошлых 2 недель"),
            FormFactorSlice("ДЗ", "Домашка за последние 14 дн.", r14HwPts, 15, fColorHw, "доделай свежие задания за 2 недели"),
            FormFactorSlice("4 и 5", "Доля «4» и «5» за 14 дн.", r14QualPts, 10, fColorQual, "избегай «3» и ниже в ближайшие недели")
        )

        val activePeriod = snap.profile.periods.firstOrNull { it.id == snap.selectedPeriodId }
            ?: snap.profile.periods.firstOrNull { it.isDefault }
        val activeIdx = snap.profile.periods.indexOfFirst { it.id == activePeriod?.id }
        val summaries = loadSavedSummaries(context)
        val prevPeriodSummary = if (activeIdx > 0) summaries[snap.profile.periods[activeIdx - 1].id] else null

        val subjectAverages = subjects.mapNotNull { s ->
            val avg = s.averageNumeric ?: s.marks.filter { it.usedInAverage && it.numericValue != null }
                .mapNotNull { it.numericValue }.takeIf { it.isNotEmpty() }?.average()
            if (avg != null) SubjectAvgPoint(s.id, s.name, avg, s.marks.size, s) else null
        }.sortedByDescending { it.avg }

        fun buildWeeklyPoints(marks: List<DnevnikMarkEntry>): List<TrendPoint> {
            val grouped = sortedMapOf<LocalDate, MutableList<Int>>()
            marks.forEach { m ->
                if (m.usedInAverage && m.numericValue != null && m.dateEpochSec > 0L) {
                    val d = Instant.ofEpochSecond(m.dateEpochSec).atZone(zone).toLocalDate()
                    val ws = d.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                    grouped.getOrPut(ws) { mutableListOf() }.add(m.numericValue)
                }
            }
            return grouped.entries.map { (ws, list) -> TrendPoint(ws.format(shortDateFmt), list.average(), list.size) }.takeLast(8)
        }

        val overallWeekly = buildWeeklyPoints(subjects.flatMap { it.marks })
        val subjectWeekly = linkedMapOf<String, List<TrendPoint>>()
        subjects.forEach { s -> val pts = buildWeeklyPoints(s.marks); if (pts.isNotEmpty()) subjectWeekly[s.id] = pts }

        val hwActiveBySubj = homeworks.filter { !it.isDone }.groupBy { SubjectMatcher.canonicalKey(it.subject) }
        val weak = mutableListOf<WeakSubjectInsight>()
        val strong = mutableListOf<StrongSubjectInsight>()

        subjects.forEach { s ->
            val avg = s.averageNumeric ?: s.marks.filter { it.usedInAverage && it.numericValue != null }
                .mapNotNull { it.numericValue }.takeIf { it.isNotEmpty() }?.average() ?: return@forEach
            val sRecent = s.marks.filter {
                it.usedInAverage && it.numericValue != null && it.dateEpochSec >= recentCutoffSec
            }.mapNotNull { it.numericValue }
            val sPrev = s.marks.filter {
                it.usedInAverage && it.numericValue != null && it.dateEpochSec in prevCutoffSec until recentCutoffSec
            }.mapNotNull { it.numericValue }

            val sDelta = if (sRecent.isNotEmpty() && sPrev.isNotEmpty()) sRecent.average() - sPrev.average() else 0.0
            val activeHwCnt = hwActiveBySubj[SubjectMatcher.canonicalKey(s.name)]?.size ?: 0

            var sev = 0
            val reasons = mutableListOf<String>()
            if (avg < 3.6) { sev += 4; reasons.add("Низкий балл (${String.format("%.2f", avg)})") }
            else if (avg in 3.60..3.72 || avg in 4.48..4.62) {
                sev += 3; reasons.add("На границе ${if (avg > 4.0) "«5»" else "«4»"} (${String.format("%.2f", avg)})")
            }
            if (sDelta <= -0.18) { sev += 2; reasons.add("Спад за 14 дн.: ${String.format("%.2f", sDelta)}") }
            if (activeHwCnt > 0 && sev > 0) reasons.add("$activeHwCnt актив. ДЗ")

            if (sev >= 3) {
                val target = if (avg < 3.65) 3.65 else 4.65
                val need = DnevnikRepository.marksNeededForTarget(s.marks, target, 5)
                val hint = if (need != null && need > 0) "До «${if (target > 4.0) "5" else "4"}» (${String.format("%.2f", target)}): +$need×«5»"
                else "Нажми, чтобы рассчитать оценки"
                weak.add(WeakSubjectInsight(s, reasons.joinToString(" • "), hint, sev))
            } else if (avg >= 4.65 && sDelta >= -0.05) {
                val extra = buildList {
                    if (sDelta >= 0.08) add("рост +${String.format("%.2f", sDelta)}")
                    add("${s.marks.size} оц.")
                }
                strong.add(StrongSubjectInsight(s, extra.joinToString(" • ")))
            }
        }

        return PersonalStatsReport(
            overallAvg = overallAvg,
            totalMarks = nums.size,
            fives = fives,
            fours = fours,
            threes = threes,
            twosAndLower = twosAndLower,
            qualityPercent = qualityPct,
            avg14d = avg14d,
            prev14d = prev14d,
            delta14d = delta14d,
            recent14MarkCount = recentMarks.size,
            prev14MarkCount = prevMarks.size,
            recent14Fives = r14Fives,
            recent14Fours = r14Fours,
            recent14Lower = r14Lower,
            recent14QualityPct = r14QualityPct,
            recent14FormScore = r14Score,
            recent14FormLabel = r14Label,
            recent14FormAdvice = r14Advice,
            hwDoneCount = hwDone,
            hwTotalCount = hwTotal,
            hwCompletionPct = hwPct,
            hwOverdueCount = hwOverdue,
            hw14dDone = hw14Done,
            hw14dTotal = hw14Total,
            hw14dPct = hw14Pct,
            totalAbsences = totalAbs,
            totalLate = totalLate,
            totalIll = totalIll,
            formScore = formScore,
            formLabel = formLabel,
            formAdvice = formAdvice,
            generalFactors = generalFactors,
            recent14Factors = recent14Factors,
            activePeriod = activePeriod,
            previousPeriodSummary = prevPeriodSummary,
            subjectAverages = subjectAverages,
            overallWeeklyTrend = overallWeekly,
            subjectWeeklyTrends = subjectWeekly,
            weakSubjects = weak.sortedByDescending { it.severity }.take(4),
            strongSubjects = strong.sortedByDescending { it.subject.averageNumeric ?: 0.0 }.take(3)
        )
    }

    // =========================================================================
    // ПОСТРОЕНИЕ ЭКРАНА ЛИЧНОГО КАБИНЕТА
    // =========================================================================

    fun buildScreenContent(
        context: Context,
        container: LinearLayout,
        snap: DnevnikSnapshot?,
        homeworks: List<HomeworkItem>,
        selectedChartSubjectId: String?,
        onSelectChartSubject: (String?) -> Unit,
        onOpenSubjectCalculator: (DnevnikSubjectGrades) -> Unit,
        onOpenHomeworkTab: () -> Unit,
        onSyncPeriodClick: (String) -> Unit,
        onSyncOrLoginClick: () -> Unit,
        onEditAvatarClick: () -> Unit
    ) {
        renderScreenContent(
            context = context,
            container = container,
            snap = snap,
            homeworks = homeworks,
            selectedChartSubjectId = selectedChartSubjectId,
            onSelectChartSubject = onSelectChartSubject,
            onOpenSubjectCalculator = onOpenSubjectCalculator,
            onOpenHomeworkTab = onOpenHomeworkTab,
            onSyncPeriodClick = onSyncPeriodClick,
            onSyncOrLoginClick = onSyncOrLoginClick,
            onEditAvatarClick = onEditAvatarClick,
            animateEntrance = true
        )
    }

    private fun renderScreenContent(
        context: Context,
        container: LinearLayout,
        snap: DnevnikSnapshot?,
        homeworks: List<HomeworkItem>,
        selectedChartSubjectId: String?,
        onSelectChartSubject: (String?) -> Unit,
        onOpenSubjectCalculator: (DnevnikSubjectGrades) -> Unit,
        onOpenHomeworkTab: () -> Unit,
        onSyncPeriodClick: (String) -> Unit,
        onSyncOrLoginClick: () -> Unit,
        onEditAvatarClick: () -> Unit,
        animateEntrance: Boolean
    ) {

        container.removeAllViews()
        val redrawSelf: () -> Unit = {
            renderScreenContent(
                context, container, snap, homeworks, selectedChartSubjectId,
                onSelectChartSubject, onOpenSubjectCalculator, onOpenHomeworkTab,
                onSyncPeriodClick, onSyncOrLoginClick, onEditAvatarClick,
                animateEntrance = false
            )
        }

        if (snap == null) {
            container.addView(buildEmptyProfileCard(context, homeworks, onSyncOrLoginClick, onEditAvatarClick))
            if (animateEntrance) animateSectionsEntrance(context, container)
            return
        }

        val report = buildReport(context, snap, homeworks)
        ProfileStyleStore.saveLastFormScore(context, report.formScore)
        container.addView(buildHeaderCard(context, snap, report.formScore, onEditAvatarClick, onSyncPeriodClick))

        container.addView(buildFormIndexSliderCard(context, report))
        container.addView(buildSelfComparisonSection(context, snap, report, onSyncPeriodClick))
        container.addView(buildSubjectGoalsSection(context, snap, report, onOpenSubjectCalculator, redrawSelf))
        container.addView(
            buildChartsSection(
                context = context,
                snap = snap,
                report = report,
                initialSelectedChartSubjectId = selectedChartSubjectId,
                onOpenSubjectCalculator = onOpenSubjectCalculator
            )
        )
        container.addView(buildDistributionCard(context, report))
        container.addView(buildWeakAndStrongSection(context, report, onOpenSubjectCalculator))
        container.addView(buildHomeworkDisciplineCard(context, report, onOpenHomeworkTab))

        if (animateEntrance) {
            animateSectionsEntrance(context, container)
        }
    }

    private fun animateSectionsEntrance(context: Context, container: LinearLayout) {
        val offset = dp(context, 14).toFloat()
        val interp = DecelerateInterpolator(1.6f)
        for (i in 0 until container.childCount) {
            val child = container.getChildAt(i)
            child.alpha = 0f
            child.translationY = offset
            child.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay((i * 38L).coerceAtMost(240L))
                .setDuration(250L)
                .setInterpolator(interp)
                .start()
        }
    }

    // =========================================================================
    // КАРТОЧКА ПРОФИЛЯ (ШАПКА)
    // =========================================================================

    private fun buildEmptyProfileCard(
        context: Context,
        homeworks: List<HomeworkItem>,
        onSyncOrLoginClick: () -> Unit,
        onEditAvatarClick: () -> Unit
    ): View = ProfileStyleUi.buildStyledHeaderCard(
        context = context,
        style = ProfileStyleStore.get(context),
        radiusDp = 18,
        bottomMarginDp = 10
    ) { col, preset, handle ->
        val topRow = horizontalRow(context).apply {
            val avatar = ProfileAvatarView(context).apply {
                setAvatar(ProfileAvatarHelper.loadBitmap(context), "ЛК")
                layoutParams = LinearLayout.LayoutParams(dp(context, 62), dp(context, 62)).apply {
                    marginEnd = dp(context, 14)
                }
                attachPressBounce(this, 0.94f)
                setOnClickListener { hapticTap(it); onEditAvatarClick() }
            }
            addView(avatar)
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                addView(tv(context, "Личный кабинет", 19f, "#F8FAFC", bold = true))
                addView(tv(context, "Подключи Дневник.ру для статистики, трендов и целей", 12.5f, "#CBD5E1", top = 4))
            })
        }
        col.addView(topRow)
        handle.attachTopRow(topRow)
        val hwInfoTv = tv(context, "Домашек в базе: ${homeworks.size} (выполнено ${homeworks.count { it.isDone }})", 12f, preset.accentHex, top = 12)
        col.addView(hwInfoTv)
        lateinit var styleBtn: Button
        col.addView(horizontalRow(context).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(context, 12)
            }
            addView(button(context, "Войти в Дневник.ру", "#FFFFFF", "#2563EB", "#60A5FA", top = 0) {
                onSyncOrLoginClick()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = dp(context, 8)
                }
            })
            styleBtn = button(context, "🎨 Оформление", preset.accentHex, preset.chipBgHex, preset.borderHex, top = 0) {
                ProfileStyleEditorDialog.show(
                    context = context,
                    currentFormScore = ProfileStyleStore.getEffectiveFormScore(context)
                ) {
                    val newStyle = ProfileStyleStore.get(context)
                    val newPreset = ProfileStyleCatalog.bg(newStyle.bgId)
                    handle.updateStyle(newStyle)
                    hwInfoTv.setTextColor(Color.parseColor(newPreset.accentHex))
                    styleBtn.setTextColor(Color.parseColor(newPreset.accentHex))
                    styleBtn.background = roundedBg(newPreset.chipBgHex, newPreset.borderHex, 11, context)
                }
            }.apply {
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            }
            addView(styleBtn)
        })
    }

    private fun buildHeaderCard(
        context: Context,
        snap: DnevnikSnapshot,
        formScore: Int,
        onEditAvatarClick: () -> Unit,
        onSyncPeriodClick: (String) -> Unit
    ): View = ProfileStyleUi.buildStyledHeaderCard(
        context = context,
        style = ProfileStyleStore.get(context),
        radiusDp = 18,
        bottomMarginDp = 12
    ) { col, preset, handle ->
        val theme = theme(context)
        val myIsDev = FriendsRepository.isMyDev(context)
        val sub = listOf(snap.profile.groupName, snap.profile.schoolName).filter { it.isNotBlank() }.joinToString(" • ")

        lateinit var nameSlot: LinearLayout
        lateinit var photoChip: TextView
        lateinit var styleChip: TextView
        val periodChipViews = mutableListOf<Pair<DnevnikPeriod, TextView>>()

        fun refreshHeaderInPlace() {
            val newStyle = ProfileStyleStore.get(context)
            val newPreset = ProfileStyleCatalog.bg(newStyle.bgId)
            val showDev = FriendsRepository.isMyDevBadgeVisible(context)
            val isTester = FriendsRepository.getCachedFriends(context)?.myProfile?.isTester == true
            val formBadge = ProfileStyleCatalog.resolveActiveFormBadge(newStyle.formBadgeId, formScore)

            handle.updateStyle(newStyle)

            nameSlot.removeAllViews()
            nameSlot.addView(
                ProfileStyleUi.buildNameWithBadges(
                    context = context,
                    name = snap.profile.studentName.ifBlank { "Ученик" },
                    sizeSp = 18f,
                    colorHex = "#F8FAFC",
                    isDev = showDev,
                    isTester = isTester,
                    formBadge = formBadge,
                    compact = false,
                    maxLinesCount = 2,
                    onDevClick = if (myIsDev && showDev) ({
                        DevAdminDialog.show(context) { refreshHeaderInPlace() }
                    }) else null
                )
            )

            photoChip.setTextColor(Color.parseColor(newPreset.accentHex))
            photoChip.background = roundedBg(newPreset.chipBgHex, newPreset.borderHex, 8, context)
            styleChip.background = roundedBg(newPreset.chipBgHex, newPreset.borderHex, 8, context)

            periodChipViews.forEach { (p, chip) ->
                val selected = p.id == snap.selectedPeriodId
                val cached = DnevnikRepository.isPeriodCached(context, p.id)
                val chipFill = when {
                    selected -> newPreset.chipBgHex
                    cached -> "#330B1220"
                    else -> "#220B1220"
                }
                val chipStroke = when {
                    selected -> newPreset.accentHex
                    cached -> newPreset.borderHex
                    else -> "#33FFFFFF"
                }
                chip.background = roundedBg(chipFill, chipStroke, 10, context)
            }
        }

        val topRow = horizontalRow(context).apply {
            val avatar = ProfileAvatarView(context, sizeDp = 64, showEditBadge = true).apply {
                setAvatar(ProfileAvatarHelper.loadBitmap(context), ProfileAvatarHelper.extractInitials(snap.profile.studentName))
                setActive(true)
                layoutParams = LinearLayout.LayoutParams(dp(context, 64), dp(context, 64)).apply { marginEnd = dp(context, 14) }
                attachPressBounce(this, 0.94f)
                setOnClickListener { hapticTap(it); onEditAvatarClick() }
            }
            addView(avatar)
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                nameSlot = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
                addView(nameSlot)
                if (sub.isNotBlank()) addView(tv(context, sub, 12f, "#CBD5E1", top = 3))
                val actionsScroll = HorizontalScrollView(context).apply {
                    isHorizontalScrollBarEnabled = false
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = dp(context, 7) }
                }
                actionsScroll.addView(horizontalRow(context).apply {
                    photoChip = tv(context, "Фото", 11.5f, preset.accentHex, bold = true).apply {
                        background = roundedBg(preset.chipBgHex, preset.borderHex, 8, context)
                        setPadding(dp(context, 9), dp(context, 4), dp(context, 9), dp(context, 4))
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply { marginEnd = dp(context, 6) }
                        attachPressBounce(this, 0.95f)
                        setOnClickListener { hapticTap(it); onEditAvatarClick() }
                    }
                    addView(photoChip)
                    styleChip = tv(context, "🎨 Оформление", 11.5f, "#F8FAFC", bold = true).apply {
                        background = roundedBg(preset.chipBgHex, preset.borderHex, 8, context)
                        setPadding(dp(context, 9), dp(context, 4), dp(context, 9), dp(context, 4))
                        attachPressBounce(this, 0.95f)
                        setOnClickListener {
                            hapticTap(it)
                            ProfileStyleEditorDialog.show(
                                context = context,
                                previewName = snap.profile.studentName,
                                previewSub = sub,
                                currentFormScore = formScore
                            ) {
                                refreshHeaderInPlace()
                            }
                        }
                    }
                    addView(styleChip)
                })
                addView(actionsScroll)
            })
        }
        col.addView(topRow)
        handle.attachTopRow(topRow)

        val periods = snap.profile.periods
        if (periods.isNotEmpty()) {
            col.addView(tv(context, "Учебный период (четверти / триместры / семестры):", 11f, "#CBD5E1", top = 12, bottom = 6))
            val periodsScroll = HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false }
            val row = horizontalRow(context)
            periods.forEachIndexed { idx, p ->
                val selected = p.id == snap.selectedPeriodId
                val cached = DnevnikRepository.isPeriodCached(context, p.id)
                val prefix = when {
                    selected -> ""
                    cached -> "✓ "
                    else -> "↓ "
                }
                val label = "$prefix${p.name}"
                val chipText = when {
                    selected -> "#FFFFFF"
                    cached -> "#E2E8F0"
                    else -> "#94A3B8"
                }
                val chip = tv(context, label, 12f, chipText, bold = selected).apply {
                    setPadding(dp(context, 11), dp(context, 7), dp(context, 11), dp(context, 7))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { if (idx < periods.lastIndex) marginEnd = dp(context, 6) }
                    attachPressBounce(this, 0.95f)
                    setOnClickListener {
                        hapticTap(it)
                        onSyncPeriodClick(if (selected) "refresh:${p.id}" else p.id)
                    }
                }
                periodChipViews.add(p to chip)
                row.addView(chip)
            }
            periodsScroll.addView(row)
            col.addView(periodsScroll)

            val defaultPeriod = periods.firstOrNull { it.isDefault } ?: periods.lastOrNull()
            val activePeriod = periods.firstOrNull { it.id == snap.selectedPeriodId }
            if (defaultPeriod != null && activePeriod != null && activePeriod.id != defaultPeriod.id) {
                col.addView(horizontalRow(context).apply {
                    background = roundedBg(theme.warnBg, theme.warnBorder, 11, context)
                    setPadding(dp(context, 10), dp(context, 7), dp(context, 10), dp(context, 7))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = dp(context, 8) }

                    addView(tv(context, "Архив: ${activePeriod.name}", 11.5f, theme.warnText, bold = true).apply {
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    })
                    addView(tv(context, "К текущему", 11.5f, theme.primaryBtnText, bold = true).apply {
                        background = roundedBg(theme.primaryBtnFill, theme.primaryBtnStroke, 8, context)
                        setPadding(dp(context, 9), dp(context, 5), dp(context, 9), dp(context, 5))
                        attachPressBounce(this, 0.94f)
                        setOnClickListener {
                            hapticTap(it)
                            onSyncPeriodClick(defaultPeriod.id)
                        }
                    })
                })
            }
        }

        refreshHeaderInPlace()
    }

    // =========================================================================
    // СЛАЙДЕР «ИНДЕКС ЛИЧНОЙ ФОРМЫ» (ОБЩАЯ ФОРМА <-> ЗА 14 ДНЕЙ)
    // =========================================================================

    private class SwipeFormPager(context: Context) : FrameLayout(context) {
        var onSwipeLeft: (() -> Unit)? = null
        var onSwipeRight: (() -> Unit)? = null
        var getActiveChild: (() -> View?)? = null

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
                    if (!dragging && abs(dx) > touchSlop && abs(dx) > abs(dy) * 1.25f) {
                        dragging = true
                        parent?.requestDisallowInterceptTouchEvent(true)
                        return true
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> dragging = false
            }
            return super.onInterceptTouchEvent(ev)
        }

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
                    if (!dragging && abs(dx) > touchSlop && abs(dx) > abs(dy) * 1.2f) {
                        dragging = true
                        parent?.requestDisallowInterceptTouchEvent(true)
                    }
                    if (dragging) {
                        val active = getActiveChild?.invoke()
                        active?.translationX = (dx * 0.35f).coerceIn(-dp(context, 64).toFloat(), dp(context, 64).toFloat())
                    }
                }
                MotionEvent.ACTION_UP -> {
                    val dx = event.x - startX
                    parent?.requestDisallowInterceptTouchEvent(false)
                    val active = getActiveChild?.invoke()
                    val threshold = dp(context, 38)
                    if (dragging && abs(dx) > threshold) {
                        dragging = false
                        if (dx < 0) onSwipeLeft?.invoke() else onSwipeRight?.invoke()
                    } else {
                        dragging = false
                        active?.animate()?.translationX(0f)?.setDuration(140)?.start()
                    }
                    return true
                }
                MotionEvent.ACTION_CANCEL -> {
                    dragging = false
                    parent?.requestDisallowInterceptTouchEvent(false)
                    getActiveChild?.invoke()?.animate()?.translationX(0f)?.setDuration(140)?.start()
                    return true
                }
            }
            return super.onTouchEvent(event)
        }
    }

    private fun allocateRoundedScores(factors: List<FormFactorSlice>, targetTotal: Int): List<Int> {
        if (factors.isEmpty()) return emptyList()
        val ints = factors.map { it.earned.roundToInt().coerceIn(0, it.max) }.toMutableList()
        var diff = targetTotal - ints.sum()
        if (diff > 0) {
            val order = factors.indices.sortedByDescending { factors[it].earned - ints[it] }
            var guard = 0
            while (diff > 0 && guard < 100) {
                var changed = false
                for (i in order) {
                    if (diff == 0) break
                    if (ints[i] < factors[i].max) { ints[i]++; diff--; changed = true }
                }
                if (!changed) break
                guard++
            }
        } else if (diff < 0) {
            val order = factors.indices.sortedBy { factors[it].earned - ints[it] }
            var guard = 0
            while (diff < 0 && guard < 100) {
                var changed = false
                for (i in order) {
                    if (diff == 0) break
                    if (ints[i] > 0) { ints[i]--; diff++; changed = true }
                }
                if (!changed) break
                guard++
            }
        }
        return ints
    }
    private fun buildFormIndexSliderCard(context: Context, report: PersonalStatsReport): LinearLayout {
        val theme = theme(context)
        val cardBox = card(context, theme.bgCard, theme.border, 18, bottom = 14).apply {
            setPadding(dp(context, 16), dp(context, 15), dp(context, 16), dp(context, 14))
        }

        // Спокойный заголовок + аккуратная кнопка справки
        cardBox.addView(horizontalRow(context).apply {
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                addView(tv(context, "Индекс личной формы", 16f, theme.textPrimary, bold = true))
                addView(tv(context, "Свайп или нажатие на шкалу", 11f, theme.textMuted, top = 2))
            })
            val helpBtn = tv(context, "Разбор", 11f, theme.textSecondary, bold = true).apply {
                background = roundedBg(theme.bgSurface, theme.border, 9, context)
                setPadding(dp(context, 10), dp(context, 5), dp(context, 10), dp(context, 5))
                attachPressBounce(this, 0.95f)
                setOnClickListener { hapticTap(it); openFormExplanationDialog(context, report) }
            }
            addView(helpBtn)
        })

        // Мягкий переключатель без лишних рамок
        val switcherTrack = horizontalRow(context).apply {
            background = roundedBg(theme.bgSurfaceDeep, theme.bgSurfaceDeep, 12, context)
            setPadding(dp(context, 4), dp(context, 4), dp(context, 4), dp(context, 4))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(context, 12)
                bottomMargin = dp(context, 14)
            }
        }
        val tabGeneral = TextView(context).apply {
            text = "Общая форма"
            textSize = 12f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER
            setPadding(dp(context, 8), dp(context, 7), dp(context, 8), dp(context, 7))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(context, 4)
            }
        }
        val tabRecent14 = TextView(context).apply {
            text = "За последние 14 дн."
            textSize = 12f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER
            setPadding(dp(context, 8), dp(context, 7), dp(context, 8), dp(context, 7))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        switcherTrack.addView(tabGeneral)
        switcherTrack.addView(tabRecent14)
        cardBox.addView(switcherTrack)

        data class FormPageViews(
            val root: LinearLayout,
            val scoreTv: TextView,
            val breakdownBar: FormBreakdownBarView,
            val factors: List<FormFactorSlice>,
            val tileFills: List<View>,
            val targetScore: Int,
            val gridCards: List<LinearLayout>
        )

        fun dotView(colorHex: String, sizeDp: Int = 6, endMarginDp: Int = 5): View = View(context).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor(colorHex))
            }
            layoutParams = LinearLayout.LayoutParams(dp(context, sizeDp), dp(context, sizeDp)).apply {
                marginEnd = dp(context, endMarginDp)
            }
        }

        fun buildFormPage(
            score: Int,
            statusLabel: String,
            adviceText: String,
            factors: List<FormFactorSlice>,
            t1Title: String, t1Value: String, t1Sub: String, t1Accent: String,
            t2Title: String, t2Value: String, t2Sub: String, t2Accent: String,
            t3Title: String, t3Value: String, t3Sub: String, t3Accent: String,
            t4Title: String, t4Value: String, t4Sub: String, t4Accent: String
        ): FormPageViews {
            val earnedInts = allocateRoundedScores(factors, score)
            val missingInts = factors.indices.map { (factors[it].max - earnedInts[it]).coerceAtLeast(0) }
            val totalMissing = (100 - score).coerceAtLeast(0)
            val topLossIdx = factors.indices.maxByOrNull { missingInts[it] }?.takeIf { missingInts[it] > 0 }

            val pageRoot = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT
                )
            }

            val (badgeHex, badgeBgHex) = when {
                score >= 86 -> theme.successText to theme.successBg
                score >= 72 -> theme.accentText to theme.accentSoftBg
                score >= 56 -> theme.warnText to theme.warnBg
                else -> theme.dangerText to theme.dangerBg
            }

            // Главная цифра — спокойным основным цветом, статус — мягкой плашкой без жёсткой обводки
            val scoreTv = TextView(context).apply {
                text = score.toString()
                textSize = 34f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor(theme.textPrimary))
            }

            pageRoot.addView(horizontalRow(context).apply {
                addView(scoreTv)
                addView(tv(context, " / 100", 14f, theme.textMuted))
                addView(View(context).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
                addView(tv(context, statusLabel, 11.5f, badgeHex, bold = true).apply {
                    maxLines = 1
                    background = roundedBg(badgeBgHex, badgeBgHex, 10, context)
                    setPadding(dp(context, 10), dp(context, 5), dp(context, 10), dp(context, 5))
                })
            })

// Одна лаконичная строка над шкалой: заголовок шкалы и остаток до 100
            pageRoot.addView(horizontalRow(context).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(context, 12) }
                addView(tv(context, "Вклад факторов", 11f, theme.textMuted).apply {
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                })
                val missingLabel = if (totalMissing > 0) "До 100: −$totalMissing" else "Максимум"
                val missingColor = if (totalMissing > 0) theme.textMuted else theme.successText
                addView(tv(context, missingLabel, 11f, missingColor, bold = totalMissing == 0).apply {
                    maxLines = 1
                })
            })

            // Сегментированный прогресс-бар вклада и остатка (нажатие открывает разбор)
            val breakdownBar = FormBreakdownBarView(context).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(context, 10)
                ).apply { topMargin = dp(context, 7) }
                setFactors(factors, animate = false)
                setOnClickListener { hapticTap(it); openFormExplanationDialog(context, report) }
            }
            pageRoot.addView(breakdownBar)

            // Спокойная строка-легенда дефицитов без тяжёлых рамок и чипов
            val missingOrder = factors.indices.filter { missingInts[it] > 0 }.sortedByDescending { missingInts[it] }
            if (missingOrder.isNotEmpty()) {
                val deficitScroll = HorizontalScrollView(context).apply {
                    isHorizontalScrollBarEnabled = false
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = dp(context, 8) }
                    setOnClickListener { hapticTap(it); openFormExplanationDialog(context, report) }
                }
                val deficitRow = horizontalRow(context).apply {
                    setOnClickListener { hapticTap(it); openFormExplanationDialog(context, report) }
                }
                missingOrder.forEachIndexed { pos, fIdx ->
                    val f = factors[fIdx]
                    val miss = missingInts[fIdx]
                    val isBiggest = (fIdx == topLossIdx)
                    val item = horizontalRow(context).apply {
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply { if (pos < missingOrder.lastIndex) marginEnd = dp(context, 12) }
                        addView(dotView(f.colorHex, sizeDp = 5, endMarginDp = 5))
                        addView(tv(context, "${f.shortLabel} −$miss", 10.5f, if (isBiggest) theme.textPrimary else theme.textMuted, bold = isBiggest).apply {
                            maxLines = 1
                        })
                        setOnClickListener { hapticTap(it); openFormExplanationDialog(context, report) }
                    }
                    deficitRow.addView(item)
                }
                deficitScroll.addView(deficitRow)
                pageRoot.addView(deficitScroll)
            } else {
                pageRoot.addView(tv(context, "Все факторы заполнены на максимум", 11f, theme.successText, top = 8))
            }

            // Короткая подсказка с воздухом
            val dynamicAdvice = if (topLossIdx != null && missingInts[topLossIdx] >= 5) {
                val f = factors[topLossIdx]
                "$adviceText Резерв (+${missingInts[topLossIdx]}): ${f.improveHint}."
            } else adviceText
            pageRoot.addView(tv(context, dynamicAdvice, 11.5f, theme.textSecondary, top = 10).apply {
                setLineSpacing(0f, 1.18f)
            })

            val tileFills = mutableListOf<View>()

            fun miniMetricTile(
                title: String,
                value: String,
                sub: String,
                accentHex: String,
                endMarginDp: Int,
                factorIdx: Int?
            ): LinearLayout {
                val factor = factorIdx?.let { factors.getOrNull(it) }
                val earnedInt = factorIdx?.let { earnedInts.getOrNull(it) }
                val showShiftTone = (factorIdx == 1 && accentHex != theme.infoText && accentHex != theme.textMuted)
                val valueHex = if (showShiftTone) accentHex else theme.textPrimary

                return LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    background = roundedBg(theme.bgSurface, theme.border, 12, context)
                    setPadding(dp(context, 12), dp(context, 10), dp(context, 12), dp(context, 10))
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                        marginEnd = dp(context, endMarginDp)
                    }

// Верхняя строка: баллы слева (ровно по краю карточки) + пробел + название
                    addView(horizontalRow(context).apply {
                        if (factor != null && earnedInt != null) {
                            addView(tv(context, "$earnedInt/${factor.max}", 11f, theme.textSecondary, bold = true).apply {
                                maxLines = 1
                                layoutParams = LinearLayout.LayoutParams(
                                    ViewGroup.LayoutParams.WRAP_CONTENT,
                                    ViewGroup.LayoutParams.WRAP_CONTENT
                                ).apply { marginEnd = dp(context, 6) }
                            })
                        }
                        addView(tv(context, title, 11f, theme.textMuted).apply {
                            maxLines = 1
                            ellipsize = TextUtils.TruncateAt.END
                            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                        })
                    })


                    // Тонкая мини-шкала вклада в цвете фактора
                    addView(tv(context, value, 18f, valueHex, bold = true, top = 4))
                    addView(tv(context, sub, 10.5f, theme.textMuted, top = 2).apply {
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                    })

                    if (factor != null && earnedInt != null) {
                        val pct = ((earnedInt * 100f) / factor.max.coerceAtLeast(1)).roundToInt().coerceIn(0, 100)
                        val miniTrack = horizontalRow(context).apply {
                            background = roundedBg(theme.bgSurfaceDeep, theme.bgSurfaceDeep, 100, context)
                            layoutParams = LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.MATCH_PARENT,
                                dp(context, 3)
                            ).apply { topMargin = dp(context, 8) }
                        }
                        val fillW = pct.coerceAtLeast(if (pct > 0) 4 else 0).toFloat()
                        val miniFill = View(context).apply {
                            background = roundedBg(factor.colorHex, factor.colorHex, 100, context)
                            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, fillW)
                            pivotX = 0f
                        }
                        miniTrack.addView(miniFill)
                        miniTrack.addView(View(context).apply {
                            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, (100f - fillW).coerceAtLeast(0f))
                        })
                        addView(miniTrack)
                        tileFills.add(miniFill)
                    }
                }
            }

            val c1 = miniMetricTile(t1Title, t1Value, t1Sub, t1Accent, 8, if (factors.size > 0) 0 else null)
            val c2 = miniMetricTile(t2Title, t2Value, t2Sub, t2Accent, 0, if (factors.size > 1) 1 else null)
            val c3 = miniMetricTile(t3Title, t3Value, t3Sub, t3Accent, 8, if (factors.size > 2) 2 else null)
            val c4 = miniMetricTile(t4Title, t4Value, t4Sub, t4Accent, 0, if (factors.size > 3) 3 else null)

            pageRoot.addView(horizontalRow(context).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(context, 12) }
                addView(c1)
                addView(c2)
            })
            pageRoot.addView(horizontalRow(context).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(context, 8) }
                addView(c3)
                addView(c4)
            })

            return FormPageViews(pageRoot, scoreTv, breakdownBar, factors, tileFills, score, listOf(c1, c2, c3, c4))
        }

        // Страница 0: Общая форма за период
        val avgOverallText = report.overallAvg?.let { String.format("%.2f", it) } ?: "—"
        val d14Str = report.delta14d?.let { String.format("%+.2f", it) } ?: "—"
        val d14Color = when {
            report.delta14d == null -> theme.textMuted
            report.delta14d >= 0.05 -> theme.successText
            report.delta14d <= -0.05 -> theme.dangerText
            else -> theme.infoText
        }
        val qualColor = if (report.qualityPercent >= 75) theme.successText else theme.warnText

        val page0 = buildFormPage(
            score = report.formScore,
            statusLabel = report.formLabel,
            adviceText = report.formAdvice,
            factors = report.generalFactors,
            t1Title = "Средний", t1Value = avgOverallText, t1Sub = "высота балла (${report.totalMarks} оц.)", t1Accent = theme.infoText,
            t2Title = "Динамика", t2Value = report.avg14d?.let { String.format("%.2f", it) } ?: "—", t2Sub = "сдвиг: $d14Str", t2Accent = d14Color,
            t3Title = "Домашка", t3Value = "${report.hwCompletionPct}%", t3Sub = "сделано ${report.hwDoneCount}/${report.hwTotalCount}", t3Accent = theme.successText,
            t4Title = "Доля 4 и 5", t4Value = "${report.qualityPercent}%", t4Sub = "«5»: ${report.fives} • «4»: ${report.fours}", t4Accent = qualColor
        )

        // Страница 1: За последние 14 дней
        val r14AvgText = report.avg14d?.let { String.format("%.2f", it) } ?: "—"
        val r14Sub1 = if (report.prev14d != null) "${report.recent14MarkCount} оц. • было ${String.format("%.2f", report.prev14d)}"
        else "${report.recent14MarkCount} оц. за 14 дн."
        val r14ShiftText = when {
            report.delta14d != null -> String.format("%+.2f", report.delta14d)
            report.recent14MarkCount > 0 -> "старт"
            else -> "—"
        }
        val r14ShiftSub = if (report.prev14MarkCount > 0) "было ${report.prev14MarkCount} → стало ${report.recent14MarkCount} оц."
        else "нет прошлых 14 дн."
        val r14QualVal = if (report.recent14MarkCount > 0) "${report.recent14QualityPct}%" else "—"
        val r14QualSub = if (report.recent14MarkCount > 0) "«5»: ${report.recent14Fives} • «4»: ${report.recent14Fours} • ≤3: ${report.recent14Lower}"
        else "взят процент за период (${report.qualityPercent}%)"
        val r14HwSub = if (report.hw14dTotal > 0) "сделано ${report.hw14dDone} из ${report.hw14dTotal}" else "ДЗ за 14 дн. не было"
        val r14QualColor = if ((if (report.recent14MarkCount > 0) report.recent14QualityPct else report.qualityPercent) >= 75) theme.successText else theme.warnText

        val page1 = buildFormPage(
            score = report.recent14FormScore,
            statusLabel = report.recent14FormLabel,
            adviceText = report.recent14FormAdvice,
            factors = report.recent14Factors,
            t1Title = "Средний", t1Value = r14AvgText, t1Sub = r14Sub1, t1Accent = theme.infoText,
            t2Title = "Динамика", t2Value = r14ShiftText, t2Sub = r14ShiftSub, t2Accent = d14Color,
            t3Title = "Домашка", t3Value = "${report.hw14dPct}%", t3Sub = r14HwSub, t3Accent = theme.successText,
            t4Title = "Доля 4 и 5", t4Value = r14QualVal, t4Sub = r14QualSub, t4Accent = r14QualColor
        )

        equalizeCardHeights(page0.gridCards + page1.gridCards)

        // Точки-индикаторы под слайдером
        val dotRow = horizontalRow(context).apply {
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(context, 12) }
        }
        val dot0 = View(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(context, 18), dp(context, 4)).apply { marginEnd = dp(context, 6) }
        }
        val dot1 = View(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(context, 6), dp(context, 4))
        }
        dotRow.addView(dot0)
        dotRow.addView(dot1)

        var currentPage = savedFormPage.coerceIn(0, 1)

        fun playPageMetricsAnim(page: FormPageViews) {
            page.breakdownBar.setFactors(page.factors, animate = true)
            page.tileFills.forEachIndexed { i, bar ->
                bar.animate().cancel()
                bar.scaleX = 0f
                bar.animate().scaleX(1f)
                    .setStartDelay(i * 45L)
                    .setDuration(420L)
                    .setInterpolator(DecelerateInterpolator(1.6f))
                    .start()
            }

            ValueAnimator.ofInt(0, page.targetScore).apply {
                duration = 520L
                interpolator = DecelerateInterpolator(1.5f)
                addUpdateListener { page.scoreTv.text = (it.animatedValue as Int).toString() }
                start()
            }
        }

        fun updateTabsAndDots() {
            val isGen = currentPage == 0
            tabGeneral.background = if (isGen) roundedBg(theme.accentSoftBg, theme.accentSoftBg, 9, context) else null
            tabGeneral.setTextColor(Color.parseColor(if (isGen) theme.accentText else theme.textMuted))
            tabGeneral.setTypeface(null, if (isGen) Typeface.BOLD else Typeface.NORMAL)

            tabRecent14.background = if (!isGen) roundedBg(theme.accentSoftBg, theme.accentSoftBg, 9, context) else null
            tabRecent14.setTextColor(Color.parseColor(if (!isGen) theme.accentText else theme.textMuted))
            tabRecent14.setTypeface(null, if (!isGen) Typeface.BOLD else Typeface.NORMAL)

            dot0.background = roundedBg(if (isGen) theme.accent else theme.borderStrong, if (isGen) theme.accent else theme.borderStrong, 10, context)
            dot1.background = roundedBg(if (!isGen) theme.accent else theme.borderStrong, if (!isGen) theme.accent else theme.borderStrong, 10, context)
            dot0.layoutParams = LinearLayout.LayoutParams(dp(context, if (isGen) 18 else 6), dp(context, 4)).apply {
                marginEnd = dp(context, 6)
            }
            dot1.layoutParams = LinearLayout.LayoutParams(dp(context, if (!isGen) 18 else 6), dp(context, 4))
        }

        fun switchPage(target: Int, fromSwipe: Boolean) {
            if (target == currentPage) {
                (if (currentPage == 0) page0.root else page1.root)
                    .animate().translationX(0f).setDuration(140).start()
                return
            }
            val outgoing = if (currentPage == 0) page0.root else page1.root
            val incoming = if (target == 0) page0 else page1
            val dir = if (target > currentPage) 1f else -1f
            val slideDist = dp(context, 56).toFloat()

            currentPage = target
            savedFormPage = target
            updateTabsAndDots()
            hapticTap(switcherTrack, strong = fromSwipe)

            outgoing.animate().cancel()
            incoming.root.animate().cancel()

            outgoing.animate()
                .translationX(-dir * slideDist)
                .alpha(0f)
                .setDuration(180L)
                .withEndAction {
                    outgoing.visibility = View.INVISIBLE
                    outgoing.translationX = 0f
                    outgoing.alpha = 1f
                }
                .start()

            incoming.root.visibility = View.VISIBLE
            incoming.root.translationX = dir * slideDist
            incoming.root.alpha = 0f
            incoming.root.animate()
                .translationX(0f)
                .alpha(1f)
                .setDuration(220L)
                .setInterpolator(DecelerateInterpolator(1.5f))
                .start()

            playPageMetricsAnim(incoming)
        }

        val pager = SwipeFormPager(context).apply {
            clipChildren = true
            clipToPadding = true
            addView(page0.root)
            addView(page1.root)
            getActiveChild = { if (currentPage == 0) page0.root else page1.root }
            onSwipeLeft = {
                if (currentPage == 0) switchPage(1, fromSwipe = true)
                else page1.root.animate().translationX(0f).setDuration(140).start()
            }
            onSwipeRight = {
                if (currentPage == 1) switchPage(0, fromSwipe = true)
                else page0.root.animate().translationX(0f).setDuration(140).start()
            }
        }

        if (currentPage == 0) {
            page0.root.visibility = View.VISIBLE
            page1.root.visibility = View.INVISIBLE
            playPageMetricsAnim(page0)
        } else {
            page0.root.visibility = View.INVISIBLE
            page1.root.visibility = View.VISIBLE
            playPageMetricsAnim(page1)
        }
        updateTabsAndDots()

        tabGeneral.setOnClickListener { switchPage(0, fromSwipe = false) }
        tabRecent14.setOnClickListener { switchPage(1, fromSwipe = false) }

        cardBox.addView(pager)
        cardBox.addView(dotRow)
        return cardBox
    }

    private fun openFormExplanationDialog(context: Context, report: PersonalStatsReport) {
        fun formatBreakdown(factors: List<FormFactorSlice>, total: Int): String {
            val earnedInts = allocateRoundedScores(factors, total)
            return buildString {
                factors.forEachIndexed { idx, f ->
                    val got = earnedInts[idx]
                    val miss = (f.max - got).coerceAtLeast(0)
                    val missPart = if (miss > 0) " (не хватает $miss)" else " (макс.)"
                    append("• ${f.fullTitle}: $got / ${f.max} $missPart\n")
                }
            }
        }

        val body = buildString {
            append("Обе вкладки считаются по единой формуле (100 б.): 55 + 20 + 15 + 10.\n")
            append("Цветная часть шкалы — уже набранные баллы, полупрозрачный хвост — сколько не хватает до 100.\n\n")
            append("1) ОБЩАЯ ФОРМА (${report.formScore}/100):\n")
            append(formatBreakdown(report.generalFactors, report.formScore))
            append("\n2) ЗА ПОСЛЕДНИЕ 14 ДНЕЙ (${report.recent14FormScore}/100):\n")
            append(formatBreakdown(report.recent14Factors, report.recent14FormScore))
            append("\nВ чём разница:\n")
            append("• «Средний балл» — насколько высокий балл (5.00 выше, чем 4.00).\n")
            append("• «Доля 4 и 5» — насколько стабильно ты идёшь без троек и двоек («4» и «5» здесь равны).")
        }
        AlertDialog.Builder(context, dialogThemeId(context))
            .setTitle("Как считается индекс")
            .setMessage(body)
            .setPositiveButton("Понятно", null)
            .show()
    }

// =========================================================================
// ТЫ ПРОТИВ СЕБЯ ПРОШЛОГО
// =========================================================================
private fun buildSelfComparisonSection(
    context: Context,
    snap: DnevnikSnapshot,
    report: PersonalStatsReport,
    onSyncPeriodClick: (String) -> Unit
): LinearLayout {
    val wrap = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            .apply { bottomMargin = dp(context, 14) }
    }
    val theme = theme(context)
    wrap.addView(tv(context, "Сравнение периодов", 16f, theme.textPrimary, bold = true))
    wrap.addView(tv(context, "Как текущий период смотрится на фоне прошлого", 11.5f, theme.textMuted, top = 2, bottom = 8))

    val activeIdx = snap.profile.periods.indexOfFirst { it.id == report.activePeriod?.id }
    val prevPeriod = if (activeIdx > 0) snap.profile.periods[activeIdx - 1] else null
    val curName = report.activePeriod?.shortName?.ifBlank { report.activePeriod.name } ?: "Период"

    val mainCard = card(context, theme.bgCard, theme.border, 16, bottom = 0).apply {
        setPadding(dp(context, 14), dp(context, 13), dp(context, 14), dp(context, 13))
    }

    // Две спокойные колонки без дублирования индекса формы
    val leftCol = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        addView(tv(context, "Сейчас ($curName)", 11f, theme.textMuted))
        addView(tv(context, report.overallAvg?.let { String.format("%.2f", it) } ?: "—", 24f, theme.textPrimary, bold = true, top = 2))
        addView(tv(context, "${report.totalMarks} оц. • «4 и 5»: ${report.qualityPercent}%", 10.5f, theme.textSecondary, top = 2))
    }

    val divider = View(context).apply {
        setBackgroundColor(Color.parseColor(theme.border))
        layoutParams = LinearLayout.LayoutParams(dp(context, 1), dp(context, 50)).apply {
            marginStart = dp(context, 12)
            marginEnd = dp(context, 12)
        }
    }

    val rightCol = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    }
    val prevSum = report.previousPeriodSummary
    if (prevSum != null) {
        val diff = if (report.overallAvg != null) report.overallAvg - prevSum.overallAvg else null
        val diffHex = when {
            diff == null -> theme.textMuted
            diff >= 0.01 -> theme.successText
            diff <= -0.01 -> theme.dangerText
            else -> theme.textSecondary
        }
        val diffBg = when {
            diff == null -> theme.bgSurface
            diff >= 0.01 -> theme.successBg
            diff <= -0.01 -> theme.dangerBg
            else -> theme.bgSurface
        }
        val prevLabel = prevSum.shortName.ifBlank { prevPeriod?.name ?: "Прошлый" }
        rightCol.addView(tv(context, "Прошлый ($prevLabel)", 11f, theme.textMuted))
        rightCol.addView(horizontalRow(context).apply {
            addView(tv(context, String.format("%.2f", prevSum.overallAvg), 24f, theme.textSecondary, bold = true, top = 2))
            if (diff != null) {
                addView(tv(context, String.format("%+.2f", diff), 11f, diffHex, bold = true).apply {
                    background = roundedBg(diffBg, diffBg, 8, context)
                    setPadding(dp(context, 7), dp(context, 3), dp(context, 7), dp(context, 3))
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        marginStart = dp(context, 8)
                    }
                })
            }
        })
        rightCol.addView(tv(context, "${prevSum.markCount} оц. в прошлом периоде", 10.5f, theme.textMuted, top = 2))
    } else {
        rightCol.addView(tv(context, "Прошлый период", 11f, theme.textMuted))
        rightCol.addView(tv(context, if (prevPeriod != null) "Не загружен" else "Нет архива", 15f, theme.textSecondary, bold = true, top = 6))
        if (prevPeriod != null) {
            val pTitle = prevPeriod.shortName.ifBlank { prevPeriod.name }
            rightCol.addView(tv(context, "Загрузить «$pTitle»", 11f, theme.accentText, bold = true, top = 5).apply {
                attachPressBounce(this, 0.95f)
                setOnClickListener { hapticTap(it); onSyncPeriodClick(prevPeriod.id) }
            })
        } else {
            rightCol.addView(tv(context, "Появится со следующего периода", 10.5f, theme.textMuted, top = 4))
        }
    }

    mainCard.addView(horizontalRow(context).apply {
        addView(leftCol)
        addView(divider)
        addView(rightCol)
    })

    // Компактная строка сравнения 14 дней (без повторных больших плиток)
    if (report.avg14d != null || report.prev14d != null) {
        val d14Hex = when {
            report.delta14d == null -> theme.textMuted
            report.delta14d >= 0.05 -> theme.successText
            report.delta14d <= -0.05 -> theme.dangerText
            else -> theme.textSecondary
        }
        val prev14Str = report.prev14d?.let { String.format("%.2f", it) } ?: "—"
        val cur14Str = report.avg14d?.let { String.format("%.2f", it) } ?: "—"
        val deltaPart = report.delta14d?.let { String.format("%+.2f", it) } ?: "мало данных"

        mainCard.addView(View(context).apply {
            setBackgroundColor(Color.parseColor(theme.border))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(context, 1)).apply {
                topMargin = dp(context, 11)
                bottomMargin = dp(context, 9)
            }
        })
        mainCard.addView(horizontalRow(context).apply {
            addView(tv(context, "Прошлые 14 дн.: $prev14Str  →  последние: $cur14Str", 11.5f, theme.textSecondary).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            addView(tv(context, deltaPart, 11.5f, d14Hex, bold = true).apply { maxLines = 1 })
        })
    }

    wrap.addView(mainCard)

    val allSaved = loadSavedSummaries(context)
    val orderedPeriods = snap.profile.periods.mapNotNull { p ->
        allSaved[p.id]?.let { p to it }
    }
    if (orderedPeriods.size >= 2) {
        wrap.addView(tv(context, "Загруженные периоды (нажми для переключения):", 11f, theme.textMuted, top = 10, bottom = 6))
        val stripScroll = HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false }
        val stripRow = horizontalRow(context)
        orderedPeriods.forEachIndexed { idx, (p, sum) ->
            val isCur = p.id == snap.selectedPeriodId
            val tile = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                background = roundedBg(
                    if (isCur) theme.accentSoftBg else theme.bgCard,
                    if (isCur) theme.accent else theme.border,
                    12, context
                )
                setPadding(dp(context, 11), dp(context, 8), dp(context, 11), dp(context, 8))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { if (idx < orderedPeriods.lastIndex) marginEnd = dp(context, 8) }
                addView(tv(context, p.shortName.ifBlank { p.name }, 11f, if (isCur) theme.accentText else theme.textMuted, bold = isCur))
                addView(tv(context, String.format("%.2f", sum.overallAvg), 16f, if (isCur) theme.accentText else theme.textPrimary, bold = true, top = 2))
                addView(tv(context, "${sum.markCount} оц.", 10.5f, theme.textMuted, top = 1))
                attachPressBounce(this, 0.95f)
                setOnClickListener {
                    hapticTap(it)
                    onSyncPeriodClick(p.id)
                }
            }
            stripRow.addView(tile)
        }
        stripScroll.addView(stripRow)
        wrap.addView(stripScroll)
    }
    return wrap
}

    // =========================================================================
    // ЛИЧНЫЕ ЦЕЛИ ПО ПРЕДМЕТАМ
    // =========================================================================

    private fun buildSubjectGoalsSection(
        context: Context,
        snap: DnevnikSnapshot,
        report: PersonalStatsReport,
        onOpenSubjectCalculator: (DnevnikSubjectGrades) -> Unit,
        onGoalsChanged: () -> Unit
    ): LinearLayout {
        val wrap = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(context, 14) }
        }

        val savedGoals = loadAllSubjectGoals(context)
        val goalsWithSubject = report.subjectAverages.mapNotNull { pt ->
            val g = savedGoals[SubjectMatcher.canonicalKey(pt.subjectName)] ?: return@mapNotNull null
            pt to g
        }

        val theme = theme(context)
        wrap.addView(horizontalRow(context).apply {
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                addView(tv(context, "Мои цели по предметам", 16f, theme.textPrimary, bold = true))
                addView(tv(context, "Выбери предмет и задай нужный балл", 11.5f, theme.textMuted, top = 2))
            })
            val addGoalBtn = tv(context, "+ Цель", 12f, theme.accentText, bold = true).apply {
                background = roundedBg(theme.accentSoftBg, theme.accent, 10, context)
                setPadding(dp(context, 11), dp(context, 6), dp(context, 11), dp(context, 6))
                attachPressBounce(this, 0.95f)
                setOnClickListener {
                    hapticTap(it)
                    openPickSubjectForGoalDialog(context, snap, report, onGoalsChanged)
                }
            }
            addView(addGoalBtn)
        })

        if (goalsWithSubject.isEmpty()) {
            val emptyCard = card(context, theme.bgCard, theme.border, 14, top = 8, bottom = 0).apply {
                attachPressBounce(this, 0.97f)
                setOnClickListener {
                    hapticTap(it)
                    openPickSubjectForGoalDialog(context, snap, report, onGoalsChanged)
                }
                addView(tv(context, "Цели по предметам ещё не заданы", 14f, theme.textPrimary, bold = true))
                addView(tv(context, "Например: Алгебра → 4.65 или Русский язык → 4.00. Нажми «+ Цель».", 12f, theme.textMuted, top = 4))
            }
            wrap.addView(emptyCard)
            return wrap
        }

        goalsWithSubject.forEachIndexed { idx, (pt, goalVal) ->
            val reached = pt.avg + 1e-9 >= goalVal
            val colorHex = if (reached) theme.successText else theme.accentText
            val barHex = if (reached) theme.successText else theme.accent
            val goalCard = card(context, theme.bgCard, if (reached) theme.successBorder else theme.border, 14, top = 8, bottom = 0)

            goalCard.addView(horizontalRow(context).apply {
                addView(LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    addView(tv(context, pt.subjectName, 14.5f, theme.textPrimary, bold = true))
                    addView(tv(context, "Сейчас: ${String.format("%.2f", pt.avg)} • Цель: ${String.format("%.2f", goalVal)}", 11.5f, colorHex, bold = true, top = 2))
                })
                val editBtn = tv(context, "Изм.", 11.5f, theme.accentText, bold = true).apply {
                    background = roundedBg(theme.accentSoftBg, theme.accent, 8, context)
                    setPadding(dp(context, 9), dp(context, 5), dp(context, 9), dp(context, 5))
                    attachPressBounce(this, 0.94f)
                    setOnClickListener {
                        hapticTap(it)
                        openSetGoalDialog(context, pt.subjectName, pt.avg, goalVal, onGoalsChanged)
                    }
                }
                addView(editBtn)
            })

            val span = (goalVal - 2.0).coerceAtLeast(0.5)
            val pct = (((pt.avg - 2.0) / span) * 100.0).roundToInt().coerceIn(4, 100)
            val barTrack = horizontalRow(context).apply {
                background = roundedBg(theme.bgSurfaceDeep, theme.border, 100, context)
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(context, 7))
                    .apply { topMargin = dp(context, 8) }
            }
            val barFill = View(context).apply {
                background = roundedBg(barHex, barHex, 100, context)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, pct.toFloat())
                pivotX = 0f
                scaleX = 0f
                animate().scaleX(1f)
                    .setStartDelay(120L + idx * 55L)
                    .setDuration(480L)
                    .setInterpolator(DecelerateInterpolator(1.6f))
                    .start()
            }
            barTrack.addView(barFill)
            barTrack.addView(View(context).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, (100 - pct).coerceAtLeast(0).toFloat())
            })
            goalCard.addView(barTrack)

            val need5 = DnevnikRepository.marksNeededForTarget(pt.subject.marks, goalVal, 5)
            val statusLine = when {
                reached -> "Цель достигнута! Запас +${String.format("%.2f", pt.avg - goalVal)}"
                need5 != null && need5 > 0 -> "До цели: +$need5×«5» (нажми для калькулятора)"
                goalVal >= 4.99 -> "Ровно 5.00 возможно только без оценок «4» и «3»"
                else -> "Нажми, чтобы открыть калькулятор оценок"
            }
            goalCard.addView(tv(context, statusLine, 11.5f, if (reached) theme.successText else theme.textSecondary, top = 6))
            attachPressBounce(goalCard, 0.975f)
            goalCard.setOnClickListener { hapticTap(it); onOpenSubjectCalculator(pt.subject) }
            wrap.addView(goalCard)
        }
        return wrap
    }

    private fun openPickSubjectForGoalDialog(
        context: Context,
        snap: DnevnikSnapshot,
        report: PersonalStatsReport,
        onSaved: () -> Unit
    ) {
        val list = report.subjectAverages.ifEmpty {
            snap.subjects.map { SubjectAvgPoint(it.id, it.name, it.averageNumeric ?: 4.0, it.marks.size, it) }
        }
        if (list.isEmpty()) {
            Toast.makeText(context, "Пока нет предметов с оценками", Toast.LENGTH_SHORT).show()
            return
        }
        val existing = loadAllSubjectGoals(context)
        val labels = list.map { pt ->
            val curGoal = existing[SubjectMatcher.canonicalKey(pt.subjectName)]
            if (curGoal != null) "${pt.subjectName} (сейчас ${String.format("%.2f", pt.avg)} • цель ${String.format("%.2f", curGoal)})"
            else "${pt.subjectName} (сейчас ${String.format("%.2f", pt.avg)})"
        }.toTypedArray()

        AlertDialog.Builder(context, dialogThemeId(context))
            .setTitle("Выбери предмет для цели")
            .setItems(labels) { _, which ->
                val chosen = list[which]
                val curGoal = existing[SubjectMatcher.canonicalKey(chosen.subjectName)]
                openSetGoalDialog(context, chosen.subjectName, chosen.avg, curGoal, onSaved)
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    private fun openSetGoalDialog(
        context: Context,
        subjectName: String,
        currentAvg: Double,
        existingGoal: Double?,
        onSaved: () -> Unit
    ) {
        val suggested = existingGoal ?: when {
            currentAvg < 3.60 -> 3.65
            currentAvg < 4.50 -> 4.55
            currentAvg < 4.65 -> 4.65
            else -> 4.80
        }
        val theme = theme(context)
        val et = EditText(context).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            setText(String.format("%.2f", suggested).replace(',', '.'))
            setTextColor(Color.parseColor(theme.textPrimary))
            setHintTextColor(Color.parseColor(theme.textMuted))
            background = roundedBg(theme.inputBg, theme.accent, 10, context)
            setPadding(dp(context, 12), dp(context, 10), dp(context, 12), dp(context, 10))
        }
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(context, 20), dp(context, 10), dp(context, 20), dp(context, 6))
            addView(tv(context, "$subjectName (сейчас ${String.format("%.2f", currentAvg)})", 13f, theme.textSecondary, bottom = 8))
            addView(et)
            val presetsRow = horizontalRow(context).apply {
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                    .apply { topMargin = dp(context, 8) }
            }
            listOf("3.65", "4.00", "4.55", "4.65", "4.80").forEachIndexed { idx, p ->
                presetsRow.addView(tv(context, p, 11.5f, theme.accentText, bold = true).apply {
                    gravity = Gravity.CENTER
                    background = roundedBg(theme.bgSurface, theme.borderStrong, 8, context)
                    setPadding(dp(context, 4), dp(context, 7), dp(context, 4), dp(context, 7))
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                        if (idx < 4) marginEnd = dp(context, 5)
                    }
                    attachPressBounce(this, 0.94f)
                    setOnClickListener { hapticTap(it); et.setText(p); et.setSelection(p.length) }
                })
            }
            addView(presetsRow)
        }
        val builder = AlertDialog.Builder(context, dialogThemeId(context))
            .setTitle("Цель по предмету")
            .setView(box)
            .setPositiveButton("Сохранить") { _, _ ->
                val v = et.text.toString().replace(',', '.').trim().toDoubleOrNull()
                if (v == null || v !in 2.10..5.00) {
                    Toast.makeText(context, "Введи балл от 2.10 до 5.00", Toast.LENGTH_SHORT).show()
                } else {
                    saveSubjectGoal(context, subjectName, v)
                    onSaved()
                }
            }
            .setNegativeButton("Отмена", null)
        if (existingGoal != null) {
            builder.setNeutralButton("Удалить") { _, _ ->
                saveSubjectGoal(context, subjectName, null)
                onSaved()
            }
        }
        builder.show()
    }

    // =========================================================================
    // ГРАФИКИ СРЕДНИХ БАЛЛОВ И ДИНАМИКИ
    // =========================================================================

    private fun buildChartsSection(
        context: Context,
        snap: DnevnikSnapshot,
        report: PersonalStatsReport,
        initialSelectedChartSubjectId: String?,
        onOpenSubjectCalculator: (DnevnikSubjectGrades) -> Unit
    ): LinearLayout {
        val wrap = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { bottomMargin = dp(context, 14) }
        }
        val theme = theme(context)
        wrap.addView(tv(context, "График лучших средних баллов", 16f, theme.textPrimary, bold = true))
        wrap.addView(tv(context, "Предметы от лучшего среднего балла к остальным • нажми на столбец", 11.5f, theme.textMuted, top = 2, bottom = 8))

        val cardBox = card(context, theme.bgCard, theme.border, 16, bottom = 0)
        var mode = savedChartMode.coerceIn(0, 2)
        var weeklySubjId = when {
            hasUserSelectedWeeklySubject -> savedWeeklySubjectId
            initialSelectedChartSubjectId != null -> initialSelectedChartSubjectId
            else -> null
        }

        val modeRow = horizontalRow(context)
        val btnAllBars = button(context, "Все (${report.subjectAverages.size})", theme.accentText, theme.accentSoftBg, theme.accent, top = 0, padV = 6, textSize = 11.5f) {}
        val btnTopBars = button(context, "Топ-6 лучших", theme.textMuted, theme.bgSurface, theme.border, top = 0, padV = 6, textSize = 11.5f) {}
        val btnWeekly = button(context, "По неделям", theme.textMuted, theme.bgSurface, theme.border, top = 0, padV = 6, textSize = 11.5f) {}
        btnAllBars.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(context, 6) }
        btnTopBars.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(context, 6) }
        btnWeekly.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        modeRow.addView(btnAllBars); modeRow.addView(btnTopBars); modeRow.addView(btnWeekly)
        cardBox.addView(modeRow)

        val barsWrap = horizontalRow(context).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(context, 210)).apply { topMargin = dp(context, 8) }
        }
        val yAxis = SubjectAveragesAxisView(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(context, 24), LinearLayout.LayoutParams.MATCH_PARENT)
        }
        val barsScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
        }
        val barsChart = SubjectAveragesChartView(context).apply {
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        barsScroll.addView(barsChart)
        barsWrap.addView(yAxis); barsWrap.addView(barsScroll)
        cardBox.addView(barsWrap)

        val chipsScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(context, 8) }
        }
        val chipsRow = horizontalRow(context)
        val weeklyChipPairs = mutableListOf<Pair<String?, Button>>()
        val chipAll = button(context, "Все", theme.accentText, theme.accentSoftBg, theme.accent, top = 0, padV = 5, textSize = 11.5f) {}
        chipAll.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(context, 6) }
        chipsRow.addView(chipAll)
        weeklyChipPairs.add(null to chipAll)

        snap.subjects.filter { (report.subjectWeeklyTrends[it.id]?.size ?: 0) >= 2 }.forEach { s ->
            val btn = button(context, s.name, theme.textMuted, theme.bgSurface, theme.border, top = 0, padV = 5, textSize = 11.5f) {}
            btn.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(context, 6) }
            chipsRow.addView(btn)
            weeklyChipPairs.add(s.id to btn)
        }
        chipsScroll.addView(chipsRow)
        cardBox.addView(chipsScroll)

        val weeklyChart = TrendLineChartView(context).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(context, 185)).apply { topMargin = dp(context, 6) }
        }
        cardBox.addView(weeklyChart)

        val caption = tv(context, "", 11f, theme.textMuted, top = 4)
        cardBox.addView(caption)

        fun styleToggle(btn: Button, active: Boolean) {
            btn.background = roundedBg(if (active) theme.accentSoftBg else theme.bgSurface, if (active) theme.accent else theme.border, 10, context)
            btn.setTextColor(Color.parseColor(if (active) theme.accentText else theme.textMuted))
            btn.setTypeface(null, if (active) Typeface.BOLD else Typeface.NORMAL)
        }

        fun updateWeeklyChartAndChips(animateLine: Boolean) {
            weeklyChipPairs.forEach { (id, btn) -> styleToggle(btn, weeklySubjId == id) }
            val pts = if (weeklySubjId == null) report.overallWeeklyTrend else report.subjectWeeklyTrends[weeklySubjId].orEmpty()
            weeklyChart.setData(pts, animate = animateLine)
            val subjTitle = weeklySubjId?.let { id -> snap.subjects.firstOrNull { it.id == id }?.name }
            caption.text = if (subjTitle != null) "По неделям: $subjTitle (пороги 4.5 и 3.5)" else "Динамика среднего балла по неделям (пороги 4.5 и 3.5)"
        }

        fun applyMode(animateGraph: Boolean) {
            savedChartMode = mode
            styleToggle(btnAllBars, mode == 0)
            styleToggle(btnTopBars, mode == 1)
            styleToggle(btnWeekly, mode == 2)
            if (mode == 2) {
                barsWrap.visibility = View.GONE
                chipsScroll.visibility = View.VISIBLE
                weeklyChart.visibility = View.VISIBLE
                updateWeeklyChartAndChips(animateLine = animateGraph)
            } else {
                barsWrap.visibility = View.VISIBLE
                chipsScroll.visibility = View.GONE
                weeklyChart.visibility = View.GONE
                val list = if (mode == 1) report.subjectAverages.take(6) else report.subjectAverages
                barsChart.setData(list, animate = animateGraph) { pt -> onOpenSubjectCalculator(pt.subject) }
                caption.text = if (mode == 1) "Топ-6 лучших предметов • нажми на столбец для расчёта оценок"
                else "Все предметы по убыванию среднего • скролль вправо и жми на столбец"
            }
        }

        btnAllBars.setOnClickListener { mode = 0; applyMode(animateGraph = true) }
        btnTopBars.setOnClickListener { mode = 1; applyMode(animateGraph = true) }
        btnWeekly.setOnClickListener { mode = 2; applyMode(animateGraph = true) }
        weeklyChipPairs.forEach { (id, btn) ->
            btn.setOnClickListener {
                weeklySubjId = id
                savedWeeklySubjectId = id
                hasUserSelectedWeeklySubject = true
                if (mode != 2) { mode = 2; applyMode(animateGraph = true) }
                else updateWeeklyChartAndChips(animateLine = true)
            }
        }

        applyMode(animateGraph = true)
        wrap.addView(cardBox)
        return wrap
    }

    // =========================================================================
    // РАСПРЕДЕЛЕНИЕ ОЦЕНОК, ПРОСАДКИ, ДИСЦИПЛИНА ДЗ
    // =========================================================================

    private fun buildDistributionCard(context: Context, report: PersonalStatsReport): LinearLayout {
        val theme = theme(context)
        val c5 = "#10B981"
        val c4 = theme.accent
        val c3 = "#F59E0B"
        val c2 = "#F43F5E"
        return card(context, theme.bgCard, theme.border, 16, bottom = 14).apply {
            addView(tv(context, "Распределение оценок", 15.5f, theme.textPrimary, bold = true))
            addView(tv(context, "Всего: ${report.totalMarks} оц. • доля «4» и «5»: ${report.qualityPercent}%", 11.5f, theme.textMuted, top = 2))
            addView(DistributionSegmentedBarView(context).apply {
                setSegments(listOf(report.fives to c5, report.fours to c4, report.threes to c3, report.twosAndLower to c2), animate = true)
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(context, 10)).apply {
                    topMargin = dp(context, 10); bottomMargin = dp(context, 10)
                }
            })
            addView(horizontalRow(context).apply {
                listOf(Triple("5", report.fives, c5), Triple("4", report.fours, c4),
                    Triple("3", report.threes, c3), Triple("≤2", report.twosAndLower, c2)).forEachIndexed { i, (l, c, segHex) ->
                    val pct = if (report.totalMarks > 0) ((c * 100.0) / report.totalMarks).roundToInt() else 0
                    addView(LinearLayout(context).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = Gravity.CENTER
                        background = roundedBg(theme.bgSurface, theme.border, 10, context)
                        setPadding(dp(context, 6), dp(context, 8), dp(context, 6), dp(context, 8))
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { if (i < 3) marginEnd = dp(context, 6) }
                        addView(horizontalRow(context).apply {
                            addView(View(context).apply {
                                background = GradientDrawable().apply {
                                    shape = GradientDrawable.OVAL
                                    setColor(Color.parseColor(segHex))
                                }
                                layoutParams = LinearLayout.LayoutParams(dp(context, 6), dp(context, 6)).apply { marginEnd = dp(context, 4) }
                            })
                            addView(tv(context, "«$l»", 11.5f, theme.textSecondary, bold = true))
                        })
                        addView(tv(context, "$c шт.", 13.5f, theme.textPrimary, bold = true, top = 3))
                        addView(tv(context, "$pct%", 10.5f, theme.textMuted, top = 1))
                    })
                }
            })
        }
    }

    private fun buildWeakAndStrongSection(context: Context, report: PersonalStatsReport, onOpenSubjectCalculator: (DnevnikSubjectGrades) -> Unit): LinearLayout {
        val wrap = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(context, 14) }
        }
        val theme = theme(context)
        wrap.addView(tv(context, "Где даёшь слабину", 16f, theme.textPrimary, bold = true))
        wrap.addView(tv(context, "Предметы с низким баллом, границей оценки или просадкой за 14 дн.", 11.5f, theme.textMuted, top = 2, bottom = 8))


        fun accentCard(accentHex: String, bottomDp: Int, content: LinearLayout): FrameLayout {
            return FrameLayout(context).apply {
                background = roundedBg(theme.bgCard, theme.border, 14, context)
                clipToOutline = true
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(context, bottomDp) }

                content.setPadding(dp(context, 16), dp(context, 12), dp(context, 14), dp(context, 12))
                addView(content, FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT
                ))
                addView(View(context).apply {
                    setBackgroundColor(Color.parseColor(accentHex))
                }, FrameLayout.LayoutParams(dp(context, 3), FrameLayout.LayoutParams.MATCH_PARENT, Gravity.START))
            }
        }

        if (report.weakSubjects.isEmpty()) {
            val inner = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(tv(context, "Критических просадок не найдено", 14f, theme.textPrimary, bold = true))
                addView(tv(context, "Все предметы идут ровно. Так держать!", 12f, theme.textSecondary, top = 3))
            }
            wrap.addView(accentCard(theme.successText, 10, inner))
        } else {
            report.weakSubjects.forEach { item ->
                val inner = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(horizontalRow(context).apply {
                        addView(tv(context, item.subject.name, 14.5f, theme.textPrimary, bold = true).apply {
                            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                        })
                        val avgStr = item.subject.averageNumeric?.let { String.format("%.2f", it) } ?: item.subject.averageText
                        addView(tv(context, avgStr, 13f, theme.dangerText, bold = true).apply {
                            background = roundedBg(theme.dangerBg, theme.dangerBg, 8, context)
                            setPadding(dp(context, 8), dp(context, 3), dp(context, 8), dp(context, 3))
                        })
                    })
                    addView(tv(context, item.reason, 11.5f, theme.textSecondary, top = 4))
                    addView(tv(context, item.actionHint, 11.5f, theme.accentText, bold = true, top = 4))
                }
                val c = accentCard(theme.dangerText, 8, inner).apply {
                    attachPressBounce(this, 0.975f)
                    setOnClickListener { hapticTap(it); onOpenSubjectCalculator(item.subject) }
                }
                wrap.addView(c)
            }
        }

        if (report.strongSubjects.isNotEmpty()) {
            wrap.addView(tv(context, "Сильные стороны", 15f, theme.textPrimary, bold = true, top = 6, bottom = 6))
            report.strongSubjects.forEach { item ->
                val inner = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(horizontalRow(context).apply {
                        addView(tv(context, item.subject.name, 14f, theme.textPrimary, bold = true).apply {
                            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                        })
                        addView(tv(context, String.format("%.2f", item.subject.averageNumeric ?: 5.0), 13f, theme.successText, bold = true).apply {
                            background = roundedBg(theme.successBg, theme.successBg, 8, context)
                            setPadding(dp(context, 8), dp(context, 3), dp(context, 8), dp(context, 3))
                        })
                    })
                    addView(tv(context, item.summary, 11.5f, theme.textSecondary, top = 3))
                }
                wrap.addView(accentCard(theme.successText, 6, inner).apply {
                    attachPressBounce(this, 0.975f)
                    setOnClickListener { hapticTap(it); onOpenSubjectCalculator(item.subject) }
                })
            }
        }
        return wrap
    }

    private fun buildHomeworkDisciplineCard(context: Context, report: PersonalStatsReport, onOpenHomeworkTab: () -> Unit): LinearLayout {
        val theme = theme(context)

        fun hwProgressRow(label: String, pct: Int, detail: String, topDp: Int): LinearLayout {
            val fillHex = when {
                pct >= 80 -> theme.successText
                pct >= 55 -> theme.warnText
                else -> theme.dangerText
            }
            val safePct = pct.coerceIn(0, 100)
            val fillWeight = if (safePct > 0) safePct.coerceAtLeast(4).toFloat() else 0f
            return LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(context, topDp) }
                addView(horizontalRow(context).apply {
                    addView(tv(context, label, 12f, theme.textSecondary, bold = true).apply {
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    })
                    addView(tv(context, "$detail  •  $pct%", 11.5f, theme.textMuted))
                })
                val track = horizontalRow(context).apply {
                    background = roundedBg(theme.bgSurfaceDeep, theme.bgSurfaceDeep, 100, context)
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        dp(context, 6)
                    ).apply { topMargin = dp(context, 6) }
                }
                track.addView(View(context).apply {
                    background = roundedBg(fillHex, fillHex, 100, context)
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, fillWeight)
                })
                track.addView(View(context).apply {
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, (100f - fillWeight).coerceAtLeast(0f))
                })
                addView(track)
            }
        }

        return card(context, theme.bgCard, theme.border, 16, bottom = 14).apply {
            addView(horizontalRow(context).apply {
                addView(tv(context, "Дисциплина по домашке", 15.5f, theme.textPrimary, bold = true).apply {
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                })
                if (report.hwOverdueCount > 0) {
                    addView(tv(context, "Просрочено: ${report.hwOverdueCount}", 11f, theme.dangerText, bold = true).apply {
                        background = roundedBg(theme.dangerBg, theme.dangerBg, 8, context)
                        setPadding(dp(context, 8), dp(context, 3), dp(context, 8), dp(context, 3))
                    })
                }
            })
            if (report.hwTotalCount == 0) {
                addView(tv(context, "Пока нет добавленных домашних заданий", 12.5f, theme.textMuted, top = 6))
            } else {
                addView(hwProgressRow("За весь период", report.hwCompletionPct, "${report.hwDoneCount} из ${report.hwTotalCount}", topDp = 10))
                val r14Detail = if (report.hw14dTotal > 0) "${report.hw14dDone} из ${report.hw14dTotal}" else "заданий не было"
                addView(hwProgressRow("За последние 14 дн.", report.hw14dPct, r14Detail, topDp = 10))
            }
            addView(button(context, "Открыть домашние задания", theme.accentText, theme.accentSoftBg, theme.accent, top = 13, padV = 9, textSize = 13f) {
                onOpenHomeworkTab()
            })
        }
    }

    // =========================================================================
    // UI ХЕЛПЕРЫ
    // =========================================================================

    private fun dp(context: Context, value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), context.resources.displayMetrics).toInt()

    private fun roundedBg(fillHex: String, strokeHex: String, radiusDp: Int, context: Context? = null): GradientDrawable {
        val scale = context?.resources?.displayMetrics?.density ?: 3f
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusDp * scale
            setColor(Color.parseColor(fillHex))
            setStroke((1 * scale).toInt().coerceAtLeast(1), Color.parseColor(strokeHex))
        }
    }

    private fun roundedBg(fillHex: String, strokeHex: String, radiusDp: Int): GradientDrawable =
        roundedBg(fillHex, strokeHex, radiusDp, null)

    private fun equalizeCardHeights(cards: List<LinearLayout>) {
        if (cards.size < 2) return
        val first = cards.first()
        first.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                first.viewTreeObserver.removeOnPreDrawListener(this)
                val maxH = cards.maxOfOrNull { it.height } ?: 0
                if (maxH > 0) {
                    cards.forEach { c ->
                        if (c.minimumHeight != maxH) {
                            c.minimumHeight = maxH
                            c.layoutParams = c.layoutParams.apply { height = maxH }
                        }
                    }
                }
                return true
            }
        })
    }

    private fun horizontalRow(context: Context): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    private fun card(context: Context, fillHex: String, strokeHex: String, radiusDp: Int, top: Int = 0, bottom: Int = 10): LinearLayout =
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg(fillHex, strokeHex, radiusDp, context)
            setPadding(dp(context, 14), dp(context, 12), dp(context, 14), dp(context, 12))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(context, top)
                bottomMargin = dp(context, bottom)
            }
        }

    private fun tv(context: Context, text: String, sizeSp: Float, colorHex: String, bold: Boolean = false, top: Int = 0, bottom: Int = 0): TextView =
        TextView(context).apply {
            this.text = text
            textSize = sizeSp
            setTextColor(Color.parseColor(colorHex))
            if (bold) setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(context, top), 0, dp(context, bottom))
        }

    private fun button(
        context: Context, label: String, textHex: String, fillHex: String, strokeHex: String,
        top: Int = 0, padV: Int = 10, textSize: Float = 13.5f, onClick: () -> Unit
    ): Button = Button(context).apply {
        text = label
        isAllCaps = false
        this.textSize = textSize
        minHeight = 0
        minimumHeight = 0
        minWidth = 0
        minimumWidth = 0
        setTypeface(null, Typeface.BOLD)
        setTextColor(Color.parseColor(textHex))
        background = roundedBg(fillHex, strokeHex, 11, context)
        setPadding(dp(context, 12), dp(context, padV), dp(context, 12), dp(context, padV))
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(context, top)
        }
        attachPressBounce(this, 0.965f)
        setOnClickListener { hapticTap(it); onClick() }
    }
}