# Development workflow

How this fork is developed. The files come from `psm8/dev-template`, with the Maven parts replaced by Gradle ones.

## Set up a clone

`bash bootstrap.sh`. It prints one line per item (OK, FIXED or MISSING) and is safe to rerun.

## Branches

- `main`: version 4 plus this fork's changes. All work branches from it and merges back by squash.
- `upstream/main`: version 3, deprecated by upstream. Never merge it.
- `upstream/develop`: upstream's version 4. Bring it in with a merge commit, never a squash or a rebase: `git fetch upstream && git merge upstream/develop`.

## From idea to merge

1. **Issue.** Every piece of work starts as a GitHub issue ([issue tracker](issue-tracker.md)).
2. **Propose.** `/openspec-propose`: grilling, glossary and ADRs, a proposal with design, specs and tasks, then tickets once you say go.
3. **Build.** `/ps-autoloop <change>`: one ticket at a time, test first, one stacked PR per ticket.
4. **Review.** `code-review` and `/ps-anti-ai-slop-code-review` until a round finds nothing.
5. **Merge.** Squash, with the PR title as the commit subject. After the last ticket, `/openspec-archive-change` folds the change into `docs/specs/`, `GLOSSARY.md` and `docs/adr/`.

## Checks

| Command | What it runs |
|---|---|
| `scripts/ci-local.sh` | Everything CI runs: `build docs secrets` |
| `scripts/ci-local.sh build` | ktfmt on changed files, unit tests, debug APK |
| `scripts/gradleq :core:jvmTest` | The fastest test loop |

- Git hooks: gitleaks and ktfmt before a commit, Conventional Commits for the message.
- When Claude stops after changing build inputs, a hook formats the changed files and tests the affected modules.
- No check covers the integration tests in `app/src/commonTest` (diary, recipes, meal plan) or the crypto tests: they are skipped without a device. Start an emulator and run `scripts/gradleq :app:connectedAndroidDeviceTest` before merging a change that touches event handlers.

## Hindsight memory export

Off until `.hindsight/recipient.txt` holds an age public key. This fork is public, so an export would be public too, although encrypted.
