package com.example.widgetandroid


import android.animation.ValueAnimator
import android.graphics.LinearGradient
import android.graphics.RadialGradient
import android.graphics.RectF
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ScrollView
import java.text.BreakIterator
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.text.TextUtils
import android.util.LruCache
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.graphics.Outline
import android.graphics.Rect
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.Socket
import java.net.URL
import java.net.URLEncoder
import java.security.SecureRandom
import java.time.Instant
import java.util.concurrent.Executors
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLSocketFactory
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import android.graphics.DashPathEffect
import android.graphics.SweepGradient

// =============================================================================
// НАСТРОЙКИ SUPABASE
// =============================================================================
object SupabaseConfig {
    // Вставь сюда значения из Supabase: Project Settings -> API
    // URL вида: https://iqfwrtcoltkidxonnvzr.supabase.co (без слеша в конце)
    const val SUPABASE_URL: String = "https://iqfwrtcoltkidxonnvzr.supabase.co"
    const val SUPABASE_ANON_KEY: String = "sb_publishable_TMgJKH7h8BzNg39HBEVd1g_cpnrOgab"

    fun isConfigured(): Boolean =
        SUPABASE_URL.startsWith("https://") && SUPABASE_ANON_KEY.length > 20
}

// =============================================================================
// МОДЕЛИ ДАННЫХ
// =============================================================================
data class ProfileAppearance(
    val bgId: String = "default",
    val patternId: String = "none",
    val cornerEmoji: String = "",
    val effectId: String = "none",
    val frameId: String = "default",
    val formBadgeId: String = ""
)

data class ProfileFramePreset(
    val id: String,
    val title: String,
    val icon: String
)

data class ProfileBgPreset(
    val id: String,
    val title: String,
    val startHex: String,
    val endHex: String,
    val borderHex: String,
    val accentHex: String,
    val chipBgHex: String
)

data class ProfilePatternPreset(
    val id: String,
    val title: String,
    val previewGlyph: String
)

data class ProfileEffectPreset(
    val id: String,
    val title: String
)

data class ProfileFormBadgePreset(
    val id: String,
    val label: String,
    val icon: String,
    val minScore: Int,
    val startHex: String,
    val endHex: String,
    val strokeHex: String,
    val textHex: String
)

object ProfileStyleCatalog {
    val backgrounds = listOf(
        ProfileBgPreset("default", "Стандарт", "#111B33", "#1E293B", "#2B3D5E", "#38BDF8", "#1E3A5F"),
        ProfileBgPreset("ocean", "Океан", "#0B2545", "#0E4D7A", "#38BDF8", "#7DD3FC", "#123C69"),
        ProfileBgPreset("violet", "Неон", "#241142", "#4C1D95", "#A78BFA", "#C4B5FD", "#3B1B70"),
        ProfileBgPreset("emerald", "Изумруд", "#0B2B26", "#065F46", "#34D399", "#6EE7B7", "#0F4C3E"),
        ProfileBgPreset("crimson", "Рубин", "#341124", "#881337", "#FB7185", "#FDA4AF", "#5D1631"),
        ProfileBgPreset("sunset", "Закат", "#3B1910", "#9A3412", "#FB923C", "#FDBA74", "#6B2611"),
        ProfileBgPreset("gold", "Золото", "#2B1F09", "#78350F", "#FBBF24", "#FDE68A", "#572A0D"),
        ProfileBgPreset("graphite", "Графит", "#18181B", "#27272A", "#71717A", "#E4E4E7", "#323238")
    )

    val patterns = listOf(
        ProfilePatternPreset("none", "Нет", "∅"),
        ProfilePatternPreset("stars", "Звёзды", "✦"),
        ProfilePatternPreset("bolts", "Молнии", "⚡"),
        ProfilePatternPreset("crowns", "Короны", "♛"),
        ProfilePatternPreset("gems", "Кристаллы", "◆"),
        ProfilePatternPreset("hearts", "Сердца", "♥"),
        ProfilePatternPreset("music", "Ноты", "♪"),
        ProfilePatternPreset("study", "Учёба", "🎓")
    )

    val effects = listOf(
        ProfileEffectPreset("none", "Нет"),
        ProfileEffectPreset("sparkles", "Искры"),
        ProfileEffectPreset("snow", "Снег"),
        ProfileEffectPreset("aurora", "Аврора"),
        ProfileEffectPreset("pulse", "Пульс"),
        ProfileEffectPreset("stars", "Звездопад")
    )

    val frames = listOf(
        ProfileFramePreset("default", "Обычная", "▢"),
        ProfileFramePreset("glow", "Свечение", "✦"),
        ProfileFramePreset("neon", "Неон", "⚡"),
        ProfileFramePreset("gold", "Золото", "♛"),
        ProfileFramePreset("rainbow", "Радуга", "🌈"),
        ProfileFramePreset("double", "Двойная", "▣"),
        ProfileFramePreset("dashed", "Пунктир", "┈"),
        ProfileFramePreset("corners", "Уголки", "⌜⌝")
    )

    val cornerEmojis = listOf(
        "", "🔥", "⚡", "👑", "🎧", "💎", "🚀", "💀",
        "😎", "🌙", "🍀", "🎮", "🦋", "🎓", "⭐", "👾"
    )

    val formBadges = listOf(
        ProfileFormBadgePreset("", "Нет", "∅", 0, "#334155", "#1E293B", "#475569", "#CBD5E1"),
        ProfileFormBadgePreset("form_60", "60+", "⚡", 60, "#1E3A8A", "#0369A1", "#60A5FA", "#E0F2FE"),
        ProfileFormBadgePreset("form_70", "70+", "✦", 70, "#047857", "#0F766E", "#34D399", "#ECFDF5"),
        ProfileFormBadgePreset("form_80", "80+", "◆", 80, "#6D28D9", "#7E22CE", "#C084FC", "#F3E8FF"),
        ProfileFormBadgePreset("form_90", "90+", "♛", 90, "#B45309", "#D97706", "#FBBF24", "#FEF3C7"),
        ProfileFormBadgePreset("form_100", "100", "💎", 100, "#BE185D", "#F59E0B", "#FDE047", "#FFFBEB")
    )

    fun bg(id: String?): ProfileBgPreset =
        backgrounds.firstOrNull { it.id == id } ?: backgrounds.first()

    fun pattern(id: String?): ProfilePatternPreset =
        patterns.firstOrNull { it.id == id } ?: patterns.first()

    fun effect(id: String?): ProfileEffectPreset =
        effects.firstOrNull { it.id == id } ?: effects.first()

    fun frame(id: String?): ProfileFramePreset =
        frames.firstOrNull { it.id == id } ?: frames.first()

    fun formBadge(id: String?): ProfileFormBadgePreset? =
        formBadges.firstOrNull { it.id == id && it.id.isNotBlank() }

    fun isFormBadgeUnlocked(id: String?, formScore: Int): Boolean {
        val preset = formBadge(id) ?: return false
        return formScore >= preset.minScore
    }

    fun resolveActiveFormBadge(id: String?, formScore: Int): ProfileFormBadgePreset? {
        val preset = formBadge(id) ?: return null
        return if (formScore >= preset.minScore) preset else null
    }

    fun sanitizeEmoji(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        val it = BreakIterator.getCharacterInstance()
        it.setText(trimmed)
        val firstEnd = it.next()
        return if (firstEnd == BreakIterator.DONE) trimmed.take(4) else trimmed.substring(0, firstEnd)
    }
}

object ProfileStyleStore {
    private const val PREFS = "profile_style_prefs"
    private const val KEY_BG = "bg_id"
    private const val KEY_PATTERN = "pattern_id"
    private const val KEY_EMOJI = "corner_emoji"
    private const val KEY_EFFECT = "effect_id"
    private const val KEY_FRAME = "frame_id"
    private const val KEY_FORM_BADGE = "form_badge_id"
    private const val KEY_LAST_FORM_SCORE = "last_form_score"

    fun get(context: Context): ProfileAppearance {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return ProfileAppearance(
            bgId = prefs.getString(KEY_BG, "default") ?: "default",
            patternId = prefs.getString(KEY_PATTERN, "none") ?: "none",
            cornerEmoji = prefs.getString(KEY_EMOJI, "") ?: "",
            effectId = prefs.getString(KEY_EFFECT, "none") ?: "none",
            frameId = prefs.getString(KEY_FRAME, "default") ?: "default",
            formBadgeId = ProfileStyleCatalog.formBadge(prefs.getString(KEY_FORM_BADGE, ""))?.id ?: ""
        )
    }

    fun save(context: Context, style: ProfileAppearance) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_BG, ProfileStyleCatalog.bg(style.bgId).id)
            .putString(KEY_PATTERN, ProfileStyleCatalog.pattern(style.patternId).id)
            .putString(KEY_EMOJI, ProfileStyleCatalog.sanitizeEmoji(style.cornerEmoji))
            .putString(KEY_EFFECT, ProfileStyleCatalog.effect(style.effectId).id)
            .putString(KEY_FRAME, ProfileStyleCatalog.frame(style.frameId).id)
            .putString(KEY_FORM_BADGE, ProfileStyleCatalog.formBadge(style.formBadgeId)?.id ?: "")
            .apply()
    }

    fun saveLastFormScore(context: Context, score: Int) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt(KEY_LAST_FORM_SCORE, score.coerceIn(0, 100))
            .apply()
    }

    fun getEffectiveFormScore(context: Context): Int {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val saved = prefs.getInt(KEY_LAST_FORM_SCORE, -1)
        if (saved >= 0) return saved
        return FriendsRepository.getCachedFriends(context)?.myProfile?.formScore ?: 0
    }
}

data class FriendProfile(
    val id: String,
    val friendCode: String,
    val displayName: String,
    val schoolName: String,
    val groupName: String,
    val avatarUrl: String?,
    val formScore: Int,
    val form14dScore: Int,
    val hwPct: Int,
    val overallAvg: Double?,
    val updatedAt: String,
    val profileBg: String = "default",
    val profileIcon: String = "none",
    val profileEmoji: String = "",
    val profileEffect: String = "none",
    val profileFrame: String = "default",
    val isDev: Boolean = false,
    val isTester: Boolean = false,
    val profileFormBadge: String = "",
    val appVersion: String = ""
) {
    fun appearance(): ProfileAppearance = ProfileAppearance(
        bgId = profileBg,
        patternId = profileIcon,
        cornerEmoji = profileEmoji,
        effectId = profileEffect,
        frameId = profileFrame,
        formBadgeId = profileFormBadge
    )

    fun isDevAccount(): Boolean = isDev

    fun activeFormBadge(): ProfileFormBadgePreset? =
        ProfileStyleCatalog.resolveActiveFormBadge(profileFormBadge, formScore)
}

data class DevUserEntry(
    val id: String,
    val friendCode: String,
    val displayName: String,
    val schoolName: String,
    val groupName: String,
    val formScore: Int,
    val hwPct: Int,
    val overallAvg: Double?,
    val isDev: Boolean,
    val isTester: Boolean,
    val formBadge: String,
    val appVersion: String,
    val updatedAt: String
) {
    fun activeFormBadge(): ProfileFormBadgePreset? =
        ProfileStyleCatalog.resolveActiveFormBadge(formBadge, formScore)
}

data class DevGroupStat(
    val schoolName: String,
    val groupName: String,
    val count: Int
)

data class DevVersionStat(
    val appVersion: String,
    val count: Int
)

data class DevDashboardData(
    val totalUsers: Int,
    val active24h: Int,
    val active7d: Int,
    val testersCount: Int,
    val classes: List<DevGroupStat>,
    val versions: List<DevVersionStat>,
    val users: List<DevUserEntry>
)

data class FriendshipEntry(
    val friendshipId: String,
    val requesterId: String,
    val addresseeId: String,
    val status: String, // "pending" | "accepted"
    val otherProfile: FriendProfile
)

data class FriendsLoadResult(
    val myUserId: String,
    val myProfile: FriendProfile?,
    val friends: List<FriendshipEntry>,
    val incoming: List<FriendshipEntry>,
    val outgoing: List<FriendshipEntry>
)

data class ClassLoadResult(
    val myUserId: String,
    val classmates: List<FriendProfile>
)

data class MyProfileSyncData(
    val displayName: String,
    val schoolName: String,
    val groupName: String,
    val formScore: Int,
    val form14dScore: Int,
    val hwPct: Int,
    val overallAvg: Double?
)

// =============================================================================
// SUPABASE REST + ANONYMOUS AUTH + STORAGE + ЛОКАЛЬНЫЙ КЭШ
// =============================================================================
object FriendsRepository {

    private const val PREFS = "friends_supabase_prefs"
    private const val KEY_ACCESS_TOKEN = "access_token"
    private const val KEY_REFRESH_TOKEN = "refresh_token"
    private const val KEY_USER_ID = "user_id"
    private const val KEY_EXPIRES_AT = "expires_at_sec"
    private const val KEY_FRIEND_CODE = "friend_code"
    private const val KEY_AVATAR_HASH = "uploaded_avatar_hash"
    private const val KEY_AVATAR_URL = "uploaded_avatar_url"
    private const val KEY_LAST_BADGE_CHECK = "last_badge_check_ms"
    private const val KEY_DEV_BADGE_VISIBLE = "dev_badge_visible"

    private const val KEY_CACHE_FRIENDS = "cache_friends_v1"
    private const val KEY_CACHE_FRIENDS_AT = "cache_friends_at_ms"
    private const val KEY_CACHE_CLASS = "cache_class_v1"
    private const val KEY_CACHE_CLASS_KEY = "cache_class_key_v1"
    private const val KEY_CACHE_CLASS_AT = "cache_class_at_ms"

    const val DEV_FRIEND_CODE = "3K9-WAD"

    private const val CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"

    private val rng = SecureRandom()
    private val executor = Executors.newFixedThreadPool(4)
    private val imageExecutor = Executors.newFixedThreadPool(3)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val sessionLock = Any()

    private fun createFreshSslFactory(): SSLSocketFactory {
        val base = HttpsURLConnection.getDefaultSSLSocketFactory()
        return object : SSLSocketFactory() {
            override fun getDefaultCipherSuites(): Array<String> = base.defaultCipherSuites
            override fun getSupportedCipherSuites(): Array<String> = base.supportedCipherSuites
            override fun createSocket(): Socket = base.createSocket()
            override fun createSocket(s: Socket?, host: String?, port: Int, autoClose: Boolean): Socket =
                base.createSocket(s, host, port, autoClose)
            override fun createSocket(host: String?, port: Int): Socket = base.createSocket(host, port)
            override fun createSocket(host: String?, port: Int, localHost: InetAddress?, localPort: Int): Socket =
                base.createSocket(host, port, localHost, localPort)
            override fun createSocket(host: InetAddress?, port: Int): Socket = base.createSocket(host, port)
            override fun createSocket(address: InetAddress?, port: Int, localAddress: InetAddress?, localPort: Int): Socket =
                base.createSocket(address, port, localAddress, localPort)
        }
    }

    @Volatile
    private var activeSslFactory: SSLSocketFactory = createFreshSslFactory()

    private fun rotateSslFactory() {
        activeSslFactory = createFreshSslFactory()
    }
    private val avatarLoadLock = Any()
    private val pendingAvatarCallbacks = mutableMapOf<String, MutableList<(Bitmap) -> Unit>>()

    @Volatile
    private var avatarDiskDir: File? = null

    fun initAvatarDiskCache(context: Context) {
        if (avatarDiskDir != null) return
        val dir = File(context.applicationContext.cacheDir, "friend_avatars")
        if (!dir.exists()) dir.mkdirs()
        avatarDiskDir = dir
    }

    private fun avatarDiskFile(url: String): File? {
        val dir = avatarDiskDir ?: return null
        val hex = (url.hashCode().toLong() and 0xffffffffL).toString(16)
        return File(dir, "${hex}_${url.length}.jpg")
    }

    private val avatarCache = object : LruCache<String, Bitmap>(6 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            (value.allocationByteCount / 1024).coerceAtLeast(1)
    }

    @Volatile private var memFriends: FriendsLoadResult? = null
    @Volatile private var memFriendsAtMs: Long = 0L
    @Volatile private var memClass: ClassLoadResult? = null
    @Volatile private var memClassKey: String? = null
    @Volatile private var memClassAtMs: Long = 0L

    fun getOrCreateFriendCode(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val existing = prefs.getString(KEY_FRIEND_CODE, null)
        if (!existing.isNullOrBlank()) return existing
        val sb = StringBuilder()
        repeat(6) { idx ->
            if (idx == 3) sb.append('-')
            sb.append(CODE_ALPHABET[rng.nextInt(CODE_ALPHABET.length)])
        }
        val code = sb.toString()
        prefs.edit().putString(KEY_FRIEND_CODE, code).apply()
        return code
    }

    fun isMyDev(context: Context): Boolean {
        if (getOrCreateFriendCode(context).equals(DEV_FRIEND_CODE, ignoreCase = true)) return true
        return getCachedFriends(context)?.myProfile?.isDev == true
    }

