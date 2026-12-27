package com.github.woodsmarshes.chat.feature.article.ui

import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

class SpaceRouteTest {
    private val bookA = Uuid.parse("00000000-0000-0000-0000-0000000000a1")
    private val bookB = Uuid.parse("00000000-0000-0000-0000-0000000000a2")
    private val chapterOne = Uuid.parse("00000000-0000-0000-0000-0000000000c1")
    private val chapterTwo = Uuid.parse("00000000-0000-0000-0000-0000000000c2")
    private val releaseId = Uuid.parse("00000000-0000-0000-0000-0000000000d1")

    @Test
    fun `invalid list mode with a space id opens the workspace`() {
        val route = SpaceRoute(spaceId = bookA, mode = SpaceMode.LIST)

        assertEquals(SpaceMode.MANAGE, route.effectiveMode)
        assertEquals("manage-$bookA", route.stateKey)
    }

    @Test
    fun `reader catalog and chapters keep a real back stack`() {
        val home = SpaceRoute()
        val workspace = SpaceRoute(spaceId = bookA, mode = SpaceMode.MANAGE)
        val catalog = SpaceRoute(spaceId = bookA, mode = SpaceMode.RESTRICTED)
        val chapter = SpaceRoute(spaceId = bookA, mode = SpaceMode.RESTRICTED, entryId = chapterOne, releaseId = releaseId)

        var stack = pushSpaceRoute(listOf(home), workspace)
        stack = pushSpaceRoute(stack, catalog)
        stack = pushSpaceRoute(stack, chapter)

        assertEquals(listOf(home, workspace, catalog, chapter), stack)

        // Previous/next replaces the current chapter so back still returns to the catalog.
        val nextChapter =
            SpaceRoute(spaceId = bookA, mode = SpaceMode.RESTRICTED, entryId = chapterTwo, releaseId = releaseId)
        val replaced = pushSpaceRoute(stack, nextChapter)
        assertEquals(listOf(home, workspace, catalog, nextChapter), replaced)

        // "Back to directory" pops to the existing catalog route instead of stacking another one.
        val backToCatalog =
            pushSpaceRoute(
                replaced,
                SpaceRoute(spaceId = bookA, mode = SpaceMode.RESTRICTED, entryId = null, releaseId = releaseId),
            )
        assertEquals(listOf(home, workspace, catalog), backToCatalog)
    }

    @Test
    fun `opening another book keeps the previous stack isolated`() {
        val home = SpaceRoute()
        val bookAWorkspace = SpaceRoute(spaceId = bookA, mode = SpaceMode.MANAGE)
        val bookBCatalog = SpaceRoute(spaceId = bookB, mode = SpaceMode.PUBLIC)

        val stack = pushSpaceRoute(listOf(home, bookAWorkspace), bookBCatalog)

        assertEquals(listOf(home, bookAWorkspace, bookBCatalog), stack)
    }
}
