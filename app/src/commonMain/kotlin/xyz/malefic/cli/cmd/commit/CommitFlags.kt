package xyz.malefic.cli.cmd.commit

import xyz.malefic.cli.cmd.DEFAULT_CONFIG_PATH

/**
 * The options of `kommit commit`. A value left null means the flag wasn't given, so its prompt is shown
 * (or, with [yes], its default is used).
 */
data class CommitFlags(
    val config: String = DEFAULT_CONFIG_PATH,
    val type: String? = null,
    val scope: String? = null,
    val message: String? = null,
    val body: String? = null,
    val breaking: Boolean = false,
    val breakingDescription: String? = null,
    val issues: String? = null,
    val yes: Boolean = false,
    val dryRun: Boolean = false,
    val noPush: Boolean = false,
    val help: Boolean = false,
) {
    /** Whether the user settled the breaking change question with a flag. */
    val breakingGiven get() = breaking || breakingDescription != null

    /** Whether this run must not prompt: everything comes from flags. */
    val nonInteractive get() = yes || dryRun

    companion object {
        private val valueOptions =
            listOf(
                "-c" to "--config",
                "-t" to "--type",
                "-s" to "--scope",
                "-m" to "--message",
                "-b" to "--body",
                "-i" to "--issues",
                null to "--breaking-description",
            )
        private val booleanFlags =
            listOf(
                "-y" to "--yes",
                "-B" to "--breaking",
                null to "--dry-run",
                null to "--no-push",
                "-h" to "--help",
            )

        /**
         * Parse `kommit commit` arguments. Values go in the next argument (`-m "text"`) or after `=` for long
         * options (`--message=text`). Unknown options and stray arguments are reported as errors rather than ignored,
         * so a typo in a script fails instead of falling back to prompts.
         */
        fun parse(args: Array<String>): Pair<CommitFlags, List<String>> {
            val values = mutableMapOf<String, String>()
            val flags = mutableSetOf<String>()
            val errors = mutableListOf<String>()

            // Short and long names both resolve to the long name.
            fun longName(
                arg: String,
                table: List<Pair<String?, String>>,
            ) = table.firstOrNull { (short, long) -> arg == short || arg == long }?.second

            var i = 0
            while (i < args.size) {
                val arg = args[i]
                val (name, inline) =
                    if (arg.startsWith("--") && "=" in arg) arg.substringBefore("=") to arg.substringAfter("=") else arg to null
                val valueOption = longName(name, valueOptions)
                val booleanFlag = longName(name, booleanFlags)
                when {
                    valueOption != null && inline != null -> {
                        values[valueOption] = inline
                    }

                    valueOption != null -> {
                        val value = args.getOrNull(i + 1)
                        if (value == null) errors += "Option '$arg' needs a value." else values[valueOption] = value
                        i++
                    }

                    booleanFlag != null && inline == null -> {
                        flags += booleanFlag
                    }

                    arg == "help" && i == 0 -> {
                        flags += "--help"
                    }

                    else -> {
                        errors += if (arg.startsWith("-")) "Unknown option '$arg'." else "Unexpected argument '$arg'."
                    }
                }
                i++
            }

            val parsed =
                CommitFlags(
                    config = values["--config"] ?: DEFAULT_CONFIG_PATH,
                    type = values["--type"]?.trim(),
                    scope = values["--scope"]?.trim(),
                    message = values["--message"]?.trim(),
                    body = values["--body"],
                    breaking = "--breaking" in flags,
                    breakingDescription = values["--breaking-description"]?.trim(),
                    issues = values["--issues"],
                    yes = "--yes" in flags,
                    dryRun = "--dry-run" in flags,
                    noPush = "--no-push" in flags,
                    help = "--help" in flags,
                )
            return parsed to errors
        }
    }
}
