# Hunt Engine: spot-picking algorithm

Code: `packages/hunt-engine` (TypeScript, no runtime dependencies, pure functions).
Entry point: `generateHunt(request) → HuntResult`.

The engine takes the player's location and a list of nearby spots, and returns an
ordered, safe, loop-shaped hunt of 4/6/8 stops within 2–5 km. If the area is thin
it relaxes rules step by step and, as a last resort, fills the hunt with
location-free photo challenges, so **every village always gets a hunt**.

## Inputs and outputs

| Input | Meaning |
| --- | --- |
| `origin` | Player / team-leader location |
| `difficulty` | `easy` (2 km, 4 stops), `medium` (3.5 km, 6), `hard` (5 km, 8) |
| `mode` | `solo`, `team`, `daily` |
| `spots` | Candidate spots the caller fetched (e.g. everything within 6 km) |
| `hazards` | Highways, railway lines, river/pond edges as polylines |
| `visitedSpotIds` | Spots this player/team already did |
| `doneChallengeIds` | Photo challenges this player/team already did (avoided until the bank runs out) |
| `crowdBySpot` | Players sent to each spot in the last 30 min (busy spots picked less; ignored in daily mode) |
| `now`, `tzOffsetMinutes` | For curfew and daily seed (default IST, +330) |
| `seed` | Same seed + same input = same hunt (replays, tests, debugging) |

Output (`HuntResult`): `stops[]` (spot or challenge, in order, with leg distance),
`totalMeters`, `estimatedMinutes`, `radiusUsedMeters`, `relaxations[]`,
`filterStats` (why spots were dropped), `seedUsed`.

## Steps

### 0. Guards
- No valid location → `ok:false, reason:"no_location"`.
- Local time ≥ 19:00 or < 06:00 → `ok:false, reason:"curfew"`.
- After the route is built: if `now + estimatedMinutes + 15 min buffer` is past 19:00 →
  `ok:false, reason:"ends_after_curfew"` (no stops; `estimatedMinutes` is set so the app
  can suggest an easier difficulty).
- **Daily mode:** start = centre of a 0.05° grid cell (~5.5 km) containing the player;
  seed = `daily:<cell>:<difficulty>:<local date>`; personal history ignored.
  Everyone in the cell gets the same hunt that day → fair leaderboard.

### 1. Filter (`filter.ts`)
A spot is dropped, in this order, if it is:
1. not `verified` (crowd `candidate` spots never appear in hunts)
2. `isPrivate` (home, courtyard, field)
3. religious and not `religiousApproved`, **only when `ENGINE.requireReligiousApproval` is on**
   (temporarily **off** for MVP testing; must be back on before public launch)
4. has `openReports ≥ 2`
5. farther than the current radius from the start
6. within **60 m** of any hazard polyline
7. already visited (unless the "allow visited" fallback is on)

`filterStats` counts each reason, which helps debug "why is my village empty?".

### 2. Score (`score.ts`), route-independent
`base = 1`
- visited before: −0.8 (only matters after the visited fallback)
- last check-in ≤ 90 days ago: +0.3; ≥ 180 days ago: −0.4 (may be gone)
- popularity: `min(0.3, 0.08·ln(1 + checkins))`
- exactly one open report: −0.3
- crowd: −0.08 per player sent there in the last 30 min, max −0.8 (soft: a thin village
  still uses its only spots; real fix there is more spots)
- floor 0.05

### 3. Route (`route.ts`)
Hard rules (`RouteLimits`):
- first leg: 100 m – max(1 km, 0.6·radius)
- every other leg: **300 m – 1 km**
- last spot → start: ≤ max(1.5 km, 0.6·radius) so the loop ends near home.
  This also holds for short routes in thin areas: trailing spots that are too far
  from home are dropped (photo challenges fill the gap).
- whole loop (start → spots → start): ≤ **5 km easy, 8 km medium, 11 km hard**
  (`DIFFICULTY.*.maxLoopMeters`). No fallback relaxes this, so an easy hunt stays
  easy in thin areas; missing stops become photo challenges instead.

Search: **60 randomized greedy walks**, keep the best by fitness.
At each step, candidates that satisfy the leg rules get weight
`exp(2 · (base + shape − typePenalty))`:
- `shape = −1.5 · |dist(start, c) − target_i| / radius`, where
  `target_i = 0.55 · radius · sin(π(i+1)/(n+1))` → walk out, peak in the middle, come back (a loop, not a line)
- `typePenalty = 0.6 ·` (spots of the same type already chosen) → variety

`fitness = 10·stops + Σbase + 1.5·typeVariety − loopLength/((n+1)·1 km) − 5·[return too long]`
(completeness dominates, then quality, then shorter walks).

Finally **2-opt**: reverse any sub-sequence that shortens the loop while keeping every hard rule.

### 4. Fallback ladder ("Spot na milein to")
Tried in order; stops at the first full route; otherwise keeps the longest one found.
1. Default radius.
2. Bigger radius: easy 2 → 3 → 5 km, medium 3.5 → 5 km (`expanded_radius`).
   The loop cap still applies, so a bigger radius only helps when spots fit within it.
3. Allow already-visited spots (`allowed_visited_spots`).
4. Min leg 300 → 150 m (`relaxed_min_leg`).
5. Fill the missing stops with photo challenges (`filled_with_challenges`),
   interleaved between real spots. Challenges are bilingual (`hi`/`en`) and carry a
   `verifyLabel` for the photo model. GPS only checks the player stays in range.
   42 challenges (`challenges.ts`, with safety rules for adding more). Never one that repeats
   a spot type already in the hunt; ones in `doneChallengeIds` only when fresh ones run out.

### 5. Output
Stops numbered 1..n, straight-line leg distances, loop length (start → spots → start),
time = `loop / 75 m·min⁻¹ + 5 min per stop`.

## Performance
3,000 candidate spots, hard mode: ~120 ms on a laptop (Node 22). Safe to run on a phone.

## Where it runs
- **MVP:** inside the mobile app (pure TS, no deps). The app fetches spots in a bbox
  from Supabase, runs `generateHunt`, saves the result via an insert.
- **Later:** move to a Supabase Edge Function (bundle with esbuild) so hunts can't be
  tampered with. Check-in verification is server-side from day one anyway.

## Not in the engine (other services)
- **Clue writing:** AI turns `spot.type` + `spot.name` into a Hindi/English riddle + audio.
- **Photo verification:** AI checks the photo shows the spot/challenge label; faces blurred,
  photo deleted after verification.
- **Crowd spots:** challenge photos create `candidate` spots; 2–3 users within 30–50 m
  confirming the same label promote it to `verified` (religious spots need manual approval).
- **School Mode:** no GPS; teacher ticks template spots; AI photo verification only.

## Tuning
All numbers live in `src/config.ts` (`DIFFICULTY`, `ENGINE`). Change them there, then run `npm test`.


## Daily Challenge = objects (owner, 18 Nov 2026)
`ENGINE.dailyObjectsOnly` (TS) / `Engine.dailyObjectsOnly` (Kotlin): in `mode: "daily"` the engine
ignores places and fills every stop with photo challenges, seeded by cell + day, so everyone in a
cell gets the same objects. Solo and Team hunts stay spot-based.
