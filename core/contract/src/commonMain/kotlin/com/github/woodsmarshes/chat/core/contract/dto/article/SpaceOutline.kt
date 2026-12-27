package com.github.woodsmarshes.chat.core.contract.dto.article

import kotlinx.serialization.Serializable
import kotlinx.serialization.protobuf.ProtoNumber
import kotlin.uuid.Uuid

fun SpaceManifest.withEntry(entry: SpaceEntry): SpaceManifest =
    copy(entries = if (entries.any { it.id == entry.id }) entries.map { if (it.id == entry.id) entry else it } else entries + entry)

fun SpaceManifest.moveEntry(
    id: Uuid,
    offset: Int,
): SpaceManifest {
    val index = entries.indexOfFirst { it.id == id }
    if (index == -1) return this
    val siblings = entries.indices.filter { entries[it].parentId == entries[index].parentId }
    val other = siblings.getOrNull(siblings.indexOf(index) + offset) ?: return this
    return copy(
        entries =
            entries.toMutableList().apply {
                this[index] = entries[other]
                this[other] = entries[index]
            },
    )
}

/** Inserts a new entry before [beforeId], after [afterId], or at the end when both are null. */
fun SpaceManifest.insertEntry(
    entry: SpaceEntry,
    beforeId: Uuid? = null,
    afterId: Uuid? = null,
): SpaceManifest {
    if (entries.any { it.id == entry.id }) return withEntry(entry)
    val updated =
        entries.toMutableList().apply {
            val beforeIndex = beforeId?.let { id -> indexOfFirst { it.id == id } } ?: -1
            val afterIndex = afterId?.let { id -> indexOfFirst { it.id == id } } ?: -1
            when {
                beforeIndex >= 0 -> add(beforeIndex, entry)
                afterIndex >= 0 -> add(afterIndex + 1, entry)
                else -> add(entry)
            }
        }
    return copy(entries = updated)
}

/** Moves an entry under [parentId] at the end of that parent's children. */
fun SpaceManifest.moveEntryTo(
    id: Uuid,
    parentId: Uuid?,
): SpaceManifest {
    val entry = entries.firstOrNull { it.id == id } ?: return this
    if (parentId != null) {
        val parent = entries.firstOrNull { it.id == parentId } ?: return this
        if (parent.articleId != null) return this
        val seen = mutableSetOf(entry.id)
        var current: SpaceEntry? = parent
        while (current != null) {
            if (!seen.add(current.id)) return this
            current = current.parentId?.let { pid -> entries.firstOrNull { it.id == pid } }
        }
    }
    return copy(entries = entries.filterNot { it.id == id } + entry.copy(parentId = parentId))
}

fun SpaceManifest.breadcrumb(id: Uuid): List<SpaceEntry> {
    val indexed = entries.associateBy { it.id }
    val result = mutableListOf<SpaceEntry>()
    var current = indexed[id]
    while (current != null) {
        val entry = current
        // Guards against a cycle in parentId links.
        if (result.any { it.id == entry.id }) break
        result.add(entry)
        current = indexed[entry.parentId]
    }
    return result.asReversed()
}

@Serializable
enum class SpaceChangeKind {
    TITLE,
    DESCRIPTION,
    VISIBILITY,
    DISCOVERABLE,
    ADDED,
    REMOVED,
    RENAMED,
    MOVED,
    VERSION,
    TAGS,
}

/**
 * One difference between two releases. Structured so each client can render its own wording
 * instead of shipping English sentences from the shared contract.
 */
@Serializable
data class SpaceChange(
    @ProtoNumber(1) val kind: SpaceChangeKind,
    /** Entry label, or the space title for [SpaceChangeKind.TITLE]. */
    @ProtoNumber(2) val label: String,
    @ProtoNumber(3) val before: String? = null,
    @ProtoNumber(4) val after: String? = null,
)

fun SpaceRelease.changes(previous: SpaceRelease?): List<SpaceChange> {
    val old = previous?.manifest
    val before = old?.entries.orEmpty().associateBy { it.id }
    val after = manifest.entries.associateBy { it.id }
    val oldOrders = old?.entries.orEmpty().groupBy { it.parentId }
    val newOrders = manifest.entries.groupBy { it.parentId }
    return buildList {
        if (manifest.title != old?.title) {
            add(SpaceChange(SpaceChangeKind.TITLE, manifest.title, old?.title, manifest.title))
        }
        if (manifest.description != old?.description.orEmpty()) {
            add(
                SpaceChange(
                    SpaceChangeKind.DESCRIPTION,
                    manifest.title,
                    old?.description,
                    manifest.description,
                ),
            )
        }
        if (manifest.isPublic != old?.isPublic) {
            add(SpaceChange(SpaceChangeKind.VISIBILITY, manifest.title, old?.isPublic?.toString(), manifest.isPublic.toString()))
        }
        if (manifest.discoverable != old?.discoverable) {
            add(
                SpaceChange(
                    SpaceChangeKind.DISCOVERABLE,
                    manifest.title,
                    old?.discoverable?.toString(),
                    manifest.discoverable.toString(),
                ),
            )
        }
        for (removed in before.values.filter { it.id !in after }) {
            add(SpaceChange(SpaceChangeKind.REMOVED, removed.label))
        }
        for (entry in after.values) {
            val prior = before[entry.id]
            if (prior == null) {
                add(SpaceChange(SpaceChangeKind.ADDED, manifest.breadcrumb(entry.id).joinToString(" / ") { it.label }))
            } else {
                if (prior.label != entry.label) add(SpaceChange(SpaceChangeKind.RENAMED, entry.label, prior.label, entry.label))
                val oldNumber = oldOrders[prior.parentId]?.indexOf(prior)
                val newNumber = newOrders[entry.parentId]?.indexOf(entry)
                if (prior.parentId != entry.parentId || oldNumber != newNumber) add(SpaceChange(SpaceChangeKind.MOVED, entry.label))
                if (prior.revisionId != entry.revisionId) add(SpaceChange(SpaceChangeKind.VERSION, entry.label))
            }
            if (prior?.tags.orEmpty() != entry.tags) {
                add(SpaceChange(SpaceChangeKind.TAGS, entry.label, prior?.tags?.joinToString(), entry.tags.joinToString()))
            }
        }
    }
}
