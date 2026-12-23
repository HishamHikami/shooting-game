#!/usr/bin/env python3
"""
Store screenshots: frames rendered from the game (StoreShots test, 2868 x 1320) with a headline on top.

  STORE_SHOTS=1 ./gradlew :shared:desktopTest --tests '*StoreShots*'
  python3 store-listing/make_store_shots.py

Writes store-listing/appstore/iphone-N-*.png (2622 x 1206: App Store Connect's "iPhone with Dynamic
Island (medium display)", landscape), store-listing/appstore/large/iphone-N-*.png (2868 x 1320, for a
large-display slot if Apple asks for one), and
store-listing/phone-N-*.png (1920 x 1080, Google Play), and for iPhone Duo (App Store Connect's own slots,
which take no other size) store-listing/appstore/duo-outer/ (2034 x 1398, the outer display) and
store-listing/appstore/duo-inner/ (2853 x 2007, the inner display), framed from frames rendered at
those screens' sizes so each shows its own layout:

  STORE_SHOTS=1 STORE_SIZE=2034x1398 STORE_DENSITY=3 STORE_RAW_DIR=build/store-raw-duo-outer \
      ./gradlew :shared:desktopTest --tests '*StoreShots*' --rerun
  STORE_SHOTS=1 STORE_SIZE=2853x2007 STORE_DENSITY=3 STORE_RAW_DIR=build/store-raw-duo-inner \
      ./gradlew :shared:desktopTest --tests '*StoreShots*' --rerun
"""
import os
from PIL import Image, ImageDraw, ImageFilter, ImageFont

HERE = os.path.dirname(os.path.abspath(__file__))
RAW = os.path.join(HERE, "..", "shared", "build", "store-raw")
BOLD = "/usr/share/fonts/opentype/inter/Inter-ExtraBold.otf"
SEMI = "/usr/share/fonts/opentype/inter/Inter-SemiBold.otf"
BG = (10, 12, 10)
AMBER = (232, 197, 71)
CREAM = (230, 220, 196)

# (raw frame, file name, headline, line under it), in store order.
SHOTS = [
    ("1_squad", "squad", "PICK YOUR SQUAD", "10 soldiers, 3 go in. Lose one and they're gone for good."),
    ("3_takedown", "takedown", "STRIKE FROM THE SHADOWS", "Silent takedowns. Mark targets and your squad takes them out."),
    ("5_orders", "orders", "COMMAND YOUR TEAM", "Flank the back door, breach, cover, regroup."),
    ("4_night", "night", "NIGHT, RAIN AND SEARCHLIGHTS", "Free the hostage and take the arms broker alive."),
    ("2_briefing", "briefing", "PLAN EVERY OPERATION", "Read the intel, pick your way in, choose who goes."),
    ("6_deepwell", "operations", "FROM THE DESERT TO THE ICE", "4 operations and 5 side missions. How you finish one decides what opens next."),
    ("7_map", "map", "ALWAYS KNOW YOUR NEXT MOVE", "Full map, mission checklist and waypoints."),
    ("8_loadout", "loadout", "BUILD YOUR LOADOUT", "Rifles, SMGs, LMGs, snipers and shotguns, with attachments."),
]


def rounded(img, r):
    mask = Image.new("L", img.size, 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, img.size[0] - 1, img.size[1] - 1], r, fill=255)
    out = Image.new("RGBA", img.size)
    out.paste(img, (0, 0), mask)
    return out


