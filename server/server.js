// Run: node server.js
// Each pairing code is a private space: you only see shots sent with your code.
const http = require('http');
const crypto = require('crypto');
let shots = [];               // newest first, kept in memory only
const viewers = new Map();    // response -> pairing code

const page = `<!doctype html><meta charset="utf-8"><meta name="viewport" content="width=device-width">
<title>Shake shots</title>
<style>
:root{color-scheme:light dark}
body{font-family:system-ui,sans-serif;margin:24px}
#g{display:flex;flex-wrap:wrap;gap:16px}
img{height:70vh;max-width:100%;object-fit:contain;border:1px solid #8886}
</style>
<h1>Shake shots</h1><p id="s">Connecting…</p><div id="g"></div>
<script>
const k = location.hash.slice(1);
const es = new EventSource('/events?key=' + encodeURIComponent(k));
es.onopen = () => s.textContent = 'Ready. Shake your phone.';
es.onerror = () => s.textContent = 'Not connected. Check the key after # in the address.';
es.onmessage = e => {
  if (document.getElementById(e.data)) return;
  const a = document.createElement('a'), i = new Image();
  i.id = e.data; i.src = '/img/' + e.data + '?key=' + encodeURIComponent(k);
  a.href = i.src; a.download = 'shot-' + e.data.slice(0, 8) + '.jpg';
  a.append(i); g.prepend(a);
};
</script>`;

http.createServer((req, res) => {
  const url = new URL(req.url, 'http://x');
  const send = (code, type, body) => { res.writeHead(code, { 'Content-Type': type }); res.end(body); };
  if (url.pathname === '/') return send(200, 'text/html', page);
  const key = req.headers['x-key'] || url.searchParams.get('key') || '';
  if (key.length < 16) return send(401, 'text/plain', 'Pairing code too short');

  if (req.method === 'POST' && url.pathname === '/upload') {
    const parts = []; let size = 0;
    req.on('data', d => { size += d.length; if (size > 8e6) req.destroy(); else parts.push(d); });
    req.on('end', () => {
      const id = crypto.randomUUID();
      shots.unshift({ id, key, data: Buffer.concat(parts) });
      let mine = 0, total = 0;   // 20 shots per person, 100 MB overall
      shots = shots.filter(x => (x.key !== key || ++mine <= 20) && (total += x.data.length) <= 1e8);
      viewers.forEach((k, v) => { if (k === key) v.write(`data: ${id}\n\n`); });
      send(200, 'text/plain', 'ok');
    });
    return;
  }
  if (url.pathname === '/events') {
    res.writeHead(200, { 'Content-Type': 'text/event-stream', 'Cache-Control': 'no-cache' });
    res.write(':ok\n\n');
    shots.filter(x => x.key === key).reverse().forEach(x => res.write(`data: ${x.id}\n\n`));
    viewers.set(res, key);
    const ping = setInterval(() => res.write(':ping\n\n'), 25000);
    req.on('close', () => { clearInterval(ping); viewers.delete(res); });
    return;
  }
  const shot = shots.find(x => x.key === key && '/img/' + x.id === url.pathname);
  shot ? send(200, 'image/jpeg', shot.data) : send(404, 'text/plain', 'Not found');
}).listen(process.env.PORT || 3000);
