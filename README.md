# GullyHunt

**Apni gali ka khazana.** A real-life treasure hunt app: log in and get an auto-generated
hunt within 2–5 km, walk to real places, solve riddles, check in with a photo.

One repo, separate parts: the **app (frontend)**, the **server (backend)** and the shared
**Hunt Engine**.

| Path | What |
| --- | --- |
| `apps/android` | **Frontend:** the Android app (Kotlin, Jetpack Compose, Firebase Auth + Firestore) |
| `apps/android/hunt-engine` | Hunt Engine, OSM parsing and play rules (pure Kotlin, used by the app) |
| `apps/backend` | **Backend:** AI server / gateway (`src/llm-gateway`: auth + App Check, AI riddles and photo checks, server check-ins, account deletion, OSM cache), hourly cleanup, OSM tools; deploy files in `deploy/llm-gateway` |
| `apps/android/firestore.rules` | Firestore security rules (+ emulator tests in `firestore.test.js`) |
| `packages/hunt-engine` | Hunt Engine reference implementation (TypeScript, kept in parity with the Kotlin one) |
| `docs/` | Product spec, engine design, roadmap, legal pages (`docs/legal`), Play Store images (`docs/store`) |

## Setup

Secrets and per-developer files are **not** in this repo:
- `apps/android/.env`: copy `apps/android/.env.example` and fill in public values (Maps key, server URL).
- `apps/android/app/google-services.json`: download from the Firebase console (Project settings → Android app `com.gullyhunt.app`).
- Server secrets live only on the server (`/opt/freellmapi/gateway.env`, see `apps/backend/deploy/llm-gateway/gateway.env.example`).

```
cd apps/android/hunt-engine && ../gradlew test     # Kotlin engine tests (JDK 17+)
cd apps/android && ./gradlew :app:assembleDebug    # Android app (Android SDK)
cd apps/backend && npm install && npm test         # backend (gateway) tests
npm install && npm test                            # TypeScript Hunt Engine tests
```

## For coding agents
Start with `AGENTS.md` (Claude Code also reads `CLAUDE.md`, which points there),
then pick the next unchecked task in `docs/ROADMAP.md`.
