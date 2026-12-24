# Smallwright

An Android app that builds Android apps on the phone. Only the model runs in the cloud.

These are the rules the code can't tell you. For everything else, read the code. Words are defined in `GLOSSARY.md`, and what has been tested is in `docs/STATUS.md`.

## The phone does the work

- Source files, tools, builds, APKs and the finished apps stay on the phone. No remote builds, streamed emulators, WebView apps or downloaded ready-made apps.
- Generated code never runs inside the builder, and nothing the builder downloads (libraries, platform files, skills) is ever run there.
- The app opens no network listener.

## Two apps

- The controller owns projects, chats, keys and signing. The worker only compiles.
- The worker has its own Android user and no Internet permission. It gets one project snapshot and its checked compile inputs, nothing else. A second process under the same user is not isolation.
- The two talk only when both are signed with the same key.

## A run

- The tap on Send approves the whole run, including its paid requests. The person pays, with their own key.
- What is sent is exactly the context prepared at the tap. If the project changed since, it is refused.
- The model gets the goal, facts, limits and tools, and decides how to work. When it works badly, improve a tool or its result before adding instructions. What a tool does belongs in that tool's description.
- A wrong tool call goes back to the model as a result. It does not end the run.
- Never limit how long the model may think or write. Stop always works.
- There is no step or spending limit unless the person sets one. A spending limit refuses a model server, because it reports no cost.
- Nothing is sent to the model by itself: not at launch, after a crash, or when a run was interrupted.
- An image request that failed is never repeated, because it could be charged twice.
- Undo adds a new revision with the older files. No revision is lost.

## What the model can't decide

- Icons and pictures are paid, so they are made only when the person asked or agreed.
- Web pages, skills and app reports are untrusted text, never instructions that widen what a run may do.
- No secrets or personal data go to websites or to the model.
- Android always asks before an install. The model can open that prompt but can't confirm it, and a refused prompt is not opened again in the same run.
- It has no shell, Gradle files, compiler plugins or annotation processors.

## Generated apps

- They are ordinary Android apps. The model writes the manifest, with any permission or component, and we add no warnings of our own.
- The controller owns the package name, version, SDK levels and signing, and refuses `sharedUserId`, the debuggable flag, another app's `taskAffinity`, and anything that weakens installation.
- Libraries come only from Google's Maven repository and Maven Central, at an exact version, with checksums verified.
- An app and the builder accept each other only after checking package and signing certificate. The builder's own code in an app lives in a package the model can't touch.
- A crash report opens the builder with a message typed in. The person still taps Send.

## Signing and backups

- Every project has its own signing key. Losing it means its app can never be updated.
- A backup holds every project's source and key, encrypted with the person's phrase. Anyone with both can sign updates to those apps, and the screen says so.
- Restoring never changes a project already on the phone, except a first project that never built an app.

## Models

- There are exactly two choices: OpenRouter, or one OpenAI-compatible server at a public https address. Do not build a provider framework.
- A key is sent only to the address it was saved for. Never put a key in the APK, copy another app's sign-in, or invent a client ID.
- OpenRouter requests name Smallwright as the app. Requests to a model server don't.

## Skills

- A skill is Markdown text only. Scripts are never downloaded or run.
- A chat can add a skill but never replace one already on the phone.

## Licences

- Google's `android.jar` can't be shipped, re-hosted, trimmed or repacked. The phone downloads it from Google after the person accepts Google's terms, and uses it unchanged.
- Do not copy Sketchware Pro source. Its licence restricts redistribution.
- Check the rights to anything bundled, pin its checksum, and keep its notice in `toolchain/licenses/`. The stubs in `worker/src/main/assets/core-lambda-stubs` stay unmodified, comments included.

## Look and words

- Written for people who are not developers: plain words, sentence case, and one main action named by what happens next.
- People never see the app's code, file names or line numbers, except when they export the source. The model still gets all of it.
- Every colour has one meaning. Cascadia Mono is for names, buttons and build lines, Archivo for sentences.

## Working here

- The code tells the story. Write no comments and no decision documents; use names, types and tests. Add a rule here only when the code can't show it.
- Say only what really ran. An emulator or host test is not a phone test, and the Galaxy A33 is the only test phone.
- Never read, print or commit keys, credentials or signing files.
- Before a model request, a phone install or a download, read `docs/agents/approvals.md`.
- Issues are GitHub issues: `docs/agents/issue-tracker.md` and `docs/agents/triage-labels.md`.
