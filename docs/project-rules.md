# OdinDeck Agent Guardrails

This file is the single source of truth for engineering rules, protected paths, code quality gates, and UI invariants in the OdinDeck repository.

## 1. Protected Paths (DO NOT MODIFY without explicit user approval)

- `config/detekt/detekt.yml`
- `.editorconfig`
- `gradle/`
- `build.gradle.kts`
- `android/app/build.gradle.kts`
- `android/settings.gradle.kts`
- `android/plugin-api/`
- `plugins/viture-beast-plugin/`
- `android/app/src/main/java/dev/odindeck/launcher/ui/SettingsViewModel.kt`

## 2. Code Quality & Suppression Gate

- **Zero new suppressions:** Do not add `@Suppress`, `@SuppressLint`, `// ktlint-disable`, or `tools:ignore`.
- **Detekt:** Runs with `maxIssues: 0` and `warningsAsErrors: true`:
  - `MaxLineLength: 140`
  - `LongMethod: 90`
  - `CyclomaticComplexMethod: 18`
  - `LongParameterList: 12` (functions) / `14` (constructors)
  - `ReturnCount: 5`
  - `TooManyFunctions: 25` (files/classes) / `20` (interfaces/objects)
- **Verification before opening or updating a PR (Java 21 toolchain):**
  ```bash
  ./gradlew :app:testDebugUnitTest :app:detekt :app:lintDebug :app:ktlintCheck
  ```

## 3. Compose / UI Trap Checklist

- Place `widthIn` / `heightIn` constraints **before** `fillMax*` modifiers when bounding adaptive panels or dialogs.
- Use `rememberUpdatedState` for lambdas/callbacks captured inside `LaunchedEffect`, `DisposableEffect`, or `pointerInput` blocks.
- Preserve bottom floating dock **suppression** during video/streaming and **bottom `contentPadding` clearance** on scrollable screens.
- Keep `HorizontalPager` / tab-switching safe under rapid back-to-back D-pad/touch inputs.
- Centralize user-facing labels and accessibility `contentDescription` strings in `android/app/src/main/res/values/strings.xml`. Leave emulator core names, package IDs, protocol/port tokens, and brand/proper nouns unlocalized.

## 4. Hygiene

- Never commit `test_artifacts/`, `.cxx/`, `*-bundle.zip`, `.jks`, `.keystore`, or `key.properties`.
- Pull requests are merged by the user only after CI is green and Claude signs off.

## 5. Review

**Stage 3 PR Review Rule:** Push fixes directly to the PR branch for any bug, lint error, CI failure, or audit script issue. Stop and comment only if a fix contradicts the plan or requires modifying a protected path.
