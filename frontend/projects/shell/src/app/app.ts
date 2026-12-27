import { Component, computed, inject } from '@angular/core';
import { BAD_FROM, LiveData, SEVERE_FROM } from '@hopa/shared';
import { Remote } from './remote';

/** The page around the micro frontends: layout, connection state and totals. */
@Component({
  selector: 'app-root',
  imports: [Remote],
  templateUrl: './app.html',
  styleUrl: './app.css',
  host: { '[class.phone]': 'isPhone' },
})
export class App {
  /** Guests scan a QR code that leads to /phone. They see only the phone app. */
  protected readonly isPhone = location.pathname.replace(/\/$/, '') === '/phone';
  protected readonly live = inject(LiveData);
  protected readonly counts = computed(() => {
    const known = [...this.live.potholes().values()];
    const all = known.filter((p) => p.status === 'ACTIVE');
    const severe = all.filter((p) => p.severity >= SEVERE_FROM).length;
    const mild = all.filter((p) => p.severity < BAD_FROM).length;
    return { total: all.length, mild, bad: all.length - mild - severe, severe, repaired: known.length - all.length };
  });

  /** The state of the city in one sentence. */
  protected readonly summary = computed(() => {
    const { total, severe } = this.counts();
    if (total === 0) return this.live.connected() ? 'No open potholes in Cluj right now' : 'Connecting to the live map';
    const potholes = `${total} open ${total === 1 ? 'pothole' : 'potholes'} in Cluj`;
    return severe === 0 ? potholes : `${potholes}, ${severe} of them severe`;
  });

  constructor() {
    if (!this.isPhone) this.live.connect();
  }
}
