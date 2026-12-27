import { provideBrowserGlobalErrorListeners } from '@angular/core';
import { bootstrapApplication } from '@angular/platform-browser';
import { Dashboard } from './app/dashboard';

// Used only when this app is opened on its own, for development. The shell loads the component directly.
bootstrapApplication(Dashboard, { providers: [provideBrowserGlobalErrorListeners()] }).catch((err) => console.error(err));
