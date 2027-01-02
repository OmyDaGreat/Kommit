package xyz.malefic.cli.cmd.commit

import com.varabyte.kotter.foundation.liveVarOf
import com.varabyte.kotter.foundation.text.green
import com.varabyte.kotter.foundation.text.red
import com.varabyte.kotter.foundation.text.textLine
import com.varabyte.kotter.foundation.text.yellow
import com.varabyte.kotter.runtime.MainRenderScope
import com.varabyte.kotter.runtime.Session
import xyz.malefic.cli.cmd.BaseCommand
import xyz.malefic.cli.cmd.commit.CommitRules.buildMessage
import xyz.malefic.cli.cmd.commit.CommitRules.flagErrors
import xyz.malefic.cli.cmd.commit.CommitRules.partsFromFlags
import xyz.malefic.cli.cmd.commit.CommitRules.parseIssues
import xyz.malefic.cli.cmd.commit.CommitRules.scopeError
import xyz.malefic.cli.cmd.commit.CommitRules.scopesFor
import xyz.malefic.cli.cmd.commit.Git.commit
import xyz.malefic.cli.cmd.commit.Git.getChangedFiles
import xyz.malefic.cli.cmd.commit.Git.getStagedFiles
import xyz.malefic.cli.cmd.commit.Git.push
import xyz.malefic.cli.cmd.commit.Git.stage
import xyz.malefic.cli.cmd.commit.Git.stageAll
import xyz.malefic.cli.cmd.commit.Git.unstage
import xyz.malefic.cli.cmd.commit.Parsing.KommitConfig
import xyz.malefic.cli.cmd.commit.Parsing.StageMode
import xyz.malefic.cli.cmd.util.Check
import xyz.malefic.cli.cmd.util.SelectOption
import xyz.malefic.cli.cmd.util.readInput
import xyz.malefic.cli.cmd.util.readInputOptions
import xyz.malefic.cli.cmd.util.readInputRetry
import xyz.malefic.cli.cmd.util.readChecklist
import xyz.malefic.cli.cmd.util.readMultilineInput
import xyz.malefic.cli.cmd.util.readSelect

class CommitCommand : BaseCommand() {
    override fun wantsHelp(args: Array<String>) = CommitFlags.parse(args).first.help

    override fun runWithoutSession(args: Array<String>): Int? {
        val (flags, errors) = CommitFlags.parse(args)
        if (flags.help || !flags.nonInteractive) return null
        if (errors.isNotEmpty()) {
            errors.forEach(::println)
            return EXIT_USAGE
        }
        return commitNonInteractive(flags)
    }

    override fun Session.run(args: Array<String>) {
        val (flags, errors) = CommitFlags.parse(args)
        if (errors.isNotEmpty()) {
            section { red { errors.forEach { textLine(it) } } }.run()
            return
        }
        generateCommit(flags)
    }

    override fun MainRenderScope.showHelp() {
        textLine("Generate a commit message")
        textLine()
        textLine("Usage: kommit commit [options]")
        textLine()
        textLine("Options:")
        textLine("  -c, --config PATH                Path to the configuration file (default: .kommit.yaml)")
        textLine("  -t, --type TYPE                  Commit type, skipping the type picker")
        textLine("  -s, --scope SCOPE                Commit scope, skipping the scope picker (\"\" for no scope)")
        textLine("  -m, --message TEXT               Short description, skipping its prompt")
        textLine("  -b, --body TEXT                  Longer description, skipping its prompt (needs allowBody)")
        textLine("  -B, --breaking                   Mark as a breaking change (needs allowBreakingChanges)")
        textLine("      --breaking-description TEXT  Breaking change footer text; implies --breaking")
        textLine("  -i, --issues LIST                Issue numbers like 123,456 (needs allowIssues)")
        textLine("  -y, --yes                        Don't prompt: build the message from flags only and commit")
        textLine("      --dry-run                    Don't prompt: validate the flags and print the message only")
        textLine("      --no-push                    Don't push after committing, even if autoPush is on")
        textLine("  -h, --help                       Show this help message")
        textLine()
        textLine("With --yes or --dry-run, --type and --message are required and every flag is checked against the")
        textLine("config; nothing is asked and the exit code is non-zero on failure. Only already staged changes are")
        textLine("committed unless stageMode is 'auto'.")
        textLine()
        textLine("If no configuration exists, run 'kommit create' to set up a .kommit.yaml")
    }

