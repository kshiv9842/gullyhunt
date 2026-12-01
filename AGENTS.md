# AGENTS.md: instructions for coding agents

You are building **GullyHunt**, a real-life treasure hunt app (Android-first, Hindi + English).
Read these before writing code:
1. `docs/PRODUCT.md`: what we are building and the must-have safety/legal rules
2. `docs/HUNT_ENGINE.md`: how hunts are generated
3. `docs/ROADMAP.md`: the task list; work top to bottom, tick boxes when acceptance checks pass

## Repo layout
```
apps/android/                 THE APP: Kotlin + Jetpack Compose, Firebase (Auth, Firestore, AI Logic)
apps/android/hunt-engine/     Pure Kotlin Hunt Engine + OSM parsing + play rules (no Android, no deps)
packages/hunt-engine/         TypeScript engine: reference implementation, used by backend scripts
apps/backend/                 Node scripts: OSM fetch/review, Mappls compare, spot-review logic
docs/                         Product spec, engine design, roadmap
```

## Commands
```
cd apps/android/hunt-engine && ../gradlew test          # Kotlin engine tests (JDK 17+, no Android SDK)
cd apps/android && ./gradlew :app:assembleDebug         # app (needs Android SDK / Android Studio)
cd packages/hunt-engine && npm install && npm test     # TS engine tests
npm run typecheck                                       # strict TS
```

## Decisions already made (ask the human before changing)
- Stack (owner's decision, 17 Nov 2026, replaces Expo + Supabase): native Android, Kotlin +
  Jetpack Compose, Firebase (Auth, Firestore, AI Logic / Gemini). Started from the owner's
  AI Studio export.
- Spot data: OpenStreetMap today. Owner wants Mappls (far more village places); it plugs into
  `SpotRepository` once Mappls OAuth access gives coordinates. Hazards always come from OSM.
- Hunt Engine is the single source of truth for picking spots. The app uses the Kotlin engine
  (`apps/android/hunt-engine`). Change rules in its `Config.kt` **and** in the TS
  `packages/hunt-engine/src/config.ts`; `ParityTest` fails if the two drift.
- No secrets in any APK (owner, 24 Nov 2026). AI calls go to our AI server
  (`apps/backend/src/llm-gateway`, deploy in `apps/backend/deploy/llm-gateway`): it checks the
  Firebase ID token + App Check, rate-limits, and holds the FreeLLMAPI, Gemini and Anthropic keys.
  Photos go to Gemini; Claude (Anthropic, `claude.ts`) is the last backup for text and photos when
  the router and Gemini both fail, only if ANTHROPIC_API_KEY is set on the server (owner, 2 Dec 2026). The app's `.env` holds only public values (Maps key restricted to the app, the
  server URL). Test phones register their own App Check debug secret (Profile > Tester ID).
  Only models that pass the test set (`apps/backend/src/llm-gateway/eval.ts`) may write text
  (`FREELLM_MODELS`; blank = router off, Gemini only). Every AI answer is checked in the app
  (name not given away, Devanagari Hindi, famous-place numbers only from Wikipedia facts); a
  failed answer gets one "quality" retry (Gemini), then offline riddles. Prompt changes go in
  `AiHuntRepository.kt` **and** `checks.ts`.
- The AI never picks places or coordinates. It only writes riddles for engine-picked spots
  (offline template riddles as fallback) and checks photos.
- MVP is 18+ only. School Mode kids never get accounts.
- Free to play. **Points never convert to money, coins or anything redeemable for cash.**
- No hunts 19:00–06:00 local time. TEMPORARY (owner, 17 Nov 2026): debug/test builds skip it
  (`CURFEW_ENABLED=false` in the debug buildType); release builds always enforce it.
- Photos: in-app camera only, verify server-side, store only the result, delete the photo, blur faces.
- Photo check is layered (`play/Verify.kt`): on the phone (ML Kit labels, colour share, dark/blank,
  re-used photo via dHash, fake-GPS block), then the AI. **No build accepts a photo blindly**: without
  the AI only a clear on-phone match passes; anything unsure waits in the queue for the AI.
