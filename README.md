# HopIn

Android goal planner with time- and location-based check-ins, optional photo evidence, and progress history.

## Run

Open this folder in Android Studio and run the `app` configuration on an Android 8.0+ phone or emulator. Install Android SDK 36 and use JDK 17 or newer.

```powershell
.\gradlew.bat :app:assembleDebug
.\gradlew.bat :app:testDebugUnitTest
```

The local workspace starts with sample goals and saves changes on the device. Add a goal, enter a place or use the current location, choose a time and repeat days, then check in during its allowed window. Camera capture is required only when enabled for that goal.

## Supabase login setup

The Android app calls Supabase Auth directly; no GitHub integration is needed. Add these values to the ignored `local.properties` file and rebuild:

```properties
supabase.url=https://YOUR-PROJECT.supabase.co
supabase.publishableKey=sb_publishable_YOUR-KEY
```

In the Supabase dashboard, enable Email authentication and **Confirm email**. Edit the **Confirm signup** email template to show `{{ .Token }}` so users receive a six-digit code. Configure custom SMTP when testing with email addresses outside your Supabase project team.

Run `supabase/setup_auth.sql` in the SQL Editor **after** creating the `public.profiles` table from the login proposal. This trigger reserves the username as the Auth user is created. Existing users need a profile row added manually. The app checks for a profile after verification and login.

Run `supabase/enable_username_edit.sql` in the Supabase SQL Editor to allow signed-in users to change their own username. The database enforces the username format and case-insensitive uniqueness; the profile tab reads this database value and shows an error if a requested username is taken. The app uses the same username for username login. Rebuild and reinstall the Android app after applying the SQL.

Run `supabase/enable_friends.sql` in the SQL Editor to enable friend requests and accepted-friend sharing. Friends can see each other's goal titles, categories and schedules, plus pet names. Exact locations, check-in evidence, photos and email addresses are not included. The Friends tab uses usernames to send requests; only the recipient can accept or decline. The app refreshes the shared summary during cloud sync.

Run `supabase/enable_pets.sql` in the SQL Editor after the goal backend's `hopin_sync` RPC exists. Re-run the whole file if an earlier pet migration is already installed; it adds the starter-choice and potion columns and replaces the pet function without deleting existing pets. Pet purchases and feeding use an authenticated, locked server transaction. The shop lets users select quantities for several pets and items and buy them in one transaction; feeding applies selected quantities to one pet in one transaction. Re-run the file after updating the app to enable these batch actions. Every new account chooses one free starter cat, dog, or rabbit; that choice cannot be repeated, even if all pets die. Each verified goal completion earns 1 coin. Each additional cat, dog, or rabbit costs 5 coins. A meal costs 1 coin and restores 25 hunger plus 4 XP; a feast costs 2 coins and restores 50 hunger plus 10 XP; an XP potion costs 1 coin and adds 10 XP without restoring hunger. Pets start at 100 hunger, lose 20 at each elapsed UTC day, and die permanently at 0. Level 1 needs 8 XP, then each level needs 4 more XP than the previous one; pets reach new stages at levels 5 and 10. Users can buy multiple pets, including multiple of the same species. When the last living pet dies, the player has no active pet until buying another. Apply the SQL before using the new Pet tab; the app cannot save pet actions until it is installed.

For account deletion, run `supabase/enable_account_deletion.sql` in the SQL Editor so deleting an Auth user cascades to `public.profiles`. Deploy `supabase/functions/delete-account/index.ts` as the **delete-account** Edge Function and leave its JWT verification **on**. The function verifies the caller's user token and uses a server-side secret key to delete only that user. No secret key belongs in the Android app. After the server confirms deletion, the app removes that account's local goals and referenced check-in photos, clears reminders, and signs out.

Email login uses Supabase Auth directly. Username login uses the `supabase/functions/username-login` Edge Function to resolve a username privately and then verify its password with Supabase Auth. Deploy it with the Supabase CLI (`supabase functions deploy username-login --no-verify-jwt`) or Dashboard. The function reads `SUPABASE_URL`, `SUPABASE_PUBLISHABLE_KEYS`, and `SUPABASE_SECRET_KEYS`, which Supabase injects automatically. No custom function secret is needed. In the Dashboard, turn off JWT verification in the function's Details tab after deployment; the login request has no user JWT yet. Never place a secret key in the Android app. The public function should have abuse protection before broad release (for example, a server-side rate limit and CAPTCHA). It returns only a session or a generic login failure.

Password recovery uses Supabase Auth's recovery email and an eight-digit code. In **Authentication → Email Templates → Reset Password**, include `{{ .Token }}` so the email contains the code the app asks for. This is separate from the Confirm signup template. The app verifies the recovery code before changing the password and handles Supabase's `same_password` rejection. The login screen also provides the same device-language, English, and Traditional Chinese choices as the signed-in workspace.

After sign-in, goals and check-ins still use local device storage, now in a separate file for each user ID. Existing pre-login data in `goals.json` is left untouched. Cloud synchronization is a later feature.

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
