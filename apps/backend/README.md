# Backend (Supabase): to build

See `docs/ROADMAP.md`, Phase 1.

- `supabase/schema.sql`: draft tables (spots, hazards, hunts, check-ins, teams, reports) and the
  `spots_near` RPC that returns spots in the Hunt Engine's `Spot` shape.
- Edge Functions to write: `verify-checkin` (distance check + vision model, delete photo),
  `write-clue` (spot → Hindi/English riddle).
- Seed scripts: OSM POIs and hazards for a bbox via Overpass.
  - Done: `src/osm/` fetches spots + hazards around a location in the engine's shapes
    (`fetchArea(center, radiusM)`), with tag rules in `src/osm/config.ts` / `classify.ts`.
    Try it: `npm run osm:fetch -- --lat 26.45 --lng 80.33 [--out area.json]`.
  - To do: write the result into Supabase (`spots`, `hazards`) once `supabase start` works.

Never store player photos. Never store anyone's ID numbers.
