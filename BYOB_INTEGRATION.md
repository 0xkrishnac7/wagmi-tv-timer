# Connecting BYOB to the WAGMI TV Timer app

The TV app asks BYOB every 5 seconds: "what session is running on my station?"
BYOB needs four small changes. Paste the prompt below into the Lovable chat for
the BYOB project (desk-session-manager). Lovable will adapt the SQL to BYOB's real
table and column names.

---

## Prompt for Lovable (copy everything between the lines)

---

We are adding TV displays to each station. Every station's TV runs an Android TV app that
polls BYOB to show the booked time, a one-time "5 minutes left" alert, a small countdown in the
last 2 minutes, and a full-screen "Time's up" lock. Please make these changes without changing existing billing logic:

**1. Booked time when starting a session**
- In the "Start Session" dialog, add a required "Booked time" choice below Players:
  chips for 30 min, 1 hr, 1.5 hr, 2 hr, 3 hr, Custom (number of minutes) and Open (no limit).
- Save it on the session as `booked_minutes` (integer, nullable; null = Open).
- If the billing type is "PS5 Night (12-6 AM)", set the end automatically to the next 6:00 AM
  (Asia/Kolkata) and store that as booked minutes.
- Billing stays as it is today (time actually played). Booked time is only for the TV timer
  and staff reminders.

**2. Extend and "ends at" on running sessions**
- On each running session card in Live Stations, show "Ends at h:mm AM/PM" and time left
  (or "Open" when booked_minutes is null). When time is up, show the card in red with "Time's up".
- Add Extend buttons: +15 min, +30 min, +1 hr, and "Make open". Extending adds to booked_minutes.
  If the session already ran over, extend from now (booked_minutes = minutes since start + added time).
- Log each extension in the session history.

**3. TV pairing on stations**
- Add to the stations table: `tv_code` (text, unique, 6 characters from
  ABCDEFGHJKLMNPQRSTUVWXYZ23456789, auto-generated for every existing and new station),
  `countdown_seconds` (integer, default 120; 0 = no countdown) and `tv_last_seen_at` (timestamptz).
  The "5 minutes left" alert is built into the TV app and needs nothing from BYOB.
- In Settings → Stations, add columns "TV code" (with a Regenerate button) and "TV" showing
  "Online" if tv_last_seen_at is within the last 30 seconds, otherwise "Offline".
- Let the owner edit countdown_seconds per station in the station edit dialog
  ("Countdown on TV before time ends, in seconds").

**4. Database function for the TVs**
Create a Postgres function `public.tv_station_state(p_code text) returns json`,
`SECURITY DEFINER`, `set search_path = public`, callable by the `anon` role
(`grant execute on function public.tv_station_state(text) to anon;`).
It must:
- find the station whose tv_code = upper(trim(p_code)); if none, return
  `{"ok": false, "error": "invalid_code"}`
- update that station's tv_last_seen_at = now()
- find the station's currently running session (not ended), if any
- return exactly this JSON shape (all times as epoch milliseconds):

```json
{
  "ok": true,
  "server_now_ms": 1765500000000,
  "station": { "name": "PS5-1", "type": "PS5" },
  "session": null
}
```
or, when a session is running:
```json
{
  "ok": true,
  "server_now_ms": 1765500000000,
  "station": { "name": "PS5-1", "type": "PS5" },
  "session": {
    "id": "session uuid",
    "started_at_ms": 1765496400000,
    "ends_at_ms": 1765500000000,
    "booked_minutes": 60,
    "customer": "Rahul",
    "countdown_seconds": 120
  }
}
```
- `ends_at_ms` = started_at + booked_minutes (null when booked_minutes is null)
- `customer` = customer's first name only (no phone number)
- `countdown_seconds` = the station's countdown_seconds
- It must never return anything else (no phone numbers, prices or other stations).

Reference implementation (adjust table/column names to BYOB's schema, e.g. how a running
session and the customer name are stored):

```sql
alter table public.stations
  add column if not exists tv_code text unique,
  add column if not exists countdown_seconds integer not null default 120,
  add column if not exists tv_last_seen_at timestamptz;

alter table public.sessions
  add column if not exists booked_minutes integer;

create or replace function public.tv_station_state(p_code text)
returns json
language plpgsql
security definer
set search_path = public
as $$
declare
  st record;
  se record;
  now_ms bigint := floor(extract(epoch from now()) * 1000);
begin
  select s.id, s.name, coalesce(dt.name, s.type::text) as type_name, s.countdown_seconds
    into st
    from stations s
    left join device_types dt on dt.id = s.device_type_id
   where s.tv_code = upper(trim(p_code))
   limit 1;

  if not found then
    return json_build_object('ok', false, 'error', 'invalid_code');
  end if;

  update stations set tv_last_seen_at = now() where id = st.id;

  select x.id, x.started_at, x.booked_minutes, split_part(coalesce(x.customer_name, ''), ' ', 1) as first_name
    into se
    from sessions x
   where x.station_id = st.id
     and x.ended_at is null
   order by x.started_at desc
   limit 1;

  return json_build_object(
    'ok', true,
    'server_now_ms', now_ms,
    'station', json_build_object('name', st.name, 'type', st.type_name),
    'session', case when se.id is null then null else json_build_object(
        'id', se.id,
        'started_at_ms', floor(extract(epoch from se.started_at) * 1000),
        'ends_at_ms', case when se.booked_minutes is null then null
                      else floor(extract(epoch from se.started_at + make_interval(mins => se.booked_minutes)) * 1000) end,
        'booked_minutes', se.booked_minutes,
        'customer', nullif(se.first_name, ''),
        'countdown_seconds', st.countdown_seconds
      ) end
  );
end;
$$;

revoke all on function public.tv_station_state(text) from public;
grant execute on function public.tv_station_state(text) to anon, authenticated;
```

---

## After Lovable makes the change: test it

From any computer, replace ANON_KEY and CODE:

```
curl -X POST https://kjiyjftxchvzjqcvyefz.supabase.co/rest/v1/rpc/tv_station_state \
  -H "apikey: ANON_KEY" -H "Authorization: Bearer ANON_KEY" \
  -H "Content-Type: application/json" -d '{"p_code":"CODE"}'
```

You should get `{"ok": true, ...}` with `"session": null` when the station is free.
