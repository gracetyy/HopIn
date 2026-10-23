# HopIn

Android goal planner with time- and location-based check-ins, optional photo evidence, and progress history.

## Run

Open this folder in Android Studio and run the `app` configuration on an Android 8.0+ phone or emulator. Install Android SDK 36 and use JDK 17 or newer.

```powershell
.\gradlew.bat :app:assembleDebug
.\gradlew.bat :app:testDebugUnitTest
```

The local workspace starts with sample goals and saves changes on the device. Add a goal, enter a place or use the current location, choose a time and repeat days, then check in during its allowed window. Camera capture is required only when enabled for that goal.

The workspace menu on Home switches between English, Traditional Chinese and the device language.

## Structure

- `domain`: schedules, check-in rules and repository/service interfaces.
- `data`: persistent local repository and verification-service adapter.
- `platform`: device location and private camera destinations.
- `ui`: Compose navigation, screens, components and shared theme.
- `verification-worker`: Cloudflare Workers AI endpoint and isolated model adapter.

`HopInApplication` wires dependencies. Replace its `GoalRepository` implementation when connecting Supabase. Goal radius and window defaults live in `GoalDefaults.kt` and remain editable per goal. The pet screen is the integration point for the rewards/pet feature.

## Photo verification

The worker accepts a goal title and photo and returns a visual-consistency assessment. Configure its access key in Cloudflare and add these developer values to the ignored `local.properties` file:

```properties
verification.url=https://YOUR-WORKER.workers.dev/verify
verification.key=YOUR-DEMO-ACCESS-KEY
```

Rebuild the Android app after changing these values. Goals requiring AI remain retryable when verification is unavailable. The worker is configured separately from the Android build.
