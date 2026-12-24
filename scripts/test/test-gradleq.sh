#!/usr/bin/env bash
# Offline test for scripts/gradleq: a stub Gradle in a throwaway git repo.
set -euo pipefail
src=$(cd "$(dirname "$0")/.." && pwd)
work=$(mktemp -d); trap 'rm -rf "$work"' EXIT
cd "$work" && git init -q . && mkdir -p scripts .claude/hooks "bin dir"
cp "$src/gradleq" scripts/ && echo ':' > .claude/hooks/java-home.sh
cat > "bin dir/gradle" <<'G'
#!/usr/bin/env bash
echo "args: $*"
[ -z "${FAKE_SILENT:-}" ] || { echo "JAVA_HOME is not defined correctly"; exit 1; }
d=core/build/test-results/jvmTest; mkdir -p "$d"
if [ "${FAKE_RC:-1}" = 0 ]; then
  echo '<testsuite><testcase classname="B" name="ok"/><testcase classname="B" name="later"><skipped/></testcase></testsuite>' > "$d/TEST-B.xml"
  echo "BUILD SUCCESSFUL in 1s"; exit 0
fi
echo '<testsuite><testcase classname="A" name="ok"/><testcase classname="A" name="b"><failure message="&#10;expected: 2&#10; but was: 1"/></testcase></testsuite>' > "$d/TEST-A.xml"
printf 'e: file:///A.kt:1:1 Unresolved reference\n* What went wrong:\nExecution failed for task :core:jvmTest.\n\n* Try:\n> generic advice\nBUILD FAILED in 1s\n'
exit 1
G
chmod +x "bin dir/gradle"; export GRADLE="$work/bin dir/gradle"
fail() { echo "FAIL: $*"; echo "$out"; exit 1; }
has() { grep -qF -- "$1" <<<"$out" || fail "missing '$1'"; }

rc=0; out=$(scripts/gradleq test) || rc=$?
[ "$rc" = 1 ] || fail "rc=$rc"
has 'Unresolved reference'; has 'Execution failed'; has 'BUILD FAILED'; has 'A#b: expected: 2 but was: 1'
has 'tests run: 2, failed: 1, skipped: 0'; has 'EXIT=1'
! grep -q 'generic advice' <<<"$out" || fail "advice not stripped"
echo "ok   failing build: exit code, compiler error, cause and failed test"

touch -d '1 minute ago' core/build/test-results/jvmTest/TEST-A.xml
rc=0; out=$(FAKE_RC=0 scripts/gradleq test) || rc=$?
[ "$rc" = 0 ] || fail "rc=$rc"
has 'tests run: 2, failed: 0, skipped: 1'
echo "ok   green build: stale report ignored, skipped test counted"

rc=0; out=$(FAKE_SILENT=1 scripts/gradleq test) || rc=$?
[ "$rc" = 1 ] || fail "rc=$rc"; has 'JAVA_HOME is not defined'
echo "ok   a failure Gradle does not report shows the log tail"

touch .logs/gradle-20000101-000000-{01..20}.log
out=$(FAKE_RC=0 scripts/gradleq test)
n=$(find .logs -name 'gradle-*.log' | wc -l); [ "$n" -eq 20 ] || fail "$n logs kept"
echo "ok   log rotation"
