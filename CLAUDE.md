# AkashTV: working rules

This is Akash's personal Fire TV app. Read `docs/SPEC.md`, `docs/RUN_PLAN.md` and `docs/TEST_PLAN.md` before doing anything.

Every change request after the first release follows `docs/RELEASE.md`, start to finish, and ends with a release that is ready for `publish.bat`.

## How to work
- Run the whole plan to the end on your own. Do not ask Akash questions and do not ask him to run commands. Decide, record the decision in `docs/DECISIONS.md`, and continue.
- Nothing is done until it is tested. Never report a feature as working without evidence from `docs/TEST_PLAN.md`.
- Use the conda env `akashtv` for all Python and Java. Never create a venv.
- Use parallel subagents where parts are independent (for example data layer and UI components), but keep one owner for the Gradle build files.
- Spend effort on what changes the experience. Do not over-engineer rare edge cases.

## Folder rules
- `app/` and any `core/` modules: the Android project.
- `tools/`: Python helpers, each in its own subfolder.
- `experiments/<name>/`: anything tried on the side, with its scripts and outputs together. If it does not work, delete the code and add a short note to `notes/failed.md` saying what was tried and why it failed. Keep what works.
- `data/`: raw dumps and caches. Gitignored.
- `release/`: APKs. Gitignored.
- `review/`: report, screenshots, clips for Akash to check.
- Keep the root clean. No stray scripts or logs.

## Secrets
- Credentials live only in `secrets/akashtv.env` (gitignored). Read them from there. Never print them, never put them in logs, test names, source files, screenshots of the login screen, or the report.
- Do not run any git or GitHub commands. Akash does version control and pushing himself, through `publish.bat`. You write and dry-run test `publish.bat`, but never run its real git or gh steps. Keep `.gitignore` correct so `secrets/`, `data/`, `release/`, `local.properties` and keystores stay out.

## Voice
- Code comments, commit messages, README text and the report are written as Akash's own work in plain, simple English. No assistant-style notes, no "How to run" sections aimed at a reader, no mention of AI.
- No contractions, no em dashes, no semicolons in prose.
