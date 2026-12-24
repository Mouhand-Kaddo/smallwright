# Status

Updated 2026-12-24. The latest release is 0.1.3 (2026-11-09), tested on a Galaxy A33, the only test phone.

## What works

Tested on the A33:

- Building ordinary Java and XML Android apps from a chat, on the phone, and installing them through Android's prompt.
- Runs that work in steps until the model is done, also in the background, and that recover after Android ends the app or the storage fills up.
- Making an app icon and pictures, and searching the web.
- Signing in to OpenRouter, or using any OpenAI-compatible server.
- Installing and updating the worker from the builder.
- Release APKs signed with the release key.

## Merged, not yet tested on a phone

- The new look with an apps list.
- New app opening straight on the chat, the project taking the finished app's name, and questions such as Delete drawn in the app's own look.
- Hiding the app's code, file names and line numbers from people, while the model still gets them.
- One encrypted backup of every project, and restoring it.
- A short reason and one button when a build or install fails.
- The model opening Android's install prompt during a run.
- New projects starting from a themed app with light and dark colours, and the model being told that looks matter.
- Adding a message while the builder works.
- The model tapping, typing and scrolling in the installed app, in light or dark, with the app's saved data put back afterwards.
- The compiler's full error messages, the model's own reasoning and more of the chat going back to the model, and old results cleared before a long run is summarized.

These pass the tests on a computer only. Check them on the A33 before the next release, and take new README pictures and a new GIF, which still show the old look.

## Known gaps

- `./gradlew format` and `qualityCheck` need a new Spotless starting commit in `build.gradle.kts`; the old one is not in this repository.
- Opening a backup on a second phone has not been tested.
- Others are in [release readiness](release-readiness.md).

## Commands

```bash
source scripts/env.sh
./gradlew :controller:testDebugUnitTest :worker:testDebugUnitTest :protocol:testDebugUnitTest :controller:lintDebug :worker:lintDebug
./gradlew assembleDebug
```

Phone and emulator tests are in [testing](TESTING.md). Records of past phone tests are in `docs/validation/`.
