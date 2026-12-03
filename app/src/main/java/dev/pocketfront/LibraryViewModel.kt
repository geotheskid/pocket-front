package dev.pocketfront

import android.app.Application
import android.content.Context
import android.media.AudioManager
import android.net.Uri
import android.os.Environment
import android.os.SystemClock
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

enum class Screen { Setup, Main, Settings }
enum class Zone { Rail, Grid }
enum class Overlay { None, Start, Quick, Game, Presets, Profile, Log, Systems, Achievements, Social }

/** Achievements earned out of the total, for one game. */
data class RaSummary(val achieved: Int, val possible: Int)

data class RailEntry(val id: String, val label: String, val games: List<Game>)

/** A settings line. Lines without [change] can't be selected (headers and info). */
data class SettingRow(
    val label: String,
    val value: String = "",
    val header: Boolean = false,
    val change: ((Int) -> Unit)? = null,
)

/** The on-screen keyboard. */
data class KeyboardState(
    val title: String,
    val text: String,
    val secret: Boolean,
    val purpose: String,
    val onDone: (String) -> Unit,
)

/** A running game, for play time. */
private data class Session(val path: String, val pkg: String?, val wallStart: Long, val elapsedStart: Long)

class LibraryViewModel(app: Application) : AndroidViewModel(app) {
    internal val ctx: Application get() = getApplication()
    internal val store = Store(app)

    // ---------------- state ----------------

    var prefs by mutableStateOf(store.prefs)
        internal set
    var screen by mutableStateOf(Screen.Main)
        internal set
    var setupStep by mutableIntStateOf(0)
        internal set
    var setupIndex by mutableIntStateOf(0)
        internal set
    var zone by mutableStateOf(Zone.Grid)
        internal set
    var platforms by mutableStateOf<List<Platform>>(emptyList())
        internal set
    var library by mutableStateOf<Map<String, List<Game>>>(emptyMap())
        internal set
    var apps by mutableStateOf<List<Game>>(emptyList())
        internal set
    var androidGames by mutableStateOf<List<Game>>(emptyList())
        internal set
    var favorites by mutableStateOf(store.favorites())
        internal set
    var hiddenGames by mutableStateOf(store.hiddenGames())
        internal set
    var hiddenPlatforms by mutableStateOf(store.hiddenPlatforms())
        internal set
    var recents by mutableStateOf(store.recents())
        internal set
    var stats by mutableStateOf(store.stats())
        internal set
    var gamePlayers by mutableStateOf(store.gamePlayers())
        internal set
    var platformChoices by mutableStateOf(store.playerChoices())
        internal set
    var collections by mutableStateOf(store.collections())
        internal set
    var presets by mutableStateOf(store.presets())
        internal set
    var sgdbArt by mutableStateOf(store.sgdbArt())
        internal set
    var gamelistFavorites by mutableStateOf<Set<String>>(emptySet())
        internal set
    var scanning by mutableStateOf(false)
        internal set
    var currentEntryId by mutableStateOf<String?>(null)
        internal set
    var gridIndex by mutableIntStateOf(0)
        internal set
    var columns by mutableIntStateOf(5)
    var rowsPerPage by mutableIntStateOf(2)
    var settingsTab by mutableIntStateOf(0)
        internal set
    var settingsIndex by mutableIntStateOf(1)
        internal set
    var overlay by mutableStateOf(Overlay.None)
        internal set
    var overlayIndex by mutableIntStateOf(0)
        internal set
    var keyboard by mutableStateOf<KeyboardState?>(null)
        internal set
    var kbRow by mutableIntStateOf(1)
        internal set
    var kbCol by mutableIntStateOf(0)
        internal set
    var kbShift by mutableStateOf(false)
        internal set
    var searchQuery by mutableStateOf<String?>(null)
        internal set
    var message by mutableStateOf<String?>(null)
        internal set
    var rootCandidates by mutableStateOf<List<String>>(emptyList())
        internal set
    var wallpapers by mutableStateOf<List<String>>(emptyList())
        internal set
    var hasStorage by mutableStateOf(Environment.isExternalStorageManager())
        internal set
    var dynamicAccent by mutableStateOf<Long?>(null)
    var nowPlaying by mutableStateOf<String?>(null)
        internal set
    var notifications by mutableStateOf<List<NotifItem>>(emptyList())
        internal set
    var launchLog by mutableStateOf<List<String>>(emptyList())
        internal set
    var raProfile by mutableStateOf<RetroAchievements.Profile?>(null)
        internal set
    var raGames by mutableStateOf<List<RetroAchievements.RecentGame>>(emptyList())
        internal set
    var raAchievements by mutableStateOf<List<RetroAchievements.Achievement>>(emptyList())
        internal set
    var raStatus by mutableStateOf("Not connected")
        internal set
    var confirmKey by mutableStateOf<String?>(null)
        internal set
    var addFolderIndex by mutableIntStateOf(0)
        internal set
    var completed by mutableStateOf(store.completed())
        internal set
    var broken by mutableStateOf(store.broken())
        internal set
    var titleOverrides by mutableStateOf(store.titleOverrides())
        internal set
    /** The game shown on the "starting" screen. */
    var launching by mutableStateOf<Game?>(null)
        internal set
    var screensaverOn by mutableStateOf(false)
        internal set
    var lastInput by mutableStateOf(SystemClock.elapsedRealtime())
        internal set
    var pserver by mutableStateOf(false)
        internal set
    var ledInfo by mutableStateOf("")
        internal set
    var raIds by mutableStateOf(store.raIds())
        internal set
    var raBoxArt by mutableStateOf(store.raBoxArt())
        internal set
    var raGameProgress by mutableStateOf<Map<Int, RaGames.Progress>>(emptyMap())
        internal set
    var steamMe by mutableStateOf<Steam.Player?>(null)
        internal set
    var steamFriends by mutableStateOf<List<Steam.Player>>(emptyList())
        internal set
    var steamGames by mutableStateOf<List<Game>>(emptyList())
        internal set
    var steamStatus by mutableStateOf("Not connected")
        internal set
    var steamCheevos by mutableStateOf<Map<Int, List<Steam.Cheevo>>>(emptyMap())
        internal set
    var update by mutableStateOf<Updater.Release?>(null)
        internal set
    var updateProgress by mutableStateOf<Float?>(null)
        internal set
    var updateStatus by mutableStateOf("")
        internal set
    internal val hashing = HashSet<String>()
    private val skippedSteps = HashSet<String>()
    /** Bumped to make the quick panel re-read device state. */
    var tick by mutableIntStateOf(0)
        internal set

