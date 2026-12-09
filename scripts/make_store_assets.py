#!/usr/bin/env python3
"""Builds Play Store graphics: 512 icon, 1024x500 feature graphic, 9:16 framed phone screenshots."""
import subprocess, sys, os
from PIL import Image, ImageDraw, ImageFont, ImageFilter

SHOTS = sys.argv[1]          # folder with raw emulator screenshots (1080x2400)
OUT = sys.argv[2]            # store/ folder
F = "/usr/share/fonts/truetype/google-fonts/ofl/firasans/FiraSans-Bold.ttf"
FR = F.replace("Bold", "Regular") if os.path.exists(F.replace("Bold", "Regular")) else F
BG_TOP, BG_BOT, GOLD, LILAC = (20, 12, 48), (7, 19, 33), (255, 200, 61), (183, 172, 230)

MARK = '''<path stroke="#FFC83D" stroke-width="5.5" stroke-linecap="round" fill="none" d="M68.5,34.5A24,24 0,1 0,72 62"/>
<path stroke="#FFC83D" stroke-width="2.6" stroke-linecap="round" stroke-opacity="0.85" fill="none" d="M73,47.5A9,9 0,0 1,73 60.5M78,44A14,14 0,0 1,78 64"/>
<path fill="#B7ACE6" d="M40,56C39.5,46 46,42.5 52,43C60,43.5 64,48 63.5,55C63,62.5 57,65.5 51,65.3C44.5,65 40.2,61.5 40,56Z"/>
<path fill="#FFFFFF" fill-opacity="0.3" d="M44.5,49.5a3.5,1.8 0,1 0,7 0a3.5,1.8 0,1 0,-7 0z"/>
<path stroke="#241A4A" stroke-width="1.6" stroke-linecap="round" fill="none" d="M46.5,54.5Q48,52.8 49.5,54.5M54.5,54.5Q56,52.8 57.5,54.5M49.5,58.5Q52,60.5 54.5,58.5"/>'''

def svg_png(svg, path, w, h):
    subprocess.run(["rsvg-convert", "-w", str(w), "-h", str(h), "-o", path], input=svg.encode(), check=True)

def gradient(w, h, top=BG_TOP, bot=BG_BOT):
    im = Image.new("RGB", (w, h))
    d = ImageDraw.Draw(im)
    for y in range(h):
        t = y / max(1, h - 1)
        d.line([(0, y), (w, y)], fill=tuple(int(top[i] + (bot[i] - top[i]) * t) for i in range(3)))
    return im

def glow(im, xy, r, color, alpha=90):
    layer = Image.new("RGBA", im.size, (0, 0, 0, 0))
    ImageDraw.Draw(layer).ellipse([xy[0]-r, xy[1]-r, xy[0]+r, xy[1]+r], fill=color + (alpha,))
    layer = layer.filter(ImageFilter.GaussianBlur(r * 0.6))
    return Image.alpha_composite(im.convert("RGBA"), layer)

# 1) 512x512 icon (full square, Play rounds the corners itself)
svg_png(f'''<svg xmlns="http://www.w3.org/2000/svg" viewBox="18 18 72 72">
<defs><radialGradient id="g" cx="50%" cy="40%" r="75%"><stop offset="0" stop-color="#2A1B5E"/><stop offset="1" stop-color="#071321"/></radialGradient></defs>
<rect x="0" y="0" width="108" height="108" fill="url(#g)"/>{MARK}</svg>''', f"{OUT}/graphics/icon-512.png", 512, 512)

# 2) Feature graphic 1024x500
fg = gradient(1024, 500, (34, 20, 78), (7, 19, 33))
fg = glow(fg, (250, 250), 210, GOLD, 55)
fg = glow(fg, (860, 80), 160, LILAC, 45)
svg_png(f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="24 24 60 60">{MARK}</svg>', "/tmp/mark.png", 380, 380)
fg.alpha_composite(Image.open("/tmp/mark.png").convert("RGBA"), (60, 60))
d = ImageDraw.Draw(fg)
d.text((470, 150), "Echo Stone", font=ImageFont.truetype(F, 86), fill=(255, 255, 255))
d.text((474, 262), "Chat, call & share", font=ImageFont.truetype(FR, 40), fill=GOLD)
d.text((474, 312), "with no signal at all.", font=ImageFont.truetype(FR, 40), fill=GOLD)
d.text((474, 385), "Bluetooth & Wi-Fi mesh · End-to-end encrypted", font=ImageFont.truetype(FR, 24), fill=LILAC)
fg.convert("RGB").save(f"{OUT}/graphics/feature-1024x500.png")

# 3) Framed screenshots 1080x1920 (9:16, within Play's 2:1 limit)
CAPS = [
    ("05_campfire.png", "Talk with everyone nearby", "No SIM, no Wi-Fi, no internet"),
    ("07_private_chat.png", "Private chats, sealed tight", "End-to-end encrypted on your phone"),
    ("13_incoming_video_call.png", "Video & voice calls offline", "Phone to phone, in range"),
    ("12_emergency_sos.png", "One-tap SOS", "Alerts hop across every phone nearby"),
    ("17_friends_radar.png", "Find your crew", "Friends radar and meet-up points"),
    ("15_team_features.png", "Built for small teams", "Polls, to-dos and announcements"),
    ("08_sticker_picker.png", "Say it with stickers", "Animated packs made for Echo Stone"),
    ("10_network.png", "See your mesh grow", "Messages hop phone to phone"),
]
W, H, PAD = 1080, 1920, 70
for i, (name, title, sub) in enumerate(CAPS, 1):
    canvas = gradient(W, H, (40, 24, 92), (7, 19, 33))
    canvas = glow(canvas, (W // 2, 300), 380, GOLD if i % 2 else LILAC, 40)
    d = ImageDraw.Draw(canvas)
    tf, sf = ImageFont.truetype(F, 74), ImageFont.truetype(FR, 44)
    d.text((W // 2, 150), title, font=tf, fill=(255, 255, 255), anchor="mm")
    d.text((W // 2, 240), sub, font=sf, fill=GOLD, anchor="mm")
    shot = Image.open(f"{SHOTS}/{name}").convert("RGB")
    sh = H - 330 - PAD
    sw = int(shot.width * sh / shot.height)
    shot = shot.resize((sw, sh), Image.LANCZOS)
    x, y = (W - sw) // 2, 330
    mask = Image.new("L", (sw, sh), 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, sw, sh], 48, fill=255)
    d.rounded_rectangle([x - 14, y - 14, x + sw + 14, y + sh + 14], 60, fill=(18, 14, 36), outline=(110, 96, 170), width=3)
    canvas.paste(shot, (x, y), mask)
    canvas.convert("RGB").save(f"{OUT}/screenshots/phone-{i:02d}.png")
print("done")
