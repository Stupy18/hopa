import { Component, DestroyRef, inject, signal } from '@angular/core';
import { severityName } from '@hopa/shared';
import { PhoneApi } from './phone-api';
import { ShakeDetector } from './shake-detector';

const STAY_IN_CAR_MS = 3000;
const SENSOR_WAIT_MS = 2500;
const TAP_SEVERITY = 3;

/** iPhones have this method; other phones give access without asking. */
type AskingMotionEvent = typeof DeviceMotionEvent & { requestPermission?: () => Promise<'granted' | 'denied'> };

/** For guests: ride along in a simulated car and shake the phone to hit a pothole. */
@Component({
  selector: 'app-phone',
  templateUrl: './phone.html',
  styleUrl: './phone.css',
})
export class Phone {
  private readonly api = new PhoneApi();
  private readonly detector = new ShakeDetector();
  protected readonly invited = this.api.invited;
  protected readonly started = signal(false);
  protected readonly name = signal('');
  protected readonly street = signal('');
  /** Movement from 0 to 100, for the bar. */
  protected readonly level = signal(0);
  protected readonly sensorWorks = signal(false);
  protected readonly sensorMissing = signal(false);
  protected readonly result = signal('');
  protected readonly problem = signal('');
  private lastDraw = 0;
  private timer?: ReturnType<typeof setInterval>;

  constructor() {
    inject(DestroyRef).onDestroy(() => {
      clearInterval(this.timer);
      window.removeEventListener('devicemotion', this.onMotion);
    });
  }

  protected async start(): Promise<void> {
    // iPhones ask the user, and only directly after a tap. So this comes before everything else.
    const allowed = await this.askForSensor();
    this.started.set(true);
    if (allowed) {
      window.addEventListener('devicemotion', this.onMotion);
      setTimeout(() => this.sensorMissing.set(!this.sensorWorks()), SENSOR_WAIT_MS);
    } else {
      this.sensorMissing.set(true);
    }
    navigator.wakeLock?.request('screen').catch(() => undefined); // nice to have
    void this.stayInCar();
    this.timer = setInterval(() => void this.stayInCar(), STAY_IN_CAR_MS);
  }

  protected tap(): void {
    void this.hitPothole(TAP_SEVERITY);
  }

  private async askForSensor(): Promise<boolean> {
    if (!window.isSecureContext || typeof DeviceMotionEvent === 'undefined') return false;
    const motion = DeviceMotionEvent as AskingMotionEvent;
    if (!motion.requestPermission) return true;
    try {
      return (await motion.requestPermission()) === 'granted';
    } catch {
      return false;
    }
  }

  private readonly onMotion = (event: DeviceMotionEvent): void => {
    const a = event.accelerationIncludingGravity;
    if (a?.x == null || a.y == null || a.z == null) return;
    this.sensorWorks.set(true);
    this.sensorMissing.set(false);
    const now = performance.now();
    const strength = this.detector.add(a.x, a.y, a.z, now);
    if (now - this.lastDraw > 80) {
      this.lastDraw = now;
      this.level.set(Math.min(100, this.detector.level * 25));
    }
    if (strength !== undefined) void this.hitPothole(strength);
  };

  private async hitPothole(severity: number): Promise<void> {
    navigator.vibrate?.(150);
    try {
      const { street } = await this.api.shake(severity);
      const place = street ? ` on ${street}` : '';
      this.result.set(`${severityName(severity)} pothole${place}: ${severity.toFixed(1)} g`);
      this.problem.set('');
    } catch (error) {
      this.problem.set(message(error));
    }
  }

  private async stayInCar(): Promise<void> {
    try {
      const { name, street } = await this.api.ride();
      this.name.set(name);
      this.street.set(street);
      this.problem.set('');
    } catch (error) {
      this.name.set('');
      this.problem.set(message(error));
    }
  }
}

function message(error: unknown): string {
  return error instanceof TypeError ? 'No connection to Hopa.' : error instanceof Error ? error.message : 'Something went wrong.';
}
