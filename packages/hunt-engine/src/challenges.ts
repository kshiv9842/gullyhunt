import { shuffle } from "./random.js";
import type { GenericChallenge, SpotType } from "./types.js";

const c = (
  id: string, hi: string, en: string, verifyLabel: string, sameAsSpotType?: SpotType,
): GenericChallenge => (sameAsSpotType ? { id, hi, en, verifyLabel, sameAsSpotType } : { id, hi, en, verifyLabel });

/**
 * Photo challenges that need no fixed location. Used to fill a hunt when the
 * area has too few spots. `verifyLabel` is what the photo model must detect.
 *
 * Rules for adding one (safety + privacy):
 * - visible from a public road or lane: never inside homes, courtyards or fields;
 * - an object, not a person (faces are blurred anyway) and not an animal to approach;
 * - nothing near danger: no transformers / wires, highways, wells' edges or water;
 * - no number plates or anything that identifies a person; nothing religious.
 */
export const GENERIC_CHALLENGES: GenericChallenge[] = [
  // Doors, walls, signs
  c("blue_door", "कोई नीला दरवाज़ा ढूँढो", "Find a blue door", "blue_door"),
  c("green_window", "हरी खिड़की ढूँढो", "Find a green window", "green_window"),
  c("carved_door", "नक्काशी वाला लकड़ी का दरवाज़ा ढूँढो", "Find a carved wooden door", "carved_door"),
  c("iron_gate", "लोहे का गेट ढूँढो", "Find an iron gate", "iron_gate"),
  c("wall_painting", "दीवार पर बनी कोई पेंटिंग ढूँढो", "Find a painting on a wall", "wall_painting"),
  c("wall_slogan", "दीवार पर लिखा कोई नारा ढूँढो", "Find a slogan written on a wall", "wall_text"),
  c("hindi_board", "हिन्दी में लिखा कोई बोर्ड ढूँढो", "Find a signboard written in Hindi", "signboard"),
  c("number_seven", "कहीं लिखा हुआ 7 का अंक ढूँढो", "Find the number 7 written somewhere", "number_7"),
  c("dung_cakes", "दीवार पर चिपके उपले (कंडे) ढूँढो", "Find dung cakes drying on a wall", "dung_cakes"),
  c("rangoli", "कोई रंगोली ढूँढो", "Find a rangoli", "rangoli"),
  c("tiranga", "लहराता हुआ तिरंगा ढूँढो", "Find the national flag flying", "indian_flag"),
  // Roadside things
  c("milestone", "सड़क का मील का पत्थर ढूँढो", "Find a roadside milestone", "milestone"),
  c("letter_box", "लाल पोस्ट बॉक्स ढूँढो", "Find a red post box", "post_box"),
  c("street_light", "कोई स्ट्रीट लाइट ढूँढो", "Find a street light", "street_light"),
  c("solar_panel", "कोई सोलर पैनल ढूँढो", "Find a solar panel", "solar_panel"),
  c("mobile_tower", "दूर से मोबाइल टावर ढूँढो", "Spot a mobile tower from a distance", "mobile_tower"),
  c("bench", "बैठने की कोई बेंच ढूँढो", "Find a bench", "bench"),
  c("water_tap", "कोई पानी का नल ढूँढो", "Find a water tap", "water_tap"),
  c("hand_pump", "कोई हैंडपंप ढूँढो", "Find a hand pump", "hand_pump", "hand_pump"),
  c("water_tank", "पानी की टंकी ढूँढो", "Find a water tank", "water_tank", "water_tank"),
  c("brick_stack", "ईंटों का ढेर ढूँढो", "Find a stack of bricks", "brick_stack"),
  c("old_tyre", "कोई पुराना टायर ढूँढो", "Find an old tyre", "tyre"),
  // Vehicles (photo the vehicle, not its number plate)
  c("old_bicycle", "कोई पुरानी साइकिल ढूँढो", "Find an old bicycle", "bicycle"),
  c("tractor", "कोई ट्रैक्टर ढूँढो", "Find a tractor", "tractor"),
  c("bullock_cart", "बैलगाड़ी ढूँढो", "Find a bullock cart", "bullock_cart"),
  c("e_rickshaw", "कोई ई-रिक्शा ढूँढो", "Find an e-rickshaw", "e_rickshaw"),
  c("old_scooter", "कोई पुराना स्कूटर ढूँढो", "Find an old scooter", "scooter"),
  c("cart_wheel", "लकड़ी का पहिया ढूँढो", "Find a wooden wheel", "wooden_wheel"),
  // Plants and trees (from the lane, not inside fields)
  c("big_tree", "सबसे बड़ा पेड़ ढूँढो", "Find a really big tree", "tree", "tree"),
  c("neem_tree", "नीम का पेड़ ढूँढो", "Find a neem tree", "neem_tree", "tree"),
  c("banana_plant", "केले का पेड़ ढूँढो", "Find a banana plant", "banana_plant"),
  c("marigold", "गेंदे के फूल ढूँढो", "Find marigold flowers", "marigold"),
  c("flower_pot", "फूलों का गमला ढूँढो", "Find a flower pot", "flower_pot"),
  c("peepal_leaf", "ज़मीन पर गिरा पीपल का पत्ता ढूँढो", "Find a fallen peepal leaf", "peepal_leaf"),
  c("haystack", "भूसे का ढेर ढूँढो", "Find a haystack", "haystack"),
  c("sugarcane", "गन्ना ढूँढो", "Find sugarcane", "sugarcane"),
  // Everyday objects seen outside
  c("clay_pots", "मिट्टी के मटके ढूँढो", "Find clay pots", "clay_pot"),
  c("wall_clock", "किसी दुकान पर घड़ी ढूँढो", "Find a clock at a shop", "clock"),
  c("red_thing", "कोई लाल रंग की चीज़ ढूँढो", "Find something red", "red_object"),
  c("yellow_thing", "कोई पीले रंग की चीज़ ढूँढो", "Find something yellow", "yellow_object"),
  c("three_colours", "एक साथ तीन रंगों वाली चीज़ ढूँढो", "Find something with three colours", "multicolour_object"),
  c("round_thing", "कोई बिल्कुल गोल चीज़ ढूँढो", "Find something perfectly round", "round_object"),
];

/**
 * Returns `n` distinct challenges in a seeded random order.
 * - Never repeats a spot type already in the hunt (no "find a water tank" after a tank stop).
 * - Prefers challenges the player hasn't done (`doneIds`); done ones only fill what's left.
 */
export function pickChallenges(
  n: number,
  rng: () => number,
  usedSpotTypes: ReadonlySet<SpotType> = new Set(),
  doneIds: ReadonlySet<string> = new Set(),
  extra: readonly GenericChallenge[] = [],
): GenericChallenge[] {
  // Regional packs come after the built-in list (same ids are skipped), so an empty pack
  // never changes which challenges a seed picks.
  const known = new Set(GENERIC_CHALLENGES.map((ch) => ch.id));
  const all = [...GENERIC_CHALLENGES, ...extra.filter((ch) => !known.has(ch.id))];
  const pool = all.filter((ch) => !ch.sameAsSpotType || !usedSpotTypes.has(ch.sameAsSpotType));
  const fresh = shuffle(pool.filter((ch) => !doneIds.has(ch.id)), rng);
  const done = shuffle(pool.filter((ch) => doneIds.has(ch.id)), rng);
  return [...fresh, ...done].slice(0, Math.max(0, Math.min(n, pool.length)));
}
