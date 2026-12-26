package com.github.woodsmarshes.chat.core.yjs

/**
 * Sorted map keyed by [Long], backed by parallel arrays so the library can keep deterministic
 * client/clock ordering without depending on JVM collections.
 */
internal class LongTreeMap<V> {
    private val keys = ArrayList<Long>()
    private val values = ArrayList<V>()

    val size: Int get() = keys.size

    operator fun set(
        key: Long,
        value: V,
    ) {
        put(key, value)
    }

    private fun locate(key: Long): Int {
        var low = 0
        var high = keys.size - 1
        while (low <= high) {
            val middle = (low + high) ushr 1
            val current = keys[middle]
            if (current < key) {
                low = middle + 1
            } else if (current > key) {
                high = middle - 1
            } else {
                return middle
            }
        }
        return -(low + 1)
    }

    operator fun get(key: Long): V? {
        val index = locate(key)
        return if (index >= 0) values[index] else null
    }

    fun put(
        key: Long,
        value: V,
    ): V? {
        val index = locate(key)
        if (index >= 0) {
            val previous = values[index]
            values[index] = value
            return previous
        }
        val insertion = -index - 1
        keys.add(insertion, key)
        values.add(insertion, value)
        return null
    }

    fun remove(key: Long): V? {
        val index = locate(key)
        if (index < 0) return null
        keys.removeAt(index)
        return values.removeAt(index)
    }

    fun clear() {
        keys.clear()
        values.clear()
    }

    fun firstEntry(): Map.Entry<Long, V>? = if (keys.isEmpty()) null else LongMapEntry(keys[0], values[0])

    fun lastEntry(): Map.Entry<Long, V>? = if (keys.isEmpty()) null else LongMapEntry(keys[keys.lastIndex], values[values.lastIndex])

    fun floorEntry(key: Long): Map.Entry<Long, V>? {
        val index = locate(key)
        val position = if (index >= 0) index else -index - 2
        return if (position < 0) null else LongMapEntry(keys[position], values[position])
    }

    fun ceilingEntry(key: Long): Map.Entry<Long, V>? {
        val index = locate(key)
        val position = if (index >= 0) index else -index - 1
        return if (position >= keys.size) null else LongMapEntry(keys[position], values[position])
    }

    fun lowerEntry(key: Long): Map.Entry<Long, V>? {
        val index = locate(key)
        val position = if (index >= 0) index - 1 else -index - 2
        return if (position < 0) null else LongMapEntry(keys[position], values[position])
    }

    fun higherEntry(key: Long): Map.Entry<Long, V>? {
        val index = locate(key)
        val position = if (index >= 0) index + 1 else -index - 1
        return if (position >= keys.size) null else LongMapEntry(keys[position], values[position])
    }

    fun entries(): List<Map.Entry<Long, V>> = List(keys.size) { index -> LongMapEntry(keys[index], values[index]) }

    fun values(): List<V> = values.toList()
}

private class LongMapEntry<V>(
    override val key: Long,
    override val value: V,
) : Map.Entry<Long, V>

/** Minimal binary min-heap matching the `poll`/`add` subset of `java.util.PriorityQueue` used here. */
internal class CommonPriorityQueue<T>(
    private val comparator: Comparator<T>,
) {
    private val heap = ArrayList<T>()

    val isEmpty: Boolean get() = heap.isEmpty()
    val isNotEmpty: Boolean get() = heap.isNotEmpty()

    fun add(value: T) {
        heap.add(value)
        var index = heap.lastIndex
        while (index > 0) {
            val parent = (index - 1) ushr 1
            if (comparator.compare(heap[index], heap[parent]) >= 0) break
            val swap = heap[index]
            heap[index] = heap[parent]
            heap[parent] = swap
            index = parent
        }
    }

    fun addAll(values: Iterable<T>) {
        values.forEach(::add)
    }

    fun poll(): T? {
        if (heap.isEmpty()) return null
        val result = heap[0]
        val last = heap.removeAt(heap.lastIndex)
        if (heap.isNotEmpty()) {
            heap[0] = last
            var index = 0
            while (true) {
                val left = index * 2 + 1
                if (left >= heap.size) break
                val right = left + 1
                var smallest = left
                if (right < heap.size && comparator.compare(heap[right], heap[left]) < 0) smallest = right
                if (comparator.compare(heap[smallest], heap[index]) >= 0) break
                val swap = heap[index]
                heap[index] = heap[smallest]
                heap[smallest] = swap
                index = smallest
            }
        }
        return result
    }
}

