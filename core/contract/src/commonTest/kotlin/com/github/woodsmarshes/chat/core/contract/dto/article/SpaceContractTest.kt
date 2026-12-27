package com.github.woodsmarshes.chat.core.contract.dto.article

import com.github.woodsmarshes.chat.core.contract.serialization.ProjectJson
import com.github.woodsmarshes.chat.core.contract.serialization.ProjectProtobuf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * Guards the space wire contract: [SpaceMode] replaces hand-compared mode strings,
 * [changes] returns structured [SpaceChange] values instead of English sentences, and
 * [SpaceArticleChoice] carries readable version labels in protobuf fields 4 and 5.
 */
class SpaceContractTest {
    private val t0 = Instant.fromEpochSeconds(1_700_000_000)

    private fun entry(
        id: Int,
        label: String,
        parentId: Uuid? = null,
        revisionId: Uuid? = null,
        tags: List<String> = emptyList(),
        numbered: Boolean = true,
    ) = SpaceEntry(
        id = Uuid.parse("00000000-0000-0000-0000-00000000000$id"),
        label = label,
        parentId = parentId,
        articleId = Uuid.parse("00000000-0000-0000-0000-0000000000a$id"),
        revisionId = revisionId,
        tags = tags,
        numbered = numbered,
    )

    private fun release(
        manifest: SpaceManifest,
        state: SpaceReviewState = SpaceReviewState.PENDING,
    ) = SpaceRelease(Uuid.parse("00000000-0000-0000-0000-0000000000f0"), manifest, state)

    // ── SpaceMode ───────────────────────────────────────────────────────

    @Test
    fun `mode parses legacy lowercase wire values`() {
        assertEquals(SpaceMode.LIST, SpaceMode.fromWire("list"))
        assertEquals(SpaceMode.FEED, SpaceMode.fromWire("feed"))
        assertEquals(SpaceMode.MANAGE, SpaceMode.fromWire("MANAGE"))
        assertEquals(SpaceMode.RESTRICTED, SpaceMode.fromWire("restricted"))
    }

    @Test
    fun `unknown mode falls back to the space list`() {
        assertEquals(SpaceMode.LIST, SpaceMode.fromWire(""))
        assertEquals(SpaceMode.LIST, SpaceMode.fromWire("nonsense"))
    }

    @Test
    fun `mode serializes as the lowercase wire name`() {
        // Navigation keys are persisted in saved state, and `mode` used to be a plain String.
        assertEquals("\"list\"", ProjectJson.encodeToString(SpaceMode.serializer(), SpaceMode.LIST))
        assertEquals("\"review\"", ProjectJson.encodeToString(SpaceMode.serializer(), SpaceMode.REVIEW))
    }

    @Test
    fun `mode decodes a legacy lowercase string and an unknown one`() {
        assertEquals(SpaceMode.MANAGE, ProjectJson.decodeFromString(SpaceMode.serializer(), "\"manage\""))
        assertEquals(SpaceMode.LIST, ProjectJson.decodeFromString(SpaceMode.serializer(), "\"nonsense\""))
    }

    @Test
    fun `mode round-trips through protobuf as a string`() {
        for (mode in SpaceMode.entries) {
            val bytes = ProjectProtobuf.encodeToByteArray(SpaceMode.serializer(), mode)
            assertEquals(mode, ProjectProtobuf.decodeFromByteArray(SpaceMode.serializer(), bytes))
        }
    }

    @Test
    fun `only release faces read a release`() {
        assertTrue(SpaceMode.PUBLIC.reads)
        assertTrue(SpaceMode.RESTRICTED.reads)
        assertTrue(SpaceMode.REVIEW.reads)
        assertFalse(SpaceMode.LIST.reads)
        assertFalse(SpaceMode.FEED.reads)
        assertFalse(SpaceMode.MANAGE.reads)
    }

    @Test
    fun `only member-only faces are restricted`() {
        assertTrue(SpaceMode.RESTRICTED.restricted)
        assertTrue(SpaceMode.REVIEW.restricted)
        assertFalse(SpaceMode.PUBLIC.restricted)
        assertFalse(SpaceMode.MANAGE.restricted)
    }

    // ── changes() ───────────────────────────────────────────────────────

    @Test
    fun `first release reports the space fields and every entry as added`() {
        val chapter = entry(1, "Chapter one")
        val current = release(SpaceManifest(title = "Book", entries = listOf(chapter)))

        val changes = current.changes(null)

        // No baseline: space-level fields report a null `before` so clients can render "— → value".
        assertEquals(
            listOf(
                SpaceChange(SpaceChangeKind.TITLE, "Book", null, "Book"),
                SpaceChange(SpaceChangeKind.VISIBILITY, "Book", null, "false"),
                SpaceChange(SpaceChangeKind.DISCOVERABLE, "Book", null, "false"),
                SpaceChange(SpaceChangeKind.ADDED, "Chapter one"),
            ),
            changes,
        )
    }

