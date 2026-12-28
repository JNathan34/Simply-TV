# Test a Menu hold over a second app

This small Android activity requests no permissions. It shows whether it received a Menu tap and which item is selected. It lets you check the helper without signing in to a streaming account or using its playback controls.

Use a test Fire TV you own. [Install Simply TV with the Home helper](../../docs/INSTALL.md#with-the-home-shortcut), finish first-run setup and leave it on the home screen for a few seconds. Use the [Android build tools](../../docs/BUILD.md) and an Android Studio debug keystore. Both test versions use the package `tv.simply.remotetest`. Stop if that package is already in use by another app.

From the repository root in PowerShell, replace `TEST_SERIAL` with the device shown by `adb devices`.

```powershell
./checks/remote/BuildFixture.ps1
adb -s TEST_SERIAL install build/remote-check/test1.apk
adb -s TEST_SERIAL shell am start -n tv.simply.remotetest/.RemoteFixture
```

1. Press Right once. The selection should read **2 / 3**. Tap Menu, then tap it again. The fixture should show **Menu open**, then **Menu closed**.
2. Hold Menu for about a second. Look for the quick panel over the dimmed activity. If the TV has just refreshed its app list, look for **Remote check** under Notifications.
3. Press Back. Check that **2 / 3** is still selected. Press Right and check for **3 / 3**.
4. Press Home. Wait for Simply TV to load. Install the second version with `adb -s TEST_SERIAL install -r build/remote-check/test2.apk`. Reopen the quick panel. The new app notice should say **App updated**. Select it to inspect the version.
5. On a test profile with no important alerts, select **Clear all**. Check the header stays in place and the button greys out. Hold Select on a shortcut, press Select and choose Move. Cross a row, cancel with Back and check the old order returns. Notifications stay below the six buttons.
6. Remove the disposable app with `adb -s TEST_SERIAL uninstall tv.simply.remotetest`. Turn off debugging after testing.

An injected `input keyevent --longpress` can produce an immediate repeat instead of a timed press. Use a real button or a correctly timed [Android HID test](https://android.googlesource.com/platform/frameworks/base/+/master/cmds/hid/README.md). Apps can respond to a Menu hold themselves because the helper passes keys through.
