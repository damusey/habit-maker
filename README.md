# Habit Maker

Native Android pilot for daily habits and private accountability groups. The [first APK plan](docs/first-apk-plan.md) covers the broader product and rollout.

## Run the Android app

1. Create a Supabase Free project and run the [initial migration](supabase/migrations/202612060001_first_apk.sql), then the [habit history migration](supabase/migrations/202612080001_habit_history.sql) in the project's SQL Editor. Then run the [voice nudges migration](supabase/migrations/202612080002_voice_nudges.sql) to enable voice clips and scheduled expiry cleanup, followed by the [Sent migration](supabase/migrations/202612080003_voice_sent.sql) for sender playback and the [sent deletion migration](supabase/migrations/202612080004_voice_delete.sql) for sender-only deletion. An existing pilot project only needs migrations it has not applied.
2. Install the debug APK on Android 8.0 or later. On first launch, paste the HTTPS project URL and the `sb_publishable_` key from the Supabase Connect dialog. Use only the publishable key on the phone. Keep service-role keys and database passwords private.
3. For a two-account pilot, provision two confirmed email/password users in Authentication → Users, or set up email delivery for in-app sign-up. Supabase's default SMTP only sends to addresses on the project organization's team. [Supabase SMTP documentation](https://supabase.com/docs/guides/auth/auth-smtp)

## Build from source

Open the project in Android Studio with Android SDK 36 and JDK 17. The included Gradle wrapper uses Gradle 8.13. Run `./gradlew :app:assembleDebug` to produce `app/build/outputs/apk/debug/app-debug.apk`.

To preconfigure the APK for a project, optionally put these settings in the ignored `local.properties` file or pass them as build-time environment variables.

```properties
SUPABASE_URL=https://your-project.supabase.co
SUPABASE_PUBLISHABLE_KEY=sb_publishable_your_key
```

## Try the first three flows

1. **Today** — Sign in and add a private daily habit. Mark a done habit complete or log a quantity toward a goal. Today rolls over in the device's time zone.
2. **Groups** — Create a group and share its invite code. On another account, open **Groups → Join with code**. The group uses its creator's creation-time time zone. This slice uses a reusable code shared by the owner.
3. **Shared check-ins** — Create a habit on the second account and choose the group from **Who can see it?** Log progress and refresh the group on the first account. Check that the shared habit appears under the second account's name and the private habit stays private. Refresh is explicit, and sign-in is kept for the running app session.

This slice includes done and quantity check-ins with daily targets. Photo uploads, nudges, shared celebrations and camera tracking are specified in the APK plan.

## Voice nudges

From a live group, use the waveform next to another member to record and send a clip. Open **Voice inbox → Received** to play a received message or save an M4A file through Android's file picker. Sending opens **Sent**, where the sender can replay it or delete it for everyone. Deleting a nudge blocks access through the app. The recipient can keep an exported copy. Access ends 48 hours after sending. Supabase Cron removes expired records every minute, and the recipient can retain a copy they explicitly exported before expiry.
