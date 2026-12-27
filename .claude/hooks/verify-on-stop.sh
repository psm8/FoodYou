#!/usr/bin/env bash
# Stop: when build inputs changed since the last green run, format the changed Kotlin files and run the unit tests
# and debug compile of the affected modules once. A failure goes back to Claude once; a second one only warns.
set -u
cd "${CLAUDE_PROJECT_DIR:-$(pwd)}" || exit 0
VERIFY_TIMEOUT="${VERIFY_TIMEOUT:-280}"
git rev-parse --is-inside-work-tree >/dev/null 2>&1 || exit 0

# Cheap path first: a turn without build-input changes costs only a few git calls.
paths=('*.kt' '*.kts' 'gradle/libs.versions.toml' 'gradle.properties' ':(glob)**/src/**/*.xml' ':(glob)**/src/**/*.sql')
changed=$(git diff --name-only HEAD -- "${paths[@]}"; git ls-files -o --exclude-standard -- "${paths[@]}")
[ -n "$changed" ] || exit 0

fingerprint() {
  { git diff HEAD -- "${paths[@]}"
    u=$(git ls-files -o --exclude-standard -- "${paths[@]}"); printf '%s\n' "$u"
    [ -z "$u" ] || printf '%s\n' "$u" | git hash-object --stdin-paths; } | git hash-object --stdin
}
stamp=.logs/verify-green
[ "$(cat "$stamp" 2>/dev/null)" = "$(fingerprint)" ] && exit 0

input=$(cat)
[[ $input =~ \"stop_hook_active\"[[:space:]]*:[[:space:]]*true ]] && active=true || active=false
warn() {
  local m=${1//[[:cntrl:]]/ }; m=${m//\\/\\\\}; m=${m//\"/\\\"}
  printf '{"systemMessage":"%s"}' "$m"; exit 0
}
report() {
  [ "$active" = true ] && warn "verify hook: still failing. $(printf '%s' "$1" | head -c 600)"
  { echo "verify hook failed. Fix it before stopping, or say clearly that the build is red:"; printf '%s\n' "$1" | tail -60; } >&2
  exit 2
}

# app depends on core and kcalibi, androidApp on app: a change outside app/ and androidApp/ runs everything.
tasks=(:core:jvmTest :kcalibi:jvmTest :app:testAndroidHostTest :androidApp:compileDebugKotlin)
grep -qvE '^(app|androidApp)/' <<<"$changed" || tasks=(:app:testAndroidHostTest :androidApp:compileDebugKotlin)
grep -qvE '^androidApp/' <<<"$changed" || tasks=(:androidApp:compileDebugKotlin)

mkdir -p .logs
out=$(scripts/ktfmt.sh apply 2>&1) || report "$out"
out=$(timeout "$VERIFY_TIMEOUT" scripts/gradleq "${tasks[@]}" 2>&1); rc=$?
# Stamped after formatting: the formatted tree is what passed.
if [ $rc -eq 0 ]; then fingerprint > "$stamp"; exit 0; fi
[ $rc -eq 124 ] && warn "verify hook: ${tasks[*]} took over $VERIFY_TIMEOUT s and was stopped; run scripts/gradleq ${tasks[*]} before calling this done."
report "$out"
