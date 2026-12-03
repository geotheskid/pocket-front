package dev.pocketfront.ui

import android.content.Context
import android.net.Uri
import android.os.BatteryManager
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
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
import androidx.compose.foundation.layout.size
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import dev.pocketfront.Game
import dev.pocketfront.LibraryViewModel
import dev.pocketfront.RailEntry
import dev.pocketfront.SystemControls
import dev.pocketfront.Zone
import kotlinx.coroutines.delay
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ======================= screen =======================

@Composable
fun MainScreen(vm: LibraryViewModel) {
    val prefs = vm.prefs
    Box(Modifier.fillMaxSize()) {
        Wallpaper(vm)
        Row(Modifier.fillMaxSize()) {
            if (prefs.nav == "rail") Rail(vm, Modifier.width(172.dp).fillMaxHeight())
            Column(Modifier.weight(1f).fillMaxHeight()) {
                TopBar(vm)
                Box(Modifier.weight(1f).fillMaxWidth()) { Content(vm) }
                if (prefs.showHints) HintBar(vm) else Spacer(Modifier.height(8.dp))
            }
        }
    }
    Prefetch(vm)
}

@Composable
private fun Content(vm: LibraryViewModel) {
    val motion = LocalMotion.current
    val style = vm.prefs.transition
    val order = vm.entries.map { it.id }
    AnimatedContent(
        targetState = vm.currentEntryId,
        transitionSpec = {
            val forward = order.indexOf(targetState) >= order.indexOf(initialState)
            val ms = motion.ms(260)
            when {
                !motion.enabled || style == "none" -> ContentTransform(fadeIn(tween(0)), fadeOut(tween(0)))
                style == "fade" -> fadeIn(tween(ms)) togetherWith fadeOut(tween(ms))
                style == "zoom" -> (scaleIn(tween(ms), initialScale = 0.92f) + fadeIn(tween(ms))) togetherWith
                    (scaleOut(tween(ms), targetScale = 1.06f) + fadeOut(tween(ms)))
                else -> (slideInHorizontally(tween(ms)) { if (forward) it / 3 else -it / 3 } + fadeIn(tween(ms))) togetherWith
                    (slideOutHorizontally(tween(ms)) { if (forward) -it / 3 else it / 3 } + fadeOut(tween(ms)))
            }
        },
        label = "entry",
    ) { id ->
        val entry = vm.entries.firstOrNull { it.id == id }
        when {
            entry != null && entry.games.isNotEmpty() -> when (vm.prefs.layout) {
                "grid" -> GameGrid(vm, entry)
                "carousel" -> Carousel(vm, entry, coverFlow = false)
                "coverflow" -> Carousel(vm, entry, coverFlow = true)
                "list" -> ListLayout(vm, entry)
                else -> RowHome(vm, entry)
            }
            vm.scanning -> CenterNote("Scanning your games…", null)
            else -> CenterNote(
                if (vm.prefs.filter != "all") "Nothing matches the filter" else "No games found",
                if (vm.prefs.filter != "all") "Press START → Filter to change it." else
                    "Looking in: ${vm.prefs.roots.joinToString().ifEmpty { "no ROM folder yet" }}\n" +
                        "Put games in folders like snes, gba, psx, ps2 inside it.\nPress START for the menu.",
            )
        }
    }
}

/** Loads the art of nearby games ahead of time so scrolling never waits. */
@Composable
private fun Prefetch(vm: LibraryViewModel) {
    val ctx = LocalContext.current
    val games = vm.currentEntry?.games ?: return
    val index = vm.gridIndex
    LaunchedEffect(vm.currentEntryId, index / 6) {
        if (vm.prefs.lowPower) return@LaunchedEffect
        val loader = ctx.imageLoader
        (index - 6..index + 18).forEach { i ->
            val g = games.getOrNull(i) ?: return@forEach
            vm.artModel(g)?.let { loader.enqueue(ImageRequest.Builder(ctx).data(it).size(360).build()) }
        }
    }
}

// ======================= wallpaper =======================

