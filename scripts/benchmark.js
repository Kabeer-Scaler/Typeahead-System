const prefixes = ['a', 'an', 'app', 'b', 'ba', 'c', 'ca', 'd', 'de', 'e', 'f', 'g', 'h', 'i', 'in', 'j', 'k', 'l', 'm', 'n', 'new', 'p', 's', 'se', 't', 'w'];
const searches = ['iphone 15', 'java tutorial', 'react hooks', 'new movie', 'world cup', 'data structures'];
const baseUrl = process.env.API_URL || 'http://localhost:8080';

function percentile(values, p) {
  if (values.length === 0) return 0;
  const sorted = [...values].sort((a, b) => a - b);
  return sorted[Math.min(sorted.length - 1, Math.ceil(sorted.length * p) - 1)];
}

async function timed(url, options) {
  const start = performance.now();
  const res = await fetch(url, options);
  await res.text();
  return performance.now() - start;
}

async function main() {
  const latencies = [];
  for (let round = 0; round < 40; round++) {
    const prefix = prefixes[round % prefixes.length];
    latencies.push(await timed(`${baseUrl}/suggest?q=${encodeURIComponent(prefix)}`));
  }
  for (let i = 0; i < 300; i++) {
    const query = searches[i % searches.length];
    await fetch(`${baseUrl}/search`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ query })
    });
  }
  await new Promise((resolve) => setTimeout(resolve, 6000));
  const metrics = await fetch(`${baseUrl}/metrics`).then((res) => res.json());
  console.log(JSON.stringify({
    suggestRequests: latencies.length,
    p50Ms: Math.round(percentile(latencies, 0.50)),
    p95Ms: Math.round(percentile(latencies, 0.95)),
    backendMetrics: metrics
  }, null, 2));
}

main().catch((error) => {
  console.error(error);
  process.exit(1);
});