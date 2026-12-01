/**
 * GullyHunt LLM gateway: the only public door to the AI on our server.
 *
 * The app sends its Firebase ID token (Authorization: Bearer) and App Check token
 * (X-Firebase-AppCheck). Both are checked against Google's public keys; then
 *   - text tasks go to the FreeLLMAPI router (model "auto"), then Gemini if that fails;
 *   - photos go to Gemini only (FreeLLMAPI may hand them to providers with other data policies).
 * The router's unified key and the Gemini key live only in this process's environment.
 *
 * Run: node src/llm-gateway/server.ts (Node 24: TypeScript types are stripped natively).
 * No dependencies. Logs carry no tokens, prompts or uids (only a short uid hash).
 */
import { createHash, createPublicKey, X509Certificate, type KeyObject } from 'node:crypto';
import { createServer, type IncomingMessage, type ServerResponse } from 'node:http';
import { DEFAULT_LIMITS, Limiter } from './limits.ts';
import { answerText, cleanRequest, MAX_BODY_BYTES, upstreamBody, type CleanRequest } from './request.ts';
import { checkAppCheck, checkIdToken, verifyRs256, type KeyLookup } from './verify.ts';
import { sameModel } from './checks.ts';
import { deleteAccount } from './account.ts';
import { Firestore } from './firestore.ts';
import { checkQuery, OverpassCache } from './overpass.ts';
import { checkCheckin, completionWrite, parseInput, photoPrompt, readVerdict } from './checkin.ts';
import { CLAUDE_DEFAULT_MODEL, ClaudeBackup } from './claude.ts';

function env(name: string, fallback?: string): string {
  const v = process.env[name]?.trim() || fallback;
  if (!v) {
    console.error(`missing env ${name}`);
    process.exit(1);
  }
  return v;
}

const PORT = Number(env('PORT', '8080'));
const PROJECT_ID = env('FIREBASE_PROJECT_ID');
const PROJECT_NUMBER = env('FIREBASE_PROJECT_NUMBER');
const APP_IDS = env('FIREBASE_APP_IDS').split(',').map((s) => s.trim()).filter(Boolean);
const REQUIRE_APP_CHECK = env('REQUIRE_APP_CHECK', 'true') === 'true';
const FREELLM_URL = env('FREELLM_URL', 'http://freellmapi:3001/v1').replace(/\/$/, '');
const FREELLM_KEY = env('FREELLM_KEY');
const GEMINI_KEY = process.env.GEMINI_API_KEY?.trim() ?? '';
const GEMINI_URL = 'https://generativelanguage.googleapis.com/v1beta/openai/chat/completions';
const GEMINI_MODELS = env('GEMINI_MODELS', 'gemini-flash-latest,gemini-flash-lite-latest').split(',').map((s) => s.trim());
/**
 * Text models the router may use, best first (models that passed eval.ts). An answer from any
 * other model is refused: the router can quietly fall back to another provider, and only tested
 * models may write riddles. Blank = router off (text goes to Gemini). "auto" = the router's own
 * pick among its ~300 models (some unsuitable for a family game): only on purpose.
 */
const FREELLM_MODELS = (process.env.FREELLM_MODELS ?? '').split(',').map((s) => s.trim()).filter(Boolean);

/**
 * Service account for server-side writes (account deletion, check-ins): only "Cloud Datastore
 * User". Missing = those endpoints answer 503; the AI part still works.
 */
const FIRESTORE = Firestore.fromFile(process.env.SA_KEY_FILE?.trim() || '/run/secrets/hunt-cleanup.json', PROJECT_ID);
/** Shared OpenStreetMap cache (writable volume). */
const OVERPASS = new OverpassCache(process.env.OVERPASS_CACHE_DIR?.trim() || '/cache/overpass');
setInterval(() => OVERPASS.sweep(Date.now()), 6 * 3600_000).unref();
/** Deleting an account needs a sign-in this recent (the app asks Google again first). */
const RECENT_SIGN_IN_SEC = 10 * 60;
const ROUTES = new Set(['/v1/chat/completions', '/v1/account/delete', '/v1/overpass', '/v1/checkin']);
/** 19:00–06:00 IST for server check-ins. Only a test server may turn it off. */
const ENFORCE_CURFEW = (process.env.ENFORCE_CURFEW ?? 'true') !== 'false';

