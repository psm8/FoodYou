# Development workflow

## Set up a clone

`bash bootstrap.sh`. It prints one line per item (OK, FIXED or MISSING) and is safe to rerun.

## Branches

All work branches from `main` and merges back by squash. A change with several tickets collects them on a feature branch first: its stacked pull requests merge into that branch with merge commits, because a squash replaces commits the next pull request still contains and makes it conflict.

To take in updates from the original app, run `git fetch upstream && git merge upstream/develop` on a branch and merge its pull request with a merge commit: a squash would bring the same conflicts back next time. Contributing back is not a goal, so never limit a change to keep it mergeable.

## From idea to merge

1. **Issue.** Every piece of work starts as a GitHub issue. An idea in plain words is enough ([kinds of issues](issue-tracker.md#kinds-of-issues)).
2. **Propose.** `/openspec-propose`: grilling, glossary and ADRs, a proposal with design, specs and tasks, then tickets once you say go. A change that adds or moves screens gets a clickable prototype first (`prototype`), the owner picks a version, and every PR that changes a screen shows it in screenshots.
3. **Build.** `/ps-autoloop <change>`: one ticket at a time, test first, one stacked PR per ticket.
4. **Review.** `code-review` and `/ps-anti-ai-slop-code-review` until a round finds nothing. Then `ps-break-it` breaks the code, tries wrong entries and starts the PR description with what the owner has to decide and read.
5. **Merge.** Stacked PRs into the feature branch with a merge commit, bottom one first; everything into `main` by squash, with the PR title as the commit subject. After the last ticket, `/openspec-archive-change` folds the change into `docs/specs/`, `GLOSSARY.md` and `docs/adr/`.

## Checks

| Command | What it runs |
|---|---|
| `scripts/ci-local.sh` | What CI runs: `build docs secrets`, without the walkthroughs |
| `scripts/ci-local.sh build` | ktfmt on changed files, unit tests, debug APK |
| `scripts/ci-local.sh walkthroughs` | The stories in the running app, on an emulator. Linux only, so usually CI ([README](../../walkthroughs/README.md)) |
| `scripts/gradleq :core:jvmTest :kcalibi:jvmTest` | The fastest test loop |

- Git hooks: gitleaks and ktfmt before a commit, Conventional Commits for the message.
- When Claude stops after changing build inputs, a hook formats the changed files and tests the affected modules.
- No check covers the integration tests in `app/src/commonTest` (diary, recipes, meal plan) or the crypto tests: they are skipped without a device. Start an emulator and run `scripts/gradleq :app:connectedAndroidDeviceTest` before merging a change that touches event handlers.

## Hindsight memory export

Off until `.hindsight/recipient.txt` holds an age public key. This repo is public, so an export would be public too, although encrypted.
