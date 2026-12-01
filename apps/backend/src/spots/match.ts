import type { SpotType } from "@gullyhunt/hunt-engine";

/** English word for each spot type (search keyword + "generic name" detection). */
export const TYPE_KEYWORD: Readonly<Record<SpotType, string>> = {
  temple: "temple",
  mosque: "mosque",
  church: "church",
  gurudwara: "gurudwara",
  school: "school",
  hand_pump: "hand pump",
  well: "well",
  pond: "pond",
  shop: "store",
  panchayat_bhawan: "panchayat",
  tree: "tree",
  statue: "statue",
  playground: "park",
  water_tank: "water tank",
  bus_stop: "bus stop",
  other: "",
};

/** Hindi/English variants → one canonical word, so "Shiv Mandir" ≈ "Shiv Temple". */
const CANON: Readonly<Record<string, string>> = {
  mandir: "temple", mandeer: "temple", devalaya: "temple",
  masjid: "mosque", dargah: "mosque",
  gurdwara: "gurudwara", gurudwara: "gurudwara",
  vidyalaya: "school", vidhyalaya: "school", pathshala: "school", college: "school", academy: "school",
  tanki: "tank", tank: "tank", overhead: "tank",
  bagh: "park", baag: "park", garden: "park", vatika: "park", udyan: "park", playground: "park",
  dukaan: "store", dukan: "store", kirana: "store", shop: "store", provision: "store", general: "store", grocery: "store",
  pratima: "statue", murti: "statue",
  chauraha: "chowk", circle: "chowk",
  hanumanji: "hanuman", bajrangbali: "hanuman", shiva: "shiv", shankar: "shiv", mahadev: "shiv",
  krishn: "krishna", kanha: "krishna",
};

const STOPWORDS = new Set(["shri", "shree", "sri", "ji", "ka", "ki", "ke", "the", "of", "and", "near", "wala", "wali", "new", "old"]);

export function nameTokens(s: string): string[] {
  return s
    .toLowerCase()
    .normalize("NFKD")
    .replace(/[^\p{L}\p{N}\s]/gu, " ")
    .split(/\s+/)
    .filter((t) => t.length > 1 && !STOPWORDS.has(t))
    .map((t) => CANON[t] ?? t);
}

/** Words that only say what the place is ("temple", "school"…), not which one. */
const GENERIC = new Set(["temple", "mosque", "church", "gurudwara", "school", "tank", "water", "park", "store", "statue", "chowk", "hand", "pump", "well", "pond", "tree", "bus", "stop", "stand", "panchayat", "bhawan", "public", "primary", "government", "junior", "high", "inter"]);

/** True when the name says only what it is, e.g. "Temple", "Hand pump", "Pani ki tanki". */
export function isGenericName(s: string): boolean {
  const t = nameTokens(s);
  return t.length === 0 || t.every((x) => GENERIC.has(x));
}

/**
 * Name similarity 0–1: share of the shorter name's distinctive words found in the other.
 * Generic words count only when both names are generic.
 */
export function nameScore(a: string, b: string): number {
  const ta = nameTokens(a);
  const tb = nameTokens(b);
  if (ta.length === 0 || tb.length === 0) return 0;
  const distinctive = (xs: string[]) => xs.filter((x) => !GENERIC.has(x));
  let A = new Set(distinctive(ta));
  let B = new Set(distinctive(tb));
  if (A.size === 0 || B.size === 0) {
    if (A.size !== B.size) return 0; // "Temple" vs "Shiv Temple": unknown which one
    A = new Set(ta);
    B = new Set(tb);
  }
  let common = 0;
  for (const x of A) if (B.has(x)) common++;
  return common / Math.min(A.size, B.size);
}
