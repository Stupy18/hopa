import { Component, DestroyRef, inject, signal } from '@angular/core';
import { AdminApi } from './admin-api';
import { SimulatorMode, SimulatorStatus } from './models';

@Component({
  selector: 'app-simulator-panel',
  templateUrl: './simulator-panel.html',
  styleUrl: './simulator-panel.css',
})
export class SimulatorPanel {
  protected readonly api = inject(AdminApi);
  protected readonly status = signal<SimulatorStatus | undefined>(undefined);
  protected readonly error = signal('');
  protected readonly busy = signal(false);
  protected readonly mode = signal<SimulatorMode>('TRAFFIC');
  protected readonly notice = signal('');
  protected readonly cars = signal(300);
  protected readonly speed = signal(15);
  protected readonly hiddenPotholes = signal(60);
  protected readonly potholesPerSecond = signal(2);

  constructor() {
    this.api.onPlace = (lat, lon) => this.place(lat, lon);
    const timer = setInterval(() => void this.refresh(), 2000);
    inject(DestroyRef).onDestroy(() => clearInterval(timer));
    void this.refresh();
  }

  protected login(event: Event, username: string, password: string): void {
    event.preventDefault();
    void this.run(async () => {
      await this.api.login(username, password);
      this.show(await this.api.status());
    });
  }

  protected start(): void {
    const settings = {
      cars: this.cars(),
      speed: this.speed(),
      hiddenPotholes: this.hiddenPotholes(),
      potholesPerSecond: this.potholesPerSecond(),
    };
    void this.run(async () => this.show(await this.api.start(this.mode(), settings)));
  }

  private place(lat: number, lon: number): void {
    this.api.placing.set(false);
    void this.run(async () => {
      const { carsSent } = await this.api.place(lat, lon);
      this.show(await this.api.status());
      this.notice.set(
        carsSent > 0 ? `Placed. ${carsSent} cars are on their way to it.` : 'Placed. Start Traffic to send cars over it.',
      );
    });
  }

  private show(status: SimulatorStatus): void {
    this.status.set(status);
    // Only when something changed, so the markers are not redrawn every two seconds.
    if (JSON.stringify(status.placed) !== JSON.stringify(this.api.placed())) this.api.placed.set(status.placed);
  }

  protected stop(): void {
    void this.run(async () => this.show(await this.api.stop()));
  }

  protected clearMap(): void {
    if (!confirm('Stop the simulator and delete all potholes and bumps?')) return;
    void this.run(async () => {
      await this.api.clearMap();
      this.show(await this.api.status());
    });
  }

  private async run(action: () => Promise<void>): Promise<void> {
    this.busy.set(true);
    this.error.set('');
    this.notice.set('');
    try {
      await action();
    } catch (error) {
      this.error.set(error instanceof Error ? error.message : 'Something went wrong.');
    } finally {
      this.busy.set(false);
    }
  }

  private async refresh(): Promise<void> {
    if (!this.api.loggedIn() || this.busy() || document.hidden) return;
    try {
      const status = await this.api.status();
      if (!this.busy() && this.api.loggedIn()) this.show(status);
    } catch {
      // The next refresh tries again.
    }
  }
}
