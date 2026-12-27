package com.github.woodsmarshes.chat.feature.articleeditor.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.github.woodsmarshes.chat.core.model.ThemeBrand
import com.github.woodsmarshes.chat.core.ui.theme.LocalThemeConfig
import com.github.woodsmarshes.chat.core.ui.theme.ThemeConfig
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ArticleWorkspaceUiTest {
    @Composable
    private fun TestTheme(
        brand: ThemeBrand,
        content: @Composable () -> Unit,
    ) {
        CompositionLocalProvider(
            LocalThemeConfig provides ThemeConfig(themeBrand = brand),
        ) {
            MaterialTheme {
                content()
            }
        }
    }

    private fun emptyProposalOffersCreateAction(brand: ThemeBrand) =
        runComposeUiTest {
            var created = 0
            var returned = 0
            setContent {
                TestTheme(brand) {
                    ProposalEmptyContent(
                        owner = true,
                        hasMainVersion = true,
                        busy = false,
                        compact = false,
                        onNewProposal = { created++ },
                        onReturnToEditor = { returned++ },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            waitForIdle()
            onNodeWithText("创建第一个协作提案").assertExists()
            onNodeWithText("从主线版本创建提案").assertExists()
            onNodeWithText("邀请编辑者修改并送审").assertExists()
            onNodeWithText("审阅通过，预览合并回主线").assertExists()
            onNodeWithText("新建提案").performClick()
            assertEquals(1, created)
            assertEquals(0, returned)
        }

    @Test
    fun emptyProposalOffersCreateActionInMiuixTheme() {
        emptyProposalOffersCreateAction(ThemeBrand.MIUIX)
    }

    @Test
    fun emptyProposalOffersCreateActionInMaterial3Theme() {
        emptyProposalOffersCreateAction(ThemeBrand.MATERIAL3)
    }

    @Test
    fun emptyProposalWithoutMainVersionReturnsToEditor() =
        runComposeUiTest {
            var created = 0
            var returned = 0
            setContent {
                TestTheme(ThemeBrand.MIUIX) {
                    ProposalEmptyContent(
                        owner = true,
                        hasMainVersion = false,
                        busy = false,
                        compact = true,
                        onNewProposal = { created++ },
                        onReturnToEditor = { returned++ },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            waitForIdle()
            onNodeWithText("先保存一个主线版本").assertExists()
            onNodeWithText("返回编辑器保存版本").performClick()
            assertEquals(0, created)
            assertEquals(1, returned)
        }

    @Test
    fun nonOwnerEmptyProposalShowsReadOnlyMessage() =
        runComposeUiTest {
            var returned = 0
            setContent {
                TestTheme(ThemeBrand.MATERIAL3) {
                    ProposalEmptyContent(
                        owner = false,
                        hasMainVersion = true,
                        busy = false,
                        compact = false,
                        onNewProposal = {},
                        onReturnToEditor = { returned++ },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            waitForIdle()
            onNodeWithText("无法查看此提案").assertExists()
            onNodeWithText("新建提案").assertDoesNotExist()
            onNodeWithText("关闭").performClick()
            assertEquals(1, returned)
        }

    @Test
    fun revisionDiffContentShowsReadableDirectionAndSemanticLines() =
        runComposeUiTest {
            setContent {
                TestTheme(ThemeBrand.MIUIX) {
                    Box(modifier = Modifier.size(720.dp, 480.dp)) {
                        RevisionDiffContent(
                            baseLabel = "历史版本 12-20 14:30",
                            targetLabel = "当前草稿",
                            lines =
                                listOf(
                                    RevisionDiffLine(RevisionDiffKind.ADDED, "新增段落"),
                                    RevisionDiffLine(RevisionDiffKind.REMOVED, "删除段落"),
                                    RevisionDiffLine(RevisionDiffKind.NOTE, "移动段落：A"),
                                ),
                            emptyText = "无差异",
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
            waitForIdle()
            onNodeWithText("历史版本 12-20 14:30 → 当前草稿").assertExists()
            onNodeWithText("+1 新增 · −1 删除 · 绿色 + 为新增，红色 − 为删除。").assertExists()
            onNodeWithText("新增段落").assertExists()
            onNodeWithText("删除段落").assertExists()
            onNodeWithText("移动段落：A").assertExists()
        }

    @Test
    fun underlineTabsExposeSelectionAndRouteClicks() =
        runComposeUiTest {
            var selectedIndex by mutableStateOf(0)
            setContent {
                TestTheme(ThemeBrand.MIUIX) {
                    WorkspaceUnderlineTabs(
                        tabs = listOf("差异", "正文"),
                        selectedIndex = selectedIndex,
                        onTabSelected = { selectedIndex = it },
                        modifier = Modifier.testTag("tabs"),
                    )
                }
            }
            waitForIdle()
            onNodeWithText("差异").assertIsSelected()
            onNodeWithText("正文").performClick()
            waitForIdle()
            assertEquals(1, selectedIndex)
            onNodeWithTag("tabs").assertExists()
            onNodeWithText("正文").assertIsSelected()
        }
}