    private val gridMemory = HashMap<String, Int>()
    private var messageJob: Job? = null
    private var session: Session? = null
    private val sgdbTried = HashSet<String>()
    private val sgdbLock = Mutex()
    internal val music = MusicPlayer { nowPlaying = it }

    // ---------------- derived ----------------

    val platformById: Map<String, Platform> by derivedStateOf { platforms.associateBy { it.id } }

    val allGames: List<Game> by derivedStateOf { library.values.flatten() }

    val byPath: Map<String, Game> by derivedStateOf {
        val m = HashMap<String, Game>()
        allGames.forEach { m[it.path] = it }
        apps.forEach { m[it.path] = it }
        steamGames.forEach { m[it.path] = it }
        m
    }

    private val raByTitle: Map<String, RetroAchievements.RecentGame> by derivedStateOf {
        raGames.associateBy { Scanner.normalize(it.title) }
    }

    val entries: List<RailEntry> by derivedStateOf {
        val pr = prefs
        fun visible(g: Game) = pr.showHidden || g.path !in hiddenGames
        fun filtered(games: List<Game>): List<Game> = when (pr.filter) {
            "favorites" -> games.filter { it.path in favorites }
            "unplayed" -> games.filter { (stats[it.path]?.plays ?: 0) == 0 }
            "played" -> games.filter { (stats[it.path]?.plays ?: 0) > 0 }
            "completed" -> games.filter { it.path in completed }
            "notcompleted" -> games.filter { it.path !in completed }
            else -> games
        }
        val list = mutableListOf<RailEntry>()
        searchQuery?.let { q ->
            list += RailEntry("search", "Search: $q", search(q).filter(::visible))
        }
        if (pr.showRecent) {
            val rec = recents.mapNotNull { byPath[it] }.filter(::visible)
            if (rec.isNotEmpty()) list += RailEntry("recent", "Recent", rec)
        }
        if (pr.showFavorites) {
            val fav = favorites.mapNotNull { byPath[it] }.filter(::visible)
            if (fav.isNotEmpty()) list += RailEntry("favorites", "Favorites", sorted(fav))
        }
        if (pr.showCollections) {
            collections.forEach { c ->
                list += RailEntry("col:${c.id}", c.name, sorted(filtered(c.paths.mapNotNull { byPath[it] }.filter(::visible))))
            }
        }
        val games = allGames.filter(::visible)
        if (pr.showAllGames && games.isNotEmpty()) list += RailEntry("all", "All games", sorted(filtered(games)))
        if (pr.showUnplayed) {
            val un = games.filter { (stats[it.path]?.plays ?: 0) == 0 }
            if (un.isNotEmpty()) list += RailEntry("unplayed", "Never played", sorted(un))
        }
        if (pr.showTopRated) {
            val top = games.filter { it.meta.rating >= 0.8f }.sortedByDescending { it.meta.rating }
            if (top.isNotEmpty()) list += RailEntry("toprated", "Top rated", top)
        }
        platforms.forEach { p ->
            if (!pr.showHidden && p.id in hiddenPlatforms) return@forEach
            val g = library[p.id]?.filter(::visible)?.let(::filtered) ?: return@forEach
            if (g.isNotEmpty()) list += RailEntry(p.id, p.name, sorted(g))
        }
        if (pr.showAndroidGames && androidGames.isNotEmpty()) {
            list += RailEntry(ANDROID_GAMES, "Android games", sorted(androidGames.filter(::visible)))
        }
        if (pr.showSteam && steamGames.isNotEmpty()) {
            list += RailEntry(STEAM, "Steam", sorted(filtered(steamGames.filter(::visible))))
        }
        if (pr.showApps && apps.isNotEmpty()) list += RailEntry(ANDROID_APPS, "Apps", apps.filter(::visible))
        list
    }

    private fun sorted(games: List<Game>): List<Game> {
        val byTitle = compareBy<Game> { it.title.lowercase() }
        return when (prefs.sort) {
            "recent" -> games.sortedWith(compareByDescending<Game> { stats[it.path]?.lastPlayed ?: 0 }.then(byTitle))
            "playtime" -> games.sortedWith(compareByDescending<Game> { stats[it.path]?.seconds ?: 0 }.then(byTitle))
            "added" -> games.sortedWith(compareByDescending<Game> { it.added }.then(byTitle))
            "year" -> games.sortedWith(compareBy<Game> { it.meta.year.ifEmpty { "9999" } }.then(byTitle))
            "rating" -> games.sortedWith(compareByDescending<Game> { it.meta.rating }.then(byTitle))
            "platform" -> games.sortedWith(compareBy<Game> { platformName(it) }.then(byTitle))
            else -> games.sortedWith(byTitle)
        }
    }

    fun search(q: String): List<Game> {
        val n = Scanner.normalize(q)
        if (n.isEmpty()) return emptyList()
        return (allGames + apps + steamGames).filter { Scanner.normalize(it.title).contains(n) || it.meta.developer.lowercase().contains(q.lowercase()) }
            .distinctBy { it.path }
            .sortedBy { it.title.lowercase() }
            .take(200)
    }

