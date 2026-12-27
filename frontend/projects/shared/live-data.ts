import { Service, signal } from '@angular/core';
import { LiveMessage, Pothole, ReportStatus } from './models';

const RECONNECT_MS = 2000;

/** Keeps all potholes in memory: loads them once, then applies every live message. */
@Service()
export class LiveData {
  readonly connected = signal(false);
  readonly potholes = signal<ReadonlyMap<string, Pothole>>(new Map());
  readonly cars = signal<[number, number][]>([]);

  /** Called when a pothole appears, also when a repaired one comes back. */
  onNewPothole: (pothole: Pothole) => void = () => {};
  onHits: (places: [number, number][]) => void = () => {};
  onReport: (id: string, status: ReportStatus) => void = () => {};

  private readonly byId = new Map<string, Pothole>();
  private publishScheduled = false;
  private started = false;

  /** Every micro frontend calls this; only the first call opens a connection. */
  connect(): void {
    if (this.started) return;
    this.started = true;
    this.open();
  }

  private open(): void {
    const scheme = location.protocol === 'https:' ? 'wss' : 'ws';
    const socket = new WebSocket(`${scheme}://${location.host}/ws`);
    socket.onopen = () => {
      this.connected.set(true);
      // After every (re)connect, because messages may have been missed.
      void this.loadAll();
    };
    socket.onmessage = (event) => this.apply(JSON.parse(event.data) as LiveMessage);
    socket.onclose = () => {
      this.connected.set(false);
      this.cars.set([]);
      setTimeout(() => this.open(), RECONNECT_MS);
    };
  }

  private async loadAll(): Promise<void> {
    try {
      const response = await fetch('/api/v1/potholes');
      if (!response.ok) throw new Error(`HTTP ${response.status}`);
      const all = (await response.json()) as Pothole[];
      const known = new Set(all.map((p) => p.id));
      const loadedAt = Date.now();
      for (const [id, pothole] of this.byId) {
        // Remove what was deleted while we were offline, but keep what just arrived live.
        if (!known.has(id) && loadedAt - Date.parse(pothole.lastSeen) > 10_000) this.byId.delete(id);
      }
      all.forEach((p) => this.store(p));
      this.publish();
    } catch (error) {
      console.warn('Could not load the potholes, trying again', error);
      setTimeout(() => void this.loadAll(), RECONNECT_MS);
    }
  }

  private apply(message: LiveMessage): void {
    switch (message.type) {
      case 'pothole': {
        const wasActive = this.byId.get(message.data.id)?.status === 'ACTIVE';
        this.store(message.data);
        this.publish();
        if (!wasActive && message.data.status === 'ACTIVE') this.onNewPothole(message.data);
        break;
      }
      case 'cars':
        this.cars.set(message.data);
        break;
      case 'hits':
        this.onHits(message.data);
        break;
      case 'report':
        this.onReport(message.data.id, message.data.status);
        break;
      case 'reset':
        this.byId.clear();
        this.publish();
        break;
    }
  }

  private store(pothole: Pothole): void {
    const old = this.byId.get(pothole.id);
    if (!old || pothole.version >= old.version) this.byId.set(pothole.id, pothole);
  }

  /** At most 5 updates per second, even when hundreds of messages arrive. */
  private publish(): void {
    if (this.publishScheduled) return;
    this.publishScheduled = true;
    setTimeout(() => {
      this.publishScheduled = false;
      this.potholes.set(new Map(this.byId));
    }, 200);
  }
}