@Composable
private fun Wallpaper(vm: LibraryViewModel) {
    val pal = LocalPalette.current
    val prefs = vm.prefs
    Box(Modifier.fillMaxSize().background(pal.bg)) {
        val target: Any? = when (prefs.wallpaper) {
            "game" -> vm.selectedGame?.let { vm.heroModel(it) }
            "custom" -> prefs.wallpaperFile?.let { File(it) }
            else -> null
        }
        // Only change the big background once you stop on a game, so scrolling stays smooth.
        var model by remember { mutableStateOf(target) }
        LaunchedEffect(target) {
            if (model != null) delay(260)
            model = target
        }
        if (prefs.wallpaper == "gradient") {
            Box(
                Modifier.fillMaxSize().background(
                    Brush.linearGradient(listOf(pal.accent.copy(alpha = 0.45f), pal.bg, pal.accent.copy(alpha = 0.18f)))
                )
            )
        }
        if (model != null) {
            val blur = if (prefs.lowPower) 0.dp else listOf(0.dp, 8.dp, 18.dp, 30.dp, 48.dp)[prefs.wallpaperBlur.coerceIn(0, 4)]
            AsyncImage(
                model = model,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().then(if (blur > 0.dp) Modifier.blur(blur) else Modifier),
            )
            val dim = listOf(0f, 0.25f, 0.45f, 0.62f, 0.78f)[prefs.wallpaperDim.coerceIn(0, 4)]
            Box(Modifier.fillMaxSize().background((if (pal.light) Color.White else Color.Black).copy(alpha = dim)))
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(0.55f to Color.Transparent, 1f to pal.bg.copy(alpha = 0.85f))
                )
            )
        }
    }
}

// ======================= top bar =======================

@Composable
private fun TopBar(vm: LibraryViewModel) {
    val pal = LocalPalette.current
    val prefs = vm.prefs
    Row(
        Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.clip(RoundedCornerShape(50)).background(pal.surface()).padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ButtonChip("L1")
            vm.raProfile?.let { p ->
                Spacer(Modifier.width(6.dp))
                AsyncImage(p.avatar, null, Modifier.size(22.dp).clip(CircleShape))
            }
        }
        Spacer(Modifier.width(10.dp))
        if (prefs.nav == "tabs") {
            Tabs(vm, Modifier.weight(1f))
        } else {
            Text(
                vm.currentEntry?.label ?: "",
                color = pal.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.width(10.dp))
        StatusPill(vm)
    }
    if (prefs.layout in setOf("grid", "carousel", "coverflow")) TitleLine(vm)
}

@Composable
private fun Tabs(vm: LibraryViewModel, modifier: Modifier) {
    val pal = LocalPalette.current
    val entries = vm.entries
    val selected = vm.railIndex
    val state = rememberLazyListState()
    LaunchedEffect(selected) { if (entries.isNotEmpty()) state.animateScrollToItem(maxOf(0, selected - 2)) }
    LazyRow(state = state, modifier = modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listItemsIndexed(entries, key = { _, e -> e.id }) { i, e ->
            val on = i == selected
            Text(
                e.label,
                color = if (on) pal.onAccent else pal.text.copy(alpha = 0.8f),
                fontSize = 13.sp,
                fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (on) pal.accent else pal.surface(0.8f))
                    .clickable { vm.selectEntry(i) }
                    .padding(horizontal = 12.dp, vertical = 5.dp),
            )
        }
    }
}

@Composable
private fun StatusPill(vm: LibraryViewModel) {
    val pal = LocalPalette.current
    val context = LocalContext.current
    val prefs = vm.prefs
    var now by remember { mutableStateOf(Date()) }
    var battery by remember { mutableIntStateOf(-1) }
    var charging by remember { mutableStateOf(false) }
    var wifi by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        while (true) {
            now = Date()
            battery = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            charging = bm.isCharging
            wifi = SystemControls.wifiConnected(context)
            vm.checkScreensaver()
            if (vm.prefs.ledMode == "battery") vm.applyLeds()
            delay(15_000)
        }
    }
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(pal.surface()).padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (prefs.showWifi) {
            Text(if (wifi) "Wi-Fi" else "Offline", color = if (wifi) pal.text else pal.dim, fontSize = 11.sp)
            Spacer(Modifier.width(10.dp))
        }
        if (prefs.showBattery && battery >= 0) {
            Text(
                (if (charging) "⚡" else "") + "$battery%",
                color = if (battery <= 15 && !charging) Color(0xFFFF6B6B) else pal.text, fontSize = 12.sp,
            )
            Spacer(Modifier.width(10.dp))
        }
        if (prefs.showClock) {
            val fmt = remember(prefs.clock24) { SimpleDateFormat(if (prefs.clock24) "HH:mm" else "h:mm a", Locale.getDefault()) }
            Text(fmt.format(now), color = pal.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.width(8.dp))
        ButtonChip("R1")
    }
}