internal fun <K : Comparable<K>, V> Map<K, V>.toSortedMap(): MutableMap<K, V> {
    val sorted = entries.sortedBy { entry -> entry.key }
    return sorted.associateTo(linkedMapOf()) { entry -> entry.key to entry.value }
}

internal fun <K, V> Map<K, V>.toSortedMap(comparator: Comparator<in K>): MutableMap<K, V> {
    val sorted = entries.sortedWith { left, right -> comparator.compare(left.key, right.key) }
    return sorted.associateTo(linkedMapOf()) { entry -> entry.key to entry.value }
}

internal fun <T : Comparable<T>> Iterable<T>.toSortedSet(): MutableSet<T> = sorted().toCollection(linkedSetOf())

internal fun <K : Comparable<K>, V> sortedMapOf(): MutableMap<K, V> = SortedKeyMap()

/** Insertion-sorted map for comparable keys, replacing `java.util.TreeMap` in common code. */
internal class SortedKeyMap<K : Comparable<K>, V> : AbstractMutableMap<K, V>() {
    private val keyList = ArrayList<K>()
    private val valueList = ArrayList<V>()

    override val size: Int get() = keyList.size

    private fun locate(key: K): Int {
        var low = 0
        var high = keyList.size - 1
        while (low <= high) {
            val middle = (low + high) ushr 1
            val order = keyList[middle].compareTo(key)
            if (order < 0) {
                low = middle + 1
            } else if (order > 0) {
                high = middle - 1
            } else {
                return middle
            }
        }
        return -(low + 1)
    }

    override fun get(key: K): V? {
        val index = locate(key)
        return if (index >= 0) valueList[index] else null
    }

    override fun containsKey(key: K): Boolean = locate(key) >= 0

    override fun put(
        key: K,
        value: V,
    ): V? {
        val index = locate(key)
        if (index >= 0) {
            val previous = valueList[index]
            valueList[index] = value
            return previous
        }
        val insertion = -index - 1
        keyList.add(insertion, key)
        valueList.add(insertion, value)
        return null
    }

    override fun remove(key: K): V? {
        val index = locate(key)
        if (index < 0) return null
        keyList.removeAt(index)
        return valueList.removeAt(index)
    }

    override fun clear() {
        keyList.clear()
        valueList.clear()
    }

    override val entries: MutableSet<MutableMap.MutableEntry<K, V>>
        get() = List(keyList.size) { index -> SortedKeyEntry(keyList[index], valueList[index]) }.toMutableSet()
}

private class SortedKeyEntry<K, V>(
    override val key: K,
    override var value: V,
) : MutableMap.MutableEntry<K, V> {
    override fun setValue(newValue: V): V {
        val previous = value
        value = newValue
        return previous
    }
}

internal class IdentityKeyMap<K : Any, V> {
    private val keys = ArrayList<K>()
    private val values = ArrayList<V>()

    fun putIfAbsent(
        key: K,
        value: V,
    ) {
        for (index in keys.indices) if (keys[index] === key) return
        keys.add(key)
        values.add(value)
    }

    fun forEach(action: (K, V) -> Unit) {
        for (index in keys.indices) action(keys[index], values[index])
    }
}

internal data class ShareEntry(
    override val key: String,
    override val value: AbstractYType,
) : Map.Entry<String, AbstractYType>
