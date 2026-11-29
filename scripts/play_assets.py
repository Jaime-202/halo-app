#!/usr/bin/env python3
"""Genera las imágenes de la ficha de Google Play en docs/google-play/imagenes.

Uso: python3 scripts/play_assets.py [carpeta_capturas]
  - icono-512.png y destacada-1024x500.png se dibujan desde cero (anillo de Halo).
  - Si se indica la carpeta del recorrido de capturas (HALO_SHOTS), las adapta a
    1080x2160 (Google Play no acepta lados de más del doble del otro).
"""
import math, os, sys
from pathlib import Path
from PIL import Image, ImageDraw, ImageFilter, ImageFont

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "docs/google-play/imagenes"
FONTS = ROOT / "app/src/main/res/font"
ION, FLUX, VOID, TRACK, DOT = (0x7C,0xF5,0xD8), (0x8A,0xA7,0xFF), (6,8,11), (0x1B,0x22,0x2B), (0xE9,0xEE,0xF2)
TEXT, MUTE = (0xE9,0xEE,0xF2), (0x8A,0x96,0xA2)

def ring(img, cx, cy, r, w, frac=0.75):
    d = ImageDraw.Draw(img)
    d.ellipse([cx-r, cy-r, cx+r, cy+r], outline=TRACK, width=int(w))
    ax, ay = -1, 2; L2 = ax*ax + ay*ay
    steps = 1600
    for i in range(int(steps*frac)+1):
        a = -math.pi/2 + 2*math.pi*i/steps
        x, y = cx + r*math.cos(a), cy + r*math.sin(a)
        px, py = (x-cx)/r, (y-cy)/r + 1
        t = max(0, min(1, (px*ax + py*ay)/L2))
        c = tuple(int(ION[k] + (FLUX[k]-ION[k])*t) for k in range(3))
        d.ellipse([x-w/2, y-w/2, x+w/2, y+w/2], fill=c)
    d.ellipse([cx-w*0.57, cy-r-w*0.57, cx+w*0.57, cy-r+w*0.57], fill=DOT)

def glow(size, box, blur, strength):
    m = Image.new("L", size, 0); ImageDraw.Draw(m).ellipse(box, fill=strength)
    return m.filter(ImageFilter.GaussianBlur(blur))

def icon():
    N = 2048
    img = Image.new("RGB", (N, N), VOID)
    img = Image.composite(Image.new("RGB", (N, N), ION), img, glow((N, N), [N*.1, N*.1, N*.9, N*.9], N*.12, 14))
    s = N/84
    ring(img, N/2, N/2, 26*s, 7*s)
    img.resize((512, 512), Image.LANCZOS).save(OUT/"icono-512.png")

def feature():
    W, H = 4096, 2000
    img = Image.new("RGB", (W, H), VOID)
    img = Image.composite(Image.new("RGB", (W, H), ION), img, glow((W, H), [W*.79-1000, H/2-1000, W*.79+1000, H/2+1000], 420, 22))
    ring(img, W*0.79, H/2, 540, 140)
    d = ImageDraw.Draw(img)
    d.text((300, 560), "Halo", font=ImageFont.truetype(str(FONTS/"space_grotesk_medium.ttf"), 400), fill=TEXT)
    sub = ImageFont.truetype(str(FONTS/"inter_regular.ttf"), 118)
    d.text((310, 1060), "Comida, sueño y actividad", font=sub, fill=MUTE)
    d.text((310, 1210), "en un solo vistazo", font=sub, fill=MUTE)
    img.resize((1024, 500), Image.LANCZOS).save(OUT/"destacada-1024x500.png")

def screenshots(src):
    picks = ["01-hoy", "02-comida", "02e-anadir-cesta", "02f-ficha", "03-calendario-mes", "10-salud", "11-salud-sueno", "07-ajustes"]
    for i, name in enumerate(picks, 1):
        p = Path(src)/f"{name}.png"
        if not p.exists(): continue
        im = Image.open(p).convert("RGB")
        h = 2160; w = round(im.width * h / im.height)
        im = im.resize((w, h), Image.LANCZOS)
        canvas = Image.new("RGB", (1080, 2160), VOID)
        canvas.paste(im, ((1080-w)//2, 0))
        canvas.save(OUT/f"captura-{i:02d}-{name.split('-',1)[1]}.png")

if __name__ == "__main__":
    OUT.mkdir(parents=True, exist_ok=True)
    icon(); feature()
    if len(sys.argv) > 1: screenshots(sys.argv[1])
    print("\n".join(sorted(os.listdir(OUT))))
