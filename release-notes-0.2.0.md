Alpha. Tested on one phone, a Galaxy A33 5G on Android 16.

Needs Android 12 or newer on a 64-bit ARM phone, and an OpenRouter account or an OpenAI-compatible server for the model.

Install `smallwright-0.2.0.apk`, open it, tap **Install the build worker** and confirm Android's prompt. Coming from an earlier version: install this APK over it, then tap **Update the build worker**.

Changes:
- A new, simpler look: a plain list of your apps, a chat for each one, and build steps folded to one line.
- New app opens straight on the chat. The project takes the name of the finished app, and a New app with nothing in it stays out of the list.
- The builder can install the app through Android's prompt, then look at it, tap, type and scroll in light and dark, and put the app's saved data back afterwards.
- If the app asks for a permission while the builder tries it, the question is closed without an answer. Only you can grant one.
- New apps start from a themed design with light and dark colours.
- **Settings > Back up all projects** saves every project and its signing key in one encrypted file.
- A build or install that fails says why in a sentence, with a button for what to do next.
- You can add a message while the builder works.
- Pictures you attach also work with your own model server, if its model can read pictures.
- The app no longer shows code, file names or line numbers. You can still export the source.

Not tested on a phone yet:
- Making a backup and restoring it, also on a second phone. Do not rely on it as your only copy.
- Closing a permission question while the builder tries an app, and hiding empty New app rows.
- Scrolling in the installed app, and adding a message while the builder works.
- The full list is in [status](https://github.com/Mouhand-Kaddo/smallwright/blob/v0.2.0/docs/STATUS.md).

Signed with certificate SHA-256 `8f8190a9f0c573e8e89cd77b69d95f85cb5e68b85c02e456ff3b0faab9363ee4`, the same key as earlier releases. Checksums are in `SHA256SUMS`.
