import { provideBrowserGlobalErrorListeners } from '@angular/core';
import { bootstrapApplication } from '@angular/platform-browser';
import { PotholeMap } from './app/pothole-map';

// Used only when this app is opened on its own, for development. The shell loads the component directly.
bootstrapApplication(PotholeMap, { providers: [provideBrowserGlobalErrorListeners()] }).catch((err) => console.error(err));
