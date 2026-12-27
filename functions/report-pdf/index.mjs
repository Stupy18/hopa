import { createRequire } from 'node:module';
import PDFDocument from 'pdfkit';

/**
 * AWS Lambda function: gets a report job with its potholes and streets, returns a PDF.
 * It keeps nothing and calls nobody, so it can run anywhere and any number of times.
 */
export async function handler({ job, potholes, streets }) {
  const pdf = await render(job, potholes, streets);
  return { pdfBase64: pdf.toString('base64') };
}

const require = createRequire(import.meta.url);
// The built-in PDF fonts do not have the Romanian letters ă, ș and ț.
const REGULAR = require.resolve('dejavu-fonts-ttf/ttf/DejaVuSans.ttf');
const BOLD = require.resolve('dejavu-fonts-ttf/ttf/DejaVuSans-Bold.ttf');

const MARGIN = 48;
const WIDTH = 595.28 - 2 * MARGIN; // A4
const MAP_HEIGHT = 300;
const MAX_ROWS = 25;
const INK = '#17191c';
const MUTED = '#5d656e';
const LEVELS = [
  { name: 'Severe', from: 3.5, color: '#d92b2b' },
  { name: 'Bad', from: 2.5, color: '#e87510' },
  { name: 'Mild', from: 0, color: '#d9a900' },
];
const REPAIRED = '#1f8a4c';
const levelOf = (pothole) => LEVELS.find((level) => pothole.severity >= level.from);

const dateTime = new Intl.DateTimeFormat('en-GB', {
  dateStyle: 'medium',
  timeStyle: 'short',
  timeZone: 'Europe/Bucharest',
});

function render(job, potholes, streets) {
  const doc = new PDFDocument({
    size: 'A4',
    margin: MARGIN,
    bufferPages: true,
    info: { Title: 'Hopa road report', Author: 'Hopa' },
  });
  const chunks = [];
  const done = new Promise((resolve, reject) => {
    doc.on('data', (chunk) => chunks.push(chunk));
    doc.on('end', () => resolve(Buffer.concat(chunks)));
    doc.on('error', reject);
  });
  doc.registerFont('regular', REGULAR).registerFont('bold', BOLD);

  const repaired = potholes.filter((p) => p.status === 'REPAIRED');
  const worstFirst = potholes.filter((p) => p.status !== 'REPAIRED').sort((a, b) => b.severity - a.severity || b.reports - a.reports);
  drawHeader(doc, job);
  drawSummary(doc, worstFirst, repaired);
  drawMap(doc, job, worstFirst, repaired, streets);
  drawTable(doc, worstFirst, streets);
  drawFooters(doc);
  doc.end();
  return done;
}

function drawHeader(doc, job) {
  const midLat = (job.minLat + job.maxLat) / 2;
  const km = (degrees, shrink = 1) => (degrees * 111.32 * shrink).toFixed(1);
  const size = `${km(job.maxLon - job.minLon, Math.cos((midLat * Math.PI) / 180))} x ${km(job.maxLat - job.minLat)} km`;
  doc.font('bold').fontSize(22).fillColor(INK).text('Road report, Cluj-Napoca', MARGIN, MARGIN);
  doc.font('regular').fontSize(10).fillColor(MUTED)
    .text(`${dateTime.format(new Date(job.requestedAt))}. Area: ${size}.`, { paragraphGap: 14 });
}

function drawSummary(doc, potholes, repaired) {
  const y = doc.y;
  const cells = [
    { label: potholes.length === 1 ? 'pothole' : 'potholes', count: potholes.length, color: INK },
    ...LEVELS.map((level) => ({
      label: level.name.toLowerCase(),
      count: potholes.filter((p) => levelOf(p) === level).length,
      color: level.color,
    })),
    { label: 'repaired', count: repaired.length, color: REPAIRED },
  ];
  cells.forEach((cell, i) => {
    const x = MARGIN + (i * WIDTH) / cells.length;
    doc.font('bold').fontSize(24).fillColor(cell.color).text(String(cell.count), x, y, { lineBreak: false });
    doc.font('regular').fontSize(10).fillColor(MUTED).text(cell.label, x, y + 30, { lineBreak: false });
  });
  doc.y = y + 56;
}

