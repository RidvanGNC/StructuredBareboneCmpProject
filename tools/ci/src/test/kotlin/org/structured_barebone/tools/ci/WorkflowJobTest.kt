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
    fun onlyTheIosJobOfThisRepositoryIsLeftOut() {
        val jobs = WorkflowJob.read(File("../..", LocalCi.WORKFLOW).readText())
        assertEquals(listOf("kmp" to true, "ios" to false), jobs.map { it.id to it.isLocal })
    }
}
