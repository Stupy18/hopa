import { fromPackageJson, withNativeFederation } from '@angular-architects/native-federation/config';

export default withNativeFederation({
  name: 'dashboard',

  exposes: {
    './Component': './projects/dashboard/src/app/dashboard.ts',
  },

  // One copy of Angular for the whole page. @hopa/shared is shared too, because of "paths" in tsconfig.json.
  shared: fromPackageJson().patch(['@angular/*'], { includeSecondaries: { keepAll: true } }),

  // Only the map uses MapLibre, so it stays inside that app.
  skip: ['maplibre-gl', 'rxjs/ajax', 'rxjs/fetch', 'rxjs/testing', 'rxjs/webSocket'],

  features: {
    denseChunking: true,
    denseExternals: true,
    strictImports: false,
  },
});
