import { Component, DestroyRef, inject, signal } from '@angular/core';
import { Api } from './api';
import { LiveData } from './live-data';
import { Report } from './models';

const LABELS = { QUEUED: 'Waiting', WORKING: 'Being made', DONE: 'Ready', FAILED: 'Failed' };
const CHECK_MS = 10_000;

@Component({
  selector: 'app-reports-panel',
  styleUrl: './panel.css',
  template: `
    <button class="wide first" (click)="create()" [disabled]="busy()">Create PDF report of this map view</button>
    @if (reports().length > 0) {
      <ul class="reports">
        @for (report of reports(); track report.id) {
          <li>
            <span>{{ time(report) }}</span>
            @if (report.status === 'DONE') {
              <button class="primary" (click)="download(report)">Download</button>
            } @else {
              <span class="note">{{ labels[report.status] }}</span>
            }
          </li>
        }
      </ul>
    } @else {
      <p class="note">Zoom to the part of the city you want in the report.</p>
    }
    <p class="note" role="status">{{ notice() }}</p>
    @if (error()) {
      <p class="error" role="alert">{{ error() }}</p>
    }
  `,
})
export class ReportsPanel {
  private readonly api = inject(Api);
  protected readonly labels = LABELS;
  protected readonly reports = signal<Report[]>([]);
  protected readonly busy = signal(false);
  protected readonly notice = signal('');
  protected readonly error = signal('');

  constructor() {
    const live = inject(LiveData);
    live.onReport = (id, status) => {
      // The message goes to everybody, so ignore other people's reports.
      if (!this.reports().some((r) => r.id === id)) return;
      this.reports.update((all) => all.map((r) => (r.id === id ? { ...r, status } : r)));
      this.notice.set(status === 'DONE' ? 'Your report is ready.' : 'The report could not be made. Please try again.');
    };
    // In case a live message was missed, for example during a reconnect.
    const timer = setInterval(() => {
      if (this.reports().some((r) => r.status === 'QUEUED' || r.status === 'WORKING')) void this.refresh();
    }, CHECK_MS);
    inject(DestroyRef).onDestroy(() => {
      clearInterval(timer);
      live.onReport = () => {};
    });
    void this.refresh();
  }

  protected create(): Promise<void> {
    return this.run(async () => {
      const area = this.api.mapArea();
      if (!area) throw new Error('The map is still loading.');
      const report = await this.api.requestReport(area);
      this.reports.update((all) => [report, ...all].slice(0, 5));
    });
  }

  protected download(report: Report): Promise<void> {
    return this.run(() => this.api.downloadReport(report));
  }

  protected time(report: Report): string {
    return new Date(report.requestedAt).toLocaleString([], { dateStyle: 'medium', timeStyle: 'short' });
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
    try {
      const saved = await this.api.reports();
      const known = new Set(saved.map((r) => r.id));
      const waiting = this.reports().filter((r) => r.status === 'QUEUED' && !known.has(r.id));
      this.reports.set([...waiting, ...saved].slice(0, 5));
    } catch {
      // The next check tries again.
    }
  }
}
