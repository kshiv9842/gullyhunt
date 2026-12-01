import { haversine } from "@gullyhunt/hunt-engine";
import { SUBMISSION } from "./config.js";
import { isGenericName, TYPE_KEYWORD } from "./match.js";
import type { ExternalPlace, ExternalProvider, SpotSubmission } from "./types.js";

/** Minimal fetch, injectable for tests. */
export type HttpFetch = (
  url: string,
  init?: { method?: string; headers?: Record<string, string>; body?: string; signal?: AbortSignal },
) => Promise<{ ok: boolean; status: number; json(): Promise<unknown> }>;

const TIMEOUT_MS = 15_000;

/** Search text: the name, or the type word when the name is generic ("Temple"). */
function searchText(sub: SpotSubmission): string {
  const kw = TYPE_KEYWORD[sub.type];
  return isGenericName(sub.name) && kw ? kw : sub.name;
}

/**
 * Mappls (MapmyIndia) Nearby API. Returns distance from the submitted point, no coordinates.
 * Docs: https://developer.mappls.com/documentation/sdk/rest-apis/mappls-maps-near-by-api-example/Readme
 */
export function mapplsProvider(apiKey: string, doFetch: HttpFetch = fetch): ExternalProvider {
  return {
    name: "mappls",
    async findNear(sub) {
      const url = new URL("https://search.mappls.com/search/places/nearby/json");
      url.searchParams.set("keywords", searchText(sub));
      url.searchParams.set("refLocation", `${sub.location.lat},${sub.location.lng}`);
      url.searchParams.set("radius", String(SUBMISSION.externalSearchRadiusMeters));
      url.searchParams.set("access_token", apiKey);
      const res = await doFetch(url.toString(), { signal: AbortSignal.timeout(TIMEOUT_MS) });
      if (res.status === 204) return [];
      if (!res.ok) throw new Error(`Mappls HTTP ${res.status}`); // never include the URL: it carries the key
      const json = (await res.json()) as { suggestedLocations?: Array<{ placeName?: unknown; eLoc?: unknown; distance?: unknown }> };
      return (json.suggestedLocations ?? []).flatMap((p): ExternalPlace[] =>
        typeof p.placeName === "string" && typeof p.eLoc === "string" && typeof p.distance === "number"
          ? [{ provider: "mappls", externalId: p.eLoc, name: p.placeName, distanceMeters: p.distance }]
          : [],
      );
    },
  };
}

/**
 * Google Places API (New) Text Search, biased to a circle around the point.
 * Only `places.id` may be stored (Google Maps Platform terms); name/location are used to match.
 * Docs: https://developers.google.com/maps/documentation/places/web-service/text-search
 */
export function googleProvider(apiKey: string, doFetch: HttpFetch = fetch): ExternalProvider {
  return {
    name: "google",
    async findNear(sub) {
      const res = await doFetch("https://places.googleapis.com/v1/places:searchText", {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          "X-Goog-Api-Key": apiKey,
          "X-Goog-FieldMask": "places.id,places.displayName,places.location",
        },
        body: JSON.stringify({
          textQuery: searchText(sub),
          locationBias: {
            circle: {
              center: { latitude: sub.location.lat, longitude: sub.location.lng },
              radius: SUBMISSION.externalSearchRadiusMeters,
            },
          },
          pageSize: 10,
        }),
        signal: AbortSignal.timeout(TIMEOUT_MS),
      });
      if (!res.ok) throw new Error(`Google Places HTTP ${res.status}`);
      const json = (await res.json()) as {
        places?: Array<{ id?: unknown; displayName?: { text?: unknown }; location?: { latitude?: unknown; longitude?: unknown } }>;
      };
      return (json.places ?? []).flatMap((p): ExternalPlace[] => {
        const lat = p.location?.latitude;
        const lng = p.location?.longitude;
        const name = p.displayName?.text;
        if (typeof p.id !== "string" || typeof name !== "string" || typeof lat !== "number" || typeof lng !== "number") return [];
        return [{ provider: "google", externalId: p.id, name, distanceMeters: Math.round(haversine(sub.location, { lat, lng })) }];
      });
    },
  };
}

/** Providers available from env keys (MAPPLS_API_KEY, GOOGLE_MAPS_API_KEY). */
export function providersFromEnv(env: Record<string, string | undefined>, doFetch: HttpFetch = fetch): ExternalProvider[] {
  const out: ExternalProvider[] = [];
  if (env.MAPPLS_API_KEY) out.push(mapplsProvider(env.MAPPLS_API_KEY, doFetch));
  if (env.GOOGLE_MAPS_API_KEY) out.push(googleProvider(env.GOOGLE_MAPS_API_KEY, doFetch));
  return out;
}
