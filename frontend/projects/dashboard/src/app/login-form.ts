import { Component, inject, signal } from '@angular/core';
import { Api } from '@hopa/shared';

@Component({
  selector: 'app-login-form',
  styleUrl: './panel.css',
  template: `
    <form (submit)="login($event, username.value, password.value)">
      <label>Username <input #username autocomplete="username" required /></label>
      <label>Password <input #password type="password" autocomplete="current-password" required /></label>
      <button class="primary" [disabled]="busy()">Log in</button>
      @if (error()) {
        <p class="error" role="alert">{{ error() }}</p>
      }
    </form>
  `,
})
export class LoginForm {
  private readonly api = inject(Api);
  protected readonly busy = signal(false);
  protected readonly error = signal('');

  protected async login(event: Event, username: string, password: string): Promise<void> {
    event.preventDefault();
    this.busy.set(true);
    this.error.set('');
    try {
      await this.api.login(username, password);
    } catch (error) {
      this.error.set(error instanceof Error ? error.message : 'Something went wrong.');
    } finally {
      this.busy.set(false);
    }
  }
}
