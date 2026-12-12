# WAGMI TV Timer (Android TV / Google TV)

Shows BYOB session time on each station's TV, on top of the PS5 picture:

- **Session start:** banner for 12 s with booked time and end time
  ("Session started, Rahul · PS5-1 — 1 hr booked · ends at 7:45 PM").
- **Extended:** banner "Time added · now ends at 8:15 PM".
- **5 minutes left:** one-time banner for 10 s ("5 minutes left · ends at 8:15 PM").
- **Last 2 minutes:** small, see-through M:SS countdown pill in the top-right corner.
  It gets a red tint in the last minute. Set per station in BYOB (countdown_seconds,
  default 120; 0 = off).
- **Time's up:** full-screen black "TIME'S UP – please see the counter" lock until
  staff extend or end the session in BYOB.
- **Session ended:** "Thanks for playing at WAGMI Gaming!" for 6 s.

The app polls BYOB every 5 seconds and keeps counting from the last known end time
if the internet drops. It starts by itself when the TV turns on.

## 1. Before building

Open `app/src/main/res/values/byob_config.xml` and paste BYOB's **public anon key**
(Lovable project → `src/integrations/supabase/client.ts`). Never the service_role key.

## 2. Build the APK (pick one)

- **Android Studio (Windows/Mac):** File → Open → this folder → Build → Build APK(s).
  APK: `app/build/outputs/apk/release/app-release.apk`.
- **GitHub:** push this folder to a private repo. The included workflow builds the APK;
  download it from the Actions run ("wagmi-tv-timer" artifact).
- **Command line:** with JDK 17, Android SDK 34 and Gradle 8.9: `gradle assembleRelease`.

## 3. Install on each TV

1. TV Settings → Device Preferences → About → click "Build" 7 times (developer mode),
   then Security & restrictions → allow unknown sources for the "Downloader" app.
2. Install "Downloader" (AFTVnews) from the Play Store, open the APK link (Google Drive
   direct link or any URL) and install. Or with a USB stick and a file manager.
3. Open **WAGMI TV Timer** from the apps row. The first screen is **Connect this TV**.
4. In BYOB, open Stations, find the station this TV belongs to and type its 6-character
   TV code. Press **Connect**. The app checks the code with BYOB and only saves it if BYOB
   knows it; a wrong code shows a plain message.
5. Next screen: **Open the setting** and switch on "display over other apps" for
   WAGMI TV Timer, then press Back. If the TV hides that screen, from a laptop on the same
   Wi-Fi: `adb connect TV_IP` then
   `adb shell appops set com.wagmigaming.tvtimer SYSTEM_ALERT_WINDOW allow`
6. The status screen shows the station name and "Connected to BYOB". Press **Done**.
   To move the TV to another station later: open the app → **Change station**.
7. To test before BYOB is ready: on the connect screen press **Test this TV without BYOB**,
   switch to the PS5 input and watch: start banner, "5 minutes left" alert after 1 minute,
   small countdown from 2:00, lock at 0:00. A test lock releases by itself after 20 s.

### Notes
- Some TV brands disable battery optimisation or kill background apps. If the timer stops
  after a few hours, set WAGMI TV Timer to "Don't optimise" / "Allow background activity".
- The lock covers the picture; the PS5 sound keeps playing.
- Some TVs (a few Sony and Philips models) don't allow apps to draw over HDMI inputs at all.
  Test one TV before rolling out to all six.
