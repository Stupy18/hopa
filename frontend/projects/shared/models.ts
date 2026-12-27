export interface Pothole {
  id: string;
  lat: number;
  lon: number;
  /** Average peak acceleration in g. */
  severity: number;
  status: 'ACTIVE' | 'REPAIRED';
  /** Cars that felt it, out of all cars that drove here. */
  reports: number;
  passes: number;
  timesRepaired: number;
  firstSeen: string;
  lastSeen: string;
  /** When it became active or repaired. */
  changedAt: string;
  version: number;
}

export type LiveMessage =
  | { type: 'pothole'; data: Pothole }
  | { type: 'cars'; data: [lon: number, lat: number][] }
  /** Places where a simulated car has just felt something. */
  | { type: 'hits'; data: [lon: number, lat: number][] }
  /** Guests with a phone who ride along in a simulated car. */
  | { type: 'riders'; data: Rider[] }
  | { type: 'report'; data: { id: string; status: ReportStatus } }
  | { type: 'reset' };

export interface Rider {
  name: string;
  lon: number;
  lat: number;
}

/** QUEUED exists only in the browser, until a worker has taken the job. */
export type ReportStatus = 'QUEUED' | 'WORKING' | 'DONE' | 'FAILED';

export interface Report {
  id: string;
  status: ReportStatus;
  requestedAt: string;
}

export interface MapArea {
  minLon: number;
  minLat: number;
  maxLon: number;
  maxLat: number;
}

export type SimulatorMode = 'TRAFFIC' | 'RANDOM';

export interface SimulatorStatus {
  roadsReady: boolean;
  running: boolean;
  mode: SimulatorMode | null;
  cars: number;
  hidden: number;
  found: number;
  /** On the map, but not real (any more). */
  wrong: number;
  bumpsSent: number;
  placed: PlacedPothole[];
}

/** Placed by hand. Only the simulator knows it until the cars have found it. */
export interface PlacedPothole {
  lat: number;
  lon: number;
  severity: number;
}

export interface TrafficSettings {
  cars: number;
  speed: number;
  hiddenPotholes: number;
  potholesPerSecond: number;
}

/** Limits between mild, bad and severe. The map and the legend both use them. */
export const BAD_FROM = 2.5;
export const SEVERE_FROM = 3.5;

export function severityName(severity: number): string {
  return severity >= SEVERE_FROM ? 'Severe' : severity >= BAD_FROM ? 'Bad' : 'Mild';
}