    /**
     * Commit using flags only, printing plain text instead of using the terminal UI. Returns the exit code.
     */
    private fun commitNonInteractive(flags: CommitFlags): Int {
        val config =
            try {
                Parsing.parseConfig(flags.config)
            } catch (e: Exception) {
                println(e.message ?: "Could not read configuration file '${flags.config}'.")
                return EXIT_FAILURE
            }
        if (config.types.isEmpty()) {
            println("No commit types defined in configuration.")
            return EXIT_FAILURE
        }
        val errors = config.flagErrors(flags)
        if (errors.isNotEmpty()) {
            errors.forEach(::println)
            return EXIT_USAGE
        }
        val message = config.buildMessage(partsFromFlags(flags))
        if (flags.dryRun) {
            println(message)
            return 0
        }

        val options = config.options
        if (getStagedFiles().isEmpty()) {
            if (options.stageMode != StageMode.AUTO) {
                println("Nothing is staged. Stage the changes to commit with 'git add' first.")
                return EXIT_FAILURE
            }
            println("No staged changes. Auto-staging all changes (configured)...")
            val staged = stageAll()
            if (!staged.success) {
                println("Failed to stage changes automatically.\n${staged.message}".trim())
                return EXIT_FAILURE
            }
        }

        if (!commit(message).success) {
            println("Failed to create commit.")
            return EXIT_FAILURE
        }
        println("Commit created successfully!")
        if (options.autoPush && !flags.noPush) {
            println("Pushing changes (autoPush enabled)...")
            if (!push().success) {
                println("Push failed.")
                return EXIT_FAILURE
            }
            println("Push successful.")
        }
        return 0
    }

    private fun Session.generateCommit(flags: CommitFlags) {
        var error by liveVarOf(false)

        section {
            textLine("Generating conventional commit...")
        }.run()

        var config by liveVarOf(KommitConfig.empty)
        var configLoaded = false
        section {
            if (!configLoaded) {
                yellow { textLine("Loading configuration from '${flags.config}'...") }
            } else if (config.types.isEmpty()) {
                red { textLine("No commit types defined in configuration.") }
                error = true
            } else {
                green { textLine("Commit types loaded.") }
            }
        }.run {
            config = Parsing.parseConfig(flags.config)
            configLoaded = true
        }
        if (error) return

        val options = config.options

        // Check flags before staging anything, so a typo doesn't leave the index changed.
        val flagErrors = config.flagErrors(flags)
        if (flagErrors.isNotEmpty()) {
            section { red { flagErrors.forEach { textLine(it) } } }.run()
            return
        }

        if (!checkStaging(options.stageMode)) return

        val selectedType =
            flags.type?.also { section { textLine("\nType: $it") }.run() }
                ?: readSelect(
                    "\nSelect the type of change:",
                    config.types.map { SelectOption(it.type, description = it.description) },
                )

        val availableScopes = config.scopesFor(selectedType)
        if (availableScopes.isEmpty() && !options.allowCustomScopes && !options.allowEmptyScopes) {
            section {
                red { textLine("No scopes available for the selected type, and custom/empty scopes are disabled. Please fix the config.") }
            }.run()
            return
        }
        val scope =
            if (flags.scope != null) {
                config.scopeError(selectedType, flags.scope)?.let { message ->
                    section { red { textLine(message) } }.run()
                    return
                }
                section { textLine("\nScope: ${flags.scope.ifEmpty { "(none)" }}") }.run()
                flags.scope
            } else if (availableScopes.isEmpty() && !options.allowCustomScopes) {
                "" // Only an empty scope is allowed, so there's nothing to ask.
            } else {
                val scopeOptions =
                    availableScopes.map { SelectOption(it) } +
                        if (options.allowEmptyScopes) listOf(SelectOption("", "(none)", "no scope")) else emptyList()
                val hint = if (options.allowCustomScopes) " (type a new one to use a custom scope)" else ""
                readSelect("\nSelect a scope$hint:", scopeOptions, allowCustom = options.allowCustomScopes).trim()
            }

        val description =
            flags.message?.also { section { textLine("\nDescription: $it") }.run() }
                ?: readInputRetry(
                    "\nEnter a short description:",
                    { it.isNotBlank() },
                    "Description cannot be empty. Please enter a valid description.",
                ).trim()

        var body: String? = flags.body?.takeIf { it.isNotBlank() }
        if (options.allowBody && flags.body == null) {
            val bodyRaw = readMultilineInput("\nEnter a longer description (press Enter on an empty line to finish — leave blank to skip):")
            if (bodyRaw.isNotBlank()) {
                body = bodyRaw
            }
        }

        var isBreakingChange = flags.breakingGiven
        var breakingChangeDetails: String? = flags.breakingDescription?.takeIf { it.isNotEmpty() }
        if (options.allowBreakingChanges && !flags.breakingGiven) {
            val resp = readInputOptions("\nIs this a breaking change? (y/N):", "y", "n", "yes", "no").trim().lowercase()
            if (resp.lowercase() in listOf("y", "yes")) {
                isBreakingChange = true
                val bc = readInput("Describe the breaking change (leave blank to skip):").trim()
                if (bc.isNotEmpty()) {
                    breakingChangeDetails = bc
                }
            }
        }

        var issues = flags.issues?.let { parseIssues(it) }.orEmpty()
        if (options.allowIssues && flags.issues == null) {
            val issuesRaw = readInput("\nReference issues? (comma-separated like 123,456 — leave blank to skip):").trim()
            issues = issuesRaw.split(",").map { it.trim().trimStart('#') }.filter { it.matches(Regex("\\d+")) }
        }

        val commitMessage =
            config.buildMessage(
                CommitParts(
                    type = selectedType,
                    scope = scope,
                    description = description,
                    body = body,
                    breaking = isBreakingChange,
                    breakingDetails = breakingChangeDetails,
                    issues = issues,
                ),
            )

        section {
            textLine("\nGenerated commit message:")
            textLine(commitMessage)
        }.run()
        val response = readInputOptions("\nDo you want to commit with this message? (y/N):", "y", "n", "yes", "no").lowercase()
        if (response.lowercase() in listOf("y", "yes")) {
            if (options.stageMode == StageMode.REVIEW && !reviewStaging()) {
                section { yellow { textLine("Commit aborted.") } }.run()
                return
            }
            afterSession {
                if (!commit(commitMessage).success) {
                    println("Failed to create commit.")
                    return@afterSession
                }
                println("Commit created successfully!")
                if (options.autoPush && !flags.noPush) {
                    println("Pushing changes (autoPush enabled)...")
                    println(if (push().success) "Push successful." else "Push failed.")
                }
            }
        } else {
            section { yellow { textLine("Commit aborted.") } }.run()
        }
    }

