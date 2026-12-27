import { NgComponentOutlet } from '@angular/common';
import { Component, OnInit, Type, input, signal } from '@angular/core';
import { loadRemoteModule } from '@angular-architects/native-federation';

/** Loads a micro frontend while the page is running. If it is down, the rest of the page still works. */
@Component({
  selector: 'shell-remote',
  imports: [NgComponentOutlet],
  template: `
    @if (loaded(); as component) {
      <ng-container *ngComponentOutlet="component" />
    } @else if (failed()) {
      <p role="alert">{{ label() }} is not available right now. Reload the page to try again.</p>
    }
  `,
  styles: `
    p {
      color: var(--muted);
      margin: 0;
      padding: 14px 0 0;
    }

    :host(.map) p {
      left: 0;
      position: absolute;
      right: 0;
      text-align: center;
      top: 50%;
    }
  `,
})
export class Remote implements OnInit {
  /** Name in federation.manifest.json. */
  readonly name = input.required<string>();
  readonly component = input.required<string>();
  readonly label = input.required<string>();
  protected readonly loaded = signal<Type<unknown> | undefined>(undefined);
  protected readonly failed = signal(false);

  async ngOnInit(): Promise<void> {
    try {
      const module = await loadRemoteModule<Record<string, Type<unknown>>>(this.name(), './Component');
      this.loaded.set(module[this.component()]);
    } catch (error) {
      console.error(`Could not load ${this.name()}`, error);
      this.failed.set(true);
    }
  }
}
