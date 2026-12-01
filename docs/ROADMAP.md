# Build roadmap (for agents)

Work top to bottom. Tick a box only when its acceptance check passes.
Keep each task a small PR-sized change. Ask the human before changing anything in
"Decisions already made" (AGENTS.md).

## Phase 0: Foundations
- [x] Hunt Engine package with tests (`packages/hunt-engine`, `npm test` green)
- [ ] Root workspace: `npm install` at repo root installs all packages
- [ ] CI: GitHub Actions running typecheck + tests on every push

> **Stack change (owner, 17 Nov 2026):** the app is native Android (Kotlin + Compose) with
> Firebase, in `apps/android`. Phases 1–2 below are rewritten for that stack.

## Phase 1: Android app foundations, `apps/android`
- [x] Kotlin Hunt Engine port with tests + parity test against the TS engine (`hunt-engine/`)
- [x] Spots + hazards from OSM (Overpass) on the phone, parsed and tested in pure Kotlin
      (smoke-tested on real data: `GULLYHUNT_AREA_DIR=… ../gradlew test --tests '*RealDataSmokeTest*'`)
- [x] Hunt = GPS location → OSM spots → engine → riddles (AI writes riddles only; offline templates)
- [x] Daily Challenge = object-based (photo challenges only, same for the whole cell); Solo/Team = spot-based
      (owner, 18 Nov 2026; `dailyObjectsOnly` in both engine configs)
- [x] Precise location required (Approximate = km-wide, camera could never unlock); hunt-building shows steps
- [x] No secrets in any APK (owner, 24 Nov 2026): test builds call our AI server
      (`apps/backend/src/llm-gateway`, Firebase ID token + App Check, keys on the server); App Check
      uses a per-phone debug secret (Profile > Tester ID); Maps key restricted to app + 2 APIs.
- [ ] Gemini quota: free tier. Test builds reach Gemini/FreeLLMAPI through the AI server; release
      uses Firebase AI Logic. Decide before launch: release on the AI server too, and a paid tier.
- [ ] Release App Check: Play Integrity (or reCAPTCHA key for the new project), and add the release
      SHA-1 to the Maps key's Android restriction.
- [ ] (old note) Gemini quota: Firebase project is on Spark/free tier and hit its Gemini quota (17 Nov 2026).
      Upgrade (Blaze) or pick a model with quota. Test builds fall back to GPS-only check-ins.
