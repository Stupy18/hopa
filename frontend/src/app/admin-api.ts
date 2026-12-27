import { Service, signal } from '@angular/core';
import { PlacedPothole, SimulatorMode, SimulatorStatus, TrafficSettings } from './models';

const TOKEN_KEY = 'hopa-token';

/** Login and simulator controls. */
@Service()
export class AdminApi {
  private readonly token = signal(sessionStorage.getItem(TOKEN_KEY));
  readonly loggedIn = () => this.token() !== null;
  readonly placed = signal<PlacedPothole[]>([]);
  /** Set while the next click on the map places a pothole. */
  readonly placing = signal(false);
  onPlace: (lat: number, lon: number) => void = () => {};

  async login(username: string, password: string): Promise<void> {
    const { token, role } = await this.send<{ token: string; role: string }>('POST', '/auth/login', {
      username,
      password,
    });
    if (role !== 'ADMIN') throw new Error('This account cannot control the simulator.');
    sessionStorage.setItem(TOKEN_KEY, token);
    this.token.set(token);
  }

  logout(): void {
    sessionStorage.removeItem(TOKEN_KEY);
    this.token.set(null);
    this.placed.set([]);
    this.placing.set(false);
  }

  status(): Promise<SimulatorStatus> {
    return this.send('GET', '/admin/simulator');
  }

  start(mode: SimulatorMode, settings: TrafficSettings): Promise<SimulatorStatus> {
    return this.send('POST', '/admin/simulator/start', { mode, ...settings });
  }

  place(lat: number, lon: number): Promise<PlacedPothole & { carsSent: number }> {
    return this.send('POST', '/admin/simulator/potholes', { lat, lon });
  }

  stop(): Promise<SimulatorStatus> {
    return this.send('POST', '/admin/simulator/stop');
  }

  clearMap(): Promise<void> {
    return this.send('DELETE', '/admin/data');
  }

  private async send<T>(method: string, path: string, body?: unknown): Promise<T> {
    const token = this.token();
    const response = await fetch(`/api/v1${path}`, {
      method,
      headers: {
        ...(body ? { 'Content-Type': 'application/json' } : {}),
        ...(token ? { Authorization: `Bearer ${token}` } : {}),
      },
      body: body ? JSON.stringify(body) : undefined,
    });
    const text = await response.text();
    if (response.ok) return (text ? JSON.parse(text) : undefined) as T;
    if (response.status === 401 && token) {
      this.logout();
      throw new Error('Your login has expired. Please log in again.');
    }
    throw new Error(readDetail(text) ?? `The server answered with error ${response.status}.`);
  }
}

function readDetail(text: string): string | undefined {
  try {
    return (JSON.parse(text) as { detail?: string }).detail;
  } catch {
    return undefined;
  }
}