    val railIndex: Int get() = entries.indexOfFirst { it.id == currentEntryId }.coerceAtLeast(0)
    val currentEntry: RailEntry? get() = entries.getOrNull(railIndex)
    val selectedGame: Game? get() = currentEntry?.games?.getOrNull(gridIndex)
    val gameCount: Int get() = allGames.size
    val rootFiles: List<File> get() = prefs.roots.map(::File).filter { it.isDirectory }

    fun platformName(game: Game): String = when (game.platformId) {
        ANDROID_APPS -> "Android app"
        ANDROID_GAMES -> "Android game"
        STEAM -> "Steam"
        else -> platformById[game.platformId]?.name ?: game.platformId
    }

    private val normCache = HashMap<String, String>()

    /** Title in lowercase letters and digits, cached because it's needed for every tile. */
    fun normalized(game: Game): String = normCache.getOrPut(game.title) { Scanner.normalize(game.title) }

    fun raProgress(game: Game): RaSummary? {
        if (!game.isFile) return null
        raIds[game.path]?.takeIf { it > 0 }?.let { id -> raGameProgress[id]?.let { return RaSummary(it.achieved, it.possible) } }
        val byTitle = raByTitle
        if (byTitle.isEmpty()) return null
        return byTitle[normalized(game)]?.let { RaSummary(it.achieved, it.possible) }
    }

    // ---------------- startup ----------------

    private fun needsSetup(): Boolean =
        !hasStorage || !store.permissionsDone || !store.setupDone || prefs.roots.isEmpty()

    // ---------------- permission setup ----------------

    /** One permission in the first-run setup. */
    class PermStep(
        val id: String,
        val title: String,
        val why: String,
        val required: Boolean,
        val granted: (Application) -> Boolean,
        val open: (Application) -> Unit,
    )

    val permSteps: List<PermStep> by lazy {
        listOf(
        PermStep(
            "storage", "Storage access",
            "Lets #1skids frontend find your games on internal storage and SD cards, and hand game files to emulators.",
            required = true,
            granted = { Environment.isExternalStorageManager() },
            open = { requestStorage() },
        ),
        PermStep(
            "settings", "Modify system settings",
            "Lets the quick settings panel change screen brightness, and lets #1skids frontend color your RP5's thumbstick lights.",
            required = false,
            granted = { SystemControls.canWriteSettings(it) },
            open = { SystemControls.open(it, android.provider.Settings.ACTION_MANAGE_WRITE_SETTINGS, withPackage = true) },
        ),
        PermStep(
            "usage", "Usage access",
            "Counts play time only while the game is actually on screen, so pausing to check something doesn't count.",
            required = false,
            granted = { SystemControls.hasUsageAccess(it) },
            open = { SystemControls.open(it, android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS, withPackage = true) },
        ),
        PermStep(
            "notifications", "Notification access",
            "Shows your notifications in the quick settings panel (SELECT) and lets you clear them without leaving #1skids frontend.",
            required = false,
            granted = { SystemControls.hasNotificationAccess(it) },
            open = { SystemControls.open(it, android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS) },
        ),
        PermStep(
            "home", "Home screen",
            "Makes #1skids frontend your home screen, so the RP5 starts straight into your games and the Home button brings you back here.",
            required = false,
            granted = { isHomeApp() },
            open = { requestHome() },
        ),
        PermStep(
            "install", "Install updates",
            "Lets #1skids frontend install its own updates when you press Update, so you never have to download the APK by hand.",
            required = false,
            granted = { Updater.canInstall(it) },
            open = { SystemControls.open(it, android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, withPackage = true) },
        ),
        PermStep(
            "dnd", "Do Not Disturb access",
            "Lets the quick settings panel turn Do Not Disturb on and off, so nothing interrupts a game.",
            required = false,
            granted = { SystemControls.hasDndAccess(it) },
            open = { SystemControls.open(it, android.provider.Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS) },
        ),
    )
    }

    init {
        val cached = store.loadLibraryCache()
        if (cached.isNotEmpty()) library = applyTitles(cached)
        pserver = PServer.available()
        Sounds.configure(ctx, prefs.soundPack, prefs.soundVolume, prefs.roots)
        viewModelScope.launch { NotificationService.items.collect { notifications = it } }
        if (prefs.raUser.isNotBlank() && prefs.raKey.isNotBlank()) loadRa(quiet = true)
        if (prefs.steamKey.isNotBlank() && prefs.steamUser.isNotBlank()) loadSteam(quiet = true)
        if (prefs.autoUpdateCheck) viewModelScope.launch {
            delay(4000)
            checkUpdate(quiet = true)
        }
        if (needsSetup()) {
            screen = Screen.Setup
            setupStep = firstOpenStep()
            if (setupStep >= permSteps.size) beginFolderStep()
        } else {
            startup()
        }
    }

    /** The first permission that's still missing (and wasn't skipped), or permSteps.size when all are done. */
    internal fun firstOpenStep(): Int =
        permSteps.indexOfFirst { !it.granted(ctx) && it.id !in skippedSteps }.let { if (it < 0) permSteps.size else it }

    val grantedCount: Int get() = permSteps.count { it.granted(ctx) }

    /** Set by the activity: starts an intent that returns a result (needed for the home screen request). */
    var activityLauncher: ((android.content.Intent) -> Unit)? = null

    fun isHomeApp(): Boolean = runCatching {
        val rm = ctx.getSystemService(android.app.role.RoleManager::class.java)
        rm.isRoleHeld(android.app.role.RoleManager.ROLE_HOME)
    }.getOrDefault(false)

