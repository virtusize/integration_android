#!/usr/bin/env bash
#
# Bump the Virtusize Android SDK (integration_android) version everywhere the tree pins it.
#
# Usage:
#   bump-version.sh                      # target = patch+1, or the newest "### X.Y.Z" in CHANGELOG.md
#                                        #          when the changelog is already ahead of the code
#   bump-version.sh --release 2.13.0     # target = 2.13.0 (explicit)
#   bump-version.sh --dry-run            # print what would change, touch nothing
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
HEADING_SUFFIX=":"     # recent entries are written "### 2.12.29:"
TODO_LINE="- TODO: describe the changes in this release."

RELEASE=""
DRY_RUN=false
while [[ $# -gt 0 ]]; do
    case "$1" in
        --release) RELEASE="${2:-}"; shift; [[ $# -gt 0 ]] && shift ;;
        --release=*) RELEASE="${1#--release=}"; shift ;;
        --dry-run) DRY_RUN=true; shift ;;
        -h|--help) sed -n '2,14p' "$0"; exit 0 ;;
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

# ---- current version ----------------------------------------------------------------------------
CURRENT="$(sed -nE "s/.*VERSION_NAME = \"(${V})\".*/\\1/p" "$CONSTANTS_KT" | head -1)"
if [[ ! "$CURRENT" =~ $SEMVER_RE ]]; then
    echo "ERROR: could not read VERSION_NAME from $CONSTANTS_KT" >&2; exit 1
fi

# ---- changelog state ----------------------------------------------------------------------------
FIRST_HEADING="$(grep -m1 -E "^${HEADING} " "$CHANGELOG" || true)"
PENDING=false
if [[ "$FIRST_HEADING" =~ ^${HEADING}\ +Changes:?[[:space:]]*$ ]]; then PENDING=true; fi
CHANGELOG_TOP="$(grep -m1 -oE "^${HEADING} +${V}" "$CHANGELOG" | sed -E "s/^${HEADING} +//" || true)"

# ---- target version -----------------------------------------------------------------------------
if [[ -n "$RELEASE" ]]; then
    if [[ ! "$RELEASE" =~ $SEMVER_RE ]]; then
        echo "ERROR: --release must be X.Y.Z (got '$RELEASE')" >&2; exit 2
    fi
    TARGET="$RELEASE"; SOURCE="--release"
elif $PENDING; then
    TARGET="$(bump_patch "$CURRENT")"; SOURCE="patch bump, pending '${HEADING} Changes' section"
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

# ---- 1) version pins ----------------------------------------------------------------------------
rewrite "$CONSTANTS_KT"            "VERSION_NAME"            'VERSION_NAME = "'               '"'
rewrite "gradle/libs.versions.toml" "virtusize catalog entry" '^virtusize = "'                 '"'
rewrite "README.md"                "install snippet"         'com\.virtusize\.android:virtusize:' ''
rewrite "README-JP.md"             "install snippet"         'com\.virtusize\.android:virtusize:' ''
rewrite "README-COMPOSE.md"        "install snippet"         'com\.virtusize\.android:virtusize:' ''

# ---- 2) changelog -------------------------------------------------------------------------------
PLACEHOLDER=false
TARGET_RE="${TARGET//./\\.}"
if grep -qE "^${HEADING} +${TARGET_RE}:?[[:space:]]*$" "$CHANGELOG"; then
    echo "  ok    ${HEADING} $TARGET already present   $CHANGELOG"
elif $PENDING; then
    echo "  set   '${FIRST_HEADING}' -> '${FIRST_HEADING/Changes/$TARGET}'   $CHANGELOG"
    if ! $DRY_RUN; then
        awk -v h="$HEADING" -v ver="$TARGET" '
            !done && index($0, h " ") == 1 { sub(/Changes/, ver); done = 1 }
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
