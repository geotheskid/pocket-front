package dev.pocketfront.ui

import android.content.Context
import android.os.BatteryManager
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed as listItemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import dev.pocketfront.Game
import dev.pocketfront.LibraryViewModel
import dev.pocketfront.RailEntry
import dev.pocketfront.Zone
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun MainScreen(vm: LibraryViewModel) {
    Row(Modifier.fillMaxSize()) {
        Rail(vm, Modifier.width(170.dp).fillMaxHeight())
        Column(Modifier.weight(1f).fillMaxHeight()) {
            Header(vm)
            Box(Modifier.weight(1f).fillMaxWidth()) {
                val entry = vm.currentEntry
                when {
                    entry != null && entry.games.isNotEmpty() ->
                        if (vm.prefs.layout == "carousel") Carousel(vm, entry) else GameGrid(vm, entry)
                    vm.scanning -> CenterNote("Scanning your games…", null)
                    else -> CenterNote(
                        "No games found",
                        "Looking in: ${vm.romRoot ?: "no ROM folder yet"}\n" +
                            "Put games in folders like snes, gba, psx, ps2 inside it.\n" +
                            "Press START to open Settings.",
                    )
                }
            }
            if (vm.prefs.showHints) HintBar(vm) else Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun Rail(vm: LibraryViewModel, modifier: Modifier) {
    val pal = LocalPalette.current
    val entries = vm.entries
    val selected = vm.railIndex
    val railFocused = vm.zone == Zone.Rail
    val state = rememberLazyListState()
    LaunchedEffect(selected, entries.size) {
        if (entries.isNotEmpty()) state.animateScrollToItem(maxOf(0, selected - 3))
    }
    Column(modifier.background(pal.panel).padding(top = 14.dp, bottom = 8.dp)) {
        Text(
            "POCKET FRONT",
            color = pal.accent,
            fontSize = 11.sp,
            letterSpacing = 2.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 18.dp, bottom = 10.dp),
        )
        LazyColumn(state = state, modifier = Modifier.weight(1f)) {
            listItemsIndexed(entries, key = { _, e -> e.id }) { i, e ->
                RailItem(e, selected = i == selected, focused = railFocused) { vm.selectEntry(i) }
            }
        }
    }
}

@Composable
private fun RailItem(entry: RailEntry, selected: Boolean, focused: Boolean, onClick: () -> Unit) {
    val pal = LocalPalette.current
    val bg = when {
        selected && focused -> pal.accent.copy(alpha = 0.22f)
        selected -> pal.tile
        else -> Color.Transparent
    }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 1.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .width(3.dp)
                .height(14.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(if (selected) pal.accent else Color.Transparent)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            entry.label,
            color = if (selected) pal.text else pal.dim,
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text("${entry.games.size}", color = pal.dim, fontSize = 11.sp)
    }
}

@Composable
private fun Header(vm: LibraryViewModel) {
    val pal = LocalPalette.current
    val entry = vm.currentEntry
    val game = vm.selectedGame
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 18.dp, top = 12.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                game?.title ?: entry?.label ?: "",
                color = pal.text,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val sub = buildString {
                if (game != null) {
                    append(vm.platformById[game.platformId]?.name ?: "")
                    if (game.path in vm.favorites) append("  ·  ★ Favorite")
                    if (game.path in vm.hiddenGames) append("  ·  Hidden")
                    vm.stats[game.path]?.takeIf { it.seconds >= 60 }?.let {
                        append("  ·  ${LibraryViewModel.formatDuration(it.seconds)} played")
                    }
                    append("  ·  ${vm.gridIndex + 1} of ${entry?.games?.size ?: 0}")
                }
            }
            Text(sub, color = pal.dim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        StatusBar(vm)
    }
}

@Composable
private fun StatusBar(vm: LibraryViewModel) {
    val pal = LocalPalette.current
    val context = LocalContext.current
    val prefs = vm.prefs
    var now by remember { mutableStateOf(Date()) }
    var battery by remember { mutableIntStateOf(-1) }
    LaunchedEffect(Unit) {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        while (true) {
            now = Date()
            battery = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            delay(15_000)
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (prefs.showBattery && battery >= 0) {
            Text("$battery%", color = if (battery <= 15) Color(0xFFFF6B6B) else pal.dim, fontSize = 13.sp)
            Spacer(Modifier.width(12.dp))
        }
        if (prefs.showClock) {
            val fmt = remember(prefs.clock24) { SimpleDateFormat(if (prefs.clock24) "HH:mm" else "h:mm a", Locale.getDefault()) }
            Text(fmt.format(now), color = pal.text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        }
    }
}

// ---------------- grid ----------------

@Composable
private fun GameGrid(vm: LibraryViewModel, entry: RailEntry) {
    val tileWidth = listOf(88.dp, 112.dp, 150.dp)[vm.prefs.gridSize.coerceIn(0, 2)]
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val cols = maxOf(2, ((maxWidth - 28.dp) / tileWidth).toInt())
        LaunchedEffect(cols) { vm.columns = cols }
        val state = remember(entry.id, cols) { LazyGridState((vm.gridIndex / cols) * cols) }
        val gridFocused = vm.zone == Zone.Grid
        LaunchedEffect(vm.gridIndex, entry.id, cols) { keepVisible(state, vm.gridIndex, cols) }
        LazyVerticalGrid(
            columns = GridCells.Fixed(cols),
            state = state,
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            itemsIndexed(entry.games, key = { _, g -> g.path }) { i, g ->
                GameTile(
                    vm = vm,
                    game = g,
                    selected = i == vm.gridIndex,
                    focused = gridFocused,
                    onClick = { vm.tapGame(i) },
                    onLongClick = { vm.longPressGame(i) },
                )
            }
        }
    }
}

/** Scrolls just enough to keep the selected tile on screen, without jumping. */
private suspend fun keepVisible(state: LazyGridState, index: Int, cols: Int) {
    val margin = 40f
    val info = state.layoutInfo
    val item = info.visibleItemsInfo.firstOrNull { it.index == index }
    if (item != null) {
        val top = item.offset.y.toFloat()
        val bottom = top + item.size.height
        when {
            top < info.viewportStartOffset + margin -> state.animateScrollBy(top - info.viewportStartOffset - margin)
            bottom > info.viewportEndOffset - margin -> state.animateScrollBy(bottom - info.viewportEndOffset + margin)
        }
        return
    }
    val row = index / cols
    if (row * cols <= state.firstVisibleItemIndex) {
        state.scrollToItem(row * cols)
    } else {
        state.scrollToItem(row * cols)
        val after = state.layoutInfo
        val h = after.visibleItemsInfo.firstOrNull { it.index == index }?.size?.height ?: 0
        val viewport = after.viewportEndOffset - after.viewportStartOffset
        state.scrollBy(-(viewport - h - margin * 2))
    }
}

// ---------------- carousel ----------------

@Composable
private fun Carousel(vm: LibraryViewModel, entry: RailEntry) {
    val pal = LocalPalette.current
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val tileHeight = maxHeight * 0.74f
        val tileWidth = tileHeight * 0.72f
        val state = remember(entry.id) { LazyListState(vm.gridIndex) }
        val gridFocused = vm.zone == Zone.Grid
        val viewportPx = with(density) { maxWidth.toPx() }
        val tilePx = with(density) { tileWidth.toPx() }
        LaunchedEffect(vm.gridIndex, entry.id) {
            // Keep the selected game in the middle.
            state.animateScrollToItem(vm.gridIndex, -((viewportPx - tilePx) / 2).toInt())
        }
        Column(Modifier.fillMaxSize()) {
            LazyRow(
                state = state,
                horizontalArrangement = Arrangement.spacedBy(18.dp),
                verticalAlignment = Alignment.CenterVertically,
                contentPadding = PaddingValues(horizontal = 16.dp),
                modifier = Modifier.fillMaxWidth().height(tileHeight + 20.dp),
            ) {
                listItemsIndexed(entry.games, key = { _, g -> g.path }) { i, g ->
                    Box(Modifier.width(tileWidth)) {
                        GameTile(
                            vm = vm,
                            game = g,
                            selected = i == vm.gridIndex,
                            focused = gridFocused,
                            bigScale = true,
                            onClick = { vm.tapGame(i) },
                            onLongClick = { vm.longPressGame(i) },
                        )
                    }
                }
            }
            val game = vm.selectedGame
            if (game != null) {
                val stat = vm.stats[game.path]
                Text(
                    buildString {
                        append(vm.playerFor(game)?.name ?: "No emulator installed")
                        if (stat != null && stat.lastPlayed > 0) append("  ·  last played ${LibraryViewModel.formatAgo(stat.lastPlayed).lowercase()}")
                    },
                    color = pal.dim,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                )
            }
        }
    }
}

// ---------------- tiles ----------------

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GameTile(
    vm: LibraryViewModel,
    game: Game,
    selected: Boolean,
    focused: Boolean,
    bigScale: Boolean = false,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val pal = LocalPalette.current
    val prefs = vm.prefs
    val lit = selected && focused
    val target = if (lit) (if (bigScale) 1.1f else 1.07f) else (if (bigScale) 0.92f else 1f)
    val scale by animateFloatAsState(
        target,
        animationSpec = if (prefs.animations) spring() else snap(),
        label = "tileScale",
    )
    val shape = pal.corner
    val model = vm.artModel(game)
    var loaded by remember(model) { mutableStateOf(false) }
    Column {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(0.72f)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .clip(shape)
                .background(pal.tile)
                .then(
                    when {
                        lit -> Modifier.border(2.dp, pal.accent, shape)
                        selected -> Modifier.border(1.dp, pal.dim, shape)
                        else -> Modifier
                    }
                )
                .combinedClickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClick,
                    onLongClick = onLongClick,
                )
        ) {
            if (!loaded) TitleCard(game, vm.platformById[game.platformId]?.name ?: "")
            if (model != null) {
                AsyncImage(
                    model = model,
                    contentDescription = game.title,
                    contentScale = if (prefs.artFill) ContentScale.Crop else ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().padding(if (prefs.artFill) 0.dp else 3.dp),
                    onSuccess = { loaded = true },
                    onError = { loaded = false },
                )
            }
            if (game.path in vm.favorites) {
                Text(
                    "★",
                    color = pal.accent,
                    fontSize = 14.sp,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(5.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xCC000000))
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                )
            }
        }
        if (prefs.showTitles) {
            Text(
                game.title,
                color = if (selected) pal.text else pal.dim,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 5.dp),
            )
        }
    }
}

