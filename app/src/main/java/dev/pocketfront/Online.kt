package dev.pocketfront

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ======================= RetroAchievements: per-game =======================

private val LibraryViewModel.raReady: Boolean get() = prefs.raUser.isNotBlank() && prefs.raKey.isNotBlank()

/** Called shortly after the selection settles: fingerprints the game and loads its achievements. */
fun LibraryViewModel.onSelectionChanged(game: Game?) {
    if (game == null || !game.isFile || !prefs.raIdentify || !RaHash.supports(game.platformId)) return
    viewModelScope.launch {
        val id = raIds[game.path] ?: identify(game) ?: return@launch
        if (id > 0 && raReady && id !in raGameProgress) loadRaGame(game, id)
    }
}

/** Works out the RetroAchievements game id for a ROM. Null when it couldn't be checked right now. */
internal suspend fun LibraryViewModel.identify(game: Game): Int? {
    if (!hashing.add(game.path)) return null
    try {
        val hash = withContext(Dispatchers.IO) { RaHash.hash(File(game.path), game.platformId) } ?: return null
        val id = runCatching { RaGames.resolveHash(hash) }.getOrNull() ?: return null
        raIds = raIds + (game.path to id)
        store.setRaIds(raIds)
        return id
    } finally {
        hashing.remove(game.path)
    }
}

internal suspend fun LibraryViewModel.loadRaGame(game: Game, id: Int): RaGames.Progress? {
    val p = runCatching { RaGames.progress(prefs.raUser, prefs.raKey, id) }.getOrNull() ?: return null
    raGameProgress = raGameProgress + (id to p)
    if (p.boxArt.isNotEmpty() && game.localArt == null && raBoxArt[game.path] != p.boxArt) {
        raBoxArt = raBoxArt + (game.path to p.boxArt)
        store.setRaBoxArt(raBoxArt)
    }
    return p
}

/** Fingerprints every supported game in the library. */
fun LibraryViewModel.identifyAll() {
    val todo = allGames.filter { RaHash.supports(it.platformId) && it.path !in raIds }
    if (todo.isEmpty()) {
        toast("Every supported game is already identified")
        return
    }
    toast("Identifying ${todo.size} games for RetroAchievements…")
    viewModelScope.launch {
        var found = 0
        todo.forEachIndexed { i, g ->
            if ((identify(g) ?: 0) > 0) found++
            if (i % 25 == 24) toast("Checked ${i + 1} of ${todo.size} · $found have achievements")
        }
        toast("Done: $found of ${todo.size} games have achievements")
    }
}

/** Opens the achievement list for the selected game (RetroAchievements or Steam). */
fun LibraryViewModel.openAchievements() {
    val game = selectedGame ?: return
    openOverlay(Overlay.Achievements)
    viewModelScope.launch {
        when {
            game.isSteam -> loadSteamCheevos(game.steamAppId)
            game.isFile -> {
                if (!raReady) return@launch
                val id = raIds[game.path] ?: identify(game) ?: return@launch
                if (id > 0) loadRaGame(game, id)
            }
        }
    }
}

internal fun LibraryViewModel.achievementRows(): List<SettingRow> {
    val game = selectedGame ?: return emptyList()
    val stamp = SimpleDateFormat("d MMM yyyy", Locale.getDefault())
    return buildList {
        if (game.isSteam) {
            val list = steamCheevos[game.steamAppId]
            if (list == null) {
                add(SettingRow("Loading Steam achievements…"))
                return@buildList
            }
            if (list.isEmpty()) add(SettingRow("This game has no achievements, or your game details are private on Steam"))
            else add(SettingRow("Unlocked", "${list.count { it.achieved }} of ${list.size}"))
            list.forEach { c ->
                add(SettingRow((if (c.achieved) "✅ " else "🔒 ") + c.name,
                    c.description + if (c.achieved && c.unlocked > 0) " · ${stamp.format(Date(c.unlocked))}" else ""))
            }
            return@buildList
        }
        if (!raReady) {
            add(SettingRow("Add your RetroAchievements username and key in Settings → Integrations"))
            return@buildList
        }
        val id = raIds[game.path]
        when {
            id == null -> add(SettingRow(if (RaHash.supports(game.platformId)) "Identifying this game…" else "This system is matched by name only"))
            id == 0 -> add(SettingRow("RetroAchievements doesn't know this exact file, so it has no achievements here"))
            else -> {
                val p = raGameProgress[id]
                if (p == null) {
                    add(SettingRow("Loading achievements…"))
                } else {
                    add(SettingRow("Game", "${p.title} · ${p.console}"))
                    add(SettingRow("Earned", "${p.achieved} of ${p.possible}"))
                    p.cheevos.forEach { c ->
                        val mark = when {
                            c.earnedHardcore != null -> "🏆 "
                            c.earned != null -> "✅ "
                            else -> "🔒 "
                        }
                        add(SettingRow(mark + c.title, "${c.description} · ${c.points} pts" + (c.earned?.let { " · ${it.take(10)}" } ?: "")))
                    }
                }
            }
        }
    }
}

// ======================= Steam =======================

private val LibraryViewModel.steamReady: Boolean get() = prefs.steamKey.isNotBlank() && prefs.steamUser.isNotBlank()