/**
 * Claude (Anthropic): the last backup when the router and Gemini both fail (owner, 2 Dec 2026).
 * Off unless ANTHROPIC_API_KEY is set here. Leaves this much of a budget for itself.
 */
const CLAUDE = process.env.ANTHROPIC_API_KEY?.trim()
  ? new ClaudeBackup(process.env.ANTHROPIC_API_KEY.trim(), process.env.CLAUDE_MODEL?.trim() || CLAUDE_DEFAULT_MODEL)
  : null;
const CLAUDE_RESERVE_MS = 12_000;

/** Time budgets (the app gives a hunt's riddles 22 s in all, a photo 40 s). */
const TEXT_BUDGET_MS = 20_000;
const PHOTO_BUDGET_MS = 37_000;
const FREELLM_SHARE_MS = 10_000;
const GEMINI_PER_MODEL_MS = 15_000;

// ---- Google public keys (cached as long as Google says) ----

interface KeySet {
  keys: Map<string, KeyObject>;
  until: number;
}

function maxAgeMs(res: Response, fallbackMs: number): number {
  const m = /max-age=(\d+)/.exec(res.headers.get('cache-control') ?? '');
  return m?.[1] ? Number(m[1]) * 1000 : fallbackMs;
}

async function fetchIdKeys(): Promise<KeySet> {
  const res = await fetch('https://www.googleapis.com/robot/v1/metadata/x509/securetoken@system.gserviceaccount.com');
  if (!res.ok) throw new Error(`id keys HTTP ${res.status}`);
  const json = (await res.json()) as Record<string, string>;
  const keys = new Map<string, KeyObject>();
  for (const [kid, pem] of Object.entries(json)) keys.set(kid, new X509Certificate(pem).publicKey);
  return { keys, until: Date.now() + maxAgeMs(res, 3600_000) };
}

async function fetchAppCheckKeys(): Promise<KeySet> {
  const res = await fetch('https://firebaseappcheck.googleapis.com/v1/jwks');
  if (!res.ok) throw new Error(`app check keys HTTP ${res.status}`);
  const json = (await res.json()) as { keys?: Array<Record<string, unknown>> };
  const keys = new Map<string, KeyObject>();
  for (const jwk of json.keys ?? []) {
    if (typeof jwk.kid === 'string') keys.set(jwk.kid, createPublicKey({ key: jwk as import('node:crypto').JsonWebKey, format: 'jwk' }));
  }
  // Firebase asks for at most 6 hours of caching.
  return { keys, until: Date.now() + Math.min(maxAgeMs(res, 6 * 3600_000), 6 * 3600_000) };
}

function cached(load: () => Promise<KeySet>): () => Promise<KeyLookup> {
  let current: KeySet | null = null;
  let pending: Promise<KeySet> | null = null;
  return async () => {
    if (!current || Date.now() >= current.until) {
      pending ??= load().finally(() => {
        pending = null;
      });
      try {
        current = await pending;
      } catch (e) {
        // Keep using the old keys for a while if Google is briefly unreachable.
        if (!current) throw e;
        console.warn(JSON.stringify({ msg: 'key refresh failed', error: String(e) }));
      }
    }
    const set = current;
    return (kid) => set.keys.get(kid);
  };
}

const idKeys = cached(fetchIdKeys);
const appCheckKeys = cached(fetchAppCheckKeys);

// ---- Upstream calls ----

class UpstreamError extends Error {}

interface Answer {
  text: string;
  /** The model that really answered (as the upstream reports it). */
  model: string;
}

async function postJson(url: string, key: string, body: unknown, timeoutMs: number): Promise<Answer> {
  const res = await fetch(url, {
    method: 'POST',
    headers: { authorization: `Bearer ${key}`, 'content-type': 'application/json' },
    body: JSON.stringify(body),
    signal: AbortSignal.timeout(Math.max(1000, timeoutMs)),
  });
  const text = await res.text();
  if (!res.ok) throw new UpstreamError(`HTTP ${res.status}`);
  let json: unknown;
  try {
    json = JSON.parse(text);
  } catch {
    throw new UpstreamError('not JSON');
  }
  const answer = answerText(json);
  if (!answer) throw new UpstreamError('empty answer');
  const model = typeof (json as { model?: unknown }).model === 'string' ? (json as { model: string }).model : 'unknown';
  return { text: answer, model };
}