/** Selected game name and details, for layouts without the info card. */
@Composable
private fun TitleLine(vm: LibraryViewModel) {
    val pal = LocalPalette.current
    val game = vm.selectedGame ?: return
    Column(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 2.dp)) {
        Text(game.title, color = pal.text, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(subtitle(vm, game, withCount = true), color = pal.dim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private fun subtitle(vm: LibraryViewModel, game: Game, withCount: Boolean): String = buildList {
    add(vm.platformName(game).uppercase())
    if (game.meta.developer.isNotEmpty() && !game.isApp) add(game.meta.developer)
    if (game.meta.year.isNotEmpty()) add(game.meta.year)
    if (game.meta.genre.isNotEmpty()) add(game.meta.genre)
    vm.stats[game.path]?.takeIf { it.seconds >= 60 }?.let { add(LibraryViewModel.formatDuration(it.seconds) + " played") }
    vm.raProgress(game)?.let { add("🏆 ${it.achieved}/${it.possible}") }
    if (withCount) add("${vm.gridIndex + 1} of ${vm.currentEntry?.games?.size ?: 0}")
}.joinToString("  •  ")

// ======================= rail =======================

@Composable
private fun Rail(vm: LibraryViewModel, modifier: Modifier) {
    val pal = LocalPalette.current
    val entries = vm.entries
    val selected = vm.railIndex
    val focused = vm.zone == Zone.Rail
    val state = rememberLazyListState()
    LaunchedEffect(selected, entries.size) { if (entries.isNotEmpty()) state.animateScrollToItem(maxOf(0, selected - 3)) }
    Column(modifier.background(pal.surface()).padding(top = 14.dp, bottom = 8.dp)) {
        Text(
            "#1SKIDS FRONTEND", color = pal.accent, fontSize = 11.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 18.dp, bottom = 10.dp),
        )
        LazyColumn(state = state, modifier = Modifier.weight(1f)) {
            listItemsIndexed(entries, key = { _, e -> e.id }) { i, e ->
                val on = i == selected
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 1.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            when {
                                on && focused -> pal.accent.copy(alpha = 0.25f)
                                on -> pal.tile.copy(alpha = 0.8f)
                                else -> Color.Transparent
                            }
                        )
                        .clickable { vm.selectEntry(i) }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.width(3.dp).height(14.dp).clip(RoundedCornerShape(2.dp)).background(if (on) pal.accent else Color.Transparent))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        e.label, color = if (on) pal.text else pal.dim, fontSize = 14.sp,
                        fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                    )
                    Text("${e.games.size}", color = pal.dim, fontSize = 11.sp)
                }
            }
        }
    }
}

// ======================= layouts =======================

