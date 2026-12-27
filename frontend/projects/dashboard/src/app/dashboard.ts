import { Component, inject } from '@angular/core';
import { Api, LiveData } from '@hopa/shared';
import { LoginForm } from './login-form';
import { ReportsPanel } from './reports-panel';
import { SimulatorPanel } from './simulator-panel';

/** Login, PDF reports and, for admins, the simulator. */
@Component({
  selector: 'app-dashboard',
  imports: [LoginForm, ReportsPanel, SimulatorPanel],
  templateUrl: './dashboard.html',
  styleUrl: './dashboard.css',
})
export class Dashboard {
  protected readonly api = inject(Api);

  constructor() {
    inject(LiveData).connect();
  }
}