- [x] Every stop of a hunt can be opened in any order, release too (owner, 29 Nov 2026; `UNLOCK_ALL_STOPS=true` in both builds)
- [ ] **Before launch:** confirm curfew is on in the shipped build (release `CURFEW_ENABLED=true`;
      debug/test builds have it off since 17 Nov 2026 at the owner's request)
- [x] Curfew 19:00–06:00 enforced (device time zone **and** IST), plus `ends_after_curfew`
- [x] In-app camera only (gallery removed); photo file deleted right after decoding
- [x] Camera unlocks within 100 m with GPS accuracy ≤ 50 m (UI and ViewModel both check)
- [x] No personal data (email, uid) in Firestore error logs
- [x] Clue screen hides the spot name/type; garam-thanda bands; 3 hints (text, direction, map)
- [x] Difficulty picker (easy/medium/hard) replaces the AI "spots/km" sliders
- [x] Debug-only preset locations; release builds play at the real GPS location only
- [x] School Mode switched off (kids must not get accounts) until account-free teams exist
- [x] Build check: `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug` green
      (0 compiler warnings, 0 lint errors) — 17 Nov 2026. Not yet run on a phone.
- [x] Code package/namespace renamed `com.example` → `com.gullyhunt.app`
- [x] applicationId `com.gullyhunt.app` (owner, 24 Nov 2026, before the first Play upload): new
      Firebase Android app + google-services.json + debug SHA-1. Old app id kept registered for
      installs of older test APKs.
- [x] i18n: all player-facing text in strings.xml (hi default + en); lint finds no missing translation.
      Kept as-is on purpose: badge names (game names stored in Firestore) and "Debug:" texts
- [ ] Restrict the Firebase API key to the app's package + SHA-1 in Google Cloud console
- [x] Mappls Nearby (OAuth) as extra spot source, merged with OSM; parsing/merge unit-tested
- [ ] Mappls live test: needs MAPPLS_CLIENT_ID/SECRET in apps/android/.env (debug builds only)
- [ ] Mappls in release builds: Cloud Function proxy that holds the client secret
- [ ] Mappls terms: may we store place names/positions in hunt documents?
- [x] Google Places (New) as spot source (test area: 13 usable OSM spots → 71–82 with Google;
      every difficulty fully real places). Homes tagged as temples ("X's House") are filtered.
- [x] Hint 3 = real Google map (Maps SDK) with only that stop + 100 m circle + player
- [x] Google 30-day rule: coordinates of Google stops cleared from hunts older than 30 days
      (client scrub + new Firestore rule; **deploy firestore.rules**)
- [ ] Restrict the Google key: Android app (package + SHA-1) and only Maps SDK for Android + Places API (New)
- [ ] Budget alert + Places daily quota (each new hunt area = 4 Nearby (Pro) requests)

## Phase 1b: Ideas taken from the MARK brief (19 Nov 2026)
- [x] Points ledger with fixed ids; rules allow a total to change only with a new ledger line
      (no double pay on retries); team members each claim full points for team stops
- [x] Offline check-in: geofence checked at once, photo kept app-private, AI check + points when
      back online (deleted after, or after 48 h)
- [x] "How to earn points" dialog (built from PlayRules/Rewards), points history, progress card
- [x] Welcome bonus (+20, once) and safety quiz (4 questions, +20 once, whatever the score)
- [x] Persistent crews (join with code, max 10); Team hunt with a crew includes every member
- [x] Leaderboard by district / state / all India (+ my India rank)
- [x] Event banners and regional challenge packs from Firestore (`events`, `challengePacks`;
      admins write them in the console)
- [x] Civic yes/no question after hand pump / bus stop / playground (+10, same for any answer)
- [x] Opt-in photo feed (Feed tab): on-phone face blur, clean captions, likes, report (3 → hidden),
      admin remove/restore, removal reverses points; 10 points for the first 3 posts a day
- [x] firestore.rules for all of the above + emulator tests (`firestore.test.js`, 9 pass)
- [ ] **Deploy firestore.rules + firestore.indexes.json** (`firebase deploy --only firestore`);
      until then points, feed and crews are refused by the old rules
- [ ] Feed photos in Cloud Storage instead of base64 Firestore docs (needs Blaze plan)
- [ ] Server-side face blur check (today: on the phone only)
- [ ] Admin screen for reports / civic answers (today: Firebase console)

## Phase 1c: Play at home + language (20 Nov 2026)
- [x] App language picker after sign-in (Hindi / English), switchable in Profile
- [x] Ghar Mode: 4 safe household finds per round, any hour, 25/stop + 30/round, 2 scored rounds/day
- [x] Home photo to feed only with per-photo consent (checkbox, never pre-ticked; rules need `consentAt`)
- [x] Family hunt: hide at home, photo + hint per spot, pass the phone; AI compares photos; local only
- [x] Feed: today's challenge card; admin "GullyHunt Team ✓" posts (no points)
- [x] Rules + emulator tests (`firestore.test.js`, 11 pass), deployed
- [ ] Engine challenge texts in Devanagari (today Roman Hinglish)
- [ ] Remote family hunt (send to another phone) after the one-phone version is tested

## Phase 1d: Redesign from the mockup (20 Nov 2026)
- [x] Warm light theme, Baloo 2 + Mukta fonts (OFL, Devanagari + Latin)
- [x] First-run tutorial (3 screens) + practice find ("something red", AI-checked, no points)
- [x] New Home: one big "Play" (Home mode suggested after 7 PM), stamp card, friend-hunt card, compact location
- [x] Stamp book (12 stamps) + full-screen "new stamp" celebration after check-in
- [x] Hunt screen: route path (done → current → locked → flag), big riddle first
- [x] Friend hunt: pick from engine-safe places, write/AI riddles, share code; invite banner; creator view-only
- [ ] Deep link for friend hunts (needs a web domain for App Links); today: code via WhatsApp text

## Phase 1e: Photo check without blind passes (20 Nov 2026)
- [x] On-phone layer: ML Kit image labels + label map, colour share for colour finds, dark/blank frames
- [x] Re-used photo blocked (64-bit dHash, 7 days); fake-GPS (mock location) blocks place check-ins
- [x] Decision table (AI decides; phone can veto; no AI → only a clear phone match, else queue)
- [x] Removed the test-build "accept on GPS" shortcut (check-in, offline queue, practice, family hunt)
- [ ] Play Integrity via App Check in release; server-side verification (Cloud Function)
- [ ] Gemini paid key / Blaze, so the AI layer isn't limited to the free daily quota

## Phase 1f: Time-bound hunts, paging, limits (30 Nov 2026)
- [x] Every hunt has a game time (`HuntTtl`); ended hunts can't be played or joined; creator's app deletes them 24 h later
- [x] Private place history so new hunts still avoid done places
- [x] Server paging: hunts (30 + more), points history (300 live + pages), feed (20 + more), ranks top 10 + you
- [x] Rate limits: AI server 10/s per IP and per player; app HTTP calls 10/s
- [ ] Blaze plan: add the Firestore TTL policy on `hunts.expiresAt` (server-side delete)
- [ ] Firestore per-user rate limits need Cloud Functions (Phase 2)
- [x] Account deletion in the app + web page; privacy policy page (host at gullyhunt.jio.center)
- [x] Shared OSM (Overpass) cache on our server
- [x] Server check-ins for real places (v2 hunts, serverChecks)
- [x] Crashlytics
- [ ] Server-side Aas Pass answers (hashed) and Empire claims

## Phase 2: Server-side trust (Firebase)
- [ ] Cloud Function `verifyCheckin`: photo + GPS + stop → distance check, vision model, **face blur**,
      store only the result, delete the photo. App stops calling Gemini for photos directly.
- [ ] Cloud Function owns scoring; Firestore rules stop clients writing `totalPoints`,
      `spots[].spotCompleted`, `completedSpots`, leaderboard
- [ ] Spot Bank collection (verified spots, reports, check-in counts) → `visitedSpotIds`, `crowdBySpot`
- [ ] Riddle bank: 5–10 riddles per spot, handed out so two players rarely get the same one
- [ ] Phone OTP login (today: Google Sign-In), consent screens
- [ ] Finish screen: points, time, badge, share to WhatsApp
- [ ] Offline: cache the hunt (check-ins already queue offline, see Phase 1b)

Acceptance: on an Android phone, a full easy hunt can be played end to end at a real village location.

<details><summary>Old Phase 1–2 (Supabase + Expo plan, superseded)</summary>

## Phase 1: Backend (Supabase), `apps/backend`
- [ ] Apply `supabase/schema.sql` locally (`supabase start`, `supabase db reset`)
- [ ] RPC `spots_near(lat, lng, radius_m)` returns spots in the engine's `Spot` shape
- [ ] RLS policies: users read verified spots; write only their own hunts/check-ins
- [ ] Seed script: import OSM POIs (temple, school, well, hand pump, shop, pond…) for a bbox via Overpass
- [ ] Seed script: import hazards (highway=trunk/primary, railway, water edges) for a bbox
- [ ] Edge Function `verify-checkin`: receives photo + GPS + stop; checks distance (≤100 m for spots),
      calls the vision model, stores only the result, deletes the photo
- [ ] Edge Function `write-clue`: spot type + name + language → **5–10 different riddles per spot**
      (+ TTS later), stored and handed out so two players rarely get the same riddle
      (stops answers spreading on WhatsApp)
- [ ] Table + RPC: player's done spots and done challenge ids → `visitedSpotIds`, `doneChallengeIds`
- [ ] RPC: players sent to / checked in at each spot in the last 30 min → `crowdBySpot`
      (engine spreads players out; ignored in Daily mode)

Acceptance: from a script, fetch spots near a test point, run `generateHunt`, insert the hunt,
complete a stop through `verify-checkin`.

## Phase 2: Mobile app MVP (Expo), `apps/mobile`
- [ ] Expo + TypeScript + expo-router; i18n (hi, en) with Hindi default
- [ ] Phone OTP login, name, 18+ age gate, consent screens (location, camera/photos)
- [ ] Home: Solo / Team / Aaj ka Challenge; difficulty picker
- [ ] Generate hunt on device with `@gullyhunt/hunt-engine`; show only the current clue
- [ ] Clue screen: text + audio button + garam-thanda meter (distance bands, not the exact spot)
- [ ] Geofence: camera unlocks within 100 m; in-app camera only; send to `verify-checkin`
- [ ] Hints (3 levels), skip after 10 min, "Spot nahi hai" report
- [ ] Finish screen: points, time, badge, share to WhatsApp
- [ ] Curfew message 19:00–06:00 (engine returns `reason: "curfew"`), and a "too late for this
      difficulty, try easier" message for `reason: "ends_after_curfew"`
- [ ] Offline: cache the hunt (check-ins already queue offline, see Phase 1b)

Acceptance: on an Android phone, a full easy hunt can be played end to end on seeded test spots.

</details>

## Phase 3: Teams, Daily Challenge, leaderboards
- [ ] Teams: create alone, invite link + 6-digit code, join mid-hunt, shared progress (Realtime)
- [ ] Daily Challenge: `mode: "daily"`; one hunt per cell per day; cell leaderboard
      (same hunt for all is intended; rank by time, hide others' progress until the day ends
      so answers shared on WhatsApp don't decide it)
- [ ] Leaderboards: gaon / block / district; levels and badges

## Phase 4: Spot Bank + crowd spots
> **Priority (owner, 17 Nov 2026): the game comes first** (Phase 2). Known data gap: test villages
> have only ~13 usable OSM spots, so the same 2–3 places repeat; Mappls showed ~200 places in
> the same 3 km. Revisit after the MVP.
- [ ] "Add a spot" flow (+15 points when approved); prompt for it when a player's area has no new spots.
      Review logic drafted in `apps/backend/src/spots/` (found on Mappls/Google → approve;
      not found → crowd confirmation; unsafe/duplicate/off-site/spam → reject). To do: app screen,
      `spot_submissions` table, Edge Function.
- [ ] Challenge photos create `candidate` spots; promote after 2–3 confirmations within 50 m
- [ ] Admin moderation screen (approve religious spots, handle reports), then set
      `ENGINE.requireReligiousApproval = true` again (**required before public launch**)
- [ ] "Pehla Khoji" mission for empty villages

## Phase 5: School Mode
- [ ] Teacher account; template school spots; class + subject → AI clues in hi/en
- [ ] Kid teams without accounts; AI photo check-in (object, no faces); teacher approve/reject
- [ ] Live teacher screen, leaderboard, certificate PDF

## Later
- Sponsors (local shops) and prizes; GaonSathi integration (shared account, modules).
