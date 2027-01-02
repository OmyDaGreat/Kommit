package xyz.malefic.cli.cmd.commit

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CommitFlagsTest {
    private fun parse(vararg args: String) = CommitFlags.parse(arrayOf(*args))

    @Test
    fun parsesShortAndLongOptions() {
        val (flags, errors) =
            parse("-t", "feat", "--scope=ui", "-m", "add button", "-b", "line one\nline two", "-i", "1,2", "-B", "-y")
        assertEquals(emptyList(), errors)
        assertEquals("feat", flags.type)
        assertEquals("ui", flags.scope)
        assertEquals("add button", flags.message)
        assertEquals("line one\nline two", flags.body)
        assertEquals("1,2", flags.issues)
        assertTrue(flags.breaking)
        assertTrue(flags.yes)
        assertTrue(flags.nonInteractive)
    }

    @Test
    fun optionValuesAreNotMistakenForFlags() {
        val (flags, errors) = parse("-m", "help", "-b", "--yes")
        assertEquals(emptyList(), errors)
        assertEquals("help", flags.message)
        assertEquals("--yes", flags.body)
        assertFalse(flags.help)
        assertFalse(flags.yes)
    }

    @Test
    fun emptyScopeIsKept() {
        assertEquals("", parse("-s", "").first.scope)
    }

    @Test
    fun breakingDescriptionImpliesBreaking() {
        val flags = parse("--breaking-description", "drops v1 API").first
        assertTrue(flags.breakingGiven)
        assertEquals("drops v1 API", flags.breakingDescription)
    }

    @Test
    fun reportsUnknownOptionsAndMissingValues() {
        val errors = parse("--mesage", "x", "-t").second
        assertEquals(listOf("Unknown option '--mesage'.", "Unexpected argument 'x'.", "Option '-t' needs a value."), errors)
    }

    @Test
    fun recognisesHelp() {
        assertTrue(parse("--help").first.help)
        assertTrue(parse("help").first.help)
    }
}
