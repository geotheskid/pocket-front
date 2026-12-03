package dev.pocketfront

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Environment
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

data class SettingRow(
    val label: String,
    val value: String = "",
    val header: Boolean = false,
    val change: ((Int) -> Unit)? = null,
)

class LibraryViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx: Application get() = getApplication()
    private val store = Store(app)

    var screen by mutableStateOf(Screen.Main)
        private set
    var zone by mutableStateOf(Zone.Grid)
        private set
    var systems by mutableStateOf<List<SystemDef>>(emptyList())
        private set
    var library by mutableStateOf<Map<String, List<Game>>>(emptyMap())
        private set
    var favorites by mutableStateOf(store.favorites())
        private set
    var recents by mutableStateOf(store.recents())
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
    var message by mutableStateOf<String?>(null)
        private set
    var romRoot by mutableStateOf(store.romRoot)
        private set
    var onlineArt by mutableStateOf(store.onlineArt)
        private set
    var swapAB by mutableStateOf(store.swapAB)
        private set
    private var emuChoices by mutableStateOf<Map<String, String>>(emptyMap())
    private var rootCandidates by mutableStateOf<List<String>>(emptyList())

    private val gridMemory = HashMap<String, Int>()
    private var messageJob: Job? = null

    val systemById: Map<String, SystemDef> by derivedStateOf { systems.associateBy { it.id } }

    val entries: List<RailEntry> by derivedStateOf {
        val byPath = HashMap<String, Game>()
        library.values.forEach { list -> list.forEach { byPath[it.path] = it } }
        val list = mutableListOf<RailEntry>()
        val rec = recents.mapNotNull { byPath[it] }
        if (rec.isNotEmpty()) list += RailEntry("recent", "Recent", rec)
        val fav = favorites.mapNotNull { byPath[it] }.sortedBy { it.title.lowercase() }
        if (fav.isNotEmpty()) list += RailEntry("favorites", "Favorites", fav)
        systems.forEach { s -> library[s.id]?.let { list += RailEntry(s.id, s.name, it) } }
        list
    }

    val railIndex: Int get() = entries.indexOfFirst { it.id == currentEntryId }.coerceAtLeast(0)
    val currentEntry: RailEntry? get() = entries.getOrNull(railIndex)
    val selectedGame: Game? get() = currentEntry?.games?.getOrNull(gridIndex)
    val gameCount: Int get() = library.values.sumOf { it.size }

    private val hasPermission: Boolean get() = Environment.isExternalStorageManager()

    init {
        if (hasPermission) startup() else screen = Screen.Setup
    }

    // ---------- lifecycle ----------

    fun onResume() {
        if (screen == Screen.Setup) {
            if (hasPermission) {
                screen = Screen.Main
                startup()
            }
            return
        }
        val newRecents = store.recents()
        if (newRecents != recents) {
            recents = newRecents
            if (currentEntryId == "recent") gridIndex = 0
        }
        fixSelection()
    }

    private fun startup() {
        val root = romRoot
        if (root == null || !File(root).isDirectory) {
            val found = Scanner.candidates().firstOrNull()
            if (found != null) {
                setRoot(found.absolutePath)
                return
            }
        }
        rescan()
    }

    fun rescan() {
        val root = romRoot?.let(::File)
        scanning = true
        viewModelScope.launch {
            val (sys, lib) = withContext(Dispatchers.IO) {
                val s = SystemsConfig.load(ctx, root)
                s to (if (root != null && root.isDirectory) Scanner.scan(root, s) else emptyMap())
            }
            systems = sys
            library = lib
            emuChoices = sys.associate { it.id to (store.emulatorFor(it.id) ?: "") }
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

    // ---------- input ----------

    /** Returns false when Back wasn't used, so the activity can step aside. */
    fun onAction(a: Action): Boolean = when (screen) {
        Screen.Setup -> {
            if (a == Action.Confirm) requestPermission()
            a != Action.Back
        }
        Screen.Settings -> settingsAction(a)
        Screen.Main -> mainAction(a)
    }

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
        val c = columns.coerceAtLeast(1)
        when (a) {
            Action.Left -> if (gridIndex % c == 0) zone = Zone.Rail else gridIndex--
            Action.Right -> if (gridIndex % c < c - 1 && gridIndex + 1 < n) gridIndex++
            Action.Up -> if (gridIndex - c >= 0) gridIndex -= c
            Action.Down -> when {
                gridIndex + c < n -> gridIndex += c
                gridIndex / c < (n - 1) / c -> gridIndex = n - 1
            }
            Action.PageUp -> gridIndex = maxOf(0, gridIndex - c * 3)
            Action.PageDown -> gridIndex = minOf(n - 1, gridIndex + c * 3)
            Action.Confirm -> selectedGame?.let { launch(it) }
            Action.Favorite -> selectedGame?.let { toggleFavorite(it) }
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

    fun tapSetting(index: Int) {
        val row = settingsRows.getOrNull(index) ?: return
        if (row.header) return
        settingsIndex = index
        row.change?.invoke(1)
    }

    fun closeSettings() {
        screen = Screen.Main
    }

    // ---------- games ----------

    fun launch(game: Game) {
        val sys = systemById[game.systemId] ?: return
        val emu = Launcher.pick(ctx, sys, store.emulatorFor(sys.id))
        if (emu == null) {
            toast("No emulator is set up for ${sys.name}")
            return
        }
        val error = Launcher.launch(ctx, game, emu)
        if (error != null) toast(error) else store.addRecent(game.path)
    }

    private fun toggleFavorite(game: Game) {
        val isFav = game.path in favorites
        favorites = if (isFav) favorites - game.path else favorites + game.path
        store.setFavorites(favorites)
        toast(if (isFav) "Removed from favorites" else "Added to favorites")
        fixSelection()
    }

    fun artModel(game: Game): Any? {
        game.localArt?.let { return File(it) }
        if (!onlineArt) return null
        val playlist = systemById[game.systemId]?.thumbnails ?: return null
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

    // ---------- setup & settings ----------

    fun requestPermission() {
        val intent = Intent(
            Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
            Uri.parse("package:${ctx.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { ctx.startActivity(intent) }.onFailure {
            runCatching {
                ctx.startActivity(
                    Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
    }

    private fun openSettings() {
        rootCandidates = Scanner.candidates().map { it.absolutePath }
        settingsIndex = 1
        screen = Screen.Settings
    }

    val settingsRows: List<SettingRow>
        get() = buildList {
            add(SettingRow("General", header = true))
            add(SettingRow("ROM folder", romRoot ?: "Not found") { d -> cycleRoot(d) })
            add(SettingRow("Download box art", if (onlineArt) "On" else "Off") {
                onlineArt = !onlineArt
                store.onlineArt = onlineArt
            })
            add(SettingRow("Swap A and B", if (swapAB) "On" else "Off") {
                swapAB = !swapAB
                store.swapAB = swapAB
            })
            add(SettingRow("Rescan library", if (scanning) "Scanning…" else "$gameCount games") {
                rescan()
                toast("Rescanning your games…")
            })
            add(SettingRow("Use as home screen", "Open Android setting") {
                runCatching {
                    ctx.startActivity(Intent(Settings.ACTION_HOME_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            })
            val withGames = systems.filter { library.containsKey(it.id) }
            if (withGames.isNotEmpty()) add(SettingRow("Emulators", header = true))
            withGames.forEach { s ->
                val chosen = emuChoices[s.id]?.ifBlank { null }
                val emu = Launcher.pick(ctx, s, chosen)
                val value = when {
                    emu == null -> "None"
                    Launcher.isAvailable(ctx, emu) -> emu.name
                    else -> "${emu.name} (not installed)"
                }
                add(SettingRow(s.name, value) { d -> cycleEmulator(s, d) })
            }
        }

    private fun settingsAction(a: Action): Boolean {
        val rows = settingsRows
        when (a) {
            Action.Up -> moveSetting(rows, -1)
            Action.Down -> moveSetting(rows, 1)
            Action.Confirm, Action.Right -> rows.getOrNull(settingsIndex)?.change?.invoke(1)
            Action.Left -> rows.getOrNull(settingsIndex)?.change?.invoke(-1)
            Action.Back, Action.Menu -> closeSettings()
            else -> {}
        }
        return true
    }

    private fun moveSetting(rows: List<SettingRow>, d: Int) {
        var i = settingsIndex + d
        while (i in rows.indices && rows[i].header) i += d
        if (i in rows.indices) settingsIndex = i
    }

    private fun cycleRoot(d: Int) {
        val list = (rootCandidates + listOfNotNull(romRoot)).distinct()
        if (list.isEmpty()) {
            toast("No ROM folder found. Make a folder called ROMs on your SD card or internal storage.")
            return
        }
        val i = (list.indexOf(romRoot) + d).mod(list.size)
        if (list[i] != romRoot) setRoot(list[i])
    }

    private fun cycleEmulator(s: SystemDef, d: Int) {
        val list = s.emulators
        if (list.isEmpty()) return
        val current = Launcher.pick(ctx, s, emuChoices[s.id]?.ifBlank { null })
        val i = (list.indexOf(current) + d).mod(list.size)
        store.setEmulator(s.id, list[i].name)
        emuChoices = emuChoices + (s.id to list[i].name)
    }
}
