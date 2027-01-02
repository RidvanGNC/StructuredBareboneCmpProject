package org.structured_barebone.tools.setup

import java.io.File
// setup:if template
import org.structured_barebone.tools.setup.product.NewCommand
import org.structured_barebone.tools.setup.product.TerminalScreen
// setup:end
import kotlin.system.exitProcess

private val USAGE = listOf(
    "Usage: scripts/setup.sh <command> [options]        (Windows: scripts\\setup.cmd)",
    "",
    // setup:if template
    "  (none)                                    the same as new",
    "  new [folder] [options]                    create a product in a new folder; asks what the options do not say",
    *NewCommand.OPTIONS,
    "",
    // setup:end
    "  module list                               optional modules under packages/ and whether the app installs them",
    "  module add <name>                         install a module in the app",
    "  module remove <name> [--delete]           take it out of the app; --delete also deletes it and its app tests",
    "  feature new <name>                        create a small feature module and install it",
    "",
    "Every command knows --dry-run: it prints the changes and writes nothing.",
).joinToString("\n")

fun main(arguments: Array<String>) {
    val rest = arguments.drop(1)
    try {
        val root = File(System.getenv("SETUP_ROOT") ?: throw SetupError("Start the tool with scripts/setup.cmd or scripts/setup.sh")).canonicalFile
        when (arguments.firstOrNull()) {
            // setup:if template
            null -> if (TerminalScreen.isInteractive()) NewCommand(root).run(rest) else throw SetupError(USAGE)
            "new" -> NewCommand(root).run(rest)
            // setup:end
            "module" -> ModuleCommand(root).run(rest)
            "feature" -> FeatureCommand(root).run(rest)
            "help", "-h", "--help" -> println(USAGE)
            else -> throw SetupError(USAGE)
        }
    } catch (e: SetupError) {
        System.err.println(e.message)
        exitProcess(2)
    }
}
