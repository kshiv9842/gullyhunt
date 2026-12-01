/**
 * The app's answer checks and prompts, in TypeScript, so `eval.ts` can test a model before it
 * goes on the allowlist (FREELLM_MODELS). Keep in sync with
 * apps/android/app/src/main/java/com/gullyhunt/app/data/repository/AiHuntRepository.kt
 * (prompts) and the engine's revealsName / famousLeaks / famousNumbersOk.
 */

const KIND_WORDS = new Set([
  'fort', 'qila', 'kila', 'bagh', 'garden', 'park', 'mahal', 'palace', 'tomb', 'maqbara', 'museum', 'gate',
  'darwaza', 'lake', 'jheel', 'tower', 'minar', 'store', 'shop', 'kirana', 'bhawan', 'mandir', 'stop', 'bus',
  'ped', 'tree', 'the', 'of', 'and',
  // revealsName's GENERIC_WORDS (Clues.kt)
  'temple', 'masjid', 'mosque', 'school', 'vidyalaya', 'prathmik', 'primary', 'inter', 'college', 'shri', 'sri',
  'shree', 'ji', 'general', 'dukaan', 'public', 'government', 'govt', 'sarkari', 'junior', 'high', 'stand',
  'gurudwara', 'church', 'मंदिर', 'मस्जिद', 'विद्यालय', 'श्री',
]);

const DEVANAGARI = /[ऀ-ॿ]/;
/**
 * Is `returned` (the id a provider reports) the model we asked for? Providers spell ids their own
 * way: "llama-3.3-70b" comes back as "Meta-Llama-3_3-70B-Instruct".
 */
export function sameModel(requested: string, returned: string): boolean {
  const norm = (s: string) => s.toLowerCase().replace(/[^a-z0-9]/g, '');
  const want = norm(requested);
  if (UNSAFE_VARIANT.test(returned) && !UNSAFE_VARIANT.test(requested)) return false;
  return want.length > 0 && norm(returned).includes(want);
}

/** Fine-tunes made to drop safety or for role-play: never for a family game. */
const UNSAFE_VARIANT = /uncensor|heretic|abliterat|aggressive|\brp\b|-rp-|roleplay|nsfw|stheno|behemoth|cydonia|magnum|impish/i;

export const hasDevanagari = (s: string): boolean => DEVANAGARI.test(s);

/** Does `text` give away the place `name`? (Kind words like "store" or "fort" don't count.) */
export function leaksName(text: string, name: string): boolean {
  const words = name.toLowerCase().split(/[^\p{L}\p{N}]+/u).filter((w) => w.length >= 3 && !KIND_WORDS.has(w));
  const lower = text.toLowerCase();
  return words.some((w) => lower.includes(w));
}

function asciiDigits(s: string): string {
  return s.replace(/[०-९]/g, (d) => String(d.charCodeAt(0) - 0x0966)).replace(/,/g, '');
}

/** Every number (2+ digits) in `text` must appear in `facts`: others are most likely made up. */
export function numbersOk(text: string, facts: string): boolean {
  const known = new Set(asciiDigits(facts).match(/\d+/g) ?? []);
  return (asciiDigits(text).match(/\d{2,}/g) ?? []).every((n) => known.has(n));
}

export type Json = Record<string, unknown>;
const obj = (v: unknown): v is Json => typeof v === 'object' && v !== null && !Array.isArray(v);
const str = (v: unknown): string => (typeof v === 'string' ? v.trim() : '');

export interface Place {
  name: string;
  kind: string;
  facts?: string;
}

