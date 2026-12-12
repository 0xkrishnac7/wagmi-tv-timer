# Handoff: WAGMI TV Timer + BYOB integration

Written 12 Dec 2026 for Claude Code. Read this whole file before changing anything.

---

## 0. In one paragraph

WAGMI Gaming is a gaming cafe in Undri, Pune (owner: Krishna Chawla, not a developer,
so explain things in plain words). Staff run sessions in **BYOB** ("Build Your Own Billing"), a
Lovable web app on Supabase. Every PS5 station has an Android TV / Google TV. This repo is
an Android TV app that runs in the background on each TV, asks BYOB every 5 seconds what's
happening on its station, and draws overlays on top of the PS5 HDMI picture:
- a start banner showing the booked time
- a one-time "5 minutes left" alert
- a small see-through countdown in the last 2 minutes
- a full-screen "TIME'S UP" lock until staff extend the session in BYOB

**The TV app is built. BYOB has not been changed yet**, so the two can't talk to each other.
Your job is mainly the BYOB side, plus three fixes in this repo.

---

## 1. Links

| What | Link |
|---|---|
| TV app repo (public) | https://github.com/0xkrishnac7/wagmi-tv-timer |
| CI runs (GitHub Actions) | https://github.com/0xkrishnac7/wagmi-tv-timer/actions |
| Latest APK, direct download (CI updates it on every push to `main`) | https://github.com/0xkrishnac7/wagmi-tv-timer/raw/builds/WAGMI-TV-Timer.apk |
| `builds` branch (holds only the APK) | https://github.com/0xkrishnac7/wagmi-tv-timer/tree/builds |
| BYOB spec: Lovable prompt + reference SQL | [`BYOB_INTEGRATION.md`](BYOB_INTEGRATION.md) in this repo |
| Demo of the intended TV behaviour (video) | [`docs/demo.mp4`](docs/demo.mp4) |
| Setup screens of the TV app (picture) | [`docs/setup-screens.png`](docs/setup-screens.png) |
| BYOB live app | https://desk-session-manager.lovable.app/ |
| BYOB Supabase project URL | https://kjiyjftxchvzjqcvyefz.supabase.co (project ref `kjiyjftxchvzjqcvyefz`) |
| BYOB source code | **Not on GitHub yet.** Lives in the owner's Lovable project "desk-session-manager". See Task 2. |

---

## 2. Status

Done and building:
- Android TV app v1.2 (`versionCode 3`). Java, no third-party dependencies, about 1,200 lines.
- GitHub Actions builds the APK on every push and force-pushes it to the `builds` branch.
- First-run flow:
  1. **Connect this TV**: a 6-character station code is checked against BYOB before it's saved.
  2. Overlay permission.
  3. Status screen.
- A 6-minute test mode that runs without BYOB.
- `BYOB_INTEGRATION.md`: full spec of the BYOB changes and the JSON contract.

Not done:
- BYOB changes: booked time, extend buttons, TV codes, and the `tv_station_state` function.
  Nothing in BYOB has been touched.
- BYOB's public anon key isn't in the app. `byob_config.xml` holds the placeholder
  `PASTE_BYOB_ANON_KEY_HERE`.
- Stable signing key (Task 1). **Every CI build is currently signed with a different random
  debug key, so a new APK can't be installed over an old one.**
- Never run on a real TV or an emulator. It compiles in CI, and that's all that's been verified.

---

## 3. How it fits together

```
 Counter PC                    Supabase (BYOB)                       Each TV (Android TV)
 ───────────                   ──────────────────                    ─────────────────────
 BYOB web app  ── writes ──▶  stations, sessions        ◀── POST every 5 s ──  TimerService
 (Lovable)                    + tv_code, booked_minutes        /rest/v1/rpc/tv_station_state
 start / extend / end         + tv_station_state(p_code)       body {"p_code":"R2HX9D"}
                              SECURITY DEFINER, anon     ── JSON ──▶  Store (SharedPreferences)
                                                                       │ every 500 ms
                                                                       ▼
                                                               OverlayController
                                                          (TYPE_APPLICATION_OVERLAY on top
                                                           of the PS5 HDMI input)
```

- No LAN, no pairing protocol. Each TV only needs internet.
- The TV computes the countdown locally from `ends_at_ms`. A clock offset taken from
  `server_now_ms` means a wrong TV clock doesn't matter.
- If the internet drops, the TV keeps counting from the last known end time. It also stays
  locked at 0 until it can reach BYOB again.
