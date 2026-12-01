import { describe, expect, it } from 'vitest';
import {
  sameModel, clueProblems, extractJson, hasDevanagari, leaksName, numbersOk, paheliProblems, translationProblems,
} from '../src/llm-gateway/checks.ts';

const places = [{ name: 'Ganga Ram Kirana Store', kind: 'shop' }];
const goodClue = { order: 1, riddleHi: 'यहाँ रोज़ सुबह दूध मिलता है।', riddleEn: 'Milk is sold here every morning.', hintHi: 'एक दुकान।', hintEn: 'A shop.' };

describe('leaksName', () => {
  it('catches a real name word but not kind words', () => {
    expect(leaksName('Ask Ganga for sugar', 'Ganga Ram Kirana Store')).toBe(true);
    expect(leaksName('A kirana store near you', 'Ganga Ram Kirana Store')).toBe(false);
  });
});

describe('sameModel', () => {
  it('matches provider spellings of the same model, not other models', () => {
    expect(sameModel('llama-3.3-70b', 'Meta-Llama-3_3-70B-Instruct')).toBe(true);
    expect(sameModel('qwen3.5-397b', 'Qwen3.5-397B-A17B')).toBe(true);
    expect(sameModel('gpt-oss-120b', 'gpt-oss-20b')).toBe(false);
    expect(sameModel('llama-3.3-70b', 'gemma-4-31b-it')).toBe(false);
    expect(sameModel('llama-3.3-70b', 'llama-3.3-70b-uncensored')).toBe(false);
    expect(sameModel('gemma-4-31b', 'gemma-4-31b-heretic')).toBe(false);
  });
});

describe('numbersOk', () => {
  it('allows only numbers found in the facts (Hindi digits too)', () => {
    expect(numbersOk('Built in 1612', 'built in 1612 by a raja')).toBe(true);
    expect(numbersOk('सन् १६१२ में बना', 'built in 1612')).toBe(true);
    expect(numbersOk('Built in 1650', 'built in 1612')).toBe(false);
  });
});

describe('clueProblems', () => {
  it('passes a clean answer', () => {
    expect(clueProblems({ clues: [goodClue] }, places)).toEqual([]);
  });
  it('flags missing, leaking, non-Devanagari and invented numbers', () => {
    expect(clueProblems({ clues: [] }, places)).toEqual(['#1 missing']);
    expect(clueProblems({ clues: [{ ...goodClue, riddleEn: 'Ganga sells milk' }] }, places)).toContain('#1 names the place');
    expect(clueProblems({ clues: [{ ...goodClue, riddleHi: 'yahan doodh milta hai' }] }, places)).toContain('#1 Hindi not in Devanagari');
    const fort = [{ name: 'Kesarpur Qila', kind: 'fort', facts: 'Built in 1612.' }];
    const made = { clues: [{ ...goodClue, riddleEn: 'Built in 1700 by a king.' }] };
    expect(clueProblems(made, fort, { useFacts: true })).toContain('#1 number not in facts');
    expect(clueProblems('nope', places)).toEqual(['no "clues" array']);
  });
});

describe('paheliProblems', () => {
  const item = { riddleHi: 'हरी डिब्बी, लाल मकान, उसमें बैठे काले सुल्तान।', riddleEn: 'A green box, a red house, with black kings inside.', answerHi: 'तरबूज़', answerEn: 'Watermelon', wrongHi: ['आम', 'केला', 'सेब'], wrongEn: ['Mango', 'Banana', 'Apple'] };
  it('passes a good paheli', () => {
    expect(paheliProblems({ items: [item] }, 1)).toEqual([]);
  });
  it('flags repeated choices and an answer inside the riddle', () => {
    expect(paheliProblems({ items: [{ ...item, wrongHi: ['आम', 'आम', 'आम'], wrongEn: ['Mango', 'Mango', 'Mango'] }] }, 1)[0]).toContain('not distinct');
    expect(paheliProblems({ items: [{ ...item, riddleEn: 'A watermelon riddle' }] }, 1)[0]).toContain('answer inside');
  });
});

describe('translationProblems and helpers', () => {
  it('checks count and script', () => {
    expect(translationProblems({ items: ['a', 'b'] }, 2, false)).toEqual([]);
    expect(translationProblems({ items: ['a'] }, 2, false)[0]).toContain('1 items');
    expect(translationProblems({ items: ['hello'] }, 1, true)).toEqual(['Hindi not in Devanagari']);
    expect(hasDevanagari('नमस्ते')).toBe(true);
    expect(extractJson('```json\n{"a":1}\n```')).toEqual({ a: 1 });
    expect(extractJson('no json')).toBeNull();
  });
});

import { supportsServerFallback, toClaude } from '../src/llm-gateway/claude.ts';
describe('Claude backup: request shape', () => {
  it('moves system text out, keeps images as base64 blocks, asks for JSON only', () => {
    const r = toClaude({
      temperature: 0.2, maxTokens: 512, hasImage: true,
      messages: [
        { role: 'system', content: 'Schema: {"verified": boolean}' },
        { role: 'user', content: [{ type: 'text', text: 'Check this photo' }, { type: 'image_url', image_url: { url: 'data:image/jpeg;base64,AAAA' } }] },
      ],
    });
    expect(r.system).toContain('Schema');
    expect(r.system).toContain('JSON object only');
    expect(r.messages).toEqual([{ role: 'user', content: [
      { type: 'text', text: 'Check this photo' },
      { type: 'image', source: { type: 'base64', media_type: 'image/jpeg', data: 'AAAA' } },
    ] }]);
  });
});

describe('Claude backup: refusal fallback only where the model takes it', () => {
  it('Opus 5.5 yes, Haiku 5.5 no', () => {
    expect(supportsServerFallback('claude-opus-5-5')).toBe(true);
    expect(supportsServerFallback('claude-haiku-5-5')).toBe(false);
  });
});
