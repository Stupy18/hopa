import { Component, computed, inject } from '@angular/core';
import { BAD_FROM, LiveData, SEVERE_FROM } from '@hopa/shared';
import { Remote } from './remote';

/** The page around the micro frontends: layout, connection state and totals. */
@Component({
  selector: 'app-root',
  imports: [Remote],
  templateUrl: './app.html',
  styleUrl: './app.css',
})
export class App {
  protected readonly live = inject(LiveData);
  protected readonly counts = computed(() => {
    const known = [...this.live.potholes().values()];
    const all = known.filter((p) => p.status === 'ACTIVE');
    const severe = all.filter((p) => p.severity >= SEVERE_FROM).length;
    const mild = all.filter((p) => p.severity < BAD_FROM).length;
    return { total: all.length, mild, bad: all.length - mild - severe, severe, repaired: known.length - all.length };
  });

  constructor() {
    this.live.connect();
  }
}