    fun isMyDevBadgeVisible(context: Context): Boolean {
        if (!isMyDev(context)) return false
        val cached = getCachedFriends(context)?.myProfile
        if (cached != null) return cached.isDev
        return context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_DEV_BADGE_VISIBLE, true)
    }

    fun getCachedUserId(context: Context): String? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_USER_ID, null)

    fun getIncomingCountHint(context: Context): Int =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt("incoming_count", 0)

    private fun setIncomingCountHint(context: Context, count: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt("incoming_count", count.coerceAtLeast(0)).apply()
    }

    fun getAppVersionName(context: Context): String = runCatching {
        context.applicationContext.packageManager
            .getPackageInfo(context.packageName, 0).versionName.orEmpty()
    }.getOrDefault("")

    // --- Локальный кэш друзей и класса ---

    private fun profileToJson(p: FriendProfile): JSONObject = JSONObject().apply {
        put("id", p.id)
        put("friend_code", p.friendCode)
        put("display_name", p.displayName)
        put("school_name", p.schoolName)
        put("group_name", p.groupName)
        if (p.avatarUrl != null) put("avatar_url", p.avatarUrl) else put("avatar_url", JSONObject.NULL)
        put("form_score", p.formScore)
        put("form_14d_score", p.form14dScore)
        put("hw_pct", p.hwPct)
        if (p.overallAvg != null) put("overall_avg", p.overallAvg) else put("overall_avg", JSONObject.NULL)
        put("updated_at", p.updatedAt)

        put("profile_bg", p.profileBg)
        put("profile_icon", p.profileIcon)
        put("profile_emoji", p.profileEmoji)
        put("profile_effect", p.profileEffect)
        put("profile_frame", p.profileFrame)
        put("is_dev", p.isDev)
        put("is_tester", p.isTester)
        put("form_badge", p.profileFormBadge)
        put("app_version", p.appVersion)
    }

    private fun friendshipToJson(e: FriendshipEntry): JSONObject = JSONObject().apply {
        put("id", e.friendshipId)
        put("requester_id", e.requesterId)
        put("addressee_id", e.addresseeId)
        put("status", e.status)
        put("profile", profileToJson(e.otherProfile))
    }

    private fun parseFriendship(o: JSONObject): FriendshipEntry? {
        val pObj = o.optJSONObject("profile") ?: return null
        return FriendshipEntry(
            friendshipId = o.optString("id"),
            requesterId = o.optString("requester_id"),
            addresseeId = o.optString("addressee_id"),
            status = o.optString("status"),
            otherProfile = parseProfile(pObj)
        )
    }

    fun getCachedFriends(context: Context): FriendsLoadResult? {
        memFriends?.let { return it }
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_CACHE_FRIENDS, null) ?: return null
        return try {
            val o = JSONObject(raw)
            val myId = o.optString("my_user_id", "")
            val myProf = o.optJSONObject("my_profile")?.let { parseProfile(it) }
            fun readList(key: String): List<FriendshipEntry> {
                val arr = o.optJSONArray(key) ?: return emptyList()
                val out = mutableListOf<FriendshipEntry>()
                for (i in 0 until arr.length()) {
                    parseFriendship(arr.getJSONObject(i))?.let { out.add(it) }
                }
                return out
            }
            val parsed = FriendsLoadResult(
                myUserId = myId,
                myProfile = myProf,
                friends = readList("friends"),
                incoming = readList("incoming"),
                outgoing = readList("outgoing")
            )
            memFriends = parsed
            memFriendsAtMs = prefs.getLong(KEY_CACHE_FRIENDS_AT, 0L)
            parsed
        } catch (_: Throwable) {
            null
        }
    }

    fun getFriendsCacheAgeMs(context: Context): Long {
        if (memFriendsAtMs <= 0L) {
            memFriendsAtMs = context.applicationContext
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getLong(KEY_CACHE_FRIENDS_AT, 0L)
        }
        return if (memFriendsAtMs > 0L) (System.currentTimeMillis() - memFriendsAtMs).coerceAtLeast(0L) else Long.MAX_VALUE
    }

    fun saveFriendsCache(context: Context, res: FriendsLoadResult, updateTimestamp: Boolean = true) {
        memFriends = res
        val now = if (updateTimestamp || memFriendsAtMs <= 0L) System.currentTimeMillis() else memFriendsAtMs
        memFriendsAtMs = now
        val appCtx = context.applicationContext
        setIncomingCountHint(appCtx, res.incoming.size)
        try {
            val o = JSONObject().apply {
                put("my_user_id", res.myUserId)
                if (res.myProfile != null) put("my_profile", profileToJson(res.myProfile))
                put("friends", JSONArray().apply { res.friends.forEach { put(friendshipToJson(it)) } })
                put("incoming", JSONArray().apply { res.incoming.forEach { put(friendshipToJson(it)) } })
                put("outgoing", JSONArray().apply { res.outgoing.forEach { put(friendshipToJson(it)) } })
            }
            appCtx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(KEY_CACHE_FRIENDS, o.toString())
                .putLong(KEY_CACHE_FRIENDS_AT, now)
                .apply {
                    if (res.myProfile != null) putBoolean(KEY_DEV_BADGE_VISIBLE, res.myProfile.isDev)
                }
                .apply()
        } catch (_: Throwable) {
        }
    }

    private fun classCacheKey(sync: MyProfileSyncData): String =
        "${sync.schoolName.trim()}|${sync.groupName.trim()}"

    fun getCachedClass(context: Context, sync: MyProfileSyncData): ClassLoadResult? {
        val key = classCacheKey(sync)
        if (memClass != null && memClassKey == key) return memClass
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getString(KEY_CACHE_CLASS_KEY, null) != key) return null
        val raw = prefs.getString(KEY_CACHE_CLASS, null) ?: return null
        return try {
            val o = JSONObject(raw)
            val myId = o.optString("my_user_id", "")
            val arr = o.optJSONArray("classmates") ?: JSONArray()
            val mates = mutableListOf<FriendProfile>()
            for (i in 0 until arr.length()) {
                mates.add(parseProfile(arr.getJSONObject(i)))
            }
            val parsed = ClassLoadResult(myId, mates)
            memClass = parsed
            memClassKey = key
            memClassAtMs = prefs.getLong(KEY_CACHE_CLASS_AT, 0L)
            parsed
        } catch (_: Throwable) {
            null
        }
    }

    fun getClassCacheAgeMs(context: Context, sync: MyProfileSyncData): Long {
        val key = classCacheKey(sync)
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (memClassKey != key) {
            if (prefs.getString(KEY_CACHE_CLASS_KEY, null) != key) return Long.MAX_VALUE
            memClassAtMs = prefs.getLong(KEY_CACHE_CLASS_AT, 0L)
        } else if (memClassAtMs <= 0L) {
            memClassAtMs = prefs.getLong(KEY_CACHE_CLASS_AT, 0L)
        }
        return if (memClassAtMs > 0L) (System.currentTimeMillis() - memClassAtMs).coerceAtLeast(0L) else Long.MAX_VALUE
    }

    fun saveClassCache(context: Context, sync: MyProfileSyncData, res: ClassLoadResult) {
        val key = classCacheKey(sync)
        val now = System.currentTimeMillis()
        memClass = res
        memClassKey = key
        memClassAtMs = now
        try {
            val o = JSONObject().apply {
                put("my_user_id", res.myUserId)
                put("classmates", JSONArray().apply { res.classmates.forEach { put(profileToJson(it)) } })
            }
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(KEY_CACHE_CLASS_KEY, key)
                .putString(KEY_CACHE_CLASS, o.toString())
                .putLong(KEY_CACHE_CLASS_AT, now)
                .apply()
        } catch (_: Throwable) {
        }
    }

    private fun baseUrl(): String = SupabaseConfig.SUPABASE_URL.trimEnd('/')

    private data class HttpResp(val code: Int, val body: String)

    private fun requestOnce(
        method: String,
        urlStr: String,
        bearerToken: String?,
        jsonBody: String?,
        rawBytes: ByteArray?,
        contentType: String,
        extraHeaders: Map<String, String>
    ): HttpResp {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            if (this is HttpsURLConnection) {
                sslSocketFactory = activeSslFactory
            }
            requestMethod = method
            useCaches = false
            connectTimeout = 8_000
            readTimeout = 10_000
            setRequestProperty("Connection", "close")
            setRequestProperty("apikey", SupabaseConfig.SUPABASE_ANON_KEY)
            setRequestProperty("Accept", "application/json")
            if (!bearerToken.isNullOrBlank()) {
                setRequestProperty("Authorization", "Bearer $bearerToken")
            }
            if (jsonBody != null || rawBytes != null) {
                setRequestProperty("Content-Type", contentType)
                doOutput = true
            }
            extraHeaders.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        try {
            if (rawBytes != null) {
                conn.outputStream.use { it.write(rawBytes); it.flush() }
            } else if (jsonBody != null) {
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use {
                    it.write(jsonBody)
                    it.flush()
                }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.use { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).readText() } ?: ""
            return HttpResp(code, body)
        } finally {
            conn.disconnect()
        }
    }

    private fun request(
        method: String,
        urlStr: String,
        bearerToken: String? = null,
        jsonBody: String? = null,
        rawBytes: ByteArray? = null,
        contentType: String = "application/json; charset=utf-8",
        extraHeaders: Map<String, String> = emptyMap()
    ): HttpResp {
        val canRetry = method == "GET" ||
                method == "PATCH" ||
                urlStr.contains("on_conflict=id") ||
                urlStr.contains("/rpc/dev_get_dashboard") ||
                urlStr.contains("grant_type=refresh_token") ||
                urlStr.contains("/storage/v1/object/")

        val attempts = if (canRetry) 2 else 1
        var lastErr: IOException? = null
        for (attempt in 0 until attempts) {
            try {
                return requestOnce(method, urlStr, bearerToken, jsonBody, rawBytes, contentType, extraHeaders)
            } catch (e: IOException) {
                lastErr = e
                rotateSslFactory()
                if (attempt + 1 < attempts) {
                    try { Thread.sleep(150L) } catch (_: InterruptedException) {}
                }
            }
        }
        throw lastErr!!
    }

    private fun saveSession(context: Context, json: JSONObject) {
        val access = json.optString("access_token", "")
        val refresh = json.optString("refresh_token", "")
        val expiresIn = json.optLong("expires_in", 3600L)
        val userObj = json.optJSONObject("user")
        val uid = userObj?.optString("id", "") ?: ""
        if (access.isBlank() || uid.isBlank()) {
            throw IllegalStateException("Не удалось получить сессию Supabase")
        }
        val expiresAt = (System.currentTimeMillis() / 1000L) + expiresIn - 60L
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_ACCESS_TOKEN, access)
            .putString(KEY_REFRESH_TOKEN, refresh)
            .putString(KEY_USER_ID, uid)
            .putLong(KEY_EXPIRES_AT, expiresAt)
            .apply()
    }

    private fun ensureSessionBlocking(context: Context): Pair<String, String> = synchronized(sessionLock) {
        if (!SupabaseConfig.isConfigured()) {
            throw IllegalStateException("Укажи SUPABASE_URL и SUPABASE_ANON_KEY в FriendsManager.kt")
        }
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val access = prefs.getString(KEY_ACCESS_TOKEN, null)
        val refresh = prefs.getString(KEY_REFRESH_TOKEN, null)
        val uid = prefs.getString(KEY_USER_ID, null)
        val exp = prefs.getLong(KEY_EXPIRES_AT, 0L)
        val nowSec = System.currentTimeMillis() / 1000L

        if (!access.isNullOrBlank() && !uid.isNullOrBlank() && nowSec < exp) {
            return@synchronized uid to access
        }

        if (!refresh.isNullOrBlank()) {
            val resp = request(
                method = "POST",
                urlStr = "${baseUrl()}/auth/v1/token?grant_type=refresh_token",
                jsonBody = JSONObject().put("refresh_token", refresh).toString()
            )
            if (resp.code in 200..299) {
                saveSession(context, JSONObject(resp.body))
                return@synchronized prefs.getString(KEY_USER_ID, "")!! to prefs.getString(KEY_ACCESS_TOKEN, "")!!
            }
        }

        val resp = request(
            method = "POST",
            urlStr = "${baseUrl()}/auth/v1/signup",
            jsonBody = "{}"
        )
        if (resp.code !in 200..299) {
            throw IllegalStateException(parseErrorMessage(resp.body, "Ошибка входа Supabase (${resp.code})"))
        }
        saveSession(context, JSONObject(resp.body))
        prefs.getString(KEY_USER_ID, "")!! to prefs.getString(KEY_ACCESS_TOKEN, "")!!
    }

    private fun parseErrorMessage(body: String, fallback: String): String {
        return try {
            val o = JSONObject(body)
            o.optString("msg").ifBlank {
                o.optString("message").ifBlank {
                    o.optString("error_description").ifBlank { fallback }
                }
            }
        } catch (_: Throwable) {
            fallback
        }
    }

    private fun parseProfile(o: JSONObject): FriendProfile {
        val avgVal = if (!o.isNull("overall_avg")) o.optDouble("overall_avg") else null
        val avatar = o.optString("avatar_url", "").takeIf { it.isNotBlank() && it != "null" }
        val bg = o.optString("profile_bg", "default").takeIf { it.isNotBlank() && it != "null" } ?: "default"
        val icon = o.optString("profile_icon", "none").takeIf { it.isNotBlank() && it != "null" } ?: "none"
        val emoji = o.optString("profile_emoji", "").takeIf { it != "null" }.orEmpty()
        val effect = o.optString("profile_effect", "none").takeIf { it.isNotBlank() && it != "null" } ?: "none"
        val frame = o.optString("profile_frame", "default").takeIf { it.isNotBlank() && it != "null" } ?: "default"
        val isDevFlag = o.optBoolean("is_dev", false)
        val isTesterFlag = o.optBoolean("is_tester", false)
        val formBadgeVal = o.optString("form_badge", "").takeIf { it != "null" }.orEmpty()
        val appVer = o.optString("app_version", "").takeIf { it != "null" }.orEmpty()
        return FriendProfile(
            id = o.optString("id"),
            friendCode = o.optString("friend_code"),
            displayName = o.optString("display_name", "Ученик"),
            schoolName = o.optString("school_name", ""),
            groupName = o.optString("group_name", ""),
            avatarUrl = avatar,
            formScore = o.optInt("form_score", 0),
            form14dScore = o.optInt("form_14d_score", 0),
            hwPct = o.optInt("hw_pct", 0),
            overallAvg = avgVal,
            updatedAt = o.optString("updated_at", ""),
            profileBg = bg,
            profileIcon = icon,
            profileEmoji = emoji,
            profileEffect = effect,
            profileFrame = frame,
            isDev = isDevFlag,
            isTester = isTesterFlag,
            profileFormBadge = formBadgeVal,
            appVersion = appVer
        )
    }

    private fun enc(v: String): String = URLEncoder.encode(v, "UTF-8")

    private fun compressAvatarJpeg(src: Bitmap): ByteArray {
        val size = 192
        val side = min(src.width, src.height)
        val x0 = (src.width - side) / 2
        val y0 = (src.height - side) / 2
        val square = Bitmap.createBitmap(src, x0, y0, side, side)
        val scaled = if (side != size) Bitmap.createScaledBitmap(square, size, size, true) else square
        val bos = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 78, bos)
        return bos.toByteArray()
    }

    // Автозагрузка текущей локальной аватарки в бакет avatars (только если она изменилась)
    private fun uploadAvatarIfNeededBlocking(context: Context, uid: String, token: String): String? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val cachedUrl = prefs.getString(KEY_AVATAR_URL, null)
        val bmp = try { ProfileAvatarHelper.loadBitmap(context) } catch (_: Throwable) { null }
        if (bmp == null) return cachedUrl

        return try {
            val bytes = compressAvatarJpeg(bmp)
            val hash = "${bytes.size}_${bytes.contentHashCode()}"
            val savedHash = prefs.getString(KEY_AVATAR_HASH, null)
            if (hash == savedHash && !cachedUrl.isNullOrBlank()) {
                return cachedUrl
            }
            val resp = request(
                method = "POST",
                urlStr = "${baseUrl()}/storage/v1/object/avatars/$uid.jpg",
                bearerToken = token,
                rawBytes = bytes,
                contentType = "image/jpeg",
                extraHeaders = mapOf("x-upsert" to "true")
            )
            if (resp.code in 200..299) {
                val url = "${baseUrl()}/storage/v1/object/public/avatars/$uid.jpg?v=${System.currentTimeMillis() / 1000L}"
                prefs.edit().putString(KEY_AVATAR_HASH, hash).putString(KEY_AVATAR_URL, url).apply()
                avatarCache.put(url, bmp)
                url
            } else {
                cachedUrl
            }
        } catch (_: Throwable) {
            cachedUrl
        }
    }

    fun invalidateAvatarCache(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .remove(KEY_AVATAR_HASH).apply()
    }

    private fun downloadAvatarBytesWithResume(url: String): ByteArray? {
        val bos = ByteArrayOutputStream()
        var totalLen = -1L

        for (step in 0 until 12) {
            val offset = bos.size().toLong()
            if (totalLen > 0L && offset >= totalLen) break

            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                if (this is HttpsURLConnection) {
                    sslSocketFactory = activeSslFactory
                }
                useCaches = false
                connectTimeout = 5_000
                readTimeout = 4_000
                setRequestProperty("Connection", "close")
                setRequestProperty("Accept-Encoding", "identity")
                val end = if (totalLen > 0L) min(totalLen - 1L, offset + 3071L) else offset + 3071L
                setRequestProperty("Range", "bytes=$offset-$end")
            }

            var streamEndedCleanly = false
            try {
                val code = conn.responseCode
                if (code == 416 && bos.size() > 0) break
                if (code !in 200..299) {
                    rotateSslFactory()
                    continue
                }

                val cr = conn.getHeaderField("Content-Range")
                if (!cr.isNullOrBlank()) {
                    val slash = cr.lastIndexOf('/')
                    if (slash >= 0) {
                        val parsedTotal = cr.substring(slash + 1).trim().toLongOrNull()
                        if (parsedTotal != null && parsedTotal > 0L) totalLen = parsedTotal
                    }
                }
                val chunkLen = conn.getHeaderField("Content-Length")?.trim()?.toLongOrNull() ?: -1L
                if (totalLen <= 0L && offset == 0L && code == 200 && chunkLen > 0L) {
                    totalLen = chunkLen
                }

                if (offset > 0L && code == 200) {
                    bos.reset()
                }

                val inp = conn.inputStream
                val buf = ByteArray(2048)
                var stepBytes = 0L
                try {
                    while (chunkLen <= 0L || stepBytes < chunkLen) {
                        val n = inp.read(buf)
                        if (n < 0) {
                            streamEndedCleanly = true
                            break
                        }
                        if (n > 0) {
                            bos.write(buf, 0, n)
                            stepBytes += n
                        }
                    }
                    if (chunkLen > 0L && stepBytes >= chunkLen) {
                        streamEndedCleanly = true
                    }
                } catch (_: IOException) {
                    rotateSslFactory()
                } finally {
                    runCatching { inp.close() }
                }

                if (totalLen > 0L && bos.size().toLong() >= totalLen) break
                if (totalLen <= 0L && streamEndedCleanly && bos.size() > 0) break
                if (!streamEndedCleanly) rotateSslFactory()
            } catch (_: Throwable) {
                rotateSslFactory()
            } finally {
                conn.disconnect()
            }
        }

        val out = bos.toByteArray()
        return if (out.isNotEmpty() && (totalLen <= 0L || out.size.toLong() >= totalLen)) out else null
    }

    fun loadAvatarBitmapAsync(url: String?, onLoaded: (Bitmap) -> Unit) {
        if (url.isNullOrBlank()) return
        avatarCache.get(url)?.let { onLoaded(it); return }
        val shouldStart = synchronized(avatarLoadLock) {
            val list = pendingAvatarCallbacks[url]
            if (list != null) {
                list.add(onLoaded)
                false
            } else {
                pendingAvatarCallbacks[url] = mutableListOf(onLoaded)
                true
            }
        }
        if (!shouldStart) return

        imageExecutor.execute {
            val bmp = try {
                val diskFile = avatarDiskFile(url)
                val cachedBytes = if (diskFile != null && diskFile.exists() && diskFile.length() > 0L) {
                    runCatching { diskFile.readBytes() }.getOrNull()
                } else null

                val decodedFromDisk = if (cachedBytes != null && cachedBytes.isNotEmpty()) {
                    BitmapFactory.decodeByteArray(cachedBytes, 0, cachedBytes.size)
                } else null

                if (decodedFromDisk != null) {
                    decodedFromDisk
                } else {
                    val freshBytes = downloadAvatarBytesWithResume(url)
                    if (freshBytes != null && freshBytes.isNotEmpty()) {
                        val decoded = BitmapFactory.decodeByteArray(freshBytes, 0, freshBytes.size)
                        if (decoded != null && diskFile != null) {
                            runCatching { diskFile.writeBytes(freshBytes) }
                        }
                        decoded
                    } else null
                }
            } catch (_: Throwable) {
                null
            }
            if (bmp != null) avatarCache.put(url, bmp)
            val callbacks = synchronized(avatarLoadLock) {
                pendingAvatarCallbacks.remove(url) ?: emptyList()
            }
            val loaded = bmp
            if (loaded != null && callbacks.isNotEmpty()) {
                mainHandler.post { callbacks.forEach { it(loaded) } }
            }
        }
    }

    private fun upsertMyProfileBlocking(context: Context, sync: MyProfileSyncData): FriendProfile {
        val (uid, token) = ensureSessionBlocking(context)
        val code = getOrCreateFriendCode(context)
        val avatarUrl = uploadAvatarIfNeededBlocking(context, uid, token)
        val style = ProfileStyleStore.get(context)
        val score = sync.formScore.coerceIn(0, 100)
        ProfileStyleStore.saveLastFormScore(context, score)
        val effectiveBadge = ProfileStyleCatalog.resolveActiveFormBadge(style.formBadgeId, score)?.id ?: ""
        val appVer = getAppVersionName(context)

        fun buildPayload(includeStyle: Boolean, includeExtras: Boolean) = JSONObject().apply {
            put("id", uid)
            put("friend_code", code)
            put("display_name", sync.displayName.ifBlank { "Ученик" }.take(60))
            put("school_name", sync.schoolName.take(120))
            put("group_name", sync.groupName.take(30))
            put("form_score", score)
            put("form_14d_score", sync.form14dScore.coerceIn(0, 100))
            put("hw_pct", sync.hwPct.coerceIn(0, 100))
            put("show_avg", true)
            put("updated_at", Instant.now().toString())
            if (sync.overallAvg != null) put("overall_avg", sync.overallAvg)
            else put("overall_avg", JSONObject.NULL)
            if (!avatarUrl.isNullOrBlank()) put("avatar_url", avatarUrl)
            if (includeStyle) {
                put("profile_bg", style.bgId)
                put("profile_icon", style.patternId)
                put("profile_emoji", style.cornerEmoji)
                put("profile_effect", style.effectId)
                put("profile_frame", style.frameId)
            }
            if (includeExtras) {
                put("form_badge", effectiveBadge)
                if (appVer.isNotBlank()) put("app_version", appVer)
            }
        }

        var resp = request(
            method = "POST",
            urlStr = "${baseUrl()}/rest/v1/profiles?on_conflict=id",
            bearerToken = token,
            jsonBody = buildPayload(includeStyle = true, includeExtras = true).toString(),
            extraHeaders = mapOf("Prefer" to "resolution=merge-duplicates,return=representation")
        )

        if (resp.code == 400 && (resp.body.contains("form_badge", ignoreCase = true) || resp.body.contains("app_version", ignoreCase = true))) {
            resp = request(
                method = "POST",
                urlStr = "${baseUrl()}/rest/v1/profiles?on_conflict=id",
                bearerToken = token,
                jsonBody = buildPayload(includeStyle = true, includeExtras = false).toString(),
                extraHeaders = mapOf("Prefer" to "resolution=merge-duplicates,return=representation")
            )
        }

        if (resp.code == 400 && resp.body.contains("profile_frame", ignoreCase = true)) {
            val noFramePayload = buildPayload(includeStyle = true, includeExtras = false).apply { remove("profile_frame") }.toString()
            resp = request(
                method = "POST",
                urlStr = "${baseUrl()}/rest/v1/profiles?on_conflict=id",
                bearerToken = token,
                jsonBody = noFramePayload,
                extraHeaders = mapOf("Prefer" to "resolution=merge-duplicates,return=representation")
            )
        }

        if (resp.code == 400 && resp.body.contains("profile_", ignoreCase = true)) {
            resp = request(
                method = "POST",
                urlStr = "${baseUrl()}/rest/v1/profiles?on_conflict=id",
                bearerToken = token,
                jsonBody = buildPayload(includeStyle = false, includeExtras = false).toString(),
                extraHeaders = mapOf("Prefer" to "resolution=merge-duplicates,return=representation")
            )
        }
        if (resp.code !in 200..299) {
            throw IllegalStateException(parseErrorMessage(resp.body, "Не удалось обновить профиль (${resp.code})"))
        }
        val arr = JSONArray(resp.body)
        if (arr.length() == 0) throw IllegalStateException("Пустой ответ от Supabase")
        val parsedMe = parseProfile(arr.getJSONObject(0))
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_DEV_BADGE_VISIBLE, parsedMe.isDev)
            .apply()
        return parsedMe
    }

    fun updateLocalStyleInCaches(context: Context, style: ProfileAppearance) {
        val appCtx = context.applicationContext
        getCachedFriends(appCtx)?.let { cur ->
            val updatedMe = cur.myProfile?.copy(
                profileBg = style.bgId,
                profileIcon = style.patternId,
                profileEmoji = style.cornerEmoji,
                profileEffect = style.effectId,
                profileFrame = style.frameId,
                profileFormBadge = style.formBadgeId
            )
            if (updatedMe != null) {
                saveFriendsCache(appCtx, cur.copy(myProfile = updatedMe), updateTimestamp = false)
            }
        }
        val prefs = appCtx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val rawClass = prefs.getString(KEY_CACHE_CLASS, null)
        if (memClass != null || rawClass != null) {
            val uid = getCachedUserId(appCtx)
            val current = memClass ?: try {
                val o = JSONObject(rawClass!!)
                val myId = o.optString("my_user_id", "")
                val arr = o.optJSONArray("classmates") ?: JSONArray()
                val mates = mutableListOf<FriendProfile>()
                for (i in 0 until arr.length()) mates.add(parseProfile(arr.getJSONObject(i)))
                ClassLoadResult(myId, mates)
            } catch (_: Throwable) {
                null
            }
            if (current != null && !uid.isNullOrBlank()) {
                val updatedMates = current.classmates.map { p ->
                    if (p.id == uid) p.copy(
                        profileBg = style.bgId,
                        profileIcon = style.patternId,
                        profileEmoji = style.cornerEmoji,
                        profileEffect = style.effectId,
                        profileFrame = style.frameId,
                        profileFormBadge = style.formBadgeId
                    ) else p
                }
                val newRes = current.copy(classmates = updatedMates)
                memClass = newRes
                try {
                    val o = JSONObject().apply {
                        put("my_user_id", newRes.myUserId)
                        put("classmates", JSONArray().apply { newRes.classmates.forEach { put(profileToJson(it)) } })
                    }
                    prefs.edit().putString(KEY_CACHE_CLASS, o.toString()).apply()
                } catch (_: Throwable) {
                }
            }
        }
    }

    fun syncMyStyleAsync(context: Context) {
        if (!SupabaseConfig.isConfigured()) return
        val appCtx = context.applicationContext
        val style = ProfileStyleStore.get(appCtx)
        val score = ProfileStyleStore.getEffectiveFormScore(appCtx)
        val effectiveBadge = ProfileStyleCatalog.resolveActiveFormBadge(style.formBadgeId, score)?.id ?: ""
        updateLocalStyleInCaches(appCtx, style.copy(formBadgeId = effectiveBadge))
        executor.execute {
            try {
                val (uid, token) = ensureSessionBlocking(appCtx)
                val appVer = getAppVersionName(appCtx)
                val bodyObj = JSONObject().apply {
                    put("profile_bg", style.bgId)
                    put("profile_icon", style.patternId)
                    put("profile_emoji", style.cornerEmoji)
                    put("profile_effect", style.effectId)
                    put("profile_frame", style.frameId)
                    put("form_badge", effectiveBadge)
                    if (appVer.isNotBlank()) put("app_version", appVer)
                }
                val resp = request(
                    method = "PATCH",
                    urlStr = "${baseUrl()}/rest/v1/profiles?id=eq.${enc(uid)}",
                    bearerToken = token,
                    jsonBody = bodyObj.toString(),
                    extraHeaders = mapOf("Prefer" to "return=minimal")
                )
                if (resp.code == 400) {
                    if (resp.body.contains("profile_frame", ignoreCase = true)) bodyObj.remove("profile_frame")
                    if (resp.body.contains("form_badge", ignoreCase = true)) bodyObj.remove("form_badge")
                    if (resp.body.contains("app_version", ignoreCase = true)) bodyObj.remove("app_version")
                    request(
                        method = "PATCH",
                        urlStr = "${baseUrl()}/rest/v1/profiles?id=eq.${enc(uid)}",
                        bearerToken = token,
                        jsonBody = bodyObj.toString(),
                        extraHeaders = mapOf("Prefer" to "return=minimal")
                    )
                }
            } catch (_: Throwable) {
            }
        }
    }

    private fun loadFriendsBlocking(context: Context, syncData: MyProfileSyncData?): FriendsLoadResult {
        val (uid, token) = ensureSessionBlocking(context)
        val myProfile: FriendProfile? = if (syncData != null) {
            upsertMyProfileBlocking(context, syncData)
        } else {
            val meResp = request(
                "GET",
                "${baseUrl()}/rest/v1/profiles?id=eq.${enc(uid)}&select=*",
                bearerToken = token
            )
            if (meResp.code in 200..299) {
                val arr = JSONArray(meResp.body)
                if (arr.length() > 0) parseProfile(arr.getJSONObject(0)) else null
            } else null
        }

        val fResp = request(
            "GET",
            "${baseUrl()}/rest/v1/friendships?or=(requester_id.eq.${enc(uid)},addressee_id.eq.${enc(uid)})&select=*",
            bearerToken = token
        )
        if (fResp.code !in 200..299) {
            throw IllegalStateException(parseErrorMessage(fResp.body, "Ошибка загрузки друзей (${fResp.code})"))
        }
        val rows = JSONArray(fResp.body)
        val otherIds = mutableSetOf<String>()
        data class RawEdge(val id: String, val req: String, val addr: String, val status: String)
        val edges = mutableListOf<RawEdge>()
        for (i in 0 until rows.length()) {
            val r = rows.getJSONObject(i)
            val req = r.optString("requester_id")
            val addr = r.optString("addressee_id")
            edges.add(RawEdge(r.optString("id"), req, addr, r.optString("status")))
            otherIds.add(if (req == uid) addr else req)
        }

        val profilesById = mutableMapOf<String, FriendProfile>()
        if (otherIds.isNotEmpty()) {
            val idList = otherIds.joinToString(",")
            val pResp = request(
                "GET",
                "${baseUrl()}/rest/v1/profiles?id=in.($idList)&select=*",
                bearerToken = token
            )
            if (pResp.code in 200..299) {
                val pArr = JSONArray(pResp.body)
                for (i in 0 until pArr.length()) {
                    val fp = parseProfile(pArr.getJSONObject(i))
                    profilesById[fp.id] = fp
                }
            }
        }

        val accepted = mutableListOf<FriendshipEntry>()
        val incoming = mutableListOf<FriendshipEntry>()
        val outgoing = mutableListOf<FriendshipEntry>()
        edges.forEach { e ->
            val otherId = if (e.req == uid) e.addr else e.req
            val profile = profilesById[otherId] ?: return@forEach
            val entry = FriendshipEntry(e.id, e.req, e.addr, e.status, profile)
            when {
                e.status == "accepted" -> accepted.add(entry)
                e.addr == uid -> incoming.add(entry)
                else -> outgoing.add(entry)
            }
        }
        accepted.sortByDescending { it.otherProfile.formScore }
        val result = FriendsLoadResult(uid, myProfile, accepted, incoming, outgoing)
        saveFriendsCache(context, result)
        return result
    }

    private fun loadClassBlocking(context: Context, syncData: MyProfileSyncData): ClassLoadResult {
        val (uid, token) = ensureSessionBlocking(context)
        val me = upsertMyProfileBlocking(context, syncData)
        val schoolEnc = enc(syncData.schoolName.take(120))
        val groupEnc = enc(syncData.groupName.take(30))

        val matesResp = request(
            "GET",
            "${baseUrl()}/rest/v1/profiles?school_name=eq.$schoolEnc&group_name=eq.$groupEnc&order=form_score.desc&select=*",
            bearerToken = token
        )
        if (matesResp.code !in 200..299) {
            throw IllegalStateException(parseErrorMessage(matesResp.body, "Ошибка загрузки класса (${matesResp.code})"))
        }
        val matesArr = JSONArray(matesResp.body)
        val mates = mutableListOf<FriendProfile>()
        for (i in 0 until matesArr.length()) {
            mates.add(parseProfile(matesArr.getJSONObject(i)))
        }
        val merged = mates.filterNot { it.id == uid }.toMutableList().apply {
            add(me)
            sortByDescending { it.formScore }
        }
        val result = ClassLoadResult(uid, merged)
        saveClassCache(context, syncData, result)
        return result
    }

    // --- Публичные асинхронные методы ---

    fun checkIncomingInBackground(context: Context, force: Boolean = false, onCount: (Int) -> Unit) {
        if (!SupabaseConfig.isConfigured()) return
        val appCtx = context.applicationContext
        val prefs = appCtx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val last = prefs.getLong(KEY_LAST_BADGE_CHECK, 0L)
        if (!force && now - last < 3 * 60 * 1000L) return
        prefs.edit().putLong(KEY_LAST_BADGE_CHECK, now).apply()

        executor.execute {
            try {
                val (uid, token) = ensureSessionBlocking(appCtx)
                val resp = request(
                    "GET",
                    "${baseUrl()}/rest/v1/friendships?addressee_id=eq.${enc(uid)}&status=eq.pending&select=id",
                    bearerToken = token
                )
                if (resp.code in 200..299) {
                    val count = JSONArray(resp.body).length()
                    setIncomingCountHint(appCtx, count)
                    mainHandler.post { onCount(count) }
                }
            } catch (_: Throwable) {
            }
        }
    }



    private fun formatNetError(t: Throwable): String = when (t) {
        is java.net.SocketTimeoutException -> "Таймаут ответа сервера (проверь интернет или VPN)"
        is java.net.UnknownHostException -> "Сервер недоступен (проверь интернет, DNS или VPN)"
        is javax.net.ssl.SSLException -> "Ошибка SSL-соединения (проверь VPN или дату на телефоне)"
        is java.io.IOException -> "Ошибка сети: ${t.message?.take(120) ?: t.javaClass.simpleName}"
        else -> t.message?.takeIf { it.isNotBlank() }?.take(140) ?: t.javaClass.simpleName
    }

    fun loadAndSyncFriends(
        context: Context,
        syncData: MyProfileSyncData?,
        onSuccess: (FriendsLoadResult) -> Unit,
        onError: (String) -> Unit
    ) {
        val appCtx = context.applicationContext
        executor.execute {
            try {
                val res = loadFriendsBlocking(appCtx, syncData)
                mainHandler.post { onSuccess(res) }
            } catch (t: Throwable) {
                mainHandler.post { onError(formatNetError(t)) }
            }
        }
    }

    fun loadClass(
        context: Context,
        syncData: MyProfileSyncData,
        onSuccess: (ClassLoadResult) -> Unit,
        onError: (String) -> Unit
    ) {
        val appCtx = context.applicationContext
        executor.execute {
            try {
                val res = loadClassBlocking(appCtx, syncData)
                mainHandler.post { onSuccess(res) }
            } catch (t: Throwable) {
                mainHandler.post { onError(formatNetError(t)) }
            }
        }
    }


    fun sendRequestByCode(
        context: Context,
        rawCode: String,
        syncData: MyProfileSyncData?,
        onSuccess: (FriendshipEntry) -> Unit,
        onError: (String) -> Unit
    ) {
        val normalized = rawCode.trim().uppercase().replace(" ", "")
        if (normalized.length < 6) {
            onError("Введи код вида ABC-123")
            return
        }
        val formatted = if (!normalized.contains("-") && normalized.length == 6) {
            "${normalized.substring(0, 3)}-${normalized.substring(3, 6)}"
        } else normalized

        val appCtx = context.applicationContext
        executor.execute {
            try {
                val (uid, token) = ensureSessionBlocking(appCtx)
                if (syncData != null) upsertMyProfileBlocking(appCtx, syncData)

                val findResp = request(
                    "GET",
                    "${baseUrl()}/rest/v1/profiles?friend_code=eq.${enc(formatted)}&select=*",
                    bearerToken = token
                )
                if (findResp.code !in 200..299) {
                    throw IllegalStateException(parseErrorMessage(findResp.body, "Ошибка поиска (${findResp.code})"))
                }
                val found = JSONArray(findResp.body)
                if (found.length() == 0) {
                    throw IllegalStateException("Код $formatted не найден")
                }
                val target = parseProfile(found.getJSONObject(0))
                if (target.id == uid) {
                    throw IllegalStateException("Это твой собственный код")
                }

                val createResp = request(
                    "POST",
                    "${baseUrl()}/rest/v1/friendships",
                    bearerToken = token,
                    jsonBody = JSONObject()
                        .put("requester_id", uid)
                        .put("addressee_id", target.id)
                        .put("status", "pending")
                        .toString(),
                    extraHeaders = mapOf("Prefer" to "return=representation")
                )
                if (createResp.code !in 200..299) {
                    val msg = if (createResp.code == 409) "Заявка уже отправлена или вы уже друзья"
                    else parseErrorMessage(createResp.body, "Не удалось отправить заявку (${createResp.code})")
                    throw IllegalStateException(msg)
                }

                var createdId = ""
                try {
                    val arr = JSONArray(createResp.body)
                    if (arr.length() > 0) createdId = arr.getJSONObject(0).optString("id", "")
                } catch (_: Throwable) {
                }

                val entry = FriendshipEntry(
                    friendshipId = createdId,
                    requesterId = uid,
                    addresseeId = target.id,
                    status = "pending",
                    otherProfile = target
                )

                // Сразу дописываем в локальный кэш, чтобы не перезагружать весь экран
                getCachedFriends(appCtx)?.let { cur ->
                    if (cur.outgoing.none { it.otherProfile.id == target.id }) {
                        saveFriendsCache(
                            appCtx,
                            cur.copy(outgoing = cur.outgoing + entry),
                            updateTimestamp = false
                        )
                    }
                }

                mainHandler.post { onSuccess(entry) }
            } catch (t: Throwable) {
                mainHandler.post { onError(t.message ?: "Ошибка сети") }
            }
        }
    }

    fun acceptRequest(
        context: Context,
        friendshipId: String,
        onDone: () -> Unit,
        onError: (String) -> Unit
    ) {
        val appCtx = context.applicationContext
        executor.execute {
            try {
                val (_, token) = ensureSessionBlocking(appCtx)
                val resp = request(
                    "PATCH",
                    "${baseUrl()}/rest/v1/friendships?id=eq.${enc(friendshipId)}",
                    bearerToken = token,
                    jsonBody = JSONObject().put("status", "accepted").toString(),
                    extraHeaders = mapOf("Prefer" to "return=minimal")
                )
                if (resp.code !in 200..299) {
                    throw IllegalStateException(parseErrorMessage(resp.body, "Не удалось принять заявку"))
                }
                mainHandler.post { onDone() }
            } catch (t: Throwable) {
                mainHandler.post { onError(t.message ?: "Ошибка сети") }
            }
        }
    }

    fun deleteFriendship(
        context: Context,
        friendshipId: String,
        onDone: () -> Unit,
        onError: (String) -> Unit
    ) {
        val appCtx = context.applicationContext
        executor.execute {
            try {
                val (_, token) = ensureSessionBlocking(appCtx)
                val resp = request(
                    "DELETE",
                    "${baseUrl()}/rest/v1/friendships?id=eq.${enc(friendshipId)}",
                    bearerToken = token
                )
                if (resp.code !in 200..299) {
                    throw IllegalStateException(parseErrorMessage(resp.body, "Не удалось удалить запись"))
                }
                mainHandler.post { onDone() }
            } catch (t: Throwable) {
                mainHandler.post { onError(t.message ?: "Ошибка сети") }
            }
        }
    }

    private fun updateTesterInLocalCaches(context: Context, targetId: String, isTester: Boolean) {
        val appCtx = context.applicationContext
        getCachedFriends(appCtx)?.let { cur ->
            val updated = cur.copy(
                myProfile = cur.myProfile?.let { if (it.id == targetId) it.copy(isTester = isTester) else it },
                friends = cur.friends.map { e ->
                    if (e.otherProfile.id == targetId) e.copy(otherProfile = e.otherProfile.copy(isTester = isTester)) else e
                },
                incoming = cur.incoming.map { e ->
                    if (e.otherProfile.id == targetId) e.copy(otherProfile = e.otherProfile.copy(isTester = isTester)) else e
                },
                outgoing = cur.outgoing.map { e ->
                    if (e.otherProfile.id == targetId) e.copy(otherProfile = e.otherProfile.copy(isTester = isTester)) else e
                }
            )
            saveFriendsCache(appCtx, updated, updateTimestamp = false)
        }
        val prefs = appCtx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val rawClass = prefs.getString(KEY_CACHE_CLASS, null)
        val currentCls = memClass ?: rawClass?.let {
            try {
                val o = JSONObject(it)
                val myId = o.optString("my_user_id", "")
                val arr = o.optJSONArray("classmates") ?: JSONArray()
                val mates = mutableListOf<FriendProfile>()
                for (i in 0 until arr.length()) mates.add(parseProfile(arr.getJSONObject(i)))
                ClassLoadResult(myId, mates)
            } catch (_: Throwable) { null }
        }
        if (currentCls != null) {
            val updatedCls = currentCls.copy(
                classmates = currentCls.classmates.map { if (it.id == targetId) it.copy(isTester = isTester) else it }
            )
            memClass = updatedCls
            try {
                val o = JSONObject().apply {
                    put("my_user_id", updatedCls.myUserId)
                    put("classmates", JSONArray().apply { updatedCls.classmates.forEach { put(profileToJson(it)) } })
                }
                prefs.edit().putString(KEY_CACHE_CLASS, o.toString()).apply()
            } catch (_: Throwable) {
            }
        }
    }

    fun loadDevDashboard(
        context: Context,
        onSuccess: (DevDashboardData) -> Unit,
        onError: (String) -> Unit
    ) {
        val appCtx = context.applicationContext
        executor.execute {
            try {
                val (_, token) = ensureSessionBlocking(appCtx)
                val resp = request(
                    method = "POST",
                    urlStr = "${baseUrl()}/rest/v1/rpc/dev_get_dashboard",
                    bearerToken = token,
                    jsonBody = "{}"
                )
                if (resp.code !in 200..299) {
                    throw IllegalStateException(
                        parseErrorMessage(
                            resp.body,
                            "Нет доступа к DEV-панели (${resp.code})"
                        )
                    )
                }
                val root = JSONObject(resp.body)
                val classesArr = root.optJSONArray("classes") ?: JSONArray()
                val classes = buildList {
                    for (i in 0 until classesArr.length()) {
                        val c = classesArr.getJSONObject(i)
                        add(
                            DevGroupStat(
                                schoolName = c.optString("school_name", ""),
                                groupName = c.optString("group_name", ""),
                                count = c.optInt("count", 0)
                            )
                        )
                    }
                }
                val versArr = root.optJSONArray("versions") ?: JSONArray()
                val versions = buildList {
                    for (i in 0 until versArr.length()) {
                        val v = versArr.getJSONObject(i)
                        add(
                            DevVersionStat(
                                appVersion = v.optString("app_version", "неизв."),
                                count = v.optInt("count", 0)
                            )
                        )
                    }
                }
                val usersArr = root.optJSONArray("users") ?: JSONArray()
                val users = buildList {
                    for (i in 0 until usersArr.length()) {
                        val u = usersArr.getJSONObject(i)
                        val avg = if (!u.isNull("overall_avg")) u.optDouble("overall_avg") else null
                        add(
                            DevUserEntry(
                                id = u.optString("id"),
                                friendCode = u.optString("friend_code"),
                                displayName = u.optString("display_name", "Ученик"),
                                schoolName = u.optString("school_name", ""),
                                groupName = u.optString("group_name", ""),
                                formScore = u.optInt("form_score", 0),
                                hwPct = u.optInt("hw_pct", 0),
                                overallAvg = avg,
                                isDev = u.optBoolean("is_dev", false),
                                isTester = u.optBoolean("is_tester", false),
                                formBadge = u.optString("form_badge", "").takeIf { it != "null" }
                                    .orEmpty(),
                                appVersion = u.optString("app_version", "").takeIf { it != "null" }
                                    .orEmpty(),
                                updatedAt = u.optString("updated_at", "")
                            )
                        )
                    }
                }
                val data = DevDashboardData(
                    totalUsers = root.optInt("total_users", users.size),
                    active24h = root.optInt("active_24h", 0),
                    active7d = root.optInt("active_7d", 0),
                    testersCount = root.optInt("testers_count", users.count { it.isTester }),
                    classes = classes,
                    versions = versions,
                    users = users
                )
                mainHandler.post { onSuccess(data) }
            } catch (t: Throwable) {
                mainHandler.post { onError(formatNetError(t)) }
            }
        }
    }

    fun setUserTester(
        context: Context,
        targetId: String,
        grant: Boolean,
        onDone: () -> Unit,
        onError: (String) -> Unit
    ) {
        val appCtx = context.applicationContext
        executor.execute {
            try {
                val (_, token) = ensureSessionBlocking(appCtx)
                val resp = request(
                    method = "POST",
                    urlStr = "${baseUrl()}/rest/v1/rpc/dev_set_tester",
                    bearerToken = token,
                    jsonBody = JSONObject()
                        .put("target_id", targetId)
                        .put("p_grant", grant)
                        .toString()
                )
                if (resp.code !in 200..299) {
                    throw IllegalStateException(parseErrorMessage(resp.body, "Не удалось обновить TESTER (${resp.code})"))
                }
                updateTesterInLocalCaches(appCtx, targetId, grant)
                mainHandler.post { onDone() }
            } catch (t: Throwable) {
                mainHandler.post { onError(t.message ?: "Ошибка сети") }
            }
        }
    }

    private fun updateDevInLocalCaches(context: Context, targetId: String, isDev: Boolean) {
        val appCtx = context.applicationContext
        appCtx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_DEV_BADGE_VISIBLE, isDev)
            .apply()
        getCachedFriends(appCtx)?.let { cur ->
            val updated = cur.copy(
                myProfile = cur.myProfile?.let {
                    if (it.id == targetId || it.id == cur.myUserId) it.copy(isDev = isDev) else it
                },
                friends = cur.friends.map { e ->
                    if (e.otherProfile.id == targetId) e.copy(otherProfile = e.otherProfile.copy(isDev = isDev)) else e
                },
                incoming = cur.incoming.map { e ->
                    if (e.otherProfile.id == targetId) e.copy(otherProfile = e.otherProfile.copy(isDev = isDev)) else e
                },
                outgoing = cur.outgoing.map { e ->
                    if (e.otherProfile.id == targetId) e.copy(otherProfile = e.otherProfile.copy(isDev = isDev)) else e
                }
            )
            saveFriendsCache(appCtx, updated, updateTimestamp = false)
        }
        val prefs = appCtx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val rawClass = prefs.getString(KEY_CACHE_CLASS, null)
        val currentCls = memClass ?: rawClass?.let {
            try {
                val o = JSONObject(it)
                val myId = o.optString("my_user_id", "")
                val arr = o.optJSONArray("classmates") ?: JSONArray()
                val mates = mutableListOf<FriendProfile>()
                for (i in 0 until arr.length()) mates.add(parseProfile(arr.getJSONObject(i)))
                ClassLoadResult(myId, mates)
            } catch (_: Throwable) { null }
        }
        if (currentCls != null) {
            val updatedCls = currentCls.copy(
                classmates = currentCls.classmates.map {
                    if (it.id == targetId || it.id == currentCls.myUserId) it.copy(isDev = isDev) else it
                }
            )
            memClass = updatedCls
            try {
                val o = JSONObject().apply {
                    put("my_user_id", updatedCls.myUserId)
                    put("classmates", JSONArray().apply { updatedCls.classmates.forEach { put(profileToJson(it)) } })
                }
                prefs.edit().putString(KEY_CACHE_CLASS, o.toString()).apply()
            } catch (_: Throwable) {
            }
        }
    }

    fun setMyDevBadge(
        context: Context,
        grant: Boolean,
        onDone: () -> Unit,
        onError: (String) -> Unit
    ) {
        val appCtx = context.applicationContext
        executor.execute {
            try {
                val (uid, token) = ensureSessionBlocking(appCtx)
                val resp = request(
                    method = "POST",
                    urlStr = "${baseUrl()}/rest/v1/rpc/dev_set_self_dev",
                    bearerToken = token,
                    jsonBody = JSONObject()
                        .put("p_grant", grant)
                        .toString()
                )
                if (resp.code !in 200..299) {
                    throw IllegalStateException(parseErrorMessage(resp.body, "Не удалось обновить значок DEV (${resp.code})"))
                }
                updateDevInLocalCaches(appCtx, uid, grant)
                mainHandler.post { onDone() }
            } catch (t: Throwable) {
                mainHandler.post { onError(t.message ?: "Ошибка сети") }
            }
        }
    }

    fun claimDevWithSecret(
        context: Context,
        secret: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val clean = secret.trim()
        if (clean.isEmpty()) {
            onError("Введи пароль")
            return
        }
        val appCtx = context.applicationContext
        executor.execute {
            try {
                val (_, token) = ensureSessionBlocking(appCtx)
                val resp = request(
                    method = "POST",
                    urlStr = "${baseUrl()}/rest/v1/rpc/dev_claim_with_secret",
                    bearerToken = token,
                    jsonBody = JSONObject().put("p_secret", clean).toString()
                )
                if (resp.code !in 200..299) {
                    throw IllegalStateException(parseErrorMessage(resp.body, "Не удалось восстановить DEV (${resp.code})"))
                }
                val data = JSONObject(resp.body)
                val restoredCode = data.optString("friend_code", DEV_FRIEND_CODE).ifBlank { DEV_FRIEND_CODE }
                val prefs = appCtx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                prefs.edit()
                    .putString(KEY_FRIEND_CODE, restoredCode)
                    .putBoolean(KEY_DEV_BADGE_VISIBLE, true)
                    .remove(KEY_CACHE_FRIENDS)
                    .remove(KEY_CACHE_FRIENDS_AT)
                    .remove(KEY_CACHE_CLASS)
                    .remove(KEY_CACHE_CLASS_AT)
                    .apply()
                memFriends = null
                memFriendsAtMs = 0L
                memClass = null
                memClassAtMs = 0L

                val curStyle = ProfileStyleStore.get(appCtx)
                ProfileStyleStore.save(
                    appCtx,
                    curStyle.copy(
                        bgId = data.optString("profile_bg", curStyle.bgId).ifBlank { "default" },
                        patternId = data.optString("profile_icon", curStyle.patternId).ifBlank { "none" },
                        cornerEmoji = data.optString("profile_emoji", curStyle.cornerEmoji),
                        effectId = data.optString("profile_effect", curStyle.effectId).ifBlank { "none" },
                        frameId = data.optString("profile_frame", curStyle.frameId).ifBlank { "default" },
                        formBadgeId = data.optString("form_badge", curStyle.formBadgeId)
                    )
                )

                mainHandler.post { onSuccess() }
            } catch (t: Throwable) {
                mainHandler.post { onError(t.message ?: "Ошибка сети") }
            }
        }
    }
}