/** Home row: one row of icons and an info card below, like a console home screen. */
@Composable
private fun RowHome(vm: LibraryViewModel, entry: RailEntry) {
    val density = LocalDensity.current
    val aspect = tileAspect(vm)
    val state = remember(entry.id) { LazyListState(maxOf(0, vm.gridIndex - 1)) }
    val focused = vm.zone == Zone.Grid
    val leadPx = with(density) { 22.dp.toPx() }
    LaunchedEffect(vm.gridIndex, entry.id) {
        // Keep the selection near the left, like a console home row.
        state.animateScrollToItem(maxOf(0, vm.gridIndex - 1), if (vm.gridIndex == 0) 0 else -leadPx.toInt())
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val labels = vm.prefs.labels != "off"
        val wanted = listOf(96.dp, 124.dp, 156.dp)[vm.prefs.gridSize.coerceIn(0, 2)]
        // The row never takes more than about half the height, so the info card always fits.
        val share = if (vm.prefs.heroCard) 0.52f else 0.9f
        val maxTile = (maxHeight * share) - 30.dp - (if (labels) 18.dp else 0.dp)
        val tileHeight = if (wanted < maxTile) wanted else maxTile
        val tileWidth = tileHeight * aspect
        Column(Modifier.fillMaxSize()) {
            LazyRow(
                state = state,
                contentPadding = PaddingValues(horizontal = 22.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().height(tileHeight + 30.dp + if (labels) 18.dp else 0.dp),
            ) {
                listItemsIndexed(entry.games, key = { _, g -> g.path }) { i, g ->
                    val sel by remember(i) { derivedStateOf { vm.gridIndex == i } }
                    GameTile(
                        vm, g, selected = sel, focused = focused,
                        modifier = Modifier.width(tileWidth), aspect = aspect, grow = 1.1f,
                        onClick = { vm.tapGame(i) }, onLongClick = { vm.longPressGame(i) },
                    )
                }
            }
            if (vm.prefs.heroCard) {
                vm.selectedGame?.let {
                    HeroCard(vm, it, Modifier.weight(1f).fillMaxWidth().padding(start = 22.dp, end = 22.dp, bottom = 6.dp))
                }
            }
        }
    }
}

private fun tileAspect(vm: LibraryViewModel): Float = when {
    vm.prefs.iconStyle == "rounded" || vm.prefs.iconStyle == "circle" -> 1f
    vm.prefs.tileShape == "square" -> 1f
    vm.prefs.tileShape == "landscape" -> 1.6f
    else -> 0.72f
}

@Composable
private fun GameGrid(vm: LibraryViewModel, entry: RailEntry) {
    val tileWidth = listOf(88.dp, 112.dp, 150.dp)[vm.prefs.gridSize.coerceIn(0, 2)]
    val aspect = tileAspect(vm)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val cols = if (vm.prefs.columns > 0) vm.prefs.columns else maxOf(2, ((maxWidth - 28.dp) / (tileWidth * (aspect / 0.72f))).toInt())
        LaunchedEffect(cols) { vm.columns = cols }
        val state = remember(entry.id, cols) { LazyGridState((vm.gridIndex / cols) * cols) }
        val focused = vm.zone == Zone.Grid
        LaunchedEffect(vm.gridIndex, entry.id, cols, vm.prefs.pageMode) {
            val info = state.layoutInfo
            val first = info.visibleItemsInfo.firstOrNull()
            if (first != null && first.size.height > 0) {
                vm.rowsPerPage = ((info.viewportEndOffset - info.viewportStartOffset) / (first.size.height + 1)).coerceAtLeast(1)
            }
            if (vm.prefs.pageMode) {
                val per = vm.rowsPerPage.coerceAtLeast(1) * cols
                state.animateScrollToItem((vm.gridIndex / per) * per)
            } else {
                keepVisible(state, vm.gridIndex, cols)
            }
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(cols),
            state = state,
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            itemsIndexed(entry.games, key = { _, g -> g.path }) { i, g ->
                val sel by remember(i) { derivedStateOf { vm.gridIndex == i } }
                GameTile(
                    vm, g, selected = sel, focused = focused, aspect = aspect,
                    onClick = { vm.tapGame(i) }, onLongClick = { vm.longPressGame(i) },
                )
            }
        }
    }
}

/** Scrolls just enough to keep the selected tile on screen, without jumping. */
private suspend fun keepVisible(state: LazyGridState, index: Int, cols: Int) {
    val margin = 44f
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
    val before = state.firstVisibleItemIndex
    state.scrollToItem(row * cols)
    if (row * cols > before) {
        val after = state.layoutInfo
        val h = after.visibleItemsInfo.firstOrNull { it.index == index }?.size?.height ?: 0
        val viewport = after.viewportEndOffset - after.viewportStartOffset
        state.scrollBy(-(viewport - h - margin * 2))
    }
}

