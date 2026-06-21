const fs = require('node:fs');
const path = require('node:path');
const https = require('node:https');
const zlib = require('node:zlib');
const readline = require('node:readline');

const DEFAULT_URL = 'https://dumps.wikimedia.org/other/pageviews/2024/2024-01/pageviews-20240101-000000.gz';
const url = process.env.PAGEVIEWS_URL || DEFAULT_URL;
const maxRows = Number(process.env.MAX_ROWS || 150000);
const outFile = process.env.OUT_FILE || path.join(__dirname, '..', 'backend', 'data', 'query_counts.tsv');

function cleanTitle(raw) {
  let value = raw.replace(/_/g, ' ');
  try {
    value = decodeURIComponent(value);
  } catch {}
  value = value.replace(/\s+/g, ' ').trim();
  if (!value || value.length < 2 || value.length > 100) return '';
  if (value.includes(':')) return '';
  if (/^(main page|special|file|category)$/i.test(value)) return '';
  return value;
}

async function main() {
  fs.mkdirSync(path.dirname(outFile), { recursive: true });
  const writer = fs.createWriteStream(outFile, { encoding: 'utf8' });
  writer.write('query\tcount\n');
  console.log(`Downloading ${url}`);
  console.log(`Writing up to ${maxRows.toLocaleString()} rows to ${outFile}`);

  let rows = 0;
  const request = https.get(url, (response) => {
    if (response.statusCode !== 200) {
      throw new Error(`Download failed with HTTP ${response.statusCode}`);
    }
    const rl = readline.createInterface({ input: response.pipe(zlib.createGunzip()) });
    rl.on('line', (line) => {
      if (rows >= maxRows) {
        rl.close();
        response.destroy();
        return;
      }
      const parts = line.split(' ');
      if (parts.length < 4) return;
      const [project, rawTitle, countText] = parts;
      if (project !== 'en') return;
      const title = cleanTitle(rawTitle);
      const count = Number.parseInt(countText, 10);
      if (!title || !Number.isFinite(count) || count <= 0) return;
      writer.write(`${title.replace(/\t/g, ' ')}\t${count}\n`);
      rows += 1;
      if (rows % 25000 === 0) console.log(`Rows written: ${rows.toLocaleString()}`);
    });
    rl.on('close', () => {
      writer.end();
      console.log(`Done. Rows written: ${rows.toLocaleString()}`);
      if (rows < 100000) {
        console.warn('Warning: fewer than 100,000 rows were produced. Try another PAGEVIEWS_URL or increase source coverage.');
      }
    });
  });
  request.on('error', (error) => {
    writer.end();
    console.error(error);
    process.exit(1);
  });
}

main().catch((error) => {
  console.error(error);
  process.exit(1);
});