/** Models that just timed out or were overloaded go last until then (one slow model can't eat every budget). */
const restingUntil = new Map<string, number>();
const REST_MS = 10 * 60_000;

async function viaGemini(r: CleanRequest, deadline: number): Promise<{ text: string; route: string }> {
  if (!GEMINI_KEY) throw new UpstreamError('no Gemini key');
  let last: unknown = null;
  const now = Date.now();
  const order = [...GEMINI_MODELS].sort((a, b) => Number((restingUntil.get(a) ?? 0) > now) - Number((restingUntil.get(b) ?? 0) > now));
  for (const model of order) {
    const left = deadline - Date.now();
    if (left < 2000) break;
    try {
      const a = await postJson(GEMINI_URL, GEMINI_KEY, upstreamBody(r, model), Math.min(left, GEMINI_PER_MODEL_MS));
      restingUntil.delete(model);
      return { text: a.text, route: `gemini:${model}` };
    } catch (e) {
      // Timeout, overload (5xx) or quota (429): try the others first for a while.
      restingUntil.set(model, Date.now() + REST_MS);
      last = e;
    }
  }
  throw last instanceof Error ? last : new UpstreamError('Gemini: no time left');
}

/** The free router: the tested models in order (or "auto"), within its share of the time. */
async function viaRouter(r: CleanRequest, deadline: number): Promise<{ text: string; route: string }> {
  const url = `${FREELLM_URL}/chat/completions`;
  if (FREELLM_MODELS.length === 0) throw new UpstreamError('router off (no tested models)');
  if (FREELLM_MODELS.length === 1 && FREELLM_MODELS[0] === 'auto') {
    const a = await postJson(url, FREELLM_KEY, upstreamBody(r, 'auto'), deadline - Date.now());
    return { text: a.text, route: `freellm:${a.model}` };
  }
  let last: unknown = null;
  for (const model of FREELLM_MODELS) {
    const left = deadline - Date.now();
    if (left < 2000) break;
    try {
      const a = await postJson(url, FREELLM_KEY, upstreamBody(r, model), left);
      if (!sameModel(model, a.model)) throw new UpstreamError(`untested model ${a.model}`);
      return { text: a.text, route: `freellm:${a.model}` };
    } catch (e) {
      last = e;
    }
  }
  throw last instanceof Error ? last : new UpstreamError('router: no time left');
}

/**
 * quality = the app's second try after an answer failed its checks: best model only.
 * Order: router (text) → Gemini → Claude (last backup, when its key is set). With Claude on,
 * Gemini stops early enough to leave Claude [CLAUDE_RESERVE_MS] of the budget.
 */
async function answer(r: CleanRequest, quality: boolean): Promise<{ text: string; route: string }> {
  const start = Date.now();
  const budget = start + (r.hasImage ? PHOTO_BUDGET_MS : TEXT_BUDGET_MS);
  const geminiUntil = CLAUDE ? budget - CLAUDE_RESERVE_MS : budget;
  const lastResort = async (e: unknown): Promise<{ text: string; route: string }> => {
    if (!CLAUDE) throw e;
    return CLAUDE.answer(r, budget - Date.now());
  };
  if (r.hasImage || quality) {
    try { return await viaGemini(r, geminiUntil); } catch (e) { return lastResort(e); }
  }
  try {
    return await viaRouter(r, start + FREELLM_SHARE_MS);
  } catch {
    try { return await viaGemini(r, geminiUntil); } catch (e) { return lastResort(e); }
  }
}

// ---- HTTP ----

const limiter = new Limiter(DEFAULT_LIMITS);
setInterval(() => limiter.sweep(Date.now()), 10 * 60_000).unref();

function send(res: ServerResponse, status: number, body: unknown, extra: Record<string, string> = {}): void {
  res.writeHead(status, {
    'content-type': 'application/json; charset=utf-8',
    'cache-control': 'no-store',
    'x-content-type-options': 'nosniff',
    ...extra,
  });
  res.end(JSON.stringify(body));
}

const fail = (message: string) => ({ error: { message } });

async function readBody(req: IncomingMessage): Promise<Buffer | null> {
  const chunks: Buffer[] = [];
  let size = 0;
  for await (const chunk of req) {
    const b = chunk as Buffer;
    size += b.length;
    if (size > MAX_BODY_BYTES) return null;
    chunks.push(b);
  }
  return Buffer.concat(chunks);
}

