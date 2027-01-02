package xyz.malefic.cli

import com.varabyte.kotter.foundation.session
import com.varabyte.kotter.foundation.text.bold
import com.varabyte.kotter.foundation.text.textLine
import com.varabyte.kotter.runtime.Session
import xyz.malefic.cli.cmd.commit.CommitCommand
import xyz.malefic.cli.cmd.create.CreateCommand
import xyz.malefic.cli.cmd.gpg.GpgCommand
import kotlin.system.exitProcess

/**
 * The entry point of the application.
 *
 * This function processes the command-line arguments and invokes the appropriate command handler.
 * If no subcommand is given (no arguments, or only options like `-t feat`), it defaults to the 'commit' subcommand.
 *
 * @param args The command-line arguments passed to the application.
 */
fun main(args: Array<String>) {
    val first = args.getOrNull(0)

    if (first in listOf("version", "--version", "-v")) {
        println("kommit $VERSION")
        return
    }

    val impliedCommit = first == null || (first.startsWith("-") && first !in listOf("-h", "--help"))
    val name = if (impliedCommit) "commit" else first
    val commandArgs = if (impliedCommit) args else args.drop(1).toTypedArray()

    val command =
        when (name) {
            "commit" -> CommitCommand()
            "create" -> CreateCommand()
            "gpg" -> GpgCommand()
            else -> null
        }

    // Non-interactive runs (e.g. `kommit commit --yes ...`) skip Kotter entirely, so they work without a terminal.
    command?.runWithoutSession(commandArgs)?.let { code ->
        if (code != 0) exitProcess(code)
        return
    }

    session {
        when {
            command != null -> {
                with(command) { this@session.execute(commandArgs) }
            }

            name in listOf("help", "--help", "-h") -> {
                showHelp()
            }

            else -> {
                println("Unknown command: $name")
                println("Use 'kommit help' for available commands")
            }
        }
    }
    command?.runDeferred()
}

private fun Session.showHelp() {
    section {
        bold { textLine("Kommit - A Kotlin-based conventional commit message generator") }
        textLine()
        textLine("Usage: kommit [<options>] <command> [<args>]...")
        textLine()
        textLine("Commands:")
        textLine("  commit  Generate a commit message")
        textLine("  create  Interactively create a configuration file for Kommit")
        textLine("  gpg     GPG-related commands for managing and testing GPG signing")
        textLine("  help    Show this help message")
        textLine("  version Show the installed version")
    }.run()
}
