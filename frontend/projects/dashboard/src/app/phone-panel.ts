import { Component, inject, signal } from '@angular/core';
import { Api } from '@hopa/shared';
import { renderSVG } from 'uqr';

const LOCAL_NAMES = ['localhost', '127.0.0.1', '[::1]'];

/** Shows a QR code that lets guests join with their phone. */
@Component({
  selector: 'app-phone-panel',
  styleUrl: './panel.css',
  template: `
    <div class="stack">
      @if (link(); as url) {
        @if (local) {
          <p>
            Phones cannot reach "localhost". Open Hopa through its https address to get a QR code; the README
            explains how. To try it on this computer, <a [href]="url" target="_blank">open the phone page</a>.
          </p>
        } @else {
          <img class="qr" [src]="qr()" alt="QR code for the phone page" />
          <p>Scan it with a phone camera. It works until {{ until() }}.</p>
        }
      } @else {
        <p class="note">Guests ride along in a simulated car. When they shake their phone, the car hits a pothole.</p>
      }
      <button [class.primary]="!link()" (click)="invite()" [disabled]="busy()">
        {{ link() ? 'New invitation' : 'Invite phones' }}
      </button>
      @if (error()) {
        <p class="error" role="alert">{{ error() }}</p>
      }
    </div>
  `,
})
export class PhonePanel {
  private readonly api = inject(Api);
  protected readonly local = LOCAL_NAMES.includes(location.hostname);
  protected readonly link = signal('');
  protected readonly qr = signal('');
  protected readonly until = signal('');
  protected readonly busy = signal(false);
  protected readonly error = signal('');

  protected async invite(): Promise<void> {
    this.busy.set(true);
    this.error.set('');
    try {
      const { token, expiresAt } = await this.api.invitePhones();
      // After the # it is never sent to a server or written to a log.
      const link = `${location.origin}/phone#${token}`;
      this.qr.set(`data:image/svg+xml,${encodeURIComponent(renderSVG(link, { border: 2 }))}`);
      this.until.set(new Date(expiresAt).toLocaleTimeString('en-GB', { timeStyle: 'short' }));
      this.link.set(link);
    } catch (error) {
      this.error.set(error instanceof Error ? error.message : 'Something went wrong.');
    } finally {
      this.busy.set(false);
    }
  }
}
