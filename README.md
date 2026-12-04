# HopIn

Android goal planner with time- and location-based check-ins, optional photo evidence, and progress history.

## Install

Install the COMP3330 submission build from this release. The phone needs Android 8.0 or newer.

[Final App Submission](https://github.com/gracetyy/HopIn/releases/tag/release)

Direct APK: [app-release.apk](https://github.com/gracetyy/HopIn/releases/download/release/app-release.apk)

The same file is included in this repository as `app-release.apk`. If HopIn is already on the phone from Android Studio, uninstall that copy first. This release uses a different signing key.

## Building from Source

### Run

Open this folder in Android Studio and run the `app` configuration on an Android 8.0+ phone or emulator. Install Android SDK 36 and use JDK 17 or newer.

```powershell
.\gradlew.bat :app:assembleDebug
.\gradlew.bat :app:testDebugUnitTest
```

The local workspace starts with sample goals. A signed-in user stores goals and check-ins in Supabase. Add a goal, enter a place or use the current location, choose a time and repeat days, then check in during its allowed window. Camera capture is required only when enabled for that goal.

A check-in fix is accepted when its accuracy is from 0 m through 200 m and the distance is less than or equal to the goal radius plus that accuracy. Accuracy above 200 m is rejected. The check-in card has a round locate button. It requests the current location again and leaves the user on the check-in screen.

Home shows the day streak beside the fire icon. The streak increases only when every goal scheduled for that local day is complete. A day with no scheduled goals leaves the streak unchanged. Each local week, starting on Monday, grants one waiver coupon. The app uses one coupon when a scheduled day would otherwise reset the streak.

A goal can carry a short pledge. The check-in photo share switch defaults to off. Friends can see that choice. The photo stays in the owner's check-in storage. Friends and group members can read it when the switch is on.

### Supabase login setup

The Android app calls Supabase Auth directly; no GitHub integration is needed. Add these values to the ignored `local.properties` file and rebuild:

```properties
supabase.url=https://YOUR-PROJECT.supabase.co
supabase.publishableKey=sb_publishable_YOUR-KEY
```

In the Supabase dashboard, enable Email authentication and **Confirm email**. Edit the **Confirm signup** email template to show `{{ .Token }}` so users receive a six-digit code. Configure custom SMTP when testing with email addresses outside your Supabase project team.

Create `public.profiles` before the SQL below. `supabase/setup_auth.sql` expects that table. Run each file once, in this order. Skip a file that is already applied. Run file 17 when file 16 is already applied. File 17 replaces the group goal function. Run file 18 when file 16 is already applied. File 18 lets the owner and group members download a shared check-in photo. Re-run `supabase/enable_pets.sql` when the pet function changes.

1. `supabase/setup_auth.sql`
2. `supabase/enable_username_edit.sql`
3. `supabase/migrations/20261027154500_cloud_accounts.sql`
4. `supabase/migrations/20261027155200_account_history_verification.sql`
5. `supabase/migrations/20261027160200_payload_validation.sql`
6. `supabase/migrations/20261027161800_capture_history.sql`
7. `supabase/migrations/20261028064000_goal_schedules.sql`
8. `supabase/migrations/20261028124700_avatar_storage.sql`
9. `supabase/migrations/20261029044000_inline_goal_category.sql`
10. `supabase/enable_friends.sql`
11. `supabase/migrations/20261110160000_daily_streak.sql`
12. `supabase/migrations/20261110161000_friend_groups.sql`
13. `supabase/migrations/20261111010000_checkin_accuracy.sql`
14. `supabase/enable_pets.sql`
15. `supabase/enable_account_deletion.sql`
16. `supabase/migrations/20261111123000_friend_social.sql`
17. `supabase/migrations/20261112013000_group_goal_assignment.sql`
18. `supabase/migrations/20261124224000_shared_photo_read.sql`

`setup_auth.sql` reserves the username as the Auth user is created. Existing users need a profile row added manually. The app checks for a profile after verification and login. The username edit file lets a signed-in user change that username. The database enforces the format and case-insensitive uniqueness. Rebuild and reinstall the Android app after applying the SQL. The first cloud migration creates `hopin_sync` and `hopin_complete`. Later files in that list extend those functions.

Friends can see a display name, pet names, and each goal's title, category, schedule, status, progress, and pledge. A private group holds at most 8 members. A public group holds at most 150. Any member can set one shared goal: finish the week's tasks, complete check-ins, or reach a streak. Press another member in Friends today to open that profile. A user can create a group, join with a code or from the public list, cancel an outgoing request, and remove a friend. Exact places and email addresses stay private. The Friends tab uses usernames to send requests. Only the recipient can accept or decline. The app refreshes the shared summary during cloud sync.

`enable_pets.sql` adds the starter-choice and potion columns and replaces the pet function without deleting existing pets. Pet purchases and feeding use an authenticated, locked server transaction. The shop lets users select quantities for several pets and items and buy them in one transaction; feeding applies selected quantities to one pet in one transaction. Re-run the file after updating the app to enable these batch actions. Every new account chooses one free starter cat, dog, or rabbit; that choice cannot be repeated, even if all pets die. Each verified goal completion earns 1 coin. Each additional cat, dog, or rabbit costs 5 coins. A meal costs 1 coin and restores 25 hunger plus 4 XP; a feast costs 2 coins and restores 50 hunger plus 10 XP; an XP potion costs 1 coin and adds 10 XP without restoring hunger. Pets start at 100 hunger, lose 20 at each elapsed UTC day, and die permanently at 0. Level 1 needs 8 XP, then each level needs 4 more XP than the previous one; pets reach new stages at levels 5 and 10. Users can buy multiple pets, including multiple of the same species. When the last living pet dies, the player has no active pet until buying another. Apply the SQL before using the new Pet tab; the app cannot save pet actions until it is installed.

`enable_account_deletion.sql` makes deleting an Auth user cascade to `public.profiles`. Deploy `supabase/functions/delete-account/index.ts` as the **delete-account** Edge Function and leave its JWT verification **on**. The function verifies the caller's user token and uses a server-side secret key to delete only that user. No secret key belongs in the Android app. After the server confirms deletion, the app removes that account's local goals and referenced check-in photos, clears reminders, and signs out.

Email login uses Supabase Auth directly. Username login uses the `supabase/functions/username-login` Edge Function to resolve a username privately and then verify its password with Supabase Auth. Deploy it with the Supabase CLI (`supabase functions deploy username-login --no-verify-jwt`) or Dashboard. The function reads `SUPABASE_URL`, `SUPABASE_PUBLISHABLE_KEYS`, and `SUPABASE_SECRET_KEYS`, which Supabase injects automatically. No custom function secret is needed. In the Dashboard, turn off JWT verification in the function's Details tab after deployment; the login request has no user JWT yet. Never place a secret key in the Android app. The public function should have abuse protection before broad release (for example, a server-side rate limit and CAPTCHA). It returns only a session or a generic login failure.

Password recovery uses Supabase Auth's recovery email and an eight-digit code. In **Authentication → Email Templates → Reset Password**, include `{{ .Token }}` so the email contains the code the app asks for. This is separate from the Confirm signup template. The app verifies the recovery code before changing the password and handles Supabase's `same_password` rejection. The login screen also provides the same device-language, English, and Traditional Chinese choices as the signed-in workspace.

After sign-in, HopInApplication stores that user's goals and check-ins in Supabase through CloudGoalRepository. Pre-login data in `goals.json` stays on the device until the user imports it.

The workspace menu on Home switches between English, Traditional Chinese and the device language.

### Structure

- `domain`: schedules, check-in rules, the daily streak, and repository interfaces.
- `data`: cloud goal storage, the legacy import, friends, and the verification-service adapter.
- `platform`: device location and private camera destinations.
- `ui`: Compose navigation, screens, components and shared theme.
- `verification-worker`: Cloudflare Workers AI endpoint and isolated model adapter.

`HopInApplication` wires `CloudGoalRepository` for a signed-in user. Goal radius and window defaults live in `GoalDefaults.kt` and remain editable per goal. The pet screen is the integration point for the rewards/pet feature.

### Photo verification

The worker accepts a goal title and photo and returns a visual-consistency assessment. A local goal store calls this worker from the app. A signed-in AI check-in calls the **complete-checkin** Edge Function instead. Deploy `supabase/functions/complete-checkin/index.ts` with JWT verification **on**. Set `VERIFICATION_URL` and `VERIFICATION_KEY` on that function. It sends the stored photo to the worker, saves the verdict, then calls `hopin_complete`.

Configure the worker access key in Cloudflare. For the local goal store, add these developer values to the ignored `local.properties` file:

```properties
verification.url=https://YOUR-WORKER.workers.dev/verify
verification.key=YOUR-DEMO-ACCESS-KEY
```

Rebuild the Android app after changing these values. Goals requiring AI remain retryable when verification is unavailable. The worker is configured separately from the Android build.
