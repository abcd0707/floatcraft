import struct
import zlib
import math
import os

W = H = 128
SS = 2  # 2x 超采样
RW, RH = W * SS, H * SS


def chunk(tag, data):
    return struct.pack('>I', len(data)) + tag + data + struct.pack('>I', zlib.crc32(tag + data) & 0xffffffff)


def write_rgba(path, pixels, w, h):
    raw = bytearray()
    for y in range(h):
        raw.append(0)
        for x in range(w):
            r, g, b, a = pixels[y * w + x]
            raw += bytes((r, g, b, a))
    ihdr = struct.pack('>IIBBBBB', w, h, 8, 6, 0, 0, 0)
    png = b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', ihdr) + \
          chunk(b'IDAT', zlib.compress(bytes(raw), 9)) + chunk(b'IEND', b'')
    open(path, 'wb').write(png)


def lerp(a, b, t):
    return tuple(int(a[i] + (b[i] - a[i]) * t) for i in range(3))


def rounded_rect_mask(x, y, w, h, r):
    """返回 0..1 的覆盖率（用超采样坐标）"""
    if x < 0 or y < 0 or x >= w or y >= h:
        return 0.0
    # 四角圆角
    cx = min(max(x, r), w - 1 - r)
    cy = min(max(y, r), h - 1 - r)
    dx, dy = x - cx, y - cy
    dist = math.hypot(dx, dy)
    if dist <= r - 0.5:
        return 1.0
    if dist >= r + 0.5:
        return 0.0
    return r + 0.5 - dist


def mem_icon():
    c1, c2 = (56, 130, 246), (124, 92, 255)
    px = []
    for y in range(RH):
        for x in range(RW):
            t = y / RH
            r, g, b = lerp(c1, c2, t)
            a = rounded_rect_mask(x, y, RW, RH, 26 * SS)
            # 白色芯片：40x40 圆角 + 四根引脚
            cx0, cy0 = RW / 2 - 20 * SS, RH / 2 - 20 * SS
            chip = 0.0
            if cx0 <= x <= cx0 + 40 * SS and cy0 <= y <= cy0 + 40 * SS:
                chip = rounded_rect_mask(x - cx0, y - cy0, 40 * SS, 40 * SS, 8 * SS)
            pin = 0.0
            # 引脚：上下左右各两条
            for k in (-1, 1):
                px1 = RW / 2 + k * 10 * SS
                if abs(x - px1) <= 2 * SS and (abs(y - RH / 2 + 26 * SS) <= 5 * SS or abs(y - RH / 2 - 26 * SS) <= 5 * SS):
                    pin = 1.0
                py1 = RH / 2 + k * 10 * SS
                if abs(y - py1) <= 2 * SS and (abs(x - RW / 2 + 26 * SS) <= 5 * SS or abs(x - RW / 2 - 26 * SS) <= 5 * SS):
                    pin = 1.0
            ink = max(chip, pin)
            r = int(r * (1 - ink) + 255 * ink)
            g = int(g * (1 - ink) + 255 * ink)
            b = int(b * (1 - ink) + 255 * ink)
            px.append((r, g, b, int(255 * a)))
    return downsample(px)


def img_icon():
    c1, c2 = (245, 158, 11), (239, 68, 68)
    px = []
    for y in range(RH):
        for x in range(RW):
            t = y / RH
            r, g, b = lerp(c1, c2, t)
            a = rounded_rect_mask(x, y, RW, RH, 26 * SS)
            # 白色相框 + 山 + 太阳
            ink = 0.0
            fx0, fy0 = 22 * SS, 30 * SS
            fw, fh = 84 * SS, 68 * SS
            frame = 0.0
            if fx0 <= x <= fx0 + fw and fy0 <= y <= fy0 + fh:
                outer = rounded_rect_mask(x - fx0, y - fy0, fw, fh, 10 * SS)
                inner = 0.0
                if fx0 + 6 * SS <= x <= fx0 + fw - 6 * SS and fy0 + 6 * SS <= y <= fy0 + fh - 6 * SS:
                    inner = rounded_rect_mask(x - (fx0 + 6 * SS), y - (fy0 + 6 * SS),
                                              fw - 12 * SS, fh - 12 * SS, 6 * SS)
                frame = max(0.0, outer - inner)
            # 山（三角形内）
            mx, my = RW / 2, fy0 + fh - 8 * SS
            if my - 26 * SS <= y <= my:
                half = (my - y) * 1.1
                if abs(x - mx) <= half:
                    ink = 1.0
            # 太阳
            if math.hypot(x - (fx0 + 22 * SS), y - (fy0 + 20 * SS)) <= 8 * SS:
                ink = 1.0
            ink = max(ink, frame)
            r = int(r * (1 - ink) + 255 * ink)
            g = int(g * (1 - ink) + 255 * ink)
            b = int(b * (1 - ink) + 255 * ink)
            px.append((r, g, b, int(255 * a)))
    return downsample(px)


def net_icon():
    c1, c2 = (16, 185, 129), (59, 130, 246)
    px = []
    for y in range(RH):
        for x in range(RW):
            t = y / RH
            r, g, b = lerp(c1, c2, t)
            a = rounded_rect_mask(x, y, RW, RH, 26 * SS)
            ink = 0.0
            cx, cy, rad = RW / 2, RH / 2, 34 * SS
            d = math.hypot(x - cx, y - cy)
            # 圆环
            if rad - 4 * SS <= d <= rad:
                ink = 1.0
            # 经线（两条椭圆弧）
            for k in (0.45, 0.18):
                ex = abs(x - cx) / (rad * k)
                if abs(d) <= rad and ex <= 1.0 and abs(math.hypot((x - cx) / k, y - cy) - rad) <= 3.2 * SS:
                    ink = 1.0
            # 纬线
            if abs(y - cy) <= 3.2 * SS and d <= rad:
                ink = 1.0
            r = int(r * (1 - ink) + 255 * ink)
            g = int(g * (1 - ink) + 255 * ink)
            b = int(b * (1 - ink) + 255 * ink)
            px.append((r, g, b, int(255 * a)))
    return downsample(px)


