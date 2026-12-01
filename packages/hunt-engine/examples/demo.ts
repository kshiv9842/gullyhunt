/**
 * Run: npm run demo
 * Generates one hunt on synthetic spots and prints it. No real village data.
 */
import { generateHunt } from "../src/index.js";
import { MORNING, ORIGIN, scatterSpots } from "../test/helpers.js";

const hunt = generateHunt({
  origin: ORIGIN,
  difficulty: "easy",
  mode: "solo",
  spots: scatterSpots(ORIGIN, 40, 2500),
  now: MORNING,
  seed: "demo",
});

console.log(`ok=${hunt.ok}  seed=${hunt.seedUsed}`);
console.log(`loop ${hunt.totalMeters} m, ~${hunt.estimatedMinutes} min, radius ${hunt.radiusUsedMeters} m`);
console.log(`relaxations: ${hunt.relaxations.join(", ") || "none"}`);
for (const s of hunt.stops) {
  if (s.kind === "spot") console.log(`${s.order}. [spot] ${s.spot.name} (${s.spot.type})  +${s.legMeters} m`);
  else console.log(`${s.order}. [photo] ${s.challenge.hi} / ${s.challenge.en}`);
}
console.log("filter:", hunt.filterStats);
