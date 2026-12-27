package com.github.woodsmarshes.chat.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.Posture
import androidx.compose.material3.adaptive.WindowAdaptiveInfo
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.window.core.layout.WindowSizeClass
import androidx.window.core.layout.computeWindowSizeClass
import com.github.woodsmarshes.chat.core.navigation.NavigationState
import com.github.woodsmarshes.chat.core.navigation.Navigator
import com.github.woodsmarshes.chat.core.navigation.toEntries
import com.github.woodsmarshes.chat.core.ui.components.feedback.AppSnackbarState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

@OptIn(
    ExperimentalTestApi::class,
    ExperimentalMaterial3AdaptiveApi::class,
    ExperimentalCoroutinesApi::class,
)
class AdaptiveSceneRetentionTest {
    private data object ListKey : NavKey

    private data object DetailKey : NavKey

    private class TestOwner : ViewModelStoreOwner {
        override val viewModelStore = ViewModelStore()
    }

    private fun adaptiveInfo(widthDp: Float) =
        WindowAdaptiveInfo(
            windowSizeClass =
                WindowSizeClass.BREAKPOINTS_V2.computeWindowSizeClass(
                    widthDp = widthDp,
                    heightDp = 900f,
                ),
            windowPosture = Posture(),
        )

    @Test
    fun editorContentSurvivesAdaptiveResizeAndChromeMove() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            runComposeUiTest {
                val navigationState =
                    NavigationState(
                        startKey = ListKey,
                        topLevelStack = NavBackStack(ListKey),
                        subStacks = mapOf(ListKey to NavBackStack(ListKey, DetailKey)),
                    )
                val listMetadata = ListDetailSceneStrategy.listPane()
                val detailMetadata = ListDetailSceneStrategy.detailPane()
                var detailCreates = 0
                var detailToken: Any? = null
                var detailOwner: ViewModelStoreOwner? = null
                val entryProvider: (NavKey) -> NavEntry<NavKey> = { key ->
                    when (key) {
                        ListKey -> {
                            NavEntry(ListKey, metadata = listMetadata) {
                                Text("List")
                            }
                        }

                        DetailKey -> {
                            NavEntry(DetailKey, metadata = detailMetadata) {
                                val token =
                                    remember {
                                        detailCreates++
                                        Any()
                                    }
                                detailToken = token
                                detailOwner = LocalViewModelStoreOwner.current
                                Text("Editor")
                            }
                        }

                        else -> {
                            error("Unexpected key $key")
                        }
                    }
                }
                val navigator = Navigator(navigationState)
                val snackbarState = AppSnackbarState()
                var adaptiveInfo by mutableStateOf(adaptiveInfo(500f))
                var wideChrome by mutableStateOf(false)
                setContent {
                    val rootOwner = remember { TestOwner() }
                    CompositionLocalProvider(LocalViewModelStoreOwner provides rootOwner) {
                        val entries = navigationState.toEntries { key -> entryProvider(key) }
                        MaterialTheme {
                            val sceneContent =
                                rememberMovableSceneContent { modifier ->
                                    AppMainScene(
                                        entries = entries,
                                        adaptiveInfo = adaptiveInfo,
                                        snackbarState = snackbarState,
                                        navigator = navigator,
                                        useMiuixSurface = false,
                                        modifier = modifier,
                                    )
                                }
                            if (wideChrome) {
                                Box(Modifier.fillMaxSize()) { sceneContent(Modifier.fillMaxSize()) }
                            } else {
                                SubcomposeLayout(Modifier.fillMaxSize()) { constraints ->
                                    val placeable =
                                        subcompose("scene") { sceneContent(Modifier.fillMaxSize()) }
                                            .single()
                                            .measure(constraints)
                                    layout(placeable.width, placeable.height) {
                                        placeable.placeRelative(0, 0)
                                    }
                                }
                            }
                        }
                    }
                }
                waitForIdle()
                val initialToken = detailToken
                val initialOwner = detailOwner
                assertEquals(1, detailCreates)

                adaptiveInfo = adaptiveInfo(700f)
                wideChrome = true
                waitForIdle()
                assertSame(initialToken, detailToken)
                assertSame(initialOwner, detailOwner)
                assertEquals(1, detailCreates)

                adaptiveInfo = adaptiveInfo(1100f)
                waitForIdle()
                assertSame(initialToken, detailToken)
                assertSame(initialOwner, detailOwner)
                assertEquals(1, detailCreates)

                adaptiveInfo = adaptiveInfo(500f)
                wideChrome = false
                waitForIdle()
                assertSame(initialToken, detailToken)
                assertSame(initialOwner, detailOwner)
                assertEquals(1, detailCreates)
            }
        } finally {
            Dispatchers.resetMain()
        }
    }
}
