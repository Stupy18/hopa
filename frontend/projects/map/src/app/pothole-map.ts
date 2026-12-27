import { Component, DestroyRef, ElementRef, ViewEncapsulation, afterNextRender, effect, inject, signal, viewChild } from '@angular/core';
import { GeoJSONSource, Map as MapLibre, Marker, NavigationControl, Popup, setWorkerUrl } from 'maplibre-gl';
import type { ExpressionSpecification } from 'maplibre-gl';
import { Api, LiveData, BAD_FROM, Pothole, SEVERE_FROM, severityName } from '@hopa/shared';
import { BAD, INK, MILD, REPAIRED, SEVERE, SIGN } from './colors';

/** Free OpenStreetMap-based map, no key needed. Pale, so the potholes stand out. */
const MAP_STYLE = 'https://tiles.openfreemap.org/styles/positron';
const CLUJ: [number, number] = [23.5899, 46.7694];
const MAX_RIPPLES = 30;
const MAX_HITS = 60;

const colorBy = (property: string): ExpressionSpecification => [
  'step', ['get', property], MILD, BAD_FROM, BAD, SEVERE_FROM, SEVERE,
];

@Component({
  selector: 'app-pothole-map',
  template: '<div #container class="map"></div>',
  styleUrl: './pothole-map.css',
  // MapLibre creates its own elements, which scoped styles would not reach.
  encapsulation: ViewEncapsulation.None,
})
export class PotholeMap {
  private readonly live = inject(LiveData);
  private readonly api = inject(Api);
  private readonly container = viewChild.required<ElementRef<HTMLElement>>('container');
  private readonly map = signal<MapLibre | undefined>(undefined);
  private popup?: { pothole: Pothole; view: Popup };
  private placedMarkers: Marker[] = [];
  private readonly shown = { 'new-pothole': 0, hit: 0 };

  constructor() {
    this.live.connect();
    const destroyRef = inject(DestroyRef);
    afterNextRender(() => {
      const map = this.create();
      destroyRef.onDestroy(() => map.remove());
    });

    effect(() => {
      const potholes = this.live.potholes();
      const all = [...potholes.values()];
      this.map()?.getSource<GeoJSONSource>('potholes')?.setData(toPoints(all.filter((p) => p.status === 'ACTIVE')));
      this.map()?.getSource<GeoJSONSource>('repaired')?.setData(toPoints(all.filter((p) => p.status === 'REPAIRED')));
      this.refreshPopup(potholes);
    });

    // The street name may arrive after the popup was opened.
    effect(() => {
      const streets = this.live.streets();
      const title = this.popup?.view.getElement()?.querySelector('strong');
      const name = this.popup && streets.get(this.popup.pothole.id);
      if (title && name) title.textContent = name;
    });

    effect(() => {
      const cars = this.live.cars();
      this.map()?.getSource<GeoJSONSource>('cars')?.setData({
        type: 'Feature',
        geometry: { type: 'MultiPoint', coordinates: cars },
        properties: {},
      });
    });

    effect(() => {
      const riders = this.live.riders();
      this.map()?.getSource<GeoJSONSource>('riders')?.setData({
        type: 'FeatureCollection',
        features: riders.map((rider) => ({
          type: 'Feature',
          geometry: { type: 'Point', coordinates: [rider.lon, rider.lat] },
          properties: { name: rider.name },
        })),
      });
    });

    effect(() => {
      const map = this.map();
      const placed = this.api.placed();
      if (!map) return;
      this.placedMarkers.forEach((marker) => marker.remove());
      this.placedMarkers = placed.map((p) => {
        const element = document.createElement('div');
        element.className = 'placed-pothole';
        return new Marker({ element }).setLngLat([p.lon, p.lat]).addTo(map);
      });
    });

    effect(() => {
      const canvas = this.map()?.getCanvas();
      if (canvas) canvas.style.cursor = this.api.placing() ? 'crosshair' : '';
    });
  }

