import { Component, computed, inject } from '@angular/core';
import { Api } from './api';
import { LiveData } from './live-data';
import { LoginForm } from './login-form';
import { BAD_FROM, SEVERE_FROM } from './models';
import { PotholeMap } from './pothole-map';
import { ReportsPanel } from './reports-panel';
import { SimulatorPanel } from './simulator-panel';

@Component({
  selector: 'app-root',
  imports: [LoginForm, PotholeMap, ReportsPanel, SimulatorPanel],
  templateUrl: './app.html',
  styleUrl: './app.css',
})
export class App {
  protected readonly api = inject(Api);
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
