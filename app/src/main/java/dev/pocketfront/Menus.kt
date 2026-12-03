package dev.pocketfront

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Process
import android.provider.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.lifecycle.viewModelScope
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ======================= shared helpers =======================

/** Next selectable row in direction [d], or the same row at the ends. */
internal fun step(rows: List<SettingRow>, from: Int, d: Int): Int {
    var i = from + d
    while (i in rows.indices && rows[i].change == null) i += d
    return if (i in rows.indices) i else from
}

internal fun firstSelectable(rows: List<SettingRow>): Int = rows.indexOfFirst { it.change != null }.coerceAtLeast(0)

/** A = 0, ← = -1, → = +1. Cycling rows treat A like →. */
private fun dir(d: Int) = if (d == 0) 1 else d

private fun onOff(b: Boolean) = if (b) "On" else "Off"

private fun <T> cycle(list: List<T>, current: T, d: Int): T =
    list[(list.indexOf(current).coerceAtLeast(0) + dir(d)).mod(list.size)]

private fun bar(value: Int, max: Int): String {
    val filled = ((value.toFloat() / max) * 10).toInt().coerceIn(0, 10)
    return "▮".repeat(filled) + "▯".repeat(10 - filled)
}

/** Handles A / ← / → on a list of rows. */
private fun rowAction(rows: List<SettingRow>, index: Int, a: Action): Boolean {
    val row = rows.getOrNull(index) ?: return false
    val change = row.change ?: return false
    when (a) {
        Action.Confirm -> change(0)
        Action.Right -> change(1)
        Action.Left -> change(-1)
        else -> return false
    }
    return true
}

/** Asks for a second press before doing something that can't be undone. */
private fun LibraryViewModel.confirm(key: String, what: String, action: () -> Unit) {
    if (confirmKey == key) {
        confirmKey = null
        action()
    } else {
        confirmKey = key
        toast("Press A again to $what")
    }
}

// ======================= overlays =======================

fun LibraryViewModel.openOverlay(o: Overlay) {
    if (o == Overlay.Game && selectedGame == null) return
    overlay = o
    tick++
    overlayIndex = firstSelectable(overlayRows)
    if (o == Overlay.Profile && raProfile == null) loadRa(quiet = true)
}

fun LibraryViewModel.closeOverlay() {
    overlay = Overlay.None
    confirmKey = null
}

fun LibraryViewModel.tapOverlay(index: Int) {
    overlayIndex = index
    rowAction(overlayRows, index, Action.Confirm)
}

internal fun LibraryViewModel.overlayAction(a: Action): Boolean {
    val rows = overlayRows
    when (a) {
        Action.Up -> overlayIndex = step(rows, overlayIndex, -1)
        Action.Down -> overlayIndex = step(rows, overlayIndex, 1)
        Action.PageUp -> repeat(6) { overlayIndex = step(rows, overlayIndex, -1) }
        Action.PageDown -> repeat(6) { overlayIndex = step(rows, overlayIndex, 1) }
        Action.Confirm, Action.Left, Action.Right -> rowAction(rows, overlayIndex, a)
        Action.Back -> closeOverlay()
        Action.Menu -> if (overlay == Overlay.Start) closeOverlay() else openOverlay(Overlay.Start)
        Action.Quick -> if (overlay == Overlay.Quick) closeOverlay() else openOverlay(Overlay.Quick)
        Action.Options -> if (overlay == Overlay.Game) closeOverlay()
        Action.Favorite -> if (overlay == Overlay.Game) selectedGame?.let { toggleFavorite(it) }
        else -> {}
    }
    return true
}

val LibraryViewModel.overlayTitle: String
    get() = when (overlay) {
        Overlay.Start -> "Menu"
        Overlay.Quick -> "Quick settings"
        Overlay.Game -> selectedGame?.title ?: ""
        Overlay.Presets -> "Presets"
        Overlay.Profile -> "RetroAchievements"
        Overlay.Log -> "Launch log"
        Overlay.Systems -> "Go to"
        Overlay.Achievements -> "Achievements · " + (selectedGame?.title ?: "")
        Overlay.Social -> "Friends"
        Overlay.None -> ""
    }

val LibraryViewModel.overlayRows: List<SettingRow>
    get() = when (overlay) {
        Overlay.Start -> startRows()
        Overlay.Quick -> quickRows()
        Overlay.Game -> gameRows()
        Overlay.Presets -> presetRows()
        Overlay.Profile -> profileRows()
        Overlay.Log -> launchLog.ifEmpty { listOf("Nothing launched yet") }.map { SettingRow(it) }
        Overlay.Achievements -> achievementRows()
        Overlay.Social -> socialRows()
        Overlay.Systems -> entries.mapIndexed { i, e ->
            SettingRow(e.label, "${e.games.size}") {
                showEntry(i)
                zone = Zone.Grid
                closeOverlay()
            }
        }
        Overlay.None -> emptyList()
    }

// ---------------- Start menu ----------------

private fun LibraryViewModel.startRows(): List<SettingRow> = buildList {
    if (update != null || updateProgress != null) add(SettingRow("Update #1skids frontend", updateLabel) { installUpdate() })
    add(SettingRow("Search", "L3") { closeOverlay(); openSearch() })
    add(SettingRow("Go to system or list") { openOverlay(Overlay.Systems) })
    add(SettingRow("Filter", FilterNames[prefs.filter] ?: prefs.filter) { d ->
        updatePrefs { it.copy(filter = cycle(FilterNames.keys.toList(), it.filter, d)) }
    })
    add(SettingRow("Sort", SortNamesFor(prefs.sort)) { d ->
        updatePrefs { it.copy(sort = cycle(LibraryViewModel.SortNames.keys.toList(), it.sort, d)) }
    })
    add(SettingRow("Layout", LibraryViewModel.LayoutNames[prefs.layout] ?: prefs.layout) { d ->
        updatePrefs { it.copy(layout = cycle(LibraryViewModel.LayoutNames.keys.toList(), it.layout, d)) }
    })
    add(SettingRow("Random game") {
        val games = currentEntry?.games
        if (!games.isNullOrEmpty()) {
            gridIndex = games.indices.random()
            zone = Zone.Grid
        }
        closeOverlay()
    })
    add(SettingRow("New collection") {
        closeOverlay()
        newCollection(null)
    })
    add(SettingRow("Manage presets") { openOverlay(Overlay.Presets) })
    add(SettingRow("Apps") {
        closeOverlay()
        entries.indexOfFirst { it.id == ANDROID_APPS }.takeIf { it >= 0 }?.let { showEntry(it); zone = Zone.Grid }
            ?: toast("Turn on the Apps list in Settings → Library & Data")
    })
    add(SettingRow("Friends", steamMe?.let { "Steam · ${steamFriends.count { f -> f.state != 0 }} online" } ?: "Steam") { openSocial() })
    add(SettingRow("RetroAchievements", raProfile?.user ?: "Not connected") { openOverlay(Overlay.Profile) })
    add(SettingRow("Quick settings", "SELECT") { openOverlay(Overlay.Quick) })
    add(SettingRow("Settings") {
        closeOverlay()
        openSettings()
    })
    add(SettingRow("Rescan library", if (scanning) "Scanning…" else "$gameCount games") {
        rescan()
        toast("Rescanning your games…")
    })
}