  private create(): MapLibre {
    // Copied next to this app by angular.json. The page itself may come from the shell's address.
    setWorkerUrl(new URL('maplibre/maplibre-gl-worker.mjs', import.meta.url).href);
    const map = new MapLibre({
      container: this.container().nativeElement,
      style: MAP_STYLE,
      center: CLUJ,
      zoom: 12.5,
      attributionControl: { compact: false },
    });
    map.addControl(new NavigationControl({ showCompass: false }), 'bottom-right');
    map.on('load', () => {
      this.addLayers(map);
      this.addClicks(map);
      this.api.mapArea = () => {
        const bounds = map.getBounds();
        return { minLon: bounds.getWest(), minLat: bounds.getSouth(), maxLon: bounds.getEast(), maxLat: bounds.getNorth() };
      };
      this.live.focus = (p) => {
        map.getContainer().scrollIntoView({ block: 'nearest' }); // on phones, the list is below the map
        map.flyTo({ center: [p.lon, p.lat], zoom: Math.max(map.getZoom(), 16) });
        this.openPopup(map, p);
      };
      this.live.onNewPothole = (p) => this.flash(map, [p.lon, p.lat], 'new-pothole', MAX_RIPPLES, 3600);
      this.live.onHits = (places) => {
        for (const place of places) {
          if (map.getBounds().contains(place)) this.flash(map, place, 'hit', MAX_HITS, 700);
        }
      };
      this.map.set(map);
    });
    return map;
  }

  private addLayers(map: MapLibre): void {
    const nothing = { type: 'FeatureCollection' as const, features: [] };
    map.addSource('cars', { type: 'geojson', data: nothing });
    map.addLayer({
      id: 'cars', type: 'circle', source: 'cars',
      paint: { 'circle-radius': ['interpolate', ['linear'], ['zoom'], 11, 1.6, 16, 5], 'circle-color': SIGN, 'circle-opacity': 0.6 },
    });

    map.addSource('repaired', { type: 'geojson', data: nothing });
    map.addLayer({
      id: 'repaired', type: 'circle', source: 'repaired',
      paint: {
        'circle-radius': ['interpolate', ['linear'], ['zoom'], 11, 3, 16, 6],
        'circle-color': '#ffffff', 'circle-stroke-width': 3, 'circle-stroke-color': REPAIRED,
      },
    });

    map.addSource('potholes', {
      type: 'geojson', data: nothing,
      cluster: true, clusterRadius: 45, clusterMaxZoom: 14,
      clusterProperties: { worst: ['max', ['get', 'severity']] },
    });
    map.addLayer({
      id: 'clusters', type: 'circle', source: 'potholes', filter: ['has', 'point_count'],
      paint: {
        'circle-color': colorBy('worst'),
        'circle-radius': ['step', ['get', 'point_count'], 15, 10, 20, 50, 27],
        'circle-stroke-width': 1.5, 'circle-stroke-color': INK,
      },
    });
    map.addLayer({
      id: 'cluster-counts', type: 'symbol', source: 'potholes', filter: ['has', 'point_count'],
      layout: { 'text-field': ['get', 'point_count_abbreviated'], 'text-font': ['Noto Sans Bold'], 'text-size': 14, 'text-allow-overlap': true },
      // White is not readable on yellow.
      paint: { 'text-color': ['step', ['get', 'worst'], INK, BAD_FROM, '#ffffff'] },
    });
    map.addLayer({
      id: 'potholes', type: 'circle', source: 'potholes', filter: ['!', ['has', 'point_count']],
      paint: {
        'circle-color': colorBy('severity'),
        'circle-radius': ['interpolate', ['linear'], ['get', 'severity'], 1.2, 6, 5, 12],
        'circle-stroke-width': 1.5, 'circle-stroke-color': INK,
      },
    });

    map.addSource('riders', { type: 'geojson', data: nothing });
    map.addLayer({
      id: 'riders', type: 'circle', source: 'riders',
      paint: { 'circle-radius': 8, 'circle-color': SIGN, 'circle-stroke-width': 3, 'circle-stroke-color': '#ffffff' },
    });
    map.addLayer({
      id: 'rider-names', type: 'symbol', source: 'riders',
      layout: {
        'text-field': ['get', 'name'], 'text-font': ['Noto Sans Bold'], 'text-size': 15,
        'text-anchor': 'bottom', 'text-offset': [0, -0.9], 'text-allow-overlap': true,
      },
      paint: { 'text-color': SIGN, 'text-halo-color': '#ffffff', 'text-halo-width': 2.5 },
    });
  }