/** Problems with a clue answer (empty = passes). Same rules as AiHuntRepository.writeClues. */
export function clueProblems(answer: unknown, places: Place[], opts: { useFacts?: boolean } = {}): string[] {
  const problems: string[] = [];
  if (!obj(answer) || !Array.isArray(answer.clues)) return ['no "clues" array'];
  const got = new Map<number, Json>();
  for (const c of answer.clues) if (obj(c) && typeof c.order === 'number') got.set(c.order, c);
  places.forEach((p, i) => {
    const c = got.get(i + 1);
    if (!c) return problems.push(`#${i + 1} missing`);
    const texts = ['riddleHi', 'riddleEn', 'hintHi', 'hintEn'].map((k) => str(c[k]));
    if (texts.some((t) => t.length === 0)) problems.push(`#${i + 1} blank field`);
    if (texts.some((t) => leaksName(t, p.name))) problems.push(`#${i + 1} names the place`);
    if (!hasDevanagari(texts[0] ?? '') || !hasDevanagari(texts[2] ?? '')) problems.push(`#${i + 1} Hindi not in Devanagari`);
    if (texts.some((t) => t.length > 400)) problems.push(`#${i + 1} too long`);
    if (opts.useFacts && texts.some((t) => !numbersOk(t, p.facts ?? ''))) problems.push(`#${i + 1} number not in facts`);
  });
  return problems;
}

/** Problems with a paheli answer. Same rules as AiHuntRepository.writePaheliyan. */
export function paheliProblems(answer: unknown, n: number): string[] {
  if (!obj(answer) || !Array.isArray(answer.items)) return ['no "items" array'];
  let good = 0;
  const problems: string[] = [];
  answer.items.forEach((it, i) => {
    if (!obj(it)) return problems.push(`#${i + 1} not an object`);
    const hi = str(it.riddleHi);
    const en = str(it.riddleEn);
    const aHi = str(it.answerHi);
    const aEn = str(it.answerEn);
    const wHi = Array.isArray(it.wrongHi) ? it.wrongHi.map(str) : [];
    const wEn = Array.isArray(it.wrongEn) ? it.wrongEn.map(str) : [];
    const opts = new Set([...wHi.slice(0, 3).map((h, k) => `${h}|${wEn[k] ?? ''}`), `${aHi}|${aEn}`]);
    const why =
      !hi || !en || !aHi || !aEn ? 'blank field'
        : wHi.length < 3 || wEn.length < 3 ? 'fewer than 3 wrong choices'
          : opts.size !== 4 ? 'choices not distinct'
            : hi.includes(aHi) || en.toLowerCase().includes(aEn.toLowerCase()) ? 'answer inside the riddle'
              : !hasDevanagari(hi) ? 'Hindi not in Devanagari'
                : '';
    if (why) problems.push(`#${i + 1} ${why}`);
    else good++;
  });
  if (good < n) problems.push(`only ${good}/${n} usable`);
  return problems;
}

/** Problems with a translation answer. Same rules as AiHuntRepository.translateRiddles. */
export function translationProblems(answer: unknown, count: number, toHindi: boolean): string[] {
  if (!obj(answer) || !Array.isArray(answer.items)) return ['no "items" array'];
  const items = answer.items.map(str);
  if (items.length !== count) return [`${items.length} items for ${count} riddles`];
  if (items.some((t) => !t)) return ['blank item'];
  if (toHindi && items.some((t) => !hasDevanagari(t))) return ['Hindi not in Devanagari'];
  return [];
}

// ---- Prompts (copies of the app's; the eval sends them the way AiGatewayClient does) ----

const CLUE_SCHEMA = {
  type: 'object',
  properties: {
    clues: {
      type: 'array',
      items: {
        type: 'object',
        properties: {
          order: { type: 'integer', description: 'Stop order number, copied from the input' },
          riddleHi: { type: 'string', description: 'Short riddle in simple Hindi (Devanagari), 1-2 lines' },
          riddleEn: { type: 'string', description: 'The same riddle in simple English' },
          hintHi: { type: 'string', description: 'An easier clue in Hindi (Devanagari)' },
          hintEn: { type: 'string', description: 'The same easier clue in English' },
        },
        required: ['order', 'riddleHi', 'riddleEn', 'hintHi', 'hintEn'],
      },
    },
  },
  required: ['clues'],
};

