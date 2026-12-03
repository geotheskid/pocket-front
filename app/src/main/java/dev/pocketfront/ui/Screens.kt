package dev.pocketfront.ui

import android.graphics.drawable.BitmapDrawable
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import dev.pocketfront.KeyRows
import dev.pocketfront.LibraryViewModel
import dev.pocketfront.Overlay
import dev.pocketfront.Screen
import dev.pocketfront.SettingRow
import dev.pocketfront.SettingsTabs
import dev.pocketfront.closeOverlay
import dev.pocketfront.closeSettings
import dev.pocketfront.liveResults
import dev.pocketfront.onSelectionChanged
import dev.pocketfront.overlayRows
import dev.pocketfront.overlayTitle
import dev.pocketfront.pressKey
import dev.pocketfront.selectTab
import dev.pocketfront.settingsRows
import dev.pocketfront.tapOverlay
import dev.pocketfront.tapSetting
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
fun PocketFrontApp(vm: LibraryViewModel) {
    val prefs = vm.prefs
    val pal = remember(prefs, vm.dynamicAccent) { paletteFor(prefs, vm.dynamicAccent) }
    val motion = remember(prefs) { motionFor(prefs) }
    val density = LocalDensity.current
    val scale = listOf(0.88f, 1f, 1.15f)[prefs.fontScale.coerceIn(0, 2)]
    // Lay the screen out at a fixed width (like a console UI), so it looks the same whatever
    // display size Android is set to, and nothing runs off the edge or overlaps.
    val ctx = LocalContext.current
    val widthPx = maxOf(ctx.resources.displayMetrics.widthPixels, ctx.resources.displayMetrics.heightPixels)
    val virtualWidth = listOf(800f, 720f, 640f)[prefs.uiScale.coerceIn(0, 2)]
    val uiDensity = (widthPx / virtualWidth).coerceAtLeast(1f)
    val scheme = if (pal.light) lightColorScheme(background = pal.bg, surface = pal.panel, primary = pal.accent)
    else darkColorScheme(background = pal.bg, surface = pal.panel, primary = pal.accent)

    AccentFromArt(vm)
    val selected = vm.selectedGame
    LaunchedEffect(selected?.path) {
        delay(500)
        vm.onSelectionChanged(selected)
    }

    MaterialTheme(colorScheme = scheme) {
        CompositionLocalProvider(
            LocalPalette provides pal,
            LocalMotion provides motion,
            LocalDensity provides Density(uiDensity, density.fontScale * scale),
        ) {
            Box(Modifier.fillMaxSize().background(pal.bg)) {
                when (vm.screen) {
                    Screen.Setup -> SetupScreen(vm)
                    Screen.Main -> MainScreen(vm)
                    Screen.Settings -> SettingsScreen(vm)
                }
                OverlayLayer(vm)
                KeyboardLayer(vm)
                LaunchLayer(vm)
                ScreensaverLayer(vm)
                Toast(vm)
            }
        }
    }
}

/** Takes the accent color from the selected game's art, and keeps the stick lights in step. */
@Composable
private fun AccentFromArt(vm: LibraryViewModel) {
    val ctx = LocalContext.current
    val game = vm.selectedGame
    LaunchedEffect(game?.path, vm.prefs.accentFromArt, vm.prefs.ledMode) {
        val wantAccent = vm.prefs.accentFromArt && !vm.prefs.lowPower
        val wantLed = vm.prefs.ledMode == "game"
        if (vm.prefs.ledMode == "platform") vm.applyLeds()
        if (game == null || (!wantAccent && !wantLed)) return@LaunchedEffect
        delay(180)
        val model = vm.artModel(game) ?: return@LaunchedEffect
        val result = ctx.imageLoader.execute(ImageRequest.Builder(ctx).data(model).allowHardware(false).size(96).build())
        val bmp = (result.drawable as? BitmapDrawable)?.bitmap ?: return@LaunchedEffect
        val p = withContext(Dispatchers.Default) { androidx.palette.graphics.Palette.from(bmp).generate() }
        val sw = p.vibrantSwatch ?: p.lightVibrantSwatch ?: p.dominantSwatch ?: return@LaunchedEffect
        vm.dynamicAccent = (sw.rgb.toLong() and 0xFFFFFFL) or 0xFF000000L
        if (wantLed) vm.applyLeds()
    }
}

@Composable
private fun Toast(vm: LibraryViewModel) {
    val msg = vm.message
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        AnimatedVisibility(
            visible = msg != null,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut(),
        ) {
            Text(
                msg ?: "", color = Color(0xFFF2F2F5), fontSize = 14.sp,
                modifier = Modifier
                    .padding(bottom = 44.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color(0xF0202028))
                    .padding(horizontal = 18.dp, vertical = 10.dp),
            )
        }
    }
}