    fun requestHome() {
        val rm = runCatching { ctx.getSystemService(android.app.role.RoleManager::class.java) }.getOrNull()
        val launcher = activityLauncher
        if (rm != null && launcher != null && rm.isRoleAvailable(android.app.role.RoleManager.ROLE_HOME)) {
            runCatching { launcher(rm.createRequestRoleIntent(android.app.role.RoleManager.ROLE_HOME)) }
                .onFailure { SystemControls.open(ctx, android.provider.Settings.ACTION_HOME_SETTINGS) }
        } else {
            SystemControls.open(ctx, android.provider.Settings.ACTION_HOME_SETTINGS)
        }
    }

    fun grantCurrent() {
        permSteps.getOrNull(setupStep)?.open?.invoke(ctx)
    }

    /** Uses the RP5's system service to switch everything on at once. */
    fun grantAllAutomatically() {
        if (!PServer.grantAll(ctx)) {
            toast("This device's system service isn't available. Use the buttons instead.")
            return
        }
        toast("Permissions switched on")
        advanceSetup()
    }

    fun skipCurrent() {
        val step = permSteps.getOrNull(setupStep) ?: return
        if (step.required) {
            toast("#1skids frontend can't find your games without this one")
            return
        }
        skippedSteps += step.id
        advanceSetup()
    }

    internal fun advanceSetup() {
        hasStorage = Environment.isExternalStorageManager()
        tick++
        setupStep = firstOpenStep()
        if (setupStep < permSteps.size) return
        store.permissionsDone = true
        if (!store.setupDone || prefs.roots.isEmpty()) {
            beginFolderStep()
        } else {
            screen = Screen.Main
            startup()
        }
    }

    private fun startup() {
        if (rootFiles.isEmpty()) {
            Scanner.candidates().firstOrNull()?.let { updatePrefs { p -> p.copy(roots = listOf(it.absolutePath)) } }
        }
        viewModelScope.launch {
            platforms = withContext(Dispatchers.IO) { PlatformsConfig.load(ctx, rootFiles.firstOrNull()) }
            restoreSelection()
            if (prefs.scanOnStart || library.isEmpty()) rescan() else loadApps()
        }
        applyMusic()
    }

    private fun restoreSelection() {
        if (currentEntryId != null && entries.any { it.id == currentEntryId }) return
        currentEntryId = when (prefs.startOn) {
            "recent" -> entries.firstOrNull { it.id == "recent" }?.id
            "first" -> null
            else -> store.lastEntry?.takeIf { id -> entries.any { it.id == id } }
        } ?: entries.firstOrNull()?.id
        gridIndex = gridMemory[currentEntryId] ?: 0
        fixSelection()
    }

