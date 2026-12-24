#!/usr/bin/env bash
# Formats or checks Kotlin files with the ktfmt version pinned in flake.nix. Only files this fork changed are
# touched: reformatting upstream's files would turn every upstream merge into conflicts.
# Usage: scripts/ktfmt.sh apply|check [--staged]
#   default: files changed since the merge base with main, plus uncommitted and untracked ones
#   --staged: files in the index (pre-commit)
set -euo pipefail
cd "$(git rev-parse --show-toplevel)"
. scripts/lib/base-ref.sh

version=0.64
sha=b8fbb814808d8da33f74a7bbacb6d1748cef81c0202a7f829b87139520b51273

mode=${1:-}
case "$mode" in
  apply) flags=(--kotlinlang-style) ;;
  check) flags=(--kotlinlang-style --dry-run --set-exit-if-changed) ;;
  *) echo "usage: $0 apply|check [--staged]" >&2; exit 2 ;;
esac

list() {
  if [ "${1:-}" = --staged ]; then
    git -c core.quotePath=false diff --cached --name-only --diff-filter=ACMR -- '*.kt' '*.kts'
    return
  fi
  local ref base
  ref=$(base_ref) || { echo "ktfmt.sh: no origin/main or upstream/develop; run bash bootstrap.sh" >&2; return 1; }
  base=$(git merge-base HEAD "$ref")
  git -c core.quotePath=false diff --name-only --diff-filter=ACMR "$base" -- '*.kt' '*.kts'
  git -c core.quotePath=false ls-files -o --exclude-standard -- '*.kt' '*.kts'
}
files=$(list "${2:-}")
[ -n "$files" ] || { echo "ktfmt: no changed Kotlin files"; exit 0; }

grep -qF "$sha" flake.nix || { echo "ktfmt.sh: flake.nix pins another ktfmt; update version and sha here" >&2; exit 1; }
dir="${XDG_CACHE_HOME:-$HOME/.cache}/ci-tools/ktfmt-$version"
jar="$dir/ktfmt.jar"
if ! echo "$sha  $jar" | sha256sum -c --quiet - >/dev/null 2>&1; then
  mkdir -p "$dir"
  curl -fsSL -o "$jar.tmp" "https://github.com/facebook/ktfmt/releases/download/v$version/ktfmt-$version-with-dependencies.jar"
  echo "$sha  $jar.tmp" | sha256sum -c --quiet - || { rm -f "$jar.tmp"; echo "ktfmt.sh: checksum mismatch" >&2; exit 1; }
  mv "$jar.tmp" "$jar"
fi
command -v cygpath >/dev/null && jar=$(cygpath -m "$jar")

# An argument file keeps long file lists under Windows' 32 KB command-line limit.
args=$(mktemp); trap 'rm -f "$args"' EXIT
printf '%s\n' "${flags[@]}" "$files" > "$args"
command -v cygpath >/dev/null && argfile=$(cygpath -m "$args") || argfile=$args
# JAVA_HOME first, like gradlew: the java on PATH may be too old.
java=${JAVA_HOME:+$JAVA_HOME/bin/}java
if ! "$java" -jar "$jar" "@$argfile"; then
  [ "$mode" = check ] && echo "ktfmt: the files above are not formatted. Run scripts/ktfmt.sh apply and stage the result." >&2
  exit 1
fi