// =============================================================================
// КРУГЛАЯ АВАТАРКА (фото из Storage или инициалы)
// =============================================================================
class FriendAvatarView(
    context: Context,
    private val displayName: String,
    private val sizeDp: Int
) : View(context) {
    private var bmp: Bitmap? = null
    private val srcRect = Rect()
    private val dstRect = RectF()
    private val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    private val palette = listOf("#2563EB", "#7C3AED", "#059669", "#D97706", "#0284C7", "#DB2777")
    private val bgColor = Color.parseColor(palette[abs(displayName.hashCode()) % palette.size])
    private val initials = ProfileAvatarHelper.extractInitials(displayName)

    init {
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                val side = min(view.width, view.height)
                if (side > 0) {
                    val left = (view.width - side) / 2
                    val top = (view.height - side) / 2
                    outline.setOval(left, top, left + side, top + side)
                }
            }
        }
        clipToOutline = true
    }

    fun setBitmap(bitmap: Bitmap?) {
        bmp = bitmap
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        invalidateOutline()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val px = (sizeDp * resources.displayMetrics.density).toInt()
        setMeasuredDimension(px, px)
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val cx = w / 2f
        val cy = h / 2f
        val r = min(w, h) / 2f
        val b = bmp
        if (b != null && b.width > 0 && b.height > 0) {
            val side = min(b.width, b.height)
            val x0 = (b.width - side) / 2
            val y0 = (b.height - side) / 2
            srcRect.set(x0, y0, x0 + side, y0 + side)
            dstRect.set(cx - r, cy - r, cx + r, cy + r)
            canvas.drawBitmap(b, srcRect, dstRect, bmpPaint)
        } else {
            bgPaint.color = bgColor
            canvas.drawCircle(cx, cy, r, bgPaint)
            textPaint.textSize = r * 0.78f
            val fm = textPaint.fontMetrics
            canvas.drawText(initials, cx, cy - (fm.ascent + fm.descent) / 2f, textPaint)
        }
    }
}

