# KinTouch — stay in touch with your relatives

An Android app that reminds you, **one person a day**, to call your relatives —
making sure every person gets a call within the time window you set (e.g. every
2 or 3 months). If staying one-a-day would miss a deadline, it quietly bumps a
few random days to 2–3 people so nothing piles up at the end.

---

## What it does

- **Sections** — buckets like “Close family — every 2 months” or “Cousins —
  every 3 months”. Everyone in a section must be called once per cycle.
- **One reminder a day** at a time you choose. A notification shows who to call,
  with a **“Called ___” button** right on it. Tap it and it clears for the day.
- **Miss a day?** That person rolls to tomorrow automatically and the schedule
  tightens so the deadline is still met.
- **Random by design** — who you call is picked by urgency *with randomness*, and
  the busier 2–3 person days are scattered randomly across the window, never all
  crammed at the deadline.
- **Finish a cycle early?** That section rests until its cycle ends, then repeats.
- Phone numbers are **optional** per person. If you add one, the reminder gets a
  **Call** button that opens your dialer; if not, it just lets you mark “Done”.
- **Profile photos** — optional per person, any size. Tap a relative's avatar
  (or “Add photo” when creating them) to pick one. Big pictures are automatically
  shrunk so the app stays fast on every phone, and the photo shows up on the
  reminder notification too.
- **Contact suggestions** — when adding a relative, start typing their name and
  the app suggests matches from your phone's contacts (name, number, and their
  contact photo). Tap one to fill it all in. The first time, it asks permission
  to read contacts; if you skip that, you can still type everything manually.

---

## How to build & run it (first time, step by step)

You don't need to know how to code. You just need Android Studio (free).

1. **Install Android Studio**: https://developer.android.com/studio
   During setup, accept the default SDK download.
2. **Open this project**: Android Studio → *Open* → pick this `relative app`
   folder → *Open*. Wait for the bottom status bar to finish “Gradle sync”
   (first time it downloads things — give it a few minutes).
3. **Plug in your Android phone** with a USB cable.
   - On the phone: Settings → About phone → tap *Build number* 7 times to unlock
     *Developer options*, then turn on **USB debugging**.
   - Tap *Allow* on the “Allow USB debugging?” popup.
4. Back in Android Studio, your phone should appear in the device dropdown at the
   top. Press the green **▶ Run** button.
5. The app installs and opens on your phone.

### After it's running
- Go to the **Sections** tab → add a section (e.g. “Close family”, 2 months).
- Go to the **People** tab → add your relatives into a section (number optional).
- Go to **Settings** → set the daily reminder time, and tap **Allow exact alarms**
  and allow notifications when asked. (These let the reminder fire on time.)
- That's it. Each day at your chosen time you'll get a notification.

> **Tip — keep reminders reliable:** some phones (Xiaomi, Oppo, Samsung, etc.)
> aggressively kill background apps. In your phone's battery settings, set
> KinTouch to **”Don't optimise” / “No restrictions”** so the daily alarm always
> fires.

---

## Project layout (for the curious)

```
app/src/main/java/com/oxinur/kintouch/
  data/        Models.kt, Repository.kt        ← stored as JSON, no database setup
  logic/       Scheduler.kt                    ← the who-to-call-today brain
  notify/      Notifier, AlarmScheduler,       ← daily alarm + notification + buttons
               ReminderReceiver, ActionReceiver, BootReceiver
  MainActivity.kt                              ← the screens (Jetpack Compose)
```

The scheduling rules live entirely in `logic/Scheduler.kt` and are pure
functions, so they're easy to read and change.

---

## Getting a downloadable APK

You have two ways. Pick whichever suits you.

### Option A — One click in Android Studio (simplest, no internet account)
1. **Build → Build App Bundle(s) / APK(s) → Build APK(s)**.
2. When it finishes, click **locate** in the popup (or open
   `app/build/outputs/apk/debug/app-debug.apk`).
3. Send that file to your phone (USB, Google Drive, email, WhatsApp to yourself…),
   tap it on the phone, and allow “install from unknown sources” when asked.

### Option B — GitHub builds the APK for you, ready to download on your phone
This repo includes an automation that builds the APK in the cloud — no Android
Studio needed once it's set up.

1. Make a free account at https://github.com and create a **new empty
   repository** (e.g. `kintouch`). Keep it private if you like.
2. Push this project to it. From a terminal in this folder:
   ```bash
   git init
   git add .
   git commit -m "KinTouch app"
   git branch -M main
   git remote add origin https://github.com/<your-username>/kintouch.git
   git push -u origin main
   ```
3. GitHub will automatically build the app. Watch it under the repo's
   **Actions** tab. When it's done (green tick), open the **Releases** section of
   your repo — there's an `app-debug.apk` file attached.
4. **On your phone**, open your repo's Releases page in the browser, download
   `app-debug.apk`, tap it, and allow installation. Done.

Every time you push a change, a fresh APK is published automatically.

> Both produce a *debug* APK — perfect for personal use. (A “release” APK for the
> Play Store needs extra signing setup; you don't need that to use it yourself.)
