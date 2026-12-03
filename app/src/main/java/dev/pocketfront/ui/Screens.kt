package dev.pocketfront.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.pocketfront.LibraryViewModel
import dev.pocketfront.Screen
import dev.pocketfront.SettingRow

@Composable
fun PocketFrontApp(vm: LibraryViewModel) {
    val pal = remember(vm.prefs) { paletteFor(vm.prefs) }
    val scheme = if (pal.light) {
        lightColorScheme(background = pal.bg, surface = pal.panel, primary = pal.accent)
    } else {
        darkColorScheme(background = pal.bg, surface = pal.panel, primary = pal.accent)
    }
    MaterialTheme(colorScheme = scheme) {
        CompositionLocalProvider(LocalPalette provides pal) {
            Box(Modifier.fillMaxSize().background(pal.bg)) {
                when (vm.screen) {
                    Screen.Setup -> SetupScreen(vm)
                    Screen.Main -> MainScreen(vm)
                    Screen.Settings -> SettingsScreen(vm)
                }
                if (vm.menuOpen) GameMenu(vm)
                val msg = vm.message
                if (msg != null) {
                    Box(
                        Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 44.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(if (pal.light) Color(0xF0222228) else Color(0xF0202028))
                            .padding(horizontal = 18.dp, vertical = 10.dp)
                    ) {
                        Text(msg, color = Color(0xFFF2F2F5), fontSize = 14.sp)
                    }
                }
            }
        }
    }
}

@Composable
fun SetupScreen(vm: LibraryViewModel) {
    val pal = LocalPalette.current
    val confirm = if (vm.prefs.swapAB) "B" else "A"
    Column(
        Modifier.fillMaxSize().padding(horizontal = 40.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text("POCKET FRONT", color = pal.accent, fontSize = 13.sp, letterSpacing = 3.sp, fontWeight = FontWeight.Bold)
        Text("Setup · step ${vm.setupStep + 1} of 2", color = pal.dim, fontSize = 11.sp)
        Spacer(Modifier.height(14.dp))
        if (vm.setupStep == 0) {
            Text(
                "Pocket Front needs storage access to find your games.",
                color = pal.text, fontSize = 18.sp, textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 480.dp),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "On the next screen, turn on \"Allow access to manage all files\", then press Back. " +
                    "Emulators also get the game file this way, so they can open it.",
                color = pal.dim, fontSize = 13.sp, textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 480.dp),
            )
            Spacer(Modifier.height(22.dp))
            PillButton("$confirm  Grant storage access") { vm.requestStorage() }
        } else {
            Text("Where are your games?", color = pal.text, fontSize = 18.sp)
            Spacer(Modifier.height(4.dp))
            Text(
                if (vm.rootCandidates.isEmpty()) {
                    "No ROM folder found yet. Make a folder named ROMs on your SD card or internal storage, " +
                        "with one folder per system inside (snes, gba, psx…), then choose Look again."
                } else {
                    "Pick the folder that holds your system folders (snes, gba, psx…)."
                },
                color = pal.dim, fontSize = 13.sp, textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 480.dp),
            )
            Spacer(Modifier.height(14.dp))
            Column(Modifier.widthIn(max = 480.dp)) {
                vm.setupOptions.forEachIndexed { i, option ->
                    OptionRow(option, "", selected = i == vm.setupIndex) { vm.chooseSetupOption(i) }
                }
            }
        }
    }
}

@Composable
private fun PillButton(label: String, onClick: () -> Unit) {
    val pal = LocalPalette.current
    Box(
        Modifier
            .clip(RoundedCornerShape(24.dp))
            .background(pal.accent)
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 12.dp)
    ) {
        Text(label, color = pal.onAccent, fontWeight = FontWeight.Bold, fontSize = 15.sp)
    }
}

@Composable
private fun OptionRow(label: String, value: String, selected: Boolean, onClick: () -> Unit) {
    val pal = LocalPalette.current
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) pal.accent.copy(alpha = 0.18f) else pal.panel)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = pal.text, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (value.isNotEmpty()) {
            Text(
                value,
                color = if (selected) pal.accent else pal.dim,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 16.dp).widthIn(max = 380.dp),
            )
        }
    }
}

/** A scrolling list of setting rows, used by Settings and the game menu. */
@Composable
private fun RowList(rows: List<SettingRow>, selected: Int, modifier: Modifier, onTap: (Int) -> Unit) {
    val pal = LocalPalette.current
    val state = rememberLazyListState()
    LaunchedEffect(selected) { state.animateScrollToItem(maxOf(0, selected - 3)) }
    LazyColumn(state = state, modifier = modifier) {
        itemsIndexed(rows) { i, row ->
            when {
                row.header -> Text(
                    row.label.uppercase(),
                    color = pal.accent,
                    fontSize = 11.sp,
                    letterSpacing = 2.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 16.dp, bottom = 6.dp, start = 12.dp),
                )
                row.change == null -> Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 7.dp)) {
                    Text(row.label, color = pal.dim, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    Text(
                        row.value, color = pal.text, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.End, modifier = Modifier.padding(start = 16.dp).widthIn(max = 420.dp),
                    )
                }
                else -> {
                    val isSel = i == selected
                    OptionRow(
                        row.label,
                        if (isSel && row.value.isNotEmpty()) "‹  ${row.value}  ›" else row.value,
                        selected = isSel,
                    ) { onTap(i) }
                }
            }
        }
    }
}

@Composable
fun SettingsScreen(vm: LibraryViewModel) {
    val pal = LocalPalette.current
    Column(Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Settings", color = pal.text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            Text(
                "Back",
                color = pal.dim,
                fontSize = 13.sp,
                modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { vm.closeSettings() }.padding(8.dp),
            )
        }
        Text("D-pad to move · A or ← → to change · L2/R2 to jump · B to go back", color = pal.dim, fontSize = 12.sp)
        Spacer(Modifier.height(6.dp))
        RowList(vm.settingsRows, vm.settingsIndex, Modifier.weight(1f)) { vm.tapSetting(it) }
    }
}

@Composable
fun GameMenu(vm: LibraryViewModel) {
    val pal = LocalPalette.current
    val game = vm.selectedGame ?: return
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xB3000000))
            .clickable { vm.closeMenu() },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .width(520.dp)
                .fillMaxHeight(0.86f)
                .clip(RoundedCornerShape(16.dp))
                .background(pal.bg)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .padding(18.dp)
        ) {
            Text(game.title, color = pal.text, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(vm.platformById[game.platformId]?.name ?: "", color = pal.dim, fontSize = 12.sp)
            Spacer(Modifier.height(8.dp))
            RowList(vm.menuRows, vm.menuIndex, Modifier.weight(1f)) { vm.tapMenu(it) }
            Text("B to close", color = pal.dim, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
        }
    }
}
