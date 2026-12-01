/**
 * What the app may ask the gateway. Anything else is refused, so a stolen login can't use the
 * gateway as a general-purpose free LLM: small JSON tasks only, no streaming, no tools,
 * bounded size, and the gateway (not the caller) picks the model.
 */

export const MAX_BODY_BYTES = 8 * 1024 * 1024;
export const MAX_MESSAGES = 6;
export const MAX_TEXT_CHARS = 40_000;
export const MAX_IMAGES = 3;
export const MAX_IMAGE_URL_CHARS = 3 * 1024 * 1024;
export const MAX_TOKENS = 4096;

type Part = { type: 'text'; text: string } | { type: 'image_url'; image_url: { url: string } };
export interface Message {
  role: 'system' | 'user' | 'assistant';
  content: string | Part[];
}

export interface CleanRequest {
  messages: Message[];
  temperature: number;
  maxTokens: number;
  hasImage: boolean;
}

function isObject(v: unknown): v is Record<string, unknown> {
  return typeof v === 'object' && v !== null && !Array.isArray(v);
}

const IMAGE_PREFIX = /^data:image\/(jpeg|png|webp);base64,[A-Za-z0-9+/=]+$/;

/** The request cut down to what the gateway forwards, or an error message for a 400. */
export function cleanRequest(raw: unknown): CleanRequest | string {
  if (!isObject(raw)) return 'body must be a JSON object';
  if (raw.stream === true) return 'streaming is not supported';
  if (raw.tools !== undefined || raw.functions !== undefined) return 'tools are not supported';
  const rf = raw.response_format;
  if (rf !== undefined && !(isObject(rf) && rf.type === 'json_object')) return 'only response_format json_object is supported';

  const msgs = raw.messages;
  if (!Array.isArray(msgs) || msgs.length === 0 || msgs.length > MAX_MESSAGES) return 'messages: 1 to 6 items';
  let textChars = 0;
  let images = 0;
  const messages: Message[] = [];
  for (const m of msgs) {
    if (!isObject(m)) return 'bad message';
    const role = m.role;
    if (role !== 'system' && role !== 'user' && role !== 'assistant') return 'bad role';
    if (typeof m.content === 'string') {
      textChars += m.content.length;
      messages.push({ role, content: m.content });
      continue;
    }
    if (!Array.isArray(m.content)) return 'bad content';
    const parts: Part[] = [];
    for (const p of m.content) {
      if (!isObject(p)) return 'bad content part';
      if (p.type === 'text' && typeof p.text === 'string') {
        textChars += p.text.length;
        parts.push({ type: 'text', text: p.text });
      } else if (p.type === 'image_url' && isObject(p.image_url) && typeof p.image_url.url === 'string') {
        const url = p.image_url.url;
        if (role !== 'user' || url.length > MAX_IMAGE_URL_CHARS || !IMAGE_PREFIX.test(url)) return 'images must be small inline data URLs';
        images++;
        parts.push({ type: 'image_url', image_url: { url } });
      } else {
        return 'bad content part';
      }
    }
    messages.push({ role, content: parts });
  }
  if (textChars > MAX_TEXT_CHARS) return 'prompt too long';
  if (images > MAX_IMAGES) return 'too many images';

  const t = raw.temperature;
  const temperature = typeof t === 'number' && Number.isFinite(t) ? Math.min(Math.max(t, 0), 1.5) : 0.7;
  const mt = raw.max_tokens;
  const maxTokens = typeof mt === 'number' && Number.isInteger(mt) && mt > 0 ? Math.min(mt, MAX_TOKENS) : 2048;
  return { messages, temperature, maxTokens, hasImage: images > 0 };
}

/** OpenAI-style body for an upstream call with `model`. */
export function upstreamBody(r: CleanRequest, model: string): Record<string, unknown> {
  return {
    model,
    messages: r.messages,
    temperature: r.temperature,
    max_tokens: r.maxTokens,
    response_format: { type: 'json_object' },
    stream: false,
  };
}

/** The model's text from an OpenAI-style answer, or null. */
export function answerText(json: unknown): string | null {
  if (!isObject(json) || !Array.isArray(json.choices)) return null;
  const first: unknown = json.choices[0];
  if (!isObject(first) || !isObject(first.message)) return null;
  const content = first.message.content;
  return typeof content === 'string' && content.length > 0 ? content : null;
}
