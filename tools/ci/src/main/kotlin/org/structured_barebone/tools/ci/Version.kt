package org.structured_barebone.tools.ci

/** A dotted numeric version with an optional suffix (`33.5.0-jre`). Pre-releases parse, but are never [isStable]. */
class Version private constructor(val text: String, private val numbers: List<Long>, val suffix: String) : Comparable<Version> {
    val major: Long get() = numbers.first()

    /** Only plain numeric versions and the suffixes publishers use for final releases count as stable. */
    val isStable: Boolean get() = suffix.lowercase() in STABLE_SUFFIXES

    override fun compareTo(other: Version): Int {
        for (i in 0 until maxOf(numbers.size, other.numbers.size)) {
            val order = numbers.getOrElse(i) { 0 }.compareTo(other.numbers.getOrElse(i) { 0 })
            if (order != 0) return order
        }
        return 0
    }

    override fun equals(other: Any?) = other is Version && other.text == text
    override fun hashCode() = text.hashCode()
    override fun toString() = text

    companion object {
        private val STABLE_SUFFIXES = setOf("", "-jre", "-android", ".final", ".release", ".ga")
        private val PATTERN = Regex("^v?(\\d{1,18}(?:\\.\\d{1,18})*)(.*)$")

        fun parse(text: String): Version? {
            val match = PATTERN.find(text.trim()) ?: return null
            return Version(text.trim(), match.groupValues[1].split('.').map(String::toLong), match.groupValues[2])
        }
    }
}
