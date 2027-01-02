package xyz.malefic.cli.cmd

import com.varabyte.kotter.foundation.text.textLine
import com.varabyte.kotter.runtime.MainRenderScope
import com.varabyte.kotter.runtime.Session

internal const val DEFAULT_CONFIG_PATH = ".kommit.yaml"

/**
 * Base class for all commands in the Kommit CLI application.
 */
abstract class BaseCommand {
    private val deferred = mutableListOf<() -> Unit>()

    /**
     * Executes the command with the given arguments.
     */
    abstract fun Session.run(args: Array<String>)

    /**
     * Helper function for Main, wrapping helpChecker w/ run
     */
    fun Session.execute(args: Array<String>) {
        if (helpChecker(args)) return
        run(args)
    }

    /**
     * Run the command without a Kotter session, for runs that must not touch the terminal (scripts, CI, agents).
     * Returns the process exit code, or null if the command needs the interactive session for these [args].
     */
    open fun runWithoutSession(args: Array<String>): Int? = null

    /**
     * Whether [args] ask for this command's help.
     */
    open fun wantsHelp(args: Array<String>) = args.contains("-h") || args.contains("--help") || args.contains("help")

    /**
     * Queue work that needs the real terminal (e.g. commands that may prompt via
     * [xyz.malefic.cli.cmd.util.runInteractive]). Kotter keeps reading the keyboard for the whole session,
     * so this runs only once the session has ended.
     */
    protected fun afterSession(block: () -> Unit) {
        deferred += block
    }

    /**
     * Runs everything queued with [afterSession]. Called by main once the session has ended.
     */
    fun runDeferred() = deferred.forEach { it() }

    /**
     * Checks for help arguments when executing.
     */
    fun Session.helpChecker(args: Array<String>): Boolean {
        var help = false
        section {
            if (wantsHelp(args)) {
                showHelp()
                help = true
            }
        }.run()
        return help
    }

    /**
     * Returns the path passed with -c/--config, or [DEFAULT_CONFIG_PATH].
     */
    protected fun extractConfigPath(args: Array<String>) = extractOption(args, "-c", "--config") ?: DEFAULT_CONFIG_PATH

    /**
     * Returns the value passed with [short] or [long] (`-t feat`, `--type feat` or `--type=feat`), or null if absent.
     * A flag given as the last argument, with no value after it, counts as absent.
     */
    protected fun extractOption(
        args: Array<String>,
        short: String,
        long: String,
    ): String? {
        args.firstOrNull { it.startsWith("$long=") }?.let { return it.removePrefix("$long=") }
        val index = args.indexOfFirst { it == short || it == long }
        return if (index >= 0) args.getOrNull(index + 1) else null
    }

    /**
     * Shows help for the command.
     */
    open fun MainRenderScope.showHelp() {
        textLine("No help available for this command.")
    }
}
