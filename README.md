# MY 2027 – Personal Growth Tracker (Android)

## Included
- Native Android app using Kotlin + Jetpack Compose
- Light/Dark theme toggle and Bangla/English toggle
- Prayer time calculation from device last-known location (Muslim World League, Hanafi)
- Five daily prayer check-ins and scheduled prayer notifications
- Daily gym check-in
- Daily savings entry and running total
- Daily to-do list
- Local persistence using SharedPreferences

## Open and run
1. Install Android Studio (Koala or newer).
2. Open this folder as an existing Gradle project.
3. Allow Gradle sync to download dependencies.
4. Run on an Android device or emulator (Android 8.0+).
5. Grant Location and Notifications permissions.

## Important limitations / next steps
- This is a functional starter implementation, not a signed APK.
- Prayer alarms are scheduled for the current day when the app refreshes prayer times. Open the app after reboot/day change to refresh the schedule. A production release should add a robust daily rescheduler and exact-alarm permission onboarding.
- Android 13+ requires notification permission. Android 12+ may require the user to allow exact alarms in system settings for precise timing.
- The app uses the device's last-known location; ensure location is enabled and open the app once outdoors/with location available.
- Prayer calculation method is Muslim World League and Asr is Hanafi. Confirm these settings match your local mosque.
- Data is stored locally and is not backed up or synced across devices. Uninstalling the app may erase it.
- The savings tracker records entries as local app data; it does not move money or connect to a bank/mobile financial service.
- Test prayer notifications on a physical device before relying on them.
