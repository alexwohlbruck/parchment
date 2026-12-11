#!/bin/bash

# Function to get current version from package.json
get_current_version() {
    local file=$1
    local stored_version=$(grep '"version":' "$file" | sed 's/.*"version": "\(.*\)".*/\1/')

    # If no version found, default to 1.0.0
    if [ -z "$stored_version" ]; then
        echo "1.0.0"
    else
        echo "$stored_version"
    fi
}

# Function to validate version format (MAJOR.MINOR.PATCH or MAJOR.MINOR.PATCH-HOTFIX)
validate_version_format() {
    local v=$1
    if [[ "$v" =~ ^[0-9]+\.[0-9]+\.[0-9]+(-[0-9]+)?$ ]]; then
        return 0
    fi
    return 1
}

# Parse version into base (MAJOR.MINOR.PATCH) and hotfix number
# e.g. "0.1.1-3" -> base="0.1.1", hotfix="3"
# e.g. "0.1.1"   -> base="0.1.1", hotfix=""
parse_version() {
    local v=$1
    VERSION_BASE="${v%%-*}"
    if [[ "$v" == *-* ]]; then
        VERSION_HOTFIX="${v##*-}"
    else
        VERSION_HOTFIX=""
    fi
}

# Function to compare versions (supports hotfix suffix)
compare_versions() {
    local version1=$1
    local version2=$2

    parse_version "$version1"
    local v1_base="$VERSION_BASE"
    local v1_hotfix="${VERSION_HOTFIX:-0}"

    parse_version "$version2"
    local v2_base="$VERSION_BASE"
    local v2_hotfix="${VERSION_HOTFIX:-0}"

    # Split base versions into components
    IFS='.' read -r -a v1_parts <<< "$v1_base"
    IFS='.' read -r -a v2_parts <<< "$v2_base"

    # Compare major, minor, patch
    for i in 0 1 2; do
        if [ "${v1_parts[$i]}" -gt "${v2_parts[$i]}" ]; then
            echo "greater"
            return
        elif [ "${v1_parts[$i]}" -lt "${v2_parts[$i]}" ]; then
            echo "less"
            return
        fi
    done

    # Base versions equal — compare hotfix
    if [ "$v1_hotfix" -gt "$v2_hotfix" ]; then
        echo "greater"
    elif [ "$v1_hotfix" -lt "$v2_hotfix" ]; then
        echo "less"
    else
        echo "equal"
    fi
}

# Function to increment version
# major/minor/patch strip any hotfix suffix and bump normally
# hotfix appends or increments the -N suffix
increment_version() {
    local version=$1
    local increment_type=$2

    parse_version "$version"
    IFS='.' read -r -a version_parts <<< "$VERSION_BASE"
    local major=${version_parts[0]}
    local minor=${version_parts[1]}
    local patch=${version_parts[2]}

    case $increment_type in
        major)
            major=$((major + 1))
            minor=0
            patch=0
            echo "$major.$minor.$patch"
            ;;
        minor)
            minor=$((minor + 1))
            patch=0
            echo "$major.$minor.$patch"
            ;;
        patch)
            patch=$((patch + 1))
            echo "$major.$minor.$patch"
            ;;
        hotfix)
            local hotfix=${VERSION_HOTFIX:-0}
            hotfix=$((hotfix + 1))
            echo "$VERSION_BASE-$hotfix"
            ;;
        *)
            echo "Invalid increment type. Use: major, minor, patch, or hotfix"
            exit 1
            ;;
    esac
}

# In-place sed that works on both GNU and BSD.
#
# `sed -i ''` is the BSD form and the only one this script had, so on Linux
# GNU sed read the '' as the backup suffix and then took the EXPRESSION as a
# filename: every version file silently failed to update while the changelog
# was stamped and staged, leaving a half-cut release. The `-i.bak` + delete
# form is the one both accept.
sed_inplace() {
    local expr=$1 file=$2
    sed -i.bak "$expr" "$file" && rm -f "$file.bak"
}

# Function to update version in package.json
update_package_json() {
    local version=$1
    local file=$2
    sed_inplace "s/\"version\": \".*\"/\"version\": \"$version\"/" "$file"
}

# Function to update version in tauri.conf.json
update_tauri_conf() {
    local version=$1
    local file="web/src-tauri/tauri.conf.json"
    sed_inplace "s/\"version\": \".*\"/\"version\": \"$version\"/" "$file"
}

# Function to update version in Cargo.toml
update_cargo_toml() {
    local version=$1
    local file="web/src-tauri/Cargo.toml"
    sed_inplace '/^\[package\]/,/^\[/ s/^version = ".*"/version = "'$version'"/' "$file"
}