/** Shown when a game has no box art. */
@Composable
private fun TitleCard(game: Game, systemName: String) {
    val pal = LocalPalette.current
    val top = if (pal.light) Color(0xFFE8E8EE) else Color(0xFF1C1C24)
    val bottom = if (pal.light) Color(0xFFD6D6DE) else Color(0xFF0C0C10)
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(top, bottom)))
            .padding(8.dp)
    ) {
        Text(
            game.title,
            color = pal.text,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            maxLines = 4,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.Center),
        )
        Text(systemName, color = pal.dim, fontSize = 9.sp, maxLines = 1, modifier = Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
private fun CenterNote(title: String, body: String?) {
    val pal = LocalPalette.current
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(title, color = pal.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        if (body != null) {
            Spacer(Modifier.height(8.dp))
            Text(body, color = pal.dim, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 440.dp))
        }
    }
}

@Composable
private fun HintBar(vm: LibraryViewModel) {
    val confirm = if (vm.prefs.swapAB) "B" else "A"
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Hint(confirm, "Play")
        Hint("X", "Favorite")
        Hint("Y", "Options")
        Hint("L1/R1", "System")
        Hint("SELECT", "Random")
        Spacer(Modifier.weight(1f))
        Hint("START", "Settings")
    }
}

@Composable
private fun Hint(button: String, label: String) {
    val pal = LocalPalette.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            button,
            color = pal.bg,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(pal.dim)
                .padding(horizontal = 5.dp, vertical = 1.dp),
        )
        Spacer(Modifier.width(5.dp))
        Text(label, color = pal.dim, fontSize = 11.sp)
    }
}
