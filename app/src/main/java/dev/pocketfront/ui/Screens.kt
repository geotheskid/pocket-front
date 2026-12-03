package dev.pocketfront.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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

/** True-black palette for the RP5's AMOLED screen. */
object PF {
    val Bg = Color(0xFF000000)
    val Panel = Color(0xFF09090C)
    val Tile = Color(0xFF15151A)
    val Text = Color(0xFFF2F2F5)
    val Dim = Color(0xFF8B8B97)
    val Accent = Color(0xFF5EE6C8)
}

@Composable
fun PocketFrontApp(vm: LibraryViewModel) {
    MaterialTheme(colorScheme = darkColorScheme(background = PF.Bg, surface = PF.Panel, primary = PF.Accent)) {
        Box(Modifier.fillMaxSize().background(PF.Bg)) {
            when (vm.screen) {
                Screen.Setup -> SetupScreen(vm)
                Screen.Main -> MainScreen(vm)
                Screen.Settings -> SettingsScreen(vm)
            }
            val msg = vm.message
            if (msg != null) {
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 44.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color(0xF0202028))
                        .padding(horizontal = 18.dp, vertical = 10.dp)
                ) {
                    Text(msg, color = PF.Text, fontSize = 14.sp)
                }
            }
        }
    }
}

@Composable
fun SetupScreen(vm: LibraryViewModel) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text("POCKET FRONT", color = PF.Accent, fontSize = 13.sp, letterSpacing = 3.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(14.dp))
        Text(
            "To find your games, Pocket Front needs permission to read your storage.",
            color = PF.Text,
            fontSize = 18.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 460.dp),
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "On the next screen, turn on \"Allow access to manage all files\", then press Back.",
            color = PF.Dim,
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 460.dp),
        )
        Spacer(Modifier.height(22.dp))
        Box(
            Modifier
                .clip(RoundedCornerShape(24.dp))
                .background(PF.Accent)
                .clickable { vm.requestPermission() }
                .padding(horizontal = 24.dp, vertical = 12.dp)
        ) {
            Text(
                "${if (vm.swapAB) "B" else "A"}  Grant access",
                color = Color.Black,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
            )
        }
    }
}

@Composable
fun SettingsScreen(vm: LibraryViewModel) {
    val rows = vm.settingsRows
    val state = rememberLazyListState()
    LaunchedEffect(vm.settingsIndex) {
        state.animateScrollToItem(maxOf(0, vm.settingsIndex - 3))
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Settings", color = PF.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            Text(
                "Back",
                color = PF.Dim,
                fontSize = 13.sp,
                modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { vm.closeSettings() }.padding(8.dp),
            )
        }
        Text("D-pad to move · A or → to change · B to go back", color = PF.Dim, fontSize = 12.sp)
        Spacer(Modifier.height(8.dp))
        LazyColumn(state = state, modifier = Modifier.weight(1f)) {
            itemsIndexed(rows) { i, row ->
                if (row.header) {
                    Text(
                        row.label.uppercase(),
                        color = PF.Accent,
                        fontSize = 11.sp,
                        letterSpacing = 2.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 16.dp, bottom = 6.dp, start = 12.dp),
                    )
                } else {
                    val selected = i == vm.settingsIndex
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) PF.Accent.copy(alpha = 0.16f) else PF.Panel)
                            .clickable { vm.tapSetting(i) }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            row.label,
                            color = if (selected) PF.Text else PF.Text.copy(alpha = 0.85f),
                            fontSize = 15.sp,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            if (selected && row.change != null) "‹  ${row.value}  ›" else row.value,
                            color = if (selected) PF.Accent else PF.Dim,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 16.dp).widthIn(max = 380.dp),
                        )
                    }
                }
            }
        }
    }
}
