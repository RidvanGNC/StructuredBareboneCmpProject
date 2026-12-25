package org.structured_barebone.tools.ci

import java.time.Duration
import java.time.Instant

/** What happens with an update: written by the tool, reported until it is old enough, or left to a person. */
enum class Decision { APPLY, WAIT, DECISION }

data class Choice(val target: Version?, val decision: Decision, val reason: String, val security: Boolean)

/**
 * The update rules, in one place (tools/ci/README.md, "Update policy"):
 * the highest stable version of the same major that is at least [MIN_AGE_DAYS] days old is applied; a version with a known
 * vulnerability is left at once; a new major is a person's decision; pre-releases and vulnerable versions are never proposed.
 */
object UpdatePolicy {
    /** Waiting time against compromised releases. */
    const val MIN_AGE_DAYS = 7L

    fun decide(
        current: Version,
        available: Collection<Version>,
        isVulnerable: (Version) -> Boolean,
        published: (Version) -> Instant?,
        now: Instant,
    ): List<Choice> {
        fun oldEnough(version: Version) =
            published(version)?.let { Duration.between(it, now) >= Duration.ofDays(MIN_AGE_DAYS) } ?: false

        val newer = available.filter { it.isStable && it.suffix == current.suffix && it > current }.distinct().sorted()
        val clean = newer.filterNot(isVulnerable)
        val (sameMajor, newMajor) = clean.partition { it.major == current.major }
        val security = isVulnerable(current)
        val choices = mutableListOf<Choice>()

        val ready = sameMajor.lastOrNull(::oldEnough)
        when {
            ready != null -> choices += Choice(ready, Decision.APPLY, if (security) "fixes a known vulnerability" else "same major", security)
            security && sameMajor.isNotEmpty() ->
                choices += Choice(sameMajor.first(), Decision.APPLY, "fixes a known vulnerability (no waiting time)", true)
            sameMajor.isNotEmpty() ->
                choices += Choice(sameMajor.last(), Decision.WAIT, "published less than $MIN_AGE_DAYS days ago", false)
        }
        if (security && sameMajor.isEmpty()) {
            choices += if (newMajor.isEmpty()) Choice(null, Decision.DECISION, "known vulnerability without a fixed version", true)
            else Choice(newMajor.first(), Decision.DECISION, "known vulnerability, fixed only in a new major", true)
        } else {
            newMajor.lastOrNull(::oldEnough)?.let { choices += Choice(it, Decision.DECISION, "new major", false) }
        }
        return choices
    }
}
