# LLM gateway (AI server)

The app's AI (riddles, quizzes, translations, photo checks) goes through our own server, so
**no AI key is inside the APK**.

```
phone ──HTTPS──▶ Caddy ──/v1/*──▶ gateway ──text──▶ FreeLLMAPI (model "auto") ──▶ free providers
 (Firebase ID token +                │                      └─ fails ─▶ Gemini
  App Check token)                   └──photo──▶ Gemini only
```

- **Gateway** (`apps/backend/src/llm-gateway/`): checks the Firebase ID token (project, expiry,
  not anonymous) and the App Check token (our Android app id) against Google's public keys,
  limits each player (30 per 10 min, 300 a day; 5000 a day for everyone), accepts only small JSON
  tasks (no streaming, no tools, inline images only) and picks the model itself. Logs hold no
  tokens, prompts or uids (only a 10-character uid hash).
- **Photos** never go to FreeLLMAPI: it can hand a request to any provider, whose data policies differ.
- **Secrets** live only in `/opt/freellmapi/.env` (FreeLLMAPI encryption key) and
  `/opt/freellmapi/gateway.env` (unified key, Gemini key), both mode 600.

## Where it runs

GCP project `gullyhunt-llm-d1id`, VM `freellmapi` (e2-micro, us-central1-a, Always Free tier),
`/opt/freellmapi`. Public URL `https://<ip-with-dashes>.sslip.io/v1`; the app reads it from
`FREELLM_BASE_URL` in `apps/android/.env`. Stopping the VM changes its IP: update the URL and rebuild.

## Update the gateway code

```
scp -i ~/.ssh/gullyhunt_oracle apps/backend/src/llm-gateway/*.ts ubuntu@<ip>:/tmp/
ssh -i ~/.ssh/gullyhunt_oracle ubuntu@<ip> \
  'sudo install -m 644 /tmp/{server,verify,limits,request,checks,eval,firestore,account,overpass,checkin,claude}.ts /opt/freellmapi/gateway/ && cd /opt/freellmapi && sudo docker compose restart gateway'
```

## Which models may write riddles (allowlist)

Text goes only to the models in `FREELLM_MODELS` (gateway.env), in order; an answer from any
other model is refused (the router can quietly fall back), and so are "uncensored"/role-play
variants. Blank = router off (text goes to Gemini). The router needs your own provider keys
(Groq, Cerebras, OpenRouter, … added in the dashboard): its keyless providers allow only a few
requests a minute, too few to test or to play. Before adding or changing a model, run
the test set; it sends the app's own prompts with made-up places (and a made-up fort with
made-up facts, to catch models that invent history) and checks every answer with the app's rules:

```
cd /opt/freellmapi && sudo docker compose exec -T gateway node /app/eval.ts --runs 2
# or a few models: ... node /app/eval.ts --models gemini-3.8-flash,gpt-oss-120b
```

It prints a suggested `FREELLM_MODELS=` line (every run passed, average under 9 s). Put it in
gateway.env and `sudo docker compose up -d gateway`. The app also re-checks every answer; when
some fail, it asks once more with `X-AI-Tier: quality` (Gemini only) before using offline riddles.

## Dashboard (add provider keys, see usage)

```
ssh -i ~/.ssh/gullyhunt_oracle -L 3002:127.0.0.1:3001 ubuntu@<ip>
# then open http://localhost:3002
```

If you regenerate the unified key in the dashboard, put the new one in `gateway.env`
(`FREELLM_KEY`) and `sudo docker compose up -d gateway`.

## Logs

`sudo docker compose logs --tail 50 gateway` (one JSON line per request: status, ms, route).

## Expired hunts (hourly cron)

Every hunt has an end (`hunts.expiresAt`, app `core/HuntTtl.kt`). The Firebase project has no
billing, so instead of a TTL policy / Cloud Function this VM deletes ended hunts every hour
(`apps/backend/src/cleanup/expired-hunts.ts`, no dependencies, Firestore REST).

