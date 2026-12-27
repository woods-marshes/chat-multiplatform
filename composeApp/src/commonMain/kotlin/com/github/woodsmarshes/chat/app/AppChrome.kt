package com.github.woodsmarshes.chat.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffoldState
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import com.github.woodsmarshes.chat.app.navigation.CompactNavigationLayout
import com.github.woodsmarshes.chat.app.navigation.topLevelNavigationItems
import com.github.woodsmarshes.chat.core.model.User
import com.github.woodsmarshes.chat.core.ui.components.LocalAccountAffordance
import com.github.woodsmarshes.chat.core.ui.components.avatar.UserAvatar
import com.github.woodsmarshes.chat.core.ui.resources.LocalStrings
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.basic.NavigationBar as MiuixNavigationBar
import top.yukonga.miuix.kmp.basic.NavigationBarItem as MiuixNavigationBarItem
import top.yukonga.miuix.kmp.basic.NavigationRail as MiuixNavigationRail
import top.yukonga.miuix.kmp.basic.NavigationRailItem as MiuixNavigationRailItem

/** Measured compact bottom-bar height; entries read this as composition state. */
internal val LocalCompactNavigationBarHeight = compositionLocalOf { 0.dp }

@Composable
internal fun AppNavigationChrome(
    isMediumOrLarger: Boolean,
    isMiuix: Boolean,
    navigationSuiteLayout: NavigationSuiteType,
    showNavigationSuite: Boolean,
    scaffoldState: NavigationSuiteScaffoldState,
    currentTopLevelKey: NavKey?,
    selectTopLevelItem: (NavKey) -> Unit,
    sceneContent: @Composable (Modifier) -> Unit,
    accountAffordance: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current
    val useCompactNavigation =
        !isMediumOrLarger ||
            (isMiuix && navigationSuiteLayout != NavigationSuiteType.NavigationRail)
    Box(modifier = modifier) {
        CompositionLocalProvider(LocalAccountAffordance provides accountAffordance) {
            if (useCompactNavigation) {
                CompactNavigationLayout(
                    showNavigation = showNavigationSuite,
                    navigation = {
                        if (isMiuix) {
                            MiuixNavigationBar(color = MiuixTheme.colorScheme.surface) {
                                topLevelNavigationItems.forEach { item ->
                                    val selected = item.navKey == currentTopLevelKey
                                    MiuixNavigationBarItem(
                                        selected = selected,
                                        onClick = { selectTopLevelItem(item.navKey) },
                                        icon = if (selected) item.selectedIcon else item.unselectedIcon,
                                        label = item.label(strings),
                                    )
                                }
                            }
                        } else {
                            NavigationBar {
                                topLevelNavigationItems.forEach { item ->
                                    val selected = item.navKey == currentTopLevelKey
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { selectTopLevelItem(item.navKey) },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                                contentDescription = null,
                                            )
                                        },
                                        label = { Text(item.label(strings)) },
                                    )
                                }
                            }
                        }
                    },
                ) { bottomBarHeight ->
                    CompositionLocalProvider(
                        LocalCompactNavigationBarHeight provides if (showNavigationSuite) bottomBarHeight else 0.dp,
                    ) {
                        sceneContent(Modifier.fillMaxSize())
                    }
                }
            } else if (isMiuix) {
                Row(modifier = Modifier.fillMaxSize()) {
                    if (navigationSuiteLayout == NavigationSuiteType.NavigationRail && showNavigationSuite) {
                        MiuixNavigationRail(
                            color = MiuixTheme.colorScheme.surface,
                        ) {
                            topLevelNavigationItems.forEach { item ->
                                val selected = item.navKey == currentTopLevelKey
                                MiuixNavigationRailItem(
                                    selected = selected,
                                    onClick = { selectTopLevelItem(item.navKey) },
                                    icon = if (selected) item.selectedIcon else item.unselectedIcon,
                                    label = item.label(strings),
                                )
                            }
                        }
                    }
                    sceneContent(Modifier.weight(1f).fillMaxSize())
                }
            } else {
                NavigationSuiteScaffold(
                    navigationSuiteItems = {
                        topLevelNavigationItems.forEach { item ->
                            val selected = item.navKey == currentTopLevelKey
                            item(
                                selected = selected,
                                onClick = { selectTopLevelItem(item.navKey) },
                                icon = {
                                    Icon(
                                        imageVector =
                                            if (selected) {
                                                item.selectedIcon
                                            } else {
                                                item.unselectedIcon
                                            },
                                        contentDescription = null,
                                    )
                                },
                                label = { Text(item.label(strings)) },
                            )
                        }
                    },
                    containerColor = Color.Transparent,
                    contentColor = MaterialTheme.colorScheme.onBackground,
                    layoutType = navigationSuiteLayout,
                    state = scaffoldState,
                ) {
                    sceneContent(Modifier.fillMaxSize())
                }
            }
        }
    }
}

@Composable
internal fun AccountRailFooter(
    currentUser: User?,
    openProfile: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current
    val displayName = currentUser?.displayName?.ifEmpty { null } ?: currentUser?.username
    val accessibilityLabel = displayName?.takeIf { it.isNotBlank() } ?: strings.profileTitle
    Column(
        modifier =
            modifier
                .navigationBarsPadding()
                .padding(start = 10.dp, bottom = 12.dp)
                .width(60.dp)
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(14.dp))
                .clickable(role = Role.Button, onClick = openProfile)
                .semantics(mergeDescendants = true) {
                    contentDescription = accessibilityLabel
                }.padding(vertical = 8.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        UserAvatar(
            name = displayName,
            avatarUrl = currentUser?.avatarUrl,
            size = 36.dp,
            decorative = true,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = displayName.orEmpty(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
