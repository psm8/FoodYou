#!/usr/bin/env bash
# Deterministic test for .githooks: temp repo, core.hooksPath -> the hooks dir, stub ktfmt.sh and gitleaks that log their args.
set -uo pipefail
hooks="$(cd "${HOOKS:-$(dirname "$0")/..}" && pwd)"
sandbox="$(mktemp -d)"
trap 'rm -rf "$sandbox"' EXIT
repo="$sandbox/repo" klog="$sandbox/ktfmt.log" glog="$sandbox/gitleaks.log"
fails=0
pass() { echo "PASS $1"; }
fail() { echo "FAIL $1"; fails=$((fails + 1)); }
check() { if eval "$2"; then pass "$1"; else fail "$1"; fi; }
expect_ok()   { if "${@:2}" >"$sandbox/out" 2>&1; then pass "$1"; else fail "$1"; cat "$sandbox/out"; fi; }
expect_fail() { if "${@:2}" >"$sandbox/out" 2>&1; then fail "$1"; else pass "$1"; fi; }

git init -q -b main "$repo"
cd "$repo" || exit 1
git config user.email t@t && git config user.name t && git config core.hooksPath "$hooks" && git config core.autocrlf false
export XDG_CONFIG_HOME="$sandbox/xdg"
mkdir -p scripts
printf '#!/usr/bin/env bash\necho "$*" >> "%s"\n[ -z "$STUB_KTFMT_FAIL" ] || { echo "Main.kt"; exit 1; }\n' "$klog" > scripts/ktfmt.sh
chmod +x scripts/ktfmt.sh
mkdir -p "$sandbox/bin"
printf '#!/bin/sh\necho "$*" >> "%s"\n[ -z "$STUB_GITLEAKS_FAIL" ] || { echo "Finding: AKIA..."; exit 1; }\n' "$glog" > "$sandbox/bin/gitleaks"
chmod +x "$sandbox/bin/gitleaks"
export PATH="$sandbox/bin:$PATH"
git add scripts && git commit -q -m "chore: seed" 2>/dev/null || { echo "seed commit failed"; exit 1; }

echo 'class A' > A.kt && git add A.kt
: > "$klog"
expect_ok "kotlin commit" git commit -q -m "feat(core): add A"
check "ktfmt checks the staged files" "[[ \"\$(cat '$klog')\" == 'check --staged' ]]"
check "gitleaks scans the staged changes" "grep -q -- 'git --pre-commit --staged' '$glog'"
echo 'class B' > B.kt && git add B.kt
STUB_KTFMT_FAIL=1 expect_fail "unformatted kotlin blocks the commit" git commit -q -m "feat: b"
git rm -q --cached B.kt
echo x > notes.txt && git add notes.txt
: > "$klog"
expect_ok "non-kotlin commit" git commit -q -m "docs: notes"
check "ktfmt not started" "[[ ! -s '$klog' ]]"

echo k > key.txt && git add key.txt
STUB_GITLEAKS_FAIL=1 expect_fail "gitleaks finding blocks the commit" git commit -q -m "chore: key"
check "gitleaks block is explained" "grep -q 'gitleaks found a secret' '$sandbox/out'"
no_gitleaks=$(tr ':' '\n' <<<"$PATH" | while IFS= read -r d; do [ -e "$d/gitleaks" ] || [ -e "$d/gitleaks.exe" ] || printf '%s:' "$d"; done)
PATH="$no_gitleaks" expect_fail "missing gitleaks fails with an install hint" git commit -q -m "chore: key"
check "install hint names bootstrap" "grep -q 'gitleaks not found. Install: bash bootstrap.sh' '$sandbox/out'"
git rm -q --cached key.txt

echo y >> notes.txt && git add notes.txt
expect_ok "multi-scope accepted" git commit -q -m "refactor(api,core): x"
echo z >> notes.txt && git add notes.txt
expect_fail "non-conventional rejected" git commit -q -m "E01: foo"
check "rejected by commit-msg" "grep -q 'not a Conventional Commit' '$sandbox/out'"
git commit -q -m "docs: z" 2>/dev/null

printf '#!/bin/sh\necho clone-guard-ran\nexit 1\n' > .git/hooks/pre-commit && chmod +x .git/hooks/pre-commit
echo g > g.txt && git add g.txt
expect_fail "a guard in .git/hooks still blocks" git commit -q -m "chore: g"
check "guard output shown" "grep -q clone-guard-ran '$sandbox/out'"
rm .git/hooks/pre-commit

mkdir -p "$XDG_CONFIG_HOME/git/hooks"
printf '#!/bin/sh\necho personal-hook-ran\n[ -z "$STUB_PERSONAL_FAIL" ]\n' > "$XDG_CONFIG_HOME/git/hooks/pre-commit"
chmod +x "$XDG_CONFIG_HOME/git/hooks/pre-commit"
echo p > p.txt && git add p.txt
expect_ok "personal hook runs" git commit -q -m "chore: p"
check "personal hook output shown" "grep -q personal-hook-ran '$sandbox/out'"
echo q > q.txt && git add q.txt
STUB_PERSONAL_FAIL=1 expect_fail "failing personal hook blocks the commit" git commit -q -m "chore: q"
rm -rf "$XDG_CONFIG_HOME/git"
expect_ok "no personal hook: commit passes" git commit -q -m "chore: q"

git init -q --bare "$sandbox/origin.git" && git remote add origin "$sandbox/origin.git"
expect_ok "pre-push before the export is set up" git push -q origin HEAD:refs/heads/main
check "pre-push is silent without a recipient key" "[[ ! -s '$sandbox/out' ]]"
mkdir .hindsight && echo age1x > .hindsight/recipient.txt
expect_ok "pre-push without an export passes" git push -q origin HEAD:refs/heads/main
check "pre-push asks for a first export" "grep -q 'no Hindsight memory export yet' '$sandbox/out'"
old=$(GIT_COMMITTER_DATE='2000-01-01T00:00:00Z' git commit-tree "$(git mktree </dev/null)" -m old)
git update-ref refs/heads/hindsight-memory "$old"
expect_ok "pre-push with a stale export passes" git push -q origin HEAD:refs/heads/main
check "pre-push warns about the stale export" "grep -qE 'export is [0-9]+ days old' '$sandbox/out'"
git update-ref refs/heads/hindsight-memory "$(git commit-tree "$(git mktree </dev/null)" -m new)"
expect_ok "pre-push with a fresh export passes" git push -q origin HEAD:refs/heads/main
check "pre-push is silent for a fresh export" "[[ ! -s '$sandbox/out' ]]"

echo "---"
[[ $fails -eq 0 ]] && echo "ALL PASSED" || echo "$fails FAILED"
exit "$fails"
