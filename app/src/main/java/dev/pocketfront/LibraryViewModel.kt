package dev.pocketfront

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.os.SystemClock
import android.provider.Settings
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
import kotlinx.coroutines.withContext
import java.io.File

enum class Screen { Setup, Main, Settings }
enum class Zone { Rail, Grid }

data class RailEntry(val id: String, val label: String, val games: List<Game>)

/** A settings line. Lines without [change] can't be selected (headers and info). */
data class SettingRow(
    val label: String,
    val value: String = "",
    val header: Boolean = false,
    val change: ((Int) -> Unit)? = null,
)

class LibraryViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx: Application get() = getApplication()
    private val store = Store(app)

    // ---------- state ----------

    var prefs by mutableStateOf(store.prefs)
        private set
    var screen by mutableStateOf(Screen.Main)
        private set
    var setupStep by mutableIntStateOf(0)
        private set
    var setupIndex by mutableIntStateOf(0)
        private set
    var zone by mutableStateOf(Zone.Grid)
        private set
    var platforms by mutableStateOf<List<Platform>>(emptyList())
        private set
    var library by mutableStateOf<Map<String, List<Game>>>(emptyMap())
        private set
    var favorites by mutableStateOf(store.favorites())
        private set
    var hiddenGames by mutableStateOf(store.hiddenGames())
        private set
    var hiddenPlatforms by mutableStateOf(store.hiddenPlatforms())
        private set
    var recents by mutableStateOf(store.recents())
        private set
    var stats by mutableStateOf(store.stats())
        private set
    var gamePlayers by mutableStateOf(store.gamePlayers())
        private set
    var scanning by mutableStateOf(false)
        private set
    var currentEntryId by mutableStateOf<String?>(null)
        private set
    var gridIndex by mutableIntStateOf(0)
        private set
    var columns by mutableIntStateOf(5)
    var settingsIndex by mutableIntStateOf(1)
        private set
    var menuOpen by mutableStateOf(false)
        private set
    var menuIndex by mutableIntStateOf(0)
        private set
    var message by mutableStateOf<String?>(null)
        private set
    var romRoot by mutableStateOf(store.romRoot)
        private set
    var rootCandidates by mutableStateOf<List<String>>(emptyList())
        private set
    private var platformChoices by mutableStateOf<Map<String, String>>(emptyMap())
    var hasStorage by mutableStateOf(Environment.isExternalStorageManager())
        private set

    private val gridMemory = HashMap<String, Int>()
    private var messageJob: Job? = null
    private var session: Pair<String, Long>? = null

    val platformById: Map<String, Platform> by derivedStateOf { platforms.associateBy { it.id } }

    val entries: List<RailEntry> by derivedStateOf {
        val showHidden = prefs.showHidden
        val byPath = HashMap<String, Game>()
        library.values.forEach { list -> list.forEach { byPath[it.path] = it } }
        fun visible(g: Game) = showHidden || g.path !in hiddenGames
        val list = mutableListOf<RailEntry>()
        if (prefs.showRecent) {
            val rec = recents.mapNotNull { byPath[it] }.filter(::visible)
            if (rec.isNotEmpty()) list += RailEntry("recent", "Recent", rec)
        }
        if (prefs.showFavorites) {
            val fav = favorites.mapNotNull { byPath[it] }.filter(::visible).sortedBy { it.title.lowercase() }
            if (fav.isNotEmpty()) list += RailEntry("favorites", "Favorites", fav)
        }
        platforms.forEach { p ->
            if (!showHidden && p.id in hiddenPlatforms) return@forEach
            val games = library[p.id]?.filter(::visible) ?: return@forEach
            if (games.isNotEmpty()) list += RailEntry(p.id, p.name, sorted(games))
        }
        list
    }

    private fun sorted(games: List<Game>): List<Game> = when (prefs.sort) {
        "recent" -> games.sortedWith(compareByDescending<Game> { stats[it.path]?.lastPlayed ?: 0 }.thenBy { it.title.lowercase() })
        "playtime" -> games.sortedWith(compareByDescending<Game> { stats[it.path]?.seconds ?: 0 }.thenBy { it.title.lowercase() })
        else -> games
    }

    val railIndex: Int get() = entries.indexOfFirst { it.id == currentEntryId }.coerceAtLeast(0)
    val currentEntry: RailEntry? get() = entries.getOrNull(railIndex)
    val selectedGame: Game? get() = currentEntry?.games?.getOrNull(gridIndex)
    val gameCount: Int get() = library.values.sumOf { it.size }

    init {
        if (hasStorage && store.setupDone) startup() else screen = Screen.Setup
        if (hasStorage && !store.setupDone) beginFolderStep()
    }

    // ---------- lifecycle ----------

    fun onResume() {
        hasStorage = Environment.isExternalStorageManager()
        endSession()
        if (screen == Screen.Setup) {
            if (hasStorage && setupStep == 0) beginFolderStep()
            return
        }
        val newRecents = store.recents()
        if (newRecents != recents) {
            recents = newRecents
            if (currentEntryId == "recent") gridIndex = 0
        }
        fixSelection()
    }

    /** Adds the time spent in the emulator to the game's play time. */
    private fun endSession() {
        val (path, started) = session ?: return
        session = null
        val seconds = (SystemClock.elapsedRealtime() - started) / 1000
        if (seconds < 10) return
        val old = stats[path] ?: PlayStats()
        stats = stats + (path to old.copy(seconds = old.seconds + minOf(seconds, 12 * 3600L)))
        store.setStats(stats)
    }

    private fun startup() {
        val root = romRoot
        if (root == null || !File(root).isDirectory) {
            Scanner.candidates().firstOrNull()?.let {
                setRoot(it.absolutePath)
                return
            }
        }
        rescan()
    }

    fun rescan() {
        val root = romRoot?.let(::File)
        scanning = true
        viewModelScope.launch {
            val (plats, lib) = withContext(Dispatchers.IO) {
                val p = PlatformsConfig.load(ctx, root)
                p to (if (root != null && root.isDirectory) Scanner.scan(root, p) else emptyMap())
            }
            platforms = plats
            library = lib
            platformChoices = plats.mapNotNull { p -> store.playerFor(p.id)?.let { p.id to it } }.toMap()
            scanning = false
            if (currentEntryId == null || entries.none { it.id == currentEntryId }) {
                currentEntryId = store.lastEntry?.takeIf { id -> entries.any { it.id == id } }
                    ?: entries.firstOrNull()?.id
                gridIndex = gridMemory[currentEntryId] ?: 0
            }
            fixSelection()
        }
    }

    private fun setRoot(path: String) {
        romRoot = path
        store.romRoot = path
        currentEntryId = null
        gridMemory.clear()
        rescan()
    }

    private fun fixSelection() {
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

    private fun updatePrefs(change: (Prefs) -> Prefs) {
        prefs = change(prefs)
        store.prefs = prefs
        fixSelection()
    }

    // ---------- setup ----------

    private fun beginFolderStep() {
        rootCandidates = Scanner.candidates().map { it.absolutePath }
        setupStep = 1
        setupIndex = rootCandidates.indexOf(romRoot).coerceAtLeast(0)
    }

    /** Options on the folder step: each detected folder, then "Rescan". */
    val setupOptions: List<String> get() = rootCandidates + "Look again"

    private fun setupAction(a: Action): Boolean {
        if (setupStep == 0) {
            if (a == Action.Confirm) requestStorage()
            return a != Action.Back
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
        setRoot(path)
    }

    fun requestStorage() {
        val intent = Intent(
            Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
            Uri.parse("package:${ctx.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { ctx.startActivity(intent) }.onFailure {
            openSystemSetting(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
        }
    }

    private fun openSystemSetting(action: String, withPackage: Boolean = false) {
        val intent = Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (withPackage) intent.data = Uri.parse("package:${ctx.packageName}")
        runCatching { ctx.startActivity(intent) }.onFailure { toast("This device doesn't have that setting") }
    }

    // ---------- input ----------

    /** Returns false when Back wasn't used, so the activity can step aside. */
    fun onAction(a: Action): Boolean {
        if (menuOpen) return menuAction(a)
        return when (screen) {
            Screen.Setup -> setupAction(a)
            Screen.Settings -> settingsAction(a)
            Screen.Main -> mainAction(a)
        }
    }

    private val carousel: Boolean get() = prefs.layout == "carousel"

    private fun mainAction(a: Action): Boolean {
        when (a) {
            Action.PrevTab -> switchEntry(-1, wrap = true)
            Action.NextTab -> switchEntry(1, wrap = true)
            Action.Menu -> openSettings()
            Action.Random -> {
                val games = currentEntry?.games
                if (!games.isNullOrEmpty()) {
                    gridIndex = games.indices.random()
                    zone = Zone.Grid
                }
            }
            else -> return if (zone == Zone.Rail) railAction(a) else gridAction(a)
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
            if (a == Action.Left || a == Action.Back) zone = Zone.Rail
            return true
        }
        val n = games.size
        val c = if (carousel) n else columns.coerceAtLeast(1)
        when (a) {
            Action.Left -> if (gridIndex % c == 0) zone = Zone.Rail else gridIndex--
            Action.Right -> if (gridIndex % c < c - 1 && gridIndex + 1 < n) gridIndex++
            Action.Up -> if (carousel) switchEntry(-1, wrap = false) else if (gridIndex - c >= 0) gridIndex -= c
            Action.Down -> when {
                carousel -> switchEntry(1, wrap = false)
                gridIndex + c < n -> gridIndex += c
                gridIndex / c < (n - 1) / c -> gridIndex = n - 1
            }
            Action.PageUp -> gridIndex = maxOf(0, gridIndex - (if (carousel) 5 else c * 3))
            Action.PageDown -> gridIndex = minOf(n - 1, gridIndex + (if (carousel) 5 else c * 3))
            Action.Confirm -> selectedGame?.let { launch(it) }
            Action.Favorite -> selectedGame?.let { toggleFavorite(it) }
            Action.Options -> openMenu()
            Action.Back -> zone = Zone.Rail
            else -> {}
        }
        return true
    }

    private fun switchEntry(delta: Int, wrap: Boolean) {
        val list = entries
        if (list.isEmpty()) return
        val target = if (wrap) (railIndex + delta).mod(list.size) else (railIndex + delta).coerceIn(0, list.lastIndex)
        showEntry(target)
    }

    private fun showEntry(index: Int) {
        val entry = entries.getOrNull(index) ?: return
        currentEntryId?.let { gridMemory[it] = gridIndex }
        currentEntryId = entry.id
        store.lastEntry = entry.id
        gridIndex = (gridMemory[entry.id] ?: 0).coerceIn(0, maxOf(0, entry.games.size - 1))
    }

    // ---------- touch ----------

    fun selectEntry(index: Int) {
        showEntry(index)
        zone = Zone.Rail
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
        openMenu()
    }

    fun tapSetting(index: Int) {
        val row = settingsRows.getOrNull(index) ?: return
        val change = row.change ?: return
        settingsIndex = index
        change(1)
    }

    fun tapMenu(index: Int) {
        val row = menuRows.getOrNull(index) ?: return
        val change = row.change ?: return
        menuIndex = index
        change(1)
    }

    fun closeSettings() {
        screen = Screen.Main
        fixSelection()
    }

    fun closeMenu() {
        menuOpen = false
    }

    // ---------- games ----------

    fun playerFor(game: Game): Player? {
        val platform = platformById[game.platformId] ?: return null
        return Launcher.pick(ctx, platform, game, gamePlayers[game.path], platformChoices[platform.id])
    }

    fun launch(game: Game) {
        val platform = platformById[game.platformId] ?: return
        val player = playerFor(game)
        if (player == null) {
            toast("No emulator for ${platform.name} is installed")
            return
        }
        val error = Launcher.launch(ctx, game, player)
        if (error != null) {
            toast(error)
            return
        }
        store.addRecent(game.path)
        val old = stats[game.path] ?: PlayStats()
        stats = stats + (game.path to old.copy(lastPlayed = System.currentTimeMillis(), plays = old.plays + 1))
        store.setStats(stats)
        session = game.path to SystemClock.elapsedRealtime()
    }

    private fun toggleFavorite(game: Game) {
        val isFav = game.path in favorites
        favorites = if (isFav) favorites - game.path else favorites + game.path
        store.setFavorites(favorites)
        toast(if (isFav) "Removed from favorites" else "Added to favorites")
        fixSelection()
    }

    private fun toggleHidden(game: Game) {
        val hidden = game.path in hiddenGames
        hiddenGames = if (hidden) hiddenGames - game.path else hiddenGames + game.path
        store.setHiddenGames(hiddenGames)
        toast(if (hidden) "Game shown again" else "Game hidden. Turn on \"Show hidden games\" in Settings to see it.")
        fixSelection()
    }

    fun artModel(game: Game): Any? {
        game.localArt?.let { return File(it) }
        if (!prefs.onlineArt) return null
        val playlist = platformById[game.platformId]?.thumbnails ?: return null
        val name = game.fileName.replace(Regex("[&*/:`<>?\\\\|\"]"), "_")
        return "https://thumbnails.libretro.com/${Uri.encode(playlist)}/Named_Boxarts/${Uri.encode(name)}.png"
    }

    private fun toast(text: String) {
        message = text
        messageJob?.cancel()
        messageJob = viewModelScope.launch {
            delay(2500)
            message = null
        }
    }

    // ---------- game menu (Y) ----------

    private fun openMenu() {
        if (selectedGame == null) return
        menuIndex = 0
        menuOpen = true
    }

    val menuRows: List<SettingRow>
        get() {
            val game = selectedGame ?: return emptyList()
            val platform = platformById[game.platformId]
            val stat = stats[game.path]
            val custom = gamePlayers[game.path]
            val player = playerFor(game)
            return buildList {
                add(SettingRow("Play", player?.name ?: "No emulator installed") {
                    closeMenu()
                    launch(game)
                })
                add(SettingRow(if (game.path in favorites) "Remove from favorites" else "Add to favorites") {
                    toggleFavorite(game)
                })
                add(SettingRow("Emulator for this game", custom ?: "Same as ${platform?.name ?: "system"}") { d ->
                    cycleGamePlayer(game, d)
                })
                add(SettingRow(if (game.path in hiddenGames) "Unhide this game" else "Hide this game") {
                    toggleHidden(game)
                    closeMenu()
                })
                add(SettingRow("Details", header = true))
                add(SettingRow("Play time", stat?.let { formatDuration(it.seconds) } ?: "Not played yet"))
                if (stat != null && stat.lastPlayed > 0) {
                    add(SettingRow("Last played", formatAgo(stat.lastPlayed)))
                    add(SettingRow("Times played", stat.plays.toString()))
                }
                add(SettingRow("File", game.path))
            }
        }

    private fun menuAction(a: Action): Boolean {
        val rows = menuRows
        when (a) {
            Action.Up -> menuIndex = step(rows, menuIndex, -1)
            Action.Down -> menuIndex = step(rows, menuIndex, 1)
            Action.Confirm, Action.Right -> rows.getOrNull(menuIndex)?.change?.invoke(1)
            Action.Left -> rows.getOrNull(menuIndex)?.change?.invoke(-1)
            Action.Back, Action.Options, Action.Menu -> closeMenu()
            Action.Favorite -> selectedGame?.let { toggleFavorite(it) }
            else -> {}
        }
        return true
    }

    private fun cycleGamePlayer(game: Game, d: Int) {
        val platform = platformById[game.platformId] ?: return
        val file = File(game.path)
        val options: List<String?> = listOf<String?>(null) +
            platform.players.filter { it.accepts(file) && Launcher.isAvailable(ctx, it) }.map { it.name }
        val i = (options.indexOf(gamePlayers[game.path]) + d).mod(options.size)
        val choice = options[i]
        gamePlayers = if (choice == null) gamePlayers - game.path else gamePlayers + (game.path to choice)
        store.setGamePlayers(gamePlayers)
    }

    // ---------- settings ----------

    private fun openSettings() {
        rootCandidates = Scanner.candidates().map { it.absolutePath }
        hasStorage = Environment.isExternalStorageManager()
        settingsIndex = step(settingsRows, 0, 1)
        screen = Screen.Settings
    }

    private fun onOff(b: Boolean) = if (b) "On" else "Off"

    private fun <T> cycle(list: List<T>, current: T, d: Int): T =
        list[(list.indexOf(current).coerceAtLeast(0) + d).mod(list.size)]

    val settingsRows: List<SettingRow>
        get() = buildList {
            val pr = prefs

            add(SettingRow("Appearance", header = true))
            add(SettingRow("Theme", ThemeNames[pr.theme] ?: pr.theme) { d ->
                updatePrefs { it.copy(theme = cycle(ThemeNames.keys.toList(), it.theme, d)) }
            })
            add(SettingRow("Accent color", Accents[pr.accent.coerceIn(0, Accents.lastIndex)].first) { d ->
                updatePrefs { it.copy(accent = (it.accent + d).mod(Accents.size)) }
            })
            add(SettingRow("Tile corners", listOf("Square", "Rounded", "Round")[pr.corners.coerceIn(0, 2)]) { d ->
                updatePrefs { it.copy(corners = (it.corners + d).mod(3)) }
            })
            add(SettingRow("Box art", if (pr.artFill) "Fill the tile" else "Fit inside the tile") {
                updatePrefs { it.copy(artFill = !it.artFill) }
            })
            add(SettingRow("Animations", onOff(pr.animations)) { updatePrefs { it.copy(animations = !it.animations) } })

            add(SettingRow("Layout", header = true))
            add(SettingRow("Style", if (pr.layout == "carousel") "Carousel" else "Grid") {
                updatePrefs { it.copy(layout = if (it.layout == "carousel") "grid" else "carousel") }
            })
            add(SettingRow("Grid size", listOf("Small", "Medium", "Large")[pr.gridSize.coerceIn(0, 2)]) { d ->
                updatePrefs { it.copy(gridSize = (it.gridSize + d).mod(3)) }
            })
            add(SettingRow("Game names under covers", onOff(pr.showTitles)) { updatePrefs { it.copy(showTitles = !it.showTitles) } })
            add(SettingRow("Clock", onOff(pr.showClock)) { updatePrefs { it.copy(showClock = !it.showClock) } })
            add(SettingRow("24-hour clock", onOff(pr.clock24)) { updatePrefs { it.copy(clock24 = !it.clock24) } })
            add(SettingRow("Battery level", onOff(pr.showBattery)) { updatePrefs { it.copy(showBattery = !it.showBattery) } })
            add(SettingRow("Button hints", onOff(pr.showHints)) { updatePrefs { it.copy(showHints = !it.showHints) } })

            add(SettingRow("Library", header = true))
            add(SettingRow("ROM folder", romRoot ?: "Not found") { d -> cycleRoot(d) })
            add(SettingRow("Sort games by", SortNames[pr.sort] ?: pr.sort) { d ->
                updatePrefs { it.copy(sort = cycle(SortNames.keys.toList(), it.sort, d)) }
            })
            add(SettingRow("Recent list", onOff(pr.showRecent)) { updatePrefs { it.copy(showRecent = !it.showRecent) } })
            add(SettingRow("Favorites list", onOff(pr.showFavorites)) { updatePrefs { it.copy(showFavorites = !it.showFavorites) } })
            add(SettingRow("Show hidden games and systems", onOff(pr.showHidden)) { updatePrefs { it.copy(showHidden = !it.showHidden) } })
            add(SettingRow("Download box art", onOff(pr.onlineArt)) { updatePrefs { it.copy(onlineArt = !it.onlineArt) } })
            add(SettingRow("Rescan library", if (scanning) "Scanning…" else "$gameCount games") {
                rescan()
                toast("Rescanning your games…")
            })

            add(SettingRow("Controls", header = true))
            add(SettingRow("Swap A and B", onOff(pr.swapAB)) { updatePrefs { it.copy(swapAB = !it.swapAB) } })
            add(SettingRow("Vibrate when moving", onOff(pr.haptics)) { updatePrefs { it.copy(haptics = !it.haptics) } })

            val withGames = platforms.filter { library.containsKey(it.id) }
            if (withGames.isNotEmpty()) {
                add(SettingRow("Emulators", header = true))
                withGames.forEach { p ->
                    val chosen = platformChoices[p.id]
                    val auto = Launcher.pick(ctx, p, null, null, null)
                    val value = when {
                        chosen != null -> chosen + if (p.players.firstOrNull { it.name == chosen }?.let { Launcher.isAvailable(ctx, it) } == true) "" else " (not installed)"
                        auto != null -> "Auto: ${auto.name}"
                        else -> "None installed"
                    }
                    add(SettingRow(p.name, value) { d -> cyclePlatformPlayer(p, d) })
                }

                add(SettingRow("Systems shown", header = true))
                withGames.forEach { p ->
                    add(SettingRow(p.name, if (p.id in hiddenPlatforms) "Hidden" else "Shown") { togglePlatform(p) })
                }
            }

            add(SettingRow("Permissions", header = true))
            add(SettingRow("Storage access", if (hasStorage) "Allowed" else "Not allowed — press A") { requestStorage() })
            add(SettingRow("Use as home screen", "Open Android setting") { openSystemSetting(Settings.ACTION_HOME_SETTINGS) })
            add(SettingRow("All app permissions", "Open Android setting") {
                openSystemSetting(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, withPackage = true)
            })

            add(SettingRow("About", header = true))
            add(SettingRow("Version", runCatching {
                ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName
            }.getOrNull() ?: "?"))
            add(SettingRow("Known systems", "${platforms.size} systems, ${platforms.sumOf { it.players.size }} emulator setups"))
        }

    private fun settingsAction(a: Action): Boolean {
        val rows = settingsRows
        when (a) {
            Action.Up -> settingsIndex = step(rows, settingsIndex, -1)
            Action.Down -> settingsIndex = step(rows, settingsIndex, 1)
            Action.PageUp -> repeat(6) { settingsIndex = step(rows, settingsIndex, -1) }
            Action.PageDown -> repeat(6) { settingsIndex = step(rows, settingsIndex, 1) }
            Action.Confirm, Action.Right -> rows.getOrNull(settingsIndex)?.change?.invoke(1)
            Action.Left -> rows.getOrNull(settingsIndex)?.change?.invoke(-1)
            Action.Back, Action.Menu -> closeSettings()
            else -> {}
        }
        return true
    }

    /** Next selectable row in direction [d], or the same row at the ends. */
    private fun step(rows: List<SettingRow>, from: Int, d: Int): Int {
        var i = from + d
        while (i in rows.indices && rows[i].change == null) i += d
        return if (i in rows.indices) i else from
    }

    private fun cycleRoot(d: Int) {
        val list = (rootCandidates + listOfNotNull(romRoot)).distinct()
        if (list.isEmpty()) {
            toast("No ROM folder found. Make a folder called ROMs on your SD card or internal storage.")
            return
        }
        val next = cycle(list, romRoot ?: list.first(), d)
        if (next != romRoot) setRoot(next)
    }

    private fun cyclePlatformPlayer(p: Platform, d: Int) {
        val options: List<String?> = listOf<String?>(null) + p.players.filter { Launcher.isAvailable(ctx, it) }.map { it.name }
        val i = (options.indexOf(platformChoices[p.id]) + d).mod(options.size)
        val choice = options[i]
        store.setPlayer(p.id, choice)
        platformChoices = if (choice == null) platformChoices - p.id else platformChoices + (p.id to choice)
    }

    private fun togglePlatform(p: Platform) {
        hiddenPlatforms = if (p.id in hiddenPlatforms) hiddenPlatforms - p.id else hiddenPlatforms + p.id
        store.setHiddenPlatforms(hiddenPlatforms)
    }

    companion object {
        val ThemeNames = linkedMapOf("amoled" to "AMOLED black", "dark" to "Dark gray", "light" to "Light")
        val SortNames = linkedMapOf("name" to "Name", "recent" to "Recently played", "playtime" to "Most played")
        val Accents = listOf(
            "Mint" to 0xFF5EE6C8, "Sky" to 0xFF5AB4FF, "Violet" to 0xFFA98BFF, "Pink" to 0xFFFF7AB6,
            "Orange" to 0xFFFF9A4D, "Yellow" to 0xFFFFD54D, "Red" to 0xFFFF5C5C, "White" to 0xFFEDEDED,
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
