# 0012. One encrypted backup of every project

Date: 2026-12-24. Status: accepted.

Each project signs its app with its own key, and Android only updates an app signed with the same key or a successor of it. Someone who lost the builder's data could therefore no longer update any app they made. The recovery file covered only the first project, and it refused the `AndroidManifest.xml` every project now has. The user asked for a backup of every project.

**Settings > backup** writes all projects into one encrypted `.swbackup` file and restores such a file. It replaces the recovery file; old `.plbr` files are not read.

## What is in it

For each project: its id and name, the saved source, the brief, the last app version and its signing key with the public signing history. Chats, build history, skills, AI keys and data inside the generated apps are not in it.

## Protection

- Whoever has the file and its phrase can sign updates to the person's apps. The screen says so.
- The key is PBKDF2-HMAC-SHA256 of the phrase (12 to 1024 characters), 600,000 rounds, with a random salt per file.
- Each project is its own AES-256-GCM record, bound to the header, its position and whether it is the last. A changed, reordered or shortened file is refused. One project is in memory at a time.
- The file is encrypted in private storage, opened again with the phrase as a check, copied to the place the person picks, and compared there.

## Signing keys move

A key made by Android Keystore cannot leave the phone. The first backup therefore gives a project that has built an app a new key that can, with a signing lineage from the old one, as the recovery file already did. A project that never built an app starts with the new kind of key. Later backups keep the same key.

- Apps installed before the move keep working with the builder: their crash reports, looks and Install are accepted under the earlier certificate.
- The movable private key is stored encrypted by a Keystore key. It is weaker than a key that never leaves the Keystore; without that, no backup can work.
- Android advises against key rotation on Android 12. Updates across the rotation passed on API 31 and 32 emulators ([record](../validation/signing-recovery.md)).

## Restoring

- A project already on the phone is never changed, except the first one as below.
- Restored projects keep their id, so they build the same package. The next version is above both the backed-up and the installed one.
- A project whose installed app could not be updated with the backed-up key is reported and not restored; the others are.
- A project joins the list only after its source, key and version are saved. An interrupted restore is cleaned up like an interrupted deletion, and can be repeated.
- The first project always exists, with the same package on every phone. It is replaced only while it has no signing key, so it never built an app; the screen warns when that overwrites work. Otherwise someone who reinstalls and builds there first could only delete their old app.
- A backup that survives losing the builder's data cannot depend on that phone's Keystore, so the same file also opens on another phone. That is not tested on a second phone.
