export interface Pothole {
  id: string;
  lat: number;
  lon: number;
  /** Average peak acceleration in g. */
  severity: number;
  reports: number;
  firstSeen: string;
  lastSeen: string;
}

export type LiveMessage =
  | { type: 'pothole'; data: Pothole }
  | { type: 'cars'; data: [lon: number, lat: number][] }
  /** Places where a simulated car has just felt something. */
  | { type: 'hits'; data: [lon: number, lat: number][] }
  | { type: 'reset' };

export type SimulatorMode = 'TRAFFIC' | 'RANDOM';

export interface SimulatorStatus {
  roadsReady: boolean;
  running: boolean;
  mode: SimulatorMode | null;
  cars: number;
  hidden: number;
  found: number;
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
