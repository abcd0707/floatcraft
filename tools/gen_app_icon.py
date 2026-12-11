import os, struct, zlib, math

def chunk(tag, data):
    return struct.pack('>I', len(data)) + tag + data + struct.pack('>I', zlib.crc32(tag + data) & 0xffffffff)

def write_rgba(path, px, w, h):
    raw = bytearray()
    for y in range(h):
        raw.append(0)
        for x in range(w):
            r, g, b, a = px[y * w + x]
            raw += bytes((r, g, b, a))
    ihdr = struct.pack('>IIBBBBB', w, h, 8, 6, 0, 0, 0)
    open(path, 'wb').write(b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', ihdr) +
                           chunk(b'IDAT', zlib.compress(bytes(raw), 9)) + chunk(b'IEND', b''))

def lerp(a, b, t):
    return tuple(int(a[i] + (b[i] - a[i]) * t) for i in range(3))

def render(size):
    SS = 2
    W = size * SS
    px = []
    c1, c2 = (58, 92, 246), (124, 60, 255)
    r = W * 0.22          # 圆角
    for y in range(W):
        for x in range(W):
            # 圆角矩形遮罩
            cx = min(max(x, r), W - 1 - r)
            cy = min(max(y, r), W - 1 - r)
            d = math.hypot(x - cx, y - cy)
            if d > r + 0.5:
                px.append((0, 0, 0, 0))
                continue
            a = 255 if d <= r - 0.5 else int(255 * (r + 0.5 - d))
            t = y / W
            rr, gg, bb = lerp(c1, c2, t)
            # 背板（浅色卡片）
            bx0, bx1 = W * 0.20, W * 0.80
            by0, by1 = W * 0.30, W * 0.74
            if bx0 <= x <= bx1 and by0 <= y <= by1:
                rr, gg, bb = (244, 247, 255)
            # 悬浮球（渐变圆 + 三个白点）
            sx, sy, sr = W * 0.62, W * 0.34, W * 0.16
            dist = math.hypot(x - sx, y - sy)
            if dist <= sr:
                k = (y - (sy - sr)) / (2 * sr)
                rr, gg, bb = lerp((255, 120, 90), (255, 190, 90), max(0, min(1, k)))
                for i in (-1, 0, 1):
                    if math.hypot(x - (sx + i * sr * 0.5), y - sy) <= sr * 0.14:
                        rr, gg, bb = (255, 255, 255)
            # 三条白色"面板行"
            if W * 0.28 <= x <= W * 0.52 and abs(y - W * 0.42) <= W * 0.018:
                rr, gg, bb = (200, 210, 235)
            if W * 0.28 <= x <= W * 0.46 and abs(y - W * 0.50) <= W * 0.018:
                rr, gg, bb = (200, 210, 235)
            if W * 0.28 <= x <= W * 0.42 and abs(y - W * 0.58) <= W * 0.018:
                rr, gg, bb = (200, 210, 235)
            px.append((rr, gg, bb, a))
    # 下采样
    out = []
    for y in range(size):
        for x in range(size):
            r = g = b = al = 0
            for dy in range(SS):
                for dx in range(SS):
                    p = px[(y * SS + dy) * W + (x * SS + dx)]
                    r += p[0]; g += p[1]; b += p[2]; al += p[3]
            n = SS * SS
            out.append((r // n, g // n, b // n, al // n))
    return out

if __name__ == '__main__':
    base = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    sizes = {'mdpi': 48, 'hdpi': 72, 'xhdpi': 96, 'xxhdpi': 144, 'xxxhdpi': 192}
    for dpi, px_size in sizes.items():
        d = os.path.join(base, 'app/src/main/res/mipmap-' + dpi)
        os.makedirs(d, exist_ok=True)
        write_rgba(os.path.join(d, 'ic_launcher.png'), render(px_size), px_size, px_size)
    d = os.path.join(base, 'tools')
    write_rgba(os.path.join(d, 'app_icon_512.png'), render(512), 512, 512)
    print('icons done')