    private fun loadApps() {
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { AndroidApps.load(ctx) }
            apps = r.apps
            androidGames = r.games
            fixSelection()
        }
    }

    fun rescan() {
        val roots = rootFiles
        scanning = true
        viewModelScope.launch {
            val plats = withContext(Dispatchers.IO) { PlatformsConfig.load(ctx, roots.firstOrNull()) }
            val result = withContext(Dispatchers.IO) { Scanner.scan(roots, plats, prefs.useGamelists) }
            val appsResult = withContext(Dispatchers.IO) { AndroidApps.load(ctx) }
            platforms = plats
            library = applyTitles(result.library)
            gamelistFavorites = result.gamelistFavorites
            apps = appsResult.apps
            androidGames = appsResult.games
            wallpapers = withContext(Dispatchers.IO) { Scanner.wallpapers(roots) }
            scanning = false
            withContext(Dispatchers.IO) { store.saveLibraryCache(result.library) }
            restoreSelection()
            fixSelection()
        }
    }

    internal fun fixSelection() {
        val list = entries
        if (list.isEmpty()) {
            zone = Zone.Grid
            gridIndex = 0
            return
        }
        if (list.none { it.id == currentEntryId }) {
            currentEntryId = list.first().id
            gridIndex = gridMemory[currentEntryId] ?: 0
        }
        val n = currentEntry?.games?.size ?: 0
        gridIndex = gridIndex.coerceIn(0, maxOf(0, n - 1))
    }

    internal fun updatePrefs(change: (Prefs) -> Prefs) {
        val before = prefs
        prefs = change(prefs)
        store.prefs = prefs
        if (before.roots != prefs.roots || before.useGamelists != prefs.useGamelists) rescan()
        if (before.music != prefs.music || before.musicVolume != prefs.musicVolume ||
            before.musicShuffle != prefs.musicShuffle || before.roots != prefs.roots ||
            before.perSystemMusic != prefs.perSystemMusic
        ) applyMusic()
        if (before.soundPack != prefs.soundPack || before.soundVolume != prefs.soundVolume) {
            Sounds.configure(ctx, prefs.soundPack, prefs.soundVolume, prefs.roots)
        }
        if (before.ledMode != prefs.ledMode || before.ledColor != prefs.ledColor || before.accent != prefs.accent ||
            before.ledColorRight != prefs.ledColorRight || before.ledBrightness != prefs.ledBrightness
        ) applyLeds(force = true)
        fixSelection()
    }

    internal fun applyMusic() {
        val folder = if (prefs.perSystemMusic) {
            currentEntryId?.let { id -> prefs.roots.map { File(it, "music/$id") }.firstOrNull { it.isDirectory } }
        } else null
        music.configure(prefs.music, prefs.roots, prefs.musicVolume, prefs.musicShuffle, folder)
    }

    internal fun applyTitles(lib: Map<String, List<Game>>): Map<String, List<Game>> {
        if (titleOverrides.isEmpty()) return lib
        return lib.mapValues { (_, games) -> games.map { g -> titleOverrides[g.path]?.let { g.copy(title = it) } ?: g } }
    }

    // ---------------- RP5 thumbstick lights ----------------

    private var ledJob: Job? = null
    private var ledEffectJob: Job? = null

    /** The colors the current mode wants: (on, left, right). */
    private fun ledTarget(): Triple<Boolean, Int, Int> {
        val p = prefs
        fun both(c: Int) = Triple(true, c, c)
        return when (p.ledMode) {
            "off" -> Triple(false, 0, 0)
            "custom" -> Triple(true, p.ledColor, if (p.ledColorRight == 0) p.ledColor else p.ledColorRight)
            "game" -> both(dynamicAccent?.toInt() ?: accentArgb())
            "platform" -> both(selectedGame?.platformId?.let { StickLights.platformColor(it) } ?: accentArgb())
            "battery" -> both(StickLights.batteryColor(SystemControls.battery(ctx).first))
            else -> both(accentArgb())
        }
    }

    /** Sets the stick lights to match the current mode. Debounced, so scrolling doesn't flood the hardware. */
    fun applyLeds(force: Boolean = false) {
        val mode = prefs.ledMode
        ledEffectJob?.cancel()
        ledJob?.cancel()
        if (mode == "system") return
        if (mode == "rainbow" || mode == "breathing") {
            startLedEffect()
            return
        }
        ledJob = viewModelScope.launch {
            delay(if (force) 0 else 200)
            val (on, l, r) = ledTarget()
            val bright = prefs.ledBrightness
            ledInfo = withContext(Dispatchers.IO) { StickLights.apply(ctx, on, l, r, bright, force) }
                .let { if (it == "No change") ledInfo else it }
        }
    }

    /** Rainbow and breathing effects run while the frontend is on screen. */
    private fun startLedEffect() {
        val mode = prefs.ledMode
        ledEffectJob = viewModelScope.launch(Dispatchers.IO) {
            val base = accentArgb()
            ledInfo = StickLights.apply(ctx, true, base, base, prefs.ledBrightness, force = true)
            var t = 0f
            while (true) {
                if (mode == "rainbow") {
                    val c = StickLights.hueColor(t * 18f)
                    StickLights.color(ctx, c, StickLights.hueColor(t * 18f + 180f))
                } else {
                    val wave = (kotlin.math.sin(t / 3.0) + 1) / 2
                    StickLights.brightness(ctx, (15 + wave * (prefs.ledBrightness - 15).coerceAtLeast(5)).toInt())
                }
                t += 1f
                delay(250)
            }
        }
    }

    private fun stopLedEffect() {
        ledEffectJob?.cancel()
        ledEffectJob = null
    }

    private fun accentArgb(): Int = Accents[prefs.accent.coerceIn(0, Accents.lastIndex)].second.toInt()

    /** A quick white flash on the sticks when a game starts. */
    private fun flashLeds() {
        if (prefs.ledMode == "system" || prefs.ledMode == "off") return
        stopLedEffect()
        viewModelScope.launch(Dispatchers.IO) {
            StickLights.reset()
            StickLights.apply(ctx, true, 0xFFFFFFFF.toInt(), 0xFFFFFFFF.toInt(), 100, force = true)
            delay(400)
            StickLights.reset()
            val (on, l, r) = ledTarget()
            StickLights.apply(ctx, on, l, r, prefs.ledBrightness, force = true)
        }
    }

    /** Lights a test pattern so you can check the lights respond. */
    fun testLeds() {
        stopLedEffect()
        viewModelScope.launch(Dispatchers.IO) {
            listOf(0xFFFF2D2D, 0xFF3DDC84, 0xFF2D6BFF, 0xFFFFFFFF).forEach { c ->
                StickLights.apply(ctx, true, c.toInt(), c.toInt(), 100, force = true)
                delay(450)
            }
            StickLights.reset()
            withContext(Dispatchers.Main) { applyLeds(force = true) }
        }
    }

    // ---------------- lifecycle ----------------

    fun onResume() {
        hasStorage = Environment.isExternalStorageManager()
        tick++
        endSession()
        if (prefs.music) music.resume()
        lastInput = SystemClock.elapsedRealtime()
        if (screen == Screen.Setup) {
            if (setupStep < permSteps.size) advanceSetup()
            return
        }
        applyLeds()
        val newRecents = store.recents()
        if (newRecents != recents) {
            recents = newRecents
            if (currentEntryId == "recent") gridIndex = 0
        }
        fixSelection()
    }

    fun onPause() {
        music.pause()
        stopLedEffect()
    }

    /** Adds the time spent in the game to its play time. */
    private fun endSession() {
        val s = session ?: return
        session = null
        val now = System.currentTimeMillis()
        val seconds = if (prefs.tracking == "accurate" && s.pkg != null && SystemControls.hasUsageAccess(ctx)) {
            runCatching { SystemControls.foregroundSeconds(ctx, s.pkg, s.wallStart, now) }
                .getOrDefault((SystemClock.elapsedRealtime() - s.elapsedStart) / 1000)
        } else {
            (SystemClock.elapsedRealtime() - s.elapsedStart) / 1000
        }
        if (seconds < 10) return
        val old = stats[s.path] ?: PlayStats()
        stats = stats + (s.path to old.copy(seconds = old.seconds + minOf(seconds, 12 * 3600L)))
        store.setStats(stats)
    }

    // ---------------- setup ----------------

    internal fun beginFolderStep() {
        rootCandidates = Scanner.candidates().map { it.absolutePath }
        setupStep = permSteps.size
        setupIndex = 0
    }

    val setupOptions: List<String> get() = rootCandidates + "Look again"

    internal fun setupAction(a: Action): Boolean {
        if (setupStep < permSteps.size) {
            when (a) {
                Action.Confirm -> grantCurrent()
                Action.Options -> if (pserver) grantAllAutomatically()
                Action.Back -> skipCurrent()
                else -> {}
            }
            return true
        }
        val options = setupOptions
        when (a) {
            Action.Up -> setupIndex = (setupIndex - 1).coerceAtLeast(0)
            Action.Down -> setupIndex = (setupIndex + 1).coerceAtMost(options.lastIndex)
            Action.Confirm -> chooseSetupOption(setupIndex)
            else -> {}
        }
        return true
    }

    fun chooseSetupOption(index: Int) {
        setupIndex = index
        val path = rootCandidates.getOrNull(index)
        if (path == null) {
            beginFolderStep()
            toast(if (rootCandidates.isEmpty()) "Still no ROM folder found" else "Found ${rootCandidates.size} folder(s)")
            return
        }
        store.setupDone = true
        screen = Screen.Main
        prefs = prefs.copy(roots = listOf(path))
        store.prefs = prefs
        startup()
    }

    fun requestStorage() {
        if (!SystemControls.open(ctx, android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, withPackage = true)) {
            SystemControls.open(ctx, android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
        }
    }

    // ---------------- input ----------------

    /** Returns false when Back wasn't used, so the activity can step aside. */
    fun onAction(a: Action): Boolean {
        lastInput = SystemClock.elapsedRealtime()
        if (screensaverOn) {
            screensaverOn = false
            return true
        }
        if (launching != null) return true
        sound(a)
        keyboard?.let { return keyboardAction(a) }
        if (overlay != Overlay.None) return overlayAction(a)
        return when (screen) {
            Screen.Setup -> setupAction(a)
            Screen.Settings -> settingsAction(a)
            Screen.Main -> mainAction(a)
        }
    }

    private fun sound(a: Action) {
        Sounds.play(
            when (a) {
                Action.Up, Action.Down, Action.Left, Action.Right, Action.PageUp, Action.PageDown -> Sfx.Move
                Action.Back -> Sfx.Back
                Action.PrevTab, Action.NextTab -> Sfx.Switch
                Action.Menu, Action.Quick, Action.Options, Action.Search -> Sfx.Open
                else -> Sfx.Select
            }
        )
    }

    fun checkScreensaver() {
        if (prefs.screensaver == "off" || screen != Screen.Main || screensaverOn) return
        if (SystemClock.elapsedRealtime() - lastInput > prefs.screensaverMinutes * 60_000L) screensaverOn = true
    }

    private val singleRow: Boolean get() = prefs.layout in setOf("row", "carousel", "coverflow")
    private val railNav: Boolean get() = prefs.nav == "rail"

    private fun mainAction(a: Action): Boolean {
        when (a) {
            Action.PrevTab -> switchEntry(-1, wrap = true)
            Action.NextTab -> switchEntry(1, wrap = true)
            Action.Menu -> openOverlay(Overlay.Start)
            Action.Quick -> openOverlay(Overlay.Quick)
            Action.Search -> openSearch()
            Action.Zoom -> {
                updatePrefs { it.copy(gridSize = (it.gridSize + 1) % 3) }
                toast("Size: ${listOf("Small", "Medium", "Large")[prefs.gridSize]}")
            }
            else -> return if (zone == Zone.Rail && railNav) railAction(a) else gridAction(a)
        }
        return true
    }

    private fun railAction(a: Action): Boolean {
        when (a) {
            Action.Up -> switchEntry(-1, wrap = false)
            Action.Down -> switchEntry(1, wrap = false)
            Action.Right, Action.Confirm -> if (!currentEntry?.games.isNullOrEmpty()) zone = Zone.Grid
            Action.Back -> return false
            else -> {}
        }
        return true
    }

    private fun gridAction(a: Action): Boolean {
        val games = currentEntry?.games
        if (games.isNullOrEmpty()) {
            when (a) {
                Action.Left, Action.Back -> if (railNav) zone = Zone.Rail else return a != Action.Back
                Action.Up -> switchEntry(-1, wrap = false)
                Action.Down -> switchEntry(1, wrap = false)
                else -> {}
            }
            return true
        }
        val n = games.size
        val list = prefs.layout == "list"
        val c = when {
            singleRow -> n
            list -> 1
            else -> columns.coerceAtLeast(1)
        }
        when (a) {
            Action.Left -> when {
                list -> if (railNav) zone = Zone.Rail else switchEntry(-1, wrap = false)
                gridIndex % c == 0 -> if (railNav) zone = Zone.Rail
                else -> gridIndex--
            }
            Action.Right -> when {
                list -> switchEntry(1, wrap = false)
                gridIndex % c < c - 1 && gridIndex + 1 < n -> gridIndex++
            }
            Action.Up -> when {
                singleRow -> switchEntry(-1, wrap = false)
                gridIndex - c >= 0 -> gridIndex -= c
            }
            Action.Down -> when {
                singleRow -> switchEntry(1, wrap = false)
                gridIndex + c < n -> gridIndex += c
                gridIndex / c < (n - 1) / c -> gridIndex = n - 1
            }
            Action.PageUp -> gridIndex = pageTarget(games, -1, c)
            Action.PageDown -> gridIndex = pageTarget(games, 1, c)
            Action.Confirm -> selectedGame?.let { launch(it) }
            Action.Favorite -> selectedGame?.let { toggleFavorite(it) }
            Action.Options -> openOverlay(Overlay.Game)
            Action.Back -> if (railNav) zone = Zone.Rail else return false
            else -> {}
        }
        return true
    }

    /** L2/R2: jump to the next/previous first letter when sorted by name, otherwise a page. */
    private fun pageTarget(games: List<Game>, d: Int, c: Int): Int {
        val n = games.size
        if (prefs.letterJump && prefs.sort == "name") {
            fun letter(i: Int) = games[i].title.firstOrNull()?.uppercaseChar() ?: ' '
            val cur = letter(gridIndex)
            if (d > 0) {
                var i = gridIndex
                while (i < n && letter(i) == cur) i++
                return if (i < n) i else n - 1
            }
            var i = gridIndex
            while (i > 0 && letter(i - 1) == cur) i--
            if (i == gridIndex || i == 0) {
                if (i == 0) return 0
                val prev = letter(i - 1)
                while (i > 0 && letter(i - 1) == prev) i--
            }
            return i
        }
        val step = if (singleRow) 6 else c * rowsPerPage.coerceAtLeast(1)
        return (gridIndex + d * step).coerceIn(0, n - 1)
    }

    internal fun switchEntry(delta: Int, wrap: Boolean) {
        val list = entries
        if (list.isEmpty()) return
        val target = if (wrap) (railIndex + delta).mod(list.size) else (railIndex + delta).coerceIn(0, list.lastIndex)
        showEntry(target)
    }

    internal fun showEntry(index: Int) {
        val entry = entries.getOrNull(index) ?: return
        currentEntryId?.let { gridMemory[it] = gridIndex }
        currentEntryId = entry.id
        store.lastEntry = entry.id
        gridIndex = (gridMemory[entry.id] ?: 0).coerceIn(0, maxOf(0, entry.games.size - 1))
        if (prefs.perSystemMusic && prefs.music) applyMusic()
    }

    // ---------------- touch ----------------

    fun selectEntry(index: Int) {
        showEntry(index)
        zone = if (railNav) Zone.Rail else Zone.Grid
    }

    fun tapGame(index: Int) {
        if (index == gridIndex && zone == Zone.Grid) {
            selectedGame?.let { launch(it) }
        } else {
            gridIndex = index
            zone = Zone.Grid
        }
    }

    fun longPressGame(index: Int) {
        gridIndex = index
        zone = Zone.Grid
        openOverlay(Overlay.Game)
    }

    // ---------------- games ----------------

    fun playerFor(game: Game): Player? {
        val platform = platformById[game.platformId] ?: return null
        return Launcher.pick(ctx, platform, game, gamePlayers[game.path], platformChoices[platform.id])
    }

    fun launch(game: Game) {
        Sounds.play(Sfx.Launch)
        if (prefs.ledFlashOnLaunch) flashLeds()
        if (prefs.launchScreen && !prefs.lowPower) {
            launching = game
            viewModelScope.launch {
                delay(650)
                doLaunch(game)
                delay(1200)
                launching = null
            }
        } else {
            doLaunch(game)
        }
    }

    private fun doLaunch(game: Game) {
        if (game.isSteam) {
            val err = AndroidApps.launch(ctx, "com.valvesoftware.steamlink")
            log("${game.title}: ${err ?: "opened Steam Link"}")
            if (err != null) {
                launching = null
                toast("Install Steam Link to stream your Steam games")
            } else {
                started(game, "com.valvesoftware.steamlink")
            }
            return
        }
        if (game.isApp) {
            val err = AndroidApps.launch(ctx, game.appPackage)
            log("${game.title}: ${err ?: "opened app ${game.appPackage}"}")
            if (err != null) toast(err) else started(game, game.appPackage)
            return
        }
        val platform = platformById[game.platformId] ?: return
        val player = playerFor(game)
        if (player == null) {
            Sounds.play(Sfx.Error)
            launching = null
            toast("No emulator for ${platform.name} is installed")
            log("${game.title}: no emulator installed for ${platform.name}")
            return
        }
        val r = Launcher.launch(ctx, game, player)
        log("${game.title} → ${player.name}: ${r.error ?: "started"}\n   ${r.details}")
        if (r.error != null) {
            Sounds.play(Sfx.Error)
            launching = null
            toast(r.error)
            return
        }
        started(game, r.app)
    }

    private fun started(game: Game, pkg: String?) {
        store.addRecent(game.path)
        val old = stats[game.path] ?: PlayStats()
        stats = stats + (game.path to old.copy(lastPlayed = System.currentTimeMillis(), plays = old.plays + 1))
        store.setStats(stats)
        session = Session(game.path, pkg, System.currentTimeMillis(), SystemClock.elapsedRealtime())
        music.pause()
        postNowPlaying(game)
    }

    internal fun log(line: String) {
        val stamp = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date())
        launchLog = (listOf("$stamp  $line") + launchLog).take(60)
    }

    internal fun toggleFavorite(game: Game) {
        val isFav = game.path in favorites
        favorites = if (isFav) favorites - game.path else favorites + game.path
        store.setFavorites(favorites)
        toast(if (isFav) "Removed from favorites" else "Added to favorites")
        fixSelection()
    }

    internal fun toggleHidden(game: Game) {
        val hidden = game.path in hiddenGames
        hiddenGames = if (hidden) hiddenGames - game.path else hiddenGames + game.path
        store.setHiddenGames(hiddenGames)
        toast(if (hidden) "Game shown again" else "Game hidden. Turn on \"Show hidden games\" to see it.")
        fixSelection()
    }

    // ---------------- art ----------------

    private val appIcons = HashMap<String, Any?>()
    private val artCache = HashMap<String, Any?>()
    private var artCacheKey = ""

    /** What to draw on a game's tile. Cached: tiles ask for it on every redraw. */
    fun artModel(game: Game): Any? {
        // Reading these keeps tiles updating when any of them change.
        val key = "${prefs.onlineArt}|${prefs.artType}|${sgdbArt.size}|${raBoxArt.size}|${platforms.size}"
        if (key != artCacheKey) {
            artCache.clear()
            artCacheKey = key
        }
        if (artCache.containsKey(game.path)) return artCache[game.path]
        return computeArt(game).also { artCache[game.path] = it }
    }

    private fun computeArt(game: Game): Any? {
        game.localArt?.let { return File(it) }
        sgdbArt[game.path]?.takeIf { it.isNotEmpty() }?.let { return it }
        if (game.isSteam) return "${Steam.CDN}/${game.steamAppId}/library_600x900.jpg"
        raBoxArt[game.path]?.takeIf { it.isNotEmpty() }?.let { return it }
        if (game.isApp) {
            return appIcons.getOrPut(game.appPackage) {
                runCatching { ctx.packageManager.getApplicationIcon(game.appPackage) }.getOrNull()
            }
        }
        if (!prefs.onlineArt) return null
        val folder = when (prefs.artType) {
            "title" -> "Named_Titles"
            "snap" -> "Named_Snaps"
            else -> "Named_Boxarts"
        }
        return libretro(game, folder)
    }

    /** The big background / hero picture for a game. */
    fun heroModel(game: Game): Any? {
        if (game.isSteam) return "${Steam.CDN}/${game.steamAppId}/library_hero.jpg"
        val m = game.meta
        val local = when (prefs.heroArt) {
            "fanart" -> m.fanart ?: m.screenshot
            "title" -> m.titlescreen ?: m.screenshot
            "cover" -> game.localArt
            else -> m.screenshot ?: m.fanart ?: m.titlescreen
        }
        local?.let { return File(it) }
        if (game.isFile && prefs.onlineArt && prefs.heroArt != "cover") {
            libretro(game, if (prefs.heroArt == "title") "Named_Titles" else "Named_Snaps")?.let { return it }
        }
        return artModel(game)
    }

    private fun libretro(game: Game, folder: String): String? {
        val playlist = platformById[game.platformId]?.thumbnails ?: return null
        val name = game.fileName.replace(BadThumbChars, "_")
        return "https://thumbnails.libretro.com/${Uri.encode(playlist)}/$folder/${Uri.encode(name)}.png"
    }

    /** Called when a tile's art failed: try SteamGridDB once, if a key is set. */
    fun artFailed(game: Game) {
        val key = prefs.sgdbKey
        if (key.isBlank() || game.path in sgdbArt || !sgdbTried.add(game.path)) return
        viewModelScope.launch { fetchSgdb(game, key) }
    }

    internal suspend fun fetchSgdb(game: Game, key: String): Boolean = sgdbLock.withLock {
        val url = runCatching { SteamGridDb.findGrid(key, game.title) }.getOrNull()
        sgdbArt = sgdbArt + (game.path to (url ?: ""))
        store.setSgdbArt(sgdbArt)
        url != null
    }

    /** Looks up art on SteamGridDB for every game and app without local art. */
    internal fun fetchAllSgdb() {
        val key = prefs.sgdbKey
        if (key.isBlank()) {
            toast("Add your SteamGridDB API key first")
            return
        }
        val todo = (allGames + androidGames).filter { it.localArt == null && it.path !in sgdbArt }.distinctBy { it.path }
        toast("Looking up art for ${todo.size} games…")
        viewModelScope.launch {
            var found = 0
            todo.forEach { if (fetchSgdb(it, key)) found++ }
            toast("SteamGridDB: found art for $found of ${todo.size}")
        }
    }

    // ---------------- RetroAchievements ----------------

    internal fun loadRa(quiet: Boolean = false) {
        val u = prefs.raUser
        val k = prefs.raKey
        if (u.isBlank() || k.isBlank()) {
            raStatus = "Add your username and web API key"
            return
        }
        raStatus = "Connecting…"
        viewModelScope.launch {
            runCatching {
                raProfile = RetroAchievements.profile(u, k)
                raGames = RetroAchievements.recentGames(u, k)
                raAchievements = RetroAchievements.recentAchievements(u, k)
            }.onSuccess {
                raStatus = "Connected as ${raProfile?.user} · ${raProfile?.points} points"
                if (!quiet) toast("RetroAchievements connected")
            }.onFailure {
                raStatus = "Couldn't connect: ${it.message}"
                if (!quiet) toast(raStatus)
            }
        }
    }

    // ---------------- messages ----------------

    internal fun toast(text: String) {
        message = text
        messageJob?.cancel()
        messageJob = viewModelScope.launch {
            delay(2600)
            message = null
        }
    }

    override fun onCleared() {
        music.stop()
        super.onCleared()
    }

    companion object {
        private val BadThumbChars = Regex("[&*/:`<>?\\\\|\"]")
        val ThemeNames = linkedMapOf("amoled" to "AMOLED black", "dark" to "Dark gray", "midnight" to "Midnight blue", "light" to "Light")
        val SortNames = linkedMapOf(
            "name" to "Name", "recent" to "Recently played", "playtime" to "Most played", "added" to "Date added",
            "year" to "Release year", "rating" to "Rating", "platform" to "System",
        )
        val LayoutNames = linkedMapOf(
            "row" to "Home row (with info card)", "grid" to "Grid", "carousel" to "Carousel",
            "coverflow" to "Cover flow", "list" to "List with details",
        )
        val Accents = listOf(
            "Mint" to 0xFF5EE6C8, "Sky" to 0xFF5AB4FF, "Violet" to 0xFF8C6BFF, "Pink" to 0xFFFF7AB6,
            "Orange" to 0xFFFF9A4D, "Yellow" to 0xFFFFD54D, "Red" to 0xFFFF5C5C, "Lime" to 0xFFB6F25C,
            "Cyan" to 0xFF35E0F0, "White" to 0xFFEDEDED,
        )

        fun formatDuration(seconds: Long): String = when {
            seconds < 60 -> "Under a minute"
            seconds < 3600 -> "${seconds / 60} min"
            else -> "${seconds / 3600} h ${(seconds % 3600) / 60} min"
        }

        fun formatAgo(time: Long): String {
            val mins = (System.currentTimeMillis() - time) / 60_000
            return when {
                mins < 1 -> "Just now"
                mins < 60 -> "$mins min ago"
                mins < 60 * 24 -> "${mins / 60} h ago"
                mins < 60 * 24 * 2 -> "Yesterday"
                else -> "${mins / (60 * 24)} days ago"
            }
        }
    }
}
