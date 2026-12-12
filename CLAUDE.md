# CLAUDE.md

Start with [`HANDOFF.md`](HANDOFF.md). It has the full context, all the links, and the ordered
task list (Tasks 1–7). The BYOB spec and the JSON contract are in
[`BYOB_INTEGRATION.md`](BYOB_INTEGRATION.md).

Rules for this project:
- The owner (Krishna Chawla, WAGMI Gaming) isn't a developer. Explain in plain words, and say
  exactly what they need to click when a step needs them.
- BYOB is the cafe's live billing system. Get the owner's OK before pushing changes to it,
  and never change pricing or billing logic.
- Only the Supabase **anon/publishable** key may go in the TV app. Never the `service_role` key.
- This repo is public. Never commit keystores, secrets or customer data.
- Don't change the `tv_station_state` JSON contract unless you change both sides.
- Don't change the TV behaviour the owner chose:
  - start banner
  - one-time "5 minutes left" alert
  - small see-through countdown from 2:00
  - full-screen lock at 0 until staff extend
- Build via GitHub Actions (push to `main`). Fetch the APK from the `builds` branch with git.
