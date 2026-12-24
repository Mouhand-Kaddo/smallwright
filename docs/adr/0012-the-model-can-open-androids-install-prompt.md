# 0012. The model can open Android's install prompt

Date: 2026-12-24. Status: accepted by the user; untested on a phone.

A run used to end at the build. The person tapped Install on this phone,
confirmed Android's prompt, and sent another message before the model could look
at the new version. The user chose to give the model an install tool, so it can
build, install, look and fix in one run.

## Decision

- `install_app` hands the verified app of the current revision to Android's
  installer and waits. Android always asks (`USER_ACTION_REQUIRED`); the model
  cannot confirm, and the tool takes no arguments.
- It opens only while the builder is on screen, and only once the person let
  the builder install apps. It never opens that setting itself.
- A cancelled or abandoned prompt is not opened again in the same run, so the
  model cannot nag.
- The tool reports an install only when the installed APK matches the signed
  app byte for byte, as `look_at_app` requires.
- There is no time limit while the prompt covers the builder. The builder back
  on screen for a minute without an answer counts as abandoned. Stop ends the
  wait; a prompt still open then is the person's to answer.
- The Install on this phone button stays, for later and for background runs.

## Consequences

- Statuses use an action of their own per install, so the button's receiver and
  a run never answer each other.
- To check on the A33: the prompt opening from a run, Play Protect's scan, a
  cancel, leaving the prompt with Home, and a look right after the install.
