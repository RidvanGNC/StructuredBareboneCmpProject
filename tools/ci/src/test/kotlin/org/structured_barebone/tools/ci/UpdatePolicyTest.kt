package org.structured_barebone.tools.ci

import java.time.Duration
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class UpdatePolicyTest {
    private val now = Instant.parse("2026-12-22T12:00:00Z")
    private fun v(text: String) = Version.parse(text)!!

    /** [releases]: version to age in days (null: date unknown). */
    private fun decide(current: String, releases: Map<String, Long?>, vulnerable: Set<String> = emptySet()) = UpdatePolicy.decide(
        v(current), releases.keys.map(::v), { it.text in vulnerable }, { version -> releases[version.text]?.let { now - Duration.ofDays(it) } }, now,
    ).map { Triple(it.decision, it.target?.text, it.security) }

    @Test
    fun versionsCompareByNumberAndPreReleasesAreNotStable() {
        assertTrue(v("1.10.0") > v("1.9.9"))
        assertEquals(0, v("9.8").compareTo(v("9.8.0")))
        listOf("1.0.0-alpha01", "2.0.0-RC1", "2.4.0-Beta2", "9.0-milestone-1", "1.0.0-rc.1", "1.0-M1", "1.0-SNAPSHOT", "1.0.0-dev1").forEach { assertFalse(v(it).isStable, it) }
        listOf("1.0.0", "33.5.0-jre", "4.1.0.Final", "v7.1.0").forEach { assertTrue(v(it).isStable, it) }
    }

    @Test
    fun highestOldEnoughVersionOfTheSameMajorIsApplied() =
        assertEquals(listOf(Triple(Decision.APPLY, "1.2.0", false)), decide("1.0.0", mapOf("1.1.0" to 60, "1.2.0" to 7, "1.3.0" to 6, "1.4.0-rc1" to 30)))

    @Test
    fun aFreshOrUndatedVersionWaits() {
        assertEquals(listOf(Triple(Decision.WAIT, "1.1.0", false)), decide("1.0.0", mapOf("1.1.0" to 6)))
        assertEquals(listOf(Triple(Decision.WAIT, "1.1.0", false)), decide("1.0.0", mapOf("1.1.0" to null)))
    }

    @Test
    fun aNewMajorIsADecisionNextToTheUpdate() = assertEquals(
        listOf(Triple(Decision.APPLY, "1.1.0", false), Triple(Decision.DECISION, "2.0.0", false)),
        decide("1.0.0", mapOf("1.1.0" to 30, "2.0.0" to 30)),
    )

    @Test
    fun aSecurityFixDoesNotWaitAndTakesTheLowestCleanVersion() = assertEquals(
        listOf(Triple(Decision.APPLY, "1.0.2", true)),
        decide("1.0.0", mapOf("1.0.1" to 5, "1.0.2" to 2, "1.1.0" to 1), vulnerable = setOf("1.0.0", "1.0.1")),
    )

    @Test
    fun anOldEnoughCleanVersionIsPreferredForASecurityFix() = assertEquals(
        listOf(Triple(Decision.APPLY, "1.1.0", true)),
        decide("1.0.0", mapOf("1.0.1" to 20, "1.1.0" to 10, "1.2.0" to 1), vulnerable = setOf("1.0.0")),
    )

    @Test
    fun aVulnerableVersionIsNeverProposed() = assertEquals(
        listOf(Triple(Decision.APPLY, "1.1.0", false)),
        decide("1.0.0", mapOf("1.1.0" to 30, "1.2.0" to 20), vulnerable = setOf("1.2.0")),
    )

    @Test
    fun aFixOnlyInANewMajorOrNoFixIsADecision() {
        assertEquals(listOf(Triple(Decision.DECISION, "2.0.0", true)), decide("1.0.0", mapOf("2.0.0" to 1), vulnerable = setOf("1.0.0")))
        assertEquals(listOf(Triple(Decision.DECISION, null, true)), decide("1.0.0", emptyMap(), vulnerable = setOf("1.0.0")))
    }

    @Test
    fun aCurrentVersionHasNoCandidate() = assertEquals(emptyList(), decide("1.2.0", mapOf("1.0.0" to 90, "1.2.0" to 30)))
}
