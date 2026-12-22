import sys, os
from PIL import Image, ImageDraw

SRC = "/Users/EstefanTyun/.zcode/cli/image-cache/sess_a390a171-d61f-4583-94e3-88135c930e30/image-ab6785d0f7b36f2deb92142b3a41f99b.png"
OUT_RES = sys.argv[1]   # 512 png с прозрачными углами (для ресурсов)
OUT_ICNS = sys.argv[2]  # готовый .icns

src = Image.open(SRC).convert("RGBA")

def rounded(img, radius_frac=0.225):
    s = img.size[0]
    mask = Image.new("L", (s * 4, s * 4), 0)
    d = ImageDraw.Draw(mask)
    d.rounded_rectangle([0, 0, s * 4 - 1, s * 4 - 1], radius=int(s * 4 * radius_frac), fill=255)
    mask = mask.resize((s, s), Image.LANCZOS)
    out = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    out.paste(img, (0, 0), mask)
    return out

# Ресурс для шапки/дока: 512, скруглённые углы
res = rounded(src).resize((512, 512), Image.LANCZOS)
res.save(OUT_RES)

# macOS-иконка: 1024 холст, контент ~83.6% (гайдлайн Big Sur)
canvas = Image.new("RGBA", (1024, 1024), (0, 0, 0, 0))
big = rounded(src.resize((1024, 1024), Image.LANCZOS))
canvas.paste(big.resize((856, 856), Image.LANCZOS), ((1024 - 856) // 2,) * 2, big.resize((856, 856), Image.LANCZOS))

iconset = "/tmp/privacraft.iconset"
os.makedirs(iconset, exist_ok=True)
for size in (16, 32, 64, 128, 256, 512):
    canvas.resize((size, size), Image.LANCZOS).save(f"{iconset}/icon_{size}x{size}.png")
    canvas.resize((size * 2, size * 2), Image.LANCZOS).save(f"{iconset}/icon_{size}x{size}@2x.png")
os.system(f'iconutil -c icns "{iconset}" -o "{OUT_ICNS}"')
print("OK", OUT_RES, OUT_ICNS)