    @Test
    fun `title and visibility changes carry before and after values`() {
        val previous = release(SpaceManifest(title = "Old", isPublic = false))
        val current = release(SpaceManifest(title = "New", isPublic = true))

        val changes = current.changes(previous)

        assertEquals(
            listOf(
                SpaceChange(SpaceChangeKind.TITLE, "New", "Old", "New"),
                SpaceChange(SpaceChangeKind.VISIBILITY, "New", "false", "true"),
            ),
            changes,
        )
    }

    @Test
    fun `renamed moved and version changes are reported per entry`() {
        val first = entry(1, "One")
        val second = entry(2, "Two", revisionId = Uuid.parse("00000000-0000-0000-0000-0000000000a1"))
        val previous = release(SpaceManifest(title = "Book", entries = listOf(first, second)))
        val current =
            release(
                SpaceManifest(
                    title = "Book",
                    entries =
                        listOf(
                            second.copy(revisionId = Uuid.parse("00000000-0000-0000-0000-0000000000a2")),
                            first.copy(label = "First"),
                        ),
                ),
            )

        val changes = current.changes(previous)

        assertEquals(
            listOf(
                SpaceChange(SpaceChangeKind.MOVED, "Two"),
                SpaceChange(SpaceChangeKind.VERSION, "Two"),
                SpaceChange(SpaceChangeKind.RENAMED, "First", "One", "First"),
                SpaceChange(SpaceChangeKind.MOVED, "First"),
            ),
            changes,
        )
    }

    @Test
    fun `version changes never leak a raw revision id`() {
        val before = entry(1, "One", revisionId = Uuid.parse("00000000-0000-0000-0000-0000000000a1"))
        val after = before.copy(revisionId = Uuid.parse("00000000-0000-0000-0000-0000000000a2"))
        val previous = release(SpaceManifest(title = "Book", entries = listOf(before)))
        val current = release(SpaceManifest(title = "Book", entries = listOf(after)))

        val change = current.changes(previous).single()

        assertEquals(SpaceChangeKind.VERSION, change.kind)
        assertEquals("One", change.label)
        assertNull(change.before)
        assertNull(change.after)
    }

    @Test
    fun `removed entries are reported and tag edits keep both lists`() {
        val kept = entry(1, "Kept")
        val dropped = entry(2, "Dropped")
        val previous = release(SpaceManifest(title = "Book", entries = listOf(kept, dropped)))
        val current = release(SpaceManifest(title = "Book", entries = listOf(kept.copy(tags = listOf("draft")))))

        val changes = current.changes(previous)

        assertEquals(
            listOf(
                SpaceChange(SpaceChangeKind.REMOVED, "Dropped"),
                SpaceChange(SpaceChangeKind.TAGS, "Kept", "", "draft"),
            ),
            changes,
        )
    }

    @Test
    fun `added entries are labelled with their full breadcrumb`() {
        val group = entry(1, "Part one")
        val chapter = entry(2, "Chapter one", parentId = group.id)
        val previous = release(SpaceManifest(title = "Book", entries = listOf(group)))
        val current = release(SpaceManifest(title = "Book", entries = listOf(group, chapter)))

        val added = current.changes(previous).single()

        assertEquals(SpaceChangeKind.ADDED, added.kind)
        assertEquals("Part one / Chapter one", added.label)
    }

    // ── SpaceArticleChoice wire compatibility ────────────────────────────

    @Test
    fun `version choice round-trips through both wire formats`() {
        val choice =
            SpaceArticleChoice(
                articleId = Uuid.parse("00000000-0000-0000-0000-0000000000b1"),
                title = "Chapter one",
                revisionId = Uuid.parse("00000000-0000-0000-0000-0000000000b2"),
                createdAt = t0,
                published = true,
            )

        assertEquals(
            choice,
            ProjectJson.decodeFromString(
                SpaceArticleChoice.serializer(),
                ProjectJson.encodeToString(SpaceArticleChoice.serializer(), choice),
            ),
        )
        assertEquals(
            choice,
            ProjectProtobuf.decodeFromByteArray(
                SpaceArticleChoice.serializer(),
                ProjectProtobuf.encodeToByteArray(SpaceArticleChoice.serializer(), choice),
            ),
        )
    }