// ======================= first-run setup =======================

@Composable
fun SetupScreen(vm: LibraryViewModel) {
    val pal = LocalPalette.current
    val confirm = if (vm.prefs.swapAB) "B" else "A"
    val back = if (vm.prefs.swapAB) "A" else "B"
    val steps = vm.permSteps
    vm.tick // re-read permission state when it changes
    Box(Modifier.fillMaxSize().background(pal.bg)) {
        Box(
            Modifier.fillMaxSize().background(
                androidx.compose.ui.graphics.Brush.radialGradient(listOf(pal.accent.copy(alpha = 0.22f), Color.Transparent))
            )
        )
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 40.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text("#1SKIDS FRONTEND", color = pal.accent, fontSize = 13.sp, letterSpacing = 3.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            // Progress dots: one per permission, then the ROM folder.
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (0..steps.size).forEach { i ->
                    val done = i < steps.size && steps[i].granted(vm.ctx)
                    Box(
                        Modifier.size(if (i == vm.setupStep) 12.dp else 9.dp).clip(CircleShape).background(
                            when {
                                i == vm.setupStep -> pal.accent
                                done -> pal.accent.copy(alpha = 0.5f)
                                else -> pal.dim.copy(alpha = 0.4f)
                            }
                        )
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            val step = steps.getOrNull(vm.setupStep)
            if (step != null) {
                Text("Permission ${vm.setupStep + 1} of ${steps.size}", color = pal.dim, fontSize = 12.sp)
                Spacer(Modifier.height(4.dp))
                Text(step.title, color = pal.text, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Text(
                    step.why, color = pal.text.copy(alpha = 0.85f), fontSize = 15.sp, textAlign = TextAlign.Center,
                    modifier = Modifier.widthIn(max = 500.dp),
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "Android opens its settings page. Switch #1skids frontend on there, then press Back to come straight back here.",
                    color = pal.dim, fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 500.dp),
                )
                Spacer(Modifier.height(20.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Pill("$confirm  Allow", primary = true) { vm.grantCurrent() }
                    if (vm.pserver) Pill("Y  Allow everything at once", primary = false) { vm.grantAllAutomatically() }
                    if (!step.required) Pill("$back  Skip", primary = false) { vm.skipCurrent() }
                }
                Spacer(Modifier.height(12.dp))
                Text("${vm.grantedCount} of ${steps.size} allowed", color = pal.dim, fontSize = 11.sp)
            } else {
                Text("Where are your games?", color = pal.text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text(
                    if (vm.rootCandidates.isEmpty()) {
                        "No ROM folder found yet. Make a folder named ROMs on your SD card or internal storage, " +
                            "with one folder per system inside (snes, gba, psx…), then choose Look again."
                    } else {
                        "Pick the folder that holds your system folders (snes, gba, psx…). You can add more later."
                    },
                    color = pal.dim, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 500.dp),
                )
                Spacer(Modifier.height(14.dp))
                Column(Modifier.widthIn(max = 500.dp)) {
                    vm.setupOptions.forEachIndexed { i, option ->
                        OptionRow(option, "", selected = i == vm.setupIndex) { vm.chooseSetupOption(i) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Pill(label: String, primary: Boolean, onClick: () -> Unit) {
    val pal = LocalPalette.current
    Text(
        label,
        color = if (primary) pal.onAccent else pal.text,
        fontWeight = FontWeight.Bold,
        fontSize = 14.sp,
        modifier = Modifier
            .clip(RoundedCornerShape(24.dp))
            .background(if (primary) pal.accent else pal.surface())
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 11.dp),
    )
}

// ======================= shared rows =======================

@Composable
private fun OptionRow(label: String, value: String, selected: Boolean, onClick: () -> Unit) {
    val pal = LocalPalette.current
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) pal.accent.copy(alpha = 0.2f) else pal.surface())
            .then(if (selected) Modifier.border(1.dp, pal.accent.copy(alpha = 0.6f), RoundedCornerShape(10.dp)) else Modifier)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = pal.text, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (value.isNotEmpty()) {
            Text(
                value, color = if (selected) pal.accent else pal.dim, fontSize = 13.sp, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 16.dp).widthIn(max = 380.dp),
            )
        }
    }
}

/** A scrolling list of rows, used by Settings and every menu. */
@Composable
private fun RowList(rows: List<SettingRow>, selected: Int, modifier: Modifier, onTap: (Int) -> Unit) {
    val pal = LocalPalette.current
    val state = rememberLazyListState()
    LaunchedEffect(selected) { state.animateScrollToItem(maxOf(0, selected - 3)) }
    LazyColumn(state = state, modifier = modifier) {
        itemsIndexed(rows) { i, row ->
            when {
                row.header -> Text(
                    row.label.uppercase(), color = pal.accent, fontSize = 11.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 16.dp, bottom = 6.dp, start = 12.dp),
                )
                row.change == null -> Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 7.dp)) {
                    Text(row.label, color = pal.dim, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    if (row.value.isNotEmpty()) {
                        Text(
                            row.value, color = pal.text, fontSize = 13.sp, maxLines = 6, overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.End, modifier = Modifier.padding(start = 16.dp).widthIn(max = 460.dp),
                        )
                    }
                }
                else -> {
                    val isSel = i == selected
                    OptionRow(row.label, if (isSel && row.value.isNotEmpty()) "‹  ${row.value}  ›" else row.value, isSel) { onTap(i) }
                }
            }
        }
    }
}

// ======================= settings =======================

@Composable
fun SettingsScreen(vm: LibraryViewModel) {
    val pal = LocalPalette.current
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxSize().background(
                androidx.compose.ui.graphics.Brush.linearGradient(listOf(pal.accent.copy(alpha = 0.16f), pal.bg, pal.bg))
            )
        )
        Column(Modifier.fillMaxSize().padding(horizontal = 26.dp, vertical = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Settings", color = pal.text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                Text(
                    "Back", color = pal.dim, fontSize = 13.sp,
                    modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { vm.closeSettings() }.padding(8.dp),
                )
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                ButtonChip("L1")
                Spacer(Modifier.width(8.dp))
                LazyRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    itemsIndexed(SettingsTabs) { i, t ->
                        val on = i == vm.settingsTab
                        Text(
                            t, color = if (on) pal.onAccent else pal.text, fontSize = 13.sp,
                            fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (on) pal.accent else pal.surface())
                                .clickable { vm.selectTab(i) }
                                .padding(horizontal = 14.dp, vertical = 6.dp),
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                ButtonChip("R1")
            }
            Spacer(Modifier.height(4.dp))
            Text("D-pad to move · A or ← → to change · L2/R2 to jump · B to go back", color = pal.dim, fontSize = 11.sp)
            RowList(vm.settingsRows, vm.settingsIndex, Modifier.weight(1f)) { vm.tapSetting(it) }
        }
    }
}

// ======================= overlays =======================

@Composable
private fun OverlayLayer(vm: LibraryViewModel) {
    val pal = LocalPalette.current
    val motion = LocalMotion.current
    val o = vm.overlay
    AnimatedVisibility(visible = o != Overlay.None, enter = fadeIn(tween(motion.ms(160))), exit = fadeOut(tween(motion.ms(140)))) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color(0x99000000))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { vm.closeOverlay() },
        )
    }
    // Side panels slide in from their edge, menus pop in the middle.
    val side = o == Overlay.Quick || o == Overlay.Start
    Box(Modifier.fillMaxSize(), contentAlignment = if (o == Overlay.Quick) Alignment.CenterEnd else if (o == Overlay.Start) Alignment.CenterStart else Alignment.Center) {
        AnimatedVisibility(
            visible = o != Overlay.None,
            enter = if (side) slideInHorizontally(tween(motion.ms(220))) { if (o == Overlay.Quick) it else -it } + fadeIn()
            else scaleIn(tween(motion.ms(200)), initialScale = 0.92f) + fadeIn(),
            exit = fadeOut(tween(motion.ms(120))) + if (side) slideOutHorizontally { if (o == Overlay.Quick) it / 2 else -it / 2 } else slideOutVertically { it / 8 },
        ) {
            Column(
                Modifier
                    .then(if (side) Modifier.width(340.dp).fillMaxHeight().padding(10.dp) else Modifier.fillMaxWidth(0.8f).widthIn(max = 600.dp).fillMaxHeight(0.88f))
                    .clip(pal.cardCorner)
                    .background(if (pal.glass) pal.panel.copy(alpha = 0.92f) else pal.panel)
                    .border(1.dp, pal.text.copy(alpha = 0.08f), pal.cardCorner)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                    .padding(16.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        vm.overlayTitle, color = pal.text, fontSize = 19.sp, fontWeight = FontWeight.Bold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                    )
                    if (o == Overlay.Profile) vm.raProfile?.let { AsyncImage(it.avatar, null, Modifier.size(34.dp).clip(CircleShape)) }
                }
                Spacer(Modifier.height(8.dp))
                RowList(vm.overlayRows, vm.overlayIndex, Modifier.weight(1f)) { vm.tapOverlay(it) }
                Text("B to close", color = pal.dim, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
            }
        }
    }
}

