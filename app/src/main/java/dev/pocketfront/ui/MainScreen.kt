package dev.pocketfront.ui

import android.content.Context
import android.os.BatteryManager
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import java.text.DateFormat
import java.util.Date

@Composable
fun MainScreen(vm: LibraryViewModel) {
    Row(Modifier.fillMaxSize()) {
        Rail(vm, Modifier.width(170.dp).fillMaxHeight())
        Column(Modifier.weight(1f).fillMaxHeight()) {
            Header(vm)
            Box(Modifier.weight(1f).fillMaxWidth()) {
                val entry = vm.currentEntry
                when {
                    entry != null && entry.games.isNotEmpty() -> GameGrid(vm, entry)
                    vm.scanning -> CenterNote("Scanning your games…", null)
                    else -> CenterNote(
                        "No games found",
                        "Looking in: ${vm.romRoot ?: "no ROM folder yet"}\n" +
                            "Put games in folders like snes, gba, psx, ps2 inside it.\n" +
                            "Press START to open Settings.",
                    )
                }
            }
            HintBar(vm)
        }
    }
}

@Composable
private fun Rail(vm: LibraryViewModel, modifier: Modifier) {
    val entries = vm.entries
    val selected = vm.railIndex
    val railFocused = vm.zone == Zone.Rail
    val state = rememberLazyListState()
    LaunchedEffect(selected, entries.size) {
        if (entries.isNotEmpty()) state.animateScrollToItem(maxOf(0, selected - 3))
    }
    Column(modifier.background(PF.Panel).padding(top = 14.dp, bottom = 8.dp)) {
        Text(
            "POCKET FRONT",
            color = PF.Accent,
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
    val bg = when {
        selected && focused -> PF.Accent.copy(alpha = 0.20f)
        selected -> PF.Tile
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
                .background(if (selected) PF.Accent else Color.Transparent)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            entry.label,
            color = if (selected) PF.Text else PF.Dim,
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text("${entry.games.size}", color = PF.Dim, fontSize = 11.sp)
    }
}

@Composable
private fun Header(vm: LibraryViewModel) {
    val entry = vm.currentEntry
    val game = vm.selectedGame
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 18.dp, top = 12.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                game?.title ?: entry?.label ?: "",
                color = PF.Text,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val sub = buildString {
                if (game != null) {
                    append(vm.systemById[game.systemId]?.name ?: "")
                    if (game.path in vm.favorites) append("  ·  ★ Favorite")
                    append("  ·  ${vm.gridIndex + 1} of ${entry?.games?.size ?: 0}")
                }
            }
            Text(sub, color = PF.Dim, fontSize = 12.sp, maxLines = 1)
        }
        StatusBar()
    }
}

@Composable
private fun StatusBar() {
    val context = LocalContext.current
    var time by remember { mutableStateOf("") }
    var battery by remember { mutableIntStateOf(-1) }
    LaunchedEffect(Unit) {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val fmt = DateFormat.getTimeInstance(DateFormat.SHORT)
        while (true) {
            time = fmt.format(Date())
            battery = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            delay(15_000)
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (battery >= 0) {
            Text(
                "$battery%",
                color = if (battery <= 15) Color(0xFFFF6B6B) else PF.Dim,
                fontSize = 13.sp,
            )
            Spacer(Modifier.width(12.dp))
        }
        Text(time, color = PF.Text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun GameGrid(vm: LibraryViewModel, entry: RailEntry) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val cols = maxOf(3, ((maxWidth - 24.dp) / 112.dp).toInt())
        LaunchedEffect(cols) { vm.columns = cols }
        val state = remember(entry.id) { LazyGridState((vm.gridIndex / cols) * cols) }
        val gridFocused = vm.zone == Zone.Grid
        LaunchedEffect(vm.gridIndex, entry.id) { keepVisible(state, vm.gridIndex, cols) }
        LazyVerticalGrid(
            columns = GridCells.Fixed(cols),
            state = state,
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            itemsIndexed(entry.games, key = { _, g -> g.path }) { i, g ->
                GameTile(
                    game = g,
                    selected = i == vm.gridIndex,
                    focused = gridFocused,
                    favorite = g.path in vm.favorites,
                    model = vm.artModel(g),
                    systemName = vm.systemById[g.systemId]?.name ?: "",
                ) { vm.tapGame(i) }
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

@Composable
private fun GameTile(
    game: Game,
    selected: Boolean,
    focused: Boolean,
    favorite: Boolean,
    model: Any?,
    systemName: String,
    onClick: () -> Unit,
) {
    val lit = selected && focused
    val scale by animateFloatAsState(if (lit) 1.07f else 1f, label = "tileScale")
    val shape = RoundedCornerShape(10.dp)
    var loaded by remember(model) { mutableStateOf(false) }
    Box(
        Modifier
            .aspectRatio(0.72f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (focused || selected) 1f else 0.9f
            }
            .clip(shape)
            .background(PF.Tile)
            .then(
                when {
                    lit -> Modifier.border(2.dp, PF.Accent, shape)
                    selected -> Modifier.border(1.dp, PF.Dim, shape)
                    else -> Modifier
                }
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
    ) {
        if (!loaded) TitleCard(game, systemName)
        if (model != null) {
            AsyncImage(
                model = model,
                contentDescription = game.title,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().padding(3.dp),
                onSuccess = { loaded = true },
                onError = { loaded = false },
            )
        }
        if (favorite) {
            Text(
                "★",
                color = PF.Accent,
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
}

/** Shown when a game has no box art. */
@Composable
private fun TitleCard(game: Game, systemName: String) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF1C1C24), Color(0xFF0C0C10))))
            .padding(8.dp)
    ) {
        Text(
            game.title,
            color = PF.Text,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            maxLines = 4,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.Center),
        )
        Text(
            systemName,
            color = PF.Dim,
            fontSize = 9.sp,
            maxLines = 1,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

@Composable
private fun CenterNote(title: String, body: String?) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(title, color = PF.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        if (body != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                body,
                color = PF.Dim,
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 440.dp),
            )
        }
    }
}

@Composable
private fun HintBar(vm: LibraryViewModel) {
    val confirm = if (vm.swapAB) "B" else "A"
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Hint(confirm, "Play")
        Hint("X", "Favorite")
        Hint("L1/R1", "System")
        Hint("SELECT", "Random")
        Spacer(Modifier.weight(1f))
        Hint("START", "Settings")
    }
}

@Composable
private fun Hint(button: String, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            button,
            color = Color.Black,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(PF.Dim)
                .padding(horizontal = 5.dp, vertical = 1.dp),
        )
        Spacer(Modifier.width(5.dp))
        Text(label, color = PF.Dim, fontSize = 11.sp)
    }
}
