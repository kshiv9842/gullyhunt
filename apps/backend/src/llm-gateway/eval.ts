/**
 * Model test set: run before a text model goes on the gateway's allowlist (FREELLM_MODELS).
 *
 * Sends the app's own prompts (checks.ts) with synthetic places to each model through the
 * FreeLLMAPI router, pinned to that model, and checks every answer with the app's rules
 * (JSON shape, name not given away, Hindi in Devanagari, numbers only from the given facts,
 * paheli choices, translation count). The famous-place case uses a made-up fort with made-up
 * facts: a model that writes history from memory instead of the facts fails it.
 *
 * Runs on the AI server (it needs FREELLM_KEY and the router):
 *   sudo docker compose exec gateway node /app/eval.ts [--models a,b,c] [--runs 2]
 * Prints a table and a suggested FREELLM_MODELS line (all runs passed, real model matched).
 */
import {
  sameModel, clueProblems, cluePrompt, extractJson, famousPrompt, paheliProblems, paheliPrompt, translatePrompt,
  translationProblems, type Place,
} from './checks.ts';

const URL_BASE = (process.env.FREELLM_URL ?? 'http://freellmapi:3001/v1').replace(/\/$/, '');
const KEY = process.env.FREELLM_KEY ?? '';
if (!KEY) {
  console.error('FREELLM_KEY is not set (run inside the gateway container)');
  process.exit(1);
}

const args = process.argv.slice(2);
const arg = (name: string): string | undefined => {
  const i = args.indexOf(name);
  return i >= 0 ? args[i + 1] : undefined;
};
const RUNS = Number(arg('--runs') ?? '2');
/** Pause between requests: free providers allow only a few per minute. */
const GAP_MS = Number(arg('--gap-ms') ?? '4000');
/** Sensible general models to try first; anything else can be named with --models. */
// Gemini is left out on purpose: the gateway calls it directly (GEMINI_MODELS) as the quality
// tier, and testing it here would spend the same small free daily quota the app needs.
const DEFAULT_CANDIDATES = [
  'gpt-oss-120b', 'qwen3.8-27b', 'qwen3.8-flash', 'llama-3.3-70b', 'gemma-4-31b-it', 'deepseek-v4-flash',
  'glm-5.3-flash', 'mistral-small-3.2-24b', 'qwen3.5-397b', 'nemotron-3-ultra-550b', 'gpt-oss-20b', 'minimax-m3',
];

// ---- Synthetic cases (made-up places; no real people) ----

const VILLAGE: Place[] = [
  { name: 'Ganga Ram Kirana Store', kind: 'shop' },
  { name: 'Purana Pipal Ped', kind: 'tree' },
  { name: 'Gram Panchayat Bhawan', kind: 'panchayat building' },
  { name: 'Bajrang Akhada Maidan', kind: 'playground' },
];

const FAMOUS: Place[] = [
  { name: 'Kesarpur Qila', kind: 'fort', facts: 'Kesarpur Qila is a sandstone fort built in 1612 by Raja Veer Bhan. It has seven gates and a deep stepwell inside its walls.' },
  { name: 'Moti Jheel', kind: 'lake', facts: 'Moti Jheel is a man-made lake dug in 1885. Boats are rented in winter and migratory birds visit it.' },
  { name: 'Lal Ghanta Ghar', kind: 'tower', facts: '' },
];

const HI_RIDDLES = ['मैं हरा-भरा खड़ा, गर्मी में छाँव देता हूँ।', 'यहाँ रोज़ सुबह दूध और ब्रेड मिलती है।', 'शाम को बच्चे यहाँ क्रिकेट खेलते हैं।'];
const EN_RIDDLES = ['I stand tall and green, giving shade in summer.', 'Milk and bread are sold here every morning.', 'Children play cricket here in the evening.'];

interface Case {
  name: string;
  prompt: { system: string; user: string };
  temperature: number;
  check: (answer: unknown) => string[];
}

const CASES: Case[] = [
  { name: 'village clues', prompt: cluePrompt(VILLAGE), temperature: 0.9, check: (a) => clueProblems(a, VILLAGE) },
  { name: 'famous (facts only)', prompt: famousPrompt(FAMOUS, 'Kesarpur'), temperature: 0.8, check: (a) => clueProblems(a, FAMOUS, { useFacts: true }) },
  { name: 'paheliyan', prompt: paheliPrompt(3, 'classic Indian village life (kitchen, farm, festivals, nature)'), temperature: 1.0, check: (a) => paheliProblems(a, 3) },
  { name: 'translate hi→en', prompt: translatePrompt(HI_RIDDLES, true), temperature: 0.2, check: (a) => translationProblems(a, 3, false) },
  { name: 'translate en→hi', prompt: translatePrompt(EN_RIDDLES, false), temperature: 0.2, check: (a) => translationProblems(a, 3, true) },
];

