# shellcheck shell=bash
# Sourced. base_ref prints the branch that changes are compared with: the fork's main, else upstream's.
base_ref() {
  git rev-parse -q --verify --abbrev-ref origin/main 2>/dev/null ||
    git rev-parse -q --verify --abbrev-ref upstream/develop 2>/dev/null
}