    /**
     * Make sure there is something to commit for the given [mode], auto-staging if configured.
     * Returns false (after reporting why) if the commit can't go ahead.
     */
    private fun Session.checkStaging(mode: StageMode): Boolean {
        val issue =
            when (mode) {
                StageMode.NONE -> {
                    "No staged changes detected. Stage changes first (set the stageMode option to 'auto' or 'review' to stage from Kommit)."
                        .takeIf { getStagedFiles().isEmpty() }
                }

                StageMode.REVIEW -> {
                    "No changes to commit.".takeIf { getChangedFiles().isEmpty() }
                }

                StageMode.AUTO -> {
                    getStagedFiles().takeIf { it.isEmpty() }?.run {
                        section { textLine("No staged changes. Auto-staging all changes (configured)...") }.run()
                        stageAll().takeUnless { it.success }?.let { "Failed to stage changes automatically.\n${it.message}".trim() }
                    }
                }
            } ?: return true
        section { red { textLine(issue) } }.run()
        return false
    }

    /**
     * Let the user pick which changed files to commit, then stage the picked ones and unstage the rest.
     * Partially staged files can also be kept as they are, so only their staged changes are committed.
     * Returns false if nothing was selected or git failed.
     */
    private fun Session.reviewStaging(): Boolean {
        val files =
            getChangedFiles().ifEmpty {
                section { red { textLine("No changes to commit.") } }.run()
                return false
            }
        val anyStaged = files.any { it.staged }
        val initial =
            files.map {
                when {
                    it.partiallyStaged -> Check.PARTIAL
                    it.staged || !anyStaged -> Check.ON
                    else -> Check.OFF
                }
            }
        val legend =
            "[x] stage whole file  [~] keep staged part only  [ ] leave out".takeIf { Check.PARTIAL in initial }
        val states = readChecklist("\nSelect the files to stage and commit:", files.map { it.display }, initial, legend)
        if (states.all { it == Check.OFF }) {
            section { yellow { textLine("No files selected.") } }.run()
            return false
        }

        // [~] files are left exactly as they are. [x] files are only added if they have unstaged changes: an already
        // fully staged file (e.g. a staged deletion) may not exist anywhere git add looks, and an unmatched pathspec
        // makes git abort the whole add.
        val toStage = files.filterIndexed { i, f -> states[i] == Check.ON && f.hasUnstagedChanges }.map { it.paths.first() }
        val toUnstage = files.filterIndexed { i, f -> states[i] == Check.OFF && f.staged }.flatMap { it.paths }
        val failure =
            listOfNotNull(
                if (toStage.isNotEmpty()) stage(toStage) else null,
                if (toUnstage.isNotEmpty()) unstage(toUnstage) else null,
            ).firstOrNull { !it.success } ?: return true
        section {
            red {
                textLine("Failed to update staged files.")
                if (failure.message.isNotEmpty()) textLine(failure.message)
            }
        }.run()
        return false
    }
}

/** Exit code for a failed commit, push or config load. */
private const val EXIT_FAILURE = 1

/** Exit code for bad flags, or flags the config doesn't allow. */
private const val EXIT_USAGE = 2