fun LibraryViewModel.loadSteam(quiet: Boolean = false) {
    if (!steamReady) {
        steamStatus = "Add your Steam Web API key and profile"
        return
    }
    steamStatus = "Connecting…"
    viewModelScope.launch {
        runCatching {
            val key = prefs.steamKey
            val id = prefs.steamId.ifBlank { Steam.resolve(key, prefs.steamUser) ?: throw IllegalStateException("Couldn't find that Steam profile") }
            if (id != prefs.steamId) updatePrefs { it.copy(steamId = id) }
            steamMe = Steam.players(key, listOf(id)).firstOrNull()
            val owned = runCatching { Steam.owned(key, id) }.getOrDefault(emptyList())
            steamGames = owned.map { g ->
                Game(
                    path = "steam:${g.appId}",
                    fileName = g.name,
                    title = g.name,
                    platformId = STEAM,
                    added = g.lastPlayed,
                    meta = GameMeta(
                        desc = if (g.minutes > 0) "Steam game · ${LibraryViewModel.formatDuration(g.minutes * 60L)} played on Steam" else "Steam game · not played yet",
                    ),
                )
            }
            steamFriends = runCatching { Steam.players(key, Steam.friends(key, id)) }.getOrDefault(emptyList())
                .sortedWith(compareBy<Steam.Player> { if (it.game != null) 0 else if (it.state != 0) 1 else 2 }.thenBy { it.name.lowercase() })
        }.onSuccess {
            steamStatus = "Connected as ${steamMe?.name ?: "?"} · ${steamGames.size} games · ${steamFriends.count { it.state != 0 }} friends online"
            if (!quiet) toast("Steam connected")
            fixSelection()
        }.onFailure {
            steamStatus = "Couldn't connect: ${it.message}"
            if (!quiet) toast(steamStatus)
        }
    }
}

internal suspend fun LibraryViewModel.loadSteamCheevos(appId: Int) {
    val id = prefs.steamId.ifBlank { return }
    val list = runCatching { Steam.achievements(prefs.steamKey, id, appId) }.getOrDefault(emptyList())
    steamCheevos = steamCheevos + (appId to list)
}

fun LibraryViewModel.openSocial() {
    openOverlay(Overlay.Social)
    if (steamReady) loadSteam(quiet = true)
}

internal fun LibraryViewModel.socialRows(): List<SettingRow> = buildList {
    if (!steamReady) {
        add(SettingRow("Connect Steam in Settings → Integrations to see your friends here"))
        return@buildList
    }
    add(SettingRow("Status", steamStatus))
    steamMe?.let { add(SettingRow("You", "${it.name} · ${it.stateText}")) }
    add(SettingRow("Refresh") { loadSteam() })
    val playing = steamFriends.filter { it.game != null }
    val online = steamFriends.filter { it.game == null && it.state != 0 }
    val offline = steamFriends.count { it.state == 0 }
    add(SettingRow("Playing now", header = true))
    if (playing.isEmpty()) add(SettingRow("Nobody right now"))
    playing.forEach { add(SettingRow(it.name, it.game ?: "")) }
    add(SettingRow("Online", header = true))
    if (online.isEmpty()) add(SettingRow("Nobody right now"))
    online.forEach { add(SettingRow(it.name, it.stateText)) }
    add(SettingRow("Offline", "$offline friends"))
    if (raProfile != null) {
        add(SettingRow("RetroAchievements", header = true))
        add(SettingRow("You", "${raProfile?.user} · ${raProfile?.points} points"))
        raProfile?.richPresence?.takeIf { it.isNotBlank() }?.let { add(SettingRow("Now", it)) }
    }
}

// ======================= Discord =======================

internal fun LibraryViewModel.postNowPlaying(game: Game) {
    val url = prefs.discordWebhook
    if (!prefs.discordShare || url.isBlank()) return
    val art = artModel(game) as? String
    val emulator = if (game.isFile) playerFor(game)?.name else null
    viewModelScope.launch {
        val ok = DiscordWebhook.nowPlaying(url, game.title, platformName(game), emulator, art)
        if (!ok) log("Discord: couldn't post now playing (check the webhook link)")
    }
}

// ======================= updates =======================

fun LibraryViewModel.checkUpdate(quiet: Boolean = false) {
    updateStatus = "Checking…"
    viewModelScope.launch {
        Updater.latest(prefs.updateToken)
            .onSuccess { r ->
                val current = Updater.currentBuild(ctx)
                if (r.build > current) {
                    update = r
                    updateStatus = "Build ${r.build} is ready (you have ${current})"
                    toast("Update ready: build ${r.build}. START → Update to install.")
                } else {
                    update = null
                    updateStatus = "Up to date (build $current)"
                    if (!quiet) toast(updateStatus)
                }
            }
            .onFailure {
                updateStatus = it.message ?: "Couldn't check"
                if (!quiet) toast(updateStatus)
            }
    }
}

fun LibraryViewModel.installUpdate() {
    val r = update
    if (r == null) {
        checkUpdate()
        return
    }
    if (updateProgress != null) return
    updateProgress = 0f
    viewModelScope.launch {
        runCatching { Updater.download(ctx, r, prefs.updateToken) { updateProgress = it } }
            .onSuccess { apk ->
                updateProgress = null
                Updater.install(ctx, apk)?.let { toast(it) }
            }
            .onFailure {
                updateProgress = null
                toast("Download failed: ${it.message}")
            }
    }
}

val LibraryViewModel.updateLabel: String
    get() = updateProgress?.let { "Downloading ${(it * 100).toInt()}%" }
        ?: update?.let { "Install build ${it.build}" }
        ?: "Check for updates"
