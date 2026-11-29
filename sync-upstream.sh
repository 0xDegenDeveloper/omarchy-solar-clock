#!/usr/bin/env bash
# Pull Omarchy's stock weather widget into this clone.
#
# The `upstream` branch holds only Omarchy's files (plus this clone's
# manifest). This script snapshots the installed stock plugin onto that
# branch without checking it out, then merges it into the current branch.
#
#   ./sync-upstream.sh            snapshot + merge
#   ./sync-upstream.sh --check    exit 1 if the stock plugin changed, touch nothing
#   ./sync-upstream.sh --no-merge snapshot onto upstream, merge yourself later
#
# The shell hot-reloads this directory. If a merge conflicts, the widget may
# break until you resolve it (or `git merge --abort`).
set -euo pipefail

STOCK="${OMARCHY_PATH:-/usr/share/omarchy}/shell/plugins/panels/weather"
BRANCH=upstream
cd "$(dirname "$(readlink -f "$0")")"

mode=merge
case "${1:-}" in
  --check) mode=check ;;
  --no-merge) mode=snapshot ;;
  "") ;;
  *) echo "usage: $0 [--check|--no-merge]" >&2; exit 2 ;;
esac

[[ -d $STOCK ]] || { echo "stock plugin not found: $STOCK" >&2; exit 1; }
git rev-parse --verify -q "$BRANCH" >/dev/null || { echo "no '$BRANCH' branch" >&2; exit 1; }

# Build the upstream tree in a throwaway index: this clone's manifest, plus
# every stock file except Omarchy's manifest. Files Omarchy deleted drop out.
idx=$(mktemp)
trap 'rm -f "$idx"' EXIT
export GIT_INDEX_FILE=$idx
git read-tree --empty
git ls-tree "$BRANCH" -- manifest.json | git update-index --index-info
while IFS= read -r -d '' file; do
  rel=${file#"$STOCK"/}
  [[ $rel == manifest.json ]] && continue
  blob=$(git hash-object -w -- "$file")
  git update-index --add --cacheinfo "100644,$blob,$rel"
done < <(find "$STOCK" -type f -print0)
tree=$(git write-tree)
unset GIT_INDEX_FILE

if [[ $tree == "$(git rev-parse "$BRANCH^{tree}")" ]]; then
  echo "omarchy.weather unchanged since last sync."
  if [[ $mode == merge ]] && ! git merge-base --is-ancestor "$BRANCH" HEAD; then
    git merge --no-edit "$BRANCH"
  fi
  exit 0
fi

if [[ $mode == check ]]; then
  echo "omarchy.weather changed upstream:"
  git diff --stat "$BRANCH" "$tree"
  exit 1
fi

version=$(omarchy version 2>/dev/null || echo unknown)
commit=$(git commit-tree "$tree" -p "$BRANCH" -m "Sync omarchy.weather from Omarchy $version")
git update-ref "refs/heads/$BRANCH" "$commit"
echo "Snapshotted Omarchy $version onto $BRANCH:"
git diff --stat "$BRANCH~1" "$BRANCH"

[[ $mode == merge ]] || exit 0
if [[ -n $(git status --porcelain --untracked-files=no) ]]; then
  echo "Working tree has uncommitted changes; commit them, then: git merge $BRANCH" >&2
  exit 1
fi
git merge --no-edit "$BRANCH"
