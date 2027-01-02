---
name: kommit
description: Write and make git commits in repositories that use Kommit (a `.kommit.yaml` file at the repository root). Use whenever you are about to commit in such a repository, or are asked to write a commit message there. Follows the team's commit types, scopes and options instead of inventing your own, and never starts Kommit's interactive prompts.
---

# Committing in a Kommit repository

[Kommit](https://github.com/OmyDaGreat/Kommit) is a Conventional Commits tool driven by
a `.kommit.yaml` file. The team committed that file to say which commit types and scopes
exist and what a commit may contain. Treat it as the rules for every commit you make here.

## Never run the interactive UI

Plain `kommit` or `kommit commit` opens terminal prompts and waits for key presses. An
agent cannot answer them, so the command hangs. Only run Kommit in one of the
non-interactive forms below.

## 1. Read the config

Read `.kommit.yaml` at the repository root, or the file the user named. It has three parts.

```yaml
types:            # the only allowed types, with what each one means
  - feat: A new feature
  - fix: A bug fix
scopes:
  all: [core, ui]   # scopes any type may use
  chore: [deps]     # extra scopes for one type only
options:
  stageMode: none
  autoPush: false
  allowBreakingChanges: true
  allowIssues: true
  allowBody: true
  allowCustomScopes: true
  allowEmptyScopes: true
  changesPrefix: "BREAKING CHANGE:"
  issuePrefix: "ISSUES CLOSED:"
```

A type can also be written as a plain string with no description. Comments next to scopes
often say what each scope covers, so read them. An option that is missing takes the default
in the table.

| Option | Default | What it means for your commit |
|---|---|---|
| `allowBody` | `true` | If `false`, the message is the header line only. Put no body in it. |
| `allowBreakingChanges` | `true` | If `false`, never use `!` or a breaking change footer. If a change really breaks things, tell the user instead of hiding it. |
| `allowIssues` | `true` | If `false`, add no issue footer. |
| `allowCustomScopes` | `true` | If `false`, the scope must come from the config's list. |
| `allowEmptyScopes` | `true` | If `false`, every commit needs a scope. |
| `changesPrefix` | `BREAKING CHANGE:` | The footer line that starts the breaking change description. |
| `issuePrefix` | `ISSUES CLOSED:` | The footer line that starts the issue list, like `ISSUES CLOSED: #12, #34`. |
| `stageMode` | `none` | How the team stages. See step 3. |
| `autoPush` | `false` | If `true`, the team pushes after every commit. See step 5. |

## 2. Choose the parts of the message

- **Type**: only a type listed under `types`. Pick by its description, not by habit. If the
  repository has no `test` type, a test-only change takes whichever listed type fits best.
- **Scope**: the scopes for a type are those under `all` plus those under that type's own
  key. Prefer a listed scope, even when a new name feels more precise. Make one up only if
  `allowCustomScopes` is on and no listed scope fits. Leave the scope out only if
  `allowEmptyScopes` is on. If the change spans several scopes, use the main one or leave it
  out if that's allowed; don't join several with commas.
- **Description**: one line in the imperative ("add", "fix", not "added"), with no full stop
  at the end. Match the style of recent commits (`git log --oneline -20`).
- **Body** (only if `allowBody`): what changed and why, when the header isn't enough.
- **Breaking change** (only if `allowBreakingChanges`): a `!` after the type or scope, plus an
  optional footer line.
- **Issues** (only if `allowIssues`): only issue numbers you actually know, such as from the
  user or the branch name. Never make one up.

The finished message has this shape. Leave out any part you don't use, and the blank line
in front of it.

```
type(scope)!: description

body

BREAKING CHANGE: what breaks and how to migrate
ISSUES CLOSED: #12, #34
```

## 3. Stage the changes

Stage exactly the files that belong in this commit with `git add <paths>`, whatever
`stageMode` says. Never use `git add -A` or `git add .` unless every change in the working
tree belongs in the commit.

`stageMode` tells you how the humans work. `none` means they stage by hand. `review` means
they pick files in a checklist. `auto` means Kommit stages everything when nothing is
staged, which is why you stage first: otherwise unrelated work gets swept in.

## 4. Commit

### When `kommit commit --yes` is available (preferred)

Run `kommit commit --help`. If it lists `--yes`, let Kommit build the message, because it
checks every part against the config:

```bash
kommit commit --type feat --scope ui --message "add button component" \
  --body "A reusable button in three sizes." --issues 12,34 --yes
```

| Flag | Meaning |
|---|---|
| `-t`, `--type TYPE` | Required. |
| `-s`, `--scope SCOPE` | Leave it out, or pass `""`, for no scope. |
| `-m`, `--message TEXT` | Required. The one-line description. |
| `-b`, `--body TEXT` | May contain newlines. |
| `-B`, `--breaking` | Adds `!` to the header. |
| `--breaking-description TEXT` | Adds the breaking change footer; implies `--breaking`. |
| `-i`, `--issues LIST` | Comma-separated numbers, like `12,34`. |
| `--dry-run` | Checks the flags and prints the message without committing. |
| `--no-push` | Don't push, even if `autoPush` is on. |
| `-c`, `--config PATH` | A config file other than `.kommit.yaml`. |

Exit code `2` means a flag broke a rule in the config, and the output says which one; fix
the flag rather than editing `.kommit.yaml`. Exit code `1` means nothing was staged, or the
commit or push failed. With `--yes`, Kommit commits only what is staged (with
`stageMode: auto` it stages everything first if nothing is staged, so stage first as step 3
says).

### Otherwise, with plain git

If Kommit isn't installed, or its `--help` has no `--yes`, write the message yourself
following steps 1 and 2 and commit with git. Pass it on stdin so newlines survive:

```bash
git commit -F - <<'EOF'
feat(ui): add button component

A reusable button in three sizes.

ISSUES CLOSED: #12, #34
EOF
```

Before you commit, check the message against the config once more: a listed type, an
allowed scope, and no body, `!` or footers that the options turn off.

## 5. Push

If `autoPush` is `true`, the team expects every commit to be pushed straight away.
`kommit commit --yes` does this for you. With plain git, run `git push` after the commit.
Your own instructions come first, though: if the user, the harness or the repository's
agent instructions say not to push, or to push only to a certain branch, follow them, and
pass `--no-push` to Kommit.

## Don't

- Don't change `.kommit.yaml` to make your commit pass, unless the user asks you to.
- Don't add types or scopes from other conventions (such as `test`, `build` or `ci`) that
  the config doesn't list.
- Don't bypass hooks with `--no-verify`, or change signing settings, to get a commit through.
