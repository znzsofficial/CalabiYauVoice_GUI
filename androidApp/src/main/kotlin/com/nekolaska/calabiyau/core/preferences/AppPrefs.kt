package com.nekolaska.calabiyau.core.preferences

import android.content.Context
import android.content.SharedPreferences
import android.os.Environment
import java.io.File
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

/**
 * Android 端应用偏好存储，使用 SharedPreferences 持久化。
 */
object AppPrefs {

    private const val PREFS_NAME = "calabiyau_prefs"

    /** 底栏样式：0=DockedToolbar（悬浮工具栏）, 1=BottomAppBar（经典导航栏） */
    const val BAR_STYLE_DOCKED_TOOLBAR = 0
    const val BAR_STYLE_BOTTOM_APP_BAR = 1

    /** 主题模式：0=跟随系统, 1=浅色, 2=深色 */
    const val THEME_SYSTEM = 0
    const val THEME_LIGHT = 1
    const val THEME_DARK = 2

    /** 首页快捷入口布局：0=网格大卡, 1=六按钮 */
    const val HOME_QUICK_LAYOUT_GRID = 0
    const val HOME_QUICK_LAYOUT_BUTTONS = 1

    /** 启动器图标主题：0=品牌深色, 1=系统强调色 */
    const val LAUNCHER_ICON_BRAND = 0
    const val LAUNCHER_ICON_SYSTEM = 1

    /**
     * 自定义主题种子色（ARGB Int）。
     * [SEED_WALLPAPER] (-1) = 跟随背景图主题色（默认）
     * 0 = 使用系统动态取色 / 默认配色
     * 其余值由 explicitSeedArgb 解码；不按 Int 正负判断是否为自定义颜色。
     */
    const val SEED_WALLPAPER = -1

    private lateinit var prefs: SharedPreferences
    private lateinit var appContext: Context
    private lateinit var wallpaperPreference: ObservablePreference<String?>
    private lateinit var concurrencyPreference: ObservablePreference<Int>
    private lateinit var desktopModePreference: ObservablePreference<Boolean>
    private lateinit var autoRefreshPreference: ObservablePreference<Boolean>
    private val quickEntryIds = MutableStateFlow<List<String>>(emptyList())
    private val quickEntryLayout = MutableStateFlow(HOME_QUICK_LAYOUT_GRID)

    fun init(context: Context) {
        appContext = context.applicationContext
        prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        wallpaperPreference = ObservablePreference(prefs.getString("wallpaperUrl", null)) { value ->
            prefs.edit { putString("wallpaperUrl", value) }
        }
        concurrencyPreference = ObservablePreference(prefs.getInt("maxConcurrency", 8).coerceIn(1, 32)) { value ->
            prefs.edit { putInt("maxConcurrency", value) }
        }
        desktopModePreference = observableFlag("wikiDesktopMode")
        autoRefreshPreference = observableFlag("wallpaperAutoRefresh")
        quickEntryIds.value = readHomeQuickEntryIds()
        quickEntryLayout.value = readHomeQuickEntryLayout()
    }

    private fun observableFlag(key: String) = ObservablePreference(prefs.getBoolean(key, false)) { value ->
        prefs.edit { putBoolean(key, value) }
    }

    private fun readHomeQuickEntryIds(): List<String> =
        prefs.getString("homeQuickEntryIds", null)
            ?.split("|||")
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?.take(6)
            ?: emptyList()

    private fun readHomeQuickEntryLayout(): Int =
        if (prefs.getInt("homeQuickEntryLayout", HOME_QUICK_LAYOUT_GRID) == HOME_QUICK_LAYOUT_BUTTONS) {
            HOME_QUICK_LAYOUT_BUTTONS
        } else {
            HOME_QUICK_LAYOUT_GRID
        }