    @Test
    fun `version choice decodes a payload without the new fields`() {
        val legacy =
            SpaceArticleChoice(
                articleId = Uuid.parse("00000000-0000-0000-0000-0000000000b1"),
                title = "Chapter one",
                revisionId = Uuid.parse("00000000-0000-0000-0000-0000000000b2"),
            )
        val bytes = ProjectProtobuf.encodeToByteArray(SpaceArticleChoice.serializer(), legacy)

        val decoded = ProjectProtobuf.decodeFromByteArray(SpaceArticleChoice.serializer(), bytes)

        assertNull(decoded.createdAt)
        assertFalse(decoded.published)
        assertEquals(legacy, decoded)
    }

    @Test
    fun `chapter numbers follow directory order and skip opted out entries`() {
        val volume = entry(1, "Volume one").copy(articleId = null, revisionId = null)
        val first = entry(2, "One", parentId = volume.id)
        val skipped = entry(3, "Skipped", numbered = false)
        val second = entry(4, "Two", parentId = volume.id)
        val hiddenVolume = entry(5, "Appendix").copy(articleId = null, revisionId = null, numbered = false)
        val hidden = entry(6, "Hidden", parentId = hiddenVolume.id)
        val manifest =
            SpaceManifest(
                title = "Book",
                entries = listOf(volume, first, second, skipped, hiddenVolume, hidden),
            )

        val numbers = manifest.chapterNumbers()

        assertEquals(mapOf(first.id to 1, second.id to 2), numbers)
    }

    @Test
    fun `insert and move helpers keep explicit positions`() {
        val first = entry(1, "One")
        val second = entry(2, "Two")
        val inserted = entry(3, "Inserted")
        val base = SpaceManifest(title = "Book", entries = listOf(first, second))

        val withInsert = base.insertEntry(inserted, beforeId = second.id)
        assertEquals(listOf(first.id, inserted.id, second.id), withInsert.entries.map { it.id })

        val volume = entry(4, "Volume").copy(articleId = null, revisionId = null)
        val withVolume = withInsert.insertEntry(volume)
        val moved = withVolume.moveEntryTo(inserted.id, volume.id)
        assertEquals(volume.id, moved.entries.first { it.id == inserted.id }.parentId)
        assertEquals(inserted.id, moved.entries.last().id)
        assertEquals(moved, moved.moveEntryTo(volume.id, inserted.id), "moving a parent under its child must be rejected")
    }

    @Test
    fun `description changes are part of release diffs`() {
        val previous = release(SpaceManifest(title = "Book", description = "Old"))
        val current = release(SpaceManifest(title = "Book", description = "New"))

        val change = current.changes(previous).single()

        assertEquals(SpaceChangeKind.DESCRIPTION, change.kind)
        assertEquals("Old", change.before)
        assertEquals("New", change.after)
    }

    @Test
    fun `numbering changes are reported`() {
        val chapter = entry(1, "Chapter")
        val previous = release(SpaceManifest(title = "Book", entries = listOf(chapter)))
        val current = release(SpaceManifest(title = "Book", entries = listOf(chapter.copy(numbered = false))))

        val change = current.changes(previous).single()

        assertEquals(SpaceChange(SpaceChangeKind.NUMBERING, "Chapter", "true", "false"), change)
    }

    @Test
    fun `inserting a sibling does not report existing entries as moved`() {
        val first = entry(1, "One")
        val second = entry(2, "Two")
        val inserted = entry(3, "Inserted")
        val previous = release(SpaceManifest(title = "Book", entries = listOf(first, second)))
        val current = release(SpaceManifest(title = "Book", entries = listOf(inserted, first, second)))

        val changes = current.changes(previous)

        assertEquals(listOf(SpaceChange(SpaceChangeKind.ADDED, "Inserted")), changes)
    }

    @Test
    fun `deleting a sibling does not report remaining entries as moved`() {
        val first = entry(1, "One")
        val second = entry(2, "Two")
        val previous = release(SpaceManifest(title = "Book", entries = listOf(first, second)))
        val current = release(SpaceManifest(title = "Book", entries = listOf(second)))

        val changes = current.changes(previous)

        assertEquals(listOf(SpaceChange(SpaceChangeKind.REMOVED, "One")), changes)
    }

    @Test
    fun `summary helpers count nested volumes and descendant chapters`() {
        val volume = entry(1, "Volume").copy(articleId = null, revisionId = null)
        val nested = entry(2, "Nested").copy(articleId = null, revisionId = null, parentId = volume.id)
        val chapter = entry(3, "Chapter", parentId = nested.id)
        val manifest = SpaceManifest(title = "Book", entries = listOf(volume, nested, chapter))

        assertEquals(2, manifest.volumeCount())
        assertEquals(1, manifest.chapterCount())
        assertEquals(1, manifest.descendantChapterCount(volume.id))
        assertEquals(1, manifest.descendantChapterCount(nested.id))
    }
}