def file_icon():
    c1, c2 = (148, 163, 184), (71, 85, 105)
    px = []
    for y in range(RH):
        for x in range(RW):
            t = y / RH
            r, g, b = lerp(c1, c2, t)
            a = rounded_rect_mask(x, y, RW, RH, 26 * SS)
            ink = 0.0
            # 文件夹：主体 + 上方标签
            bx0, by0 = 26 * SS, 44 * SS
            bw, bh = 76 * SS, 46 * SS
            if bx0 <= x <= bx0 + bw and by0 <= y <= by0 + bh:
                ink = max(ink, rounded_rect_mask(x - bx0, y - by0, bw, bh, 8 * SS))
            tx0, ty0 = 26 * SS, 34 * SS
            tw, th = 34 * SS, 14 * SS
            if tx0 <= x <= tx0 + tw and ty0 <= y <= ty0 + th:
                ink = max(ink, rounded_rect_mask(x - tx0, y - ty0, tw, th, 5 * SS))
            # 三条横线（文件内容）
            for k in range(3):
                ly = 56 * SS + k * 9 * SS
                if 38 * SS <= x <= 88 * SS and abs(y - ly) <= 1.6 * SS:
                    ink = 0.0 if ink > 0 else ink
            r = int(r * (1 - ink) + 255 * ink)
            g = int(g * (1 - ink) + 255 * ink)
            b = int(b * (1 - ink) + 255 * ink)
            px.append((r, g, b, int(255 * a)))
    return downsample(px)


def ball_icon(c1, c2, ring):
    px = []
    for y in range(RH):
        for x in range(RW):
            cx, cy = RW / 2, RH / 2
            r = RW / 2 - 6 * SS
            d = math.hypot(x - cx, y - cy)
            if d > r:
                px.append((0, 0, 0, 0))
                continue
            t = (y - (cy - r)) / (2 * r)
            rr, gg, bb = lerp(c1, c2, max(0.0, min(1.0, t)))
            ink = 0.0
            if r - 6 * SS <= d <= r - 2 * SS:
                rr, gg, bb = ring
            for i in (-1, 0, 1):
                if math.hypot(x - (cx + i * 9 * SS), y - cy) <= 3.2 * SS:
                    rr, gg, bb = (255, 255, 255)
            px.append((rr, gg, bb, 255))
    return downsample(px)


def speed_icon():
    c1, c2 = (6, 182, 212), (14, 116, 245)
    px = []
    for y in range(RH):
        for x in range(RW):
            t = y / RH
            rr, gg, bb = lerp(c1, c2, t)
            a = rounded_rect_mask(x, y, RW, RH, 26 * SS)
            ink = 0.0
            cx, cy = RW / 2, RH / 2
            # 两个三角：快进
            for k in (-1, 1):
                tx = cx + k * 12 * SS
                path = [(tx - 7 * SS, cy - 12 * SS), (tx + 8 * SS, cy), (tx - 7 * SS, cy + 12 * SS)]
                # 点在三角形内（简化：用重心）
                v0 = (path[1][0]-path[0][0], path[1][1]-path[0][1])
                v1 = (path[2][0]-path[0][0], path[2][1]-path[0][1])
                px0, py0 = x - path[0][0], y - path[0][1]
                d = v0[0]*v1[1]-v0[1]*v1[0]
                if abs(d) > 0:
                    u = (px0*v1[1]-py0*v1[0])/d
                    v = (v0[0]*py0-v0[1]*px0)/d
                    if u >= 0 and v >= 0 and u+v <= 1:
                        ink = 1.0
            r = int(rr*(1-ink)+255*ink); g = int(gg*(1-ink)+255*ink); b = int(bb*(1-ink)+255*ink)
            px.append((r,g,b,int(255*a)))
    return downsample(px)


def downsample(px):
    out = []
    for y in range(H):
        for x in range(W):
            r = g = b = a = 0
            for dy in range(SS):
                for dx in range(SS):
                    i = (y * SS + dy) * RW + (x * SS + dx)
                    p = px[i]
                    r += p[0]; g += p[1]; b += p[2]; a += p[3]
            n = SS * SS
            out.append((r // n, g // n, b // n, a // n))
    return out


if __name__ == '__main__':
    dst = os.path.dirname(os.path.abspath(__file__))
    write_rgba(os.path.join(dst, 'icon_mem.png'), mem_icon(), W, H)
    write_rgba(os.path.join(dst, 'icon_img.png'), img_icon(), W, H)
    write_rgba(os.path.join(dst, 'icon_net.png'), net_icon(), W, H)
    write_rgba(os.path.join(dst, 'icon_file.png'), file_icon(), W, H)
    write_rgba(os.path.join(dst, 'icon_speed.png'), speed_icon(), W, H)
    write_rgba(os.path.join(dst, 'ball_blue.png'), ball_icon((56,130,246),(124,92,255),(255,77,77)), W, H)
    write_rgba(os.path.join(dst, 'ball_green.png'), ball_icon((16,185,129),(59,130,246),(255,214,102)), W, H)
    write_rgba(os.path.join(dst, 'ball_pink.png'), ball_icon((236,72,153),(245,158,11),(255,255,255)), W, H)
    print('ok')