- Auth: the Supabase **public anon key**, sent as both `apikey` and `Authorization: Bearer`.
  The function is the only thing the TV calls. It's `SECURITY DEFINER` and returns only the
  fields listed in section 5.

---

## 4. Repo map

```
.github/workflows/build.yml   CI: JDK 17 + Gradle 8.9 → assembleRelease → artifact + push to `builds`
settings.gradle, build.gradle AGP 8.5.2. No AndroidX, no dependencies.
app/build.gradle              com.wagmigaming.tvtimer, minSdk 26, target/compile 34, Java 17,
                              release signed with signingConfigs.debug   ← Task 1 changes this
app/src/main/AndroidManifest.xml
    permissions: INTERNET, SYSTEM_ALERT_WINDOW, FOREGROUND_SERVICE(+_SPECIAL_USE),
    RECEIVE_BOOT_COMPLETED, WAKE_LOCK. LEANBACK_LAUNCHER + LAUNCHER, banner.
app/src/main/res/values/byob_config.xml   Supabase URL + anon key placeholder   ← Task 3
app/src/main/java/com/wagmigaming/tvtimer/
    MainActivity.java     Three screens: CONNECT → PERMISSION → STATUS. Code is verified
                          on a background thread with SyncClient.verify() before saving.
                          Also test-mode buttons.
    SyncClient.java       POST tv_station_state. syncOnce() for the service loop, verify()
                          for the connect screen (plain-language errors, saves nothing
                          on failure). Contract in the class comment.
    Store.java            SharedPreferences "wagmi_tv": settings (tv_code, url, key) and
                          last state. remainingMs(): -1 = open session, 0 = time up, else ms.
                          DEFAULT_COUNTDOWN_SECONDS = 120, ALERT_SECONDS = 300.
    TimerService.java     Foreground service (specialUse). Syncs every 5 s on a HandlerThread
                          and renders every 500 ms on the main thread. All overlay decisions
                          are in render().
    OverlayController.java  WindowManager overlays: banner (top centre), countdown pill
                          (top right), full-screen lock.
    BootReceiver.java     BOOT_COMPLETED / MY_PACKAGE_REPLACED → start the service.
BYOB_INTEGRATION.md      Spec for BYOB: Lovable prompt, reference SQL, curl test
README.md                Install steps for staff
docs/                    demo.mp4, setup-screens.png
```

---

## 5. The contract between BYOB and the TV (don't change it without changing both sides)

`POST {SUPABASE_URL}/rest/v1/rpc/tv_station_state` with body `{"p_code": "R2HX9D"}`

```jsonc
// unknown code
{ "ok": false, "error": "invalid_code" }

// station free
{ "ok": true, "server_now_ms": 1765500000000,
  "station": { "name": "PS5-2", "type": "PS5" }, "session": null }

// session running
{ "ok": true, "server_now_ms": 1765500000000,
  "station": { "name": "PS5-2", "type": "PS5" },
  "session": {
    "id": "uuid",
    "started_at_ms": 1765496400000,
    "ends_at_ms": 1765500000000,   // null = open session (no booked time)
    "booked_minutes": 60,          // null = open session
    "customer": "Rahul",           // first name only, never the phone number
    "countdown_seconds": 120       // per station; 0 = no countdown
  } }
```

How the TV reacts. These are already implemented, in `TimerService.render()`:

| Event | TV shows |
|---|---|
| New `session.id` | Banner for 12 s: "Session started, Rahul · PS5-2" / "1 hr booked · ends at 10:15 PM" (or "Open session · billed for the time you play") |
| `ends_at_ms` grows by more than 30 s | Banner for 10 s: "Time added · PS5-2" / "Now ends at 10:45 PM" |
| 5:00 left (once per end time; skipped if booked under 6 min) | Banner for 10 s: "5 minutes left · PS5-2" / "Ends at … · see the counter to extend" |
| ≤ `countdown_seconds` left | Small see-through pill, top-right: "TIME LEFT 1:59". Red tint in the last 60 s, no blinking |
| 0 left | Full-screen black lock: "WAGMI GAMING / TIME'S UP / Please see the counter to extend your session / PS5-2" |
| `session` becomes null | Everything hidden, then a 6 s banner: "Thanks for playing at WAGMI Gaming!" |
| `ends_at_ms` null | Nothing after the start banner |

