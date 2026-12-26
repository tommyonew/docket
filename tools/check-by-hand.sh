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

# Takes away what a signature may have. Whatever is left over is code. When in doubt, it says no.
only_signatures() {
    git show "$1:$2" | perl -0777 -ne '
        # In one pass, so that a comment sign inside a text does not count.
        s{("by hand")|"(?:\\.|[^"\\\n])*"|//[^\n]*|/\*.*?\*/}{$1 // " "}ges;
        s/=\s*TODO\("by hand"\)|\{\s*TODO\("by hand"\)\s*\}/;/g;
        # After a TODO comes the next declaration, not the rest of an expression.
        exit 1 if /;\s*(?![\s;}\@]|\z|(?:public|internal|private|protected|override|operator|infix|inline|suspend
            |abstract|open|data|value|sealed|enum|class|interface|object|companion|fun|val|var|const|typealias)\b)/x;
        exit 1 if /=|\b(?:init|by|this|super)\b/;

        # A round bracket belongs to a function, a class, an annotation or a function type. Anything else is a call.
        my $rest = $_;
        $rest =~ s/\@[\w.:]+\s*\(|\bfun\s+(?:<[^>]*>\s*)?(?:[\w.]+(?:<[^>]*>)?\??\.)?\w+\s*\(//g;
        $rest =~ s/\bclass\s+\w+(?:<[^>]*>)?\s*\(|\bconstructor\s*\(|\bget\s*\(//g;
        exit 1 if $rest =~ /[\w>]\s*\(/;

        # A curly bracket belongs to a type, never to a function, an enum constant or a lambda.
        1 while s/\([^()]*\)/ /;
        s/\b(class\s+\w+(?:<[^>]*>)?)\s+(?:(?:public|internal|private|protected)\s+)?constructor\b/$1/g;
        while (/([^;{}]*)\{/g) {
            my @words = $1 =~ /\b(class|interface|object|fun|constructor|get|set|val|var)\b/g;
            exit 1 unless @words && $words[-1] =~ /^(?:class|interface|object)$/;
        }
    '
}

blob() { git rev-parse --quiet --verify "$1:$2" || echo none; }

# A merge must take the file from the side that changed it. If both sides did, Tommy merges.
merge_keeps_file() {
    local start base ours theirs
    start=$(git merge-base "$1^1" "$1^2") || return 1
    base=$(blob "$start" "$2") ours=$(blob "$1^1" "$2") theirs=$(blob "$1^2" "$2")
    if [ "$ours" = "$base" ]; then
        ours=$theirs
    elif [ "$theirs" != "$base" ] && [ "$theirs" != "$ours" ]; then
        return 1
    fi
    [ "$(blob "$1" "$2")" = "$ours" ]
}

failed=0
refuse() {
    echo "check-by-hand: ${1:0:7}, signed by Claude, changes $2" >&2
    failed=1
}

merges=$(git rev-list --merges HEAD)
for file in $files; do
    path=$folder/$file
    for commit in $(git rev-list --no-merges --full-history HEAD -- "$path"); do
        if ! signed_by_claude "$commit"; then continue; fi
        change=$(git diff-tree -r --root --no-commit-id --name-status "$commit" -- "$path" | cut -f1)
        if [ "$change" = A ] && only_signatures "$commit" "$path"; then continue; fi
        refuse "$commit" "$path"
    done
    for merge in $merges; do
        if signed_by_claude "$merge" && ! merge_keeps_file "$merge" "$path"; then refuse "$merge" "$path"; fi
    done
done
if [ $failed = 1 ]; then
    echo "check-by-hand: take the change out of that commit, or see CLAUDE.md 3 if Tommy asked for it" >&2
fi
exit $failed
