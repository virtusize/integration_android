#!/usr/bin/env bash
#
# Bump the Virtusize Android SDK (integration_android) version everywhere the tree pins it.
#
# Usage:
#   bump-version.sh                      # target = patch+1, or the newest "### X.Y.Z" in CHANGELOG.md
#                                        #          when the changelog is already ahead of the code
#   bump-version.sh --release 2.13.0     # target = 2.13.0 (explicit)
#   bump-version.sh --dry-run            # print what would change, touch nothing
#   bump-version.sh --commit             # after the bump: commit "Increment version: X.Y.Z" (version
#                                        #   files only), tag X.Y.Z, push branch + tag
#   bump-version.sh --commit --no-push   # same, but leave the commit and tag local
#   bump-version.sh --message           # print the release announcement for the current version
#   bump-version.sh --github-notes      # print the GitHub release notes for the current version
#
# Source of truth for the CURRENT version: VERSION_NAME in buildSrc/.../Constants.kt.
# Replacements are pattern based (not "old literal -> new literal"), so a pin that drifted to an
# older version is brought back in line too. Released CHANGELOG entries are never rewritten: the
# pending "### Changes:" heading is renamed to the target, or a new section is inserted.
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../../../.." && pwd)"
cd "$REPO_ROOT"

SDK_NAME="integration_android"
CONSTANTS_KT="buildSrc/src/main/java/com/virtusize/android/constants/Constants.kt"
CHANGELOG="CHANGELOG.md"
HEADING="###"          # changelog heading level
HEADING_SUFFIX=":"     # recent entries are written "### X.Y.Z:"
TODO_LINE="- TODO: describe the changes in this release."

RELEASE=""
DRY_RUN=false
COMMIT=false
MESSAGE=false
GITHUB_NOTES=false
PUSH=true
while [[ $# -gt 0 ]]; do
    case "$1" in
        --release) RELEASE="${2:-}"; shift; [[ $# -gt 0 ]] && shift ;;
        --release=*) RELEASE="${1#--release=}"; shift ;;
        --dry-run) DRY_RUN=true; shift ;;
        --commit) COMMIT=true; shift ;;
        --no-push) PUSH=false; shift ;;
        --message) MESSAGE=true; shift ;;
        --github-notes) GITHUB_NOTES=true; shift ;;
        -h|--help) sed -n '2,19p' "$0"; exit 0 ;;
        *) echo "ERROR: unknown argument '$1'" >&2; exit 2 ;;
    esac
done
RELEASE="${RELEASE#v}"

V='[0-9]+\.[0-9]+\.[0-9]+'
SEMVER_RE="^${V}\$"
TMP="$(mktemp)"; trap 'rm -f "$TMP"' EXIT

# ---- helpers ------------------------------------------------------------------------------------
# echo -1 / 0 / 1 for a <, ==, > b
vercmp() {
    local IFS=.; local -a a=($1) b=($2)
    for i in 0 1 2; do
        if (( ${a[i]} < ${b[i]} )); then echo -1; return; fi
        if (( ${a[i]} > ${b[i]} )); then echo 1; return; fi
    done
    echo 0
}
bump_patch() { local IFS=.; local -a v=($1); echo "${v[0]}.${v[1]}.$(( v[2] + 1 ))"; }

# sed/awk always end the output with a newline; drop it again when <file> has none, so the diff
# stays limited to the version lines.
keep_eof() { if [[ -n "$(tail -c1 "$1")" ]]; then perl -pi -e 'chomp if eof' "$TMP"; fi; }

