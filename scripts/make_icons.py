"""Gera os ícones do Dionisio (.ico e PNGs) a partir de art/dionisio-source.png (2048 px)."""
import os
from PIL import Image, ImageDraw

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
src = Image.open(os.path.join(ROOT, "art", "dionisio-source.png")).convert("RGB")

# Moldura medida na arte: exclui o fundo branco e a sombra projetada.
BOX = (294, 262, 1754, 1729)
N = 1024
S = 4


def squircle(n, inset=0.0, power=3.75):
    """Superelipse: acompanha o canto contínuo da arte melhor que um arco de círculo."""
    big = n * S
    m = Image.new("L", (big, big), 0)
    c = big / 2
    r = c - inset * S
    pts = []
    from math import cos, sin, pi
    for i in range(1440):
        a = 2 * pi * i / 1440
        x, y = cos(a), sin(a)
        pts.append((c + r * (1 if x >= 0 else -1) * abs(x) ** (2 / power), c + r * (1 if y >= 0 else -1) * abs(y) ** (2 / power)))
    ImageDraw.Draw(m).polygon(pts, fill=255)
    return m.resize((n, n), Image.LANCZOS)


base = src.crop(BOX).resize((N, N), Image.LANCZOS).convert("RGBA")
icon = base.copy()
icon.putalpha(squircle(N, 3))


def save(img, *parts):
    path = os.path.join(ROOT, *parts)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    img.save(path, optimize=True)


save(icon.resize((512, 512), Image.LANCZOS), "art", "dionisio.png")
save(icon.resize((256, 256), Image.LANCZOS), "desktop", "src", "main", "resources", "dionisio.png")


def frame(n):
    """Até 48 px o enquadramento fecha no prisma, para continuar legível na barra de tarefas."""
    k = 0.58 if n <= 24 else 0.66 if n <= 32 else 0.78 if n <= 48 else 1.0
    if k == 1.0:
        return icon.resize((n, n), Image.LANCZOS)
    side = N * k
    cx, cy = N * 0.5, N * 0.43
    top = max(0, cy - side / 2)
    part = base.crop((int(cx - side / 2), int(top), int(cx + side / 2), int(top + side))).resize((n, n), Image.LANCZOS)
    part.putalpha(squircle(n, 0, 5.0))
    return part


sizes = [16, 20, 24, 32, 40, 48, 64, 128, 256]
frames = [frame(n) for n in sizes]
for n, f in zip(sizes, frames):
    if n != 128:
        save(f, "desktop", "src", "main", "resources", "icones", f"{n}.png")
small = base.crop((174, 102, 850, 778)).resize((128, 128), Image.LANCZOS)
small.putalpha(squircle(128, 0, 5.0))
save(small, "desktop", "src", "main", "resources", "dionisio-pequeno.png")
frames[-1].save(os.path.join(ROOT, "art", "dionisio.ico"), sizes=[(n, n) for n in sizes], append_images=frames[:-1])
print("ok")


# Android: camada de fundo do ícone adaptativo (o sistema recorta em círculo ou squircle) e PNG antigo.
RES = ("android", "src", "main", "res")
inner = base.crop((int(N * 0.08), int(N * 0.08), int(N * 0.92), int(N * 0.92)))
for name, dp in {"mdpi": 1, "hdpi": 1.5, "xhdpi": 2, "xxhdpi": 3, "xxxhdpi": 4}.items():
    full = round(108 * dp)
    save(inner.resize((full, full), Image.LANCZOS).convert("RGB"), *RES, f"mipmap-{name}", "ic_launcher_background.png")
    save(Image.new("RGBA", (full, full), (0, 0, 0, 0)), *RES, f"mipmap-{name}", "ic_launcher_foreground.png")
    save(icon.resize((round(48 * dp), round(48 * dp)), Image.LANCZOS), *RES, f"mipmap-{name}", "ic_launcher.png")
