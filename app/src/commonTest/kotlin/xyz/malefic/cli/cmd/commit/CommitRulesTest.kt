package xyz.malefic.cli.cmd.commit

import xyz.malefic.cli.cmd.commit.CommitRules.buildMessage
import xyz.malefic.cli.cmd.commit.CommitRules.flagErrors
import xyz.malefic.cli.cmd.commit.CommitRules.parseIssues
import xyz.malefic.cli.cmd.commit.CommitRules.partsFromFlags
import xyz.malefic.cli.cmd.commit.Parsing.KommitConfig
import xyz.malefic.cli.cmd.commit.Parsing.KommitOptions
import xyz.malefic.cli.cmd.commit.Parsing.TypeEntry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CommitRulesTest {
    private fun config(options: KommitOptions = KommitOptions()) =
        KommitConfig(
            types = listOf(TypeEntry("feat", "A new feature"), TypeEntry("fix", "A bug fix"), TypeEntry("chore")),
            scopes = mapOf("all" to listOf("ui", "api"), "chore" to listOf("deps")),
            options = KommitOptions.withDefaults(options),
        )

    private val strict =
        config(
            KommitOptions(
                allowBody = false,
                allowBreakingChanges = false,
                allowIssues = false,
                allowCustomScopes = false,
                allowEmptyScopes = false,
            ),
        )

    private fun flags(vararg args: String) = CommitFlags.parse(arrayOf(*args)).first

    @Test
    fun buildsHeaderOnlyMessage() {
        assertEquals("docs: update readme", config().buildMessage(CommitParts("docs", description = "update readme")))
    }

    @Test
    fun buildsFullMessageWithFooters() {
        val message =
            config(KommitOptions(issuePrefix = "Closes:")).buildMessage(
                CommitParts(
                    type = "feat",
                    scope = "ui",
                    description = "add button",
                    body = "a reusable button\nin three sizes",
                    breaking = true,
                    breakingDetails = "button styling API changed",
                    issues = listOf("123", "456"),
                ),
            )
        val expected =
            """
            feat(ui)!: add button

            a reusable button
            in three sizes

            BREAKING CHANGE: button styling API changed
            Closes: #123, #456
            """.trimIndent()
        assertEquals(expected, message)
    }

    @Test
    fun breakingWithoutDetailsOnlyMarksHeader() {
        assertEquals("fix!: drop v1", config().buildMessage(CommitParts("fix", description = "drop v1", breaking = true)))
    }

    @Test
    fun parsesIssues() {
        assertEquals(listOf("12", "34"), parseIssues("#12, 34"))
        assertEquals(emptyList(), parseIssues(""))
        assertNull(parseIssues("12, abc"))
    }

    @Test
    fun scopesForTypeIncludeAllAndTypeSpecific() {
        val config = strict
        assertEquals(emptyList(), config.flagErrors(flags("-y", "-t", "chore", "-s", "deps", "-m", "bump")))
        assertEquals(
            listOf("Invalid scope 'deps' for type 'feat'. Available: ui, api"),
            config.flagErrors(flags("-y", "-t", "feat", "-s", "deps", "-m", "x")),
        )
    }

    @Test
    fun nonInteractiveRequiresTypeAndMessage() {
        assertEquals(
            listOf("--type is required with --yes or --dry-run.", "--message is required with --yes or --dry-run."),
            config().flagErrors(flags("--dry-run")),
        )
    }

    @Test
    fun nonInteractiveMissingScopeMeansNoScope() {
        assertEquals(emptyList(), config().flagErrors(flags("-y", "-t", "feat", "-m", "x")))
        assertEquals(
            listOf("A scope is required for type 'feat'. Available: ui, api"),
            strict.flagErrors(flags("-y", "-t", "feat", "-m", "x")),
        )
    }

    @Test
    fun interactiveRunOnlyChecksGivenFlags() {
        assertEquals(emptyList(), strict.flagErrors(flags("-t", "feat")))
        assertEquals(listOf("Unknown type 'feature'. Available: feat, fix, chore"), strict.flagErrors(flags("-t", "feature")))
    }

    @Test
    fun rejectsFlagsTheConfigDisallows() {
        val errors =
            strict.flagErrors(flags("-y", "-t", "feat", "-s", "ui", "-m", "x", "-b", "body", "-B", "-i", "1"))
        assertEquals(3, errors.size)
        assertTrue(errors[0].contains("allowBody"))
        assertTrue(errors[1].contains("allowBreakingChanges"))
        assertTrue(errors[2].contains("allowIssues"))
    }

    @Test
    fun rejectsBadDescriptionsAndIssues() {
        val errors = config().flagErrors(flags("-y", "-t", "fix", "-m", "one\ntwo", "-i", "12,x"))
        assertEquals(
            listOf(
                "The description must be a single line; put details in the body.",
                "--issues must be comma-separated numbers, like 123,456.",
            ),
            errors,
        )
    }

    @Test
    fun customScopeAllowedByDefault() {
        assertEquals(emptyList(), config().flagErrors(flags("-y", "-t", "feat", "-s", "parser", "-m", "x")))
    }

    @Test
    fun buildsMessageFromFlags() {
        val f = flags("-y", "-t", "feat", "-s", "api", "-m", "add endpoint", "--breaking-description", "v1 removed", "-i", "7")
        assertEquals(
            "feat(api)!: add endpoint\n\nBREAKING CHANGE: v1 removed\nISSUES CLOSED: #7",
            config().buildMessage(partsFromFlags(f)),
        )
    }
}
