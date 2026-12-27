#!/usr/bin/env python3
"""
A news-style Instagram carousel (1080x1350): a news-thumbnail cover (a real gameplay frame, a red NEWS tag,
a serif headline), then calm statement slides (light grey, serif, one keyword in colour, a page counter and a
swipe arrow), and a last slide with the call to action and the app icon.

  python3 make_carousel.py <recording.mp4> <out dir>
"""
import os, subprocess, sys
from PIL import Image, ImageDraw, ImageFilter, ImageFont

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.join(HERE, "..")
W, H = 1080, 1350
SERIF = "/usr/share/fonts/truetype/liberation/LiberationSerif-Regular.ttf"
SERIF_B = "/usr/share/fonts/truetype/liberation/LiberationSerif-Bold.ttf"
SANS_B = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"
EMOJI = "/usr/share/fonts/truetype/noto/NotoColorEmoji.ttf"
LOGO = os.path.join(HERE, "logo_line.png")
ICON = os.path.join(REPO, "iosApp/Siegeline/Assets.xcassets/AppIcon.appiconset/icon-1024.png")
BG, PAPER, INK, KEY, RED, GREY = (7, 5, 3), (238, 238, 236), (24, 22, 20), (176, 92, 10), (214, 40, 28), (110, 110, 108)

COVER = dict(frame=47.0, crop=(560, 40, 1640, 800), tag="NEWS",
             headline="Siegeline's soldiers don't follow scripts. They listen.")
# Each slide: a list of blocks. ("h", text) is a keyword heading in colour; ("p", text) a paragraph, where
# *word* is set in the keyword colour; ("e", emoji, text) a list line with an emoji.
SLIDES = [
    [("p", "Want a game you can play on a short break, that still feels real?"),
     ("p", "Most quick games give you enemies that stand and wait."),
     ("p", "Ours *listen.*")],
    [("h", "The enemies"),
     ("p", "Guards hear your footsteps and the doors you open. They don't know where you are, only where the "
           "sound came from, so they walk over to check."),
     ("p", "If one spots you, he shouts. The nearest come to where he saw you. The rest hold their posts and watch.")],
    [("h", "Your squad"),
     ("p", "One tap and they move. Tell them to go silent, and they take guards down quietly."),
     ("p", "Get hit, and they come for you. They drag you to cover and get you back on your feet."),
     ("p", "Lose one, and they're gone for good.")],
    [("h", "Made to look like 1996"),
     ("p", "We drew it the way games looked in the 90s: from above, chunky, easy to read at a glance."),
     ("p", "Only the soldiers are modern.")],
    [("p", "Play Season 1 today:"),
     ("e", "\U0001F193", "Free to download"),
     ("e", "\U0001F6AB", "No ads"),
     ("e", "\U0001F449", "Link in bio")],
]


def font(path, size):
    return ImageFont.truetype(path, size)


def frame(rec, t, out):
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-ss", str(t), "-i", rec, "-frames:v", "1", out], check=True)
    return Image.open(out).convert("RGB")


def wrap(d, words, f, width):
    """Words (each (text, colour)) into lines no wider than width."""
    lines, line = [], []
    for w in words:
        trial = line + [w]
        if line and d.textlength(" ".join(t for t, _ in trial), font=f) > width:
            lines.append(line)
            line = [w]
        else:
            line = trial
    if line:
        lines.append(line)
    return lines


def words_of(text, colour):
    out, key = [], False
    for w in text.split(" "):
        k = key or w.startswith("*")
        out.append((w.strip("*"), KEY if k else colour))
        key = k and not w.endswith("*")
    return out


def emoji(ch, size):
    f = ImageFont.truetype(EMOJI, 109)
    im = Image.new("RGBA", (140, 140), (0, 0, 0, 0))
    ImageDraw.Draw(im).text((4, 4), ch, font=f, embedded_color=True)
    im = im.crop(im.getbbox())
    return im.resize((size, int(size * im.height / im.width)), Image.LANCZOS)


