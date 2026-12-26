package org.structured_barebone.tools.ci

import kotlin.system.exitProcess

private const val USAGE = """Usage: ./gradlew -q :tools:ci:run --args="<command> [options]"

Commands:
  local   Run .github/workflows/ci.yml locally with act (Docker) and optionally write the result as a commit status.
          --pr <number>       test the head commit of this pull request
          --ref <revision>    test this commit (default: HEAD; uncommitted changes are not included)
          --job <id>          run only this ci.yml job (repeatable; default: every job for ubuntu-latest)
          --status <context>  write a GitHub commit status with this context (for example ci-gate); needs a full run
          --keep              keep the checkout under build/ci-local after the run
  maintenance run       Weekly maintenance: updates and vulnerability fixes as one tested local commit; never pushes.
          --docker-wait <min> wait this long for Docker (default 0)
          --model <name>      Claude model (default sonnet); --no-claude leaves problems to you
          --base <revision>   start from this commit (default origin/main; anything else is for trials only)
  maintenance scan      Show update candidates and known vulnerabilities; changes nothing.
  maintenance send      Push the tested maintenance commit to main (for the user only; never forced).
  maintenance register  Add this repository to the weekly reminder on this machine (--days <n>, default 7).

Exit codes: 0 green, ready or up to date · 1 red · 2 usage or setup error (nothing was tested)."""

fun main(args: Array<String>) {
    val code = when (args.firstOrNull()) {
        "local" -> LocalCi.parse(args.drop(1))?.run() ?: 2
        "maintenance" -> Maintenance.parse(args.drop(1))?.execute() ?: 2
        "help", "-h", "--help" -> 0.also { println(USAGE) }
        else -> 2.also { System.err.println(USAGE) }
    }
    exitProcess(code)
}
