import React from 'react';
import { createRoot } from 'react-dom/client';
import { Activity, Database, Loader2, Search, Server, Zap } from 'lucide-react';
import './styles.css';

const API = '';
const DEBOUNCE_MS = 250;

function App() {
  const [query, setQuery] = React.useState('');
  const [suggestions, setSuggestions] = React.useState([]);
  const [trending, setTrending] = React.useState([]);
  const [metrics, setMetrics] = React.useState(null);
  const [debug, setDebug] = React.useState(null);
  const [message, setMessage] = React.useState('');
  const [loading, setLoading] = React.useState(false);
  const [error, setError] = React.useState('');
  const [activeIndex, setActiveIndex] = React.useState(-1);

  React.useEffect(() => {
    refreshTrending();
    refreshMetrics();
    const id = setInterval(refreshMetrics, 5000);
    return () => clearInterval(id);
  }, []);

  React.useEffect(() => {
    setActiveIndex(-1);
    setError('');
    const normalized = query.trim();
    if (!normalized) {
      setSuggestions([]);
      setDebug(null);
      return;
    }
    const controller = new AbortController();
    const id = setTimeout(async () => {
      setLoading(true);
      try {
        const [suggestRes, debugRes] = await Promise.all([
          fetch(`${API}/suggest?q=${encodeURIComponent(normalized)}`, { signal: controller.signal }),
          fetch(`${API}/cache/debug?prefix=${encodeURIComponent(normalized)}`, { signal: controller.signal })
        ]);
        if (!suggestRes.ok || !debugRes.ok) throw new Error('Backend request failed');
        setSuggestions(await suggestRes.json());
        setDebug(await debugRes.json());
      } catch (err) {
        if (err.name !== 'AbortError') {
          setError('Unable to fetch suggestions. Check that the backend is running.');
        }
      } finally {
        setLoading(false);
      }
    }, DEBOUNCE_MS);
    return () => {
      clearTimeout(id);
      controller.abort();
    };
  }, [query]);

  async function refreshTrending() {
    try {
      const res = await fetch(`${API}/trending`);
      if (res.ok) setTrending(await res.json());
    } catch {
      setTrending([]);
    }
  }

  async function refreshMetrics() {
    try {
      const res = await fetch(`${API}/metrics`);
      if (res.ok) setMetrics(await res.json());
    } catch {
      setMetrics(null);
    }
  }

  async function submitSearch(value = query) {
    const searchText = value.trim();
    if (!searchText) return;
    setLoading(true);
    setError('');
    try {
      const res = await fetch(`${API}/search`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ query: searchText })
      });
      if (!res.ok) throw new Error('Search failed');
      const body = await res.json();
      setMessage(`${body.message}: ${searchText}`);
      setQuery(searchText);
      setSuggestions([]);
      setTimeout(() => {
        refreshTrending();
        refreshMetrics();
      }, 650);
    } catch {
      setError('Search failed. Check backend logs and try again.');
    } finally {
      setLoading(false);
    }
  }

  function onKeyDown(event) {
    if (event.key === 'ArrowDown') {
      event.preventDefault();
      setActiveIndex((current) => Math.min(current + 1, suggestions.length - 1));
    } else if (event.key === 'ArrowUp') {
      event.preventDefault();
      setActiveIndex((current) => Math.max(current - 1, -1));
    } else if (event.key === 'Enter') {
      event.preventDefault();
      const selected = activeIndex >= 0 ? suggestions[activeIndex]?.query : query;
      submitSearch(selected);
    } else if (event.key === 'Escape') {
      setSuggestions([]);
      setActiveIndex(-1);
    }
  }

  return (
    <main className="shell">
      <section className="search-panel">
        <div className="title-row">
          <div>
            <h1>Search Typeahead System</h1>
            <p>Java, React, SQLite, consistent-hash cache, recency ranking, and batch writes.</p>
          </div>
          <span className="status-pill"><Server size={16} /> Local Demo</span>
        </div>

        <div className="search-box">
          <Search className="search-icon" size={22} />
          <input
            value={query}
            onChange={(event) => setQuery(event.target.value)}
            onKeyDown={onKeyDown}
            placeholder="Search page titles, topics, or keywords"
            aria-label="Search input"
          />
          <button onClick={() => submitSearch()} disabled={loading || !query.trim()}>
            {loading ? <Loader2 className="spin" size={18} /> : <Search size={18} />}
            Search
          </button>
        </div>

        {suggestions.length > 0 && (
          <div className="suggestions" role="listbox">
            {suggestions.map((item, index) => (
              <button
                key={item.query}
                className={activeIndex === index ? 'active' : ''}
                onMouseDown={() => submitSearch(item.query)}
              >
                <span>{item.query}</span>
                <small>{formatNumber(item.count)} searches</small>
              </button>
            ))}
          </div>
        )}

        {loading && <p className="muted line"><Loader2 className="spin" size={16} /> Loading</p>}
        {error && <p className="error">{error}</p>}
        {message && <p className="success">{message}</p>}
      </section>

      <section className="grid">
        <Panel icon={<Zap />} title="Trending Searches">
          {trending.length === 0 ? <p className="muted">No trending data yet. Submit a few searches.</p> : trending.map((item) => (
            <button className="row-button" key={item.query} onClick={() => submitSearch(item.query)}>
              <span>{item.query}</span>
              <small>score {item.score}</small>
            </button>
          ))}
        </Panel>

        <Panel icon={<Database />} title="Cache Debug">
          {!debug ? <p className="muted">Type a prefix to see cache routing.</p> : (
            <dl className="facts">
              <dt>Prefix</dt><dd>{debug.prefix || '(empty)'}</dd>
              <dt>Cache key</dt><dd>{debug.cacheKey}</dd>
              <dt>Node</dt><dd>{debug.responsibleNode}</dd>
              <dt>Status</dt><dd>{debug.hit ? 'Hit' : 'Miss'}</dd>
              <dt>TTL</dt><dd>{debug.ttlRemainingMs} ms</dd>
            </dl>
          )}
        </Panel>

        <Panel icon={<Activity />} title="Metrics">
          {!metrics ? <p className="muted">Metrics load after backend starts.</p> : (
            <dl className="facts compact">
              <dt>Cache hit rate</dt><dd>{toPercent(metrics.cacheHitRate)}</dd>
              <dt>DB reads</dt><dd>{metrics.dbReads}</dd>
              <dt>Raw searches</dt><dd>{metrics.rawSearchEvents}</dd>
              <dt>DB writes</dt><dd>{metrics.dbWriteRowsAfterBatching}</dd>
              <dt>Write reduction</dt><dd>{toPercent(metrics.writeReduction)}</dd>
              <dt>p95 latency</dt><dd>{metrics.p95SuggestionLatencyMs} ms</dd>
            </dl>
          )}
        </Panel>
      </section>
    </main>
  );
}

function Panel({ icon, title, children }) {
  return (
    <article className="panel">
      <h2>{React.cloneElement(icon, { size: 18 })}{title}</h2>
      {children}
    </article>
  );
}

function formatNumber(value) {
  return new Intl.NumberFormat('en').format(value ?? 0);
}

function toPercent(value) {
  return `${Math.round((value ?? 0) * 1000) / 10}%`;
}

createRoot(document.getElementById('root')).render(<App />);