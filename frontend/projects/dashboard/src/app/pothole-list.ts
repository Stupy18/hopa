import { Component, DestroyRef, computed, effect, inject, signal } from '@angular/core';
import { LiveData, Pothole, severityName } from '@hopa/shared';

const MAX_ROWS = 25;

/** Potholes as a list, for finding a street without searching the map. A click shows it there. */
@Component({
  selector: 'app-pothole-list',
  styleUrl: './pothole-list.css',
  template: `
    @if (rows().length > 0) {
      <div class="sort" role="group" aria-label="Order">
        <button [attr.aria-pressed]="order() === 'newest'" (click)="order.set('newest')">Newest</button>
        <button [attr.aria-pressed]="order() === 'worst'" (click)="order.set('worst')">Worst</button>
      </div>
      <ol>
        @for (p of rows(); track p.id) {
          <li>
            <button (click)="live.focus(p)">
              <i [class]="p.status === 'REPAIRED' ? 'repaired' : name(p).toLowerCase()"></i>
              <span class="street">{{ live.streets().get(p.id) || 'Unnamed road' }}</span>
              <time [attr.datetime]="p.changedAt">{{ ago(p) }}</time>
              <span class="detail">{{ detail(p) }}</span>
            </button>
          </li>
        }
      </ol>
      @if (live.potholes().size > rows().length) {
        <p>Showing {{ rows().length }} of {{ live.potholes().size }}. The map shows all of them.</p>
      }
    } @else {
      <p>Potholes appear here as soon as enough cars have felt them.</p>
    }
  `,
})
export class PotholeList {
  protected readonly live = inject(LiveData);
  protected readonly order = signal<'newest' | 'worst'>('newest');
  protected readonly name = (p: Pothole) => severityName(p.severity);
  private readonly now = signal(Date.now());

  protected readonly rows = computed(() => {
    const all = [...this.live.potholes().values()];
    const sorted =
      this.order() === 'newest'
        ? all.sort((a, b) => Date.parse(b.changedAt) - Date.parse(a.changedAt))
        : all.filter((p) => p.status === 'ACTIVE').sort((a, b) => b.severity - a.severity);
    return sorted.slice(0, MAX_ROWS);
  });

  constructor() {
    const clock = setInterval(() => this.now.set(Date.now()), 10_000);
    inject(DestroyRef).onDestroy(() => clearInterval(clock));
    effect(() => this.live.loadStreets(this.rows()));
  }

  protected detail(p: Pothole): string {
    if (p.status === 'REPAIRED') return p.timesRepaired > 1 ? `Repaired ${p.timesRepaired} times` : 'Repaired';
    const felt = `${this.name(p)}, felt by ${p.reports} of ${p.passes} cars`;
    return p.timesRepaired > 0 ? `${felt}, came back after repair` : felt;
  }

  protected ago(p: Pothole): string {
    const minutes = Math.floor((this.now() - Date.parse(p.changedAt)) / 60_000);
    if (minutes < 1) return 'now';
    if (minutes < 60) return `${minutes} min`;
    if (minutes < 24 * 60) return `${Math.floor(minutes / 60)} h`;
    return new Date(p.changedAt).toLocaleDateString('en-GB', { day: 'numeric', month: 'short' });
  }
}