    private fun intPref(def: Int = 0) = object : ReadWriteProperty<Any?, Int> {
        override fun getValue(thisRef: Any?, property: KProperty<*>) = prefs.getInt(property.name, def)
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: Int) = prefs.edit { putInt(property.name, value) }
    }

    private fun floatPref(def: Float = 0f) = object : ReadWriteProperty<Any?, Float> {
        override fun getValue(thisRef: Any?, property: KProperty<*>) = prefs.getFloat(property.name, def)
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: Float) = prefs.edit { putFloat(property.name, value) }
    }

    private fun booleanPref(def: Boolean = false) = object : ReadWriteProperty<Any?, Boolean> {
        override fun getValue(thisRef: Any?, property: KProperty<*>) = prefs.getBoolean(property.name, def)
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: Boolean) = prefs.edit { putBoolean(property.name, value) }
    }

    private fun stringPref(def: String? = null) = object : ReadWriteProperty<Any?, String?> {
        override fun getValue(thisRef: Any?, property: KProperty<*>) = prefs.getString(property.name, def)
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: String?) = prefs.edit { putString(property.name, value) }
    }

    var usageStatsEnabled by booleanPref(true)

    private fun stringSetPref(def: Set<String> = emptySet()) = object : ReadWriteProperty<Any?, Set<String>> {
        override fun getValue(thisRef: Any?, property: KProperty<*>) = prefs.getStringSet(property.name, def) ?: def
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: Set<String>) = prefs.edit { putStringSet(property.name, value) }
    }

    private fun longPref(def: Long = 0L) = object : ReadWriteProperty<Any?, Long> {
        override fun getValue(thisRef: Any?, property: KProperty<*>) = prefs.getLong(property.name, def)
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: Long) = prefs.edit { putLong(property.name, value) }
    }

    private fun constrainedIntPref(def: Int, min: Int, max: Int) = object : ReadWriteProperty<Any?, Int> {
        override fun getValue(thisRef: Any?, property: KProperty<*>) = prefs.getInt(property.name, def)
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: Int) = prefs.edit { putInt(property.name, value.coerceIn(min, max)) }
    }

    private fun constrainedFloatPref(def: Float, min: Float, max: Float) = object : ReadWriteProperty<Any?, Float> {
        override fun getValue(thisRef: Any?, property: KProperty<*>) = prefs.getFloat(property.name, def)
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: Float) = prefs.edit { putFloat(property.name, value.coerceIn(min, max)) }
    }

    /**
     * 默认保存路径：优先使用公共 Downloads/CalabiYauVoice，
     * 若不可用则回退到应用专属外部存储目录。
     */
    private val defaultSavePath: String
        get() {
            val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            val preferred = File(downloadsDir, "CalabiYauVoice")
            // 尝试确保目录存在；若公共目录不可写则回退
            if (preferred.exists() || preferred.mkdirs()) return preferred.absolutePath
            return File(appContext.getExternalFilesDir(null), "CalabiYauVoice").absolutePath
        }

    var savePath: String
        get() = prefs.getString("savePath", null) ?: defaultSavePath
        set(value) = prefs.edit { putString("savePath", value) }

    val maxConcurrencyState get() = concurrencyPreference.state
    var maxConcurrency: Int
        get() = concurrencyPreference.value
        set(value) { concurrencyPreference.value = value.coerceIn(1, 32) }

    var themeMode by intPref(THEME_SYSTEM)

    /** 搜索历史（最多 20 条，逗号分隔存储） */
    var searchHistory: List<String>
        get() = prefs.getString("searchHistory", null)
            ?.split("|||")
            ?.filter { it.isNotBlank() }
            ?: emptyList()
        set(value) = prefs.edit {
            putString("searchHistory", value.take(20).joinToString("|||"))
        }

    fun addSearchHistory(keyword: String) {
        val trimmed = keyword.trim()
        if (trimmed.isBlank()) return
        val current = searchHistory.toMutableList()
        current.remove(trimmed) // 去重
        current.add(0, trimmed) // 置顶
        searchHistory = current.take(20)
    }

    fun clearSearchHistory() {
        searchHistory = emptyList()
    }

    var favoriteCharacters by stringSetPref()

    fun toggleFavorite(name: String) {
        val current = favoriteCharacters.toMutableSet()
        if (name in current) current.remove(name) else current.add(name)
        favoriteCharacters = current
    }

    var bottomBarStyle by intPref(BAR_STYLE_BOTTOM_APP_BAR)
    var offlineCacheNeverExpire by booleanPref(false)
    var customSeedColor by intPref(SEED_WALLPAPER)
    val wikiDesktopModeState get() = desktopModePreference.state
    var wikiDesktopMode: Boolean
        get() = desktopModePreference.value
        set(value) { desktopModePreference.value = value }

    var downloadHistoryJson: String
        get() = prefs.getString("downloadHistoryJson", "[]") ?: "[]"
        set(value) = prefs.edit { putString("downloadHistoryJson", value) }

    var pendingResourceDownload by stringPref()
    /** Journal must reach disk before the first request; never put this data in a cache directory. */
    fun persistResourceDownload(value: String?): Boolean = prefs.edit().putString("pendingResourceDownload", value).commit()

    val pendingAppUpdateInstallJson: String?
        get() = prefs.getString("pendingAppUpdateInstallJson", null)

    /** Synchronous write-ahead record; call from Dispatchers.IO before opening the installer. */
    @Synchronized
    fun persistPendingAppUpdateInstall(value: String): Boolean =
        prefs.edit().putString("pendingAppUpdateInstallJson", value).commit()

    @Synchronized
    fun clearPendingAppUpdateInstall(expected: String): Boolean =
        pendingAppUpdateInstallJson == expected && prefs.edit().remove("pendingAppUpdateInstallJson").commit()

    var liquidGlassEnabled by booleanPref(false)
    var highReadabilityDrawer by booleanPref(false)

    var launcherIconTheme: Int
        get() = prefs.getInt("launcherIconTheme", LAUNCHER_ICON_BRAND)
        set(value) = prefs.edit {
            putInt("launcherIconTheme", if (value == LAUNCHER_ICON_SYSTEM) LAUNCHER_ICON_SYSTEM else LAUNCHER_ICON_BRAND)
        }

    val wallpaperUrlState get() = wallpaperPreference.state
    var wallpaperUrl: String?
        get() = wallpaperPreference.value
        set(value) { wallpaperPreference.value = value }
    val wallpaperAutoRefreshState get() = autoRefreshPreference.state
    var wallpaperAutoRefresh: Boolean
        get() = autoRefreshPreference.value
        set(value) { autoRefreshPreference.value = value }
    var wallpaperSeedColorCache by intPref(0)
    var wallpaperSeedColorUrl by stringPref()
    var anonymousNickname by stringPref()
    var boardPostAsGuest by booleanPref()
    var boardLastIdentity by stringPref()
    var anonymousGuestId by stringPref()
    var messageBoardDraftsJson by stringPref()
    /** Write-ahead barrier for a pending network mutation. Call on an IO dispatcher. */
    fun flushMessageBoardDrafts(): Boolean = prefs.edit().putString("messageBoardDraftsJson", messageBoardDraftsJson).commit()
    var lastUpdateCheck by longPref(0L)

    val dismissedUpdateKey: String? get() = prefs.getString("dismissedUpdateKey", null)
    val deferredUpdateAt: Long? get() = prefs.getLong("deferredUpdateAt", 0L).takeIf { it > 0L }

    /** A dismissed version without a reminder time was explicitly skipped. */
    fun saveUpdateReminder(key: String, deferredAt: Long?) = prefs.edit {
        putString("dismissedUpdateKey", key)
        if (deferredAt == null) remove("deferredUpdateAt") else putLong("deferredUpdateAt", deferredAt)
    }

    val homeQuickEntryIdsState = quickEntryIds.asStateFlow()
    val homeQuickEntryLayoutState = quickEntryLayout.asStateFlow()
    val homeQuickEntryIds get() = homeQuickEntryIdsState.value
    val homeQuickEntryLayout get() = homeQuickEntryLayoutState.value

    /** Both keys belong to one editor save, including when upgrading an old short list. */
    fun saveHomeQuickEntries(ids: List<String>, layout: Int) {
        require(ids.size == 6 && ids.distinct().size == ids.size && ids.all { it.isNotBlank() })
        require(layout == HOME_QUICK_LAYOUT_GRID || layout == HOME_QUICK_LAYOUT_BUTTONS)
        val ordered = ids.toList()
        prefs.edit {
            putString("homeQuickEntryIds", ordered.joinToString("|||"))
            putInt("homeQuickEntryLayout", layout)
        }
        quickEntryIds.value = ordered
        quickEntryLayout.value = layout
    }

    var toolsOutputPath: String
        get() = prefs.getString("toolsOutputPath", null)
            ?: File(savePath, "素材工具").absolutePath
        set(value) = prefs.edit { putString("toolsOutputPath", value) }

    var audioSpectrogramWindowSize by constrainedIntPref(1024, 256, 8192)
    var audioSpectrogramHopPercent by constrainedIntPref(25, 5, 80)
    var audioSpectrogramTimeBins by constrainedIntPref(1200, 120, 12000)
    var audioSpectrogramFrequencyBins by constrainedIntPref(512, 64, 2048)
    var audioSpectrogramCutoffHz by constrainedIntPref(0, 0, 96000)

    var audioSpectrogramPalette: String
        get() = prefs.getString("audioSpectrogramPalette", "Ocean") ?: "Ocean"
        set(value) = prefs.edit { putString("audioSpectrogramPalette", value) }

    var audioSpectrogramGainDb by constrainedFloatPref(6f, -24f, 36f)
    var audioSpectrogramGamma by constrainedFloatPref(1.2f, 0.35f, 3f)
    var audioSpectrogramFloorDb by constrainedFloatPref(-72f, -120f, -24f)

    /**
     * 配色风格索引，对应 materialkolor PaletteStyle 枚举顺序：
     *
     *  0 = TonalSpot（默认）
     *  1 = Neutral
     *  2 = Vibrant
     *  3 = Expressive
     *  4 = Rainbow
     *  5 = FruitSalad
     *  6 = Monochrome
     *  7 = Fidelity
     *  8 = Content
     */
    var paletteStyle by constrainedIntPref(0, 0, 8)

    /**
     * 对比度索引，对应 materialkolor Contrast：
     * 0 = Default, 1 = Medium, 2 = High, 3 = Reduced
     */
    const val CONTRAST_DEFAULT = 0
    const val CONTRAST_MEDIUM = 1
    const val CONTRAST_HIGH = 2
    const val CONTRAST_REDUCED = 3
    var contrastLevel by constrainedIntPref(CONTRAST_DEFAULT, CONTRAST_DEFAULT, CONTRAST_REDUCED)

    var amoledDark by booleanPref(false)
    var colorSpec2025 by booleanPref(true)
}
