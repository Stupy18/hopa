import { Component, computed, effect, inject, signal, untracked } from '@angular/core';
import { Api, LiveData } from '@hopa/shared';
import { LoginForm } from './login-form';
import { PhonePanel } from './phone-panel';
import { PotholeList } from './pothole-list';
import { ReportsPanel } from './reports-panel';
import { SimulatorPanel } from './simulator-panel';

type Tab = 'Potholes' | 'Log in' | 'Reports' | 'Simulator' | 'Phones';

/** The list of potholes for everyone; reports after login; simulator and phones for admins. */
@Component({
  selector: 'app-dashboard',
  imports: [LoginForm, PhonePanel, PotholeList, ReportsPanel, SimulatorPanel],
  templateUrl: './dashboard.html',
  styleUrl: './dashboard.css',
})
export class Dashboard {
  protected readonly api = inject(Api);
  protected readonly open = signal<Tab>('Potholes');
  protected readonly tabs = computed<Tab[]>(() => {
    if (!this.api.loggedIn()) return ['Potholes', 'Log in'];
    return this.api.isAdmin() ? ['Potholes', 'Reports', 'Simulator', 'Phones'] : ['Potholes', 'Reports'];
  });

  constructor() {
    inject(LiveData).connect();
    // After login or logout, the open tab may no longer exist.
    effect(() => {
      const tabs = this.tabs();
      const open = untracked(this.open);
      if (!tabs.includes(open)) this.open.set(open === 'Log in' ? tabs[tabs.length > 2 ? 2 : 1] : 'Potholes');
    });
  }

  protected logout(): void {
    this.api.logout();
  }
}
