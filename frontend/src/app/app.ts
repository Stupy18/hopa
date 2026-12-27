import { Component, computed, inject } from '@angular/core';
import { LiveData } from './live-data';
import { BAD_FROM, SEVERE_FROM } from './models';
import { PotholeMap } from './pothole-map';
import { SimulatorPanel } from './simulator-panel';

@Component({
  selector: 'app-root',
  imports: [PotholeMap, SimulatorPanel],
  templateUrl: './app.html',
  styleUrl: './app.css',
})
export class App {
  protected readonly live = inject(LiveData);
  protected readonly counts = computed(() => {
    const all = [...this.live.potholes().values()];
    const severe = all.filter((p) => p.severity >= SEVERE_FROM).length;
    const mild = all.filter((p) => p.severity < BAD_FROM).length;
    return { total: all.length, mild, bad: all.length - mild - severe, severe };
  });

  constructor() {
    this.live.connect();
  }
}
