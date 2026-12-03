package com.github.woodsmarshes.chat.core.contract.dto.article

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

fun SpaceManifest.breadcrumb(id: Uuid): List<SpaceEntry> {
    val indexed = entries.associateBy { it.id }
    val result = mutableListOf<SpaceEntry>()
    var current = indexed[id]
    while (current != null && result.none { it.id == current?.id }) {
        result.add(current)
        current = indexed[current.parentId]
    }
    return result.asReversed()
}

fun SpaceRelease.changes(previous: SpaceRelease?): List<String> {
    val old = previous?.manifest
    val before = old?.entries.orEmpty().associateBy { it.id }
    val after = manifest.entries.associateBy { it.id }
    val oldOrders = old?.entries.orEmpty().groupBy { it.parentId }
    val newOrders = manifest.entries.groupBy { it.parentId }
    return buildList {
        if (manifest.title != old?.title) add("Title: ${old?.title ?: "—"} → ${manifest.title}")
        if (manifest.isPublic != old?.isPublic) add(if (manifest.isPublic) "Public release" else "Private release")
        if (manifest.discoverable !=
            old?.discoverable
        ) {
            add(if (manifest.discoverable) "Included in article feed" else "Not included in article feed")
        }
        for (removed in before.values.filter { it.id !in after }) add("Removed: ${removed.label}")
        for (entry in after.values) {
            val prior = before[entry.id]
            if (prior == null) {
                add("Added: ${manifest.breadcrumb(entry.id).joinToString(" / ") { it.label }}")
            } else {
                if (prior.label != entry.label) add("Renamed: ${prior.label} → ${entry.label}")
                val oldNumber = oldOrders[prior.parentId]?.indexOf(prior)
                val newNumber = newOrders[entry.parentId]?.indexOf(entry)
                if (prior.parentId != entry.parentId || oldNumber != newNumber) add("Moved: ${entry.label}")
                if (prior.revisionId != entry.revisionId) {
                    add("Version: ${entry.label} · ${prior.revisionId?.toString()?.take(8)} → ${entry.revisionId?.toString()?.take(8)}")
                }
            }
            if (prior?.tags.orEmpty() != entry.tags) add("Tags: ${entry.label} · ${entry.tags.joinToString()}")
        }
    }
}