# Compute Android versionCode from version (must increase every Play Store upload)
# Supports hotfix suffix: 0.1.1-2 -> 0*10000 + 1*100 + 1 = 101, then +2 for hotfix
version_to_android_version_code() {
    local version=$1
    parse_version "$version"
    IFS='.' read -r -a parts <<< "$VERSION_BASE"
    local major=${parts[0]:-0}
    local minor=${parts[1]:-0}
    local patch=${parts[2]:-0}
    local hotfix=${VERSION_HOTFIX:-0}
    echo $(( major * 100000 + minor * 1000 + patch * 10 + hotfix ))
}

# Update Android versionCode in tauri.conf.json (Play Store requires it to always increase)
update_tauri_android_version_code() {
    local version=$1
    local file="web/src-tauri/tauri.conf.json"
    local computed
    computed=$(version_to_android_version_code "$version")
    local current=0
    if grep -q '"versionCode"' "$file" 2>/dev/null; then
        current=$(grep '"versionCode"' "$file" | sed 's/.*"versionCode": *\([0-9]*\).*/\1/')
    fi
    local code
    if [ "$computed" -gt "$(( current + 1 ))" ] 2>/dev/null; then
        code=$computed
    else
        code=$(( current + 1 ))
    fi
    sed_inplace 's/"versionCode": [0-9]*/"versionCode": '"$code"'/' "$file"
    echo "Android versionCode set to $code (from version $version)"
}

# The native apps share app.parchment with the Tauri apps on both stores, so their build numbers sit above every
# Tauri versionCode; otherwise the same release would upload two builds with one number.
NATIVE_BUILD_OFFSET=10000000

# Native build number: the Tauri formula plus the offset, always above the one already stamped.
native_build_number() {
    local version=$1 current=$2
    local computed=$(( NATIVE_BUILD_OFFSET + $(version_to_android_version_code "$version") ))
    if [ "$computed" -gt "$current" ]; then echo "$computed"; else echo $(( current + 1 )); fi
}

# Stamp ios/project.yml's MARKETING_VERSION (MAJOR.MINOR.PATCH; the App Store allows no hotfix suffix) and build number.
update_ios_project_version() {
    local version=$1
    local file="ios/project.yml"
    local current build
    current=$(sed -n 's/^ *CURRENT_PROJECT_VERSION: *"\{0,1\}\([0-9]*\)"\{0,1\}.*/\1/p' "$file" | head -1)
    build=$(native_build_number "$version" "${current:-0}")
    parse_version "$version"
    sed_inplace 's/^\( *MARKETING_VERSION:\).*/\1 "'"$VERSION_BASE"'"/' "$file"
    sed_inplace 's/^\( *CURRENT_PROJECT_VERSION:\).*/\1 "'"$build"'"/' "$file"
    echo "iOS version set to $VERSION_BASE ($build)"
}

# Stamp the native Android app's versionName and versionCode.
update_android_gradle_version() {
    local version=$1
    local file="android/app/build.gradle.kts"
    local current code
    current=$(sed -n 's/^ *versionCode = \([0-9]*\).*/\1/p' "$file" | head -1)
    code=$(native_build_number "$version" "${current:-0}")
    sed_inplace 's/^\( *versionCode = \)[0-9]*/\1'"$code"'/' "$file"
    sed_inplace 's/^\( *versionName = \)".*"/\1"'"$version"'"/' "$file"
    echo "Android version set to $version ($code)"
}

# Sourced (by a test) rather than run: stop after the definitions.
[[ "${BASH_SOURCE[0]}" != "$0" ]] && return 0

# Function to show usage
show_usage() {
    echo "Usage: $0 [increment_type] [options]"
    echo "       $0 --version X.Y.Z [options]"
    echo ""
    echo "Examples:"
    echo "  $0 patch              # Bump patch (e.g. 0.1.1 -> 0.1.2)"
    echo "  $0 minor              # Bump minor (e.g. 0.1.1 -> 0.2.0)"
    echo "  $0 major              # Bump major (e.g. 0.1.1 -> 1.0.0)"
    echo "  $0 hotfix             # Bump hotfix (e.g. 0.1.1 -> 0.1.1-1, 0.1.1-1 -> 0.1.1-2)"
    echo "  $0 --version 0.1.5    # Set exact version to 0.1.5"
    echo "  $0 --version 0.1.1-3  # Set exact version with hotfix suffix"
    echo ""
    echo "Options:"
    echo "  --version X.Y.Z      Set exact version (MAJOR.MINOR.PATCH)"
    echo "  --force              Allow version downgrade (skip warning)"
    exit 1
}

# Parse command line arguments
INCREMENT_TYPE=""
EXPLICIT_VERSION=""
FORCE=false

