package org.structured_barebone.tools.setup

import org.structured_barebone.tools.setup.Regions.Decision
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class RegionsTest {
    // Put together here, so that the tool does not take these lines for marks of this file.
    private val start = "setup" + ":if"
    private val end = "setup" + ":end"

    private fun resolve(text: String, vararg decisions: Pair<String, Decision>) = Regions.resolve("file", text, decisions.toMap()::getValue)

    @Test
    fun theThreeKindsOfCommentsMarkARegion() {
        listOf("// %s", "    # %s", "<!-- %s -->").forEach { comment ->
            val text = "a\n${comment.format("$start ios")}\nb\n${comment.format(end)}\nc\n"
            assertEquals("a\nb\nc\n", resolve(text, "ios" to Decision.KEEP))
            assertEquals("a\nc\n", resolve(text, "ios" to Decision.DROP))
            assertEquals(text, resolve(text, "ios" to Decision.LEAVE))
        }
    }

    @Test
    fun aRegionInsideAnotherOneGoesWithIt() {
        val text = "// $start ios\na\n// $start account\nb\n// $end\n// $end\nc"
        assertEquals("c", resolve(text, "ios" to Decision.DROP, "account" to Decision.KEEP))
        assertEquals("c", resolve(text, "ios" to Decision.DROP, "account" to Decision.LEAVE))
        assertEquals("// $start ios\na\n// $end\nc", resolve(text, "ios" to Decision.LEAVE, "account" to Decision.DROP))
        assertEquals(setOf("ios", "account"), Regions.conditions(text))
    }

    @Test
    fun aRegionThatIsNotClosedNamesItsLine() {
        assertEquals("file:2: $start without $end", assertFailsWith<SetupError> { resolve("a\n# $start ios", "ios" to Decision.KEEP) }.message)
        assertEquals("file:1: $end without $start", assertFailsWith<SetupError> { resolve("# $end") }.message)
    }

    @Test
    fun aMarkBesideOtherTextIsRefused() {
        listOf("text <!-- $start ios -->", "val a = 1 // $end", "# $start", "// $start two words").forEach { line ->
            val error = assertFailsWith<SetupError>(line) { resolve("a\n$line", "ios" to Decision.KEEP) }
            assertEquals("file:2: a mark of the setup tool needs a line of its own: '$start <condition>' or '$end'", error.message)
        }
    }

    @Test
    fun aSentenceAboutMarksIsNoMark() {
        val text = "- Mark it with `$start ios`.\n// see $end"
        assertEquals(text, resolve(text))
    }
}
