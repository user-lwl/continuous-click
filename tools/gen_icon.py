import zlib, struct, math, os

def write_png(path, w, h, rows):
    raw = b''.join(b'\x00' + bytes(r) for r in rows)
    def chunk(t, d):
        return struct.pack('>I', len(d)) + t + d + struct.pack('>I', zlib.crc32(t + d) & 0xffffffff)
    hdr = struct.pack('>IIBBBBB', w, h, 8, 6, 0, 0, 0)
    data = (b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', hdr) +
            chunk(b'IDAT', zlib.compress(raw, 9)) + chunk(b'IEND', b''))
    with open(path, 'wb') as f:
        f.write(data)

def lerp(a, b, t):
    return tuple(int(round(a[i] + (b[i] - a[i]) * t)) for i in range(3))

C1 = (0x3D, 0x7E, 0xFF)
C2 = (0x1F, 0xC0, 0x8A)
WHITE = (255, 255, 255)

def rounded_rect_alpha(u, v, inset=0.055, radius=0.21):
    # signed distance to rounded rect, returns coverage-ish 0/1
    x0, x1 = inset, 1 - inset
    cx = min(max(u, x0 + radius), x1 - radius)
    cy = min(max(v, x0 + radius), x1 - radius)
    inside_box = (x0 - 1e-9 <= u <= x1 + 1e-9) and (x0 - 1e-9 <= v <= x1 + 1e-9)
    if not inside_box:
        return 0.0
    d = math.hypot(u - cx, v - cy)
    return 1.0 if d <= radius else 0.0

def ring_hit(u, v, cx, cy, r, th):
    d = math.hypot(u - cx, v - cy)
    return abs(d - r) <= th / 2.0

def shade(u, v):
    if rounded_rect_alpha(u, v) <= 0:
        return (0, 0, 0, 0)
    t = (u + v) / 2.0
    r, g, b = lerp(C1, C2, t)
    # 目标环
    if ring_hit(u, v, 0.5, 0.5, 0.285, 0.062):
        r, g, b = WHITE
    elif ring_hit(u, v, 0.5, 0.5, 0.165, 0.05):
        r, g, b = lerp((r, g, b), WHITE, 0.55)
    elif math.hypot(u - 0.5, v - 0.5) <= 0.082:
        r, g, b = WHITE
    return (r, g, b, 255)

def render(size, path, ss=4):
    rows = []
    for y in range(size):
        row = []
        for x in range(size):
            ar = ag = ab = aa = 0
            for sy in range(ss):
                for sx in range(ss):
                    u = (x + (sx + 0.5) / ss) / size
                    v = (y + (sy + 0.5) / ss) / size
                    r, g, b, a = shade(u, v)
                    ar += r * a; ag += g * a; ab += b * a; aa += a
            n = ss * ss
            if aa == 0:
                row += [0, 0, 0, 0]
            else:
                row += [int(ar / aa), int(ag / aa), int(ab / aa), int(aa / n)]
        rows.append(row)
    write_png(path, size, size, rows)

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
base = os.path.join(ROOT, 'app', 'src', 'main', 'res')
for folder, size in [('mipmap-mdpi', 48), ('mipmap-hdpi', 72), ('mipmap-xhdpi', 96),
                     ('mipmap-xxhdpi', 144), ('mipmap-xxxhdpi', 192)]:
    d = os.path.join(base, folder)
    os.makedirs(d, exist_ok=True)
    render(size, os.path.join(d, 'ic_launcher.png'))
    print('ok', folder, size)