function drawMap(doc, job, potholes, repaired, streets) {
  const top = doc.y;
  const shrink = Math.cos((((job.minLat + job.maxLat) / 2) * Math.PI) / 180);
  const scale = Math.min(WIDTH / ((job.maxLon - job.minLon) * shrink), MAP_HEIGHT / (job.maxLat - job.minLat));
  const width = (job.maxLon - job.minLon) * shrink * scale;
  const height = (job.maxLat - job.minLat) * scale;
  const left = MARGIN + (WIDTH - width) / 2;
  const x = (lon) => left + (lon - job.minLon) * shrink * scale;
  const y = (lat) => top + (job.maxLat - lat) * scale;

  doc.save().rect(left, top, width, height).fill('#f2f3f4');
  doc.rect(left, top, width, height).clip();
  for (const { points } of streets) {
    points.forEach(([lon, lat], i) => (i === 0 ? doc.moveTo(x(lon), y(lat)) : doc.lineTo(x(lon), y(lat))));
  }
  if (streets.length > 0) doc.lineWidth(0.7).strokeColor('#b4bac1').stroke();

  repaired.forEach((pothole) => {
    doc.circle(x(pothole.lon), y(pothole.lat), 3).lineWidth(1.5).fillAndStroke('#ffffff', REPAIRED);
  });
  // Mild first, so the worst ones are on top.
  [...potholes].reverse().forEach((pothole) => {
    doc.circle(x(pothole.lon), y(pothole.lat), 3 + Math.min(pothole.severity, 5) * 0.5)
      .lineWidth(0.8).fillAndStroke(levelOf(pothole).color, '#ffffff');
  });
  doc.restore();
  doc.rect(left, top, width, height).lineWidth(0.5).strokeColor('#b4bac1').stroke();
  doc.y = top + height + 18;
}

const COLUMNS = [
  { title: '#', width: 24, value: (p, i) => String(i + 1) },
  { title: 'Street', width: 186, value: (p, i, street) => street },
  { title: 'Impact', width: 88, value: (p) => `${p.severity.toFixed(1)} g, ${levelOf(p).name.toLowerCase()}` },
  { title: 'Felt by', width: 82, value: (p) => `${p.reports} of ${p.passes} cars` },
  { title: 'Position', width: 119, value: (p) => `${p.lat.toFixed(5)}, ${p.lon.toFixed(5)}` },
];
const ROW_HEIGHT = 17;

function drawTable(doc, potholes, streets) {
  if (potholes.length === 0) {
    doc.font('regular').fontSize(11).fillColor(INK).text('There are no known potholes in this area.', MARGIN, doc.y);
    return;
  }
  const bottom = doc.page.height - MARGIN - 20;
  if (doc.y + 90 > bottom) doc.addPage();
  const title = potholes.length > MAX_ROWS ? `The ${MAX_ROWS} worst potholes` : 'Potholes, worst first';
  doc.font('bold').fontSize(13).fillColor(INK).text(title, MARGIN, doc.y);
  let y = doc.y + 6;
  const row = (values, font, color, link) => {
    let x = MARGIN;
    values.forEach((value, i) => {
      const last = i === values.length - 1;
      doc.font(font).fontSize(9).fillColor(link && last ? '#1a5fb4' : color)
        .text(value, x, y, { width: COLUMNS[i].width - 6, height: 12, ellipsis: true, link: last ? link : undefined });
      x += COLUMNS[i].width;
    });
    y += ROW_HEIGHT;
  };
  const header = () => {
    row(COLUMNS.map((c) => c.title), 'bold', MUTED);
    doc.moveTo(MARGIN, y - 4).lineTo(MARGIN + WIDTH, y - 4).lineWidth(0.5).strokeColor('#b4bac1').stroke();
  };
  header();
  const named = streets.filter((street) => street.name);
  potholes.slice(0, MAX_ROWS).forEach((pothole, i) => {
    if (y + ROW_HEIGHT > bottom) {
      doc.addPage();
      y = MARGIN;
      header();
    }
    const link = `https://www.openstreetmap.org/?mlat=${pothole.lat}&mlon=${pothole.lon}#map=18/${pothole.lat}/${pothole.lon}`;
    row(COLUMNS.map((c) => c.value(pothole, i, closestStreet(pothole, named))), 'regular', INK, link);
  });
}

function drawFooters(doc) {
  const { start, count } = doc.bufferedPageRange();
  for (let page = start; page < start + count; page++) {
    doc.switchToPage(page);
    doc.page.margins.bottom = 0; // otherwise text this low starts a new page
    doc.font('regular').fontSize(8).fillColor(MUTED)
      .text(`Made by Hopa. Map data © OpenStreetMap contributors. Page ${page + 1} of ${count}`,
        MARGIN, doc.page.height - MARGIN, { width: WIDTH, lineBreak: false });
  }
}

/** Name of the street within 40 m, or a dash. */
export function closestStreet({ lat, lon }, streets) {
  const shrink = Math.cos((lat * Math.PI) / 180);
  let best = 40 / 111_320;
  let name = '-';
  for (const street of streets) {
    for (let i = 1; i < street.points.length; i++) {
      const [aLon, aLat] = street.points[i - 1];
      const [bLon, bLat] = street.points[i];
      const dx = (bLon - aLon) * shrink;
      const dy = bLat - aLat;
      const px = (lon - aLon) * shrink;
      const py = lat - aLat;
      const t = Math.max(0, Math.min(1, (px * dx + py * dy) / (dx * dx + dy * dy || 1)));
      const distance = Math.hypot(px - t * dx, py - t * dy);
      if (distance < best) {
        best = distance;
        name = street.name;
      }
    }
  }
  return name;
}
