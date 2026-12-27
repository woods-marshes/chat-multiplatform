package com.github.woodsmarshes.chat.feature.articleeditor.ui

import com.github.woodsmarshes.chat.core.document.TiptapBulletList
import com.github.woodsmarshes.chat.core.document.TiptapCodec
import com.github.woodsmarshes.chat.core.document.TiptapDocument
import com.github.woodsmarshes.chat.core.document.TiptapListItem
import com.github.woodsmarshes.chat.core.document.TiptapParagraph
import com.github.woodsmarshes.chat.core.document.TiptapText
import com.github.woodsmarshes.chat.lyricist.ZhStrings
import kotlinx.datetime.TimeZone
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class ArticleHistoryModelsTest {
    private fun parseList(json: String): ArticleHistoryList = parseArticleHistoryList(Json.parseToJsonElement(json).jsonObject)

    private fun sampleList(): ArticleHistoryList =
        parseList(
            """
            {
              "owner": true,
              "canEdit": true,
              "articleId": "article-1",
              "publishedRevisionId": "r2",
              "branches": [
                {
                  "id": "article-1",
                  "room_id": "main-room",
                  "name": "main",
                  "head_revision_id": "r3",
                  "review_revision_id": null,
                  "review_status": null,
                  "reviewer_id": null,
                  "editor_id": null,
                  "reviewer": null
                },
                {
                  "id": "branch-1",
                  "room_id": "branch-room",
                  "name": "重写开头",
                  "head_revision_id": "p1",
                  "review_revision_id": "p1",
                  "review_status": "pending",
                  "reviewer_id": "user-reviewer",
                  "editor_id": "user-editor",
                  "reviewer": "lin"
                }
              ],
              "revisions": [
                {"id":"r3","parent_id":"r2","merge_parent_id":null,"created_at":"2026-12-26T12:00:00Z","author_name":"wood","title":"第三版"},
                {"id":"r2","parent_id":"r1","merge_parent_id":null,"created_at":"2026-12-25T12:00:00Z","author_name":"wood","title":"第二版"},
                {"id":"r1","parent_id":null,"merge_parent_id":null,"created_at":"2026-12-24T12:00:00Z","author_name":"wood","title":""},
                {"id":"p1","parent_id":"r1","merge_parent_id":null,"created_at":"2026-12-26T13:00:00Z","author_name":"wood","title":"提案版本"}
              ]
            }
            """.trimIndent(),
        )

    @Test
    fun parsesListAndSeparatesMainLineFromProposalRevisions() {
        val data = sampleList()
        assertTrue(data.owner)
        assertTrue(data.canEdit)
        assertEquals("article-1", data.articleId)
        assertEquals("r3", data.mainHeadId)
        assertEquals("r2", data.publishedRevisionId)
        assertEquals(1, data.proposals.size)
        assertEquals("重写开头", data.proposals.single().displayName(ZhStrings))
        assertEquals("lin", data.proposals.single().reviewerUsername)
        assertEquals("第三版", data.revisionTitle("r3", ZhStrings))
        assertEquals(
            listOf("r3", "r2", "r1"),
            data.mainLineRevisions().map { it.id },
        )
        assertEquals("branch-1", data.findProposalForRoom("draft:branch-room")?.id)
        assertEquals("branch-1", data.findProposalForReviewRoom("review:p1")?.id)
        assertEquals(ZhStrings.unnamed, data.revisions.first { it.id == "r1" }.displayTitle(ZhStrings))
    }

    @Test
    fun derivesProposalStatusesIncludingOutdatedAndMismatchedReviewRevision() {
        fun branch(
            status: String?,
            head: String? = "head",
            review: String? = head,
        ) = ProposalBranch("id", "room", "提案", head, review, status, null, null, null)

        assertEquals(ProposalStatus.DRAFT, branch(null).status())
        assertEquals(ProposalStatus.PENDING, branch("pending").status())
        assertEquals(ProposalStatus.CHANGES_REQUESTED, branch("changes_requested").status())
        assertEquals(ProposalStatus.APPROVED, branch("approved").status())
        assertEquals(ProposalStatus.OUTDATED, branch("outdated").status())
        assertEquals(ProposalStatus.OUTDATED, branch("approved", head = "new", review = "old").status())
        assertEquals(ProposalStatus.WITHDRAWN, branch("withdrawn").status())
        assertEquals(ProposalStatus.MERGED, branch("merged").status())
        assertEquals(ZhStrings.articleProposalStatusOutdated, ProposalStatus.OUTDATED.label(ZhStrings))
    }

    @Test
    fun computesReviewPermissionsAndActionableCounts() {
        val pendingAssigned =
            ProposalBranch("b1", "r1", "A", "h1", "h1", "pending", "reviewer", "editor", "lin")
        val pendingSelf =
            ProposalBranch("b2", "r2", "B", "h2", "h2", "pending", null, null, null)
        val changesRequested =
            ProposalBranch("b3", "r3", "C", "h3", "h3", "changes_requested", "reviewer", "editor", "lin")
        val approved =
            ProposalBranch("b4", "r4", "D", "h4", "h4", "approved", "reviewer", null, "lin")

        assertTrue(canReviewProposal(pendingAssigned, owner = false, currentUserId = "reviewer"))
        assertFalse(canReviewProposal(pendingAssigned, owner = true, currentUserId = "owner"))
        assertFalse(canReviewProposal(pendingAssigned, owner = false, currentUserId = "editor"))
        assertTrue(canReviewProposal(pendingSelf, owner = true, currentUserId = "owner"))
        assertFalse(canReviewProposal(pendingSelf, owner = false, currentUserId = "owner"))
        assertFalse(canReviewProposal(approved, owner = false, currentUserId = "reviewer"))

        assertTrue(proposalNeedsAction(changesRequested, owner = true, currentUserId = "owner"))
        assertTrue(proposalNeedsAction(approved, owner = true, currentUserId = "owner"))
        assertTrue(proposalNeedsAction(changesRequested, owner = false, currentUserId = "editor"))
        assertFalse(proposalNeedsAction(pendingAssigned, owner = true, currentUserId = "owner"))
        assertFalse(
            proposalNeedsAction(
                ProposalBranch("b5", "r5", "E", "h5", "h5", "approved", "reviewer", null, "lin"),
                owner = false,
                currentUserId = "reviewer",
            ),
        )
        assertTrue(canPreviewMergeProposal(approved, owner = true, mainHeadId = "main-head"))
        assertFalse(canPreviewMergeProposal(approved, owner = false, mainHeadId = "main-head"))
        assertFalse(canPreviewMergeProposal(approved, owner = true, mainHeadId = null))

        val data =
            ArticleHistoryList(
                owner = false,
                canEdit = false,
                articleId = "a",
                publishedRevisionId = null,
                branches = listOf(pendingAssigned, changesRequested, approved),
                revisions = emptyList(),
            )
        assertEquals(1, proposalAttentionCount(data, "editor"))
        assertEquals(1, proposalAttentionCount(data, "reviewer"))
        assertEquals(
            ZhStrings.articleHistoryRoleReviewer,
            roleLabel(pendingAssigned, owner = false, currentUserId = "reviewer", ZhStrings),
        )
        assertEquals(
            ZhStrings.articleHistoryRoleEditor,
            roleLabel(pendingAssigned, owner = false, currentUserId = "editor", ZhStrings),
        )
    }

    @Test
    fun formatsRevisionTimesDeterministically() {
        val now = Instant.parse("2026-12-26T15:00:00Z")
        val utc = TimeZone.UTC
        val recent = revisionTimeLabel("2026-12-26T13:43:00Z", ZhStrings, now = now, timeZone = utc)
        assertEquals("2026-12-26 13:43", recent.absolute)
        assertEquals("12-26 13:43", recent.compact)
        assertEquals(ZhStrings.articleHistoryHoursAgo("1"), recent.relative)
        assertEquals(
            "12-26 13:43 · ${ZhStrings.articleHistoryHoursAgo("1")} · ${ZhStrings.articleHistoryWordCount("1234")}",
            recent.listMeta(1234, ZhStrings),
        )

        val twoDaysAgo = revisionTimeLabel("2026-12-24T12:02:00Z", ZhStrings, now = now, timeZone = utc)
        assertEquals(ZhStrings.articleHistoryDaysAgo("2"), twoDaysAgo.relative)
        assertEquals("12-24 12:02", twoDaysAgo.compact)

        val previousYear = revisionTimeLabel("2025-12-24T12:02:00Z", ZhStrings, now = now, timeZone = utc)
        assertEquals("2025-12-24 12:02", previousYear.compact)
        assertEquals("", previousYear.relative)

        val invalid = revisionTimeLabel("not-a-time", ZhStrings, now = now, timeZone = utc)
        assertEquals(ZhStrings.articleHistoryTimeUnknown, invalid.absolute)
        assertEquals(ZhStrings.articleHistoryTimeUnknown, invalid.compact)
        assertEquals(
            ZhStrings.articleHistoryTimeUnknown,
            revisionTimeLabel(null, ZhStrings, now = now, timeZone = utc).absolute,
        )

        assertEquals(
            ZhStrings.justNow,
            revisionTimeLabel("2026-12-26T14:59:30Z", ZhStrings, now = now, timeZone = utc).relative,
        )
        assertEquals("", revisionTimeLabel("2026-12-26T15:02:00Z", ZhStrings, now = now, timeZone = utc).relative)
        assertEquals(
            ZhStrings.articleHistoryHoursAgo("23"),
            revisionTimeLabel("2026-12-25T16:00:00Z", ZhStrings, now = now, timeZone = utc).relative,
        )
        assertEquals(
            ZhStrings.articleHistoryDaysAgo("6"),
            revisionTimeLabel("2026-12-20T15:00:00Z", ZhStrings, now = now, timeZone = utc).relative,
        )
        assertEquals("", revisionTimeLabel("2026-12-19T15:00:00Z", ZhStrings, now = now, timeZone = utc).relative)
    }

    @Test
    fun mapsBackendErrorsToActionableMessages() {
        assertEquals(
            ZhStrings.articleHistoryErrorProposalNameTaken,
            friendlyHistoryError("Choose a distinct proposal name.", ZhStrings),
        )
        assertEquals(
            ZhStrings.articleHistoryErrorReviewerNotFound,
            friendlyHistoryError("Reviewer not found.", ZhStrings),
        )
        assertTrue(
            friendlyHistoryError("Commit unsubmitted edits in 提案A before retrying.", ZhStrings)
                .contains("提案A"),
        )
        assertEquals(
            ZhStrings.articleHistoryErrorMainChanged,
            friendlyHistoryError("Main changed. Reopen the preview.", ZhStrings),
        )
        assertEquals(
            ZhStrings.articleHistoryErrorNoMainVersion,
            friendlyHistoryError("Commit a main version first.", ZhStrings),
        )
        assertEquals(
            ZhStrings.articleHistoryErrorInvalidRequest,
            friendlyHistoryError("Invalid history request.", ZhStrings),
        )
        assertEquals(
            ZhStrings.articleHistoryErrorInvalidRequest,
            friendlyHistoryError("Unknown article history action.", ZhStrings),
        )
        assertEquals(
            ZhStrings.articleHistoryErrorRequestFailed,
            friendlyHistoryError("History request failed.", ZhStrings),
        )
        assertEquals(
            ZhStrings.articleHistoryErrorRequestTooLarge,
            friendlyHistoryError("History request is too large.", ZhStrings),
        )
        assertEquals(
            ZhStrings.articleHistoryErrorOrderInvalid,
            friendlyHistoryError("Order must be a list of block IDs.", ZhStrings),
        )
        assertEquals(
            ZhStrings.articleHistoryErrorMissingRevision,
            friendlyHistoryError("Missing revision", ZhStrings),
        )
        assertEquals(
            ZhStrings.articleHistoryErrorUnsupportedDocument,
            friendlyHistoryError("Unsupported document field or type", ZhStrings),
        )
        assertEquals(
            ZhStrings.articleHistoryErrorMarksContentArrays,
            friendlyHistoryError("Expected arrays for marks and content", ZhStrings),
        )
        assertEquals(
            ZhStrings.articleHistoryErrorInvalidMetadata,
            friendlyHistoryError("Invalid article metadata", ZhStrings),
        )
        assertEquals(ZhStrings.articleHistoryErrorGeneric, friendlyHistoryError("", ZhStrings))
        assertEquals(
            ZhStrings.articleHistoryErrorGeneric,
            friendlyHistoryError("Unexpected English failure", ZhStrings),
        )
        assertEquals("自定义兜底", friendlyHistoryError("boom", ZhStrings, "自定义兜底"))
        assertEquals(
            ZhStrings.articleHistoryErrorNotSynced,
            friendlyHistoryError(ArticleHistoryException(HistoryClientError.NOT_SYNCED), ZhStrings),
        )
        assertEquals(
            ZhStrings.articleHistoryErrorGeneric,
            friendlyHistoryError("尚未同步到协作服务器", ZhStrings),
        )
        assertTrue(isProposalNameConflict(IllegalStateException("Choose a distinct proposal name.")))
        assertFalse(
            isProposalNameConflict(IllegalStateException(ZhStrings.articleHistoryErrorProposalNameTaken)),
        )
        assertFalse(isProposalNameConflict(null))
    }

    @Test
    fun parsesSnapshotDocumentWordCountAndSummary() {
        val document =
            TiptapDocument(
                listOf(
                    TiptapParagraph(
                        blockId = "p1",
                        content = listOf(TiptapText("你好 world and some more text for summary")),
                    ),
                ),
            )
        val snapshot =
            parseRevisionSnapshot(
                buildJsonObject {
                    put("title", "标题")
                    put("content", TiptapCodec.encode(document))
                },
            )
        assertEquals("标题", snapshot.title)
        assertNotNull(snapshot.document)
        assertEquals(9, snapshot.wordCount)
        assertTrue(snapshot.summary.startsWith("你好 world"))

        assertFailsWith<IllegalArgumentException> {
            parseRevisionSnapshot(buildJsonObject { put("title", "坏版本") })
        }

        val nested =
            TiptapDocument(
                listOf(
                    TiptapBulletList(
                        items =
                            listOf(
                                TiptapListItem(listOf(TiptapParagraph(content = listOf(TiptapText("Hello"))))),
                                TiptapListItem(listOf(TiptapParagraph(content = listOf(TiptapText("World"))))),
                            ),
                    ),
                ),
            )
        val nestedSnapshot =
            parseRevisionSnapshot(
                buildJsonObject {
                    put("title", "列表")
                    put("content", TiptapCodec.encode(nested))
                },
            )
        assertEquals("Hello World", nestedSnapshot.summary)
        assertEquals(2, nestedSnapshot.wordCount)

        val longSnapshot =
            parseRevisionSnapshot(
                buildJsonObject {
                    put("title", "长文")
                    put(
                        "content",
                        TiptapCodec.encode(TiptapDocument(listOf(TiptapParagraph(content = listOf(TiptapText("字".repeat(100))))))),
                    )
                },
            )
        assertEquals(72, longSnapshot.summary.removeSuffix("…").length)
        assertTrue(longSnapshot.summary.endsWith("…"))

        assertEquals(3, countEditorWords("你好 world"))
        assertEquals(0, countEditorWords("   "))
        assertEquals(4, countEditorWords("word-word word: word"))
        assertEquals(4, countEditorWords("かなカナ"))
        assertEquals(2, countEditorWords("한글"))
        assertEquals(0, countEditorWords("🙂🙂"))
    }

    @Test
    fun keepsMainLineSeparateFromProposalRevisions() {
        val main = ProposalBranch("art", "main-room", "main", "main-rev", null, null, null, null, null)
        val revision =
            RevisionSummary(
                id = "main-rev",
                parentId = null,
                mergeParentId = null,
                createdAt = "",
                authorName = null,
                title = "主线",
            )
        val revisions =
            listOf(
                revision,
                RevisionSummary("prop-rev", "main-rev", null, "", null, "提案"),
            )
        val data =
            ArticleHistoryList(
                owner = false,
                canEdit = false,
                articleId = "art",
                publishedRevisionId = null,
                branches = listOf(main),
                revisions = revisions,
            )
        assertEquals(listOf("main-rev"), data.mainLineRevisions().map { it.id })

        val missingHead =
            data.copy(branches = listOf(main.copy(headRevisionId = "missing")))
        assertTrue(missingHead.mainLineRevisions().isEmpty())

        val noMainBranch = data.copy(branches = emptyList())
        assertTrue(noMainBranch.mainLineRevisions().isEmpty())

        val cycleRevisions =
            listOf(
                RevisionSummary("r2", "r3", null, "", null, "2"),
                RevisionSummary("r3", "r2", null, "", null, "3"),
                RevisionSummary("other", null, null, "", null, "其他"),
            )
        val cycle =
            data.copy(
                branches = listOf(main.copy(headRevisionId = "r2")),
                revisions = cycleRevisions,
            )
        assertEquals(listOf("r2", "r3"), cycle.mainLineRevisions().map { it.id })
    }

    @Test
    fun reviewerSeesTheSubmittedRevisionAfterTheProposalChanges() {
        val proposal =
            ProposalBranch(
                id = "branch",
                roomId = "room",
                name = "提案",
                headRevisionId = "new",
                reviewRevisionId = "old",
                reviewStatus = "pending",
                reviewerId = "reviewer",
                editorId = "editor",
                reviewerUsername = "lin",
            )
        val oldRevision = RevisionSummary("old", "parent", null, "", null, "上次送审")
        val newRevision = RevisionSummary("new", "parent", null, "", null, "新版本")
        val revisions = listOf(oldRevision, newRevision)
        val reviewerList =
            ArticleHistoryList(
                owner = false,
                canEdit = false,
                articleId = "article",
                publishedRevisionId = null,
                branches = listOf(proposal),
                revisions = revisions,
            )
        val ownerList = reviewerList.copy(owner = true)
        assertEquals("old", reviewerList.visibleProposalRevision(proposal, "reviewer")?.id)
        assertEquals("new", ownerList.visibleProposalRevision(proposal, "owner")?.id)
        assertEquals("new", reviewerList.visibleProposalRevision(proposal, "editor")?.id)
        assertEquals("new", reviewerList.visibleProposalRevision(proposal, null)?.id)
        val reviewerOnlyRevision = reviewerList.copy(revisions = listOf(oldRevision))
        assertEquals("old", reviewerOnlyRevision.visibleProposalRevision(proposal, "reviewer")?.id)
        assertEquals(ProposalStatus.OUTDATED, proposal.status())
        assertFalse(canReviewProposal(proposal, owner = false, currentUserId = "reviewer"))
        assertFalse(canReviewProposal(proposal, owner = true, currentUserId = "owner"))
        assertTrue(proposalNeedsAction(proposal, owner = true, currentUserId = "owner"))
        assertFalse(proposalNeedsAction(proposal, owner = false, currentUserId = "reviewer"))
    }

    @Test
    fun readsCanonicalListShapeBuiltFromJsonBuilders() {
        val json =
            buildJsonObject {
                put("owner", false)
                put("canEdit", true)
                put("articleId", "art")
                put("publishedRevisionId", "rev-1")
                putJsonArray("branches") {
                    add(
                        buildJsonObject {
                            put("id", "art")
                            put("room_id", "main-room")
                            put("name", "main")
                            put("head_revision_id", "rev-1")
                        },
                    )
                }
                putJsonArray("revisions") {
                    add(
                        buildJsonObject {
                            put("id", "rev-1")
                            put("parent_id", null as String?)
                            put("merge_parent_id", null as String?)
                            put("created_at", "2026-01-01T00:00:00Z")
                            put("author_name", "wood")
                            put("title", "初稿")
                        },
                    )
                }
            }
        val data = parseArticleHistoryList(json)
        assertFalse(data.owner)
        assertTrue(data.canEdit)
        assertEquals(listOf("rev-1"), data.mainLineRevisions().map { it.id })
        assertEquals("初稿", data.revisionTitle("rev-1", ZhStrings))
        assertNull(data.mainHeadId?.let { data.proposals.firstOrNull() })
    }
}