while [[ $# -gt 0 ]]; do
    case $1 in
        --version)
            EXPLICIT_VERSION="$2"
            shift 2
            ;;
        --force)
            FORCE=true
            shift
            ;;
        major|minor|patch|hotfix)
            if [ -n "$INCREMENT_TYPE" ]; then
                echo "Error: Only one of major, minor, patch, or --version may be specified."
                show_usage
            fi
            INCREMENT_TYPE="$1"
            shift
            ;;
        *)
            echo "Error: Unknown option or argument: $1"
            show_usage
            ;;
    esac
done

# Ensure we are on the dev branch
CURRENT_BRANCH=$(git rev-parse --abbrev-ref HEAD)
if [ "$CURRENT_BRANCH" != "dev" ]; then
    echo "Error: Releases must be created from the 'dev' branch."
    echo "You are currently on '$CURRENT_BRANCH'."
    echo "Switch to dev first:"
    echo "  git checkout dev"
    exit 1
fi

# Ensure we have the latest code from origin
echo "Pulling latest changes from origin/dev..."
git fetch origin dev
LOCAL_HEAD=$(git rev-parse HEAD)
REMOTE_HEAD=$(git rev-parse origin/dev)
if [ "$LOCAL_HEAD" != "$REMOTE_HEAD" ]; then
    echo "Error: Your local dev branch is not up to date with origin/dev."
    echo "Please pull the latest changes before releasing:"
    echo "  git pull origin dev"
    exit 1
fi

# Check for gh CLI (needed to create PR)
if ! command -v gh &> /dev/null; then
    echo "Error: GitHub CLI (gh) is required to create pull requests."
    echo "Install it: https://cli.github.com/"
    exit 1
fi

# Resolve new version
if [ -n "$EXPLICIT_VERSION" ]; then
    if ! validate_version_format "$EXPLICIT_VERSION"; then
        echo "Error: --version must be MAJOR.MINOR.PATCH (e.g. 0.1.5)"
        exit 1
    fi
    NEW_VERSION="$EXPLICIT_VERSION"
elif [ -n "$INCREMENT_TYPE" ]; then
    CURRENT_VERSION=$(get_current_version "web/package.json")
    NEW_VERSION=$(increment_version "$CURRENT_VERSION" "$INCREMENT_TYPE")
else
    echo "No version specified. Using default: patch"
    CURRENT_VERSION=$(get_current_version "web/package.json")
    NEW_VERSION=$(increment_version "$CURRENT_VERSION" "patch")
fi

CURRENT_VERSION=$(get_current_version "web/package.json")
echo "Current version: $CURRENT_VERSION"
echo "New version:     $NEW_VERSION"

# Compare versions (downgrade check)
VERSION_COMPARISON=$(compare_versions "$NEW_VERSION" "$CURRENT_VERSION")
if [ "$VERSION_COMPARISON" = "less" ] && [ "$FORCE" = false ]; then
    echo ""
    echo "WARNING: New version ($NEW_VERSION) is lower than current version ($CURRENT_VERSION)."
    echo "This might cause issues with versioning and updates."
    echo "Use --force to proceed anyway."
    exit 1
fi

# Confirm version before continuing
echo ""
read -r -p "Proceed with version $NEW_VERSION? [y/N] " reply
if [[ ! "$reply" =~ ^[yY]$ ]]; then
    echo "Aborted."
    exit 0
fi

# Review the accumulated release notes.
#
# CHANGELOG.md is cumulative: entries land under `## [Unreleased]` as features
# are completed, and cutting the release retitles that section. Offer an edit
# pass first — entries are written one at a time as work lands, so this is the
# first chance to read them together and reorder, merge, cut, or tighten.
#
# A hotfix (X.Y.Z-N) usually rebuilds an existing release rather than shipping
# anything new, so an empty [Unreleased] is expected there: skip the stamp and
# let the release reuse the notes of the version being patched.
parse_version "$NEW_VERSION"
STAMP_CHANGELOG=1
if ! ./scripts/changelog.sh unreleased | grep -q .; then
    if [ -n "$VERSION_HOTFIX" ]; then
        STAMP_CHANGELOG=""
        echo ""
        echo "Nothing under [Unreleased] — hotfix will reuse the notes from:"
        ./scripts/changelog.sh latest | sed 's/^/  /'
        read -r -p "Continue? [y/N] " reply
        if [[ ! "$reply" =~ ^[yY]$ ]]; then
            echo "Aborted."
            exit 0
        fi
    else
        echo "Error: nothing under [Unreleased] in CHANGELOG.md — nothing to release."
        echo "Add an entry for each user-facing change, then re-run."
        exit 1
    fi
fi