def compose(frame, W, H, head, sub):
    can = Image.new("RGB", (W, H), BG)
    # A soft amber glow behind the screen.
    glow = Image.new("RGB", (W, H), BG)
    ImageDraw.Draw(glow).ellipse([W * 0.15, H * 0.25, W * 0.85, H * 1.1], fill=(46, 38, 16))
    can = Image.blend(can, glow.filter(ImageFilter.GaussianBlur(H // 6)), 1.0)
    d = ImageDraw.Draw(can)
    band = int(H * 0.18)
    hf = ImageFont.truetype(BOLD, int(H * 0.068))
    sf = ImageFont.truetype(SEMI, int(H * 0.034))
    d.text((W / 2, band * 0.40), head, font=hf, fill=AMBER, anchor="mm")
    d.text((W / 2, band * 0.80), sub, font=sf, fill=CREAM, anchor="mm")
    m = int(H * 0.035)
    aw, ah = W - 2 * m, H - band - m
    k = min(aw / frame.width, ah / frame.height)
    fw, fh = int(frame.width * k), int(frame.height * k)
    shot = rounded(frame.convert("RGB").resize((fw, fh), Image.LANCZOS), int(H * 0.025))
    x, y = (W - fw) // 2, band + (ah - fh) // 2 + m // 2
    shadow = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    ImageDraw.Draw(shadow).rounded_rectangle([x, y + 8, x + fw, y + fh + 8], int(H * 0.025), fill=(0, 0, 0, 170))
    can.paste(shadow.filter(ImageFilter.GaussianBlur(14)), (0, 0), shadow.filter(ImageFilter.GaussianBlur(14)))
    can.paste(shot, (x, y), shot)
    ImageDraw.Draw(can).rounded_rectangle([x, y, x + fw, y + fh], int(H * 0.025), outline=(232, 197, 71), width=max(2, H // 400))
    return can


def main():
    app = os.path.join(HERE, "appstore")
    large = os.path.join(app, "large")
    os.makedirs(large, exist_ok=True)
    for f in os.listdir(large):
        if f.endswith(".png"):
            os.remove(os.path.join(large, f))
    for f in os.listdir(HERE):
        if f.startswith("phone-") and f.endswith(".png"):
            os.remove(os.path.join(HERE, f))
    for f in os.listdir(app):
        if f.startswith("iphone-") and f.endswith(".png"):
            os.remove(os.path.join(app, f))
    for i, (raw, name, head, sub) in enumerate(SHOTS, 1):
        frame = Image.open(os.path.join(RAW, raw + ".png"))
        compose(frame, 2622, 1206, head, sub).save(os.path.join(app, f"iphone-{i}-{name}.png"), optimize=True)
        compose(frame, 2868, 1320, head, sub).save(os.path.join(large, f"iphone-{i}-{name}.png"), optimize=True)
        compose(frame, 1920, 1080, head, sub).save(os.path.join(HERE, f"phone-{i}-{name}.png"), optimize=True)
        print("made", i, name)
    # iPhone Duo: each display from its own frames, at its own size.
    for key, (W, H) in (("duo-outer", (2034, 1398)), ("duo-inner", (2853, 2007))):
        raw_dir = os.path.join(HERE, "..", "shared", "build", "store-raw-" + key)
        if not os.path.isdir(raw_dir):
            print("skipped", key, "(no frames: see the top of this file)")
            continue
        out = os.path.join(app, key)
        os.makedirs(out, exist_ok=True)
        for f in os.listdir(out):
            if f.endswith(".png"):
                os.remove(os.path.join(out, f))
        for i, (raw, name, head, sub) in enumerate(SHOTS, 1):
            frame = Image.open(os.path.join(raw_dir, raw + ".png"))
            compose(frame, W, H, head, sub).save(os.path.join(out, f"iphone-duo-{i}-{name}.png"), optimize=True)
        print("made", key)




def banner(W, H, lineup_file, lineup_w, logo, out):
    """The squad lined up under the logo, on a dark, blurred mission: [logo] is the logo's height
    as a share of H, [lineup_w] the squad's width as a share of W."""
    MONO = "/usr/share/fonts/truetype/dejavu/DejaVuSansMono-Bold.ttf"
    bg = Image.open(os.path.join(RAW, "3_takedown.png")).convert("RGB")
    k = max(W / bg.width, H / bg.height)
    bg = bg.resize((int(bg.width * k), int(bg.height * k)), Image.LANCZOS)
    bg = bg.crop(((bg.width - W) // 2, (bg.height - H) // 2, (bg.width - W) // 2 + W, (bg.height - H) // 2 + H))
    bg = bg.filter(ImageFilter.GaussianBlur(H // 25))
    can = Image.blend(bg, Image.new("RGB", (W, H), BG), 0.8)
    # A warm glow behind the squad.
    glow = Image.new("L", (W, H), 0)
    ImageDraw.Draw(glow).ellipse([W * 0.12, H * 0.42, W * 0.88, H * 1.25], fill=150)
    can = Image.composite(Image.new("RGB", (W, H), (70, 52, 18)), can, glow.filter(ImageFilter.GaussianBlur(H // 8)))
    d = ImageDraw.Draw(can)
    # The logo: amber letters with a red offset, like the title screen.
    size = int(H * logo)
    lf = ImageFont.truetype(MONO, size)
    ly = H * 0.06 + size * 0.55
    off = max(2, size // 19)
    for dx, col in ((off, (208, 64, 48)), (0, (242, 163, 58))):
        d.text((W / 2 + dx, ly + dx), "SIEGELINE", font=lf, fill=col, anchor="mm")
    tf = ImageFont.truetype(MONO, int(size * 0.24))
    ty = ly + size * 0.68
    d.text((W / 2, ty), "T A C T I C A L   S Q U A D   O P S", font=tf, fill=CREAM, anchor="mm")
    d.line([W * 0.3, ty + size * 0.24, W * 0.7, ty + size * 0.24], fill=(140, 122, 82), width=max(2, H // 330))
    lineup = Image.open(os.path.join(RAW, lineup_file)).convert("RGBA")
    lineup = lineup.crop(lineup.getbbox())  # no empty space round them
    lk = min(W * lineup_w / lineup.width, (H - (ty + size * 0.34) - H * 0.03) / lineup.height)
    lineup = lineup.resize((int(lineup.width * lk), int(lineup.height * lk)), Image.LANCZOS)
    can.paste(lineup, ((W - lineup.width) // 2, H - lineup.height - int(H * 0.012)), lineup)
    return can


def feature_graphic():
    """Google Play feature graphic (the header, and the card in search results): 1024 x 500."""
    banner(2048, 1000, "lineup.png", 0.93, 0.19, None).resize((1024, 500), Image.LANCZOS) \
        .save(os.path.join(HERE, "feature-1024x500.png"), optimize=True)
    print("made feature graphic")


def app_store_header():
    """App Store header and search-results image: 5244 x 2950 (16:9).

    On an iPhone held upright the App Store shows only the middle of it (about the centre 40% of the
    width, the top half), so the logo and the faces of the middle soldiers sit in that column; the
    rest of the squad stands either side for the wider screens (iPad, Mac)."""
    W, H = 5244, 2950
    MONO = "/usr/share/fonts/truetype/dejavu/DejaVuSansMono-Bold.ttf"
    bg = Image.open(os.path.join(RAW, "4_night.png")).convert("RGB")
    k = max(W / bg.width, H / bg.height)
    bg = bg.resize((int(bg.width * k), int(bg.height * k)), Image.LANCZOS)
    bg = bg.crop(((bg.width - W) // 2, (bg.height - H) // 2, (bg.width - W) // 2 + W, (bg.height - H) // 2 + H))
    can = Image.blend(bg.filter(ImageFilter.GaussianBlur(H // 25)), Image.new("RGB", (W, H), BG), 0.78)
    glow = Image.new("L", (W, H), 0)
    ImageDraw.Draw(glow).ellipse([W * 0.2, H * 0.12, W * 0.8, H * 0.8], fill=140)
    can = Image.composite(Image.new("RGB", (W, H), (70, 52, 18)), can, glow.filter(ImageFilter.GaussianBlur(H // 7)))
    # Below the squad (seen only on wide screens): the mission ground fading in.
    # The briefing's satellite map (no buttons on it), stretched across.
    raw = Image.open(os.path.join(RAW, "2_briefing.png")).convert("RGB")
    rw, rh = raw.size
    scene = raw.crop((int(rw * 0.04), int(rh * 0.1), int(rw * 0.43), int(rh * 0.6)))
    scene = scene.resize((W, int(scene.height * W / scene.width)), Image.LANCZOS).filter(ImageFilter.GaussianBlur(18))
    scene = scene.crop((0, 0, W, H)) if scene.height >= H else scene.resize((W, H))
    fade = Image.linear_gradient("L").resize((W, H))
    fade = fade.point(lambda v: 0 if v < 150 else int((v - 150) / 105 * 95))
    can = Image.composite(scene, can, fade)
    d = ImageDraw.Draw(can)
    # The logo, inside the centre column (about 36% of the width).
    size = 0
    for s_ in range(100, 900, 4):
        if ImageFont.truetype(MONO, s_).getlength("SIEGELINE") > W * 0.36:
            break
        size = s_
    lf = ImageFont.truetype(MONO, size)
    ly = H * 0.115
    off = max(3, size // 19)
    for dx, col in ((off, (208, 64, 48)), (0, (242, 163, 58))):
        d.text((W / 2 + dx, ly + dx), "SIEGELINE", font=lf, fill=col, anchor="mm")
    tag = "T A C T I C A L   S Q U A D   O P S"
    tsize = 0
    for s_ in range(20, 300, 2):
        if ImageFont.truetype(MONO, s_).getlength(tag) > W * 0.34:
            break
        tsize = s_
    ty = ly + size * 0.62
    d.text((W / 2, ty), tag, font=ImageFont.truetype(MONO, tsize), fill=CREAM, anchor="mm")
    d.line([W * 0.36, ty + tsize * 1.1, W * 0.64, ty + tsize * 1.1], fill=(140, 122, 82), width=6)
    # The squad: a row of seven across, just under the logo, faces in the top half.
    lineup = Image.open(os.path.join(RAW, "lineup_wide_big.png")).convert("RGBA")
    lineup = lineup.crop(lineup.getbbox())
    lk = W * 0.9 / lineup.width
    lineup = lineup.resize((int(lineup.width * lk), int(lineup.height * lk)), Image.LANCZOS)
    top = int(ty + tsize * 1.1 + H * 0.045)
    can.paste(lineup, ((W - lineup.width) // 2, top), lineup)
    can.save(os.path.join(HERE, "appstore", "header-5244x2950.png"), optimize=True)
    print("made App Store header", "logo", size, "squad", top, top + lineup.height)


if __name__ == "__main__":
    main()
    feature_graphic()
    app_store_header()
