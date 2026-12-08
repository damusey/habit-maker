# Habit Maker first APK plan

**We have to be COOOL and CREATIVEEEE.**

Build an invite-only Android habit tracker where friends can see what their group has done today, help someone get started, and celebrate when they complete the same habit. The first APK combines manual and photo check-ins, a shared celebration, short voice nudges, and automatic tracking for a small set of home exercises.

## First build slice

Start with Today, private groups and basic daily check-ins. Today shows a large completion count, a group crest with today's active-member count, and one card per habit. Groups shows a switcher, create and join dialogs, and the active group's member activity. An owner shares a reusable invite code through Android's share sheet and friends paste it into the join dialog.

The new habit dialog sets a daily target and visibility. Start with private by default or share with one group. A done habit saves from its card. Quantities open a short entry dialog and add to today's total. Today uses the device's date and group activity uses the group's creation-time zone. Refresh fetches other members' recent check-ins from Supabase. Keep the broader screen map below as the target for subsequent slices.

## Screen map

| Screen | What it shows and what users can do |
| --- | --- |
| Welcome | Sign in, choose a display name and avatar, then create a group or join with an invite code. Open an invite before sign-in and return to it afterward. |
| Today | See due habits, progress toward each goal, and a one-tap check-in. Tap the group icon in the top bar to open the active group's Today view or switch groups. |
| Group Today | See a row of member avatars and their completed habit icons, with amounts such as 12 pages or 20 reps. Open a member's shared activity, cheer a check-in, send a private nudge, or replay a shared celebration. |
| Group settings | Set the group name, icon and time zone. Copy an invite, see members, leave the group, or manage membership as the group owner. |
| Create or edit habit | Set a name, icon, frequency, goal, measurement and visibility. Start from a shared group habit or create a personal one. |
| Habit detail | See today's progress, current and best streak, and a compact history grid. Open a past check-in or start a new one. |
| Check-in | Mark done, enter a quantity, attach a photo, or launch automatic tracking for a supported exercise. Preview what the group will see before saving. |
| Workout | Pick an exercise, get positioning guidance, start the session, watch live reps or time, then review the result and optional snapshots. |
| Inbox | See unread text and voice nudges, play or save an active voice clip, and jump to the relevant habit. |
| Settings | Manage reminder windows, voice nudges, reduced motion and account settings. |

Keep three bottom tabs for **Today**, **Groups** and **Inbox**. Habit details and workout sessions open from Today. The group icon is a small crest beside overlapping member avatars. A badge can show **3 active today**, with an accessible label that spells out the group name and count. Tap it to reveal what people actually did, with a compact text summary beside each person's icons. A group with no activity shows an invitation to make the first check-in.

## Groups and habit check-ins

1. **Create or join a group.** A creator gives it a name and icon, then shares a link or code. Joining opens a preview with the group name before confirmation. Provide a code entry fallback, expiry and revocation for invites, and clear handling for an invalid invite or an existing membership. Use the group time zone to define Today and shared celebrations.
2. **Start a habit.** For the pilot, support daily, selected weekdays, or a weekly frequency goal. Support done, count and duration. A member can keep a habit private or share it with chosen groups. Group habit templates such as **Read a novel** let friends join one shared activity while choosing their own target. Personal check-ins can appear in the group feed without being linked to a shared template.
3. **Check in.** A done habit can save in one tap using its existing visibility. Count or duration opens a quick entry sheet. A reading check-in might log 12 pages and optionally attach a photo from the camera or gallery. Attachments need explicit selection before sharing.
4. **See progress.** Add multiple check-ins toward the day's target. Daily and selected-day streaks advance on completed scheduled days. A weekly frequency goal advances on weeks that meet the target. Show partial progress and offer a quick undo. If a saved check-in is edited or removed, recalculate the totals and any affected celebrations.
5. **Handle offline use.** Save text and workout totals locally as pending and sync on reconnect, using the same check-in ID on retries. Photos can retry independently. Shared celebrations appear after the server confirms the qualifying check-ins.

## Shared celebrations

When two different members reach their own target for the same shared habit on the same group-local date, their avatars meet for a quick dap. A third or fourth person can join the same celebration with another hand entering the frame. For larger groups, pull back to a group huddle with the participant count. A member who checks in hours later can still join that day's celebration.

Make the moment fit the habit. Readers could slide in with books for a cover-to-cover tap, while a workout habit gets a quick fist bump. For the first APK, ship one polished dap animation and a static group card for reduced motion. Build it in Compose with reusable avatar positions and timed transitions, so extra participants can join without requiring a separate animation asset for each group size.

- Match by the shared habit ID within the group. For example, a member who reads 10 pages and one who reads 25 can celebrate together if both meet their own goal.
- Count each person once per group, shared habit and date. Maintain one celebration record so simultaneous check-ins, retries and additional members update the same card.
- Play the animation when someone joins the celebration or opens a new celebration for the first time. Keep the card replayable. If someone removes their qualifying check-in, update the card and its participants.
- In the group feed, show the win in plain language, such as **Priya and Akhil both read today**. As a later variation, a weekly recap can collect the group's shared wins into a short highlight reel.

## Nudges and voice encouragement

From a shared habit or member row, choose **Nudge**. Pick a suggested message, write a short note, or record one private voice clip of up to 15 seconds. Give senders a preview and a re-record option. Recipients can open the relevant habit from the inbox. Allow members to opt out of voice nudges, mute a sender, or set a preferred reminder window. Start with one nudge per sender, recipient and habit per day. Enable in-app delivery for the pilot and consider closed-app push after testing whether friends need it.