- Photo feed (owner, 19 Nov 2026, idea taken from the MARK brief): a player may *choose* to share a
  check-in photo. Faces are pixelated on the phone first (ML Kit; no post if detection fails),
  captions lose phone/email/links, posts show district/state only (never the spot or coordinates).
  Every other check-in photo is still deleted. 3 reports hide a post; admins (`admins/{uid}`)
  restore or remove; removal takes the points back.
- Ghar Mode (owner, 20 Nov 2026): find everyday things inside your own home (`play/Home.kt`).
  The 19:00–06:00 rule is for outdoor play only, so Ghar Mode runs at any hour. A home photo may
  go to the feed only with the player's explicit consent, asked again for every photo (rules
  require `consentAt`). Worth less (25/stop, 30/round, 2 scored rounds a day).
- Stops open in any order (owner, 29 Nov 2026): in every build a player can open and solve any
  stop of their hunt, so nobody gets stuck on one riddle (`UNLOCK_ALL_STOPS=true` in debug and
  release). Each stop still needs its own geofence + photo check (or Aas Pass answer).
- Time-bound hunts (owner, 30 Nov 2026; `core/HuntTtl.kt`): every hunt has `expiresAt`. Solo
  (walking) 12 h, Solo Aas Pass 24 h, Team / Daily 24 h, Ghar Mode 12 h, Friend 7 days. After it,
  nothing can be played or joined (rules: `huntOpen()`, max 24 h / 7 d at create). The creator's
  app deletes the hunt 24 h after its end (time to claim points); finished place / challenge ids
  stay in the private `users/{uid}/history/places` so new hunts still bring new places. Firestore's
  TTL policy (fieldOverride `hunts.expiresAt` ttl in firestore.indexes.json) needs billing (Blaze):
  add it back then. Hunts from older apps get an end time from their creator's app.
- Success / failure toasts (owner, 30 Nov 2026): `UiText.success` / `UiText.failure` show a green ✓
  or red toast (`NoticeToast.kt`); every user action that changes something gets one.
