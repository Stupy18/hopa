const GRAVITY = 9.81;
/** Walking and turning the phone stay below this. */
const SHAKE_FROM_G = 1.5;
const MEASURE_MS = 400;
const PAUSE_MS = 2000;

/** Finds shakes in the values of the motion sensor. Plain logic, so it can be tested without a phone. */
export class ShakeDetector {
  /** Movement without gravity, in g. */
  level = 0;
  private gravity?: [number, number, number];
  private peak = 0;
  private startedAt?: number;
  private quietUntil = 0;

  /** Takes one measurement in m/s². Returns the strength in g when a shake has just been measured. */
  add(x: number, y: number, z: number, atMs: number): number | undefined {
    // Gravity changes slowly, a shake changes fast. The slow part is the direction of "down".
    this.gravity ??= [x, y, z];
    const [gx, gy, gz] = this.gravity;
    this.level = Math.hypot(x - gx, y - gy, z - gz) / GRAVITY;
    this.gravity = [gx + (x - gx) * 0.05, gy + (y - gy) * 0.05, gz + (z - gz) * 0.05];

    if (this.startedAt === undefined) {
      if (this.level < SHAKE_FROM_G || atMs < this.quietUntil) return undefined;
      this.startedAt = atMs;
      this.peak = 0;
    }
    this.peak = Math.max(this.peak, this.level);
    if (atMs - this.startedAt < MEASURE_MS) return undefined;
    this.startedAt = undefined;
    this.quietUntil = atMs + PAUSE_MS;
    return this.peak;
  }
}
