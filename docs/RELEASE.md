# AkashTV: how a change reaches the TV

This file is the standing process for every change after version 1.0.0. Follow it every time Akash asks for something new, without asking him anything along the way.

## Who does what

| Akash | Claude Code |
|---|---|
| Asks for a change in plain words | Builds, tests and packages the change |
| Double-clicks `publish.bat` when told it is ready | Writes and maintains `publish.bat` and the release scripts, never runs their git or GitHub steps |
| On the TV: AkashTV > "Update available" > Install | Keeps this file, `CHANGELOG.md` and the version number correct |

There is one GitHub repo, public, named `AkashTV`. It holds the code and the releases. Nothing in `secrets/`, `data/` or `release/` is ever committed.

## Claude Code: steps for every change request

1. Read `docs/SPEC.md`, `docs/DECISIONS.md` and this file. If the change alters how the app behaves, update the matching SPEC section and add a DECISIONS row.
2. Implement the change. Add or update tests. Run the full test suite. Re-take any affected screenshots in `review/screens/`.
3. Raise the version in `app/build.gradle.kts`:
   - `versionCode` goes up by exactly 1, every release, never reset.
   - `versionName`: a fix raises the last number (1.0.0 to 1.0.1), a new feature raises the middle number (1.0.1 to 1.1.0).
4. Add an entry at the top of `CHANGELOG.md`: the version, the date, and 1 to 5 short plain lines in Akash's voice saying what changed. No mention of AI.
5. Build the signed release with `tools/release/build_release.bat` (uses the conda env `akashtv`, the same keystore in `secrets/`, and `UPDATE_URL` from `secrets/akashtv.env`). It writes:
   - `release/AkashTV.apk` and `release/AkashTV-<versionName>.apk`
   - `release/VERSION.txt` with the versionName
   - `release/NOTES.md` with the top CHANGELOG entry
6. Upgrade test on the emulator: install the previous release APK, create a profile and some watch progress, then install the new APK over it. The app must open with the profile, history and settings still there. Then run the secret scan (`tools/secretscan/scan.py`) on every file git would commit.
7. Finish with one line to Akash: "AkashTV <versionName> is ready. Double-click publish.bat."

Never: change or recreate the keystore, lower `versionCode`, put credentials or the TMDB key in a tracked file, or run git or gh yourself.

## `publish.bat` (Akash's one button, in the project root)

Claude Code writes it and tests it with a `--dry-run` flag that prints every git and gh command instead of running it. When Akash double-clicks it, it does this, stopping with a clear plain message if any step fails:

1. **Tools.** If `git` or `gh` is missing, install them with `winget install --id Git.Git -e` and `winget install --id GitHub.cli -e`, then tell Akash to double-click again.
2. **Login.** If `gh auth status` fails, run `gh auth login --web --git-protocol https`. Akash only clicks Authorize in the browser, once.
3. **Update link.** Get the GitHub user name with `gh api user --jq .login`. If `UPDATE_URL` in `secrets/akashtv.env` is empty or points elsewhere, set it to `https://github.com/<user>/AkashTV/releases/latest/download/AkashTV.apk` and run `tools/release/build_release.bat` again so the APK carries the link.
4. **Checks.** `release/VERSION.txt` must match `versionName` in `app/build.gradle.kts`. The secret scan must pass. If release `v<versionName>` already exists on GitHub, stop and say "This version is already published. Ask Claude Code for the next version."
5. **Repo.** First time only: `git init -b main`, set the local git name to the user name and email to `<user>@users.noreply.github.com`, then `gh repo create AkashTV --public --source . --remote origin`.
6. **Push.** `git add -A`, `git commit -m "AkashTV v<versionName>"`, `git push -u origin main`.
7. **Release.** `gh release create v<versionName> release/AkashTV.apk --title "AkashTV v<versionName>" --notes-file release/NOTES.md`.
8. **Done.** Print: "Published AkashTV v<versionName>. On the TV: open AkashTV, then Update available, then Install." On the first publish also print the Downloader link from step 3 and the line "Make a short code for this link once at aftv.news and save it in docs/RELEASE.md under First install."

## In-app updates

- Once a day at app start, the app calls `https://api.github.com/repos/<user>/AkashTV/releases/latest` (user taken from `UPDATE_URL`) and compares the tag with its own `versionName`.
- If newer, it shows a small "Update available" note on Home and in Settings. The APK is downloaded only when Akash presses Install, then the system installer opens.
- The first time, Fire OS asks to allow installs from AkashTV. That is a one-time switch.
- Settings > About keeps the manual "Check for update" button.

## First install on the Fire Stick (once)

1. Open Downloader on the Fire Stick.
2. Type the short code (filled in after the first publish): `CODE: ______`
3. Install, open AkashTV, log in, create a profile.

## Keep safe

`secrets/akashtv-release.jks` and `secrets/keystore.properties` must be backed up outside the laptop (Google Drive or a USB stick). Every update must be signed with this key. If it is lost, the app has to be uninstalled and all profiles and history are lost.