- Server check-ins (owner, 2 Dec 2026; `llm-gateway/checkin.ts`, app `ServerCheckin`): hunts made by
  the app carry `v: 2`; a real place solved on the Location route is decided by our server (team,
  hunt time, 19:00–06:00 IST, ≤ 100 m, photo via Gemini), which writes the stop and
  `serverChecks.<i>`. firestore.rules pay those stops only with that stamp (the app can't write it).
  Still on the phone: the GPS position (fake GPS blocked on the phone) and the Aas Pass route.
- Account deletion (Play rule; owner, 2 Dec 2026): Profile → "Delete my account" → Google sign-in again
  → server `POST /v1/account/delete` (service account) deletes all the player's data → the app deletes
  the Firebase sign-in and wipes the phone. Web page: docs/legal/delete-account.html. Privacy policy:
  docs/legal/privacy.html (URLs in .env: PRIVACY_POLICY_URL, ACCOUNT_DELETE_URL). Contact
  gullyhunt.support@gmail.com. Keep both pages true when data handling changes.
- Shared OSM cache (owner, 2 Dec 2026): the app asks our server first (`POST /v1/overpass`, only our two
  query shapes, centre snapped to a ~1 km grid), then the public Overpass servers.
- Crash reports: Firebase Crashlytics, no user id or personal data.
- Family hunt: one adult's phone, passed around; hiding-spot photos stay on the phone and are
  deleted when the hunt ends or after 7 days. No points, no accounts for family members.
- Friend hunt (owner approved the idea, 20 Nov 2026): a player picks 3–5 stops for a friend,
  but ONLY from `friendCandidates` (the engine's safety filter, 1.5 km); riddles that name the
  place are refused. The creator never earns points from it (rules check `creatorUid`).
- Stamps ("Mera Gaon", `play/Stamps.kt`): one per kind of place, the main reason to come back.
- Empire / "Mera Rajya" (owner, 20 Nov 2026; `play/Empire.kt`): raise a flag ("dhwaj") on a nearby
  place by being within 100 m and passing the same layered photo check. Only places the engine's
  safety filter accepts; **never** on religious places, schools, hand pumps, wells or ponds (shown
  locked). Outdoor rule 19:00–06:00 applies (no claims at night). The day starts 06:00 IST.
  - Difficulty (owner, 20 Nov 2026) sets the radius and the crown: Easy 500 m → Nayak, Medium 1 km →
    Raja/Rani, Hard 2 km → Maharaja, Expand 5 km (Hard + 3 km) → Samrat. A land keeps the difficulty
    it was won in (`lands/{id}.difficulty`, same on the claim record). Old records without it = Easy.
  - Ranks are computed from the player's own records, not stored (existing players get them
    automatically): Baaghi = first flag; Struggler = won back a land that was yours before; Malik =
    a flag still yours at 19:00 (capital); crown = a capital + 2 more lands of that difficulty, all
    held now. Chapters stay; a crown goes when its lands go. Cosmetic only: no points.
  - No daily cap (owner, 20 Nov 2026). Every claim has its own private record
    `users/{uid}/flags/{landId}_{claims}`, written in the same batch as the land; a 4 h shield
    after every claim (rules check `claimedAt + 4h`).
  - Others see only a colour, never a name or uid (`lands/{id}.ownerTag` is a random tag kept in
    the player's private `users/{uid}/empire/me`). No violence words: "dhwaj", "kavach", "raj tilak".
  - Hunts build the empire (owner, 20 Nov 2026): a Location-route check-in at an open place also
    raises the player's flag there, in the hunt's difficulty, under the same land rules (closed
    places, 4 h shield, night). Online only. Aas Pass never raises a flag.
  - Agreed but NOT built yet: team colour with the member's name on each land (inside the team
    only), team changes carrying rank, global + local (current-location) leaderboards, weekly taj.
- Dual-route hunt, "Aas Pass" route (owner, 20 Nov 2026; `play/AasPass.kt`): in Solo and Team
  hunts each player chooses, once, to go to the places (Location) or to solve the same stops from
  home (Aas Pass): the stop's own riddle with 4 choices, so the riddle always fits the answer.
  Easy asks "what kind of place is this?" (answer = the stop's kind); Medium and harder ask "which
  nearby place is this?", each name shown with its kind (same-kind decoys → the answer's first
  letters are shown). A townhall / government office is a panchayat bhawan only if unnamed or
  named like one (`looksLikePanchayat`); otherwise it's "other". Sacred places,
  schools, water points and photo challenges are never a target from home: they get a generic
  "what kind of place?" riddle; no location (or no places) = generic riddles only (`kind: "QUIZ"`).
  A wrong pick removes one wrong choice and costs what a hint costs. Aas Pass runs at any hour (no
  going out), needs no GPS or camera, and gives no Empire flag and no stamp. Members choose for
  themselves (`hunts/{id}.routes.{uid}`, set once, rules refuse a change). Team points as before:
  a stop done by any member (either route) is earned by every member. Stops: Easy 4 /
  Medium 6 / Hard 8 / Expand 10.
- Gaon Quiz (owner, 21 Nov 2026; `play/AasPass.kt`): not a separate game; question kinds inside
  Aas Pass (Medium and harder mix them in) and Friend hunts ("Ghar se Gaon Quiz": the creator picks
  places, questions are made automatically, stops are `kind: "QUIZ"`). Only about how real places
  sit around each other (nearest place, direction), never about people or owners. Fair by
  construction: decoys clearly farther (≥ ×1.5 and +150 m), directions ≥ 90° off, nothing under 150 m.
- Friend quiz from home (owner, 21 Nov 2026; `play/FriendQuiz.kt`): a friend hunt can be built from
  the friend's area (typed name, e.g. "Rawatpur, Kanpur", geocoded on the phone), from desi paheliyan,
  or from places near the creator (the old walking flow). 5–8 questions. Area quiz: famous places come
  from Wikipedia's "articles near here" (fast; Overpass sights only as a back-up), ranked by article
  length; stations, localities, constituencies, schools, hospitals, religious places, events (battles,
  bombings) and pages without a description are dropped. The AI only writes riddles (history, what the
  place is known for; never recent news, people, religion, politics), offline template otherwise.
  Too few questions → the creator adds paheliyan or "about me" questions about themselves (they mark
  the true answer; no address/phone). Recent incidents are deliberately not used.
- Backup riddles, always fresh (owner, 21 Nov 2026; `play/FriendQuiz.kt`, `play/Home.kt`): theme packs
  Desi / Student / Office / Gaming / Masti (Masti = light fun about yourself; no roasting, no memes).
  Used when a question can't come from a real place: Aas Pass generic stops, friend quiz "+ Paheli",
  and Ghar Mode finds read as riddles (`HOME_RIDDLES`, the plain "find …" becomes the hint). Location
  stops and Empire lands stay place riddles. Fresh: `PaheliMemory` keeps the ids a player has seen
  (on the phone only); `pickFresh` skips them while unseen ones are left. The AI writes new pack
  riddles when it answers (`writePaheliyan`, checked: 4 distinct choices, answer not in the riddle).
- Hunt difficulty and points (owner, 20 Nov 2026): Expand = Hard + 3 km (8 km area, 10 stops,
  loop up to 14 km; rules allow 15 km) in both engines. A real place is worth Easy 50 / Medium 75 /
  Hard 100 / Expand 150 on both routes (`spotPointsFor`); challenges stay 50; hunts made before
  this keep 100. The hunt stores its `difficulty`, so hints are priced from it. Trust: like the Location route today, completion is written by the phone
  (no Cloud Functions yet), so answers aren't secret from a modified app.
- Award moment (owner, 20 Nov 2026; six styles since 1 Dec 2026): every award gets one of six desi
  tunes (`play/Fanfare.kt` `FanfareTune`: dhol-nagada, shehnai, temple bell, bansuri, tabla tihai,
  ghungroo; made from maths, no sound files), each with its own entrance + backdrop
  (`RoyalAward.kt` `awardEntrance` / `AwardParticles`). Unheard tunes come first (a 6-tune collection,
  "New tune: … (3/6)"), never the last two again (`nextTune`, `core/AwardTunes.kt`). A check-in uses the full screen; other
  awards a small card. Sound can be turned off in Profile (`FanfarePlayer`).
- App language (Hindi/English) is chosen after sign-in and applies to every screen (`AppLanguage`).
- Points ledger: every award is one `users/{uid}/ledger/{id}` line with a fixed id
  (`play/Rewards.kt` `LedgerIds`); firestore.rules only let the total move together with a new line,
  so nothing is paid twice. Point values live in `PlayRules` / `Rewards` **and** firestore.rules.
- Hindi is the default language; every user-facing string goes through i18n (hi + en).

## Code rules
- TypeScript strict everywhere; no `any` without a comment saying why. Kotlin: warnings are
  errors in the engine module.
- Every engine change needs a test (`apps/android/hunt-engine/src/test`, and the TS one).
- User-facing Android text goes in `res/values/strings.xml` (Hindi, default) and
  `res/values-en/strings.xml`; from a ViewModel use `UiText`.
- Keep functions pure where possible; inject `now` and `rng`/`seed` for testability.
- Never commit secrets. Use `.env` (gitignored) and `.env.example`.
- Never use real people's data in fixtures. Test data is synthetic.

## When unsure
Prefer the safer option for players (distance, time of day, privacy) and note it in the PR.
