# Working on Kommit

Kommit is a command-line tool that builds Conventional Commits messages from a
`.kommit.yaml` config. It is written in Kotlin Multiplatform and compiled to native
executables for Linux x64, macOS arm64 and Windows x64. There is no JVM target.
User-facing documentation is in `README.adoc`.

This file is for agents changing Kommit itself. To commit in *other* repositories that use
Kommit, see `skills/kommit/SKILL.md`.

## Layout

All code is in one module, `app`, under `app/src/commonMain/kotlin/xyz/malefic/cli/`:

- `Main.kt`: entry point. Routes `commit`, `create`, `gpg`, `help` and `version`. With no
  subcommand, or only options, it runs `commit`.
- `cmd/BaseCommand.kt`: base class for commands. It handles help, option lookup,
  `afterSession` and `runWithoutSession`.
- `cmd/commit/`: `kommit commit`.
  - `CommitCommand.kt`: the interactive flow and the `--yes`/`--dry-run` flow.
  - `CommitFlags.kt`: argument parsing for `commit`.
  - `CommitMessage.kt` (`CommitRules`): config checks and message building. It is pure
    logic, so test it here.
  - `Parsing.kt`: reads `.kommit.yaml` with kaml. Defaults for options are in
    `KommitOptions.withDefaults`.
  - `Git.kt`: git calls.
- `cmd/create/`: `kommit create`, the config wizard, and `ConfigYaml.kt`, which writes the YAML.
- `cmd/gpg/`: `kommit gpg test` and `kommit gpg reset`.
- `cmd/util/Input.kt`: Kotter prompts (select, checklist, input). `cmd/util/Process.kt`:
  running external commands.

Tests are in `app/src/commonTest/kotlin/` and use `kotlin.test`.

## Build and test

```bash
./gradlew build                                   # what CI runs: compiles and runs the tests
./gradlew linuxX64Test                            # tests only (macosArm64Test on a Mac)
./gradlew linkDebugExecutableLinuxX64             # builds app/build/bin/linuxX64/debugExecutable/app.kexe
./gradlew linkReleaseExecutableLinuxX64 -PkommitVersion=1.2.3
```

- The Gradle daemon JVM is provisioned from `gradle/gradle-daemon-jvm.properties` (JetBrains
  JDK 25), and the Kotlin toolchain is JDK 27 (`jvmToolchain(27)`). Gradle downloads both
  through the foojay resolver. Kotlin/Native also downloads its compiler and LLVM
  dependencies on the first build. In a sandbox with restricted network access, the build
  fails until `api.foojay.io`, the JDK download hosts and `download.jetbrains.com` are
  reachable. Don't work around this by changing the toolchain settings in the commit.
- Only the host's native target can run tests. Targets the host can't build are skipped
  (`kotlin.native.ignoreDisabledTargets=true`).
- `VERSION` is generated into `build/generated/version` by the `generateVersion` task. It
  is `dev` unless `-PkommitVersion` is set.
- The release workflow (`.github/workflows/release.yml`) renames `app.kexe`/`app.exe` to
  `kommit` and publishes to GitHub Releases, Homebrew and Scoop. Don't run it.

## Things to know before changing code

- **Kotter owns the terminal.** Interactive commands run inside one Kotter `session {}`,
  which reads the keyboard the whole time. Anything that needs the real terminal, such as
  `git commit` (GPG pinentry) or `git push` (credentials), must be queued with
  `afterSession { ... }` and use `runInteractive`. Use `runCommand` for everything else:
  its stdin is closed, so a child process can't steal input.
- **Non-interactive runs skip Kotter.** `BaseCommand.runWithoutSession` runs before the
  session starts. `CommitCommand` uses it for `--yes` and `--dry-run`: it prints with
  `println` and returns an exit code (`0` success, `1` failure, `2` bad flags). Keep that
  path free of prompts and Kotter calls, because it must work without a TTY.
- **Check flags before touching the index.** Check every flag against the config
  (`CommitRules.flagErrors`) before staging, so a typo never leaves the index changed. When
  you add an option to `.kommit.yaml`, update `Parsing.KommitOptions` and its defaults, the
  `create` wizard and `ConfigYaml`, `flagErrors` if a flag relates to it, the options table
  in `README.adoc`, and the option table in `skills/kommit/SKILL.md`.
- **Keep git calls safe.** `git(...)` in `Git.kt` passes `--literal-pathspecs`. kommand
  passes output through C strings, so never use `-z` or other flags that print NUL bytes.
  Pass path lists on stdin (`--pathspec-from-file=-`), not as arguments.
- Only native targets exist, so `commonMain` may use Kotlin/Native-only APIs such as
  `kotlin.system.exitProcess`. Third-party libraries must support all three targets.

## Style

- Kotlin official code style: four spaces, trailing commas, and named arguments where they
  help. Keep KDoc on public functions, as the existing code does.
- Keep the docs in step with the code. When you change flags, prompts or config options,
  update `README.adoc` (Command Reference, Configuration) and the command's `showHelp()`.
  If agents need to know about the change, update the skill as well.

## Commits

This repository uses its own `.kommit.yaml`. Follow `skills/kommit/SKILL.md`: only the
listed types (`feat`, `fix`, `refactor`, `perf`, `docs`, `chore`) and scopes, because
`allowCustomScopes` is `false`. Build, CI and dependency changes are
`chore(gradle|actions|deps)`. Don't run `kommit` without `--yes`. The config has
`autoPush: true`, so pass `--no-push` unless you have been told to push.
