# Smallwright

An Android app that builds Android apps on the phone. You describe an app in a
chat; a cloud model writes plain Java and XML; the phone compiles, signs and
installs it. Only the model runs in the cloud. Source files, the compiler,
builds and the finished apps stay on the phone.

Alpha, tested on real phones.

<p align="center">
  <img src="docs/media/demo.gif" width="300" alt="Asking the builder for a water tracker: it plans, compiles on the phone, and Android installs the app">
</p>

## Screens

<p>
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1-builder-chat.png" width="180" alt="A new chat in the builder">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2-plan.png" width="180" alt="The builder planning a water tracker">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3-build.png" width="180" alt="The builder compiling the app on the phone">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/4-install.png" width="180" alt="Android's prompt to install the built app">
</p>

<p>
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/5-water-tracker.png" width="180" alt="A water tracker the phone built">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/6-checklist.png" width="180" alt="A checklist the phone built">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/7-notes.png" width="180" alt="A notes app the phone built">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/8-builder-projects.png" width="180" alt="The builder's projects and chats">
</p>

## Requirements

- Android 12 or newer on a 64-bit ARM phone.
- An [OpenRouter](https://openrouter.ai) account, or an API key for any
  OpenAI-compatible service.

You pay the model service directly, per request. The app sets no spending limit
unless you add one in Settings. Your messages, the project's source files, any
pictures you attach and the pictures it takes of the app it built are sent to
that service and the model you pick.
Requests to OpenRouter also name Smallwright as the app, which counts in its
public app rankings; nothing about you is added.

Web search, app icons and pictures, attached pictures, cost totals and the
spending limit need OpenRouter.

## Install

1. Download the APK from the
   [latest release](https://github.com/Mouhand-Kaddo/smallwright/releases/latest)
   and install it.
2. Tap **Install the build worker** and confirm Android's prompt. After an
   update, tap **Update the build worker**.
3. Accept Google's Android SDK terms, so the phone can download Google's
   Android platform files.

For updates, add `https://github.com/Mouhand-Kaddo/smallwright` in
[Obtainium](https://github.com/ImranR98/Obtainium).

## How it works

- The **builder** holds your projects, chats and model key. The model decides
  when to ask, plan, edit and build, and works until it is done, also in the
  background.
- The **worker** is a separate app that compiles your project. It has no
  Internet permission and accepts only the builder signed with the same key.
- Each app gets its own signing key, and Android asks you before every install.
  Generated code never runs inside the builder.
- **Settings > Back up all projects** saves every project and its key in one
  encrypted file. Without a backup, losing the builder's data means your apps
  can no longer be updated.

## Build from source

On Linux x86_64 with `curl`, `unzip` and `python3`:

```bash
scripts/bootstrap.sh
source scripts/env.sh
./gradlew assembleDebug
```

`bootstrap.sh` downloads the build tools and checks each file it pins. You
accept Google's licenses along the way.

For signed release builds, create a key once and back up `signing/`. Without it,
installed apps cannot be updated:

```bash
scripts/create-signing.sh release
./gradlew assembleRelease
```

## More

[Status](docs/STATUS.md), [testing](docs/TESTING.md), [glossary](GLOSSARY.md),
[project rules](AGENTS.md) and
[third-party licenses](toolchain/licenses/INDEX.md).

## License

Apache-2.0, see [LICENSE](LICENSE). Third-party files keep their own licenses;
see [NOTICE](NOTICE).
