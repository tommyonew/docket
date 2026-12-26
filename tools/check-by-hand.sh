#!/bin/bash
# Tommy writes the files of the list in PLAN.md 3.1. This fails when a commit that Claude signed changes one of them.
# Only the commit that creates the file may be signed, while every body in it is still TODO("by hand").
set -euo pipefail
cd "$(git rev-parse --show-toplevel)"
folder=docket-domain/src/main/kotlin/dev/docket/domain

files=$(awk '/^### /{ in_list = ($2 == "3.1") } in_list && /^\| `/{ split($0, part, "`"); print part[2] }' PLAN.md)
if [ -z "$files" ]; then
    echo "check-by-hand: PLAN.md 3.1 lists no file" >&2
    exit 1
fi

signed_by_claude() {
    git show --no-patch --format='Author: %an <%ae>%n%B' "$1" |
        grep -iE '^(Author|Co-Authored-By): Claude|^Claude-Session:|<[^>]*@anthropic\.com>' >/dev/null
}

# Without comments and TODO bodies, a file of signatures has no "=", no block body and no init.
only_signatures() {
    git show "$1:$2" | perl -0777 -ne '
        s{/\*.*?\*/|//[^\n]*}{}gs;
        s/=\s*TODO\("by hand"\)|\{\s*TODO\("by hand"\)\s*\}/;/g;
        exit 1 if /=|\binit\b|\bby\b|\bget\(\)\s*\{/;
        exit 1 if /\bfun\b(?:(?!\b(?:class|interface|object)\b)[^{};])*\{/;
    '
}

failed=0
for file in $files; do
    path=$folder/$file
    for commit in $(git rev-list --full-history HEAD -- "$path"); do
        # For a merge, -c names only a file that differs from every parent.
        change=$(git diff-tree -c -r --root --no-commit-id --name-status "$commit" -- "$path" | cut -f1)
        if [ -z "$change" ] || ! signed_by_claude "$commit"; then continue; fi
        if [ "$change" = A ] && only_signatures "$commit" "$path"; then continue; fi
        echo "check-by-hand: ${commit:0:7}, signed by Claude, changes $path" >&2
        failed=1
    done
done
exit $failed