MANAGED=()
CHANGED=0
WARNINGS=0
# rewrite <file> <what> <ERE before the version> <ERE after the version> [new version]
# PRE/POST must not contain capture groups or '#'.
rewrite() {
    local f="$1" what="$2" pre="$3" post="$4" new="${5:-$TARGET}" n
    MANAGED+=("$f")
    if $COMMIT; then return; fi   # commit mode only collects the file list
    if [[ ! -f "$f" ]]; then echo "  WARN  missing file            $f"; WARNINGS=$((WARNINGS + 1)); return; fi
    if ! grep -qE "${pre}${V}${post}" "$f"; then
        echo "  WARN  pattern not found       $f ($what)"; WARNINGS=$((WARNINGS + 1)); return
    fi
    sed -E "s#(${pre})${V}(${post})#\\1${new}\\2#g" "$f" > "$TMP"; keep_eof "$f"
    n="$(diff "$f" "$TMP" | grep -c '^>' || true)"
    if [[ "$n" == "0" ]]; then echo "  ok    already $new          $f ($what)"; return; fi
    echo "  set   $n line(s) -> $new    $f ($what)"
    if ! $DRY_RUN; then cat "$TMP" > "$f"; CHANGED=$((CHANGED + 1)); fi
}

# ---- release commit: commit + tag + push an already bumped tree ------------------------------------
# Uses: CURRENT, SDK_NAME, HEADING, RELEASE_FILES (paths that may go into the commit),
#       RELEASE_CHANGELOGS (must each have a filled-in section for the version), DRY_RUN, PUSH.
die() { echo "ERROR: $*" >&2; exit 1; }
release_commit() {
    local version="$CURRENT" msg="Increment version: $CURRENT" branch remote f cl section
    local -a files=()
    local do_commit=true do_tag=true

    branch="$(git branch --show-current)"
    [[ -n "$branch" ]] || die "detached HEAD - check out a branch first."
    remote="$(git config "branch.$branch.remote" || true)"
    if [[ -z "$remote" ]]; then
        if git remote | grep -qx origin; then remote="origin"
        elif [[ "$(git remote | wc -l | tr -d ' ')" == "1" ]]; then remote="$(git remote)"
        else die "cannot tell which remote to push to - set an upstream for '$branch'."; fi
    fi

    # Release notes must be written: a section for the version, without the TODO placeholder.
    for cl in "${RELEASE_CHANGELOGS[@]}"; do
        [[ -f "$cl" ]] || continue
        section="$(awk -v h="$HEADING" -v ver="$version" '
            index($0, h " ") == 1 { t = $0; sub("^" h " +", "", t); sub(/:?[ \t]*$/, "", t); insec = (t == ver) }
            insec' "$cl")"
        [[ -n "$section" ]] || die "$cl has no '$HEADING $version' section - run the bump first."
        if printf '%s\n' "$section" | grep -q 'TODO'; then
            die "$cl still has a TODO under '$HEADING $version' - write the release notes first."
        fi
    done

    # Only the version files go into the commit; anything else that is modified or staged stays put.
    for f in "${RELEASE_FILES[@]}"; do
        git ls-files --error-unmatch -- "$f" >/dev/null 2>&1 || continue
        git diff --quiet HEAD -- "$f" && continue
        case " ${files[*]-} " in *" $f "*) continue ;; esac
        files+=("$f")
    done
    if (( ${#files[@]} == 0 )); then
        # Nothing to commit: fine when re-running after a failed tag/push, otherwise a mistake.
        [[ "$(git log -1 --format=%s)" == "$msg" ]] \
            || die "no version changes to commit and HEAD is not '$msg' - run the bump first."
        do_commit=false
    fi
    if git rev-parse -q --verify "refs/tags/$version" >/dev/null 2>&1; then
        $do_commit && die "tag $version already exists but the tree has uncommitted version changes."
        [[ "$(git rev-parse "$version^{commit}")" == "$(git rev-parse HEAD)" ]] \
            || die "tag $version already exists and does not point at HEAD."
        do_tag=false
    fi

    echo "$SDK_NAME release commit"
    echo "  version : $version"
    if $do_commit; then
        echo "  commit  : \"$msg\" on $branch, ${#files[@]} file(s):"
        printf '              %s\n' "${files[@]}"
    else
        echo "  commit  : already made ($(git rev-parse --short HEAD))"
    fi
    if $do_tag; then echo "  tag     : $version (annotated)"; else echo "  tag     : $version already at HEAD"; fi
    if $PUSH; then echo "  push    : $remote $branch + tag $version"; else echo "  push    : skipped (--no-push)"; fi
    if $DRY_RUN; then echo; echo "Dry run complete. Re-run without --dry-run to commit, tag and push."; return; fi
    echo

    if $do_commit; then git commit -q -m "$msg" -- "${files[@]}"; echo "Committed $(git rev-parse --short HEAD) \"$msg\""; fi
    if $do_tag; then git tag -a "$version" -m "$version"; echo "Tagged $version"; fi
    if $PUSH; then
        git push --atomic "$remote" "$branch" "refs/tags/$version" \
            || die "push failed - commit and tag exist locally; fix the cause and re-run with --commit."
        echo "Pushed $branch and tag $version to $remote"
    fi
}

# ---- release message: the announcement text for the current version --------------------------------
# Prints the "Release Updates" message built from the version's changelog section ($1 = changelog).
# Uses: CURRENT, SDK_NAME, HEADING.
release_message() {
    local cl="$1" body
    body="$(awk -v h="$HEADING" -v ver="$CURRENT" '
        index($0, h " ") == 1 { t = $0; sub("^" h " +", "", t); sub(/:?[ \t]*$/, "", t); insec = (t == ver); next }
        insec { sub(/^[-*] +/, ""); sub(/^#+ +/, ""); print }' "$cl" | sed -e :a -e '/^\n*$/{$d;N;ba' -e '}')"
    [[ -n "$body" ]] || die "$cl has no '$HEADING $CURRENT' section - run the bump first."
    if printf '%s\n' "$body" | grep -q 'TODO'; then
        die "$cl still has a TODO under '$HEADING $CURRENT' - write the release notes first."
    fi
    echo "Release Updates:"
    echo
    echo "New $SDK_NAME $CURRENT released."
    echo
    echo "Changes:"
    echo
    printf '%s\n' "$body" | sed '/./,$!d'
    echo
    echo
    echo "Sample apps updated and distributed to Google Play Store and Apple Test Flight"
}

# ---- GitHub release notes: the body for the GitHub release of the current version -------------------
# Prints "## What's Changed", the version's changelog section as written ($1 = changelog), and the
# "Full Changelog" compare link from the previous version tag to this one.
# Uses: CURRENT, HEADING.
github_notes() {
    local cl="$1" body remote url prev
    body="$(awk -v h="$HEADING" -v ver="$CURRENT" '
        index($0, h " ") == 1 { t = $0; sub("^" h " +", "", t); sub(/:?[ \t]*$/, "", t); insec = (t == ver); next }
        insec' "$cl" | sed -e :a -e '/^\n*$/{$d;N;ba' -e '}')"
    [[ -n "$body" ]] || die "$cl has no '$HEADING $CURRENT' section - run the bump first."
    if printf '%s\n' "$body" | grep -q 'TODO'; then
        die "$cl still has a TODO under '$HEADING $CURRENT' - write the release notes first."
    fi
    echo "## What's Changed"
    echo
    printf '%s\n' "$body" | sed '/./,$!d'

    # Compare link: newest X.Y.Z tag below the current version ... the current version.
    if git remote | grep -qx origin; then remote="origin"; else remote="$(git remote | head -1)"; fi
    url="$(git remote get-url "$remote" 2>/dev/null || true)"
    url="${url%.git}"
    url="$(printf '%s' "$url" | sed -E 's#^(git@|ssh://git@)github\.com[:/]#https://github.com/#')"
    prev="$(git tag -l | grep -E '^[0-9]+\.[0-9]+\.[0-9]+$' | grep -vx "$CURRENT" \
        | { cat; echo "$CURRENT"; } | sort -t. -k1,1n -k2,2n -k3,3n | grep -B1 -x "$CURRENT" | head -1)"
    if [[ "$url" == https://github.com/* && -n "$prev" && "$prev" != "$CURRENT" ]]; then
        echo
        echo "**Full Changelog**: $url/compare/$prev...$CURRENT"
    fi
}

# ---- current version ----------------------------------------------------------------------------
CURRENT="$(sed -nE "s/.*VERSION_NAME = \"(${V})\".*/\\1/p" "$CONSTANTS_KT" | head -1)"
if [[ ! "$CURRENT" =~ $SEMVER_RE ]]; then
    echo "ERROR: could not read VERSION_NAME from $CONSTANTS_KT" >&2; exit 1
fi

# ---- changelog state ----------------------------------------------------------------------------
# Pending notes: the topmost section heading is "## Changes" / "### Changes" (optional colon).
FIRST_HEADING="$(grep -m1 -E '^#{2,3} ' "$CHANGELOG" || true)"
PENDING=false
PENDING_RE='^#{2,3}\ +[Cc]hanges(:?)[[:space:]]*$'
NEW_HEADING=""
if [[ "$FIRST_HEADING" =~ $PENDING_RE ]]; then PENDING=true; PENDING_COLON="${BASH_REMATCH[1]}"; fi
CHANGELOG_TOP="$(grep -m1 -oE "^${HEADING} +${V}" "$CHANGELOG" | sed -E "s/^${HEADING} +//" || true)"

# ---- target version -----------------------------------------------------------------------------
if $GITHUB_NOTES; then
    github_notes "$CHANGELOG"
    exit 0
fi

if $MESSAGE; then
    release_message "$CHANGELOG"
    exit 0
fi

if $COMMIT; then
    if [[ -n "$RELEASE" ]]; then echo "ERROR: --commit works on the already bumped tree; do not combine it with --release." >&2; exit 2; fi
    TARGET="$CURRENT"
else
    if [[ -n "$RELEASE" ]]; then
        if [[ ! "$RELEASE" =~ $SEMVER_RE ]]; then
            echo "ERROR: --release must be X.Y.Z (got '$RELEASE')" >&2; exit 2
        fi
        TARGET="$RELEASE"; SOURCE="--release"
    elif $PENDING; then
        TARGET="$(bump_patch "$CURRENT")"; SOURCE="patch bump, pending '${FIRST_HEADING}' section"
    else
        case "$(vercmp "${CHANGELOG_TOP:-0.0.0}" "$CURRENT")" in
            1)  TARGET="$CHANGELOG_TOP"; SOURCE="newest $CHANGELOG entry" ;;
            0)  TARGET="$(bump_patch "$CURRENT")"; SOURCE="patch bump, $CHANGELOG top == current" ;;
            *)  echo "ERROR: newest $CHANGELOG entry (${CHANGELOG_TOP:-none}) is older than the code ($CURRENT)." >&2
                echo "       Fix the changelog or pass --release X.Y.Z." >&2; exit 1 ;;
        esac
    fi

    if [[ "$(vercmp "$TARGET" "$CURRENT")" != "1" ]]; then
        echo "ERROR: target $TARGET is not newer than current $CURRENT." >&2; exit 1
    fi
    if git rev-parse -q --verify "refs/tags/$TARGET" >/dev/null 2>&1 || git rev-parse -q --verify "refs/tags/v$TARGET" >/dev/null 2>&1; then
        echo "ERROR: a git tag for $TARGET already exists; pick another version." >&2; exit 1
    fi

    echo "$SDK_NAME version bump"
    echo "  current : $CURRENT   (VERSION_NAME in Constants.kt)"
    echo "  target  : $TARGET   (from $SOURCE)"
    $DRY_RUN && echo "  mode    : DRY RUN - nothing is written"
    echo
fi

# ---- 1) version pins ----------------------------------------------------------------------------
rewrite "$CONSTANTS_KT"            "VERSION_NAME"            'VERSION_NAME = "'               '"'
rewrite "gradle/libs.versions.toml" "virtusize catalog entry" '^virtusize = "'                 '"'
rewrite "README.md"                "install snippet"         'com\.virtusize\.android:virtusize:' ''
rewrite "README-JP.md"             "install snippet"         'com\.virtusize\.android:virtusize:' ''
rewrite "README-COMPOSE.md"        "install snippet"         'com\.virtusize\.android:virtusize:' ''

if $COMMIT; then
    RELEASE_FILES=("${MANAGED[@]}" "$CHANGELOG")
    RELEASE_CHANGELOGS=("$CHANGELOG")
    release_commit
    echo
    echo "==== Release message ===="
    release_message "$CHANGELOG"
    echo
    echo "==== GitHub release notes ===="
    github_notes "$CHANGELOG"
    exit 0
fi

# ---- 2) changelog -------------------------------------------------------------------------------
PLACEHOLDER=false
TARGET_RE="${TARGET//./\\.}"
if grep -qE "^${HEADING} +${TARGET_RE}:?[[:space:]]*$" "$CHANGELOG"; then
    echo "  ok    ${HEADING} $TARGET already present   $CHANGELOG"
elif $PENDING; then
    NEW_HEADING="${HEADING} ${TARGET}${PENDING_COLON}"
    echo "  set   '${FIRST_HEADING}' -> '${NEW_HEADING}'   $CHANGELOG"
    if ! $DRY_RUN; then
        awk -v new="$NEW_HEADING" '
            !done && /^###? +[Cc]hanges:?[ \t]*$/ { print new; done = 1; next }
            { print }
        ' "$CHANGELOG" > "$TMP" && keep_eof "$CHANGELOG" && cat "$TMP" > "$CHANGELOG"; CHANGED=$((CHANGED + 1))
    fi
else
    echo "  add   ${HEADING} ${TARGET}${HEADING_SUFFIX} (TODO placeholder)   $CHANGELOG"
    PLACEHOLDER=true
    if ! $DRY_RUN; then
        awk -v h="$HEADING" -v ver="$TARGET" -v sfx="$HEADING_SUFFIX" -v todo="$TODO_LINE" '
            !done && $0 ~ "^" h " +[0-9]+\\.[0-9]+\\.[0-9]+" { print h " " ver sfx; print todo; print ""; done = 1 }
            { print }
            END { if (!done) { print ""; print h " " ver sfx; print todo } }
        ' "$CHANGELOG" > "$TMP" && keep_eof "$CHANGELOG" && cat "$TMP" > "$CHANGELOG"; CHANGED=$((CHANGED + 1))
    fi
fi

# ---- 3) leftovers: tracked files still mentioning the old version ----------------------------------
echo
echo "Leftover '$CURRENT' in tracked files (outside $CHANGELOG):"
LEFT="$(git grep -nIF -e "$CURRENT" -- . ":!$CHANGELOG" 2>/dev/null || true)"
if $DRY_RUN; then
    # Files handled above are expected to still contain it in a dry run; show only the others.
    for f in "${MANAGED[@]}"; do LEFT="$(printf '%s\n' "$LEFT" | grep -vF "${f}:" || true)"; done
fi
if [[ -n "$LEFT" ]]; then
    printf '%s\n' "$LEFT" | sed 's/^/  ! /'
    echo "  ^ not handled by this script - review by hand; if it is the SDK version, add a rewrite line."
else
    echo "  none"
fi

echo
(( WARNINGS )) && echo "WARNING: $WARNINGS pin(s) could not be updated - see WARN lines above."
if $DRY_RUN; then
    echo "Dry run complete. Re-run without --dry-run to apply $CURRENT -> $TARGET."
else
    echo "Done: $CURRENT -> $TARGET in $CHANGED file(s)."
    $PLACEHOLDER && echo "A TODO placeholder was inserted into $CHANGELOG - replace it with the release notes."
    echo "Previous tag for release notes: $(git describe --tags --abbrev=0 2>/dev/null || echo '<none>')"
fi
exit 0
