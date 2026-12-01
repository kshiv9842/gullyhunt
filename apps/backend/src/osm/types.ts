/** Minimal shape of an Overpass JSON element (`out center tags` / `out geom`). */
export interface OsmPoint {
  lat: number;
  lon: number;
}

export interface OsmMember {
  type: string;
  ref?: number;
  role?: string;
  geometry?: Array<OsmPoint | null>;
}

export interface OsmElement {
  type: "node" | "way" | "relation";
  id: number;
  lat?: number;
  lon?: number;
  center?: OsmPoint;
  tags?: Record<string, string>;
  geometry?: Array<OsmPoint | null>;
  members?: OsmMember[];
}

export type OsmTags = Readonly<Record<string, string>>;