// =============================================================================
// UI ЭКРАНА «ДРУЗЬЯ | КЛАСС» (локальный кэш + бесшовное обновление + профили)
// =============================================================================

class ProfileBannerCanvasView(
    context: Context,
    initialStyle: ProfileAppearance = ProfileAppearance(),
    private val cornerRadiusDp: Int = 18
) : View(context) {

    private var style: ProfileAppearance = initialStyle
    private var phase: Float = 0f
    private var animator: ValueAnimator? = null

    private val clipPath = Path()
    private val clipRect = RectF()
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val patternPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val patternStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fxPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fxStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val cornerPath = Path()
    private val cornerArcRect = RectF()
    private val gradMatrix = Matrix()
    private var cachedDashDensity = -1f
    private var cachedDashEffect: DashPathEffect? = null
    private val shapePath = Path()

    private var shadersDirty = true
    private var patternDirty = true
    private var cachedW = 0
    private var cachedH = 0
    private var cachedStartColor = 0
    private var cachedEndColor = 0
    private var cachedBorderColor = 0
    private var cachedAccentColor = 0
    private var cachedBgShader: LinearGradient? = null
    private var cachedNeonShader: LinearGradient? = null
    private var cachedGoldShader: LinearGradient? = null
    private var cachedRainbowShader: SweepGradient? = null
    private var patternBitmap: Bitmap? = null
    private val auroraStops = floatArrayOf(0f, 0.48f, 1f)
    private val auroraBandStops = floatArrayOf(0f, 0.22f, 0.52f, 0.78f, 1f)
    private val neonStops = floatArrayOf(0f, 0.5f, 1f)


    private data class ParticleSeed(
        val xFrac: Float,
        val yFrac: Float,
        val speed: Float,
        val sizeDp: Float,
        val phaseOffset: Float,
        val drift: Float
    )

    private val seeds: List<ParticleSeed> = List(24) { i ->
        val h1 = ((i * 73 + 19) % 100) / 100f
        val h2 = ((i * 41 + 53) % 100) / 100f
        val h3 = ((i * 29 + 7) % 100) / 100f
        ParticleSeed(
            xFrac = 0.04f + h1 * 0.92f,
            yFrac = h2,
            speed = 0.7f + (i % 4) * 0.35f,
            sizeDp = 1.6f + (i % 5) * 0.75f,
            phaseOffset = h3,
            drift = ((i % 2) * 2 - 1) * (4f + (i % 4) * 2f)
        )
    }

    fun updateStyle(newStyle: ProfileAppearance) {
        if (style.bgId != newStyle.bgId || style.patternId != newStyle.patternId) {
            patternDirty = true
        }
        if (style.bgId != newStyle.bgId || style.frameId != newStyle.frameId) {
            shadersDirty = true
        }
        style = newStyle
        syncAnimator()
        invalidate()
    }

    private fun syncAnimator() {
        val needAnim = (style.effectId != "none" || style.frameId == "rainbow") &&
                isAttachedToWindow && windowVisibility == View.VISIBLE && isShown
        if (needAnim) {
            if (animator == null) {
                animator = ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = 12_000L
                    repeatCount = ValueAnimator.INFINITE
                    repeatMode = ValueAnimator.RESTART
                    interpolator = LinearInterpolator()
                    addUpdateListener {
                        phase = it.animatedValue as Float
                        invalidate()
                    }
                    start()
                }
            } else if (animator?.isRunning == false) {
                animator?.start()
            }
        } else {
            animator?.cancel()
            animator = null
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w != oldw || h != oldh) {
            cachedW = w
            cachedH = h
            shadersDirty = true
            patternDirty = true
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        syncAnimator()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        syncAnimator()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        syncAnimator()
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        animator = null
        patternBitmap?.recycle()
        patternBitmap = null
        patternDirty = true
        super.onDetachedFromWindow()
    }

    private fun ensureStaticCaches(w: Float, h: Float, d: Float, preset: ProfileBgPreset) {
        if (shadersDirty || cachedW != width || cachedH != height) {
            cachedW = width
            cachedH = height
            cachedStartColor = Color.parseColor(preset.startHex)
            cachedEndColor = Color.parseColor(preset.endHex)
            cachedBorderColor = Color.parseColor(preset.borderHex)
            cachedAccentColor = Color.parseColor(preset.accentHex)
            cachedBgShader = LinearGradient(
                0f, 0f, w, h,
                cachedStartColor, cachedEndColor,
                Shader.TileMode.CLAMP
            )
            cachedNeonShader = LinearGradient(
                0f, 0f, w, h,
                intArrayOf(cachedAccentColor, Color.WHITE, cachedAccentColor),
                neonStops,
                Shader.TileMode.CLAMP
            )
            cachedGoldShader = LinearGradient(
                0f, 0f, w, h,
                intArrayOf(
                    Color.parseColor("#FDE68A"),
                    Color.parseColor("#F59E0B"),
                    Color.parseColor("#FEF9C3"),
                    Color.parseColor("#B45309"),
                    Color.parseColor("#FBBF24")
                ),
                null,
                Shader.TileMode.CLAMP
            )
            cachedRainbowShader = SweepGradient(
                w / 2f, h / 2f,
                intArrayOf(
                    Color.parseColor("#F43F5E"),
                    Color.parseColor("#F59E0B"),
                    Color.parseColor("#EAB308"),
                    Color.parseColor("#22C55E"),
                    Color.parseColor("#38BDF8"),
                    Color.parseColor("#A855F7"),
                    Color.parseColor("#F43F5E")
                ),
                null
            )
            shadersDirty = false
        }

        if (patternDirty) {
            patternBitmap?.recycle()
            patternBitmap = null
            if (style.patternId != "none" && width > 0 && height > 0) {
                val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                drawPatternGrid(Canvas(bmp), w, h, d, style.patternId, cachedAccentColor)
                patternBitmap = bmp
            }
            patternDirty = false
        }
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val d = resources.displayMetrics.density
        val radius = cornerRadiusDp * d
        val preset = ProfileStyleCatalog.bg(style.bgId)
        ensureStaticCaches(w, h, d, preset)
        val accentColor = cachedAccentColor

        clipRect.set(0f, 0f, w, h)
        clipPath.reset()
        clipPath.addRoundRect(clipRect, radius, radius, Path.Direction.CW)

        val save = canvas.save()
        canvas.clipPath(clipPath)

        bgPaint.shader = cachedBgShader
        canvas.drawRect(clipRect, bgPaint)

        when (style.effectId) {
            "aurora" -> drawAurora(canvas, w, h, d, accentColor)
            "pulse" -> {
                val ax = 46f * d
                val ay = 46f * d
                val maxR = max(w, h) * 0.85f
                repeat(2) { idx ->
                    val p = (phase * 3f + idx * 0.5f) % 1f
                    val rr = (18f * d) + p * maxR
                    val alpha = ((1f - p) * 72).toInt().coerceIn(0, 255)
                    fxStrokePaint.shader = null
                    fxStrokePaint.alpha = 255
                    fxStrokePaint.strokeWidth = (2.5f - p * 1.4f) * d
                    fxStrokePaint.color = Color.argb(alpha, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
                    canvas.drawCircle(ax, ay, rr, fxStrokePaint)
                }
            }
        }

        patternBitmap?.let { canvas.drawBitmap(it, 0f, 0f, null) }

        when (style.effectId) {
            "sparkles" -> drawSparkles(canvas, w, h, d, accentColor)
            "snow" -> drawSnow(canvas, w, h, d)
            "stars" -> drawStarfall(canvas, w, h, d, accentColor)
        }

        canvas.restoreToCount(save)

        drawCardFrame(canvas, w, h, d, radius, preset, accentColor)
    }

    private fun drawCardFrame(
        canvas: Canvas,
        w: Float,
        h: Float,
        d: Float,
        radius: Float,
        preset: ProfileBgPreset,
        accentColor: Int
    ) {
        borderPaint.shader = null
        borderPaint.pathEffect = null
        borderPaint.strokeCap = Paint.Cap.BUTT
        borderPaint.strokeJoin = Paint.Join.MITER
        haloPaint.shader = null
        haloPaint.pathEffect = null
        haloPaint.strokeCap = Paint.Cap.BUTT
        haloPaint.strokeJoin = Paint.Join.MITER

        val baseBorder = cachedBorderColor
        val rAcc = Color.red(accentColor)
        val gAcc = Color.green(accentColor)
        val bAcc = Color.blue(accentColor)

        when (style.frameId) {
            "glow" -> {
                val haloInset = 2.2f * d
                clipRect.set(haloInset, haloInset, w - haloInset, h - haloInset)
                val pulseBoost = if (style.effectId != "none") (0.5f + 0.5f * sin(phase * 2.0 * PI)).toFloat() else 0.7f
                haloPaint.strokeWidth = 4.4f * d
                haloPaint.color = Color.argb((45 + pulseBoost * 45).toInt().coerceIn(0, 255), rAcc, gAcc, bAcc)
                canvas.drawRoundRect(clipRect, (radius - haloInset).coerceAtLeast(2f), (radius - haloInset).coerceAtLeast(2f), haloPaint)

                val inset = 1.1f * d
                clipRect.set(inset, inset, w - inset, h - inset)
                borderPaint.strokeWidth = 1.9f * d
                borderPaint.color = Color.argb(235, rAcc, gAcc, bAcc)
                canvas.drawRoundRect(clipRect, (radius - inset).coerceAtLeast(2f), (radius - inset).coerceAtLeast(2f), borderPaint)
            }
            "neon" -> {
                val haloInset = 2.3f * d
                clipRect.set(haloInset, haloInset, w - haloInset, h - haloInset)
                haloPaint.strokeWidth = 4.6f * d
                haloPaint.color = Color.argb(72, rAcc, gAcc, bAcc)
                canvas.drawRoundRect(clipRect, (radius - haloInset).coerceAtLeast(2f), (radius - haloInset).coerceAtLeast(2f), haloPaint)

                val inset = 1.2f * d
                clipRect.set(inset, inset, w - inset, h - inset)
                borderPaint.strokeWidth = 2.2f * d
                borderPaint.shader = cachedNeonShader
                canvas.drawRoundRect(clipRect, (radius - inset).coerceAtLeast(2f), (radius - inset).coerceAtLeast(2f), borderPaint)
                borderPaint.shader = null
            }
            "gold" -> {
                val haloInset = 2.2f * d
                clipRect.set(haloInset, haloInset, w - haloInset, h - haloInset)
                haloPaint.strokeWidth = 4.0f * d
                haloPaint.color = Color.argb(58, 245, 158, 11)
                canvas.drawRoundRect(clipRect, (radius - haloInset).coerceAtLeast(2f), (radius - haloInset).coerceAtLeast(2f), haloPaint)

                val inset = 1.25f * d
                clipRect.set(inset, inset, w - inset, h - inset)
                borderPaint.strokeWidth = 2.3f * d
                borderPaint.shader = cachedGoldShader
                canvas.drawRoundRect(clipRect, (radius - inset).coerceAtLeast(2f), (radius - inset).coerceAtLeast(2f), borderPaint)
                borderPaint.shader = null
            }
            "rainbow" -> {
                val haloInset = 2.2f * d
                clipRect.set(haloInset, haloInset, w - haloInset, h - haloInset)
                haloPaint.strokeWidth = 4.2f * d
                haloPaint.color = Color.argb(46, 255, 255, 255)
                canvas.drawRoundRect(clipRect, (radius - haloInset).coerceAtLeast(2f), (radius - haloInset).coerceAtLeast(2f), haloPaint)

                val inset = 1.25f * d
                clipRect.set(inset, inset, w - inset, h - inset)
                borderPaint.strokeWidth = 2.3f * d

                val sweep = cachedRainbowShader
                if (sweep != null) {
                    gradMatrix.reset()
                    gradMatrix.setRotate(phase * 360f, w / 2f, h / 2f)
                    sweep.setLocalMatrix(gradMatrix)
                    borderPaint.shader = sweep
                }

                canvas.drawRoundRect(clipRect, (radius - inset).coerceAtLeast(2f), (radius - inset).coerceAtLeast(2f), borderPaint)
                borderPaint.shader = null
            }
            "double" -> {
                val outerInset = 0.9f * d
                clipRect.set(outerInset, outerInset, w - outerInset, h - outerInset)
                borderPaint.strokeWidth = 1.6f * d
                borderPaint.color = accentColor
                canvas.drawRoundRect(clipRect, (radius - outerInset).coerceAtLeast(2f), (radius - outerInset).coerceAtLeast(2f), borderPaint)

                val innerInset = 4.5f * d
                clipRect.set(innerInset, innerInset, w - innerInset, h - innerInset)
                borderPaint.strokeWidth = 1.0f * d
                borderPaint.color = Color.argb(145, 255, 255, 255)
                canvas.drawRoundRect(clipRect, (radius - innerInset).coerceAtLeast(2f), (radius - innerInset).coerceAtLeast(2f), borderPaint)
            }
            "dashed" -> {
                val baseInset = 0.7f * d
                clipRect.set(baseInset, baseInset, w - baseInset, h - baseInset)
                borderPaint.strokeWidth = 0.9f * d
                borderPaint.color = Color.argb(75, Color.red(baseBorder), Color.green(baseBorder), Color.blue(baseBorder))
                canvas.drawRoundRect(clipRect, (radius - baseInset).coerceAtLeast(2f), (radius - baseInset).coerceAtLeast(2f), borderPaint)

                if (cachedDashEffect == null || cachedDashDensity != d) {
                    cachedDashDensity = d
                    cachedDashEffect = DashPathEffect(floatArrayOf(8f * d, 5.5f * d), 0f)
                }
                val inset = 1.25f * d
                clipRect.set(inset, inset, w - inset, h - inset)
                borderPaint.strokeWidth = 2.0f * d
                borderPaint.strokeCap = Paint.Cap.ROUND
                borderPaint.pathEffect = cachedDashEffect
                borderPaint.color = accentColor
                canvas.drawRoundRect(clipRect, (radius - inset).coerceAtLeast(2f), (radius - inset).coerceAtLeast(2f), borderPaint)
                borderPaint.pathEffect = null
                borderPaint.strokeCap = Paint.Cap.BUTT
            }
            "corners" -> {
                val baseInset = 0.8f * d
                clipRect.set(baseInset, baseInset, w - baseInset, h - baseInset)
                borderPaint.strokeWidth = 0.9f * d
                borderPaint.color = Color.argb(135, Color.red(baseBorder), Color.green(baseBorder), Color.blue(baseBorder))
                canvas.drawRoundRect(clipRect, (radius - baseInset).coerceAtLeast(2f), (radius - baseInset).coerceAtLeast(2f), borderPaint)

                val inset = 1.6f * d
                val r = (radius - inset).coerceIn(4f * d, min(w, h) * 0.28f)
                val arm = 12f * d
                cornerPath.reset()
                cornerPath.moveTo(inset, inset + r + arm)
                cornerPath.lineTo(inset, inset + r)
                cornerArcRect.set(inset, inset, inset + r * 2f, inset + r * 2f)
                cornerPath.arcTo(cornerArcRect, 180f, 90f, false)
                cornerPath.lineTo(inset + r + arm, inset)

                cornerPath.moveTo(w - inset - r - arm, inset)
                cornerPath.lineTo(w - inset - r, inset)
                cornerArcRect.set(w - inset - r * 2f, inset, w - inset, inset + r * 2f)
                cornerPath.arcTo(cornerArcRect, 270f, 90f, false)
                cornerPath.lineTo(w - inset, inset + r + arm)

                cornerPath.moveTo(w - inset, h - inset - r - arm)
                cornerPath.lineTo(w - inset, h - inset - r)
                cornerArcRect.set(w - inset - r * 2f, h - inset - r * 2f, w - inset, h - inset)
                cornerPath.arcTo(cornerArcRect, 0f, 90f, false)
                cornerPath.lineTo(w - inset - r - arm, h - inset)

                cornerPath.moveTo(inset + r + arm, h - inset)
                cornerPath.lineTo(inset + r, h - inset)
                cornerArcRect.set(inset, h - inset - r * 2f, inset + r * 2f, h - inset)
                cornerPath.arcTo(cornerArcRect, 90f, 90f, false)
                cornerPath.lineTo(inset, h - inset - r - arm)

                haloPaint.strokeCap = Paint.Cap.ROUND
                haloPaint.strokeJoin = Paint.Join.ROUND
                haloPaint.strokeWidth = 4.6f * d
                haloPaint.color = Color.argb(68, rAcc, gAcc, bAcc)
                canvas.drawPath(cornerPath, haloPaint)

                borderPaint.strokeCap = Paint.Cap.ROUND
                borderPaint.strokeJoin = Paint.Join.ROUND
                borderPaint.strokeWidth = 2.5f * d
                borderPaint.color = accentColor
                canvas.drawPath(cornerPath, borderPaint)
                borderPaint.strokeCap = Paint.Cap.BUTT
                borderPaint.strokeJoin = Paint.Join.MITER
            }
            else -> {
                val halfStroke = (1.1f * d) / 2f
                clipRect.set(halfStroke, halfStroke, w - halfStroke, h - halfStroke)
                borderPaint.strokeWidth = 1.1f * d
                borderPaint.color = if (style.effectId == "aurora" || style.effectId == "pulse") {
                    val pulseBoost = (0.5f + 0.5f * sin(phase * 2.0 * PI)).toFloat()
                    val alpha = (170 + (pulseBoost * 75).toInt()).coerceIn(0, 255)
                    Color.argb(alpha, rAcc, gAcc, bAcc)
                } else {
                    baseBorder
                }
                canvas.drawRoundRect(clipRect, radius, radius, borderPaint)
            }
        }
    }
    
    private fun drawPatternGrid(canvas: Canvas, w: Float, h: Float, d: Float, patternId: String, accentColor: Int) {
        val stepX = 44f * d
        val stepY = 38f * d
        val iconSize = 11.5f * d
        patternPaint.color = Color.argb(26, 255, 255, 255)
        patternStrokePaint.color = Color.argb(34, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
        patternStrokePaint.strokeWidth = 1.35f * d

        var row = 0
        var y = 14f * d
        while (y < h + stepY) {
            var x = (if (row % 2 == 1) stepX * 0.5f else 0f) + 12f * d
            var col = 0
            while (x < w + stepX) {
                val angle = if ((row + col) % 2 == 0) -16f else 14f
                val s = canvas.save()
                canvas.translate(x, y)
                canvas.rotate(angle)
                drawSinglePatternGlyph(canvas, patternId, iconSize)
                canvas.restoreToCount(s)
                x += stepX
                col++
            }
            y += stepY
            row++
        }
    }

    private fun drawSinglePatternGlyph(canvas: Canvas, patternId: String, r: Float) {
        shapePath.reset()
        when (patternId) {
            "stars" -> {
                val inner = r * 0.34f
                shapePath.moveTo(0f, -r); shapePath.lineTo(inner, -inner); shapePath.lineTo(r, 0f)
                shapePath.lineTo(inner, inner); shapePath.lineTo(0f, r); shapePath.lineTo(-inner, inner)
                shapePath.lineTo(-r, 0f); shapePath.lineTo(-inner, -inner); shapePath.close()
                canvas.drawPath(shapePath, patternPaint)
            }
            "bolts" -> {
                shapePath.moveTo(r * 0.25f, -r); shapePath.lineTo(-r * 0.55f, r * 0.08f)
                shapePath.lineTo(r * 0.05f, r * 0.08f); shapePath.lineTo(-r * 0.25f, r)
                shapePath.lineTo(r * 0.55f, -r * 0.08f); shapePath.lineTo(-r * 0.05f, -r * 0.08f)
                shapePath.close()
                canvas.drawPath(shapePath, patternPaint)
            }
            "crowns" -> {
                shapePath.moveTo(-r * 0.85f, r * 0.55f); shapePath.lineTo(-r * 0.95f, -r * 0.45f)
                shapePath.lineTo(-r * 0.35f, r * 0.05f); shapePath.lineTo(0f, -r * 0.68f)
                shapePath.lineTo(r * 0.35f, r * 0.05f); shapePath.lineTo(r * 0.95f, -r * 0.45f)
                shapePath.lineTo(r * 0.85f, r * 0.55f); shapePath.close()
                canvas.drawPath(shapePath, patternPaint)
            }
            "gems" -> {
                shapePath.moveTo(-r * 0.55f, -r * 0.72f); shapePath.lineTo(r * 0.55f, -r * 0.72f)
                shapePath.lineTo(r * 0.95f, -r * 0.15f); shapePath.lineTo(0f, r * 0.92f)
                shapePath.lineTo(-r * 0.95f, -r * 0.15f); shapePath.close()
                canvas.drawPath(shapePath, patternPaint)
                canvas.drawPath(shapePath, patternStrokePaint)
            }
            "hearts" -> {
                shapePath.moveTo(0f, r * 0.82f)
                shapePath.cubicTo(-r * 1.15f, r * 0.15f, -r * 0.95f, -r * 0.92f, 0f, -r * 0.28f)
                shapePath.cubicTo(r * 0.95f, -r * 0.92f, r * 1.15f, r * 0.15f, 0f, r * 0.82f)
                shapePath.close()
                canvas.drawPath(shapePath, patternPaint)
            }
            "music" -> {
                canvas.drawCircle(-r * 0.28f, r * 0.48f, r * 0.32f, patternPaint)
                canvas.drawLine(r * 0.02f, r * 0.48f, r * 0.02f, -r * 0.72f, patternStrokePaint)
                canvas.drawLine(r * 0.02f, -r * 0.72f, r * 0.62f, -r * 0.45f, patternStrokePaint)
            }
            "study" -> {
                shapePath.moveTo(0f, -r * 0.65f); shapePath.lineTo(r * 0.95f, -r * 0.15f)
                shapePath.lineTo(0f, r * 0.35f); shapePath.lineTo(-r * 0.95f, -r * 0.15f)
                shapePath.close()
                canvas.drawPath(shapePath, patternPaint)
                shapePath.reset()
                shapePath.moveTo(-r * 0.48f, r * 0.15f); shapePath.lineTo(-r * 0.48f, r * 0.62f)
                shapePath.quadTo(0f, r * 0.88f, r * 0.48f, r * 0.62f)
                shapePath.lineTo(r * 0.48f, r * 0.15f)
                canvas.drawPath(shapePath, patternStrokePaint)
            }
        }
    }

private fun drawAurora(canvas: Canvas, w: Float, h: Float, d: Float, accentColor: Int) {
    fxPaint.color = Color.WHITE
    val a1 = (phase * 2.0 * PI).toFloat()
    val a2 = (phase * 4.0 * PI).toFloat()

    val cx1 = w * (0.28f + 0.32f * cos(a2))
    val cy1 = h * (0.32f + 0.22f * sin(a1))
    val r1 = max(w, h) * 0.72f
    fxPaint.shader = RadialGradient(
        cx1, cy1, r1,
        intArrayOf(
            Color.argb(145, 52, 211, 153),
            Color.argb(95, 34, 211, 238),
            Color.TRANSPARENT
        ),
        floatArrayOf(0f, 0.48f, 1f),
        Shader.TileMode.CLAMP
    )
    canvas.drawRect(clipRect, fxPaint)

    val cx2 = w * (0.74f - 0.30f * sin(a2))
    val cy2 = h * (0.64f + 0.20f * cos(a1))
    val r2 = max(w, h) * 0.64f
    fxPaint.shader = RadialGradient(
        cx2, cy2, r2,
        intArrayOf(
            Color.argb(125, 168, 85, 247),
            Color.argb(75, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)),
            Color.TRANSPARENT
        ),
        floatArrayOf(0f, 0.48f, 1f),
        Shader.TileMode.CLAMP
    )
    canvas.drawRect(clipRect, fxPaint)

    val yLeft = h * (0.26f + 0.14f * sin(a1))
    val yMid = h * (0.12f + 0.16f * cos(a2))
    val yRight = h * (0.36f - 0.14f * sin(a1))
    val bandH = 38f * d
    shapePath.reset()
    shapePath.moveTo(-w * 0.08f, yLeft)
    shapePath.quadTo(w * 0.5f, yMid, w * 1.08f, yRight)
    shapePath.lineTo(w * 1.08f, yRight + bandH)
    shapePath.quadTo(w * 0.5f, yMid + bandH * 1.35f, -w * 0.08f, yLeft + bandH)
    shapePath.close()

    val shift = w * 0.22f * sin(a1)
    fxPaint.shader = LinearGradient(
        shift, 0f, w + shift, h * 0.75f,
        intArrayOf(
            Color.argb(0, 52, 211, 153),
            Color.argb(95, 52, 211, 153),
            Color.argb(115, 56, 189, 248),
            Color.argb(85, 192, 132, 252),
            Color.argb(0, 192, 132, 252)
        ),
        floatArrayOf(0f, 0.22f, 0.52f, 0.78f, 1f),
        Shader.TileMode.CLAMP
    )
    canvas.drawPath(shapePath, fxPaint)
    fxPaint.shader = null
}

    private fun drawSparkles(canvas: Canvas, w: Float, h: Float, d: Float, accentColor: Int) {
        fxPaint.shader = null
        for (i in 0 until 18) {
            val s = seeds[i]
            val t = (phase * s.speed * 2f + s.phaseOffset) % 1f
            val y = h * (1f - t)
            val x = w * s.xFrac + sin(t * 2.0 * PI).toFloat() * s.drift * d
            val fade = sin(t * PI).toFloat().coerceIn(0f, 1f)
            val alpha = (fade * 210).toInt()
            val rad = s.sizeDp * d
            fxPaint.color = if (i % 2 == 0) Color.argb(alpha, 255, 255, 255)
            else Color.argb(alpha, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
            canvas.drawCircle(x, y, rad, fxPaint)
            if (i % 3 == 0 && fade > 0.35f) {
                fxStrokePaint.shader = null
                fxStrokePaint.strokeWidth = 1f * d
                fxStrokePaint.color = Color.argb((fade * 165).toInt(), 255, 255, 255)
                val arm = rad * 2.2f
                canvas.drawLine(x - arm, y, x + arm, y, fxStrokePaint)
                canvas.drawLine(x, y - arm, x, y + arm, fxStrokePaint)
            }
        }
    }

    private fun drawSnow(canvas: Canvas, w: Float, h: Float, d: Float) {
        fxPaint.shader = null
        for (s in seeds) {
            val t = (phase * s.speed * 2.2f + s.phaseOffset) % 1f
            val y = h * t
            val x = w * s.xFrac + sin((t + s.phaseOffset) * 2.0 * PI).toFloat() * s.drift * d
            val fade = sin(t * PI).toFloat().coerceIn(0f, 1f)
            fxPaint.color = Color.argb((fade * 195).toInt(), 255, 255, 255)
            canvas.drawCircle(x, y, s.sizeDp * d, fxPaint)
        }
    }

    private fun drawStarfall(canvas: Canvas, w: Float, h: Float, d: Float, accentColor: Int) {
        fxPaint.shader = null
        fxStrokePaint.shader = null
        for (i in 0 until 16) {
            val s = seeds[i]
            val blink = 0.2f + 0.8f * abs(sin((phase * 4f + s.phaseOffset) * PI)).toFloat()
            val x = w * s.xFrac
            val y = h * (0.1f + 0.8f * s.yFrac)
            val arm = (1.6f + s.sizeDp * 0.9f) * d * (0.7f + 0.3f * blink)
            fxStrokePaint.strokeWidth = 1.15f * d
            fxStrokePaint.color = if (i % 3 == 0) {
                Color.argb((blink * 220).toInt(), Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
            } else Color.argb((blink * 220).toInt(), 255, 255, 255)
            canvas.drawLine(x - arm, y, x + arm, y, fxStrokePaint)
            canvas.drawLine(x, y - arm, x, y + arm, fxStrokePaint)
        }
        repeat(2) { idx ->
            val t = ((phase * 3f + idx * 0.52f) % 1f)
            if (t < 0.45f) {
                val k = t / 0.45f
                val sx = w * (0.35f + idx * 0.4f) - k * w * 0.42f
                val sy = h * (0.08f + idx * 0.14f) + k * h * 0.65f
                val tailX = sx + 22f * d
                val tailY = sy - 14f * d
                val alpha = (sin(k * PI) * 230).toInt().coerceIn(0, 255)
                fxStrokePaint.strokeWidth = 1.8f * d
                fxStrokePaint.color = Color.argb(alpha, 255, 255, 255)
                canvas.drawLine(sx, sy, tailX, tailY, fxStrokePaint)
                fxPaint.color = Color.argb(alpha, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
                canvas.drawCircle(sx, sy, 2.2f * d, fxPaint)
            }
        }
    }
}

class StyledHeaderHandle(
    val cardView: FrameLayout,
    val contentContainer: LinearLayout,
    private val bannerView: ProfileBannerCanvasView,
    private val emojiBadge: TextView,
    private var topRowRef: View? = null
) {
    fun attachTopRow(rowView: View) {
        topRowRef = rowView
        updateEmojiPadding()
    }

    private fun updateEmojiPadding() {
        val hasEmoji = emojiBadge.visibility == View.VISIBLE
        val d = cardView.resources.displayMetrics.density
        topRowRef?.setPadding(0, 0, if (hasEmoji) (44 * d).toInt() else 0, 0)
    }

    fun updateStyle(style: ProfileAppearance) {
        bannerView.updateStyle(style)
        val clean = ProfileStyleCatalog.sanitizeEmoji(style.cornerEmoji)
        if (clean.isNotBlank()) {
            emojiBadge.text = clean
            emojiBadge.visibility = View.VISIBLE
        } else {
            emojiBadge.visibility = View.GONE
        }
        updateEmojiPadding()
    }
}

object ProfileStyleUi {
    private fun dp(context: Context, v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), context.resources.displayMetrics).toInt()

    fun buildStyledHeaderCard(
        context: Context,
        style: ProfileAppearance,
        radiusDp: Int = 18,
        bottomMarginDp: Int = 12,
        buildContent: (contentCol: LinearLayout, preset: ProfileBgPreset, handle: StyledHeaderHandle) -> Unit
    ): FrameLayout {
        val preset = ProfileStyleCatalog.bg(style.bgId)
        val cardFrame = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(context, bottomMarginDp) }
        }

        val bannerView = ProfileBannerCanvasView(context, style, radiusDp).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }
        cardFrame.addView(bannerView)

        val contentCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(context, 14), dp(context, 13), dp(context, 14), dp(context, 13))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )
        }
        cardFrame.addView(contentCol)

        val cleanEmoji = ProfileStyleCatalog.sanitizeEmoji(style.cornerEmoji)
        val scale = context.resources.displayMetrics.density
        val emojiBadge = TextView(context).apply {
            text = cleanEmoji
            textSize = 18f
            gravity = Gravity.CENTER
            includeFontPadding = false
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#30FFFFFF"))
                setStroke((1 * scale).toInt().coerceAtLeast(1), Color.parseColor("#55FFFFFF"))
            }
            setPadding(dp(context, 7), dp(context, 5), dp(context, 7), dp(context, 5))
            visibility = if (cleanEmoji.isNotBlank()) View.VISIBLE else View.GONE
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.END
            ).apply {
                topMargin = dp(context, 10)
                marginEnd = dp(context, 10)
            }
        }
        cardFrame.addView(emojiBadge)

        val handle = StyledHeaderHandle(cardFrame, contentCol, bannerView, emojiBadge)
        buildContent(contentCol, preset, handle)
        return cardFrame
    }

    // Верифицированная 8-лепестковая голубая галочка (Canvas) + плашка DEV
    private class VerifiedSealView(context: Context, private val sizeDp: Int) : View(context) {
        private val sealPath = Path()
        private val checkPath = Path()
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val checkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.WHITE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val px = (sizeDp * resources.displayMetrics.density).toInt().coerceAtLeast(12)
            setMeasuredDimension(px, px)
        }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return
            val cx = w / 2f
            val cy = h / 2f
            val r = min(w, h) / 2f

            val rInner = r * 0.80f
            val rPeak = r * 1.12f
            sealPath.reset()
            for (i in 0 until 8) {
                val a0 = (i * (PI / 4.0) - PI / 8.0)
                val aMid = i * (PI / 4.0)
                val a1 = (i * (PI / 4.0) + PI / 8.0)
                val x0 = cx + rInner * cos(a0).toFloat()
                val y0 = cy + rInner * sin(a0).toFloat()
                if (i == 0) sealPath.moveTo(x0, y0)
                val xCtrl = cx + rPeak * cos(aMid).toFloat()
                val yCtrl = cy + rPeak * sin(aMid).toFloat()
                val x1 = cx + rInner * cos(a1).toFloat()
                val y1 = cy + rInner * sin(a1).toFloat()
                sealPath.quadTo(xCtrl, yCtrl, x1, y1)
            }
            sealPath.close()

            if (fillPaint.shader == null) {
                fillPaint.shader = LinearGradient(
                    0f, 0f, w, h,
                    Color.parseColor("#38BDF8"),
                    Color.parseColor("#0284C7"),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawPath(sealPath, fillPaint)

            checkPaint.strokeWidth = (r * 0.25f).coerceAtLeast(1.5f)
            checkPath.reset()
            checkPath.moveTo(cx - r * 0.30f, cy + r * 0.03f)
            checkPath.lineTo(cx - r * 0.07f, cy + r * 0.26f)
            checkPath.lineTo(cx + r * 0.33f, cy - r * 0.22f)
            canvas.drawPath(checkPath, checkPaint)
        }
    }

    fun createDevBadge(
        context: Context,
        compact: Boolean = false,
        onClickOverride: (() -> Unit)? = null
    ): LinearLayout {
        val d = context.resources.displayMetrics.density
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(VerifiedSealView(context, if (compact) 15 else 17))
            addView(TextView(context).apply {
                text = "DEV"
                textSize = if (compact) 8.5f else 9.5f
                setTypeface(null, Typeface.BOLD)
                letterSpacing = 0.07f
                includeFontPadding = false
                setTextColor(Color.parseColor("#E0F2FE"))
                background = GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    intArrayOf(Color.parseColor("#0284C7"), Color.parseColor("#1D4ED8"))
                ).apply {
                    cornerRadius = (if (compact) 5 else 6) * d
                    setStroke((1 * d).toInt().coerceAtLeast(1), Color.parseColor("#7DD3FC"))
                }
                setPadding(
                    dp(context, if (compact) 5 else 6),
                    dp(context, if (compact) 1 else 2),
                    dp(context, if (compact) 5 else 6),
                    dp(context, if (compact) 1 else 2)
                )
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginStart = dp(context, 4) }
            })
            setOnClickListener {
                if (onClickOverride != null) onClickOverride()
                else Toast.makeText(context, "Создатель приложения", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun createTesterBadge(context: Context, compact: Boolean = false): TextView {
        val d = context.resources.displayMetrics.density
        return TextView(context).apply {
            text = if (compact) "🧪 TESTER" else "🧪 TESTER"
            textSize = if (compact) 8.2f else 9.2f
            setTypeface(null, Typeface.BOLD)
            letterSpacing = 0.05f
            includeFontPadding = false
            setTextColor(Color.parseColor("#ECFDF5"))
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.parseColor("#059669"), Color.parseColor("#0D9488"))
            ).apply {
                cornerRadius = (if (compact) 5 else 6) * d
                setStroke((1 * d).toInt().coerceAtLeast(1), Color.parseColor("#5EEAD4"))
            }
            setPadding(
                dp(context, if (compact) 5 else 6),
                dp(context, if (compact) 1 else 2),
                dp(context, if (compact) 5 else 6),
                dp(context, if (compact) 1 else 2)
            )
            setOnClickListener {
                Toast.makeText(context, "Тестировщик новых функций", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun createFormBadgeView(
        context: Context,
        preset: ProfileFormBadgePreset,
        compact: Boolean = false
    ): TextView {
        val d = context.resources.displayMetrics.density
        return TextView(context).apply {
            text = "${preset.icon} ${preset.label}"
            textSize = if (compact) 8.2f else 9.2f
            setTypeface(null, Typeface.BOLD)
            includeFontPadding = false
            setTextColor(Color.parseColor(preset.textHex))
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.parseColor(preset.startHex), Color.parseColor(preset.endHex))
            ).apply {
                cornerRadius = (if (compact) 5 else 6) * d
                setStroke((1 * d).toInt().coerceAtLeast(1), Color.parseColor(preset.strokeHex))
            }
            setPadding(
                dp(context, if (compact) 5 else 6),
                dp(context, if (compact) 1 else 2),
                dp(context, if (compact) 5 else 6),
                dp(context, if (compact) 1 else 2)
            )
            setOnClickListener {
                val hint = if (preset.minScore >= 100) "Индекс формы = 100"
                else "Индекс формы ≥ ${preset.minScore}"
                Toast.makeText(context, hint, Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun createBadgeStrip(
    context: Context,
    isDev: Boolean,
    isTester: Boolean,
    formBadge: ProfileFormBadgePreset?,
    compact: Boolean = false,
    onDevClick: (() -> Unit)? = null
): LinearLayout {
    val gap = dp(context, if (compact) 4 else 5)
    return LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        var added = 0
        if (isDev) {
            addView(createDevBadge(context, compact, onDevClick))
            added++
        }
        if (isTester) {
            addView(createTesterBadge(context, compact).apply {
                if (added > 0) {
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { marginStart = gap }
                }
            })
            added++
        }
        if (formBadge != null) {
            addView(createFormBadgeView(context, formBadge, compact).apply {
                if (added > 0) {
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { marginStart = gap }
                }
            })
        }
    }
}

fun buildNameWithBadges(
    context: Context,
    name: String,
    sizeSp: Float,
    colorHex: String,
    isDev: Boolean,
    isTester: Boolean = false,
    formBadge: ProfileFormBadgePreset? = null,
    compact: Boolean = false,
    maxLinesCount: Int = 2,
    onDevClick: (() -> Unit)? = null
): View {
    val nameTv = TextView(context).apply {
        text = name
        textSize = sizeSp
        setTypeface(null, Typeface.BOLD)
        setTextColor(Color.parseColor(colorHex))
        maxLines = maxLinesCount
        ellipsize = TextUtils.TruncateAt.END
    }
    if (!isDev && !isTester && formBadge == null) return nameTv
    return LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        addView(nameTv)
        addView(createBadgeStrip(context, isDev, isTester, formBadge, compact, onDevClick).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(context, if (compact) 3 else 4) }
        })
    }
}

    fun buildNameWithDevBadge(
        context: Context,
        name: String,
        sizeSp: Float,
        colorHex: String,
        isDev: Boolean,
        compact: Boolean = false,
        maxLinesCount: Int = 1
    ): View = buildNameWithBadges(
        context = context,
        name = name,
        sizeSp = sizeSp,
        colorHex = colorHex,
        isDev = isDev,
        compact = compact,
        maxLinesCount = maxLinesCount
    )
}

object ProfileStyleEditorDialog {
    private fun dp(context: Context, v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), context.resources.displayMetrics).toInt()

    private fun roundedBg(fillHex: String, strokeHex: String, radiusDp: Int, context: Context): GradientDrawable {
        val scale = context.resources.displayMetrics.density
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusDp * scale
            setColor(Color.parseColor(fillHex))
            setStroke((1 * scale).toInt().coerceAtLeast(1), Color.parseColor(strokeHex))
        }
    }

    fun show(
        context: Context,
        previewName: String? = null,
        previewSub: String? = null,
        currentFormScore: Int? = null,
        onSaved: () -> Unit = {}
    ) {
        val t = AppThemeManager.getTheme(context)
        val dlgTheme = if (t.isLight) android.R.style.Theme_DeviceDefault_Light_Dialog_Alert
        else android.R.style.Theme_DeviceDefault_Dialog_Alert

        if (currentFormScore != null) ProfileStyleStore.saveLastFormScore(context, currentFormScore)
        val myFormScore = currentFormScore ?: ProfileStyleStore.getEffectiveFormScore(context)
        val myIsDev = FriendsRepository.isMyDev(context)
        var draftDevVisible = FriendsRepository.isMyDevBadgeVisible(context)
        val myIsTester = FriendsRepository.getCachedFriends(context)?.myProfile?.isTester == true

        var draft = ProfileStyleStore.get(context)

        val snap = runCatching { DnevnikRepository.getSnapshot(context) }.getOrNull()
        val resolvedName = previewName?.takeIf { it.isNotBlank() }
            ?: snap?.profile?.studentName?.takeIf { it.isNotBlank() }
            ?: FriendsRepository.getCachedFriends(context)?.myProfile?.displayName
            ?: "Твой профиль"
        val resolvedSub = previewSub?.takeIf { it.isNotBlank() }
            ?: listOfNotNull(
                snap?.profile?.groupName?.takeIf { it.isNotBlank() },
                snap?.profile?.schoolName?.takeIf { it.isNotBlank() }
            ).joinToString(" • ").ifBlank { "Так профиль видят друзья" }

        val scroll = ScrollView(context)
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(context, 16), dp(context, 14), dp(context, 16), dp(context, 10))
        }
        scroll.addView(root)

        root.addView(TextView(context).apply {
            text = "Живое превью"
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor(t.textSecondary))
            setPadding(0, 0, 0, dp(context, 8))
        })

        lateinit var previewHandle: StyledHeaderHandle
        lateinit var previewNameCol: LinearLayout
        val previewCard = ProfileStyleUi.buildStyledHeaderCard(
            context = context,
            style = draft,
            radiusDp = 18,
            bottomMarginDp = 14
        ) { contentCol, _, handle ->
            previewHandle = handle
            val topRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val av = FriendAvatarView(context, resolvedName, 56).apply {
                setBitmap(runCatching { ProfileAvatarHelper.loadBitmap(context) }.getOrNull())
                layoutParams = LinearLayout.LayoutParams(dp(context, 56), dp(context, 56)).apply {
                    marginEnd = dp(context, 12)
                }
            }
            topRow.addView(av)
            previewNameCol = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            topRow.addView(previewNameCol)
            contentCol.addView(topRow)
            handle.attachTopRow(topRow)
        }
        root.addView(previewCard)

        fun rebuildPreviewNameRow() {
            previewNameCol.removeAllViews()
            previewNameCol.addView(
                ProfileStyleUi.buildNameWithBadges(
                    context = context,
                    name = resolvedName,
                    sizeSp = 16.5f,
                    colorHex = "#F8FAFC",
                    isDev = myIsDev && draftDevVisible,
                    isTester = myIsTester,
                    formBadge = ProfileStyleCatalog.resolveActiveFormBadge(draft.formBadgeId, myFormScore),
                    compact = false
                )
            )
            previewNameCol.addView(TextView(context).apply {
                text = resolvedSub
                textSize = 11.5f
                setTextColor(Color.parseColor("#CBD5E1"))
                setPadding(0, dp(context, 2), 0, 0)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            })
        }

        val bgViews = mutableMapOf<String, FrameLayout>()
        val patternViews = mutableMapOf<String, TextView>()
        val frameViews = mutableMapOf<String, TextView>()
        val emojiViews = mutableMapOf<String, TextView>()
        val effectViews = mutableMapOf<String, TextView>()
        val formBadgeViews = mutableMapOf<String, TextView>()
        val devBadgeViews = mutableMapOf<Boolean, TextView>()
        var customEmojiBtn: TextView? = null

        fun refreshSelections() {
            previewHandle.updateStyle(draft)
            rebuildPreviewNameRow()

            ProfileStyleCatalog.backgrounds.forEach { preset ->
                val v = bgViews[preset.id] ?: return@forEach
                val selected = preset.id == draft.bgId
                val check = v.getChildAt(1) as TextView
                check.visibility = if (selected) View.VISIBLE else View.INVISIBLE
                v.foreground = if (selected) roundedBg("#00000000", "#FFFFFF", 14, context) else null
            }

            ProfileStyleCatalog.patterns.forEach { pat ->
                val v = patternViews[pat.id] ?: return@forEach
                val selected = pat.id == draft.patternId
                v.background = roundedBg(
                    if (selected) t.accentSoftBg else t.bgSurface,
                    if (selected) t.accent else t.borderStrong, 11, context
                )
                v.setTextColor(Color.parseColor(if (selected) t.accentText else t.textPrimary))
            }

            ProfileStyleCatalog.frames.forEach { fr ->
                val v = frameViews[fr.id] ?: return@forEach
                val selected = fr.id == draft.frameId
                v.background = roundedBg(
                    if (selected) t.accentSoftBg else t.bgSurface,
                    if (selected) t.accent else t.borderStrong,
                    11,
                    context
                )
                v.setTextColor(Color.parseColor(if (selected) t.accentText else t.textPrimary))
            }

            val isPresetEmoji = ProfileStyleCatalog.cornerEmojis.contains(draft.cornerEmoji)
            ProfileStyleCatalog.cornerEmojis.forEach { em ->
                val v = emojiViews[em] ?: return@forEach
                val selected = em == draft.cornerEmoji
                v.background = roundedBg(
                    if (selected) t.accentSoftBg else t.bgSurface,
                    if (selected) t.accent else t.borderStrong, 11, context
                )
                if (em.isEmpty()) v.setTextColor(Color.parseColor(if (selected) t.accentText else t.textMuted))
            }
            customEmojiBtn?.let { btn ->
                val customActive = draft.cornerEmoji.isNotEmpty() && !isPresetEmoji
                btn.text = if (customActive) "${draft.cornerEmoji} Свой" else "✏️ Свой"
                btn.background = roundedBg(
                    if (customActive) t.accentSoftBg else t.bgSurface,
                    if (customActive) t.accent else t.borderStrong, 11, context
                )
                btn.setTextColor(Color.parseColor(if (customActive) t.accentText else t.textPrimary))
            }

            ProfileStyleCatalog.effects.forEach { fx ->
                val v = effectViews[fx.id] ?: return@forEach
                val selected = fx.id == draft.effectId
                v.background = roundedBg(
                    if (selected) t.accentSoftBg else t.bgSurface,
                    if (selected) t.accent else t.borderStrong, 11, context
                )
                v.setTextColor(Color.parseColor(if (selected) t.accentText else t.textPrimary))
            }

            ProfileStyleCatalog.formBadges.forEach { fb ->
                val v = formBadgeViews[fb.id] ?: return@forEach
                val unlocked = fb.id.isEmpty() || myFormScore >= fb.minScore
                val selected = fb.id == draft.formBadgeId && unlocked
                v.background = roundedBg(
                    when {
                        selected -> t.accentSoftBg
                        !unlocked -> t.bgSurfaceDeep
                        else -> t.bgSurface
                    },
                    when {
                        selected -> t.accent
                        !unlocked -> t.border
                        else -> t.borderStrong
                    },
                    11,
                    context
                )
                v.setTextColor(
                    Color.parseColor(
                        when {
                            selected -> t.accentText
                            !unlocked -> t.textMuted
                            else -> t.textPrimary
                        }
                    )
                )
                v.alpha = if (unlocked) 1f else 0.55f
            }

            devBadgeViews.forEach { (showFlag, v) ->
                val selected = showFlag == draftDevVisible
                v.background = roundedBg(
                    if (selected) t.accentSoftBg else t.bgSurface,
                    if (selected) t.accent else t.borderStrong,
                    11,
                    context
                )
                v.setTextColor(Color.parseColor(if (selected) t.accentText else t.textPrimary))
            }
        }

        fun sectionTitle(label: String) {
            root.addView(TextView(context).apply {
                text = label
                textSize = 13f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor(t.textPrimary))
                setPadding(0, dp(context, 4), 0, dp(context, 7))
            })
        }

        sectionTitle("Цвет фона")
        val bgScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(context, 12)
            }
        }
        val bgRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        ProfileStyleCatalog.backgrounds.forEach { preset ->
            val col = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    marginEnd = dp(context, 10)
                }
            }
            val scale = context.resources.displayMetrics.density
            val swatch = FrameLayout(context).apply {
                layoutParams = LinearLayout.LayoutParams(dp(context, 46), dp(context, 46))
                addView(View(context).apply {
                    background = GradientDrawable(
                        GradientDrawable.Orientation.TL_BR,
                        intArrayOf(Color.parseColor(preset.startHex), Color.parseColor(preset.endHex))
                    ).apply {
                        cornerRadius = 14 * scale
                        setStroke((1.5f * scale).toInt(), Color.parseColor(preset.borderHex))
                    }
                    layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
                })
                addView(TextView(context).apply {
                    text = "✓"
                    textSize = 18f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(Color.WHITE)
                    gravity = Gravity.CENTER
                    layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
                })
                setOnClickListener {
                    draft = draft.copy(bgId = preset.id)
                    refreshSelections()
                }
            }
            bgViews[preset.id] = swatch
            col.addView(swatch)
            col.addView(TextView(context).apply {
                text = preset.title
                textSize = 10.5f
                setTextColor(Color.parseColor(t.textMuted))
                setPadding(0, dp(context, 4), 0, 0)
            })
            bgRow.addView(col)
        }
        bgScroll.addView(bgRow)
        root.addView(bgScroll)

        sectionTitle("Иконка на фоне")
        val patScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(context, 12)
            }
        }
        val patRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        ProfileStyleCatalog.patterns.forEach { pat ->
            val chip = TextView(context).apply {
                text = "${pat.previewGlyph} ${pat.title}"
                textSize = 12.5f
                setTypeface(null, Typeface.BOLD)
                setPadding(dp(context, 12), dp(context, 8), dp(context, 12), dp(context, 8))
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    marginEnd = dp(context, 8)
                }
                setOnClickListener {
                    draft = draft.copy(patternId = pat.id)
                    refreshSelections()
                }
            }
            patternViews[pat.id] = chip
            patRow.addView(chip)
        }
        patScroll.addView(patRow)
        root.addView(patScroll)

        // Рамочка
        sectionTitle("Рамочка")
        val frScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(context, 12) }
        }
        val frRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        ProfileStyleCatalog.frames.forEach { fr ->
            val chip = TextView(context).apply {
                text = "${fr.icon} ${fr.title}"
                textSize = 12.5f
                setTypeface(null, Typeface.BOLD)
                setPadding(dp(context, 12), dp(context, 8), dp(context, 12), dp(context, 8))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = dp(context, 8) }
                setOnClickListener {
                    draft = draft.copy(frameId = fr.id)
                    refreshSelections()
                }
            }
            frameViews[fr.id] = chip
            frRow.addView(chip)
        }
        frScroll.addView(frRow)
        root.addView(frScroll)

        sectionTitle("Смайлик в углу")
        val emScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(context, 12)
            }
        }
        val emRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        ProfileStyleCatalog.cornerEmojis.forEach { em ->
            val chip = TextView(context).apply {
                text = if (em.isEmpty()) "Нет" else em
                textSize = if (em.isEmpty()) 12.5f else 17f
                if (em.isEmpty()) setTypeface(null, Typeface.BOLD)
                gravity = Gravity.CENTER
                setPadding(dp(context, 12), dp(context, 7), dp(context, 12), dp(context, 7))
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    marginEnd = dp(context, 7)
                }
                setOnClickListener {
                    draft = draft.copy(cornerEmoji = em)
                    refreshSelections()
                }
            }
            emojiViews[em] = chip
            emRow.addView(chip)
        }
        val customBtn = TextView(context).apply {
            text = "✏️ Свой"
            textSize = 12.5f
            setTypeface(null, Typeface.BOLD)
            setPadding(dp(context, 12), dp(context, 8), dp(context, 12), dp(context, 8))
            setOnClickListener {
                val input = EditText(context).apply {
                    hint = "Вставь 1 смайлик"
                    setText(draft.cornerEmoji)
                    setTextColor(Color.parseColor(t.textPrimary))
                    setHintTextColor(Color.parseColor(t.textMuted))
                    setPadding(dp(context, 14), dp(context, 10), dp(context, 14), dp(context, 10))
                }
                AlertDialog.Builder(context, dlgTheme)
                    .setTitle("Свой смайлик в углу")
                    .setView(input)
                    .setPositiveButton("Применить") { _, _ ->
                        draft = draft.copy(cornerEmoji = ProfileStyleCatalog.sanitizeEmoji(input.text.toString()))
                        refreshSelections()
                    }
                    .setNegativeButton("Отмена", null)
                    .show()
            }
        }
        customEmojiBtn = customBtn
        emRow.addView(customBtn)
        emScroll.addView(emRow)
        root.addView(emScroll)

        sectionTitle("Эффектики")
        val fxScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(context, 4)
            }
        }
        val fxRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        ProfileStyleCatalog.effects.forEach { fx ->
            val chip = TextView(context).apply {
                text = fx.title
                textSize = 12.5f
                setTypeface(null, Typeface.BOLD)
                setPadding(dp(context, 12), dp(context, 8), dp(context, 12), dp(context, 8))
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    marginEnd = dp(context, 8)
                }
                setOnClickListener {
                    draft = draft.copy(effectId = fx.id)
                    refreshSelections()
                }
            }
            effectViews[fx.id] = chip
            fxRow.addView(chip)
        }
        fxScroll.addView(fxRow)
        root.addView(fxScroll)

        sectionTitle("Значок индекса (твой: $myFormScore)")
        val fbScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(context, 4) }
        }
        val fbRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        ProfileStyleCatalog.formBadges.forEach { fb ->
            val unlocked = fb.id.isEmpty() || myFormScore >= fb.minScore
            val chip = TextView(context).apply {
                text = when {
                    fb.id.isEmpty() -> "∅ Нет"
                    unlocked -> "${fb.icon} ${fb.label}"
                    else -> "🔒 ${fb.label}"
                }
                textSize = 12.5f
                setTypeface(null, Typeface.BOLD)
                setPadding(dp(context, 12), dp(context, 8), dp(context, 12), dp(context, 8))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = dp(context, 8) }
                setOnClickListener {
                    if (!unlocked) {
                        val req = if (fb.minScore >= 100) "= 100" else "≥ ${fb.minScore}"
                        Toast.makeText(
                            context,
                            "Нужен индекс формы $req (сейчас $myFormScore)",
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        draft = draft.copy(formBadgeId = fb.id)
                        refreshSelections()
                    }
                }
            }
            formBadgeViews[fb.id] = chip
            fbRow.addView(chip)
        }
        fbScroll.addView(fbRow)
        root.addView(fbScroll)

        if (myIsDev) {
            sectionTitle("Значок DEV")
            val devRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(context, 4) }
            }
            listOf(true to "✓ Показывать DEV", false to "∅ Снять DEV").forEach { (flag, label) ->
                val chip = TextView(context).apply {
                    text = label
                    textSize = 12.5f
                    setTypeface(null, Typeface.BOLD)
                    setPadding(dp(context, 12), dp(context, 8), dp(context, 12), dp(context, 8))
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { marginEnd = dp(context, 8) }
                    setOnClickListener {
                        draftDevVisible = flag
                        refreshSelections()
                    }
                }
                devBadgeViews[flag] = chip
                devRow.addView(chip)
            }
            root.addView(devRow)
        }

        refreshSelections()

        val dlg = AlertDialog.Builder(context, dlgTheme)
            .setTitle("Оформление профиля")
            .setView(scroll)
            .setPositiveButton("Сохранить") { _, _ ->
                ProfileStyleStore.save(context, draft)
                FriendsRepository.syncMyStyleAsync(context)
                if (myIsDev && draftDevVisible != FriendsRepository.isMyDevBadgeVisible(context)) {
                    FriendsRepository.setMyDevBadge(
                        context = context,
                        grant = draftDevVisible,
                        onDone = {
                            Toast.makeText(
                                context,
                                if (draftDevVisible) "Значок DEV включён" else "Значок DEV снят",
                                Toast.LENGTH_SHORT
                            ).show()
                            onSaved()
                        },
                        onError = { err ->
                            Toast.makeText(context, err, Toast.LENGTH_SHORT).show()
                        }
                    )
                } else {
                    Toast.makeText(context, "Оформление сохранено", Toast.LENGTH_SHORT).show()
                    onSaved()
                }
            }
            .setNeutralButton("Сбросить", null)
            .setNegativeButton("Отмена", null)
            .create()

        dlg.setOnShowListener {
            dlg.getButton(AlertDialog.BUTTON_NEUTRAL)?.setOnClickListener {
                draft = ProfileAppearance()
                refreshSelections()
            }
        }
        dlg.show()
    }
}

