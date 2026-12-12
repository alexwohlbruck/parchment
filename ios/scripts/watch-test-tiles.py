"""Test tiles for the watch map (31i) until the server renderer exists: each tile shows its z/x/y and a grid, so seams
and scaled parents are visible. Never point the watch at a public tile server.

  python3 -I ios/scripts/watch-test-tiles.py [port] [dir]   then launch with -watch-tile-manifest http://localhost:<port>/manifest.json

In <dir> (default /tmp/parchment-watch-tiles): cache/ holds the PNGs, `delay` holds seconds to wait per tile, and
requests.log lists every request."""
import colorsys, http.server, io, json, os, sys, time, re
from PIL import Image, ImageDraw, ImageFont

PORT = int(sys.argv[1]) if len(sys.argv) > 1 else 8731
ROOT = sys.argv[2] if len(sys.argv) > 2 else '/tmp/parchment-watch-tiles'
os.makedirs(ROOT, exist_ok=True)
CACHE = os.path.join(ROOT, 'cache')
VERSION = 'test-1'
MANIFEST = {
    'version': VERSION, 'variants': ['watch-light', 'watch-dark'], 'tileSize': 256, 'scales': [1, 2],
    'minZoom': 0, 'maxZoom': 18,
    'template': f'http://localhost:{PORT}/tiles/{{version}}/{{variant}}/{{scale}}/{{z}}/{{x}}/{{y}}.png',
    'background': {'watch-light': '#e8e4dc', 'watch-dark': '#1c1c1e'},
    'attribution': 'Test tiles',
}
PATH = re.compile(r'^/tiles/([^/]+)/([^/]+)/(\d)/(\d+)/(\d+)/(\d+)\.png$')

def font(size):
    for f in ('/System/Library/Fonts/SFNSMono.ttf', '/System/Library/Fonts/Menlo.ttc'):
        try: return ImageFont.truetype(f, size)
        except OSError: pass
    return ImageFont.load_default()

def render(z, x, y, scale):
    px = 256 * scale
    r, g, b = colorsys.hls_to_rgb((z * 0.13) % 1, 0.28, 0.45)
    img = Image.new('RGB', (px, px), (int(r * 255), int(g * 255), int(b * 255)))
    d = ImageDraw.Draw(img)
    step = px // 8
    for i in range(1, 8):
        d.line([(i * step, 0), (i * step, px)], fill=(255, 255, 255, 40), width=1)
        d.line([(0, i * step), (px, i * step)], fill=(255, 255, 255, 40), width=1)
    d.line([(px // 2, 0), (px // 2, px)], fill=(255, 255, 255), width=scale)
    d.line([(0, px // 2), (px, px // 2)], fill=(255, 255, 255), width=scale)
    d.rectangle([0, 0, px - 1, px - 1], outline=(255, 80, 80), width=2 * scale)
    big = font(44 * scale)
    d.text((px // 2, px // 2 - 30 * scale), f'z{z}', font=big, fill=(255, 255, 255), anchor='mm')
    d.text((px // 2, px // 2 + 30 * scale), f'{x}/{y}', font=font(26 * scale), fill=(255, 255, 255), anchor='mm')
    out = io.BytesIO()
    img.save(out, 'PNG', optimize=True)
    return out.getvalue()

class Handler(http.server.BaseHTTPRequestHandler):
    protocol_version = 'HTTP/1.1'

    def log_message(self, *args): pass

    def send(self, status, body, kind):
        self.send_response(status)
        self.send_header('Content-Type', kind)
        self.send_header('Content-Length', str(len(body)))
        self.send_header('Cache-Control', 'private, max-age=2592000, immutable')
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):
        with open(os.path.join(ROOT, 'requests.log'), 'a') as log:
            log.write(f'{time.time():.3f} {self.path}\n')
        if self.path == '/manifest.json':
            return self.send(200, json.dumps(MANIFEST).encode(), 'application/json')
        m = PATH.match(self.path)
        if not m: return self.send(404, b'not found', 'text/plain')
        version, variant, scale, z, x, y = m.group(1), m.group(2), *map(int, m.groups()[2:])
        if z > 18 or x >= 2 ** z or y >= 2 ** z or scale not in (1, 2):
            return self.send(404, b'out of range', 'text/plain')
        try: delay = float(open(os.path.join(ROOT, 'delay')).read().strip() or 0)
        except (OSError, ValueError): delay = 0
        if delay: time.sleep(delay)
        path = os.path.join(CACHE, variant, str(scale), str(z), str(x), f'{y}.png')
        if not os.path.exists(path):
            os.makedirs(os.path.dirname(path), exist_ok=True)
            with open(path, 'wb') as f: f.write(render(z, x, y, scale))
        self.send(200, open(path, 'rb').read(), 'image/png')

http.server.ThreadingHTTPServer(('127.0.0.1', PORT), Handler).serve_forever()
