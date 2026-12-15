package com.github.woodsmarshes.chat.feature.article.ui.space

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceEntry
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceMode
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceRole
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceSummary
import com.github.woodsmarshes.chat.core.data.repository.ArticleAnnotationRepository
import com.github.woodsmarshes.chat.core.data.repository.SpaceScreenState
import com.github.woodsmarshes.chat.lyricist.ZhStrings
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.uuid.Uuid

/**
 * Renders the rebuilt space screens offscreen.
 *
 * These screens replaced a 791-line screen and were only ever compile-checked: composition errors
 * (a missing local, a bad Modifier chain, a resource that cannot resolve) would have shipped.
 * Every test here fails if composition throws, and asserts the semantics the redesign depends on:
 * the four publish stages, the unsaved badge, and the explicit article + version picker.
 */
@OptIn(ExperimentalTestApi::class)
class SpaceUiRenderTest {
    @BeforeTest
    fun setUpKoin() {
        startKoin { modules(module { single<ArticleAnnotationRepository> { StubAnnotationRepository() } }) }
    }

    @AfterTest
    fun tearDownKoin() {
        stopKoin()
    }

    @Test
    fun spacesHomeRendersMySpacesAndTheCreateAction() =
        runComposeUiTest {
            setContent {
                SpaceHome(
                    state =
                        SpaceScreenState(
                            mySpaces = listOf(SpaceSummary(SpaceFixtures.spaceId, SpaceFixtures.SPACE_TITLE, SpaceRole.OWNER)),
                        ),
                    signedIn = true,
                    onFeed = {},
                    onCreate = {},
                    onDelete = {},
                    onOpen = { _, _ -> },
                    onArticle = { _, _ -> },
                )
            }

            onNodeWithText(ZhStrings.spaceHomeTitle).assertIsDisplayed()
            onNodeWithText(ZhStrings.spaceMySpaces).assertIsDisplayed()
            onNodeWithText(SpaceFixtures.SPACE_TITLE).assertIsDisplayed()
            onNodeWithText(ZhStrings.spaceCreateSpace).assertIsDisplayed()
            onNodeWithText(ZhStrings.spaceNoBookmarksYet).assertIsDisplayed()
        }

    @Test
    fun workspaceShowsTheFourPublishStages() =
        runComposeUiTest {
            val workspace = SpaceFixtures.workspace()
            setContent {
                SpaceWorkspace(
                    spaceId = SpaceFixtures.spaceId,
                    state = SpaceScreenState(workspace = workspace, draft = workspace.draft, choices = SpaceFixtures.choices()),
                    controller = SpaceFixtures.controller(),
                    onOpen = { _, _, _ -> },
                )
            }

            onNodeWithText(ZhStrings.spacePipelineTitle).assertIsDisplayed()
            onNodeWithText(ZhStrings.spaceStageDraft).assertIsDisplayed()
            onNodeWithText(ZhStrings.spaceStageReview).assertIsDisplayed()
            onNodeWithText(ZhStrings.spaceStageApproved).assertIsDisplayed()
            onNodeWithText(ZhStrings.spaceStagePublished).assertIsDisplayed()
            // A fresh draft reports the draft hint and nothing else.
            onNodeWithText(ZhStrings.spaceStageDraftHint).assertIsDisplayed()
            onNodeWithText(ZhStrings.spaceAllSaved).assertIsDisplayed()
        }

    @Test
    fun workspaceFlagsUnsavedDirectoryChanges() =
        runComposeUiTest {
            val workspace = SpaceFixtures.workspace()
            setContent {
                SpaceWorkspace(
                    spaceId = SpaceFixtures.spaceId,
                    state =
                        SpaceScreenState(
                            workspace = workspace,
                            draft = SpaceFixtures.manifest().copy(title = "Edited locally"),
                            choices = SpaceFixtures.choices(),
                        ),
                    controller = SpaceFixtures.controller(),
                    onOpen = { _, _, _ -> },
                )
            }

            // Both the pipeline card and the directory header flag the dirty state.
            onAllNodesWithText(ZhStrings.spaceUnsavedChanges).assertCountEquals(2)
            // The save action only becomes usable once the directory is dirty.
            onNodeWithText(ZhStrings.spaceSaveDirectory).assertIsDisplayed()
        }

    @Test
    fun chapterDialogPicksAnArticleAndLabelsVersionsBySaveTime() =
        runComposeUiTest {
            var editor by mutableStateOf(EntryEditor(SpaceEntry(Uuid.random(), ""), chapter = true))
            setContent {
                SpaceEntryDialog(
                    draft = SpaceFixtures.manifest(entries = emptyList()),
                    editor = editor,
                    choices = SpaceFixtures.choices(),
                    onChange = { editor = it },
                    onConfirm = {},
                    onDismiss = {},
                )
            }

            // Nothing is preselected: the old dialog silently took the first article.
            onNodeWithText(ZhStrings.spacePickArticle, substring = true).assertIsDisplayed()
            onNodeWithText(ZhStrings.spaceArticleVersion, substring = true).assertIsDisplayed()

            onNodeWithText(ZhStrings.spacePickArticle, substring = true).performClick()
            onNodeWithText(SpaceFixtures.ARTICLE_TITLE).performClick()

            // After the pick the version dropdown names the published version by save time,
            // never by a truncated revision id.
            onNodeWithText(ZhStrings.spaceVersionPublished, substring = true).assertIsDisplayed()
            onNodeWithText(ZhStrings.spaceVersionSavedAt(""), substring = true).assertIsDisplayed()
        }

    @Test
    fun readerListsChaptersAndOffersToStartReading() =
        runComposeUiTest {
            setContent {
                SpaceReader(
                    spaceId = SpaceFixtures.spaceId,
                    mode = SpaceMode.PUBLIC,
                    entryId = null,
                    state = SpaceScreenState(release = SpaceFixtures.release()),
                    controller = SpaceFixtures.controller(),
                    viewer = null,
                    onOpen = { _, _, _ -> },
                )
            }

            onNodeWithText(SpaceFixtures.SPACE_TITLE).assertIsDisplayed()
            onNodeWithText(ZhStrings.spacePublished).assertIsDisplayed()
            onNodeWithText(ZhStrings.spaceChapterCount("1")).assertIsDisplayed()
            onNodeWithText(ZhStrings.spaceStartReading).assertIsDisplayed()
            onNodeWithText(SpaceFixtures.GROUP_LABEL).assertIsDisplayed()
            onNodeWithText(SpaceFixtures.CHAPTER_LABEL).assertIsDisplayed()
        }
}