object DevAdminDialog {
    private fun dp(context: Context, v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), context.resources.displayMetrics).toInt()

    private fun roundedBg(fillHex: String, strokeHex: String, radiusDp: Int, context: Context): GradientDrawable {
        val scale = context.resources.displayMetrics.density
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusDp * scale
            setColor(Color.parseColor(fillHex))
            setStroke((1 * scale).toInt().coerceAtLeast(1), Color.parseColor(strokeHex))
        }
    }

    fun show(context: Context, onChanged: () -> Unit = {}) {
        if (!FriendsRepository.isMyDev(context)) {
            Toast.makeText(context, "Доступ только для DEV", Toast.LENGTH_SHORT).show()
            return
        }
        val t = AppThemeManager.getTheme(context)
        val dlgTheme = if (t.isLight) android.R.style.Theme_DeviceDefault_Light_Dialog_Alert
        else android.R.style.Theme_DeviceDefault_Dialog_Alert

        val scroll = ScrollView(context)
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(context, 16), dp(context, 12), dp(context, 16), dp(context, 10))
        }
        scroll.addView(root)

        val statsHost = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val usersHost = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        var searchQuery = ""
        var latestData: DevDashboardData? = null

        fun renderUsers(data: DevDashboardData) {
            usersHost.removeAllViews()
            val q = searchQuery.trim().lowercase()
            val filtered = if (q.isBlank()) data.users else data.users.filter {
                it.displayName.lowercase().contains(q) ||
                        it.friendCode.lowercase().contains(q) ||
                        it.groupName.lowercase().contains(q) ||
                        it.schoolName.lowercase().contains(q)
            }
            usersHost.addView(TextView(context).apply {
                text = "Пользователи (${filtered.size})"
                textSize = 13.5f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor(t.textPrimary))
                setPadding(0, dp(context, 6), 0, dp(context, 8))
            })

            filtered.forEach { u ->
                val card = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    background = roundedBg(t.bgSurface, t.border, 12, context)
                    setPadding(dp(context, 11), dp(context, 9), dp(context, 11), dp(context, 9))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = dp(context, 7) }
                }
                card.addView(
                    ProfileStyleUi.buildNameWithBadges(
                        context = context,
                        name = u.displayName,
                        sizeSp = 13.5f,
                        colorHex = t.textPrimary,
                        isDev = u.isDev,
                        isTester = u.isTester,
                        formBadge = u.activeFormBadge(),
                        compact = true
                    )
                )
                val place = listOf(u.groupName, u.schoolName).filter { it.isNotBlank() }.joinToString(" • ")
                if (place.isNotBlank()) {
                    card.addView(TextView(context).apply {
                        text = place
                        textSize = 11f
                        setTextColor(Color.parseColor(t.textMuted))
                        setPadding(0, dp(context, 2), 0, 0)
                    })
                }
                val avgStr = if (u.overallAvg != null) String.format("%.2f", u.overallAvg) else "—"
                val verStr = u.appVersion.ifBlank { "?" }
                card.addView(TextView(context).apply {
                    text = "${u.friendCode} • Форма ${u.formScore} • ДЗ ${u.hwPct}% • ср. $avgStr • v$verStr"
                    textSize = 11f
                    setTextColor(Color.parseColor(t.textSecondary))
                    setPadding(0, dp(context, 3), 0, dp(context, 6))
                })

                val actionRow = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                val toggleTesterBtn = Button(context).apply {
                    val nextState = !u.isTester
                    text = if (u.isTester) "Снять TESTER" else "+ Выдать TESTER"
                    isAllCaps = false
                    textSize = 11.5f
                    minHeight = 0
                    minimumHeight = 0
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(Color.parseColor(if (u.isTester) t.dangerText else t.successText))
                    background = roundedBg(
                        if (u.isTester) t.dangerBg else t.successBg,
                        if (u.isTester) t.dangerBorder else t.successBorder,
                        9,
                        context
                    )
                    setPadding(dp(context, 10), dp(context, 5), dp(context, 10), dp(context, 5))
                    setOnClickListener {
                        isEnabled = false
                        text = "Сохраняем…"
                        FriendsRepository.setUserTester(
                            context = context,
                            targetId = u.id,
                            grant = nextState,
                            onDone = {
                                Toast.makeText(
                                    context,
                                    if (nextState) "Выдан TESTER: ${u.displayName}" else "Снят TESTER: ${u.displayName}",
                                    Toast.LENGTH_SHORT
                                ).show()
                                val updatedUsers = data.users.map { item ->
                                    if (item.id == u.id) item.copy(isTester = nextState) else item
                                }
                                val updatedData = data.copy(
                                    testersCount = updatedUsers.count { it.isTester },
                                    users = updatedUsers
                                )
                                latestData = updatedData
                                renderUsers(updatedData)
                                onChanged()
                            },
                            onError = { err ->
                                isEnabled = true
                                text = if (u.isTester) "Снять TESTER" else "+ Выдать TESTER"
                                Toast.makeText(context, err, Toast.LENGTH_SHORT).show()
                            }
                        )
                    }
                }
                actionRow.addView(toggleTesterBtn)
                val isSelfDev = u.friendCode.equals(FriendsRepository.DEV_FRIEND_CODE, ignoreCase = true) ||
                        u.id == FriendsRepository.getCachedUserId(context)
                if (isSelfDev) {
                    val toggleDevBtn = Button(context).apply {
                        val nextDev = !u.isDev
                        text = if (u.isDev) "Снять DEV" else "+ Вернуть DEV"
                        isAllCaps = false
                        textSize = 11.5f
                        minHeight = 0
                        minimumHeight = 0
                        setTypeface(null, Typeface.BOLD)
                        setTextColor(Color.parseColor(if (u.isDev) t.dangerText else t.accentText))
                        background = roundedBg(
                            if (u.isDev) t.dangerBg else t.accentSoftBg,
                            if (u.isDev) t.dangerBorder else t.accent,
                            9,
                            context
                        )
                        setPadding(dp(context, 10), dp(context, 5), dp(context, 10), dp(context, 5))
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply { marginStart = dp(context, 6) }
                        setOnClickListener {
                            isEnabled = false
                            text = "Сохраняем…"
                            FriendsRepository.setMyDevBadge(
                                context = context,
                                grant = nextDev,
                                onDone = {
                                    Toast.makeText(
                                        context,
                                        if (nextDev) "Значок DEV возвращён" else "Значок DEV снят",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    val updatedUsers = data.users.map { item ->
                                        if (item.id == u.id) item.copy(isDev = nextDev) else item
                                    }
                                    val updatedData = data.copy(users = updatedUsers)
                                    latestData = updatedData
                                    renderUsers(updatedData)
                                    onChanged()
                                },
                                onError = { err ->
                                    isEnabled = true
                                    text = if (u.isDev) "Снять DEV" else "+ Вернуть DEV"
                                    Toast.makeText(context, err, Toast.LENGTH_SHORT).show()
                                }
                            )
                        }
                    }
                    actionRow.addView(toggleDevBtn)
                }
                card.addView(actionRow)
                usersHost.addView(card)
            }
        }

        fun renderDashboard(data: DevDashboardData) {
            latestData = data
            statsHost.removeAllViews()

            val kpiRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(context, 10) }
            }
            fun kpiTile(label: String, value: Int, marginEndDp: Int): LinearLayout =
                LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    background = roundedBg(t.bgSurface, t.border, 11, context)
                    setPadding(dp(context, 6), dp(context, 8), dp(context, 6), dp(context, 8))
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                        if (marginEndDp > 0) marginEnd = dp(context, marginEndDp)
                    }
                    addView(TextView(context).apply {
                        text = "$value"
                        textSize = 16.5f
                        setTypeface(null, Typeface.BOLD)
                        setTextColor(Color.parseColor(t.accentText))
                    })
                    addView(TextView(context).apply {
                        text = label
                        textSize = 10.5f
                        setTextColor(Color.parseColor(t.textMuted))
                    })
                }
            kpiRow.addView(kpiTile("Всего", data.totalUsers, 6))
            kpiRow.addView(kpiTile("24ч", data.active24h, 6))
            kpiRow.addView(kpiTile("7д", data.active7d, 6))
            kpiRow.addView(kpiTile("Tester", data.testersCount, 0))
            statsHost.addView(kpiRow)

            if (data.versions.isNotEmpty()) {
                val verText = data.versions.joinToString(" • ") { "v${it.appVersion}: ${it.count}" }
                statsHost.addView(TextView(context).apply {
                    text = "Версии APK: $verText"
                    textSize = 11.5f
                    setTextColor(Color.parseColor(t.textSecondary))
                    setPadding(0, 0, 0, dp(context, 8))
                })
            }

            if (data.classes.isNotEmpty()) {
                val clsText = data.classes.take(8).joinToString("\n") {
                    val grp = it.groupName.ifBlank { "без класса" }
                    val sch = it.schoolName.ifBlank { "без школы" }
                    "• $grp — $sch (${it.count})"
                }
                statsHost.addView(LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    background = roundedBg(t.bgSurface, t.border, 12, context)
                    setPadding(dp(context, 10), dp(context, 8), dp(context, 10), dp(context, 8))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = dp(context, 10) }
                    addView(TextView(context).apply {
                        text = "Классы"
                        textSize = 12.5f
                        setTypeface(null, Typeface.BOLD)
                        setTextColor(Color.parseColor(t.textPrimary))
                        setPadding(0, 0, 0, dp(context, 4))
                    })
                    addView(TextView(context).apply {
                        text = clsText
                        textSize = 11f
                        setTextColor(Color.parseColor(t.textSecondary))
                    })
                })
            }

            renderUsers(data)
        }

        val searchInput = EditText(context).apply {
            hint = "Поиск: имя, код, класс, школа…"
            textSize = 13f
            setTextColor(Color.parseColor(t.textPrimary))
            setHintTextColor(Color.parseColor(t.textMuted))
            background = roundedBg(t.inputBg, t.borderStrong, 10, context)
            setPadding(dp(context, 11), dp(context, 8), dp(context, 11), dp(context, 8))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(context, 6) }
            addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    searchQuery = s?.toString().orEmpty()
                    latestData?.let { renderUsers(it) }
                }
                override fun afterTextChanged(s: android.text.Editable?) {}
            })
        }

        root.addView(statsHost)
        root.addView(searchInput)
        root.addView(usersHost)

        fun load() {
            statsHost.removeAllViews()
            usersHost.removeAllViews()
            statsHost.addView(TextView(context).apply {
                text = "Загружаем DEV-статистику…"
                textSize = 12.5f
                setTextColor(Color.parseColor(t.textMuted))
                setPadding(0, dp(context, 6), 0, dp(context, 6))
            })
            FriendsRepository.loadDevDashboard(
                context = context,
                onSuccess = { renderDashboard(it) },
                onError = { err ->
                    statsHost.removeAllViews()
                    statsHost.addView(TextView(context).apply {
                        text = err
                        textSize = 12.5f
                        setTextColor(Color.parseColor(t.dangerText))
                        setPadding(0, dp(context, 6), 0, dp(context, 6))
                    })
                }
            )
        }

        val dlg = AlertDialog.Builder(context, dlgTheme)
            .setTitle("DEV панель")
            .setView(scroll)
            .setPositiveButton("Закрыть", null)
            .setNeutralButton("Обновить", null)
            .create()

        dlg.setOnShowListener {
            dlg.getButton(AlertDialog.BUTTON_NEUTRAL)?.setOnClickListener { load() }
            load()
        }
        dlg.show()
    }
}



