/**
 * Claude (Anthropic) as the last backup (owner, 2 Dec 2026): used only when the free router and
 * Gemini have both failed, for text and photo checks alike. On only when ANTHROPIC_API_KEY is in
 * the server's environment (never in the app). Same JSON-only tasks as the other routes.
 */
import Anthropic from '@anthropic-ai/sdk';
import type { CleanRequest, Message } from './request.ts';

export const CLAUDE_DEFAULT_MODEL = 'claude-opus-5-5';

type ImageType = 'image/jpeg' | 'image/png' | 'image/webp';
type Block = { type: 'text'; text: string } | { type: 'image'; source: { type: 'base64'; media_type: ImageType; data: string } };

/** Our OpenAI-style request as a Claude request: system text, then user / assistant turns. */
export function toClaude(r: CleanRequest): { system: string; messages: { role: 'user' | 'assistant'; content: Block[] }[] } {
  const system: string[] = [];
  const messages: { role: 'user' | 'assistant'; content: Block[] }[] = [];
  for (const m of r.messages as Message[]) {
    const parts = typeof m.content === 'string' ? [{ type: 'text' as const, text: m.content }] : m.content;
    if (m.role === 'system') {
      for (const p of parts) if (p.type === 'text') system.push(p.text);
      continue;
    }
    const content: Block[] = [];
    for (const p of parts) {
      if (p.type === 'text') { if (p.text) content.push({ type: 'text', text: p.text }); continue; }
      const m2 = /^data:(image\/(?:jpeg|png|webp));base64,(.+)$/.exec(p.image_url.url);
      if (m2) content.push({ type: 'image', source: { type: 'base64', media_type: m2[1] as ImageType, data: m2[2] ?? '' } });
    }
    if (content.length > 0) messages.push({ role: m.role, content });
  }
  // JSON only: there's no prefill on current models, so the format is set in the system text.
  system.push('Reply with one JSON object only: no markdown fences, no text before or after it.');
  return { system: system.join('\n\n'), messages };
}

/** Models that take the server-side refusal fallback (`fallbacks: "default"`). */
export function supportsServerFallback(model: string): boolean {
  return /^claude-(opus-5|opus-5-5|fable-5|sonnet-5-5)/.test(model);
}

export class ClaudeBackup {
  private readonly client: Anthropic;
  private readonly model: string;

  constructor(apiKey: string, model = CLAUDE_DEFAULT_MODEL) {
    // No SDK retries: the gateway's own time budget decides; a retry would overrun it.
    this.client = new Anthropic({ apiKey, maxRetries: 0 });
    this.model = model;
  }

  /** The model's JSON text, within `timeoutMs`. Throws when Claude declines or returns nothing. */
  async answer(r: CleanRequest, timeoutMs: number): Promise<{ text: string; route: string }> {
    const { system, messages } = toClaude(r);
    const response = await this.client.beta.messages.create(
      {
        model: this.model,
        max_tokens: Math.max(r.maxTokens, 2048) + 2048, // room for thinking before the JSON
        system,
        messages,
        // Short JSON tasks: low effort keeps a backup answer quick and cheap.
        output_config: { effort: 'low' },
        // If a safety check declines, the API retries on a suitable model in the same call.
        // Not on Haiku: Claude Haiku 5.5 has no server-side refusal fallback.
        ...(supportsServerFallback(this.model) ? { betas: ['server-side-fallback-2026-07-01'], fallbacks: 'default' as const } : {}),
      },
      { timeout: Math.max(2000, timeoutMs) },
    );
    if (response.stop_reason === 'refusal') throw new Error('Claude declined');
    const text = response.content.flatMap((b) => (b.type === 'text' ? [b.text] : [])).join('').trim();
    if (!text) throw new Error(`Claude: empty answer (${response.stop_reason ?? 'no stop reason'})`);
    return { text, route: `claude:${response.model}` };
  }
}