The owner chose these behaviours. Don't change them unless the owner asks:
- Block the screen until staff extend.
- Small, translucent countdown.
- A one-off alert at 5 minutes, and the countdown only from 2:00.

---

## 6. Tasks, in order

### Task 1: Stable release signing (this repo, do first)

Problem: `app/build.gradle` signs the release with `signingConfigs.debug`. On a fresh CI runner
that's a newly generated `~/.android/debug.keystore`, so v1.0, v1.1 and v1.2 all have
different certificates. Android refuses to install an update signed with a different key.

1. Generate a release keystore once, locally:
   `keytool -genkeypair -v -keystore wagmi-release.jks -alias wagmi -keyalg RSA -keysize 2048 -validity 10000`
2. **Don't commit it. The repo is public.** The owner adds four Actions secrets in
   GitHub → repo → Settings → Secrets and variables → Actions:
   `SIGNING_KEYSTORE_B64` (`base64 -w0 wagmi-release.jks`), `SIGNING_STORE_PASSWORD`,
   `SIGNING_KEY_ALIAS` (`wagmi`), `SIGNING_KEY_PASSWORD`.
   Repo settings writes are blocked from Claude's GitHub proxy, so walk the owner through
   this step. Tell them to keep a backup of the `.jks` file and passwords: losing them means
   uninstalling the app from every TV again.
3. In the workflow, before `gradle assembleRelease`, decode the keystore when the secret is
   present:
   `echo "$SIGNING_KEYSTORE_B64" | base64 -d > $RUNNER_TEMP/release.jks` and export
   `SIGNING_STORE_FILE=$RUNNER_TEMP/release.jks`.
4. In `app/build.gradle`, add `signingConfigs.release` that reads those env vars, and use it
   for `buildTypes.release` when `SIGNING_STORE_FILE` exists. Otherwise fall back to debug,
   so forks still build.
5. Bump `versionCode`/`versionName`. Tell the owner they must **uninstall the current app
   once** on any TV that has it, then install the new one. After that, updates install over
   the top.

### Task 2: Get the BYOB source (needs the owner)

BYOB isn't in GitHub. Ask the owner to open the Lovable project (desk-session-manager), then
**GitHub → Connect** to create a repo under `0xkrishnac7`. Lovable syncs it both ways with the
default branch. Then clone it.

Before writing anything, read:
- `src/integrations/supabase/client.ts`: the URL and the **anon/publishable key**, needed
  for Task 3.
- `src/integrations/supabase/types.ts` and `supabase/migrations/`: the real schema.

From network traffic, BYOB has these tables: `profiles`, `tenants`, `shifts`, `rate_cards`,
`stations`, `device_types`, `sessions`, `membership_plans`, `module_config`. It has these RPCs:
`list_my_branches`, `list_online_bookings`, `my_plan`, `get_session_history`, `list_customers`,
`login_heartbeat`. The column names in the reference SQL (`station_id`, `started_at`,
`ended_at`, `customer_name`, `device_type_id`, `type`) are **guesses**. Check every one.
BYOB is multi-tenant (`tenants`, branches), so make sure the station lookup can't leak
across tenants. A random global-unique `tv_code` is enough.

**BYOB is the live billing system. Get the owner's OK before pushing anything that changes it.**
Prefer small, reviewable commits. Don't change how sessions are priced or billed.

If the owner would rather not connect GitHub, the fallback is to paste the prompt in
`BYOB_INTEGRATION.md` into the Lovable chat.

### Task 3: Put the anon key in the TV app (this repo)

- Set `byob_anon_key` in `app/src/main/res/values/byob_config.xml` to the key from
  `client.ts`.
- It's public by design: it's already in BYOB's JavaScript bundle, and RLS is what protects
  data. **Never use the `service_role` key, anywhere.**
- Push. CI rebuilds, and the connect screen then only asks for the station code.

### Task 4: Database migration (BYOB)

Follow section 4 of `BYOB_INTEGRATION.md`, adapted to the real schema:
- `stations.tv_code` text unique, 6 chars from `ABCDEFGHJKLMNPQRSTUVWXYZ23456789`.
  Backfill every existing station. New stations get one by default, using a trigger or a
  default function.
- `stations.countdown_seconds` int not null default 120. `stations.tv_last_seen_at` timestamptz.
- `sessions.booked_minutes` int null (null = open).
- `public.tv_station_state(p_code text) returns json`: `SECURITY DEFINER`,
  `set search_path = public`, execute granted to `anon`. It returns **exactly** the shape in
  section 5 and updates `tv_last_seen_at`.

