import { Service, signal } from '@angular/core';
import { MapArea, PlacedPothole, Report, SimulatorMode, SimulatorStatus, TrafficSettings } from './models';

const TOKEN_KEY = 'hopa-token';
const ROLE_KEY = 'hopa-role';

/** Login, simulator controls and reports. */
@Service()
export class Api {
  private readonly token = signal(sessionStorage.getItem(ROLE_KEY) && sessionStorage.getItem(TOKEN_KEY));
  readonly loggedIn = () => this.token() !== null;
  private readonly role = signal(sessionStorage.getItem(ROLE_KEY));
  readonly isAdmin = () => this.loggedIn() && this.role() === 'ADMIN';
  /** The part of the city that is visible now. Filled in by the map. */
  mapArea: () => MapArea | undefined = () => undefined;
  readonly placed = signal<PlacedPothole[]>([]);
  /** Set while the next click on the map places a pothole. */
  readonly placing = signal(false);
  onPlace: (lat: number, lon: number) => void = () => {};

  async login(username: string, password: string): Promise<void> {
    const { token, role } = await this.send<{ token: string; role: string }>('POST', '/auth/login', {
      username,
      password,
    });
    sessionStorage.setItem(TOKEN_KEY, token);
    sessionStorage.setItem(ROLE_KEY, role);
    this.role.set(role);
    this.token.set(token);
  }

  logout(): void {
    sessionStorage.removeItem(TOKEN_KEY);
    sessionStorage.removeItem(ROLE_KEY);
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

  /** Fixes the road in the simulator. The map learns about it only from the cars. */
  repair(lat: number, lon: number): Promise<{ carsSent: number }> {
    return this.send('POST', '/admin/simulator/repairs', { lat, lon });
  }

  stop(): Promise<SimulatorStatus> {
    return this.send('POST', '/admin/simulator/stop');
  }

  clearMap(): Promise<void> {
    return this.send('DELETE', '/admin/data');
  }

  /** A token for guests with a phone. It expires after two hours. */
  invitePhones(): Promise<{ token: string; expiresAt: string }> {
    return this.send('POST', '/admin/phone-invites');
  }

  requestReport(area: MapArea): Promise<Report> {
    return this.send('POST', '/reports', area);
  }

  reports(): Promise<Report[]> {
    return this.send('GET', '/reports');
  }

  async downloadReport(report: Report): Promise<void> {
    const response = await this.request('GET', `/reports/${report.id}/pdf`);
    const link = document.createElement('a');
    link.href = URL.createObjectURL(await response.blob());
    link.download = `hopa-report-${report.requestedAt.slice(0, 16).replace(/[T:]/g, '-')}.pdf`;
    link.click();
    setTimeout(() => URL.revokeObjectURL(link.href), 60_000);
  }

  private async send<T>(method: string, path: string, body?: unknown): Promise<T> {
    const text = await (await this.request(method, path, body)).text();
    return (text ? JSON.parse(text) : undefined) as T;
  }

  /** Returns only successful answers; everything else becomes an Error with a readable message. */
  private async request(method: string, path: string, body?: unknown): Promise<Response> {
    const token = this.token();
    const response = await fetch(`/api/v1${path}`, {
      method,
      headers: {
        ...(body ? { 'Content-Type': 'application/json' } : {}),
        ...(token ? { Authorization: `Bearer ${token}` } : {}),
      },
      body: body ? JSON.stringify(body) : undefined,
    });
    if (response.ok) return response;
    const text = await response.text();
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