def cover(rec, tmp):
    im = Image.new("RGB", (W, H), BG)
    # The gameplay frame, tilted like a card on the desk, with a soft shadow.
    shot = frame(rec, COVER["frame"], os.path.join(tmp, "cover.png")).crop(COVER["crop"])
    shot = shot.resize((1000, int(980 * shot.height / shot.width)), Image.LANCZOS)
    mask = Image.new("L", shot.size, 0)
    ImageDraw.Draw(mask).rounded_rectangle((0, 0, *shot.size), 26, fill=255)
    card = Image.new("RGBA", shot.size)
    card.paste(shot, (0, 0), mask)
    card = card.rotate(4, resample=Image.BICUBIC, expand=True)
    shadow = Image.new("RGBA", card.size, (0, 0, 0, 0))
    shadow.paste((0, 0, 0, 200), (0, 0), card.split()[3])
    shadow = shadow.filter(ImageFilter.GaussianBlur(24))
    x, y = (W - card.width) // 2, 215
    im.paste(shadow, (x + 10, y + 24), shadow)
    im.paste(card, (x, y), card)
    # The logo on one line, its black keyed out.
    logo = Image.open(LOGO).convert("RGBA")
    px = logo.load()
    for j in range(logo.height):
        for i in range(logo.width):
            r, g, b, a = px[i, j]
            if r < 30 and g < 26 and b < 22:
                px[i, j] = (0, 0, 0, 0)
    logo = logo.resize((620, int(620 * logo.height / logo.width)), Image.LANCZOS)
    im.paste(logo, ((W - logo.width) // 2, 80), logo)
    # Fade to black under the headline.
    fade = Image.new("L", (1, 520))
    for j in range(520):
        fade.putpixel((0, j), int(255 * min(1, (j / 330) ** 1.4)))
    im.paste(Image.new("RGB", (W, 520), BG), (0, H - 520), fade.resize((W, 520)))
    d = ImageDraw.Draw(im)
    f = font(SERIF_B, 70)
    lines = wrap(d, words_of(COVER["headline"], (255, 255, 255)), f, W - 120)
    ty = H - 80 - len(lines) * 82
    tf = font(SERIF_B, 46)
    tw = d.textlength(COVER["tag"], font=tf)
    d.rectangle((60, ty - 104, 60 + tw + 36, ty - 30), fill=RED, outline=(255, 255, 255), width=3)
    d.text((78, ty - 97), COVER["tag"], font=tf, fill=(255, 255, 255))
    for i, line in enumerate(lines):
        d.text((60, ty + i * 82), " ".join(t for t, _ in line), font=f, fill=(255, 255, 255))
    return im


def slide(blocks, n, total, last):
    im = Image.new("RGB", (W, H), PAPER)
    d = ImageDraw.Draw(im)
    fp, fh, left, width = font(SERIF, 54), font(SERIF, 72), 90, W - 180
    # Lay the blocks out, then centre them a little above the middle, as a statement page reads.
    items, y = [], 0
    for b in blocks:
        if b[0] == "h":
            items.append(("h", y, b[1]))
            y += 112
        elif b[0] == "e":
            items.append(("e", y, b[1], b[2]))
            y += 78
        else:
            lines = wrap(d, words_of(b[1], INK), fp, width)
            for line in lines:
                items.append(("l", y, line))
                y += 70
            y += 44
    y0 = (H - y) // 2 - 40
    for it in items:
        yy = y0 + it[1]
        if it[0] == "h":
            d.text((left, yy), it[2], font=fh, fill=KEY)
        elif it[0] == "e":
            em = emoji(it[2], 50)
            im.paste(em, (left, yy + 6), em)
            d.text((left + 72, yy), it[3], font=fp, fill=INK)
        else:
            x = left
            for t, c in it[2]:
                d.text((x, yy), t, font=fp, fill=c)
                x += d.textlength(t + " ", font=fp)
    # Page counter, top right.
    cf = font(SANS_B, 26)
    label = f"{n}/{total}"
    lw = d.textlength(label, font=cf)
    d.rounded_rectangle((W - 70 - lw - 28, 50, W - 70, 96), 23, fill=(96, 96, 94))
    d.text((W - 70 - lw - 14, 58), label, font=cf, fill=(255, 255, 255))
    if last:
        icon = Image.open(ICON).convert("RGBA").resize((120, 120), Image.LANCZOS)
        m = Image.new("L", icon.size, 0)
        ImageDraw.Draw(m).rounded_rectangle((0, 0, 120, 120), 28, fill=255)
        im.paste(icon, (W - 70 - 120, H - 70 - 120), m)
    else:
        # The swipe arrow, bottom right.
        ax, ay = W - 90, H - 100
        d.line((ax - 70, ay, ax - 6, ay), fill=RED, width=9)
        d.polygon([(ax, ay), (ax - 30, ay - 24), (ax - 30, ay + 24)], fill=RED)
    return im


def main(rec, out):
    tmp = os.path.join(out, ".carousel")
    os.makedirs(tmp, exist_ok=True)
    total = len(SLIDES) + 1
    pages = [cover(rec, tmp)] + [slide(b, i + 2, total, i == len(SLIDES) - 1) for i, b in enumerate(SLIDES)]
    for i, p in enumerate(pages):
        dst = os.path.join(out, f"siegeline-news-{i + 1}.jpg")
        p.save(dst, quality=94)
        print(dst)


if __name__ == "__main__":
    main(*sys.argv[1:3])
