package dev.techstack

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.techstack.ui.AppsViewModel
import dev.techstack.ui.components.LocalAnimScope
import dev.techstack.ui.components.LocalSharedScope
import dev.techstack.ui.detail.DetailScreen
import dev.techstack.ui.home.HomeScreen
import dev.techstack.ui.home.rememberHomeUi
import dev.techstack.ui.theme.TechStackTheme
import dev.techstack.ui.theme.palette
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Starts fast and settles for a long time, like a pushed sheet losing speed. */
private val Glide = CubicBezierEasing(0.22f, 0.9f, 0.24f, 1f)
private const val PUSH_MS = 460

class MainActivity : ComponentActivity() {
    private val vm: AppsViewModel by viewModels()

    @OptIn(ExperimentalSharedTransitionApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            TechStackTheme {
                val selected by vm.selected.collectAsStateWithLifecycle()
                // Hoisted above the screen switch, so home keeps its place while an app is open.
                val home = rememberHomeUi()
                val scope = rememberCoroutineScope()

                // An app's page is pushed in from the side over a home that drifts back. The same
                // transition is scrubbed by the back gesture, so the page follows the finger.
                val screens = remember { SeekableTransitionState(vm.selected.value) }
                LaunchedEffect(selected) { if (screens.currentState != selected || screens.targetState != selected) screens.animateTo(selected) }
                PredictiveBackHandler(enabled = selected != null) { events ->
                    try {
                        events.collect { screens.seekTo(it.progress * BACK_REACH, targetState = null) }
                        vm.close()
                    } catch (e: CancellationException) {
                        // This coroutine is being cancelled, so slide back in another one.
                        scope.launch {
                            animate(screens.fraction, 0f, animationSpec = tween(220)) { v, _ ->
                                scope.launch { if (v > 0f) screens.seekTo(v) else screens.snapTo(screens.currentState) }
                            }
                        }
                        throw e
                    }
                }

                Box(Modifier.fillMaxSize().background(palette.bg)) {
                    SharedTransitionLayout {
                        rememberTransition(screens, label = "screen").AnimatedContent(
                            contentKey = { it?.packageName },
                            transitionSpec = { push(opening = targetState != null) },
                        ) { app ->
                            // 1 while fully shown, 0 while away.
                            val shown = transition.animateFloat({ tween(PUSH_MS, easing = Glide) }, label = "shown") {
                                if (it == EnterExitState.Visible) 1f else 0f
                            }
                            CompositionLocalProvider(LocalSharedScope provides this@SharedTransitionLayout, LocalAnimScope provides this) {
                                if (app == null) {
                                    Box(
                                        Modifier.drawWithContent {
                                            drawContent()
                                            val away = 1f - shown.value
                                            if (away > 0f) drawRect(Color.Black.copy(alpha = 0.35f * away))
                                        },
                                    ) { HomeScreen(vm, home) }
                                } else {
                                    val origin = remember { if (vm.filters.value.searching) "result" else "app" }
                                    DetailScreen(
                                        vm, app, origin, onBack = vm::close,
                                        modifier = Modifier.graphicsLayer {
                                            if (shown.value < 1f) {
                                                shape = RoundedCornerShape(36.dp)
                                                clip = true
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        vm.reloadIfStale()
    }

    private companion object {
        /** How much of the slide a full back swipe covers; letting go finishes the rest. */
        const val BACK_REACH = 0.22f
    }
}

/** The app page travels the full width; home moves a quarter of it, underneath. */
private fun push(opening: Boolean): ContentTransform {
    val spec = tween<IntOffset>(PUSH_MS, easing = Glide)
    return ContentTransform(
        targetContentEnter = if (opening) slideInHorizontally(spec) { it } else slideInHorizontally(spec) { -it / 4 },
        initialContentExit = if (opening) slideOutHorizontally(spec) { -it / 4 } else slideOutHorizontally(spec) { it },
        targetContentZIndex = if (opening) 1f else 0f,
        sizeTransform = null,
    )
}
