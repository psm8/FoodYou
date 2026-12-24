#!/usr/bin/env bash
# shellcheck disable=SC2034 # rc is read inside the check strings
# Offline test for verify-on-stop.sh: temp git repo with stub gradleq and ktfmt.sh.
set -u
kit="$(cd "$(dirname "$0")/../../.." && pwd)"
sb="$(mktemp -d)"; trap 'rm -rf "$sb"' EXIT
repo="$sb/repo"; mkdir -p "$repo"; cd "$repo" || exit 1
export CLAUDE_PROJECT_DIR="$repo" LOG="$sb/calls"
fails=0
check() { if eval "$2"; then echo "ok   $1"; else echo "FAIL $1"; fails=$((fails + 1)); fi; }
hook() { printf '{"stop_hook_active":%s}' "${1:-false}" | bash "$kit/.claude/hooks/verify-on-stop.sh" >"$sb/out" 2>"$sb/err"; }
calls() { wc -l < "$LOG" | tr -d ' '; }
is_warning() { node -e 'JSON.parse(require("fs").readFileSync(0)).systemMessage || process.exit(1)' < "$sb/out"; }
: > "$LOG"
git init -q && git config user.email t@t && git config user.name t && git config core.autocrlf false
mkdir -p scripts core/src app/src androidApp/src
printf '#!/usr/bin/env bash\necho "$*" >> "$LOG"\n[ -z "${STUB_SLEEP:-}" ] || sleep "$STUB_SLEEP"\necho "stub \\"output\\""\nexit "${STUB_RC:-0}"\n' > scripts/gradleq
printf '#!/usr/bin/env bash\n[ -z "${STUB_FORMAT:-}" ] || echo "// formatted" > "$STUB_FORMAT"\n' > scripts/ktfmt.sh
chmod +x scripts/*; echo '.logs/' > .gitignore
git add -A && git commit -qm init

echo x > README.md; hook
check "a docs change runs nothing" '[ "$(calls)" = 0 ]'
echo a > androidApp/src/A.kt; hook
check "androidApp change only compiles" '[ "$(tail -1 "$LOG")" = ":androidApp:compileDebugKotlin" ]'
hook
check "an unchanged tree is not verified twice" '[ "$(calls)" = 1 ]'
echo a > app/src/A.kt; hook
check "app change skips core tests" '[ "$(tail -1 "$LOG")" = ":app:testAndroidHostTest :androidApp:compileDebugKotlin" ]'
echo a > core/src/A.kt; STUB_FORMAT=core/src/A.kt hook
check "core change runs everything" '[[ "$(tail -1 "$LOG")" == ":core:jvmTest "* ]]'
hook
check "the formatted tree is what was stamped" '[ "$(calls)" = 3 ]'
echo b > core/src/A.kt; STUB_RC=1 hook; rc=$?
check "a red build goes back to Claude" '[ $rc = 2 ] && grep -q "stub" "$sb/err"'
STUB_RC=1 hook true; rc=$?
check "a second failure only warns" '[ $rc = 0 ] && is_warning'
VERIFY_TIMEOUT=1 STUB_SLEEP=5 hook; rc=$?
check "a timeout only warns" '[ $rc = 0 ] && is_warning && grep -q "took over 1 s" "$sb/out"'
check "settings.json gives the hook more time than its own timeout" \
  'node -e "const h=require(process.argv[1]).hooks.Stop[0].hooks[0]; process.exit(h.timeout > 280 ? 0 : 1)" "$(cygpath -m "$kit" 2>/dev/null || echo "$kit")/.claude/settings.json"'
echo; [ $fails = 0 ] && echo "ALL PASSED" || { echo "$fails FAILED"; exit 1; }