object FriendsUi {
    private const val AUTO_SYNC_TTL_MS = 10_000L

    private var activeTab: Int = 0 // 0 = Друзья, 1 = Класс
    private var renderGeneration: Int = 0
    private var knownFriendIds: Set<String> = emptySet()
    private var knownPendingIds: Set<String> = emptySet()

    private fun theme(context: Context): AppTheme = AppThemeManager.getTheme(context)

    private fun dialogTheme(t: AppTheme): Int =
        if (t.isLight) android.R.style.Theme_DeviceDefault_Light_Dialog_Alert
        else android.R.style.Theme_DeviceDefault_Dialog_Alert

    private fun dp(context: Context, v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), context.resources.displayMetrics).toInt()

    private fun roundedBg(fillHex: String, strokeHex: String, radiusDp: Int, context: Context): GradientDrawable {
        val scale = context.resources.displayMetrics.density
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusDp * scale
            setColor(Color.parseColor(fillHex))
            setStroke((1 * scale).toInt().coerceAtLeast(1), Color.parseColor(strokeHex))
        }
    }

    private fun row(context: Context): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    private fun tv(context: Context, text: String, sizeSp: Float, hex: String, bold: Boolean = false, top: Int = 0): TextView =
        TextView(context).apply {
            this.text = text
            textSize = sizeSp
            setTextColor(Color.parseColor(hex))
            if (bold) setTypeface(null, Typeface.BOLD)
            if (top > 0) setPadding(0, dp(context, top), 0, 0)
        }

    private fun card(context: Context, fill: String, stroke: String, radius: Int = 16, bottom: Int = 12): LinearLayout =
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg(fill, stroke, radius, context)
            setPadding(dp(context, 14), dp(context, 12), dp(context, 14), dp(context, 12))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(context, bottom) }
        }

    private fun compactBtn(
        context: Context, label: String, textHex: String, fillHex: String, strokeHex: String, onClick: () -> Unit
    ): Button = Button(context).apply {
        text = label
        isAllCaps = false
        textSize = 12.5f
        minHeight = 0
        minimumHeight = 0
        minWidth = 0
        minimumWidth = 0
        setTypeface(null, Typeface.BOLD)
        setTextColor(Color.parseColor(textHex))
        background = roundedBg(fillHex, strokeHex, 10, context)
        setPadding(dp(context, 12), dp(context, 7), dp(context, 12), dp(context, 7))
        setOnClickListener { onClick() }
    }

    private fun createAvatar(context: Context, profile: FriendProfile, sizeDp: Int): FriendAvatarView {
        FriendsRepository.initAvatarDiskCache(context)
        val v = FriendAvatarView(context, profile.displayName, sizeDp).apply { 
            layoutParams = LinearLayout.LayoutParams(dp(context, sizeDp), dp(context, sizeDp)).apply {
                marginEnd = dp(context, 12)
            }
        }
        FriendsRepository.loadAvatarBitmapAsync(profile.avatarUrl) { bmp ->
            v.setBitmap(bmp)
        }
        return v
    }

    private fun buildProfileSubtitle(p: FriendProfile, includeGroup: Boolean): String {
        val parts = mutableListOf<String>()
        if (includeGroup && p.groupName.isNotBlank()) parts.add(p.groupName)
        parts.add("ДЗ ${p.hwPct}%")
        if (p.overallAvg != null) {
            parts.add("ср. ${String.format("%.2f", p.overallAvg)}")
        }
        return parts.joinToString(" • ")
    }

    private fun formatUpdatedAt(iso: String): String {
        val clean = iso.trim().take(19)
        if (clean.length < 16) return ""
        return try {
            val parser = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US).apply {
                timeZone = java.util.TimeZone.getTimeZone("UTC")
            }
            val date = parser.parse(clean) ?: return ""
            val out = java.text.SimpleDateFormat("dd.MM в HH:mm", java.util.Locale("ru"))
            out.format(date)
        } catch (_: Throwable) {
            ""
        }
    }

    private fun syncKnownSets(res: FriendsLoadResult) {
        knownFriendIds = res.friends.map { it.otherProfile.id }.toSet()
        knownPendingIds = (res.incoming + res.outgoing).map { it.otherProfile.id }.toSet()
    }

    private fun showProfileDialog(
        context: Context,
        t: AppTheme,
        profile: FriendProfile,
        isMe: Boolean,
        syncData: MyProfileSyncData?,
        friendEntry: FriendshipEntry? = null,
        incomingEntry: FriendshipEntry? = null,
        outgoingEntry: FriendshipEntry? = null,
        onAcceptIncoming: ((FriendshipEntry) -> Unit)? = null,
        onDeleteEntry: ((FriendshipEntry) -> Unit)? = null,
        onAddFriendEntry: ((FriendshipEntry) -> Unit)? = null,
        onStyleUpdated: (() -> Unit)? = null
    ) {
        val scroll = android.widget.ScrollView(context)
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(context, 16), dp(context, 14), dp(context, 16), dp(context, 10))
        }
        scroll.addView(root)

        val initialStyle = if (isMe) ProfileStyleStore.get(context) else profile.appearance()
        lateinit var bannerHandle: StyledHeaderHandle
        lateinit var nameSlot: LinearLayout
        var curIsDev = if (isMe) FriendsRepository.isMyDevBadgeVisible(context) else profile.isDevAccount()
        var curIsTester = profile.isTester

        fun refreshBannerName() {
            nameSlot.removeAllViews()
            val title = if (isMe) "${profile.displayName} (ты)" else profile.displayName
            val showDev = curIsDev
            val styleNow = if (isMe) ProfileStyleStore.get(context) else initialStyle
            val activeBadge = if (isMe) {
                ProfileStyleCatalog.resolveActiveFormBadge(styleNow.formBadgeId, profile.formScore)
            } else {
                profile.activeFormBadge()
            }
            nameSlot.addView(
                ProfileStyleUi.buildNameWithBadges(
                    context = context,
                    name = title,
                    sizeSp = 18f,
                    colorHex = "#F8FAFC",
                    isDev = showDev,
                    isTester = curIsTester,
                    formBadge = activeBadge,
                    compact = false,
                    onDevClick = if (isMe && showDev) ({
                        DevAdminDialog.show(context) {
                            curIsDev = FriendsRepository.isMyDevBadgeVisible(context)
                            curIsTester = FriendsRepository.getCachedFriends(context)?.myProfile?.isTester ?: curIsTester
                            refreshBannerName()
                            onStyleUpdated?.invoke()
                        }
                    }) else null
                )
            )
        }

        // Стилизованная шапка профиля (цвет фона, иконка-паттерн, смайлик в углу, эффектики)
        val bannerCard = ProfileStyleUi.buildStyledHeaderCard(
            context = context,
            style = initialStyle,
            radiusDp = 18,
            bottomMarginDp = 14
        ) { contentCol, preset, handle ->
            bannerHandle = handle
            val topRow = row(context)
            val avatarView = createAvatar(context, profile, 64).apply {
                if (isMe && profile.avatarUrl.isNullOrBlank()) {
                    runCatching { ProfileAvatarHelper.loadBitmap(context) }.getOrNull()?.let { setBitmap(it) }
                }
            }
            topRow.addView(avatarView)
            topRow.addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                nameSlot = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
                addView(nameSlot)
                refreshBannerName()

                val place = listOf(profile.groupName, profile.schoolName)
                    .filter { it.isNotBlank() }
                    .joinToString(" • ")
                if (place.isNotBlank()) {
                    addView(tv(context, place, 12f, "#CBD5E1", top = 3))
                } else {
                    addView(tv(context, "Школа и класс не указаны", 12f, "#94A3B8", top = 3))
                }

                if (isMe && profile.friendCode.isNotBlank()) {
                    addView(TextView(context).apply {
                        text = "Код: ${profile.friendCode} • копировать"
                        textSize = 11.5f
                        setTypeface(null, Typeface.BOLD)
                        setTextColor(Color.parseColor(preset.accentHex))
                        background = roundedBg(preset.chipBgHex, preset.borderHex, 8, context)
                        setPadding(dp(context, 9), dp(context, 4), dp(context, 9), dp(context, 4))
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                        ).apply { topMargin = dp(context, 7) }
                        setOnClickListener {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("Код друга", profile.friendCode))
                            Toast.makeText(context, "Код ${profile.friendCode} скопирован", Toast.LENGTH_SHORT).show()
                        }
                    })
                }
            })
            contentCol.addView(topRow)
            handle.attachTopRow(topRow)
        }
        root.addView(bannerCard)

        // 3 плитки: Форма, Средний балл, Домашка
        val metricsRow = row(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(context, 10)
            }
        }

        fun metricTile(title: String, value: String, sub: String, subHex: String, marginEndDp: Int): LinearLayout =
            LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                background = roundedBg(t.bgSurface, t.border, 12, context)
                setPadding(dp(context, 8), dp(context, 10), dp(context, 8), dp(context, 10))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (marginEndDp > 0) marginEnd = dp(context, marginEndDp)
                }
                addView(tv(context, title, 11f, t.textMuted))
                addView(tv(context, value, 19f, t.textPrimary, bold = true, top = 2))
                addView(tv(context, sub, 10.5f, subHex, bold = true, top = 2).apply {
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                })
            }

        val formDelta = profile.formScore - profile.form14dScore
        val formSub = when {
            formDelta > 0 -> "+$formDelta за 14д"
            formDelta < 0 -> "$formDelta за 14д"
            else -> "14д: ${profile.form14dScore}"
        }
        val formSubHex = when {
            formDelta > 0 -> t.successText
            formDelta < 0 -> t.dangerText
            else -> t.textMuted
        }
        val avgStr = if (profile.overallAvg != null) String.format("%.2f", profile.overallAvg) else "—"

        metricsRow.addView(metricTile("Форма", "${profile.formScore}", formSub, formSubHex, 8))
        metricsRow.addView(metricTile("Ср. балл", avgStr, "из 5.00", t.textMuted, 8))
        metricsRow.addView(metricTile("Домашка", "${profile.hwPct}%", "выполнено", t.textMuted, 0))
        root.addView(metricsRow)

        // Сравнение с тобой
        if (!isMe && syncData != null) {
            val cmpCard = card(context, t.bgSurface, t.border, 14, bottom = 8)
            cmpCard.addView(tv(context, "Сравнение с тобой", 13f, t.textPrimary, bold = true))

            fun addCompareRow(label: String, theirText: String, myText: String, diffText: String, diffHex: String) {
                cmpCard.addView(row(context).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = dp(context, 6) }
                    addView(tv(context, label, 12f, t.textSecondary).apply {
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    })
                    addView(tv(context, "$theirText  vs  $myText", 12f, t.textPrimary, bold = true).apply {
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                        ).apply { marginEnd = dp(context, 8) }
                    })
                    addView(tv(context, diffText, 11.5f, diffHex, bold = true))
                })
            }

            val df = syncData.formScore - profile.formScore
            addCompareRow(
                "Форма",
                "${profile.formScore}",
                "${syncData.formScore}",
                when {
                    df > 0 -> "+$df у тебя"
                    df < 0 -> "$df у тебя"
                    else -> "ровно"
                },
                when {
                    df > 0 -> t.successText
                    df < 0 -> t.dangerText
                    else -> t.textMuted
                }
            )

            if (profile.overallAvg != null && syncData.overallAvg != null) {
                val da = syncData.overallAvg - profile.overallAvg
                val daText = when {
                    da > 0.005 -> "+${String.format("%.2f", da)}"
                    da < -0.005 -> String.format("%.2f", da)
                    else -> "ровно"
                }
                val daHex = when {
                    da > 0.005 -> t.successText
                    da < -0.005 -> t.dangerText
                    else -> t.textMuted
                }
                addCompareRow(
                    "Ср. балл",
                    String.format("%.2f", profile.overallAvg),
                    String.format("%.2f", syncData.overallAvg),
                    daText,
                    daHex
                )
            }

            val dhw = syncData.hwPct - profile.hwPct
            addCompareRow(
                "Домашка",
                "${profile.hwPct}%",
                "${syncData.hwPct}%",
                when {
                    dhw > 0 -> "+$dhw%"
                    dhw < 0 -> "$dhw%"
                    else -> "ровно"
                },
                when {
                    dhw > 0 -> t.successText
                    dhw < 0 -> t.dangerText
                    else -> t.textMuted
                }
            )

            root.addView(cmpCard)
        }

        if (!isMe && FriendsRepository.isMyDev(context) && profile.id.isNotBlank()) {
            var testerState = profile.isTester
            lateinit var testerActionBtn: Button
            testerActionBtn = compactBtn(
                context = context,
                label = if (testerState) "Снять значок TESTER" else "Выдать значок TESTER",
                textHex = if (testerState) t.dangerText else t.successText,
                fillHex = if (testerState) t.dangerBg else t.successBg,
                strokeHex = if (testerState) t.dangerBorder else t.successBorder
            ) {
                val nextState = !testerState
                testerActionBtn.isEnabled = false
                FriendsRepository.setUserTester(
                    context = context,
                    targetId = profile.id,
                    grant = nextState,
                    onDone = {
                        testerState = nextState
                        curIsTester = nextState
                        refreshBannerName()
                        testerActionBtn.isEnabled = true
                        testerActionBtn.text = if (testerState) "Снять значок TESTER" else "Выдать значок TESTER"
                        Toast.makeText(
                            context,
                            if (testerState) "Выдан TESTER" else "Снят TESTER",
                            Toast.LENGTH_SHORT
                        ).show()
                        onStyleUpdated?.invoke()
                    },
                    onError = { err ->
                        testerActionBtn.isEnabled = true
                        Toast.makeText(context, err, Toast.LENGTH_SHORT).show()
                    }
                )
            }
            root.addView(testerActionBtn.apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(context, 4); bottomMargin = dp(context, 4) }
            })
        }

        val updatedLabel = formatUpdatedAt(profile.updatedAt)
        if (updatedLabel.isNotBlank()) {
            root.addView(tv(context, "Обновлено: $updatedLabel", 11f, t.textMuted, top = 4))
        }

        val builder = AlertDialog.Builder(context, dialogTheme(t)).setView(scroll)

        when {
            incomingEntry != null -> {
                builder.setPositiveButton("Принять") { _, _ ->
                    onAcceptIncoming?.invoke(incomingEntry)
                }
                builder.setNeutralButton("Отклонить") { _, _ ->
                    onDeleteEntry?.invoke(incomingEntry)
                }
                builder.setNegativeButton("Закрыть", null)
            }
            friendEntry != null -> {
                builder.setPositiveButton("Закрыть", null)
                builder.setNegativeButton("Удалить из друзей") { _, _ ->
                    AlertDialog.Builder(context, dialogTheme(t))
                        .setTitle("Удалить из друзей?")
                        .setMessage("${profile.displayName} будет удалён из твоего списка.")
                        .setPositiveButton("Удалить") { _, _ ->
                            onDeleteEntry?.invoke(friendEntry)
                        }
                        .setNegativeButton("Отмена", null)
                        .show()
                }
            }
            outgoingEntry != null -> {
                builder.setPositiveButton("Закрыть", null)
                builder.setNegativeButton("Отменить заявку") { _, _ ->
                    onDeleteEntry?.invoke(outgoingEntry)
                }
            }
            !isMe && profile.friendCode.isNotBlank() &&
                    profile.id !in knownFriendIds && profile.id !in knownPendingIds -> {
                builder.setPositiveButton("+ В друзья") { _, _ ->
                    FriendsRepository.sendRequestByCode(
                        context = context,
                        rawCode = profile.friendCode,
                        syncData = syncData,
                        onSuccess = { entry ->
                            knownPendingIds = knownPendingIds + profile.id
                            onAddFriendEntry?.invoke(entry)
                            Toast.makeText(context, "Заявка отправлена: ${profile.displayName}", Toast.LENGTH_SHORT).show()
                        },
                        onError = { msg -> Toast.makeText(context, msg, Toast.LENGTH_SHORT).show() }
                    )
                }
                builder.setNegativeButton("Закрыть", null)
            }
            isMe -> {
                builder.setPositiveButton("Закрыть", null)
                builder.setNeutralButton("Оформление", null)
            }
            else -> {
                builder.setPositiveButton("Закрыть", null)
            }
        }

        val dlg = builder.create()
        if (isMe) {
            dlg.setOnShowListener {
                dlg.getButton(AlertDialog.BUTTON_NEUTRAL)?.setOnClickListener {
                    ProfileStyleEditorDialog.show(
                        context = context,
                        previewName = profile.displayName,
                        previewSub = listOf(profile.groupName, profile.schoolName).filter { it.isNotBlank() }.joinToString(" • "),
                        currentFormScore = profile.formScore
                    ) {
                        bannerHandle.updateStyle(ProfileStyleStore.get(context))
                        refreshBannerName()
                        onStyleUpdated?.invoke()
                    }
                }
            }
        }
        dlg.show()
    }

    @Suppress("UNUSED_PARAMETER")
    fun render(
        context: Context,
        container: LinearLayout,
        syncData: MyProfileSyncData?,
        localHomeworks: List<HomeworkItem> = emptyList(),
        onHomeworkImported: (HomeworkItem) -> Unit = {},
        onBadgeCountChanged: (Int) -> Unit = {}
    ) {
        val t = theme(context)
        container.removeAllViews()

        if (!SupabaseConfig.isConfigured()) {
            container.addView(card(context, t.bgCard, t.warnBorder).apply {
                addView(tv(context, "Нужно подключить Supabase", 16f, t.textPrimary, bold = true))
                addView(tv(
                    context,
                    "Вставь SUPABASE_URL и SUPABASE_ANON_KEY в объект SupabaseConfig в файле FriendsManager.kt.",
                    12.5f, t.textSecondary, top = 6
                ))
            })
            return
        }

        // Прогреваем известные ID из локального кэша сразу
        FriendsRepository.getCachedFriends(context)?.let { syncKnownSets(it) }

        // Переключатель вкладок: Друзья | Класс
        val tabsTrack = row(context).apply {
            background = roundedBg(t.bgSurfaceDeep, t.bgSurfaceDeep, 12, context)
            setPadding(dp(context, 4), dp(context, 4), dp(context, 4), dp(context, 4))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(context, 12) }
        }
        val tabFriends = TextView(context).apply {
            text = "Друзья"
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding(dp(context, 8), dp(context, 8), dp(context, 8), dp(context, 8))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(context, 4)
            }
        }
        val tabClass = TextView(context).apply {
            text = if (!syncData?.groupName.isNullOrBlank()) "Класс (${syncData!!.groupName})" else "Класс"
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding(dp(context, 8), dp(context, 8), dp(context, 8), dp(context, 8))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        tabsTrack.addView(tabFriends)
        tabsTrack.addView(tabClass)
        container.addView(tabsTrack)

        val bodyHost = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        container.addView(bodyHost)

        fun updateTabStyles() {
            val isFr = activeTab == 0
            tabFriends.background = if (isFr) roundedBg(t.accentSoftBg, t.accentSoftBg, 9, context) else null
            tabFriends.setTextColor(Color.parseColor(if (isFr) t.accentText else t.textMuted))
            tabFriends.setTypeface(null, if (isFr) Typeface.BOLD else Typeface.NORMAL)

            tabClass.background = if (!isFr) roundedBg(t.accentSoftBg, t.accentSoftBg, 9, context) else null
            tabClass.setTextColor(Color.parseColor(if (!isFr) t.accentText else t.textMuted))
            tabClass.setTypeface(null, if (!isFr) Typeface.BOLD else Typeface.NORMAL)
        }

        fun renderFriendsTab() {
            val tabGen = ++renderGeneration
            bodyHost.removeAllViews()
            val myCode = FriendsRepository.getOrCreateFriendCode(context)
            val myCard = card(context, t.bgCardElevated, t.borderStrong, 18, bottom = 12)
            myCard.addView(row(context).apply {

                var secretTapCount = 0
                var secretLastTapMs = 0L
                addView(LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    addView(tv(context, "Твой код друга", 11.5f, t.textMuted))
                    addView(tv(context, myCode, 22f, t.textPrimary, bold = true, top = 2))
                    setOnClickListener {
                        if (FriendsRepository.isMyDev(context)) return@setOnClickListener
                        val now = System.currentTimeMillis()
                        secretTapCount = if (now - secretLastTapMs <= 1200L) secretTapCount + 1 else 1
                        secretLastTapMs = now
                        if (secretTapCount >= 5) {
                            secretTapCount = 0
                            val secretInput = EditText(context).apply {
                                hint = "Секретный пароль"
                                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                                setTextColor(Color.parseColor(t.textPrimary))
                                setHintTextColor(Color.parseColor(t.textMuted))
                                setPadding(dp(context, 14), dp(context, 10), dp(context, 14), dp(context, 10))
                            }
                            AlertDialog.Builder(context, dialogTheme(t))
                                .setTitle("Восстановление DEV")
                                .setView(secretInput)
                                .setPositiveButton("Войти") { _, _ ->
                                    FriendsRepository.claimDevWithSecret(
                                        context = context,
                                        secret = secretInput.text.toString(),
                                        onSuccess = {
                                            Toast.makeText(context, "DEV-доступ восстановлен", Toast.LENGTH_SHORT).show()
                                            renderFriendsTab()
                                        },
                                        onError = { err ->
                                            Toast.makeText(context, err, Toast.LENGTH_SHORT).show()
                                        }
                                    )
                                }
                                .setNegativeButton("Отмена", null)
                                .show()
                        }
                    }
                })
                if (FriendsRepository.isMyDev(context)) {
                    addView(compactBtn(context, "DEV", "#E0F2FE", "#0284C7", "#7DD3FC") {
                        DevAdminDialog.show(context) { renderFriendsTab() }
                    }.apply {
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                        ).apply { marginEnd = dp(context, 6) }
                    })
                }
                addView(compactBtn(context, "Копировать", t.accentText, t.accentSoftBg, t.accent) {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("Код друга", myCode))
                    Toast.makeText(context, "Код $myCode скопирован", Toast.LENGTH_SHORT).show()
                })
            })
            bodyHost.addView(myCard)

            val addCard = card(context, t.bgCard, t.border, 16, bottom = 12)
            addCard.addView(tv(context, "Добавить друга по коду", 14f, t.textPrimary, bold = true))
            val codeInput = EditText(context).apply {
                hint = "Например, K7M-4P2"
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
                setTextColor(Color.parseColor(t.textPrimary))
                setHintTextColor(Color.parseColor(t.textMuted))
                textSize = 14f
                background = roundedBg(t.inputBg, t.borderStrong, 10, context)
                setPadding(dp(context, 12), dp(context, 9), dp(context, 12), dp(context, 9))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = dp(context, 8)
                }
            }
            val listHost = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

            var currentResult: FriendsLoadResult? = FriendsRepository.getCachedFriends(context)
            var isSyncing = false
            var refreshBtnView: TextView? = null
            var lastSyncError: String? = null
            var errorHintView: TextView? = null

            fun updateRefreshLabel() {
                refreshBtnView?.apply {
                    text = if (isSyncing) "Обновление…" else "Обновить"
                    setTextColor(Color.parseColor(if (isSyncing) t.textMuted else t.accentText))
                    isEnabled = !isSyncing
                }
            }

            lateinit var renderContent: (FriendsLoadResult) -> Unit
            lateinit var syncInBackground: (Boolean) -> Unit

            fun handleAcceptOptimistic(entry: FriendshipEntry) {
                val prev = currentResult ?: return
                val updated = prev.copy(
                    incoming = prev.incoming.filterNot { it.friendshipId == entry.friendshipId },
                    friends = (prev.friends + entry.copy(status = "accepted"))
                        .sortedByDescending { it.otherProfile.formScore }
                )
                FriendsRepository.saveFriendsCache(context, updated, updateTimestamp = false)
                renderContent(updated)

                FriendsRepository.acceptRequest(
                    context = context,
                    friendshipId = entry.friendshipId,
                    onDone = { },
                    onError = { err ->
                        FriendsRepository.saveFriendsCache(context, prev, updateTimestamp = false)
                        if (tabGen == renderGeneration) renderContent(prev)
                        Toast.makeText(context, err, Toast.LENGTH_SHORT).show()
                    }
                )
            }

            fun handleDeleteOptimistic(entry: FriendshipEntry) {
                val prev = currentResult ?: return
                val updated = prev.copy(
                    friends = prev.friends.filterNot { it.friendshipId == entry.friendshipId },
                    incoming = prev.incoming.filterNot { it.friendshipId == entry.friendshipId },
                    outgoing = prev.outgoing.filterNot { it.friendshipId == entry.friendshipId }
                )
                FriendsRepository.saveFriendsCache(context, updated, updateTimestamp = false)
                renderContent(updated)

                if (entry.friendshipId.isBlank()) {
                    syncInBackground(true)
                    return
                }
                FriendsRepository.deleteFriendship(
                    context = context,
                    friendshipId = entry.friendshipId,
                    onDone = { },
                    onError = { err ->
                        FriendsRepository.saveFriendsCache(context, prev, updateTimestamp = false)
                        if (tabGen == renderGeneration) renderContent(prev)
                        Toast.makeText(context, err, Toast.LENGTH_SHORT).show()
                    }
                )
            }

            renderContent = { res ->
                currentResult = res
                syncKnownSets(res)
                onBadgeCountChanged(res.incoming.size)
                listHost.removeAllViews()

                if (res.incoming.isNotEmpty()) {
                    listHost.addView(tv(context, "Входящие заявки (${res.incoming.size})", 14.5f, t.textPrimary, bold = true).apply {
                        setPadding(0, dp(context, 4), 0, dp(context, 6))
                    })
                    res.incoming.forEach { entry ->
                        val p = entry.otherProfile
                        val c = card(context, t.bgCard, t.accent, 14, bottom = 8)
                        c.addView(row(context).apply {
                            addView(createAvatar(context, p, 38))
                            addView(LinearLayout(context).apply {
                                orientation = LinearLayout.VERTICAL
                                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                                addView(
                                    ProfileStyleUi.buildNameWithBadges(
                                        context = context,
                                        name = p.displayName,
                                        sizeSp = 14f,
                                        colorHex = t.textPrimary,
                                        isDev = p.isDevAccount(),
                                        isTester = p.isTester,
                                        formBadge = p.activeFormBadge(),
                                        compact = true
                                    )
                                )
                                val sub = listOf(p.groupName, p.friendCode).filter { it.isNotBlank() }.joinToString(" • ")
                                addView(tv(context, sub, 11.5f, t.textMuted))
                            })
                            addView(compactBtn(context, "Нет", t.dangerText, t.dangerBg, t.dangerBorder) {
                                handleDeleteOptimistic(entry)
                            }.apply {
                                layoutParams = LinearLayout.LayoutParams(
                                    ViewGroup.LayoutParams.WRAP_CONTENT,
                                    ViewGroup.LayoutParams.WRAP_CONTENT
                                ).apply { marginEnd = dp(context, 6) }
                            })
                            addView(compactBtn(context, "Да", t.successText, t.successBg, t.successBorder) {
                                handleAcceptOptimistic(entry)
                            })
                        })
                        c.setOnClickListener {
                            showProfileDialog(
                                context, t, p, isMe = false, syncData = syncData,
                                incomingEntry = entry,
                                onAcceptIncoming = { handleAcceptOptimistic(it) },
                                onDeleteEntry = { handleDeleteOptimistic(it) },
                                onStyleUpdated = { FriendsRepository.getCachedFriends(context)?.let { renderContent(it) } }
                            )
                        }
                        listHost.addView(c)
                    }
                }

                listHost.addView(row(context).apply {
                    setPadding(0, dp(context, 4), 0, dp(context, 6))
                    addView(tv(context, "Друзья (${res.friends.size})", 15.5f, t.textPrimary, bold = true).apply {
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    })
                    val rBtn = tv(context, "Обновить", 12f, t.accentText, bold = true).apply {
                        setOnClickListener { syncInBackground(true) }
                    }
                    refreshBtnView = rBtn
                    updateRefreshLabel()
                    addView(rBtn)
                })
                val errTv = tv(context, "", 11.5f, t.dangerText).apply {
                    setPadding(0, 0, 0, dp(context, 6))
                    if (lastSyncError.isNullOrBlank()) {
                        visibility = View.GONE
                    } else {
                        text = "Причина: $lastSyncError"
                        visibility = View.VISIBLE
                    }
                }
                errorHintView = errTv
                listHost.addView(errTv)

                if (res.friends.isEmpty()) {
                    listHost.addView(card(context, t.bgCard, t.border, 14, bottom = 10).apply {
                        addView(tv(context, "Пока никого нет", 13.5f, t.textPrimary, bold = true))
                        addView(tv(context, "Отправь свой код $myCode другу или введи его код выше.", 12f, t.textMuted, top = 4))
                    })
                } else {
                    res.friends.forEach { entry ->
                        val p = entry.otherProfile
                        val c = card(context, t.bgCard, t.border, 14, bottom = 8)
                        c.addView(row(context).apply {
                            addView(createAvatar(context, p, 42))
                            addView(LinearLayout(context).apply {
                                orientation = LinearLayout.VERTICAL
                                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                                addView(
                                    ProfileStyleUi.buildNameWithBadges(
                                        context = context,
                                        name = p.displayName,
                                        sizeSp = 14.5f,
                                        colorHex = t.textPrimary,
                                        isDev = p.isDevAccount(),
                                        isTester = p.isTester,
                                        formBadge = p.activeFormBadge(),
                                        compact = true
                                    )
                                )
                                addView(tv(context, buildProfileSubtitle(p, includeGroup = true), 11.5f, t.textMuted, top = 2))
                            })
                            addView(LinearLayout(context).apply {
                                orientation = LinearLayout.VERTICAL
                                gravity = Gravity.END
                                addView(tv(context, "${p.formScore}", 19f, t.textPrimary, bold = true))
                                addView(tv(context, "из 100", 10f, t.textMuted))
                            })
                        })
                        c.setOnClickListener {
                            showProfileDialog(
                                context, t, p, isMe = false, syncData = syncData,
                                friendEntry = entry,
                                onDeleteEntry = { handleDeleteOptimistic(it) },
                                onStyleUpdated = { FriendsRepository.getCachedFriends(context)?.let { renderContent(it) } }
                            )
                        }
                        c.setOnLongClickListener {
                            AlertDialog.Builder(context, dialogTheme(t))
                                .setTitle("Удалить из друзей?")
                                .setMessage("${p.displayName} будет удалён из твоего списка.")
                                .setPositiveButton("Удалить") { _, _ ->
                                    handleDeleteOptimistic(entry)
                                }
                                .setNegativeButton("Отмена", null)
                                .show()
                            true
                        }
                        listHost.addView(c)
                    }
                }

                if (res.outgoing.isNotEmpty()) {
                    listHost.addView(tv(context, "Ждут ответа (${res.outgoing.size})", 13.5f, t.textMuted, bold = true).apply {
                        setPadding(0, dp(context, 8), 0, dp(context, 6))
                    })
                    res.outgoing.forEach { entry ->
                        val p = entry.otherProfile
                        val c = card(context, t.bgSurface, t.border, 12, bottom = 6)
                        c.addView(row(context).apply {
                            addView(
                                ProfileStyleUi.buildNameWithBadges(
                                    context = context,
                                    name = "${p.displayName} (${p.friendCode})",
                                    sizeSp = 12.5f,
                                    colorHex = t.textSecondary,
                                    isDev = p.isDevAccount(),
                                    isTester = p.isTester,
                                    formBadge = p.activeFormBadge(),
                                    compact = true
                                ).apply {
                                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                                }
                            )
                            addView(tv(context, "Отменить", 11.5f, t.dangerText, bold = true).apply {
                                setOnClickListener { handleDeleteOptimistic(entry) }
                            })
                        })
                        c.setOnClickListener {
                            showProfileDialog(
                                context, t, p, isMe = false, syncData = syncData,
                                outgoingEntry = entry,
                                onDeleteEntry = { handleDeleteOptimistic(it) },
                                onStyleUpdated = { FriendsRepository.getCachedFriends(context)?.let { renderContent(it) } }
                            )
                        }
                        listHost.addView(c)
                    }
                }
            }

            syncInBackground = { force ->
                if (!isSyncing && (force || currentResult == null || FriendsRepository.getFriendsCacheAgeMs(context) >= AUTO_SYNC_TTL_MS)) {
                    isSyncing = true
                    lastSyncError = null
                    errorHintView?.visibility = View.GONE
                    updateRefreshLabel()
                    if (currentResult == null) {
                        listHost.removeAllViews()
                        listHost.addView(card(context, t.bgCard, t.border).apply {
                            addView(tv(context, "Загружаем друзей…", 12.5f, t.textMuted))
                        })
                    }
                    FriendsRepository.loadAndSyncFriends(
                        context = context,
                        syncData = syncData,
                        onSuccess = { fresh ->
                            isSyncing = false
                            if (tabGen != renderGeneration) return@loadAndSyncFriends
                            lastSyncError = null
                            errorHintView?.visibility = View.GONE
                            val cur = currentResult
                            val uiChanged = cur == null ||
                                    fresh.friends != cur.friends ||
                                    fresh.incoming != cur.incoming ||
                                    fresh.outgoing != cur.outgoing
                            if (uiChanged) {
                                renderContent(fresh)
                            } else {
                                currentResult = fresh
                                syncKnownSets(fresh)
                                updateRefreshLabel()
                            }
                        },
                        onError = { msg ->
                            isSyncing = false
                            if (tabGen != renderGeneration) return@loadAndSyncFriends
                            lastSyncError = msg
                            updateRefreshLabel()
                            if (currentResult == null) {
                                listHost.removeAllViews()
                                listHost.addView(card(context, t.dangerBg, t.dangerBorder, 14).apply {
                                    addView(tv(context, "Не удалось загрузить", 13.5f, t.dangerText, bold = true))
                                    addView(tv(context, msg, 12f, t.textSecondary, top = 4))
                                    addView(compactBtn(context, "Повторить", t.accentText, t.accentSoftBg, t.accent) {
                                        syncInBackground(true)
                                    }.apply {
                                        layoutParams = LinearLayout.LayoutParams(
                                            ViewGroup.LayoutParams.WRAP_CONTENT,
                                            ViewGroup.LayoutParams.WRAP_CONTENT
                                        ).apply { topMargin = dp(context, 8) }
                                    })
                                })
                            } else {
                                refreshBtnView?.apply {
                                    text = "Ошибка • Повторить"
                                    setTextColor(Color.parseColor(t.dangerText))
                                }
                                errorHintView?.apply {
                                    text = "Причина: $msg"
                                    visibility = View.VISIBLE
                                }
                                if (force) Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            }
                        }
                    )
                }
            }

            val addBtn = compactBtn(context, "Добавить", t.primaryBtnText, t.primaryBtnFill, t.primaryBtnStroke) {
                FriendsRepository.sendRequestByCode(
                    context = context,
                    rawCode = codeInput.text.toString(),
                    syncData = syncData,
                    onSuccess = { entry ->
                        codeInput.setText("")
                        Toast.makeText(context, "Заявка отправлена: ${entry.otherProfile.displayName}", Toast.LENGTH_SHORT).show()
                        val cur = currentResult
                        if (cur != null) {
                            val updated = cur.copy(
                                outgoing = cur.outgoing.filterNot { it.otherProfile.id == entry.otherProfile.id } + entry
                            )
                            FriendsRepository.saveFriendsCache(context, updated, updateTimestamp = false)
                            renderContent(updated)
                        } else {
                            syncInBackground(true)
                        }
                    },
                    onError = { msg -> Toast.makeText(context, msg, Toast.LENGTH_SHORT).show() }
                )
            }
            addCard.addView(row(context).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(context, 8) }
                addView(codeInput)
                addView(addBtn)
            })
            bodyHost.addView(addCard)
            bodyHost.addView(listHost)

            // Мгновенно рисуем локальный кэш, затем при необходимости тихо обновляем в фоне
            val cached = currentResult
            if (cached != null) {
                renderContent(cached)
            }
            syncInBackground(false)
        }

        fun renderClassTab() {
            val tabGen = ++renderGeneration
            bodyHost.removeAllViews()
            if (syncData == null || syncData.schoolName.isBlank() || syncData.groupName.isBlank()) {
                bodyHost.addView(card(context, t.bgCard, t.border, 16).apply {
                    addView(tv(context, "Класс пока не определён", 15f, t.textPrimary, bold = true))
                    addView(tv(
                        context,
                        "Синхронизируй Дневник.ру в личном кабинете, чтобы мы автоматически определили твою школу и класс.",
                        12.5f, t.textMuted, top = 6
                    ))
                })
                return
            }

            val classHost = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
            bodyHost.addView(classHost)

            var currentClass: ClassLoadResult? = FriendsRepository.getCachedClass(context, syncData)
            var isSyncingClass = false
            var refreshClassBtn: TextView? = null
            var lastClassError: String? = null
            var classErrorHintView: TextView? = null

            fun updateClassRefreshLabel() {
                refreshClassBtn?.apply {
                    text = if (isSyncingClass) "Обновление…" else "Обновить"
                    setTextColor(Color.parseColor(if (isSyncingClass) t.textMuted else t.accentText))
                    isEnabled = !isSyncingClass
                }
            }

            lateinit var syncClassInBackground: (Boolean) -> Unit

            fun renderClassContent(res: ClassLoadResult) {
                currentClass = res
                classHost.removeAllViews()

                // Шапка класса
                classHost.addView(card(context, t.bgCardElevated, t.borderStrong, 16, bottom = 12).apply {
                    addView(row(context).apply {
                        addView(LinearLayout(context).apply {
                            orientation = LinearLayout.VERTICAL
                            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                            addView(tv(context, "Класс ${syncData.groupName}", 17f, t.textPrimary, bold = true))
                            addView(tv(context, syncData.schoolName, 11.5f, t.textMuted, top = 2))
                        })
                        val rBtn = tv(context, "Обновить", 12f, t.accentText, bold = true).apply {
                            setOnClickListener { syncClassInBackground(true) }
                        }
                        refreshClassBtn = rBtn
                        updateClassRefreshLabel()
                        addView(rBtn)
                    })
                })

                val clsErrTv = tv(context, "", 11.5f, t.dangerText).apply {
                    setPadding(0, 0, 0, dp(context, 6))
                    if (lastClassError.isNullOrBlank()) {
                        visibility = View.GONE
                    } else {
                        text = "Причина: $lastClassError"
                        visibility = View.VISIBLE
                    }
                }
                classErrorHintView = clsErrTv
                classHost.addView(clsErrTv)

                // Рейтинг одноклассников
                classHost.addView(tv(context, "Рейтинг класса (${res.classmates.size})", 15f, t.textPrimary, bold = true).apply {
                    setPadding(0, dp(context, 2), 0, dp(context, 6))
                })
                res.classmates.forEachIndexed { idx, p ->
                    val isMe = p.id == res.myUserId
                    val c = card(
                        context,
                        if (isMe) t.accentSoftBg else t.bgCard,
                        if (isMe) t.accent else t.border,
                        14,
                        bottom = 7
                    )
                    c.addView(row(context).apply {
                        addView(tv(context, "${idx + 1}", 14f, if (idx < 3) t.accentText else t.textMuted, bold = true).apply {
                            minWidth = dp(context, 20)
                            gravity = Gravity.CENTER
                            layoutParams = LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.WRAP_CONTENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT
                            ).apply { marginEnd = dp(context, 8) }
                        })
                        addView(createAvatar(context, p, 40))
                        addView(LinearLayout(context).apply {
                            orientation = LinearLayout.VERTICAL
                            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                            val nameLabel = if (isMe) "${p.displayName} (ты)" else p.displayName
                            val myLocalStyle = if (isMe) ProfileStyleStore.get(context) else null
                            val badgePreset = if (isMe && myLocalStyle != null) {
                                ProfileStyleCatalog.resolveActiveFormBadge(myLocalStyle.formBadgeId, p.formScore)
                            } else {
                                p.activeFormBadge()
                            }
                            addView(
                                ProfileStyleUi.buildNameWithBadges(
                                    context = context,
                                    name = nameLabel,
                                    sizeSp = 14f,
                                    colorHex = t.textPrimary,
                                    isDev = if (isMe) FriendsRepository.isMyDevBadgeVisible(context) else p.isDevAccount(),
                                    isTester = p.isTester,
                                    formBadge = badgePreset,
                                    compact = true
                                )
                            )
                            addView(tv(context, buildProfileSubtitle(p, includeGroup = false), 11.5f, t.textMuted, top = 2))
                        })
                        addView(LinearLayout(context).apply {
                            orientation = LinearLayout.VERTICAL
                            gravity = Gravity.END
                            addView(tv(context, "${p.formScore}", 18.5f, t.textPrimary, bold = true))
                            addView(tv(context, "из 100", 10f, t.textMuted))
                        })
                    })
                    c.setOnClickListener {
                        showProfileDialog(
                            context, t, p, isMe = isMe, syncData = syncData,
                            onStyleUpdated = {
                                FriendsRepository.getCachedClass(context, syncData)?.let { renderClassContent(it) }
                            }
                        )
                    }
                    classHost.addView(c)
                }
            }

            syncClassInBackground = { force ->
                if (!isSyncingClass && (force || currentClass == null || FriendsRepository.getClassCacheAgeMs(context, syncData) >= AUTO_SYNC_TTL_MS)) {
                    isSyncingClass = true
                    lastClassError = null
                    classErrorHintView?.visibility = View.GONE
                    updateClassRefreshLabel()
                    if (currentClass == null) {
                        classHost.removeAllViews()
                        classHost.addView(card(context, t.bgCard, t.border).apply {
                            addView(tv(context, "Загружаем ${syncData.groupName}…", 12.5f, t.textMuted))
                        })
                    }
                    FriendsRepository.loadClass(
                        context = context,
                        syncData = syncData,
                        onSuccess = { fresh ->
                            isSyncingClass = false
                            lastClassError = null
                            if (tabGen != renderGeneration) return@loadClass
                            classErrorHintView?.visibility = View.GONE
                            val cur = currentClass
                            val uiChanged = cur == null ||
                                    fresh.myUserId != cur.myUserId ||
                                    fresh.classmates.map { it.copy(updatedAt = "") } !=
                                    cur.classmates.map { it.copy(updatedAt = "") }
                            if (uiChanged) {
                                renderClassContent(fresh)
                            } else {
                                currentClass = fresh
                                updateClassRefreshLabel()
                            }
                        },
                        onError = { msg ->
                            isSyncingClass = false
                            if (tabGen != renderGeneration) return@loadClass
                            updateClassRefreshLabel()
                            if (currentClass == null) {
                                classHost.removeAllViews()
                                classHost.addView(card(context, t.dangerBg, t.dangerBorder, 14).apply {
                                    addView(tv(context, "Не удалось загрузить класс", 13.5f, t.dangerText, bold = true))
                                    addView(tv(context, msg, 12f, t.textSecondary, top = 4))
                                    addView(compactBtn(context, "Повторить", t.accentText, t.accentSoftBg, t.accent) {
                                        syncClassInBackground(true)
                                    }.apply {
                                        layoutParams = LinearLayout.LayoutParams(
                                            ViewGroup.LayoutParams.WRAP_CONTENT,
                                            ViewGroup.LayoutParams.WRAP_CONTENT
                                        ).apply { topMargin = dp(context, 8) }
                                    })
                                })
                            } else {
                                lastClassError = msg
                                refreshClassBtn?.apply {
                                    text = "Ошибка • Повторить"
                                    setTextColor(Color.parseColor(t.dangerText))
                                }
                                classErrorHintView?.apply {
                                    text = "Причина: $msg"
                                    visibility = View.VISIBLE
                                }
                                if (force) Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            }
                        }
                    )
                }
            }

            val cached = currentClass
            if (cached != null) {
                renderClassContent(cached)
            }
            syncClassInBackground(false)
        }

        tabFriends.setOnClickListener {
            if (activeTab != 0) {
                activeTab = 0
                updateTabStyles()
                renderFriendsTab()
            }
        }
        tabClass.setOnClickListener {
            if (activeTab != 1) {
                activeTab = 1
                updateTabStyles()
                renderClassTab()
            }
        }

        updateTabStyles()
        if (activeTab == 0) renderFriendsTab() else renderClassTab()
    }
}