How migrations reach the database depends on whether this is Lovable Cloud or a Supabase
project the owner controls. Find out before assuming a committed migration file gets applied.
If unsure, have Lovable apply it through its chat, or have the owner run it in the Supabase
SQL editor.

### Task 5: BYOB UI (BYOB)

Follow sections 1 to 3 of `BYOB_INTEGRATION.md`:
1. **Start Session dialog**: a required "Booked time" choice. Options: 30 min, 1 hr, 1.5 hr,
   2 hr, 3 hr, Custom minutes, Open. For "PS5 Night (12–6 AM)", end at the next 06:00
   Asia/Kolkata. The existing dialog has customer phone, name, players 1P–4P and billing type:
   - PS5 ₹150/hr (₹80/30 min)
   - GTA Special ₹250/hr (min 1 hr)
   - PS5 Night ₹1000/session
2. **Live session cards**: show "Ends at …" and time left. Turn the card red with "Time's up"
   at 0. Buttons: **+15 min, +30 min, +1 hr, Make open**. If time already ran out, extend
   from now. Log each extension in the session history.
3. **Settings → Stations**:
   - a TV code column with a Regenerate button
   - a TV Online/Offline column (Online = `tv_last_seen_at` in the last 30 s)
   - `countdown_seconds` editable in the station dialog

Stations: PS5-1 … PS5-6, PS5-RACING, PS5-VR, PS5-PROJECTOR need TVs. PC 1–6 don't.

### Task 6: Check the backend

```bash
curl -s -X POST https://kjiyjftxchvzjqcvyefz.supabase.co/rest/v1/rpc/tv_station_state \
  -H "apikey: $ANON" -H "Authorization: Bearer $ANON" -H "Content-Type: application/json" \
  -d '{"p_code":"BADCOD"}'          # → {"ok":false,"error":"invalid_code"}
# with a real code: station free → "session": null
# start a 1 hr session in BYOB → session object, ends_at_ms = started + 60 min
# +30 min in BYOB → ends_at_ms grows by 1,800,000
# "Make open" → ends_at_ms null, booked_minutes null
```

Also check that the response never includes phone numbers, prices or other stations, and
that `tv_last_seen_at` updates.

### Task 7: Check on one real TV (with the owner)

1. Install from the direct APK link (Downloader app on the TV) or with a USB stick.
2. Connect screen: enter the station's code → overlay permission → status shows "Connected to BYOB".
3. Switch to the PS5 HDMI input. Start a short session in BYOB (Custom: 7 min) and check:
   - start banner
   - 5-minute alert at about 2 min in
   - countdown pill from 2:00
   - lock at 0
   - +15 min clears the lock within about 5 s
   - ending the session shows the "thanks" banner
4. Reboot the TV: the service must restart by itself (BootReceiver).
5. Known risk: some TVs (certain Sony and Philips models) block overlays on HDMI inputs. Some
   brands also kill background services; if so, the fix is "Don't optimise" or "Allow
   background activity".
6. Then roll out to all station TVs.

---

## 7. Working notes

- **Building:** the cloud sandbox usually can't reach `dl.google.com` or `maven.google.com`,
  so Gradle won't run locally. Push to `main` and let CI build. To get the APK back into the
  sandbox, use git, not `gh run download`:
  `git fetch origin +refs/heads/builds:refs/remotes/origin/builds && git show origin/builds:WAGMI-TV-Timer.apk > app.apk`.
  Artifact downloads go to a blob host the proxy blocks.
- `gh` works for REST reads (`gh run list`, `gh run view --log-failed`). Repo settings writes
  and GraphQL are blocked.
- Syntax-only check without the SDK: parse the Java files with the javac tree API (`JavacTask.parse()`).
- No tests exist yet. If you add logic, make `Store.remainingMs()` and the decisions in
  `render()` testable.
- Keep the app dependency-free and Java. It's small on purpose, so each TV update is about 35 KB.
- The repo is public. Never commit keystores, the `service_role` key or customer data.

## 8. Follow-ups (only if the owner asks)

- Rate-limit `tv_station_state` or lengthen codes. 32⁶ ≈ 1 billion codes, and the only data
  exposed is a first name and times, so this is low priority.
- Sound or LED cue at 0. The lock currently covers the picture, but PS5 audio keeps playing.
- Show the booked time on the BYOB "online bookings" view.
