# Handoff

Read this first. Keep it short and current: replace old content, do not pile it up.

Last green commit: 55f9f7dba2726b02311bd7a77d93a34d70d0a061

## Current branch
`chore-agent-rules`: adds the shared rules and checks. No pull request yet.

## Next step
Not recorded yet. Ask the owner.

## Known problems and what was not tested
- The rule guard and the release workflow do not run until they are on `main`.
- Only merging a `release-` branch publishes a release (`chore-release-on-version-change`).
- Emulator tests skip pull requests that do not touch the app (`chore-skip-emulators`).
