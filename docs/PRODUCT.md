# GullyHunt: product spec (short)

Full concept doc (living, with diagrams): https://claude.ai/artifact/LgUvaPFwbvnquJTry6ydMm

**Pitch:** "GullyHunt: Apni gali ka khazana" (city: "Hunt your gully").
A real-life treasure hunt app. Log in, and the app auto-generates a hunt within
2–5 km; you walk to real places, solve riddles, check in with a photo, earn points.
Starts in villages around Kanpur Nagar (UP), then towns and cities. Later becomes a
service inside the GaonSathi super app ("GullyHunt by GaonSathi").

## Users
- Village/small-town youth and families (Hindi-first), later city users (English).
- MVP: **18+ only** (DPDP: under-18 data needs verifiable parental consent).
- School Mode: only the teacher has an account; kids play as named teams.

## Modes
| Mode | Who | Hunt |
| --- | --- | --- |
| Solo | 1 player | Generated from the player's location |
| Team | 1–5 (leader starts alone, invites by link / 6-digit code) | Leader's location; any member's check-in counts |
| Daily Challenge | Everyone in a ~5.5 km grid cell | Same hunt for all that day; fair leaderboard |
| School Mode | Teacher + kid teams | Template school spots, AI photo check-in, Hindi or English |

## Core flow
1. Phone + OTP login, name, age gate (18+).
2. Location permission with a clear notice.
3. Home: Solo / Team / Aaj ka Challenge.
4. Pick difficulty (easy 2 km/4, medium 3.5 km/6, hard 5 km/8).
5. Hunt Engine builds the route (see HUNT_ENGINE.md); only clue 1 is visible.
6. Clue screen: Hindi/English riddle + audio + "garam-thanda" proximity meter.
7. Within 50–100 m → camera unlocks (in-app camera only, no gallery).
8. Photo + GPS + time → server verifies → points → next clue.
9. Finish: score, time, badge, leaderboard, share to WhatsApp.

Hints: 1st free, 2nd −3 points, 3rd shows the map. Skip allowed after 10–15 min (no points).
"Spot nahi hai" report: 2+ open reports hide the spot.

## Points and levels
Spot +10 · no-hint bonus +5 · daily top-3 +20 · new spot approved +15 · 2nd hint −3.
Levels: Naya Khoji → Gaon Explorer → Block Champion → Zila Ustaad.
Leaderboards: gaon, block, district; solo and team separate.
**Points never convert to cash, coins or anything of money value** (Online Gaming Act 2025).

## Safety, privacy, legal (must-haves)
- Free to play; prizes only from sponsors, never from users' money.
- No hunts 19:00–06:00. Spots only in public places; private/unsafe filtered.
- Hazard buffer 60 m from highways, railway lines, water edges.
- Live location visible only inside a team.
- Photos: verify, then delete; blur faces; never public.
- Clear consent screens for location and photos (DPDP Act 2023 + Rules 2025).
- T&C: players responsible for their own safety.
- Get a lawyer to review before public launch.

## Crowd-sourced spots
Challenge photos → AI label + GPS → `candidate` spot → 2–3 confirmations within
30–50 m → `verified`. Religious places: manual approval. Private-looking photos: no spot.
> Temporary (17 Nov 2026, owner's call): religious places are used **without** approval while
> there is no admin screen (`ENGINE.requireReligiousApproval = false`). Turn it back on before
> public launch. Until then: photos from outside only, no people in frame.

## Tech choices
- App: **React Native (Expo)**, Android-first, Hindi + English (i18n from day one).
- Backend: **Supabase** (Auth phone OTP, Postgres + PostGIS, Storage, Edge Functions, Realtime).
- Map data: OpenStreetMap (Overpass) import + own Spot Bank.
- AI: clue generation + photo verification behind Edge Functions (provider TBD).
- Offline: download the hunt at start; queue photo uploads.

## Brand
Name GullyHunt. Domains gullyhunt.in / .com / .app were free on 17 Nov 2026 (buy them).
No GullyHunt trademark found in IP India classes 9, 41, 42 (file in 9 and 41).
