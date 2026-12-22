# PSC Study Command Center

Offline Android study app for Nepal PSC Computer Engineer Level 7 preparation.

## Build
GitHub Actions builds every push. Open the run under **Actions** and download the `PscCommand-apk` artifact.
Locally: JDK 17 and Gradle 8.9, then `gradle testDebugUnitTest assembleDebug`.

## Status
All phases of the brief are implemented. Testing on a real Redmi 13C has not been done.

## Test on the phone before relying on it
1. Settings, Alarms: allow every permission, then run the test alarm with the screen locked.
2. Repeat with the app swiped away from recents.
3. Reboot, do not open the app, and wait for the next alarm.
4. Start a session, pause, resume, end it, and check the time in Progress.
5. Make a backup, then restore it.