  private addClicks(map: MapLibre): void {
    map.on('click', (event) => {
      if (this.api.placing()) this.api.onPlace(event.lngLat.lat, event.lngLat.lng);
    });
    map.on('click', 'clusters', async (event) => {
      if (this.api.placing()) return;
      const feature = event.features?.[0];
      if (!feature || feature.geometry.type !== 'Point') return;
      const zoom = await map.getSource<GeoJSONSource>('potholes')!.getClusterExpansionZoom(feature.properties['cluster_id']);
      map.easeTo({ center: feature.geometry.coordinates as [number, number], zoom });
    });
    map.on('click', ['potholes', 'repaired'], (event) => {
      if (this.api.placing()) return;
      const pothole = this.live.potholes().get(event.features?.[0]?.properties['id']);
      if (!pothole) return;
      this.openPopup(map, pothole);
    });
    for (const layer of ['clusters', 'potholes', 'repaired']) {
      map.on('mouseenter', layer, () => {
        if (!this.api.placing()) map.getCanvas().style.cursor = 'pointer';
      });
      map.on('mouseleave', layer, () => {
        if (!this.api.placing()) map.getCanvas().style.cursor = '';
      });
    }
  }

  private openPopup(map: MapLibre, pothole: Pothole): void {
    this.popup?.view.remove();
    this.live.loadStreets([pothole]);
    const view = new Popup({ maxWidth: '300px', offset: 12 })
      .setLngLat([pothole.lon, pothole.lat])
      .setDOMContent(this.describe(pothole))
      .addTo(map);
    this.popup = { pothole, view };
  }

  /** Closes the popup when its pothole was deleted, and rewrites it when it was repaired or came back. */
  private refreshPopup(potholes: ReadonlyMap<string, Pothole>): void {
    if (!this.popup) return;
    const now = potholes.get(this.popup.pothole.id);
    if (!now) {
      this.popup.view.remove();
      this.popup = undefined;
    } else if (now.status !== this.popup.pothole.status) {
      this.popup.pothole = now;
      this.popup.view.setDOMContent(this.describe(now));
    }
  }

  private describe(pothole: Pothole): HTMLElement {
    const box = describe(pothole, this.live.streets().get(pothole.id));
    if (this.api.isAdmin() && pothole.status === 'ACTIVE') {
      const button = document.createElement('button');
      const message = document.createElement('div');
      button.textContent = 'Repair this road';
      message.setAttribute('role', 'status');
      button.onclick = async () => {
        button.disabled = true;
        try {
          const { carsSent } = await this.api.repair(pothole.lat, pothole.lon);
          button.remove();
          message.textContent = `Repaired. ${carsSent} cars are on their way to check it.`;
        } catch (error) {
          button.disabled = false;
          message.textContent = error instanceof Error ? error.message : 'Something went wrong.';
        }
      };
      box.append(button, message);
    }
    return box;
  }

  /** A short animation on the map. Skipped when too many are already visible. */
  private flash(map: MapLibre, place: [number, number], kind: 'new-pothole' | 'hit', limit: number, ms: number): void {
    if (this.shown[kind] >= limit) return;
    this.shown[kind]++;
    const element = document.createElement('div');
    element.className = kind;
    const marker = new Marker({ element }).setLngLat(place).addTo(map);
    setTimeout(() => {
      marker.remove();
      this.shown[kind]--;
    }, ms);
  }
}

function toPoints(potholes: Pothole[]): Parameters<GeoJSONSource['setData']>[0] {
  return {
    type: 'FeatureCollection',
    features: potholes.map((p) => ({
      type: 'Feature',
      geometry: { type: 'Point', coordinates: [p.lon, p.lat] },
      properties: { id: p.id, severity: p.severity },
    })),
  };
}

function describe(pothole: Pothole, street?: string): HTMLElement {
  const box = document.createElement('div');
  const title = document.createElement('strong');
  title.textContent = street || 'Unnamed road';
  box.append(title);
  const time = (iso: string) => new Date(iso).toLocaleString('en-GB', { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' });
  const lines =
    pothole.status === 'REPAIRED'
      ? [`Repaired since ${time(pothole.changedAt)}`]
      : [
          `${severityName(pothole.severity)}, ${pothole.severity.toFixed(1)} g on average`,
          `Felt by ${pothole.reports} of ${pothole.passes} cars`,
          `Here since ${time(pothole.changedAt)}`,
        ];
  if (pothole.timesRepaired > 0) {
    lines.push(pothole.timesRepaired === 1 ? 'Repaired once' : `Repaired ${pothole.timesRepaired} times`);
  }
  for (const line of lines) {
    const row = document.createElement('div');
    row.textContent = line;
    box.append(row);
  }
  return box;
}
