package org.structured_barebone.tools.ci

import java.time.Duration
import java.time.Instant

/** What happens with an update: written by the tool, reported until it is old enough, or left to a person. */
enum class Decision { APPLY, WAIT, DECISION }

data class Choice(val target: Version?, val decision: Decision, val reason: String, val security: Boolean)

/**
 * The update rules, in one place (tools/ci/README.md, "Update policy"):
 * the highest stable version of the same major that is at least [MIN_AGE_DAYS] days old is applied; a version with a known
 * vulnerability is left at once; a new major is a person's decision; pre-releases and vulnerable versions are never proposed;
 * a release that needs a newer version of another dependency moves only together with it.
 */
object UpdatePolicy {
    /** Waiting time against compromised releases. */
    const val MIN_AGE_DAYS = 7L

    /** @param missing what a version needs and will not find, as a reason for the report; null when nothing is missing. */
    fun decide(
        current: Version,
        available: Collection<Version>,
        isVulnerable: (Version) -> Boolean,
        published: (Version) -> Instant?,
        now: Instant,
        missing: (Version) -> String? = { null },
    ): List<Choice> {
        fun oldEnough(version: Version) =
            published(version)?.let { Duration.between(it, now) >= Duration.ofDays(MIN_AGE_DAYS) } ?: false

        val newer = available.filter { it.isStable && it.suffix == current.suffix && it > current }.distinct().sorted()
        val clean = newer.filterNot(isVulnerable)
        val (sameMajor, newMajor) = clean.partition { it.major == current.major }
        val security = isVulnerable(current)
        val choices = mutableListOf<Choice>()

        val ready = sameMajor.lastOrNull { oldEnough(it) && missing(it) == null }
        when {
            ready != null -> choices += Choice(ready, Decision.APPLY, if (security) "fixes a known vulnerability" else "same major", security)
            security && sameMajor.isNotEmpty() ->
                choices += Choice(sameMajor.first(), Decision.APPLY, "fixes a known vulnerability (no waiting time)", true)
            sameMajor.isNotEmpty() -> {
                val latest = sameMajor.last()
                choices += Choice(latest, Decision.WAIT, missing(latest) ?: "published less than $MIN_AGE_DAYS days ago", false)
            }
        }
        if (security && sameMajor.isEmpty()) {
            choices += if (newMajor.isEmpty()) Choice(null, Decision.DECISION, "known vulnerability without a fixed version", true)
            else Choice(newMajor.first(), Decision.DECISION, "known vulnerability, fixed only in a new major", true)
        } else {
            newMajor.lastOrNull(::oldEnough)?.let { choices += Choice(it, Decision.DECISION, "new major", false) }
        }
        return choices
    }

    /**
     * Decides dependencies that build on one another. Gradle takes the higher version, so a release built with a newer
     * version of another dependency would bring that one along, past its own rules. It is applied only when the same run
     * moves the other one far enough. A fix of a vulnerability does not wait for that either.
     *
     * @param current the version of every dependency today, by name.
     * @param needs the versions of the others a release was built with, by name.
     * @param decide [UpdatePolicy.decide] for one dependency.
     */
    fun decideTogether(
        current: Map<String, Version>,
        needs: (name: String, release: Version) -> Map<String, Version>,
        decide: (name: String, missing: (Version) -> String?) -> List<Choice>,
    ): Map<String, List<Choice>> {
        // Begins with everything that is ready by itself. An update taken back can leave others without what they need,
        // so this goes on until nothing changes. What is planned for one never rises again, so it ends.
        var choices = current.keys.associateWith { name -> decide(name) { null } }
        val planned = mutableMapOf<String, Version>()
        while (true) {
            current.forEach { (name, version) ->
                val target = choices.getValue(name).firstOrNull { it.decision == Decision.APPLY }?.target ?: version
                planned[name] = minOf(target, planned[name] ?: target)
            }
            val next = current.keys.associateWith { name ->
                decide(name) { release ->
                    needs(name, release).entries.firstOrNull { (other, version) -> version > planned.getValue(other) }
                        ?.let { (other, version) -> "needs $other $version" }
                }
            }
            if (next == choices) return choices
            choices = next
        }
    }
}
