package com.github.woodsmarshes.chat.feature.article.ui.space

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceEntry
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceManifest
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceMode
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceRelease
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceReviewState
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceRole
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceStatus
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

/**
 * Renders the rebuilt book screens offscreen. Every test fails if composition throws, and asserts
 * the semantics the redesign depends on: three hub tabs, auto chapter numbering, and the concrete
 * book page layout.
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
    fun homeShowsThreeTabsAndABookCard() =
        runComposeUiTest {
            val summary =
                SpaceSummary(
                    id = SpaceFixtures.spaceId,
                    title = SpaceFixtures.SPACE_TITLE,
                    role = SpaceRole.OWNER,
                    description = "A short guide",
                    chapterCount = 1,
                    volumeCount = 1,
                    status = SpaceStatus.DRAFT,
                    isPublic = false,
                )
            setContent {
                SpaceHome(
                    state = SpaceScreenState(mySpaces = listOf(summary)),
                    signedIn = true,
                    viewer = null,
                    controller = SpaceFixtures.controller(),
                    runAction = {},
                    onCreate = {},
                    onDelete = {},
                    onOpenSpace = { _, _, _ -> },
                    onArticle = { _, _ -> },
                    tagEditor = null,
                    onOpenTagEditor = {},
                    onCloseTagEditor = {},
                    onSaveTags = { _, _ -> },
                )
            }

            onNodeWithText(ZhStrings.spaceTabMyBooks).assertIsDisplayed()
            onNodeWithText(ZhStrings.spaceTabDiscover).assertIsDisplayed()
            onNodeWithText(ZhStrings.spaceTabBookmarks).assertIsDisplayed()
            onNodeWithText(ZhStrings.spaceBookCount("1")).assertIsDisplayed()
            onNodeWithText(SpaceFixtures.SPACE_TITLE).assertIsDisplayed()
            onNodeWithText("A short guide").assertIsDisplayed()
            onNodeWithText(ZhStrings.spaceCreateSpace).assertIsDisplayed()
            onNodeWithText(ZhStrings.spaceStatusDraft).assertIsDisplayed()
        }

    @Test
    fun emptyHomeOffersToCreateTheFirstBook() =
        runComposeUiTest {
            var created = 0
            setContent {
                SpaceHome(
                    state = SpaceScreenState(),
                    signedIn = true,
                    viewer = null,
                    controller = SpaceFixtures.controller(),
                    runAction = {},
                    onCreate = { created++ },
                    onDelete = {},
                    onOpenSpace = { _, _, _ -> },
                    onArticle = { _, _ -> },
                    tagEditor = null,
                    onOpenTagEditor = {},
                    onCloseTagEditor = {},
                    onSaveTags = { _, _ -> },
                )
            }

            onNodeWithText(ZhStrings.spaceMyBooksEmptyTitle).assertIsDisplayed()
            onNodeWithText(ZhStrings.spaceCreateSpace).performClick()
            assert(created == 1)
        }

    @Test
    fun workspaceShowsBookTabsDirectoryAndAutoNumbering() =
        runComposeUiTest {
            val workspace = SpaceFixtures.workspace()
            setContent {
                SpaceWorkspace(
                    spaceId = SpaceFixtures.spaceId,
                    state =
                        SpaceScreenState(
                            workspace = workspace,
                            draft = workspace.draft,
                            choices = SpaceFixtures.choices(),
                        ),
                    controller = SpaceFixtures.controller(),
                    runAction = {},
                    onOpen = { _, _, _ -> },
                )
            }

            onNodeWithText(ZhStrings.spaceTabDirectory).assertIsDisplayed()
            onNodeWithText(ZhStrings.spaceTabPreview).assertIsDisplayed()
            onNodeWithText(ZhStrings.spaceTabPublish).assertIsDisplayed()
            onNodeWithText(ZhStrings.spaceTabMembers).assertIsDisplayed()
            onNodeWithText(SpaceFixtures.GROUP_LABEL).assertIsDisplayed()
            onNodeWithText(SpaceFixtures.CHAPTER_LABEL).assertIsDisplayed()
            onNodeWithText(ZhStrings.spaceChapterPrefix("1")).assertIsDisplayed()
            onNodeWithText(ZhStrings.spaceAddChapter).assertIsDisplayed()
            onNodeWithText(ZhStrings.spaceNewVolume).assertIsDisplayed()
            onNodeWithText(ZhStrings.spaceAllSaved, substring = true).assertDoesNotExist()
        }

    @Test
    fun workspaceFlagsUnsavedDirectoryChangesAndShowsSave() =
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
                    runAction = {},
                    onOpen = { _, _, _ -> },
                )
            }

            onNodeWithText(ZhStrings.spaceUnsavedChanges).assertIsDisplayed()
            onNodeWithText(ZhStrings.spaceSave).assertIsDisplayed()
        }

    @Test
    fun articlePickerUsesLatestSavedVersionAndRoutesSelection() =
        runComposeUiTest {
            var picked: String? = null
            setContent {
                SpaceArticlePickerDialog(
                    draft = SpaceFixtures.manifest(entries = emptyList()),
                    choices = SpaceFixtures.choices(),
                    onSelect = { picked = it.revisionId.toString() },
                    onDismiss = {},
                )
            }

            onNodeWithText(ZhStrings.spacePickerSummary).assertIsDisplayed()
            onNodeWithText(SpaceFixtures.ARTICLE_TITLE).performClick()
            assert(picked == SpaceFixtures.publishedRevision.toString())
        }

    @Test
    fun readerBookPageShowsAuthorDescriptionAndChapters() =
        runComposeUiTest {
            var opened: SpaceMode? = null
            setContent {
                SpaceReader(
                    spaceId = SpaceFixtures.spaceId,
                    mode = SpaceMode.PUBLIC,
                    entryId = null,
                    releaseId = null,
                    state = SpaceScreenState(release = SpaceFixtures.release()),
                    controller = SpaceFixtures.controller(),
                    runAction = {},
                    onOpen = { mode, _, _ -> opened = mode },
                )
            }

            onNodeWithText(SpaceFixtures.SPACE_TITLE).assertIsDisplayed()
            onNodeWithText(ZhStrings.spaceStartReading).assertIsDisplayed()
            onNodeWithText(SpaceFixtures.GROUP_LABEL).assertIsDisplayed()
            onNodeWithText(SpaceFixtures.CHAPTER_LABEL).assertIsDisplayed()
            onNodeWithText(ZhStrings.spaceChapterPrefix("1")).assertIsDisplayed()
            onNodeWithText(SpaceFixtures.CHAPTER_LABEL).performClick()
            assert(opened == SpaceMode.PUBLIC)
        }

    @Test
    fun publishTabShowsVisibilityTogglesForOwners() =
        runComposeUiTest {
            val workspace = SpaceFixtures.workspace()
            setContent {
                SpaceWorkspacePublishTab(
                    spaceId = SpaceFixtures.spaceId,
                    state = SpaceScreenState(workspace = workspace, draft = workspace.draft),
                    workspace = workspace,
                    draft = workspace.draft,
                    dirty = false,
                    controller = SpaceFixtures.controller(),
                    runAction = {},
                    onOpen = { _, _, _ -> },
                )
            }

            onNodeWithText(ZhStrings.spacePublishBookInfo).assertIsDisplayed()
            onNodeWithText(ZhStrings.spacePublishVisibility).assertIsDisplayed()
            onNodeWithText(ZhStrings.spaceInFeed).assertIsDisplayed()
            onNodeWithText(ZhStrings.spaceSubmitForReview).assertIsDisplayed()
        }

    @Test
    fun chapterEditDialogSavesLabelAndTags() =
        runComposeUiTest {
            var saved: Pair<String, List<String>>? = null
            setContent {
                SpaceChapterEditDialog(
                    entry = SpaceFixtures.chapter(),
                    busy = false,
                    onSave = { nextLabel, tags -> saved = nextLabel to tags },
                    onDismiss = {},
                )
            }
            onNodeWithText(ZhStrings.spaceChapterEditorSummary).assertIsDisplayed()
            onNodeWithText(ZhStrings.spaceApply).performClick()
            assert(saved == (SpaceFixtures.CHAPTER_LABEL to emptyList<String>()))
        }

    @Test
    fun readerBookPageRendersNestedVolumesAndCountsThem() =
        runComposeUiTest {
            val outer = SpaceEntry(SpaceFixtures.groupId, "Outer volume")
            val nested =
                SpaceEntry(
                    SpaceFixtures.releaseId,
                    "Nested volume",
                    parentId = outer.id,
                )
            val chapter =
                SpaceEntry(
                    SpaceFixtures.chapterId,
                    SpaceFixtures.CHAPTER_LABEL,
                    parentId = nested.id,
                    articleId = SpaceFixtures.articleId,
                    revisionId = SpaceFixtures.publishedRevision,
                )
            val manifest = SpaceManifest("Nested book", isPublic = true, entries = listOf(outer, nested, chapter))
            setContent {
                SpaceReader(
                    spaceId = SpaceFixtures.spaceId,
                    mode = SpaceMode.PUBLIC,
                    entryId = null,
                    releaseId = null,
                    state =
                        SpaceScreenState(
                            release = SpaceRelease(SpaceFixtures.releaseId, manifest, SpaceReviewState.PUBLISHED),
                            releaseSpaceId = SpaceFixtures.spaceId,
                        ),
                    controller = SpaceFixtures.controller(),
                    runAction = {},
                    onOpen = { _, _, _ -> },
                )
            }

            onNodeWithText("Outer volume").assertIsDisplayed()
            onNodeWithText("Nested volume").assertIsDisplayed()
            onNodeWithText(ZhStrings.spaceVolumeCount("2", "1")).assertIsDisplayed()
            onNodeWithText(SpaceFixtures.CHAPTER_LABEL).assertIsDisplayed()
        }

    @Test
    fun previewTabOffersTheFirstReviewPreview() =
        runComposeUiTest {
            val draft = SpaceFixtures.manifest()
            val review = SpaceRelease(SpaceFixtures.releaseId, draft, SpaceReviewState.PENDING)
            val workspace = SpaceFixtures.workspace(draft = draft, review = review)
            var opened: SpaceMode? = null
            setContent {
                SpaceWorkspace(
                    spaceId = SpaceFixtures.spaceId,
                    state = SpaceScreenState(workspace = workspace, draft = draft, activeSpaceId = SpaceFixtures.spaceId),
                    controller = SpaceFixtures.controller(),
                    runAction = {},
                    onOpen = { mode, _, _ -> opened = mode },
                )
            }

            onNodeWithText(ZhStrings.spaceTabPreview).performClick()
            onNodeWithText(ZhStrings.spaceReviewPreview).assertIsDisplayed().performClick()
            assert(opened == SpaceMode.REVIEW)
        }
}
