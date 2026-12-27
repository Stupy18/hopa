import { provideBrowserGlobalErrorListeners } from '@angular/core';
import { bootstrapApplication } from '@angular/platform-browser';
import { Phone } from './app/phone';

// Used only when this app is opened on its own, for development. The shell loads the component directly.
bootstrapApplication(Phone, { providers: [provideBrowserGlobalErrorListeners()] }).catch((err) => console.error(err));
