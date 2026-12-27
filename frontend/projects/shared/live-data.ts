import { Service, signal } from '@angular/core';
import { LiveMessage, Pothole, ReportStatus, Rider } from './models';

const RECONNECT_MS = 2000;

/** Keeps all potholes in memory: loads them once, then applies every live message. */
@Service()
export class LiveData {
  readonly connected = signal(false);
  readonly potholes = signal<ReadonlyMap<string, Pothole>>(new Map());
  readonly cars = signal<[number, number][]>([]);
  readonly riders = signal<Rider[]>([]);

  /** Called when a pothole appears, also when a repaired one comes back. */
  onNewPothole: (pothole: Pothole) => void = () => {};
  onHits: (places: [number, number][]) => void = () => {};
  /** Shows a pothole on the map. Filled in by the map. */
  focus: (pothole: Pothole) => void = () => {};
  onReport: (id: string, status: ReportStatus) => void = () => {};

  /** Street names by pothole id. An empty text means that the street has no name. */
  readonly streets = signal<ReadonlyMap<string, string>>(new Map());
  private readonly askedStreets = new Set<string>();
  private streetQueue: Pothole[] = [];
  private streetRequests = 0;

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
      this.riders.set([]);
      setTimeout(() => this.open(), RECONNECT_MS);
    };
  }

  /** Looks up the names that are not known yet, a few at a time. */
  loadStreets(potholes: Pothole[]): void {
    const unknown = potholes.filter((p) => !this.askedStreets.has(p.id));
    unknown.forEach((p) => this.askedStreets.add(p.id));
    this.streetQueue.push(...unknown);
    while (this.streetRequests < 4 && this.streetQueue.length > 0) void this.loadNextStreets();
  }

  private async loadNextStreets(): Promise<void> {
    this.streetRequests++;
    for (let p = this.streetQueue.shift(); p; p = this.streetQueue.shift()) {
      const { id, lat, lon } = p;
      try {
        const response = await fetch(`/api/v1/streets/name?lat=${lat}&lon=${lon}`);
        if (!response.ok) throw new Error(`HTTP ${response.status}`);
        const { name } = (await response.json()) as { name: string };
        this.streets.update((known) => new Map(known).set(id, name));
      } catch {
        // Ask again later, for example when the streets have been downloaded.
        setTimeout(() => this.askedStreets.delete(id), 10_000);
      }
    }
    this.streetRequests--;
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
      case 'riders':
        this.riders.set(message.data);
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
