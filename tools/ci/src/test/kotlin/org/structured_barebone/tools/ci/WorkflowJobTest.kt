package org.structured_barebone.tools.ci

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

class WorkflowJobTest {
    @Test
    fun jobsAreReadWithTheirRunner() {
        val workflow = """
            on:
              push:
            jobs:
              # comment
              linux:
                runs-on: ubuntu-latest
                steps:
                  - run: |
                      echo "runs-on: windows-latest"

              mac-job:
                if: vars.X != 'false'
                runs-on: macos-26
            other:
              key:
        """.trimIndent().replace("\n", "\r\n")
        assertEquals(listOf(WorkflowJob("linux", "ubuntu-latest"), WorkflowJob("mac-job", "macos-26")), WorkflowJob.read(workflow))
    }

    @Test
    fun aFullRunLeavesOnlyKnownJobsOut() {
        val expected = listOf(
            "kmp" to null,
            // setup:if template
            "variants" to "only with --job variants",
            // setup:end
            // setup:if ios
            "ios" to "needs macos-26",
            // setup:end
        )
        val jobs = WorkflowJob.read(File("../..", LocalCi.WORKFLOW).readText())
        assertEquals(expected, jobs.map { it.id to it.leftOut })
    }
}
