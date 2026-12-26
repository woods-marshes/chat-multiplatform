package com.github.woodsmarshes.chat.core.document.collab

import com.github.woodsmarshes.chat.core.yjs.Subscription
import com.github.woodsmarshes.chat.core.yjs.YDoc
import com.github.woodsmarshes.chat.core.yjs.YMap

/**
 * Typed access to the `article-metadata` Y.Map shared by Web and native editors.
 *
 * Supported keys match the server contract: `title`, `excerpt` and `coverImage`.
 */
class TiptapYjsMetadata(
    private val doc: YDoc,
    private val localOrigin: Any? = null,
) {
    val map: YMap = doc.getMap(TiptapYjsNames.METADATA)

    var title: String
        get() = map.get(TiptapYjsNames.TITLE) as? String ?: ""
        set(value) = setValue(TiptapYjsNames.TITLE, value)

    var excerpt: String?
        get() = map.get(TiptapYjsNames.EXCERPT) as? String
        set(value) = setNullableValue(TiptapYjsNames.EXCERPT, value)

    var coverImage: String?
        get() = map.get(TiptapYjsNames.COVER_IMAGE) as? String
        set(value) = setNullableValue(TiptapYjsNames.COVER_IMAGE, value)

    fun setTitle(
        value: String,
        origin: Any? = localOrigin,
    ) {
        if (map.get(TiptapYjsNames.TITLE) == value) return
        doc.transact(origin = origin) { map.set(TiptapYjsNames.TITLE, value) }
    }

    fun observe(listener: () -> Unit): Subscription = map.observe { listener() }

    private fun setValue(
        key: String,
        value: String,
    ) {
        if (map.get(key) == value) return
        doc.transact(origin = localOrigin) { map.set(key, value) }
    }

    private fun setNullableValue(
        key: String,
        value: String?,
    ) {
        val current = map.get(key)
        if (current == value) return
        doc.transact(origin = localOrigin) {
            if (value == null) {
                map.delete(key)
            } else {
                map.set(key, value)
            }
        }
    }
}
