package xyz.malefic.cli.cmd.commit

import xyz.malefic.cli.cmd.commit.Parsing.KommitConfig

/**
 * The parts of a conventional commit, before they are joined into a message.
 */
data class CommitParts(
    val type: String,
    val scope: String = "",
    val description: String,
    val body: String? = null,
    val breaking: Boolean = false,
    val breakingDetails: String? = null,
    val issues: List<String> = emptyList(),
)

/**
 * Config-aware rules for commit messages, shared by the interactive prompts and the `--yes` mode.
 */
object CommitRules {
    /** The scopes defined for [type]: those under `all` plus those under the type itself. */
    fun KommitConfig.scopesFor(type: String) = (scopes["all"].orEmpty() + scopes[type].orEmpty()).distinct()

    fun KommitConfig.typeError(type: String): String? =
        if (types.any { it.type == type }) null else "Unknown type '$type'. Available: ${types.joinToString(", ") { it.type }}"

    fun KommitConfig.scopeError(
        type: String,
        scope: String,
    ): String? {
        val available = scopesFor(type)
        val valid =
            scope in available ||
                (options.allowCustomScopes && scope.isNotBlank()) ||
                (options.allowEmptyScopes && scope.isBlank())
        if (valid) return null
        val allowed = available + if (options.allowEmptyScopes) listOf("\"\" (none)") else emptyList()
        val what = if (scope.isBlank()) "A scope is required" else "Invalid scope '$scope'"
        return "$what for type '$type'. Available: ${allowed.joinToString(", ").ifEmpty { "none" }}"
    }

    fun descriptionError(description: String): String? =
        when {
            description.isBlank() -> "The description cannot be empty."
            '\n' in description || '\r' in description -> "The description must be a single line; put details in the body."
            else -> null
        }

    /**
     * Split a comma-separated list of issue numbers (`123, #456`).
     * Returns the numbers without `#`, or null if any entry isn't a number.
     */
    fun parseIssues(raw: String): List<String>? {
        val entries = raw.split(",").map { it.trim().removePrefix("#") }.filter { it.isNotEmpty() }
        return entries.takeIf { list -> list.all { it.matches(Regex("\\d+")) } }
    }

    /**
     * Check the flags that were given against the config, before anything is staged or asked.
     * In a non-interactive run, --type and --message are required and a missing --scope means no scope.
     */
    fun KommitConfig.flagErrors(flags: CommitFlags): List<String> =
        buildList {
            if (flags.nonInteractive) {
                if (flags.type == null) add("--type is required with --yes or --dry-run.")
                if (flags.message == null) add("--message is required with --yes or --dry-run.")
            }
            val typeError = flags.type?.let { typeError(it) }
            typeError?.let(::add)
            if (flags.type != null && typeError == null) {
                val scope = flags.scope ?: "".takeIf { flags.nonInteractive }
                scope?.let { scopeError(flags.type, it) }?.let(::add)
            }
            flags.message?.let { descriptionError(it) }?.let(::add)
            if (flags.body != null && !options.allowBody) {
                add("This config doesn't allow a body (options.allowBody: false); drop --body.")
            }
            if (flags.breakingGiven && !options.allowBreakingChanges) {
                add("This config doesn't allow breaking changes (options.allowBreakingChanges: false).")
            }
            if (flags.issues != null) {
                when {
                    !options.allowIssues -> add("This config doesn't allow issue references (options.allowIssues: false); drop --issues.")
                    parseIssues(flags.issues) == null -> add("--issues must be comma-separated numbers, like 123,456.")
                }
            }
        }

    /**
     * The commit parts for a non-interactive run. Call only once [flagErrors] has found nothing.
     */
    fun partsFromFlags(flags: CommitFlags) =
        CommitParts(
            type = requireNotNull(flags.type),
            scope = flags.scope.orEmpty(),
            description = requireNotNull(flags.message),
            body = flags.body,
            breaking = flags.breakingGiven,
            breakingDetails = flags.breakingDescription,
            issues = flags.issues?.let { parseIssues(it) }.orEmpty(),
        )

    /**
     * Join [parts] into a commit message using the config's footer prefixes:
     * `type(scope)!: description`, then the body, then the breaking change and issue footers.
     */
    fun KommitConfig.buildMessage(parts: CommitParts): String =
        buildString {
            append(parts.type)
            if (parts.scope.isNotEmpty()) append("(${parts.scope})")
            if (parts.breaking) append("!")
            append(": ${parts.description}")
            if (!parts.body.isNullOrBlank()) append("\n\n${parts.body.trimEnd()}")
            val footers =
                listOfNotNull(
                    parts.breakingDetails?.takeIf { it.isNotBlank() }?.let { "${options.changesPrefix} ${it.trim()}" },
                    parts.issues.takeIf { it.isNotEmpty() }?.let { issues ->
                        "${options.issuePrefix} ${issues.joinToString(", ") { "#$it" }}"
                    },
                )
            if (footers.isNotEmpty()) append("\n\n${footers.joinToString("\n")}")
        }
}