while [ -n "$STAMP_CHANGELOG" ]; do
    echo ""
    echo "--- Release notes ([Unreleased] in CHANGELOG.md) ---"
    ./scripts/changelog.sh unreleased
    echo "---"
    echo ""
    echo "Used as the PR description, GitHub Release body, and store release notes."
    echo "Keep it tight: one short sentence per bullet unless more context is necessary."
    echo "Google Play truncates to 500 characters — put the notable changes first."
    read -r -p "Continue with these notes? [y]es / [e]dit / [N]o " reply
    case "$reply" in
        [yY]) break ;;
        [eE]) "${EDITOR:-vi}" CHANGELOG.md ;;
        *) echo "Aborted."; exit 0 ;;
    esac
done

# Prompt for release title (used as PR title and GitHub Release name)
# For hotfix releases, default to the previous release title
PREVIOUS_TITLE=""
if [ -f RELEASE_TITLE ] && [ -s RELEASE_TITLE ]; then
    PREVIOUS_TITLE="$(tr -d '\n' < RELEASE_TITLE)"
fi

if [ "$INCREMENT_TYPE" = "hotfix" ] && [ -n "$PREVIOUS_TITLE" ]; then
    DEFAULT_RELEASE_TITLE="$PREVIOUS_TITLE"
else
    DEFAULT_RELEASE_TITLE="Release v$NEW_VERSION"
fi
echo ""
read -r -p "Release title (press Enter for '$DEFAULT_RELEASE_TITLE'): " RELEASE_TITLE_INPUT
RELEASE_TITLE="${RELEASE_TITLE_INPUT:-$DEFAULT_RELEASE_TITLE}"
echo "Release title set to: $RELEASE_TITLE"

# Write release title to file (used by release.yml for GitHub Release name)
echo "$RELEASE_TITLE" > RELEASE_TITLE

# Update all version numbers in repo (including Android versionCode for Play Store)
update_package_json "$NEW_VERSION" "web/package.json"
update_package_json "$NEW_VERSION" "server/package.json"
update_tauri_conf "$NEW_VERSION"
update_cargo_toml "$NEW_VERSION"
update_tauri_android_version_code "$NEW_VERSION"
update_ios_project_version "$NEW_VERSION"
update_android_gradle_version "$NEW_VERSION"

echo ""
echo "Version files updated."

# Retitle [Unreleased] as this version and open a fresh empty one for the next
# cycle. Both land in the release commit, so the tag CI builds from carries the
# notes while dev is immediately ready to accumulate again.
if [ -n "$STAMP_CHANGELOG" ]; then
    ./scripts/changelog.sh release "$NEW_VERSION"
    echo "CHANGELOG.md: [Unreleased] stamped as $NEW_VERSION."
else
    echo "CHANGELOG.md unchanged — hotfix reuses the previous release's notes."
fi

# Stage version files and commit
VERSION_FILES="web/package.json server/package.json web/src-tauri/tauri.conf.json web/src-tauri/Cargo.toml ios/project.yml android/app/build.gradle.kts CHANGELOG.md RELEASE_TITLE"
git add $VERSION_FILES 2>/dev/null || true

if ! git status --short $VERSION_FILES 2>/dev/null | grep -q .; then
    echo "No version file changes to commit."
    exit 1
fi

echo "Staged changes:"
git status --short $VERSION_FILES
echo ""
read -r -p "Commit, push to dev, and create PR to main? [y/N] " reply
if [[ ! "$reply" =~ ^[yY]$ ]]; then
    echo "Aborted. Changes are staged but not committed."
    echo "When ready, commit and run this script again."
    exit 0
fi

# Commit and push to dev
if ! git commit -m "Release $NEW_VERSION" $VERSION_FILES; then
    echo "Error: the release commit failed. Nothing was pushed; the version files are still staged."
    exit 1
fi
echo "Committed release changes."

git push origin dev
echo "Pushed to origin/dev."

# Create PR from dev -> main
echo ""
echo "Creating pull request..."
CHANGELOG_BODY=$(./scripts/changelog.sh latest)
PR_URL=$(gh pr create \
    --base main \
    --head dev \
    --title "$RELEASE_TITLE" \
    --body "$CHANGELOG_BODY" \
    2>&1)

if [ $? -eq 0 ]; then
    echo ""
    echo "Pull request created: $PR_URL"
    echo ""
    echo "Next steps:"
    echo "  1. Review and merge the PR on GitHub"
    echo "  2. Tag + release pipeline runs automatically after merge"
else
    echo ""
    echo "Failed to create PR: $PR_URL"
    echo ""
    echo "You can create it manually:"
    echo "  gh pr create --base main --head dev --title \"$RELEASE_TITLE\""
fi
