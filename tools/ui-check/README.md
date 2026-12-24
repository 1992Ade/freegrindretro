# Interface check

Opens the screens of both apps with invented data (no account, nobody real) on an
Android emulator and an iPhone simulator, and keeps pictures and crash logs. It is
never part of a release, and it is not a workflow of this repository: it is started
by hand, on a temporary branch.

1. On a temporary branch named `ui-check`, copy this folder to `uicheck/` and
   `ui-check.yml` to `.github/workflows/`, then push. `[android]` or `[ios]` in the
   commit message runs only one of the two.
2. The pictures arrive in the branches `ui-check-android` and `ui-check-ios`.
3. Delete the three branches.

- `gen.py`: the invented answers of Grindr. `Core.kt` and `mock.m` take the place of the core.
- `android.sh`: the tour of the Android screens. The iPhone's list of screens is in `ui-check.yml`.
- `companion.sh`: the FCM companion on several versions of Android (`[fcm]` in the commit message).