One-time setup:
1. Firebase project `gullyhunt-app-tspd` → Google Cloud console → IAM & Admin → Service accounts →
   create `hunt-cleanup`, role **Cloud Datastore User** only → Keys → Add key → JSON.
2. Copy the key to the VM as `/opt/freellmapi/hunt-cleanup.json`, owner `1000` (the container's
   `node` user), mode 600. Never commit it or put it in the app.
3. Code + cron:
   ```
   scp -i ~/.ssh/gullyhunt_oracle apps/backend/src/cleanup/expired-hunts.ts ubuntu@<ip>:/tmp/
   ssh -i ~/.ssh/gullyhunt_oracle ubuntu@<ip> 'sudo mkdir -p /opt/freellmapi/cleanup && \
     sudo install -m 644 /tmp/expired-hunts.ts /opt/freellmapi/cleanup/ && \
     echo "7 * * * * root cd /opt/freellmapi && docker compose run --rm cleanup >> /var/log/hunt-cleanup.log 2>&1" | \
     sudo tee /etc/cron.d/hunt-cleanup'
   ```
Check: `tail /var/log/hunt-cleanup.log` (one JSON line per run: `deleted`, `ms`).

## Account deletion and the shared OSM cache (2 Dec 2026)

The gateway also serves `POST /v1/account/delete` (deletes a player's data; needs a sign-in from
the last 10 minutes) and `POST /v1/overpass` (our two OpenStreetMap query shapes only, cached in
`/opt/freellmapi/overpass-cache`, shared by all players in a ~1 km cell). Both use the same
service-account key as the hourly cleanup (`hunt-cleanup.json`, mounted read-only). One-time:
`sudo mkdir -p /opt/freellmapi/overpass-cache && sudo chown 1000:1000 /opt/freellmapi/overpass-cache`.

## Server check-ins (2 Dec 2026)

`POST /v1/checkin` decides a Location check-in at a real place in v2 hunts (team, hunt time,
19:00–06:00 IST, ≤ 100 m with GPS accuracy ≤ 50 m, photo via Gemini) and writes the stop with
`serverChecks.<i>`; firestore.rules pay such stops only with that stamp. `ENFORCE_CURFEW=false` in
gateway.env turns the night rule off for a test server only, never in production.

## Claude (Anthropic) as the last backup (2 Dec 2026)

When the router and Gemini both fail, text and photo tasks go to Claude (`claude.ts`, official
`@anthropic-ai/sdk`, installed once in `gateway/node_modules`; `claude-opus-5-5` unless
`CLAUDE_MODEL` is set; effort `low`; server-side refusal fallback on). Off until a key is set:
add `ANTHROPIC_API_KEY=…` to `/opt/freellmapi/gateway.env` (mode 600), then
`sudo docker compose up -d gateway`; the start-up log shows `"claudeBackup":true`. Set a monthly
spend limit for that key in the Anthropic Console. Never put the key in the app.
SDK install (once, or to upgrade): `sudo docker run --rm -v /opt/freellmapi/gateway:/w -w /w node:24.11.1-alpine3.22 sh -c "npm init -y; npm pkg set type=module; npm install --omit=dev @anthropic-ai/sdk@<version>"`.

## Legal pages (2 Dec 2026)

Caddy also serves the Google Play pages from `/opt/freellmapi/legal` (source: `docs/legal/*.html`):
`/privacy` and `/delete-account` on the sslip host, and on `gullyhunt.jio.center` once its DNS has an
A record to this VM's IP (Caddy then gets the certificate by itself). Update: copy the two files to
`/opt/freellmapi/legal/` (no restart needed). Caddyfile changes: validate first with
`docker run --rm -v <file>:/etc/caddy/Caddyfile:ro caddy:2.8.4 caddy validate --config /etc/caddy/Caddyfile`.
Note: the VM's IP is ephemeral; reserve a static IP before relying on the domain or the app's gateway URL.
