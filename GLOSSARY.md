# Glossary

The words this project uses, in the app, the code and issues.

## Projects

- **Project**: one app the person is making, with its source, chats, builds and signing key.
- **Chat**: one conversation in a project. All chats in a project share its source.
- **Revision**: one saved version of a project's source.
- **Snapshot**: the source of one revision, as given to a build.
- **Generated app**: the finished Android app of a project. Not a "preview".
- **App name**, **app icon**, **app picture**: what the person sees on the phone or inside the generated app. Icons and pictures are made by an image model, only when asked for or agreed to.
- **Project brief**: what the person has decided about the app. The builder writes it and reads it at the start of every run.
- **Project libraries**: the libraries an app uses, each at an exact version.
- **Backup**: one encrypted file with every project's source, brief, app version and signing key. Not a "recovery file".

## The two apps

- **Controller**: the main app. It holds projects, keys, chats and signing. People call it the **Builder**.
- **Worker**: the separate app that compiles a snapshot into an unsigned APK.
- **Harness**: the controller and worker together.
- **Compiler**: the part of the worker that turns source into an app.
- **Android platform files**: Google's own developer files for one Android version, downloaded from Google at setup. Not part of the compiler.
- **Signed artifact receipt**: the record that ties a signed APK to its project, revision, build and signer. It doesn't mean the app was installed or works.

## Runs

- **Run**: everything the builder does for one Send.
- **Builder step**: one line in the chat saying what the builder did.
- **Plan**: the builder's checklist in a run, shown as "3 of 7 done".
- **Chat answer**: a reply in words, with no change and no build.
- **Question round**: questions from the builder with answers to tap, the recommended one already picked. It ends the run.
- **Compiler-error repair**: a change made because a build failed, followed by another build.
- **Feedback update**: a change made because of how the app behaved.
- **Undo last change**: the files from before the latest change, saved as a new revision.
- **Run limit**: an optional cap on steps or spending.
- **Stop when stuck**: an optional setting that ends a run when the same build error returns after three fixes.
- **Run notification**: shows a run's state while the person is in another app.

## Models and skills

- **Model choice**: the model the person picked. The one picked at the tap on Send is used for the whole run.
- **Model server**: the one OpenAI-compatible server a person can add besides OpenRouter.
- **Thinking level**: how much the model reasons before it answers: off, low, medium or high.
- **Skill**: Markdown instructions for the builder, added from GitHub. Not a "plugin".
- **Attached picture**: a picture sent with one chat message.

## Screens

- **Apps list**: the first screen, with every project and where it stands.
- **Chat switcher**: the open project's chats, opened by tapping its name.
- **Primary action**: the one filled button for what comes next, such as Install on this phone.
