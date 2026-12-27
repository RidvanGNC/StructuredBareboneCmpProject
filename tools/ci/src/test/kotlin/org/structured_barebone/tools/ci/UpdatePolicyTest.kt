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

    /** `images` is built with `ui`: 3.7.0 needs 1.13.0, as Coil needs Compose. The numbers of [ui] and [images] are ages in days. */
    private fun decideImagesAndUi(ui: Map<String, Long>, images: Map<String, Long>, vulnerable: Set<String> = emptySet()): Map<String, List<Pair<Decision, String?>>> {
        val ages = mapOf("ui" to ui, "images" to images)
        val needs = mapOf("3.6.4" to "1.12.0", "3.7.0" to "1.13.0", "3.8.0" to "1.14.0")
        return UpdatePolicy.decideTogether(
            mapOf("images" to v("3.6.3"), "ui" to v("1.12.2")),
            needs = { name, release -> if (name == "images") mapOf("ui" to v(needs.getValue(release.text))) else emptyMap() },
        ) { name, missing ->
            val current = if (name == "ui") "1.12.2" else "3.6.3"
            UpdatePolicy.decide(
                v(current), ages.getValue(name).keys.map(::v), { it.text in vulnerable },
                { version -> now - Duration.ofDays(ages.getValue(name).getValue(version.text)) }, now, missing,
            )
        }.mapValues { (_, choices) -> choices.map { it.decision to it.target?.text } }
    }

    @Test
    fun aReleaseWaitsForTheVersionOfAnotherDependencyItWasBuiltWith() {
        // The other one is too fresh, or was never published.
        assertEquals(
            mapOf("images" to listOf(Decision.WAIT to "3.7.0"), "ui" to listOf(Decision.WAIT to "1.13.0")),
            decideImagesAndUi(ui = mapOf("1.13.0" to 3), images = mapOf("3.7.0" to 30)),
        )
        assertEquals(mapOf("images" to listOf(Decision.WAIT to "3.7.0"), "ui" to emptyList()), decideImagesAndUi(emptyMap(), mapOf("3.7.0" to 30)))
    }

    @Test
    fun dependenciesThatBuildOnOneAnotherMoveInOneRun() = assertEquals(
        mapOf("images" to listOf(Decision.APPLY to "3.7.0"), "ui" to listOf(Decision.APPLY to "1.13.0")),
        decideImagesAndUi(ui = mapOf("1.13.0" to 10), images = mapOf("3.7.0" to 30, "3.8.0" to 30)),
    )

    @Test
    fun theHighestReleaseThatFitsIsApplied() = assertEquals(
        listOf(Decision.APPLY to "3.6.4"),
        decideImagesAndUi(ui = mapOf("1.13.0" to 3), images = mapOf("3.6.4" to 60, "3.7.0" to 30)).getValue("images"),
    )

    @Test
    fun aSecurityFixDoesNotWaitForAnotherDependency() = assertEquals(
        listOf(Decision.APPLY to "3.7.0"),
        decideImagesAndUi(ui = emptyMap(), images = mapOf("3.7.0" to 30), vulnerable = setOf("3.6.3")).getValue("images"),
    )

    @Test
    fun anUpdateTakenBackTakesBackWhatNeedsIt() {
        // c needs the new b, b needs an a that nobody published.
        val needs = mapOf("b" to mapOf("a" to v("1.1.0")), "c" to mapOf("b" to v("1.1.0")))
        val decided = UpdatePolicy.decideTogether(listOf("a", "b", "c").associateWith { v("1.0.0") }, { name, _ -> needs[name].orEmpty() }) { name, missing ->
            UpdatePolicy.decide(v("1.0.0"), if (name == "a") emptyList() else listOf(v("1.1.0")), { false }, { now - Duration.ofDays(30) }, now, missing)
        }
        assertEquals(mapOf("a" to null, "b" to "needs a 1.1.0", "c" to "needs b 1.1.0"), decided.mapValues { it.value.singleOrNull()?.reason })
    }

    @Test
    fun aCurrentVersionHasNoCandidate() = assertEquals(emptyList(), decide("1.2.0", mapOf("1.0.0" to 90, "1.2.0" to 30)))
}
