---
name: increment-integration-android-version
description: Bump the Virtusize Android SDK (integration_android) version in one go - VERSION_NAME, the version catalog, the README install snippets, and the changelog heading. Use when asked to increment, bump, or prepare a release version of the Android SDK. Target is patch+1 by default, or `--release X.Y.Z`. Finishes with `--commit`: an "Increment version: X.Y.Z" commit, the X.Y.Z tag, and a push of both, then prints the "Release Updates" announcement message and the GitHub release notes.
argument-hint: "[--release X.Y.Z] [--dry-run] | --commit [--no-push] [--dry-run] | --message | --github-notes"
allowed-tools: Bash(.claude/skills/increment-integration-android-version/scripts/bump-version.sh *), Bash(git describe *), Bash(git log *), Bash(git diff *), Bash(git tag *)
---

# Increment integration_android version

The SDK version is a literal in several files that must move together. This skill edits them,
never rewrites released changelog entries, and then commits, tags, and pushes the result.

## Run

From the `integration_android` repo root:

```bash
.claude/skills/increment-integration-android-version/scripts/bump-version.sh $ARGUMENTS
```

Always run `--dry-run` first, show the user the plan, then run for real.

### How the target version is chosen

The current version is `VERSION_NAME` in
`buildSrc/src/main/java/com/virtusize/android/constants/Constants.kt` (the single source of truth;
it is what gets published and what the SDK reports).

1. `--release X.Y.Z` given: use it as-is (leading `v` is stripped). Must be newer than the current
   version and not already a git tag.
2. No `--release`:
   - `CHANGELOG.md` starts with a pending `### Changes:` section, or its newest entry equals the
     current version: bump the patch number.
   - Newest changelog entry is newer than the code: that entry is the target.
   - Newest changelog entry is older than the code: the script stops; fix the changelog or pass
     `--release`.

### What the script touches

| File | What |
| --- | --- |
| `buildSrc/.../constants/Constants.kt` | `VERSION_NAME` |
| `gradle/libs.versions.toml` | `virtusize = "..."` (not `virtusizeAuth`, which versions separately) |
| `README.md`, `README-JP.md`, `README-COMPOSE.md` | `com.virtusize.android:virtusize:X.Y.Z` install snippets |
| `CHANGELOG.md` | pending `### Changes:` heading renamed to `### X.Y.Z:`; if there is none, a `### X.Y.Z:` section with a TODO line is inserted on top |

Replacements match the surrounding pattern, not the old number, so a pin that drifted behind is
fixed too. A `WARN pattern not found` line means a file changed shape: fix the `rewrite` line in the
script rather than editing by hand. The final "Leftover" list shows tracked files that still mention
the old version; decide whether each one is the SDK version and, if so, add a `rewrite` line.

### One release, one changelog section

Everything under the pending `Changes` heading is released together, under one version heading:
the script renames that heading to the target version and keeps every line beneath it.

- Never split the pending notes across several versions, and never create a version heading per
  change. Three pending lines become three lines under the one new version.
- Never move a pending line into an older, already released section, and never add, rename, or
  re-create released sections, even when the git history suggests a line shipped earlier.
- If the pending notes look wrong (a line that seems to belong to an earlier release, a fix that is
  not in the code), leave the changelog as the script wrote it and tell the user what you saw.
- New notes written before the next bump go under a single pending `Changes` heading at the top;
  add lines to it instead of starting another heading.

## After the script

1. Show `git diff --stat` to the user.
2. If a TODO placeholder was inserted, draft the notes from
   `git log <previous-tag>..HEAD --oneline` and replace the TODO line. Style: one `- Fix: ...` /
   `- Feature: ...` bullet per user-visible change, no sub-sections.
3. Commit, tag, and push. This is part of the skill; do it once the release notes are in place,
   unless the user asked for the bump only:

   ```bash
   .claude/skills/increment-integration-android-version/scripts/bump-version.sh --commit --dry-run   # show the plan
   .claude/skills/increment-integration-android-version/scripts/bump-version.sh --commit
   ```

   It commits `Increment version: X.Y.Z` containing only the version files and changelogs (other
   modified or staged files are left alone), creates the annotated tag `X.Y.Z` (no `v` prefix), and
   pushes the current branch plus the tag to its remote in one atomic push. Before running it:
   - Look at the dry-run file list and `git diff` of those files. A listed file is committed whole,
     so unrelated edits inside one (for example extra changelog lines) go along with it.
   - It refuses to run while a `TODO` is left under the version's changelog heading.
   - It pushes whatever branch is checked out. If that is not the release branch, check with the
     user first, or use `--commit --no-push` to stop after the local commit and tag.
   - If the push is rejected (protected branch, hook, remote ahead), the commit and tag stay local;
     fix the cause and re-run `--commit`, which skips the steps already done.

   Nothing is published by the push: Maven Central publishing starts when a GitHub release is
   created for the tag (`.github/workflows/publish.yml`, `on: release`). That is irreversible - a
   Maven Central version can never be replaced - so do not create the release unless asked.

4. Release message. `--commit` ends by printing the announcement for the new version, and
   `--message` prints it again at any time without changing anything:

   ```bash
   .claude/skills/increment-integration-android-version/scripts/bump-version.sh --message
   ```

   The script builds it from the version's changelog section, in this shape:

   ```
   Release Updates:

   New <repo> X.Y.Z released.

   Changes:

   <one line per changelog entry>


   Sample apps updated and distributed to Google Play Store and Apple Test Flight
   ```

   Give that message to the user as the last thing in the reply, in a code block, after editing it:
   - After each changelog line, add one or two plain sentences saying what changed for the
     integrator or shopper. Take them from `git log -p <previous-tag>..X.Y.Z`, not from guesses;
     leave a line as it is when the diff adds nothing worth saying.
   - Keep the "Sample apps ..." line only when the sample apps were built and distributed for
     this version. Otherwise drop it and tell the user it was dropped.
   - When the user released several SDKs in one session, join them into one message: a single
     "Release Updates:" header, then one "New ... released." block per SDK.

5. GitHub release notes. `--commit` also prints the body for the GitHub release of the tag, and
   `--github-notes` prints it again at any time without changing anything:

   ```bash
   .claude/skills/increment-integration-android-version/scripts/bump-version.sh --github-notes
   ```

   It follows GitHub's own release layout:

   ```markdown
   ## What's Changed

   <the version's changelog section, exactly as written>

   **Full Changelog**: https://github.com/<org>/<repo>/compare/<previous tag>...X.Y.Z
   ```

   Bullets, `Fix:` / `Feature:` prefixes, and any `###` platform sub-sections are kept. The compare
   link runs from the newest `X.Y.Z` tag below the current version to the current version; the
   line is left out when there is no earlier tag or the remote is not on GitHub. Give the notes to
   the user in their own code block, unedited, next to the release message from step 4. Do not
   create the GitHub release yourself unless asked.

## Gotchas

- `--release` does not have to be a patch bump; `2.13.0` or `3.0.0` work the same.
- The Flutter SDK pins this version in its `android/build.gradle`; after the release is live, bump
  it there with that repo's `increment-virtusize-flutter-sdk-version --android X.Y.Z`.
- A dirty working tree is fine: `--commit` only commits the version files and changelogs.