/** Big centered covers. With [coverFlow], neighbors tilt away like a record shelf. */
@Composable
private fun Carousel(vm: LibraryViewModel, entry: RailEntry, coverFlow: Boolean) {
    val density = LocalDensity.current
    val motion = LocalMotion.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val scale = listOf(0.6f, 0.72f, 0.84f)[vm.prefs.gridSize.coerceIn(0, 2)]
        val tileHeight = maxHeight * scale
        val aspect = if (coverFlow) 0.85f else tileAspect(vm)
        val tileWidth = tileHeight * aspect
        val state = remember(entry.id) { LazyListState(vm.gridIndex) }
        val focused = vm.zone == Zone.Grid
        val viewportPx = with(density) { maxWidth.toPx() }
        val tilePx = with(density) { tileWidth.toPx() }
        LaunchedEffect(vm.gridIndex, entry.id) {
            state.animateScrollToItem(vm.gridIndex, -((viewportPx - tilePx) / 2).toInt())
        }
        LazyRow(
            state = state,
            horizontalArrangement = Arrangement.spacedBy(if (coverFlow) -(tileWidth * 0.28f) else 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            contentPadding = PaddingValues(horizontal = 16.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            listItemsIndexed(entry.games, key = { _, g -> g.path }) { i, g ->
                val offset by remember(i) { derivedStateOf { (i - vm.gridIndex).coerceIn(-1, 1) } }
                val rot by animateFloatAsState(if (coverFlow) -offset * 52f else 0f, motion.spec(), label = "rot")
                Box(
                    Modifier
                        .width(tileWidth)
                        .graphicsLayer {
                            rotationY = rot
                            cameraDistance = 14f * density.density
                        },
                ) {
                    GameTile(
                        vm, g, selected = offset == 0, focused = focused, aspect = aspect,
                        grow = 1.1f, shrink = if (coverFlow) 0.82f else 0.9f,
                        onClick = { vm.tapGame(i) }, onLongClick = { vm.longPressGame(i) },
                    )
                }
            }
        }
    }
}

/** A text list on the left and the selected game's details on the right. */
@Composable
private fun ListLayout(vm: LibraryViewModel, entry: RailEntry) {
    val pal = LocalPalette.current
    val state = remember(entry.id) { LazyListState(maxOf(0, vm.gridIndex - 4)) }
    LaunchedEffect(vm.gridIndex, entry.id) {
        val visible = state.layoutInfo.visibleItemsInfo
        val first = visible.firstOrNull()?.index ?: 0
        val last = visible.lastOrNull()?.index ?: 0
        if (vm.gridIndex <= first || vm.gridIndex >= last) state.animateScrollToItem(maxOf(0, vm.gridIndex - 4))
    }
    Row(Modifier.fillMaxSize().padding(start = 14.dp, end = 14.dp, bottom = 6.dp)) {
        LazyColumn(
            state = state,
            modifier = Modifier.weight(0.42f).fillMaxHeight().clip(pal.cardCorner).background(pal.surface()),
            contentPadding = PaddingValues(6.dp),
        ) {
            listItemsIndexed(entry.games, key = { _, g -> g.path }) { i, g ->
                val on = i == vm.gridIndex
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (on && vm.zone == Zone.Grid) pal.accent.copy(alpha = 0.25f) else Color.Transparent)
                        .clickable { vm.tapGame(i) }
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        g.title, color = if (on) pal.text else pal.text.copy(alpha = 0.78f), fontSize = 14.sp,
                        fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                    )
                    Badges(vm, g, small = true)
                }
            }
        }
        Spacer(Modifier.width(12.dp))
        val game = vm.selectedGame
        Column(Modifier.weight(0.58f).fillMaxHeight()) {
            if (game != null) {
                Row(Modifier.weight(0.5f).fillMaxWidth()) {
                    Box(Modifier.fillMaxHeight().aspectRatio(0.72f)) {
                        GameTile(vm, game, selected = false, focused = false, aspect = 0.72f, onClick = { vm.launch(game) }, onLongClick = {})
                    }
                    Spacer(Modifier.width(10.dp))
                    AsyncImage(
                        vm.heroModel(game), null, contentScale = ContentScale.Crop,
                        modifier = Modifier.weight(1f).fillMaxHeight().clip(pal.cardCorner),
                    )
                }
                Spacer(Modifier.height(8.dp))
                HeroCard(vm, game, Modifier.weight(0.5f).fillMaxWidth(), compact = true)
            }
        }
    }
}

// ======================= hero card =======================

