"""从一张图生成 Android 启动图标（legacy + adaptive foreground）。"""
import os
import sys
from PIL import Image

SRC = sys.argv[1] if len(sys.argv) > 1 else r"C:\Users\34804\Desktop\ce0aJ0sU2ptvo_1797074627288edit.jpg"
ROOT = sys.argv[2] if len(sys.argv) > 2 else r"C:\Users\34804\Documents\deepseek-harness\default-workspace\fuxi-dualboot"

DENS = {"mdpi": 1.0, "hdpi": 1.5, "xhdpi": 2.0, "xxhdpi": 3.0, "xxxhdpi": 4.0}

img = Image.open(SRC).convert("RGBA")

# 裁成正方形（取中间），去掉可能存在的白边
w, h = img.size
side = min(w, h)
left = (w - side) // 2
top = (h - side) // 2
square = img.crop((left, top, left + side, top + side))

for d, scale in DENS.items():
    out_dir = os.path.join(ROOT, "res", "mipmap-" + d)
    os.makedirs(out_dir, exist_ok=True)

    # legacy 图标：48dp
    n = int(round(48 * scale))
    legacy = square.resize((n, n), Image.LANCZOS)
    legacy.save(os.path.join(out_dir, "ic_launcher.png"), "PNG", optimize=True)

    # adaptive foreground：108dp 画布，图形占 72dp（安全区）
    canvas_n = int(round(108 * scale))
    fg_n = int(round(72 * scale))
    canvas = Image.new("RGBA", (canvas_n, canvas_n), (0, 0, 0, 0))
    fg = square.resize((fg_n, fg_n), Image.LANCZOS)
    off = (canvas_n - fg_n) // 2
    canvas.paste(fg, (off, off), fg)
    canvas.save(os.path.join(out_dir, "ic_foreground.png"), "PNG", optimize=True)

    print(f"{d}: legacy {n}px, foreground {canvas_n}px")

# 背景色取图片边缘平均色
edge = square.resize((8, 8), Image.LANCZOS)
px = list(edge.getdata())
r = sum(p[0] for p in px) // len(px)
g = sum(p[1] for p in px) // len(px)
b = sum(p[2] for p in px) // len(px)
print(f"bg color #{r:02x}{g:02x}{b:02x}")

vals = os.path.join(ROOT, "res", "values")
os.makedirs(vals, exist_ok=True)
with open(os.path.join(vals, "colors.xml"), "w", encoding="utf-8") as f:
    f.write('<?xml version="1.0" encoding="utf-8"?>\n<resources>\n')
    f.write(f'    <color name="ic_launcher_background">#{r:02x}{g:02x}{b:02x}</color>\n')
    f.write("</resources>\n")

mip_any = os.path.join(ROOT, "res", "mipmap-anydpi-v26")
os.makedirs(mip_any, exist_ok=True)
for name in ("ic_launcher", "ic_launcher_round"):
    with open(os.path.join(mip_any, name + ".xml"), "w", encoding="utf-8") as f:
        f.write('<?xml version="1.0" encoding="utf-8"?>\n')
        f.write('<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n')
        f.write('    <background android:drawable="@color/ic_launcher_background" />\n')
        f.write('    <foreground android:drawable="@mipmap/ic_foreground" />\n')
        f.write("</adaptive-icon>\n")
print("done")
