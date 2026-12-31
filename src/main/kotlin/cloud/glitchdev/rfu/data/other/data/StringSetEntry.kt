package cloud.glitchdev.rfu.data.other.data

data class StringSetEntry(
    val strings: MutableSet<String> = mutableSetOf()
) : Entry {
    @Synchronized
    fun add(user: String): Boolean {
        val trimmed = user.trim()
        if (trimmed.isEmpty()) return false
        if (strings.any { it.equals(trimmed, ignoreCase = true) }) return false
        return strings.add(trimmed)
    }

    @Synchronized
    fun remove(user: String): Boolean {
        val trimmed = user.trim()
        return strings.removeIf { it.equals(trimmed, ignoreCase = true) }
    }

    @Synchronized
    fun contains(user: String): Boolean {
        val trimmed = user.trim()
        return strings.any { it.equals(trimmed, ignoreCase = true) }
    }

    @Synchronized
    fun findExact(user: String): String? {
        val trimmed = user.trim()
        return strings.firstOrNull { it.equals(trimmed, ignoreCase = true) }
    }

    @Synchronized
    fun getAll(): List<String> = strings.sortedBy { it.lowercase() }

    @Synchronized
    fun size(): Int = strings.size

    @Synchronized
    fun isEmpty(): Boolean = strings.isEmpty()

    @Synchronized
    fun clear(): Int {
        val count = strings.size
        strings.clear()
        return count
    }
}