@Composable
private fun HeroCard(vm: LibraryViewModel, game: Game, modifier: Modifier, compact: Boolean = false) {
    val pal = LocalPalette.current
    val motion = LocalMotion.current
    AnimatedContent(
        targetState = game,
        transitionSpec = { fadeIn(tween(motion.ms(220))) togetherWith fadeOut(tween(motion.ms(120))) },
        contentKey = { it.path },
        label = "hero",
        modifier = modifier,
    ) { g ->
        Row(Modifier.fillMaxSize().clip(pal.cardCorner).background(pal.surface()).padding(horizontal = 16.dp, vertical = 12.dp)) {
            Column(Modifier.weight(1f).fillMaxHeight()) {
                Text(
                    g.title, color = pal.accent, fontSize = if (compact) 17.sp else 20.sp, fontWeight = FontWeight.ExtraBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    subtitle(vm, g, withCount = false),
                    color = pal.text, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                val rating = g.meta.rating
                if (rating > 0f || g.meta.players.isNotEmpty()) {
                    val stars = (rating * 5).toInt().coerceIn(0, 5)
                    Text(
                        buildString {
                            if (rating > 0f) append("★".repeat(stars) + "☆".repeat(5 - stars))
                            if (g.meta.players.isNotEmpty()) append("   ${g.meta.players} player(s)")
                        },
                        color = pal.dim, fontSize = 11.sp, maxLines = 1,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    g.meta.desc.ifEmpty {
                        when {
                            g.isApp -> "Android app · ${g.appPackage}"
                            g.isSteam -> "Steam game"
                            else -> "No description yet. #1skids frontend reads descriptions from ES-DE gamelists and Pegasus metadata files."
                        }
                    },
                    color = pal.text.copy(alpha = 0.85f), fontSize = 12.sp, lineHeight = 16.sp,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
                )
            }
            val video = g.meta.video
            val marquee = g.meta.marquee
            if (video != null && vm.prefs.videos && !vm.prefs.lowPower && !compact) {
                Spacer(Modifier.width(14.dp))
                VideoPreview(video, vm.prefs.videoSound, Modifier.fillMaxHeight().aspectRatio(4f / 3f).clip(pal.corner))
            } else if (marquee != null) {
                Spacer(Modifier.width(14.dp))
                AsyncImage(File(marquee), null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxHeight(0.5f).widthIn(max = 160.dp))
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun VideoPreview(path: String, sound: Boolean, modifier: Modifier) {
    val ctx = LocalContext.current
    var show by remember(path) { mutableStateOf(false) }
    LaunchedEffect(path) {
        delay(1400)
        show = true
    }
    if (!show) return
    val player = remember(path) {
        ExoPlayer.Builder(ctx).build().apply {
            setMediaItem(MediaItem.fromUri(Uri.fromFile(File(path))))
            repeatMode = Player.REPEAT_MODE_ALL
            volume = if (sound) 1f else 0f
            prepare()
            playWhenReady = true
        }
    }
    DisposableEffect(player) { onDispose { player.release() } }
    AndroidView(
        factory = { c ->
            PlayerView(c).apply {
                useController = false
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                this.player = player
            }
        },
        modifier = modifier,
    )
}

// ======================= tiles =======================

@kotlin.OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GameTile(
    vm: LibraryViewModel,
    game: Game,
    selected: Boolean,
    focused: Boolean,
    modifier: Modifier = Modifier,
    aspect: Float = 0.72f,
    grow: Float = 1.07f,
    shrink: Float = 1f,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val pal = LocalPalette.current
    val motion = LocalMotion.current
    val prefs = vm.prefs
    val lit = selected && focused
    val scale by animateFloatAsState(if (lit) grow else shrink, motion.spec(), label = "tileScale")
    val shape: Shape = when (prefs.iconStyle) {
        "circle" -> CircleShape
        "rounded" -> RoundedCornerShape(24)
        else -> pal.corner
    }
    val thickness = prefs.highlight.coerceIn(1, 5).dp
    val model = vm.artModel(game)
    var loaded by remember(model) { mutableStateOf(false) }
    val outline = lit && (prefs.cursor == "outline" || prefs.cursor == "glow")
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(aspect)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .then(
                    if (lit && prefs.cursor == "glow" && !prefs.lowPower)
                        Modifier.shadow(16.dp, shape, ambientColor = pal.accent, spotColor = pal.accent)
                    else if (!prefs.lowPower) Modifier.shadow(4.dp, shape)
                    else Modifier
                )
                .clip(shape)
                .background(pal.tile)
                .combinedClickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClick,
                    onLongClick = onLongClick,
                ),
        ) {
            if (!loaded) TitleCard(game, vm.platformName(game))
            if (model != null) {
                val fill = prefs.artFill || prefs.iconStyle != "box"
                AsyncImage(
                    model = model,
                    contentDescription = game.title,
                    contentScale = if (fill) ContentScale.Crop else ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().padding(if (fill) 0.dp else 3.dp),
                    onSuccess = { loaded = true },
                    onError = {
                        loaded = false
                        vm.artFailed(game)
                    },
                )
            }
            Box(Modifier.align(Alignment.TopEnd).padding(5.dp)) { Badges(vm, game, small = false) }
            if (outline) CursorOutline(shape, thickness, breathing = motion.breathing)
            else if (selected && !focused) Box(Modifier.matchParentSize().border(1.dp, pal.dim, shape))
        }
        if (lit && prefs.cursor == "underline") {
            Spacer(Modifier.height(5.dp))
            Box(Modifier.fillMaxWidth(0.6f).height(thickness + 1.dp).clip(RoundedCornerShape(50)).background(pal.accent))
        }
        val showLabel = prefs.labels == "all" || (prefs.labels == "selected" && selected)
        if (showLabel) {
            Text(
                game.title, color = if (selected) pal.text else pal.dim, fontSize = 11.sp, maxLines = 1,
                overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 5.dp),
            )
        }
    }
}

/**
 * The selection outline. Only the selected tile has one, and the breathing glow is read while
 * drawing, so it never makes the tile (or the grid) recompose.
 */
@Composable
private fun androidx.compose.foundation.layout.BoxScope.CursorOutline(shape: Shape, thickness: androidx.compose.ui.unit.Dp, breathing: Boolean) {
    val pal = LocalPalette.current
    val alpha = if (breathing) {
        rememberInfiniteTransition(label = "breath").animateFloat(
            initialValue = 0.5f, targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(1100), RepeatMode.Reverse), label = "pulse",
        )
    } else null
    Box(
        Modifier.matchParentSize().drawWithContent {
            val a = alpha?.value ?: 1f
            val outlineShape = shape.createOutline(size, layoutDirection, this)
            val w = thickness.toPx()
            drawOutline(outlineShape, pal.accent.copy(alpha = a), style = Stroke(width = w * 2))
        }
    )
}

/** Small markers: favorite, completed, not working, every achievement earned. */
@Composable
private fun Badges(vm: LibraryViewModel, game: Game, small: Boolean) {
    val pal = LocalPalette.current
    val icons = buildList {
        if (game.path in vm.favorites) add(Icons.Filled.Star)
        if (game.path in vm.completed) add(Icons.Filled.CheckCircle)
        if (game.path in vm.broken) add(Icons.Filled.Warning)
        vm.raProgress(game)?.takeIf { it.possible > 0 && it.achieved == it.possible }?.let { add(Icons.Filled.ThumbUp) }
    }
    if (icons.isEmpty()) return
    Row(
        (if (small) Modifier.padding(start = 6.dp) else Modifier
            .clip(RoundedCornerShape(50))
            .background(Color(0xB3000000))
            .padding(horizontal = 4.dp, vertical = 2.dp)),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        icons.forEach { Icon(it, null, tint = pal.accent, modifier = Modifier.size(if (small) 12.dp else 13.dp)) }
    }
}

/** Shown when a game has no art. */
@Composable
private fun TitleCard(game: Game, systemName: String) {
    val pal = LocalPalette.current
    val top = if (pal.light) Color(0xFFE8E8EE) else Color(0xFF1C1C24)
    val bottom = if (pal.light) Color(0xFFD6D6DE) else Color(0xFF0C0C10)
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(top, bottom))).padding(8.dp)) {
        Text(
            game.title, color = pal.text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
            maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.align(Alignment.Center),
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
            Text(body, color = pal.dim, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 460.dp))
        }
    }
}