**Voice messages expire 48 hours after successful sending.** Show the expiry time before sending and beside the clip. Use server time for the deadline, enforce it on playback requests, and remove expired clips from both private cloud storage and the in-app inbox. Run a recurring server cleanup to physically delete expired objects, retrying failures. Playback should use memory or an app-private temporary file, clear it after playback, and remove any leftovers on next launch. Clear abandoned recordings and failed uploads too. Verify that an expired clip cannot play even if a cleanup job is delayed.

Add **Save to device** to active clips. The recipient chooses a location using Android's system file picker, and the exported copy remains there after the app version expires. Tell the sender before sending that the recipient can save a copy. Microphone access is requested only when recording, with text nudges available if permission is declined.

## Automatic workout tracking

1. The user opens an exercise habit and taps **Track with camera**. A short framing guide explains where to place the phone. Use a live outline or a simple **Step back** prompt until the necessary joints are visible.
2. After a countdown, CameraX supplies frames to ML Kit Pose Detection. Exercise-specific rules use landmarks across multiple frames to count a completed movement or time a hold. Pause the count or timer when tracking confidence drops and show how to get back into view.
3. When the user opts into workout snapshots, automatically sample a few frames at random moments with clear tracking. Keep them local during the session. At the end, prefill the result and show captured frames so the user can pick which to share. Allow correction and retain whether a check-in came from the camera, was adjusted, or was entered manually.
4. Save the result through the regular check-in flow. Keep manual entry available for supported exercises, permission denial and devices where camera tracking is unreliable.

| Exercise | First tracking rule | Pilot scope |
| --- | --- | --- |
| Pushups | Count one complete top, bottom and top cycle from the side | First APK |
| Plank | Accumulate hold time while shoulders and hips stay in the supported position | First APK |
| Biceps curls | Count lift-and-lower cycles per visible arm | First APK |
| Dips | Count lowering and pressing once the side view reliably captures shoulders and elbows | Next exercise set |
| Pike pushups | Count lowering and pressing while the hips remain elevated | Next exercise set |

Processing stays on-device. Upload only the submitted result and selected snapshots. In the pilot, compare counts with manually tallied sets on several phones. Include partial reps, lost framing, pauses, dim rooms and multiple people entering the frame. [ML Kit pose classification and repetition counting](https://developers.google.com/ml-kit/vision/pose-detection/classifying-poses)

## Visual direction

Use the supplied image as a reference for dark surfaces, lime accents, oversized progress numbers and a compact history grid. Give Habit Maker its own layout through the group crest, member activity strip and shared celebration cards. On Today, lead with what the user can do now. On Habit detail, give the main number room to breathe and use the grid to show completed, partial, missed and upcoming days. Pair color with labels, outlines or symbols. Treat the screenshot's 30-day format and streak freezes as visual reference details. The first APK supports recurring habits, with streak freezes left for a later decision.

## Stack and storage

- **Android** uses Kotlin, Jetpack Compose and Room for pending check-ins. Use CameraX and ML Kit for workout tracking. Use Android's media tools and file picker for recording, playback and explicit export.
- **Supabase Free** provides Auth, Postgres and private file storage. Use group membership rules for check-ins and photos, and sender or recipient rules for voice clips. Store the social state as groups, memberships, invites, shared habits, personal habits, check-ins, attachments, nudges and celebrations. The free tier includes 500 MB of database space and 1 GB of file storage, and inactive projects can pause. Compress photos and cap clip length to fit the pilot budget. [Supabase pricing](https://supabase.com/pricing) · [Private bucket access](https://supabase.com/docs/guides/storage/buckets/fundamentals)
- **Google Sheets** could serve as a test-data scratchpad or an export for aggregate pilot feedback. The Sheets API has no additional usage charge, but authorization applies to the spreadsheet file. Private groups and recipient-only clips would still require a backend to enforce app-specific permissions, plus separate media storage and expiry. Use Supabase as the live datastore to cover those needs within one free-tier integration. [Sheets API usage limits](https://developers.google.com/workspace/sheets/api/limits) · [Sheets API authorization scopes](https://developers.google.com/workspace/sheets/api/scopes)
- **APK distribution** starts with a signed build shared directly. Keep the signing key and package ID stable and increase the version code for every release. Test an APK upgrade on an existing install before sending updates to the group. [Android app signing](https://developer.android.com/studio/publish/app-signing)

## Build order and pilot checks

1. **Group and check-in loop.** Create a group on one phone, join from another, publish a reading photo, verify the group icon reflects today's activity, and confirm a private habit stays private. Test a pending check-in reconnect and retry.
2. **Group celebration.** Have two members meet different targets for the same shared reading habit. Add a third member and check that the original celebration expands. Test separate habits, duplicate retries, time-zone boundaries and reduced motion.
3. **Voice nudges.** Record on one phone, play and export on another, then exercise expiry with a short test window. Check that the app copy becomes inaccessible and the saved file still opens. Test muted senders and a recipient outside the group.
4. **Workout sessions.** Prototype camera tracking early on two physical devices while the group features are in progress. Run pushups, plank and curls through the same review and save screen. Check that snapshots are optional and an interrupted session never silently posts a check-in.
5. **Release to friends.** Send a signed APK to a small invite-only group after testing clean install, upgrade, camera and microphone permissions, and access to each person's group and media.

For later releases, explore a shared seven-day habit trial, a group goal that combines different habits, richer habit-specific celebrations, more exercises and opt-in push nudges.