/**
 * The caller's address. Only Caddy reaches the gateway (127.0.0.1), and Caddy appends the real
 * client address as the last X-Forwarded-For entry, so earlier (client-sent) entries are ignored.
 */
function clientIp(req: IncomingMessage): string {
  const xff = String(req.headers['x-forwarded-for'] ?? '');
  const last = xff.split(',').map((x) => x.trim()).filter(Boolean).pop();
  return last ?? req.socket.remoteAddress ?? '';
}

function bearer(req: IncomingMessage): string {
  const h = req.headers.authorization ?? '';
  return h.startsWith('Bearer ') ? h.slice(7).trim() : '';
}

async function handle(req: IncomingMessage, res: ServerResponse): Promise<void> {
  const started = Date.now();
  const log = (fields: Record<string, unknown>) =>
    console.log(JSON.stringify({ t: new Date().toISOString(), ms: Date.now() - started, ...fields }));

  if (req.method === 'GET' && req.url === '/healthz') return send(res, 200, { ok: true });
  if (req.method !== 'POST' || !ROUTES.has(req.url ?? '')) return send(res, 404, fail('not found'));

  // At most 10 requests a second from one address, before any token work (owner, 30 Nov 2026).
  const ipWait = limiter.hitIp(clientIp(req), Date.now());
  if (ipWait !== null) {
    log({ status: 429, why: 'ip' });
    return send(res, 429, fail('too many requests'), { 'retry-after': String(ipWait) });
  }

  const nowSec = Math.floor(Date.now() / 1000);
  const idClaims = verifyRs256(bearer(req), await idKeys());
  const uid = idClaims ? checkIdToken(idClaims, PROJECT_ID, nowSec) : null;
  if (!uid) {
    log({ status: 401, why: 'id' });
    return send(res, 401, fail('sign in again'));
  }
  const who = createHash('sha256').update(uid).digest('hex').slice(0, 10);
  if (REQUIRE_APP_CHECK) {
    const ac = String(req.headers['x-firebase-appcheck'] ?? '');
    const acClaims = verifyRs256(ac, await appCheckKeys());
    if (!acClaims || !checkAppCheck(acClaims, PROJECT_NUMBER, APP_IDS, nowSec)) {
      log({ status: 401, why: 'appcheck', who });
      return send(res, 401, fail('app not verified'));
    }
  }

  const wait = limiter.hit(uid, Date.now());
  if (wait !== null) {
    log({ status: 429, who });
    return send(res, 429, fail('too many requests'), { 'retry-after': String(wait) });
  }

  // ---- Account deletion (Play rule): everything about this player, then the app drops the sign-in.
  if (req.url === '/v1/account/delete') {
    if (!FIRESTORE) return send(res, 503, fail('not available'));
    const authTime = Number((idClaims as Record<string, unknown>).auth_time ?? 0);
    if (!authTime || nowSec - authTime > RECENT_SIGN_IN_SEC) {
      log({ status: 403, who, route: 'account', why: 'stale sign-in' });
      return send(res, 403, fail('sign in again'));
    }
    try {
      const counts = await deleteAccount(FIRESTORE, uid);
      log({ status: 200, who, route: 'account', ...counts });
      return send(res, 200, { ok: true, ...counts });
    } catch (e) {
      log({ status: 502, who, route: 'account', why: e instanceof Error ? e.message : 'error' });
      return send(res, 502, fail('could not delete, try again'));
    }
  }

  const body = await readBody(req);
  if (!body) return send(res, 413, fail('too large'));

  // ---- Shared OpenStreetMap cache: our own two query shapes only.
  if (req.url === '/v1/overpass') {
    let q = '';
    try { q = String((JSON.parse(body.toString('utf8')) as { query?: unknown }).query ?? ''); } catch { /* bad JSON */ }
    const kind = checkQuery(q);
    if (!kind) {
      log({ status: 400, who, route: 'overpass', why: 'query shape' });
      return send(res, 400, fail('query not allowed'));
    }
    const out = await OVERPASS.get(q, kind);
    if (!out) {
      log({ status: 504, who, route: 'overpass', kind });
      return send(res, 504, fail('map servers busy'));
    }
    log({ status: 200, who, route: 'overpass', kind, cached: out.cached, bytes: out.body.length });
    res.writeHead(200, { 'content-type': 'application/json; charset=utf-8', 'cache-control': 'no-store', 'x-content-type-options': 'nosniff' });
    res.end(out.body);
    return;
  }

  // ---- Server check-in at a real place: rules first, then the photo, then the write.
  if (req.url === '/v1/checkin') {
    if (!FIRESTORE) return send(res, 503, fail('not available'));
    let rawIn: Record<string, unknown> = {};
    try { rawIn = JSON.parse(body.toString('utf8')) as Record<string, unknown>; } catch { /* bad JSON */ }
    const now = Date.now();
    const input = parseInput(rawIn, now);
    const jpeg = typeof rawIn.jpeg === 'string' ? rawIn.jpeg : '';
    if (!input || jpeg.length < 1000 || jpeg.length > 3_000_000 || !/^[A-Za-z0-9+/=]+$/.test(jpeg)) {
      return send(res, 400, fail('bad check-in'));
    }
    try {
      const hunt = await FIRESTORE.get(`hunts/${input.huntId}`);
      if (!hunt) return send(res, 404, fail('no hunt'));
      const verdictIn = checkCheckin(hunt, uid, input, now, ENFORCE_CURFEW);
      if (!verdictIn.ok) {
        log({ status: 200, who, route: 'checkin', ok: false, why: verdictIn.why });
        return send(res, 200, { verified: false, why: verdictIn.why });
      }
      const ask = cleanRequest({
        model: 'auto', temperature: 0.2, response_format: { type: 'json_object' },
        messages: [{ role: 'user', content: [
          { type: 'text', text: photoPrompt(verdictIn.stop.expected) },
          { type: 'image_url', image_url: { url: `data:image/jpeg;base64,${jpeg}` } },
        ] }],
      });
      if (typeof ask === 'string') return send(res, 400, fail(ask));
      const ai = readVerdict((await answer(ask, false)).text);
      if (!ai.verified) {
        log({ status: 200, who, route: 'checkin', ok: false, why: 'photo', confidence: ai.confidence });
        return send(res, 200, { ...ai, verified: false, why: 'photo' });
      }
      const feedback = `${ai.feedbackHi} / ${ai.feedbackEn} (${ai.confidence}%)`;
      const { write, points } = completionWrite(hunt, verdictIn.stop, uid, feedback);
      await FIRESTORE.commit([write]);
      log({ status: 200, who, route: 'checkin', ok: true, points });
      return send(res, 200, { ...ai, verified: true, points });
    } catch (e) {
      log({ status: 502, who, route: 'checkin', why: e instanceof Error ? e.message : 'error' });
      return send(res, 502, fail('check-in failed, try again'));
    }
  }

  let raw: unknown;
  try {
    raw = JSON.parse(body.toString('utf8'));
  } catch {
    return send(res, 400, fail('bad JSON'));
  }
  const clean = cleanRequest(raw);
  if (typeof clean === 'string') {
    log({ status: 400, who, why: clean });
    return send(res, 400, fail(clean));
  }

  try {
    const quality = req.headers['x-ai-tier'] === 'quality';
    const out = await answer(clean, quality);
    log({ status: 200, who, kind: clean.hasImage ? 'photo' : 'text', quality, route: out.route });
    return send(res, 200, { model: out.route, choices: [{ index: 0, message: { role: 'assistant', content: out.text } }] });
  } catch (e) {
    log({ status: 502, who, kind: clean.hasImage ? 'photo' : 'text', why: e instanceof Error ? e.message : 'error' });
    return send(res, 502, fail('AI is busy, try again'));
  }
}

const server = createServer((req, res) => {
  handle(req, res).catch((e: unknown) => {
    console.error(JSON.stringify({ msg: 'unhandled', error: e instanceof Error ? e.message : 'error' }));
    if (!res.headersSent) send(res, 500, fail('server error'));
  });
});
server.requestTimeout = 60_000;
server.headersTimeout = 15_000;
server.listen(PORT, () => console.log(JSON.stringify({ msg: 'llm-gateway listening', port: PORT, appCheck: REQUIRE_APP_CHECK, claudeBackup: !!CLAUDE })));

for (const sig of ['SIGTERM', 'SIGINT'] as const) {
  process.on(sig, () => server.close(() => process.exit(0)));
}
