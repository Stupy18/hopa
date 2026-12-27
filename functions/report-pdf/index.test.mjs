import assert from 'node:assert/strict';
import { test } from 'node:test';
import { closestStreet, handler } from './index.mjs';

const job = { requestedAt: '2026-12-27T14:00:00Z', minLon: 23.58, minLat: 46.76, maxLon: 23.61, maxLat: 46.78 };
const streets = [
  { name: 'Strada Horea', points: [[23.588, 46.775], [23.5885, 46.78]] },
  { name: 'Piața Unirii', points: [[23.589, 46.769], [23.591, 46.769]] },
];
const pothole = (lat, lon, severity) => ({ lat, lon, severity, status: 'ACTIVE', reports: 5, passes: 7 });

const isPdf = async (event) => {
  const { pdfBase64 } = await handler(event);
  return Buffer.from(pdfBase64, 'base64').subarray(0, 5).toString() === '%PDF-';
};

test('finds the closest street, but not one far away', () => {
  assert.equal(closestStreet(pothole(46.7691, 23.59, 4), streets), 'Piața Unirii');
  assert.equal(closestStreet(pothole(46.765, 23.6, 4), streets), '-');
});

test('makes a PDF, also without potholes or streets', async () => {
  const many = Array.from({ length: 60 }, (_, i) => pothole(46.7601 + i * 0.0003, 23.5801 + i * 0.0004, 1.5 + (i % 7) * 0.5));
  assert.ok(await isPdf({ job, potholes: [...many, { ...many[0], status: 'REPAIRED' }], streets }));
  assert.ok(await isPdf({ job, potholes: [], streets: [] }));
});