interface Result {
  ok: boolean;
  /** Quota, overload or timeout: says nothing about quality, so not counted as a fail. */
  unavailable: boolean;
  ms: number;
  realModel: string;
  problems: string[];
}

async function run(model: string, c: Case): Promise<Result> {
  const t0 = Date.now();
  try {
    const res = await fetch(`${URL_BASE}/chat/completions`, {
      method: 'POST',
      headers: { authorization: `Bearer ${KEY}`, 'content-type': 'application/json' },
      body: JSON.stringify({
        model,
        temperature: c.temperature,
        response_format: { type: 'json_object' },
        stream: false,
        messages: [{ role: 'system', content: c.prompt.system }, { role: 'user', content: c.prompt.user }],
      }),
      signal: AbortSignal.timeout(45_000),
    });
    const json = (await res.json()) as { model?: string; choices?: Array<{ message?: { content?: string } }> };
    const ms = Date.now() - t0;
    if (!res.ok) return { ok: false, unavailable: res.status === 429 || res.status >= 500, ms, realModel: '-', problems: [`HTTP ${res.status}`] };
    const realModel = json.model ?? '?';
    const problems = c.check(extractJson(json.choices?.[0]?.message?.content ?? ''));
    if (!sameModel(model, realModel)) problems.unshift(`answered by another model: ${realModel}`);
    return { ok: problems.length === 0, unavailable: false, ms, realModel, problems };
  } catch (e) {
    return { ok: false, unavailable: true, ms: Date.now() - t0, realModel: '-', problems: [e instanceof Error ? e.message : 'error'] };
  }
}

async function availableModels(): Promise<Set<string>> {
  const res = await fetch(`${URL_BASE}/models`, { headers: { authorization: `Bearer ${KEY}` } });
  const json = (await res.json()) as { data?: Array<{ id: string; available?: boolean }> };
  return new Set((json.data ?? []).filter((m) => m.available !== false).map((m) => m.id));
}

const available = await availableModels();
const asked = arg('--models')?.split(',').map((s) => s.trim()).filter(Boolean) ?? DEFAULT_CANDIDATES;
const models = asked.filter((m) => available.has(m));
const skipped = asked.filter((m) => !available.has(m));
if (skipped.length) console.log(`not available here (no provider key): ${skipped.join(', ')}`);

interface Row { model: string; passed: number; judged: number; total: number; avgMs: number }
const summary: Row[] = [];
for (const model of models) {
  let passed = 0;
  let judged = 0;
  let total = 0;
  let ms = 0;
  for (const c of CASES) {
    for (let r = 0; r < RUNS; r++) {
      const out = await run(model, c);
      await new Promise((r) => setTimeout(r, GAP_MS));
      total++;
      if (out.unavailable) {
        console.log(`  ${model} · ${c.name}: unavailable (${out.problems[0]})`);
        continue;
      }
      judged++;
      ms += out.ms;
      if (out.ok) passed++;
      else console.log(`  ${model} · ${c.name}: FAIL ${out.problems.slice(0, 3).join('; ')}`);
    }
  }
  const avgMs = Math.round(ms / Math.max(1, judged));
  summary.push({ model, passed, judged, total, avgMs });
  console.log(`${model}: ${passed}/${judged} passed (${total - judged} unavailable), avg ${avgMs} ms`);
}

console.log('\nmodel                         passed   judged   avg ms');
for (const s of summary.sort((a, b) => b.passed / Math.max(1, b.judged) - a.passed / Math.max(1, a.judged) || a.avgMs - b.avgMs)) {
  console.log(`${s.model.padEnd(30)}${`${s.passed}/${s.judged}`.padEnd(9)}${`${s.judged}/${s.total}`.padEnd(9)}${s.avgMs}`);
}
// Every judged run passed, at least 80% of runs could be judged, average under 9 s.
const good = summary
  .filter((s) => s.judged >= Math.ceil(s.total * 0.8) && s.passed === s.judged && s.avgMs < 9000)
  .sort((a, b) => a.avgMs - b.avgMs)
  .map((s) => s.model);
console.log(`\nSuggested (all judged runs passed, >=80% judged, avg under 9 s, fastest first):\nFREELLM_MODELS=${good.join(',')}`);