private fun SortNamesFor(key: String) = LibraryViewModel.SortNames[key] ?: key

val FilterNames = linkedMapOf(
    "all" to "All games", "favorites" to "Favorites only", "unplayed" to "Never played",
    "played" to "Played", "completed" to "Completed", "notcompleted" to "Not completed",
)

// ---------------- Quick settings (SELECT) ----------------

private fun LibraryViewModel.quickRows(): List<SettingRow> = buildList {
    tick // re-read device state when this changes
    val (batt, charging) = SystemControls.battery(ctx)
    add(SettingRow("Battery", "$batt%" + if (charging) " · charging" else ""))
    add(SettingRow("Storage", SystemControls.freeSpace(SystemControls.storagePathFor(prefs.roots))))
    add(SettingRow("Wi-Fi", if (SystemControls.wifiConnected(ctx)) "Connected" else "Not connected") {
        SystemControls.open(ctx, Settings.Panel.ACTION_WIFI)
    })
    add(SettingRow("Bluetooth", "Open") { SystemControls.open(ctx, Settings.ACTION_BLUETOOTH_SETTINGS) })
    add(SettingRow("Do Not Disturb", if (SystemControls.hasDndAccess(ctx)) onOff(SystemControls.dndOn(ctx)) else "Needs access — press A") {
        if (!SystemControls.setDnd(ctx, !SystemControls.dndOn(ctx))) {
            SystemControls.open(ctx, Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
        }
        tick++
    })
    val bright = SystemControls.brightness(ctx)
    add(SettingRow("Brightness", if (SystemControls.canWriteSettings(ctx)) bar(bright, 255) else "Needs access — press A") { d ->
        if (!SystemControls.canWriteSettings(ctx)) {
            SystemControls.open(ctx, Settings.ACTION_MANAGE_WRITE_SETTINGS, withPackage = true)
        } else {
            SystemControls.setBrightness(ctx, bright + dir(d) * 26)
        }
        tick++
    })
    val (vol, max) = SystemControls.volume(ctx)
    add(SettingRow("Volume", bar(vol, max)) { d ->
        SystemControls.setVolume(ctx, vol + dir(d))
        tick++
    })
    if (prefs.music) {
        add(SettingRow("Music", nowPlaying ?: "No tracks found") { music.next() })
    }
    add(SettingRow("Android settings", "Open") { SystemControls.open(ctx, Settings.ACTION_SETTINGS) })
    add(SettingRow("#1skids frontend settings", "Open") {
        closeOverlay()
        openSettings()
    })
    add(SettingRow("Notifications", header = true))
    if (!SystemControls.hasNotificationAccess(ctx)) {
        add(SettingRow("Device notifications", "Tap to grant notification access") {
            SystemControls.open(ctx, Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
        })
    } else {
        if (notifications.isEmpty()) add(SettingRow("No notifications"))
        notifications.forEach { n ->
            add(SettingRow("${n.app}: ${n.title}", n.text))
        }
        if (notifications.isNotEmpty()) {
            add(SettingRow("Clear all notifications") { NotificationService.clearAll() })
        }
    }
}

// ---------------- Game menu (Y) ----------------

private fun LibraryViewModel.gameRows(): List<SettingRow> {
    val game = selectedGame ?: return emptyList()
    val m = game.meta
    val stat = stats[game.path]
    val custom = gamePlayers[game.path]
    val player = if (game.isFile) playerFor(game) else null
    return buildList {
        add(SettingRow("Play", when {
            game.isApp -> "Open app"
            game.isSteam -> "Stream with Steam Link"
            else -> player?.name ?: "No emulator installed"
        }) {
            closeOverlay()
            launch(game)
        })
        add(SettingRow(if (game.path in favorites) "Remove from favorites" else "Add to favorites", "X") { toggleFavorite(game) })
        collections.forEach { c ->
            val inIt = game.path in c.paths
            add(SettingRow("In \"${c.name}\"", if (inIt) "Yes" else "No") { toggleInCollection(c.id, game) })
        }
        add(SettingRow("New collection with this game") { newCollection(game) })
        if (game.isFile) {
            add(SettingRow("Emulator for this game", custom ?: "Same as the system") { d -> cycleGamePlayer(game, d) })
        }
        add(SettingRow("Completed", if (game.path in completed) "Yes" else "No") {
            completed = if (game.path in completed) completed - game.path else completed + game.path
            store.setCompleted(completed)
        })
        add(SettingRow("Marked as not working", if (game.path in broken) "Yes" else "No") {
            broken = if (game.path in broken) broken - game.path else broken + game.path
            store.setBroken(broken)
        })
        add(SettingRow("Rename", game.title) {
            openKeyboard("New name for this game", game.title, secret = false, purpose = "rename") { name ->
                val t = name.trim()
                titleOverrides = if (t.isEmpty()) titleOverrides - game.path else titleOverrides + (game.path to t)
                store.setTitleOverrides(titleOverrides)
                library = applyTitles(library.mapValues { (_, gs) ->
                    gs.map { g -> if (g.path == game.path && t.isEmpty()) g.copy(title = Scanner.cleanTitle(g.fileName)) else g }
                })
            }
        })
        add(SettingRow(if (game.path in hiddenGames) "Unhide this game" else "Hide this game") {
            toggleHidden(game)
            closeOverlay()
        })
        if (prefs.sgdbKey.isNotBlank()) {
            add(SettingRow("Find art on SteamGridDB", if (sgdbArt[game.path]?.isNotEmpty() == true) "Found" else "") {
                sgdbArt = sgdbArt - game.path
                viewModelScope.launch {
                    toast(if (fetchSgdb(game, prefs.sgdbKey)) "Art found" else "No art found on SteamGridDB")
                }
            })
        }
        add(SettingRow("Details", header = true))
        add(SettingRow("System", platformName(game)))
        if (m.developer.isNotEmpty() && !game.isApp) add(SettingRow("Developer", m.developer))
        if (m.publisher.isNotEmpty()) add(SettingRow("Publisher", m.publisher))
        if (m.year.isNotEmpty()) add(SettingRow("Released", m.year))
        if (m.genre.isNotEmpty()) add(SettingRow("Genre", m.genre))
        if (m.players.isNotEmpty()) add(SettingRow("Players", m.players))
        if (m.rating > 0f) add(SettingRow("Rating", "★".repeat((m.rating * 5).toInt().coerceIn(0, 5)) + " ${(m.rating * 100).toInt()}%"))
        if (game.isSteam || game.isFile) {
            add(SettingRow("Achievements", raProgress(game)?.let { "${it.achieved} of ${it.possible}" } ?: "View") { openAchievements() })
        }
        add(SettingRow("Play time", stat?.let { LibraryViewModel.formatDuration(it.seconds) } ?: "Not played yet"))
        if (stat != null && stat.lastPlayed > 0) {
            add(SettingRow("Last played", LibraryViewModel.formatAgo(stat.lastPlayed)))
            add(SettingRow("Times played", stat.plays.toString()))
        }
        add(SettingRow("File", game.path))
        if (m.desc.isNotEmpty()) add(SettingRow("About", m.desc.take(600)))
    }
}

private fun LibraryViewModel.cycleGamePlayer(game: Game, d: Int) {
    val platform = platformById[game.platformId] ?: return
    val file = File(game.path)
    val options: List<String?> = listOf<String?>(null) +
        platform.players.filter { it.accepts(file) && Launcher.isAvailable(ctx, it) }.map { it.name }
    val choice = cycle(options, gamePlayers[game.path], d)
    gamePlayers = if (choice == null) gamePlayers - game.path else gamePlayers + (game.path to choice)
    store.setGamePlayers(gamePlayers)
}

// ---------------- Collections ----------------

private fun LibraryViewModel.newCollection(game: Game?) {
    openKeyboard("Name the new collection", "", secret = false, purpose = "collection") { name ->
        if (name.isBlank()) return@openKeyboard
        val c = GameCollection(id = System.currentTimeMillis().toString(), name = name.trim(), paths = listOfNotNull(game?.path))
        collections = collections + c
        store.setCollections(collections)
        toast("Collection \"${c.name}\" created")
    }
}

private fun LibraryViewModel.toggleInCollection(id: String, game: Game) {
    collections = collections.map { c ->
        if (c.id != id) c
        else if (game.path in c.paths) c.copy(paths = c.paths - game.path)
        else c.copy(paths = c.paths + game.path)
    }
    store.setCollections(collections)
    fixSelection()
}

// ---------------- Presets ----------------

private val builtInPresets: List<Pair<String, (Prefs) -> Prefs>> = listOf(
    "Home row (Cocoon style)" to { p ->
        p.copy(layout = "row", nav = "tabs", wallpaper = "game", surface = "glass", iconStyle = "rounded",
            heroCard = true, cursor = "glow", labels = "off", wallpaperBlur = 2, wallpaperDim = 2)
    },
    "Classic grid" to { p ->
        p.copy(layout = "grid", nav = "rail", wallpaper = "solid", surface = "solid", iconStyle = "box",
            cursor = "outline", labels = "off", gridSize = 1)
    },
    "Carousel" to { p ->
        p.copy(layout = "carousel", nav = "tabs", wallpaper = "game", surface = "glass", iconStyle = "box",
            cursor = "scale", wallpaperBlur = 3)
    },
    "Cover flow" to { p ->
        p.copy(layout = "coverflow", nav = "tabs", wallpaper = "gradient", surface = "glass", iconStyle = "box", cursor = "scale")
    },
    "List with details" to { p ->
        p.copy(layout = "list", nav = "rail", wallpaper = "game", surface = "glass", heroCard = true, cursor = "outline")
    },
    "Minimal" to { p ->
        p.copy(layout = "grid", nav = "hidden", wallpaper = "solid", surface = "solid", showHints = false,
            labels = "all", cursor = "underline", iconStyle = "box")
    },
)

private fun LibraryViewModel.presetRows(): List<SettingRow> = buildList {
    add(SettingRow("Built in", header = true))
    builtInPresets.forEach { (name, apply) ->
        add(SettingRow(name, "Apply") {
            updatePrefs(apply)
            toast("Applied \"$name\"")
        })
    }
    add(SettingRow("Yours", header = true))
    presets.forEachIndexed { i, preset ->
        add(SettingRow(preset.name, "A apply · ← delete") { d ->
            if (d < 0) {
                confirm("delpreset$i", "delete \"${preset.name}\"") {
                    presets = presets.filterIndexed { j, _ -> j != i }
                    store.setPresets(presets)
                }
            } else {
                updatePrefs { it.withLookOf(preset.prefs) }
                toast("Applied \"${preset.name}\"")
            }
        })
    }
    add(SettingRow("Save the current look as a preset") {
        openKeyboard("Name this preset", "My preset ${presets.size + 1}", secret = false, purpose = "preset") { name ->
            if (name.isBlank()) return@openKeyboard
            presets = presets + Preset(name.trim(), prefs)
            store.setPresets(presets)
            toast("Preset saved")
        }
    })
}

// ---------------- RetroAchievements profile ----------------

private fun LibraryViewModel.profileRows(): List<SettingRow> = buildList {
    val p = raProfile
    add(SettingRow("Status", raStatus))
    add(SettingRow("Refresh") { loadRa() })
    if (p == null) {
        add(SettingRow("Set up", "Settings → Integrations") {
            closeOverlay()
            openSettings()
            settingsTab = 3
            settingsIndex = firstSelectable(settingsRows)
        })
        return@buildList
    }
    if (p.richPresence.isNotBlank()) add(SettingRow("Now", p.richPresence))
    add(SettingRow("Recently played", header = true))
    raGames.take(15).forEach { g ->
        add(SettingRow(g.title, "${g.achieved}/${g.possible} · ${g.console}"))
    }
    add(SettingRow("Achievements this month", header = true))
    if (raAchievements.isEmpty()) add(SettingRow("None yet"))
    raAchievements.take(30).forEach { a ->
        add(SettingRow("🏆 ${a.title}", "${a.game} · ${a.points} pts"))
    }
}

// ======================= on-screen keyboard =======================

val KeyRows: List<List<String>> = listOf(
    "1234567890".map { it.toString() },
    "qwertyuiop".map { it.toString() },
    "asdfghjkl'".map { it.toString() },
    "zxcvbnm-._".map { it.toString() },
    listOf("Shift", "Space", "Delete", "Paste", "Done"),
)

fun LibraryViewModel.openKeyboard(title: String, text: String, secret: Boolean, purpose: String, onDone: (String) -> Unit) {
    keyboard = KeyboardState(title, text, secret, purpose, onDone)
    kbRow = 1
    kbCol = 0
    kbShift = false
}

fun LibraryViewModel.openSearch() {
    openKeyboard("Search games", searchQuery ?: "", secret = false, purpose = "search") { q ->
        if (q.isBlank()) {
            searchQuery = null
            fixSelection()
            return@openKeyboard
        }
        searchQuery = q.trim()
        currentEntryId = "search"
        gridIndex = 0
        zone = Zone.Grid
    }
}

/** Live results shown above the keyboard while searching. */
val LibraryViewModel.liveResults: List<Game>
    get() = keyboard?.takeIf { it.purpose == "search" }?.let { search(it.text).take(12) } ?: emptyList()

fun LibraryViewModel.pressKey(row: Int, col: Int) {
    val kb = keyboard ?: return
    kbRow = row
    kbCol = col
    when (val key = KeyRows[row][col]) {
        "Shift" -> kbShift = !kbShift
        "Space" -> keyboard = kb.copy(text = kb.text + " ")
        "Delete" -> keyboard = kb.copy(text = kb.text.dropLast(1))
        "Paste" -> {
            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clip = cm.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString().orEmpty()
            keyboard = kb.copy(text = kb.text + clip.trim())
        }
        "Done" -> finishKeyboard()
        else -> {
            keyboard = kb.copy(text = kb.text + if (kbShift) key.uppercase() else key)
            if (kbShift) kbShift = false
        }
    }
}

fun LibraryViewModel.finishKeyboard() {
    val kb = keyboard ?: return
    keyboard = null
    kb.onDone(kb.text)
}

internal fun LibraryViewModel.keyboardAction(a: Action): Boolean {
    val kb = keyboard ?: return true
    when (a) {
        Action.Up, Action.Down -> {
            val newRow = (kbRow + if (a == Action.Up) -1 else 1).coerceIn(0, KeyRows.lastIndex)
            // Keep roughly the same horizontal position between rows of different lengths.
            val frac = (kbCol + 0.5f) / KeyRows[kbRow].size
            kbCol = (frac * KeyRows[newRow].size).toInt().coerceIn(0, KeyRows[newRow].lastIndex)
            kbRow = newRow
        }
        Action.Left -> kbCol = (kbCol - 1).mod(KeyRows[kbRow].size)
        Action.Right -> kbCol = (kbCol + 1).mod(KeyRows[kbRow].size)
        Action.Confirm -> pressKey(kbRow, kbCol)
        Action.Back -> if (kb.text.isEmpty()) keyboard = null else keyboard = kb.copy(text = kb.text.dropLast(1))
        Action.Favorite -> keyboard = kb.copy(text = kb.text + " ")
        Action.Options -> kbShift = !kbShift
        Action.Menu -> finishKeyboard()
        Action.Quick -> keyboard = null
        else -> {}
    }
    return true
}

// ======================= Settings =======================

val SettingsTabs = listOf("Look & Feel", "Grid & Layout", "Library & Data", "Integrations", "System & Advanced", "About")

fun LibraryViewModel.openSettings() {
    if (prefs.kiosk && prefs.kioskPin.isNotEmpty()) {
        openKeyboard("Settings are locked. Enter the PIN", "", secret = true, purpose = "pin") { pin ->
            if (pin == prefs.kioskPin) showSettings() else {
                Sounds.play(Sfx.Error)
                toast("Wrong PIN")
            }
        }
        return
    }
    showSettings()
}

private fun LibraryViewModel.showSettings() {
    rootCandidates = Scanner.candidates().map { it.absolutePath }
    wallpapers = Scanner.wallpapers(rootFiles)
    hasStorage = android.os.Environment.isExternalStorageManager()
    settingsIndex = firstSelectable(settingsRows)
    screen = Screen.Settings
}

fun LibraryViewModel.closeSettings() {
    screen = Screen.Main
    confirmKey = null
    fixSelection()
}

fun LibraryViewModel.selectTab(tab: Int) {
    settingsTab = tab.mod(SettingsTabs.size)
    settingsIndex = firstSelectable(settingsRows)
    confirmKey = null
}

fun LibraryViewModel.tapSetting(index: Int) {
    settingsIndex = index
    rowAction(settingsRows, index, Action.Confirm)
}

internal fun LibraryViewModel.settingsAction(a: Action): Boolean {
    val rows = settingsRows
    when (a) {
        Action.Up -> settingsIndex = step(rows, settingsIndex, -1)
        Action.Down -> settingsIndex = step(rows, settingsIndex, 1)
        Action.PageUp -> repeat(6) { settingsIndex = step(rows, settingsIndex, -1) }
        Action.PageDown -> repeat(6) { settingsIndex = step(rows, settingsIndex, 1) }
        Action.PrevTab -> selectTab(settingsTab - 1)
        Action.NextTab -> selectTab(settingsTab + 1)
        Action.Confirm, Action.Left, Action.Right -> rowAction(rows, settingsIndex, a)
        Action.Back, Action.Menu -> closeSettings()
        else -> {}
    }
    return true
}

val LibraryViewModel.settingsRows: List<SettingRow>
    get() = when (settingsTab) {
        0 -> lookRows()
        1 -> layoutRows()
        2 -> libraryRows()
        3 -> integrationRows()
        4 -> systemRows()
        else -> aboutRows()
    }

private fun LibraryViewModel.toggle(label: String, value: Boolean, set: (Prefs, Boolean) -> Prefs) =
    SettingRow(label, onOff(value)) { updatePrefs { set(it, !value) } }

private fun <T> LibraryViewModel.choice(label: String, names: Map<T, String>, current: T, set: (Prefs, T) -> Prefs) =
    SettingRow(label, names[current] ?: current.toString()) { d ->
        updatePrefs { set(it, cycle(names.keys.toList(), current, d)) }
    }

private fun LibraryViewModel.level(label: String, value: Int, min: Int, max: Int, set: (Prefs, Int) -> Prefs) =
    SettingRow(label, bar(value - min, max - min)) { d ->
        updatePrefs { set(it, (value + (if (d == 0) 1 else d)).let { v -> if (v > max) min else v.coerceAtLeast(min) }) }
    }

// ---------------- Look & Feel ----------------

private fun LibraryViewModel.lookRows(): List<SettingRow> = buildList {
    val p = prefs
    add(SettingRow("Theme", header = true))
    add(choice("Theme", LibraryViewModel.ThemeNames, p.theme) { x, v -> x.copy(theme = v) })
    add(choice("Accent color", LibraryViewModel.Accents.indices.associateWith { LibraryViewModel.Accents[it].first }, p.accent.coerceIn(0, LibraryViewModel.Accents.lastIndex)) { x, v -> x.copy(accent = v) })
    add(toggle("Accent color from game art", p.accentFromArt) { x, v -> x.copy(accentFromArt = v) })
    add(choice("Panels", mapOf("glass" to "Glass (see-through)", "solid" to "Solid"), p.surface) { x, v -> x.copy(surface = v) })
    add(choice("Screen size", mapOf(0 to "Compact (fits more)", 1 to "Normal", 2 to "Big"), p.uiScale) { x, v -> x.copy(uiScale = v) })
    add(choice("Text size", mapOf(0 to "Small", 1 to "Normal", 2 to "Large"), p.fontScale) { x, v -> x.copy(fontScale = v) })

    add(SettingRow("Cursor and icons", header = true))
    add(choice("Cursor style", mapOf("outline" to "Outline", "glow" to "Glow", "underline" to "Underline", "scale" to "Grow only"), p.cursor) { x, v -> x.copy(cursor = v) })
    add(level("Cursor thickness", p.highlight, 1, 5) { x, v -> x.copy(highlight = v) })
    add(choice("Icon style", mapOf("box" to "Box art", "rounded" to "Rounded icon", "circle" to "Circle"), p.iconStyle) { x, v -> x.copy(iconStyle = v) })
    add(choice("Corners", mapOf(0 to "Square", 1 to "Rounded", 2 to "Round"), p.corners) { x, v -> x.copy(corners = v) })
    add(choice("Box art", mapOf(false to "Fit inside the tile", true to "Fill the tile"), p.artFill) { x, v -> x.copy(artFill = v) })

    add(SettingRow("Wallpaper and hero", header = true))
    add(choice("Wallpaper", mapOf("game" to "Selected game's art", "custom" to "Your image", "gradient" to "Accent gradient", "solid" to "Plain"), p.wallpaper) { x, v -> x.copy(wallpaper = v) })
    if (p.wallpaper == "custom") {
        val options = wallpapers
        add(SettingRow("Wallpaper image", p.wallpaperFile?.let { File(it).name } ?: if (options.isEmpty()) "Put images in ROMs/wallpapers" else "Choose") { d ->
            if (options.isEmpty()) toast("Put images in a \"wallpapers\" folder inside your ROM folder, or in Pictures/1skids frontend")
            else updatePrefs { it.copy(wallpaperFile = cycle(options, it.wallpaperFile ?: options.first(), d)) }
        })
    }
    add(level("Blur", p.wallpaperBlur, 0, 4) { x, v -> x.copy(wallpaperBlur = v) })
    add(level("Darken", p.wallpaperDim, 0, 4) { x, v -> x.copy(wallpaperDim = v) })
    add(toggle("Info card (description, details)", p.heroCard) { x, v -> x.copy(heroCard = v) })
    add(choice("Hero picture", mapOf("screenshot" to "Screenshot", "fanart" to "Fan art", "title" to "Title screen", "cover" to "Cover"), p.heroArt) { x, v -> x.copy(heroArt = v) })
    add(toggle("Video previews", p.videos) { x, v -> x.copy(videos = v) })
    add(toggle("Video sound", p.videoSound) { x, v -> x.copy(videoSound = v) })

    add(SettingRow("Motion", header = true))
    add(choice("Animations", mapOf("off" to "Off", "subtle" to "Subtle", "bouncy" to "Bouncy"), p.animations) { x, v -> x.copy(animations = v) })
    add(choice("Animation speed", mapOf(0 to "Fast", 1 to "Normal", 2 to "Relaxed"), p.animSpeed) { x, v -> x.copy(animSpeed = v) })
    add(choice("Switching systems", mapOf("slide" to "Slide", "fade" to "Fade", "zoom" to "Zoom", "none" to "Instant"), p.transition) { x, v -> x.copy(transition = v) })
    add(toggle("Breathing cursor", p.idleAnimation) { x, v -> x.copy(idleAnimation = v) })

    add(SettingRow("Sound and music", header = true))
    add(choice("Sound effects", mapOf("soft" to "Soft", "retro" to "Retro (8-bit)", "system" to "Android", "custom" to "Your files (ROMs/sounds)", "off" to "Off"), p.soundPack) { x, v -> x.copy(soundPack = v) })
    add(level("Sound effect volume", p.soundVolume, 0, 10) { x, v -> x.copy(soundVolume = v) })
    add(toggle("Background music", p.music) { x, v -> x.copy(music = v) })
    add(level("Music volume", p.musicVolume, 0, 10) { x, v -> x.copy(musicVolume = v) })
    add(toggle("Shuffle music", p.musicShuffle) { x, v -> x.copy(musicShuffle = v) })
    add(toggle("Music per system (ROMs/music/<system>)", p.perSystemMusic) { x, v -> x.copy(perSystemMusic = v) })
    add(SettingRow("Music folders", "ROMs/music or Music/1skids frontend"))
    if (p.music) add(SettingRow("Now playing", nowPlaying ?: "No tracks found") { music.next() })
}

// ---------------- Grid & Layout ----------------

private fun LibraryViewModel.layoutRows(): List<SettingRow> = buildList {
    val p = prefs
    add(SettingRow("Home", header = true))
    add(choice("Layout", LibraryViewModel.LayoutNames, p.layout) { x, v -> x.copy(layout = v) })
    add(choice("System navigation", mapOf("tabs" to "Tabs along the top", "rail" to "Side list", "hidden" to "Hidden (L1/R1 only)"), p.nav) { x, v -> x.copy(nav = v) })
    add(SettingRow("Presets", "Open") { openOverlay(Overlay.Presets) })

    add(SettingRow("Grid", header = true))
    add(choice("Size", mapOf(0 to "Small", 1 to "Medium", 2 to "Large"), p.gridSize) { x, v -> x.copy(gridSize = v) })
    add(choice("Columns", (listOf(0) + (3..10)).associateWith { if (it == 0) "Automatic" else "$it" }, p.columns) { x, v -> x.copy(columns = v) })
    add(choice("Tile shape", mapOf("portrait" to "Portrait (box art)", "square" to "Square", "landscape" to "Landscape"), p.tileShape) { x, v -> x.copy(tileShape = v) })
    add(choice("Game names", mapOf("off" to "Off", "selected" to "Selected game only", "all" to "All games"), p.labels) { x, v -> x.copy(labels = v) })
    add(toggle("Page mode (whole pages with L2/R2)", p.pageMode) { x, v -> x.copy(pageMode = v) })

    add(SettingRow("Status bar", header = true))
    add(toggle("Clock", p.showClock) { x, v -> x.copy(showClock = v) })
    add(toggle("24-hour clock", p.clock24) { x, v -> x.copy(clock24 = v) })
    add(toggle("Battery", p.showBattery) { x, v -> x.copy(showBattery = v) })
    add(toggle("Wi-Fi", p.showWifi) { x, v -> x.copy(showWifi = v) })
    add(toggle("Button hints", p.showHints) { x, v -> x.copy(showHints = v) })
}

// ---------------- Library & Data ----------------

private fun LibraryViewModel.libraryRows(): List<SettingRow> = buildList {
    val p = prefs
    add(SettingRow("ROM folders", header = true))
    p.roots.forEachIndexed { i, root ->
        add(SettingRow(root, "A to remove") {
            confirm("root$i", "remove this folder") { updatePrefs { it.copy(roots = it.roots - root) } }
        })
    }
    val addable = rootCandidates.filter { it !in p.roots }
    add(SettingRow("Add a ROM folder", if (addable.isEmpty()) "None found" else "‹ ${addable[addFolderIndex.mod(addable.size)]} ›") { d ->
        if (addable.isEmpty()) {
            toast("No other ROM folders found. Make a folder called ROMs on a drive.")
        } else if (d == 0) {
            val path = addable[addFolderIndex.mod(addable.size)]
            updatePrefs { it.copy(roots = it.roots + path) }
            toast("Added $path")
        } else {
            addFolderIndex += d
        }
    })
    add(SettingRow("Rescan library", if (scanning) "Scanning…" else "$gameCount games") {
        rescan()
        toast("Rescanning your games…")
    })
    add(toggle("Rescan when the app starts", p.scanOnStart) { x, v -> x.copy(scanOnStart = v) })

    add(SettingRow("Lists", header = true))
    add(choice("Sort games by", LibraryViewModel.SortNames, p.sort) { x, v -> x.copy(sort = v) })
    add(toggle("Recent", p.showRecent) { x, v -> x.copy(showRecent = v) })
    add(toggle("Favorites", p.showFavorites) { x, v -> x.copy(showFavorites = v) })
    add(toggle("Collections", p.showCollections) { x, v -> x.copy(showCollections = v) })
    add(toggle("All games", p.showAllGames) { x, v -> x.copy(showAllGames = v) })
    add(toggle("Never played", p.showUnplayed) { x, v -> x.copy(showUnplayed = v) })
    add(toggle("Top rated", p.showTopRated) { x, v -> x.copy(showTopRated = v) })
    add(toggle("Android games", p.showAndroidGames) { x, v -> x.copy(showAndroidGames = v) })
    add(toggle("Apps", p.showApps) { x, v -> x.copy(showApps = v) })
    add(toggle("Show hidden games and systems", p.showHidden) { x, v -> x.copy(showHidden = v) })

    add(SettingRow("Artwork and game info", header = true))
    add(toggle("Download box art", p.onlineArt) { x, v -> x.copy(onlineArt = v) })
    add(choice("Downloaded art type", mapOf("boxart" to "Box art", "title" to "Title screen", "snap" to "Screenshot"), p.artType) { x, v -> x.copy(artType = v) })
    add(toggle("Read ES-DE gamelists and media", p.useGamelists) { x, v -> x.copy(useGamelists = v) })
    add(SettingRow("Import ES-DE favorites", "${gamelistFavorites.size} found") {
        favorites = favorites + gamelistFavorites
        store.setFavorites(favorites)
        toast("Imported ${gamelistFavorites.size} favorites")
    })
    add(SettingRow("Clear downloaded art", "Frees space") {
        confirm("clearart", "clear all downloaded art") {
            File(ctx.cacheDir, "boxart").deleteRecursively()
            sgdbArt = emptyMap()
            store.setSgdbArt(sgdbArt)
            toast("Downloaded art cleared")
        }
    })

    val withGames = platforms.filter { library.containsKey(it.id) }
    if (withGames.isNotEmpty()) {
        add(SettingRow("Emulators", header = true))
        withGames.forEach { pl ->
            val chosen = platformChoices[pl.id]
            val auto = Launcher.pick(ctx, pl, null, null, null)
            val value = when {
                chosen != null -> chosen + if (pl.players.firstOrNull { it.name == chosen }?.let { Launcher.isAvailable(ctx, it) } == true) "" else " (not installed)"
                auto != null -> "Auto: ${auto.name}"
                else -> "None installed"
            }
            add(SettingRow(pl.name, value) { d -> cyclePlatformPlayer(pl, d) })
        }
        add(SettingRow("Systems shown", header = true))
        withGames.forEach { pl ->
            add(SettingRow(pl.name, if (pl.id in hiddenPlatforms) "Hidden" else "Shown") {
                hiddenPlatforms = if (pl.id in hiddenPlatforms) hiddenPlatforms - pl.id else hiddenPlatforms + pl.id
                store.setHiddenPlatforms(hiddenPlatforms)
                fixSelection()
            })
        }
    }
}

private fun LibraryViewModel.cyclePlatformPlayer(p: Platform, d: Int) {
    val options: List<String?> = listOf<String?>(null) + p.players.filter { Launcher.isAvailable(ctx, it) }.map { it.name }
    val choice = cycle(options, platformChoices[p.id], d)
    store.setPlayer(p.id, choice)
    platformChoices = if (choice == null) platformChoices - p.id else platformChoices + (p.id to choice)
}

// ---------------- Integrations ----------------

private fun LibraryViewModel.integrationRows(): List<SettingRow> = buildList {
    val p = prefs
    add(SettingRow("RetroAchievements", header = true))
    add(SettingRow("Username", p.raUser.ifBlank { "Not set" }) {
        openKeyboard("RetroAchievements username", p.raUser, secret = false, purpose = "ra") { v ->
            updatePrefs { it.copy(raUser = v.trim()) }
        }
    })
    add(SettingRow("Web API key", if (p.raKey.isBlank()) "Not set" else "••••" + p.raKey.takeLast(4)) {
        openKeyboard("RetroAchievements web API key (Paste works)", p.raKey, secret = true, purpose = "ra") { v ->
            updatePrefs { it.copy(raKey = v.trim()) }
            loadRa()
        }
    })
    add(SettingRow("Status", raStatus) { loadRa() })
    add(SettingRow("Your key is on retroachievements.org → Settings → Keys"))
    add(toggle("Identify games by ROM fingerprint", p.raIdentify) { x, v -> x.copy(raIdentify = v) })
    add(SettingRow("Identify every game now", "${raIds.count { it.value > 0 }} with achievements · ${raIds.size} checked") { identifyAll() })
    add(SettingRow("Fingerprints cover cartridge systems and arcade; disc systems are matched by name"))

    add(SettingRow("Steam", header = true))
    add(SettingRow("Web API key", if (p.steamKey.isBlank()) "Not set" else "••••" + p.steamKey.takeLast(4)) {
        openKeyboard("Steam Web API key (Paste works)", p.steamKey, secret = true, purpose = "steam") { v ->
            updatePrefs { it.copy(steamKey = v.trim()) }
            loadSteam()
        }
    })
    add(SettingRow("Your Steam profile", p.steamUser.ifBlank { "Not set" }) {
        openKeyboard("SteamID64, profile name or profile link", p.steamUser, secret = false, purpose = "steam") { v ->
            updatePrefs { it.copy(steamUser = v.trim(), steamId = "") }
            loadSteam()
        }
    })
    add(SettingRow("Status", steamStatus) { loadSteam() })
    add(toggle("Show my Steam library", p.showSteam) { x, v -> x.copy(showSteam = v) })
    add(SettingRow("Get a key at steamcommunity.com/dev/apikey. Your profile and game details must be public for friends and achievements to show."))
    add(SettingRow("Steam games open in the Steam Link app, which streams them from your PC"))

    add(SettingRow("Discord", header = true))
    add(SettingRow("Channel webhook", if (p.discordWebhook.isBlank()) "Not set" else "Set") {
        openKeyboard("Discord webhook link (Paste works)", p.discordWebhook, secret = true, purpose = "discord") { v ->
            val url = v.trim()
            if (url.isNotEmpty() && !DiscordWebhook.valid(url)) toast("That isn't a Discord webhook link")
            else updatePrefs { it.copy(discordWebhook = url, discordShare = url.isNotEmpty() || it.discordShare) }
        }
    })
    add(toggle("Post \"now playing\" when a game starts", p.discordShare) { x, v -> x.copy(discordShare = v) })
    add(SettingRow("Make one in Discord: channel settings → Integrations → Webhooks → New webhook → Copy webhook URL"))

    add(SettingRow("SteamGridDB", header = true))
    add(SettingRow("API key", if (p.sgdbKey.isBlank()) "Not set" else "••••" + p.sgdbKey.takeLast(4)) {
        openKeyboard("SteamGridDB API key (Paste works)", p.sgdbKey, secret = true, purpose = "sgdb") { v ->
            updatePrefs { it.copy(sgdbKey = v.trim()) }
        }
    })
    add(SettingRow("Find art for every game without art", "${sgdbArt.count { it.value.isNotEmpty() }} found so far") { fetchAllSgdb() })
    add(SettingRow("Get a key at steamgriddb.com → Preferences → API"))

    add(SettingRow("Android", header = true))
    add(SettingRow("Notification access", if (SystemControls.hasNotificationAccess(ctx)) "Allowed" else "Not allowed — press A") {
        SystemControls.open(ctx, Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
    })
    add(SettingRow("Used for notifications in the quick settings panel (SELECT)"))

    add(SettingRow("Not available yet", header = true))
    add(SettingRow("ScreenScraper", "Needs a developer account from ScreenScraper"))
    add(SettingRow("Discord Rich Presence", "Needs Discord's Social SDK, downloaded from your Discord developer account"))
}

// ---------------- System & Advanced ----------------

private fun LibraryViewModel.systemRows(): List<SettingRow> = buildList {
    val p = prefs
    add(SettingRow("Controls", header = true))
    add(toggle("Swap A and B", p.swapAB) { x, v -> x.copy(swapAB = v) })
    add(toggle("Vibrate when moving", p.haptics) { x, v -> x.copy(haptics = v) })
    add(toggle("L2/R2 jump by letter (when sorted by name)", p.letterJump) { x, v -> x.copy(letterJump = v) })
    add(SettingRow("Buttons", "A play · X favorite · Y options · L1/R1 system · L3 search · R3 zoom · SELECT quick · START menu"))

    add(SettingRow("Game sessions", header = true))
    add(choice("Play time tracking", mapOf("simple" to "Simple (time away)", "accurate" to "Accurate (time on screen)"), p.tracking) { x, v -> x.copy(tracking = v) })
    if (p.tracking == "accurate") {
        add(SettingRow("Usage access", if (SystemControls.hasUsageAccess(ctx)) "Allowed" else "Not allowed — press A") {
            SystemControls.open(ctx, Settings.ACTION_USAGE_ACCESS_SETTINGS)
        })
    }
    add(choice("Start on", mapOf("last" to "Last system you used", "recent" to "Recent", "first" to "First list"), p.startOn) { x, v -> x.copy(startOn = v) })

    add(toggle("\"Starting game\" screen", p.launchScreen) { x, v -> x.copy(launchScreen = v) })

    add(SettingRow("Screensaver", header = true))
    add(choice("Screensaver", mapOf("off" to "Off", "dim" to "Dim the screen", "black" to "Black screen", "slideshow" to "Game art slideshow"), p.screensaver) { x, v -> x.copy(screensaver = v) })
    add(choice("Start after", listOf(1, 2, 3, 5, 10, 15, 30).associateWith { "$it min" }, p.screensaverMinutes) { x, v -> x.copy(screensaverMinutes = v) })

    add(SettingRow("Retroid Pocket", header = true))
    add(SettingRow("System service", if (pserver) "Available" else "Not found on this device"))
    add(choice("Thumbstick lights", LedNames, p.ledMode) { x, v -> x.copy(ledMode = v) })
    if (p.ledMode == "custom") {
        val names = LedColors.associate { it.second to it.first }
        add(choice("Left stick color", names, LedColors.firstOrNull { it.second == p.ledColor }?.second ?: LedColors.first().second) { x, v -> x.copy(ledColor = v) })
        val rightNames = linkedMapOf(0 to "Same as left") + names
        add(choice("Right stick color", rightNames, if (p.ledColorRight == 0) 0 else LedColors.firstOrNull { it.second == p.ledColorRight }?.second ?: 0) { x, v -> x.copy(ledColorRight = v) })
    }
    if (p.ledMode != "system" && p.ledMode != "off") {
        add(level("Light brightness", p.ledBrightness / 10, 1, 10) { x, v -> x.copy(ledBrightness = v * 10) })
    }
    add(toggle("Flash the lights when a game starts", p.ledFlashOnLaunch) { x, v -> x.copy(ledFlashOnLaunch = v) })
    add(SettingRow("Test the lights", "Red, green, blue, white") { testLeds() })
    add(SettingRow("Light status", ledInfo.ifEmpty { "Press A to read" }) {
        viewModelScope.launch {
            ledInfo = withContext(Dispatchers.IO) { StickLights.diagnostics(ctx) }
            log("Stick lights: $ledInfo")
        }
    })
    if (pserver) {
        add(SettingRow("Switch on all permissions", "Uses the system service") { grantAllAutomatically() })
    }

    add(SettingRow("Kiosk mode", header = true))
    add(SettingRow("Lock settings with a PIN", if (p.kiosk) "On" else "Off") {
        if (p.kiosk) {
            updatePrefs { it.copy(kiosk = false) }
        } else {
            openKeyboard("Choose a PIN for settings", "", secret = true, purpose = "pin") { pin ->
                if (pin.isBlank()) return@openKeyboard
                updatePrefs { it.copy(kiosk = true, kioskPin = pin) }
                toast("Settings locked. You'll need the PIN to open them.")
            }
        }
    })

    add(SettingRow("Performance", header = true))
    add(toggle("Low power mode (no blur, video or animations)", p.lowPower) { x, v -> x.copy(lowPower = v) })

    add(SettingRow("Permissions", header = true))
    add(SettingRow("Storage access", if (hasStorage) "Allowed" else "Not allowed — press A") { requestStorage() })
    add(SettingRow("Modify system settings (brightness)", if (SystemControls.canWriteSettings(ctx)) "Allowed" else "Not allowed — press A") {
        SystemControls.open(ctx, Settings.ACTION_MANAGE_WRITE_SETTINGS, withPackage = true)
    })
    add(SettingRow("Do Not Disturb access", if (SystemControls.hasDndAccess(ctx)) "Allowed" else "Not allowed — press A") {
        SystemControls.open(ctx, Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
    })
    add(SettingRow("Notification access", if (SystemControls.hasNotificationAccess(ctx)) "Allowed" else "Not allowed — press A") {
        SystemControls.open(ctx, Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
    })
    add(SettingRow("Usage access (accurate play time)", if (SystemControls.hasUsageAccess(ctx)) "Allowed" else "Not allowed — press A") {
        SystemControls.open(ctx, Settings.ACTION_USAGE_ACCESS_SETTINGS)
    })
    add(SettingRow("Use as home screen", "Open Android setting") { SystemControls.open(ctx, Settings.ACTION_HOME_SETTINGS) })
    add(SettingRow("Run the permission setup again") {
        store.permissionsDone = false
        screen = Screen.Setup
        setupStep = 0
    })
    add(SettingRow("All app permissions", "Open Android setting") {
        SystemControls.open(ctx, Settings.ACTION_APPLICATION_DETAILS_SETTINGS, withPackage = true)
    })

    add(SettingRow("Updates", header = true))
    add(SettingRow("Installed", "Build ${Updater.currentBuild(ctx)}"))
    add(SettingRow(updateLabel, updateStatus.ifEmpty { "Press A" }) { if (update != null) installUpdate() else checkUpdate() })
    add(toggle("Check for updates when the app starts", p.autoUpdateCheck) { x, v -> x.copy(autoUpdateCheck = v) })
    add(SettingRow("GitHub token", if (p.updateToken.isBlank()) "Not set (needed while the repo is private)" else "Set") {
        openKeyboard("GitHub token with read access to ${Updater.REPO} (Paste works)", p.updateToken, secret = true, purpose = "token") { v ->
            updatePrefs { it.copy(updateToken = v.trim()) }
            checkUpdate()
        }
    })
    add(SettingRow("Install permission", if (Updater.canInstall(ctx)) "Allowed" else "Not allowed — press A") {
        SystemControls.open(ctx, Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, withPackage = true)
    })

    add(SettingRow("Backup and restore", header = true))
    val backupDir = File(android.os.Environment.getExternalStorageDirectory(), "1skids frontend/backups")
    add(SettingRow("Back up now", backupDir.path) {
        runCatching {
            backupDir.mkdirs()
            val name = "backup-" + SimpleDateFormat("yyyy-MM-dd-HHmm", Locale.US).format(Date()) + ".json"
            File(backupDir, name).writeText(store.exportAll())
            name
        }.onSuccess { toast("Saved $it") }.onFailure { toast("Backup failed: ${it.message}") }
    })
    val latest = backupDir.listFiles()?.filter { it.name.endsWith(".json") }?.maxByOrNull { it.lastModified() }
    add(SettingRow("Restore latest backup", latest?.name ?: "No backups yet") {
        if (latest != null) confirm("restore", "replace your settings with ${latest.name}") {
            runCatching { store.importAll(latest.readText()) }
                .onSuccess { restart() }
                .onFailure { toast("Restore failed: ${it.message}") }
        }
    })

    add(SettingRow("Troubleshooting", header = true))
    add(SettingRow("Launch log", "${launchLog.size} entries") { openOverlay(Overlay.Log) })
    add(SettingRow("Reset layout and look", "Keeps your games and accounts") {
        confirm("resetlook", "reset the layout and look") { updatePrefs { it.withLookOf(Prefs()) } }
    })
    add(SettingRow("Restart #1skids frontend") { restart() })
    add(SettingRow("Reset app data", "Clears settings, favorites and play time") {
        confirm("reset", "erase all #1skids frontend data") {
            store.resetAll()
            restart()
        }
    })
}

private fun LibraryViewModel.restart() {
    val intent = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)
        ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
    if (intent != null) ctx.startActivity(intent)
    Process.killProcess(Process.myPid())
}

val LedNames = linkedMapOf(
    "system" to "Don't control (Android decides)", "off" to "Off", "custom" to "Pick colors",
    "accent" to "Match accent color", "game" to "Match the selected game's art",
    "platform" to "A color per system", "battery" to "Battery level",
    "rainbow" to "Rainbow (while browsing)", "breathing" to "Breathing (while browsing)",
)

val LedColors = listOf(
    "Mint" to 0xFF5EE6C8.toInt(), "Red" to 0xFFFF2D2D.toInt(), "Orange" to 0xFFFF7A00.toInt(),
    "Yellow" to 0xFFFFD400.toInt(), "Green" to 0xFF3DDC84.toInt(), "Cyan" to 0xFF00E5FF.toInt(),
    "Blue" to 0xFF2D6BFF.toInt(), "Purple" to 0xFF8C3DFF.toInt(), "Pink" to 0xFFFF3DB4.toInt(),
    "White" to 0xFFFFFFFF.toInt(),
)

// ---------------- About ----------------

private fun LibraryViewModel.aboutRows(): List<SettingRow> = buildList {
    add(SettingRow("#1skids frontend", header = true))
    add(SettingRow("Version", runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "?"))
    add(SettingRow("Systems", "${platforms.size} systems, ${platforms.sumOf { it.players.size }} emulator setups"))
    add(SettingRow("Library", "$gameCount games · ${apps.size} apps · ${collections.size} collections"))
    add(SettingRow("Credits", header = true))
    add(SettingRow("Emulator launch data", "Converted from Cocoon's platform definitions (based on Daijisho)"))
    add(SettingRow("Box art", "libretro thumbnails · SteamGridDB · RetroAchievements · Steam"))
    add(SettingRow("Game info", "Your ES-DE / EmulationStation gamelists"))
    add(SettingRow("Achievements", "RetroAchievements.org"))
    add(SettingRow("Source", "github.com/geotheskid/pocket-front"))
}

@Suppress("unused")
private suspend fun io(block: () -> Unit) = withContext(Dispatchers.IO) { block() }