// ======================= on-screen keyboard =======================

@Composable
private fun KeyboardLayer(vm: LibraryViewModel) {
    val pal = LocalPalette.current
    val motion = LocalMotion.current
    val kb = vm.keyboard
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        AnimatedVisibility(
            visible = kb != null,
            enter = slideInVertically(tween(motion.ms(220))) { it } + fadeIn(),
            exit = slideOutVertically(tween(motion.ms(160))) { it } + fadeOut(),
        ) {
            val state = kb ?: return@AnimatedVisibility
            Column(
                Modifier
                    .widthIn(max = 620.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                    .background(pal.panel.copy(alpha = 0.97f))
                    .border(1.dp, pal.text.copy(alpha = 0.08f), RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
                Text(state.title, color = pal.dim, fontSize = 12.sp)
                Text(
                    (if (state.secret) "•".repeat(state.text.length) else state.text) + "▏",
                    color = pal.text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                val results = vm.liveResults
                if (results.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        itemsIndexed(results) { _, g ->
                            Column(Modifier.width(52.dp)) {
                                AsyncImage(
                                    vm.artModel(g), null, contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxWidth().aspectRatio(0.72f).clip(pal.corner).background(pal.tile),
                                )
                                Text(g.title, color = pal.dim, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                KeyRows.forEachIndexed { r, row ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        row.forEachIndexed { c, key ->
                            val sel = r == vm.kbRow && c == vm.kbCol
                            val label = when {
                                key.length == 1 && vm.kbShift -> key.uppercase()
                                key == "Shift" && vm.kbShift -> "SHIFT"
                                else -> key
                            }
                            Text(
                                label,
                                color = if (sel) pal.onAccent else pal.text,
                                fontSize = if (key.length > 1) 12.sp else 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                modifier = Modifier
                                    .weight(if (key == "Space") 2f else 1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (sel) pal.accent else pal.tile)
                                    .clickable { vm.pressKey(r, c) }
                                    .padding(vertical = 6.dp),
                            )
                        }
                    }
                }
                Text(
                    "A type · B delete · X space · Y shift · START done", color = pal.dim, fontSize = 11.sp,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

// ======================= launch screen =======================

@Composable
private fun LaunchLayer(vm: LibraryViewModel) {
    val pal = LocalPalette.current
    val motion = LocalMotion.current
    val game = vm.launching
    AnimatedVisibility(visible = game != null, enter = fadeIn(tween(motion.ms(200))), exit = fadeOut(tween(motion.ms(400)))) {
        val g = game ?: return@AnimatedVisibility
        Box(Modifier.fillMaxSize().background(pal.bg)) {
            AsyncImage(vm.heroModel(g), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().blur(24.dp))
            Box(Modifier.fillMaxSize().background(Color(0xAA000000)))
            Row(Modifier.fillMaxSize().padding(48.dp), verticalAlignment = Alignment.CenterVertically) {
                AsyncImage(
                    vm.artModel(g), null, contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxHeight(0.8f).aspectRatio(0.72f).clip(pal.corner),
                )
                Spacer(Modifier.width(28.dp))
                Column {
                    Text("STARTING", color = pal.accent, fontSize = 13.sp, letterSpacing = 3.sp, fontWeight = FontWeight.Bold)
                    Text(g.title, color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2)
                    Text(
                        vm.platformName(g) + (vm.playerFor(g)?.let { "  ·  ${it.name}" } ?: ""),
                        color = Color(0xFFD0D0D8), fontSize = 14.sp,
                    )
                }
            }
        }
    }
}

// ======================= screensaver =======================

@Composable
private fun ScreensaverLayer(vm: LibraryViewModel) {
    val motion = LocalMotion.current
    AnimatedVisibility(visible = vm.screensaverOn, enter = fadeIn(tween(1200)), exit = fadeOut(tween(motion.ms(200)))) {
        when (vm.prefs.screensaver) {
            "dim" -> Box(Modifier.fillMaxSize().background(Color(0xCC000000)))
            "black" -> Box(Modifier.fillMaxSize().background(Color.Black))
            else -> Slideshow(vm)
        }
    }
}

@Composable
private fun Slideshow(vm: LibraryViewModel) {
    val games = remember(vm.allGames.size) { vm.allGames.shuffled().take(60) }
    var index by remember { mutableStateOf(0) }
    LaunchedEffect(games) {
        while (games.isNotEmpty()) {
            delay(7000)
            index = (index + 1) % games.size
        }
    }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        val g = games.getOrNull(index) ?: return@Box
        Crossfade(targetState = g, animationSpec = tween(1500), label = "slide") { game ->
            Box(Modifier.fillMaxSize()) {
                AsyncImage(vm.heroModel(game), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                Box(
                    Modifier.fillMaxSize().background(
                        androidx.compose.ui.graphics.Brush.verticalGradient(0.6f to Color.Transparent, 1f to Color(0xDD000000))
                    )
                )
                Column(Modifier.align(Alignment.BottomStart).padding(32.dp)) {
                    Text(game.title, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                    Text(vm.platformName(game), color = Color(0xFFCCCCCC), fontSize = 14.sp)
                }
            }
        }
    }
}
