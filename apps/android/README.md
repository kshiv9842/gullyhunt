# GullyHunt Android

Kotlin + Jetpack Compose app, Firebase backend (Auth, Firestore, AI Logic). Started from the
owner's Google AI Studio export; reworked so hunts use **real places** and the safety rules.

## Layout
```
app/           Android app, package com.gullyhunt.app (applicationId still the AI Studio one)
hunt-engine/   Pure Kotlin: Hunt Engine, OSM parsing, play rules (points, hints, geofence),
               offline riddles. No Android, no dependencies, fully unit-tested.
```

## How a hunt is made
1. GPS location (release builds: real GPS only; debug builds may use preset towns).
2. `SpotRepository` fetches spots + hazards from OpenStreetMap (Overpass) within 6 km, plus
   Mappls Nearby places when `MAPPLS_CLIENT_ID` / `MAPPLS_CLIENT_SECRET` are in `.env`
   (debug builds only: a secret in an APK is not safe; release needs a server proxy), plus
   Google Places (New) when `GOOGLE_MAPS_API_KEY` is set (same key powers the hint-3 map).
3. The Hunt Engine filters (private, reported, near highway/railway/water), picks a safe loop
   for the difficulty, and fills gaps with photo challenges. Curfew is checked here.
4. Gemini writes riddles for those spots only (never places or coordinates). If it fails or a
   riddle gives the name away, an offline template riddle is used.

## Play rules
- Clue screen shows the riddle, not the name. Garam-thanda shows distance *bands*.
- Hint 1: text clue. Hint 2: compass direction. Hint 3: the spot on a map. Each costs points.
- Camera: in-app only, unlocks within 100 m with GPS accuracy ≤ 50 m; no hunts 19:00–06:00.
- The photo file is deleted right after it is read into memory.

## Build and test
Needs JDK 17+ and the Android SDK (platform 36.1). Easiest: open this folder in Android Studio.
```
cd hunt-engine && ../gradlew test       # engine tests: JDK 17+, no Android SDK needed
./gradlew :app:assembleDebug            # app: open this folder in Android Studio
```
`debug.keystore` is not in the repo. For a local debug build, either create one
(`keytool -genkey -v -keystore debug.keystore -storepass android -alias androiddebugkey -keypass android -keyalg RSA -validity 10000 -dname "CN=Android Debug"`)
in this folder, or temporarily remove `signingConfig = signingConfigs.getByName("debugConfig")`
from `app/build.gradle.kts` (the AI Studio export notes say the same).

## Known gaps (not safe for public launch yet)
- Photo checks and scoring run on the phone; they must move to a Cloud Function (face blur,
  delete photo server-side, clients can't write points). See docs/ROADMAP.md, Phase 2.
- OSM is thin in villages (test area: 38 places, 2–3 usable per hunt); Mappls fixes that once
  credentials are added, but release builds need a proxy first.
- Never tested on a real phone yet. Google Sign-In needs the AI Studio signing key (its SHA-1 is
  in google-services.json); a locally generated debug.keystore builds but cannot sign in.

## Firestore rules
`firestore.rules` guards the points ledger, feed, crews and civic answers; `firestore.test.js`
tests it on the emulator (synthetic data only):

```
npm i -g firebase-tools   # or use npx
NODE_PATH=<dir with @firebase/rules-unit-testing + firebase> \
  firebase emulators:exec --only firestore --project demo-gullyhunt "node --test firestore.test.js"
```

Deploy rules + indexes (owner, after `firebase login`):
`firebase deploy --only firestore --project gullyhunt-app-tspd`.
Older APKs can no longer write points after this deploy (they set totals without a ledger line).
