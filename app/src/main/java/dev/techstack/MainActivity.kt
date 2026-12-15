package dev.techstack

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.core.view.WindowCompat
import dev.techstack.ui.theme.palette
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import dev.techstack.ui.AppsViewModel
import dev.techstack.ui.components.LocalWater
import dev.techstack.ui.components.rememberWater
import dev.techstack.ui.components.water
import dev.techstack.ui.detail.AppSheet
import dev.techstack.ui.detail.SheetMotion
import dev.techstack.ui.home.HomeScreen
import dev.techstack.ui.home.rememberHomeUi
import dev.techstack.ui.theme.TechStackTheme

class MainActivity : ComponentActivity() {
    private val vm: AppsViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            TechStackTheme {
                val home = rememberHomeUi()
                val water = rememberWater()
                val sheet = remember { SheetMotion() }
                val dark = palette.dark

                // Once the sheet is most of the way up, the black behind home shows under the
                // status bar, so its icons turn light there even in the light theme.
                LaunchedEffect(dark) {
                    val bars = WindowCompat.getInsetsController(window, window.decorView)
                    snapshotFlow { sheet.openness() > 0.5f }.distinctUntilChanged().collect { up ->
                        bars.isAppearanceLightStatusBars = !dark && !up
                    }
                }

                // Home is one page; an app opens over it on a solid sheet, and home sinks back
                // into the dark as the sheet comes up, all read from the sheet's position while
                // drawing, so neither recomposes while it moves.
                Box(Modifier.fillMaxSize().background(Color.Black).water(water)) {
                    CompositionLocalProvider(LocalWater provides water) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    val o = sheet.openness()
                                    val s = 1f - 0.07f * o
                                    scaleX = s
                                    scaleY = s
                                    clip = o > 0f
                                    shape = if (o > 0f) RoundedCornerShape((36f * o).dp) else RectangleShape
                                },
                        ) { HomeScreen(vm, home) }
                        AppSheet(vm, sheet)
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        vm.reloadIfStale()
    }
}