// ======================= hints =======================

@Composable
private fun HintBar(vm: LibraryViewModel) {
    val confirm = if (vm.prefs.swapAB) "B" else "A"
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Hint(confirm, "Play")
        Hint("X", "Favorite")
        Hint("Y", "Options")
        Hint("L3", "Search")
        Spacer(Modifier.weight(1f))
        Hint("SELECT", "Quick")
        Hint("START", "Menu")
    }
}

/** A controller button: round for A/B/X/Y, a pill for the rest. */
@Composable
fun ButtonChip(label: String) {
    val pal = LocalPalette.current
    val round = label.length == 1
    Box(
        Modifier
            .then(if (round) Modifier.size(17.dp) else Modifier.height(17.dp))
            .clip(if (round) CircleShape else RoundedCornerShape(50))
            .background(pal.text.copy(alpha = 0.14f))
            .border(1.dp, pal.text.copy(alpha = 0.35f), if (round) CircleShape else RoundedCornerShape(50))
            .padding(horizontal = if (round) 0.dp else 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = pal.text, fontSize = if (round) 10.sp else 8.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun Hint(button: String, label: String) {
    val pal = LocalPalette.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        ButtonChip(button)
        Spacer(Modifier.width(5.dp))
        Text(label, color = pal.dim, fontSize = 11.sp, maxLines = 1)
    }
}