const PAHELI_SCHEMA = {
  type: 'object',
  properties: {
    items: {
      type: 'array',
      items: {
        type: 'object',
        properties: {
          riddleHi: { type: 'string' }, riddleEn: { type: 'string' }, answerHi: { type: 'string' }, answerEn: { type: 'string' },
          wrongHi: { type: 'array', items: { type: 'string' } }, wrongEn: { type: 'array', items: { type: 'string' } },
        },
        required: ['riddleHi', 'riddleEn', 'answerHi', 'answerEn', 'wrongHi', 'wrongEn'],
      },
    },
  },
  required: ['items'],
};

const TRANSLATE_SCHEMA = { type: 'object', properties: { items: { type: 'array', items: { type: 'string' } } }, required: ['items'] };

export function systemPrompt(schema: object): string {
  return 'Reply with one JSON object only (no markdown, no extra text) that matches this schema. ' +
    'Use exactly these field names. Schema: ' + JSON.stringify(schema);
}

export function cluePrompt(places: Place[]): { system: string; user: string } {
  const list = places.map((p, i) => `${i + 1}. "${p.name}" — ${p.kind}`).join('\n');
  return {
    system: systemPrompt(CLUE_SCHEMA),
    user: `Write treasure-hunt riddles for these real places in an Indian village or town.
${list}

Rules:
- The riddle must NOT contain the place's name or any word of it (the name is the answer).
- Describe what the place looks like from the outside or what happens there.
- Players stay outside: never ask them to go inside, touch water, climb, or approach animals.
- Religious places: respectful, describe only the outside (flag, bell, dome, gate).
- The hint is easier and may say the kind of place, still without the name.
- Simple words a villager would use. Hindi in Devanagari script.
- Return one entry per place with its order number.`,
  };
}

export function famousPrompt(places: Place[], area: string): { system: string; user: string } {
  const list = places
    .map((p, i) => `${i + 1}. "${p.name}" — ${p.kind}\n   Facts: ${p.facts || '(none: describe only this kind of place)'}`)
    .join('\n');
  return {
    system: systemPrompt(CLUE_SCHEMA),
    user: `Write fun quiz riddles about these well-known places in or near ${area}, India.
${list}

Rules:
- The riddle must NOT contain the place's name or any word of it (the name is the answer).
- Use ONLY the facts given under each place: what it is, when and by whom it was built,
  what it looks like. Never add a date, number, name or story that is not in its facts.
- A place with no facts: describe only what this kind of place looks like; no history.
- Never mention recent news, accidents, crimes, riots, politics, religion, or living people.
- Make the player think a little, with a light, playful tone. 1-2 short lines.
- The hint is easier and may say the kind of place, still without the name.
- Simple words. Hindi in Devanagari script.
- Return one entry per place, "order" = its number in the list.`,
  };
}

export function paheliPrompt(n: number, theme: string): { system: string; user: string } {
  return {
    system: systemPrompt(PAHELI_SCHEMA),
    user: `Write ${n} new, funny riddles (paheliyan) about ${theme} for Indian players.
Rules:
- Each answer is one everyday thing or idea, unambiguous; the riddle must not contain the answer.
- Give exactly 3 wrong choices that are clearly wrong but from the same world.
- Clean and kind: no insults, no body shaming, no caste, religion, politics, gender jokes, no real people or brands.
- Do not reuse these answers: .
- Simple words. Hindi in Devanagari script.`,
  };
}

export function translatePrompt(texts: string[], toEnglish: boolean): { system: string; user: string } {
  const target = toEnglish ? 'simple English' : 'simple Hindi in Devanagari script';
  return {
    system: systemPrompt(TRANSLATE_SCHEMA),
    user: `Translate these short treasure-hunt riddles into ${target}. Keep the meaning and the playful tone.
Do not add place names or anything that isn't in the original. Return one item per riddle, same order.
${texts.map((t, i) => `${i + 1}. ${t}`).join('\n')}`,
  };
}

/** The first JSON object in a model answer (some wrap it in ``` fences or prose). */
export function extractJson(answer: string): unknown {
  const start = answer.indexOf('{');
  const end = answer.lastIndexOf('}');
  if (start < 0 || end <= start) return null;
  try {
    return JSON.parse(answer.slice(start, end + 1));
  } catch {
    return null;
  }
}
