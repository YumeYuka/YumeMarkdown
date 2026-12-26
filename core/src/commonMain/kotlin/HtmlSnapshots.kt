/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.core

internal fun <T> freeze(values: Collection<T>): List<T> =
    if (values.isEmpty()) emptyList() else SnapshotList(values)

internal fun <K, V> freezeMap(values: Map<K, V>): Map<K, V> =
    if (values.isEmpty()) emptyMap() else SnapshotMap(values)

private class SnapshotList<T>(values: Collection<T>) : AbstractList<T>(), RandomAccess {
    private val snapshot = ArrayList(values)

    override val size: Int get() = snapshot.size

    override fun get(index: Int): T = snapshot[index]
}

private class SnapshotMap<K, V>(values: Map<K, V>) : AbstractMap<K, V>() {
    private val snapshot = LinkedHashMap(values)

    override val size: Int get() = snapshot.size

    override fun containsKey(key: K): Boolean = snapshot.containsKey(key)

    override fun get(key: K): V? = snapshot[key]

    override val entries: Set<Map.Entry<K, V>> = object : AbstractSet<Map.Entry<K, V>>() {
        override val size: Int get() = snapshot.size

        override fun contains(element: Map.Entry<K, V>): Boolean = snapshot.entries.contains(element)

        override fun iterator(): Iterator<Map.Entry<K, V>> = object : Iterator<Map.Entry<K, V>> {
            private val source = snapshot.entries.iterator()

            override fun hasNext(): Boolean = source.hasNext()

            override fun next(): Map.Entry<K, V> {
                val entry = source.next()
                return SnapshotEntry(entry.key, entry.value)
            }
        }
    }
}

private class SnapshotEntry<K, V>(override val key: K, override val value: V) : Map.Entry<K, V> {
    override fun equals(other: Any?): Boolean =
        other is Map.Entry<*, *> && key == other.key && value == other.value

    override fun hashCode(): Int = key.hashCode() xor value.hashCode()

    override fun toString(): String = "$key=$value"
}
