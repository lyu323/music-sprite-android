#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""生成通知小图标、示例 LRC 和手机版效果预览图（仅用于文档展示）。"""
import os
import math
import random
from PIL import Image, ImageDraw, ImageFont, ImageFilter

ROOT = os.path.join(os.path.dirname(__file__), "..")
RES = os.path.join(ROOT, "app", "src", "main", "res")
ASSETS = os.path.join(ROOT, "app", "src", "main", "assets")
FONT = "/usr/share/fonts/truetype/wqy/wqy-microhei.ttc"


def font(sz):
    return ImageFont.truetype(FONT, sz)


# ---------- 通知栏小图标（白色单色音符） ----------
def gen_stat_icons():
    for folder, size in [("drawable-mdpi", 24), ("drawable-hdpi", 36),
                         ("drawable-xhdpi", 48), ("drawable-xxhdpi", 72),
                         ("drawable-xxxhdpi", 96)]:
        d = os.path.join(RES, folder)
        os.makedirs(d, exist_ok=True)
        S = 4
        im = Image.new("RGBA", (size * S, size * S), (0, 0, 0, 0))
        p = ImageDraw.Draw(im)
        w = size * S
        # 符头
        p.ellipse([w * .16, w * .52, w * .58, w * .82], fill="white")
        # 符干
        p.rectangle([w * .52, w * .14, w * .60, w * .68], fill="white")
        # 符尾
        p.polygon([(w * .58, w * .14), (w * .88, w * .26),
                   (w * .86, w * .40), (w * .58, w * .30)], fill="white")
        im.resize((size, size), Image.LANCZOS).save(os.path.join(d, "ic_stat.png"))
    print("ic_stat icons ok")


# ---------- 示例 LRC ----------
def gen_demo_lrc():
    os.makedirs(os.path.join(ASSETS, "lrc"), exist_ok=True)
    lines = [
        "[ti:微风来信]", "[ar:音乐精灵]", "[offset:0]",
        "[00:00.00]♪ 微风来信 · 演示歌词",
        "[00:03.20]窗台的光 慢慢亮起来",
        "[00:07.50]我把耳机 分你一半",
        "[00:11.80]音符落在 透明的指尖",
        "[00:16.10]小精灵 跟着轻轻摇",
        "[00:20.40]换一件新衣 再跳一跳",
        "[00:24.70]这一句 正好唱到你",
        "[00:29.00]♪",
    ]
    with open(os.path.join(ASSETS, "lrc", "demo.lrc"), "w", encoding="utf-8") as f:
        f.write("\n".join(lines) + "\n")
    print("demo.lrc ok")


# ---------- 预览图 ----------
def star(d, cx, cy, r, fill):
    pts = []
    for i in range(8):
        a = -math.pi / 2 + i * math.pi / 4
        rad = r if i % 2 == 0 else r * .38
        pts.append((cx + math.cos(a) * rad, cy + math.sin(a) * rad))
    d.polygon(pts, fill=fill)


def gradient(w, h, top, bottom):
    im = Image.new("RGB", (w, h))
    d = ImageDraw.Draw(im)
    for y in range(h):
        t = y / max(1, h - 1)
        d.line([(0, y), (w, y)], fill=tuple(int(top[i] + (bottom[i] - top[i]) * t) for i in range(3)))
    return im


def gen_preview():
    W, H = 540, 1080
    canvas = Image.new("RGB", (W, H), "#EDF1FA")
    cd = ImageDraw.Draw(canvas)
    cd.rounded_rectangle([18, 22, W - 18, H - 22], radius=46, fill="#20263F")
    sx0, sy0, sx1, sy1 = 30, 34, W - 30, H - 34
    screen = gradient(sx1 - sx0, sy1 - sy0, (26, 24, 68), (120, 78, 168))
    sd = ImageDraw.Draw(screen, "RGBA")
    # 光斑
    for (x, y, r, c) in [(80, 180, 190, (110, 90, 230, 60)),
                         (390, 620, 210, (255, 120, 190, 45)),
                         (160, 860, 170, (90, 200, 255, 45))]:
        sd.ellipse([x - r, y - r, x + r, y + r], fill=c)
    screen = screen.filter(ImageFilter.GaussianBlur(0))
    sd = ImageDraw.Draw(screen, "RGBA")

    # 状态栏
    sd.text((26, 16), "9:41", font=font(19), fill=(255, 255, 255, 235))
    sd.rounded_rectangle([396, 18, 420, 30], radius=3, fill=(255, 255, 255, 180))
    sd.rounded_rectangle([424, 14, 446, 32], radius=4, outline=(255, 255, 255, 210), width=2)
    sd.text((28, 52), "12月1日 星期二", font=font(13), fill=(255, 255, 255, 170))

    # 桌面图标
    colors = ["#FF8FA8", "#7CC7FF", "#FFD479", "#A6E3B4",
              "#C3A6FF", "#FFAF7A", "#8FE0D8", "#F49BC0",
              "#9DB4FF", "#FFC48F", "#B7E1A1", "#E2A6FF"]
    labels = ["音乐", "相册", "相机", "日历", "天气", "时钟",
              "备忘录", "文件", "设置", "视频", "地图", "商店"]
    for i, (c, lab) in enumerate(zip(colors, labels)):
        col, row = i % 4, i // 4
        x = 40 + col * 112
        y = 120 + row * 130
        sd.rounded_rectangle([x, y, x + 72, y + 72], radius=20, fill=c)
        sd.rounded_rectangle([x + 16, y + 14, x + 56, y + 30], radius=6,
                             fill=(255, 255, 255, 90))
        sd.text((x + 4, y + 80), lab, font=font(13), fill=(255, 255, 255, 210))

    # Dock
    sd.rounded_rectangle([34, 906, 446, 982], radius=28, fill=(255, 255, 255, 34))
    for k, c in enumerate(["#7CC7FF", "#A6E3B4", "#FF8FA8", "#FFD479"]):
        x = 58 + k * 100
        sd.rounded_rectangle([x, 922, x + 64, 966], radius=18, fill=c)

    # ---------- 悬浮桌宠 ----------
    # 粒子
    rnd = random.Random(7)
    for _ in range(46):
        x = rnd.randint(120, 470)
        y = rnd.randint(430, 900)
        r = rnd.choice([2, 3, 4, 6])
        col = rnd.choice([(255, 224, 122, 210), (255, 255, 255, 190),
                          (126, 200, 255, 200), (255, 150, 190, 190)])
        if rnd.random() < .45:
            star(sd, x, y, r * 2, col)
        else:
            sd.ellipse([x - r, y - r, x + r, y + r], fill=col)

    # 歌词气泡
    bx0, by0, bx1, by1 = 96, 452, 466, 546
    sd.rounded_rectangle([bx0 + 3, by0 + 6, bx1 + 3, by1 + 6], radius=22,
                         fill=(20, 16, 50, 70))
    sd.rounded_rectangle([bx0, by0, bx1, by1], radius=22, fill=(255, 255, 255, 240))
    sd.rounded_rectangle([bx0 + 12, by0 + 18, bx0 + 16, by1 - 18], radius=2,
                         fill=(126, 200, 255, 255))
    sd.text((bx0 + 28, by0 + 16), "音符落在 透明的指尖", font=font(20), fill=(31, 42, 68, 255))
    sd.text((bx0 + 28, by0 + 50), "LRCLIB · 逐句同步 · 微风来信", font=font(13),
            fill=(122, 135, 168, 255))

    # 立绘
    pet = Image.open(os.path.join(ASSETS, "skins", "skin0", "sing_2.png")).convert("RGBA")
    pet = pet.resize((232, 290), Image.LANCZOS)
    screen.paste(pet, (168, 552), pet)

    # 精灵下方光晕
    glow = Image.new("RGBA", (260, 60), (0, 0, 0, 0))
    gd = ImageDraw.Draw(glow)
    gd.ellipse([20, 10, 240, 50], fill=(126, 200, 255, 55))
    screen.paste(glow, (150, 826), glow)

    # 换装小标签
    sd.rounded_rectangle([340, 856, 466, 890], radius=17, fill=(255, 255, 255, 55))
    sd.text((352, 862), "双击换装 ①②③", font=font(13), fill=(255, 255, 255, 235))

    # 底部提示条
    sd.rounded_rectangle([34, 838, 150, 872], radius=18, fill=(255, 255, 255, 40))
    sd.text((46, 846), "♪ 正在播放", font=font(13), fill=(255, 255, 255, 220))

    canvas.paste(screen, (sx0, sy0))
    # 手机外框高光
    cd.rounded_rectangle([18, 22, W - 18, H - 22], radius=46,
                         outline=(255, 255, 255, 60), width=2)
    out = os.path.join(ROOT, "手机版效果预览.png")
    canvas.save(out)
    print("preview ->", out)


def gen_skins_preview():
    """三套换装并排图"""
    W, H = 780, 380
    im = gradient(W, H, (238, 243, 255), (222, 230, 252))
    d = ImageDraw.Draw(im, "RGBA")
    d.text((30, 20), "三套换装立绘（PNG 序列帧 · 双击桌宠切换）", font=font(20), fill=(31, 42, 68, 255))
    for i, name in enumerate(["星海蓝", "樱粉", "夜曜紫"]):
        x = 40 + i * 250
        d.rounded_rectangle([x, 66, x + 220, 330], radius=24, fill=(255, 255, 255, 220))
        pet = Image.open(os.path.join(ASSETS, "skins", "skin%d" % i, "happy_1.png")).convert("RGBA")
        pet = pet.resize((160, 200), Image.LANCZOS)
        im.paste(pet, (x + 30, 92), pet)
        d.text((x + 60, 298), "skin%d · %s" % (i, name), font=font(15), fill=(90, 105, 140, 255))
    out = os.path.join(ROOT, "三套换装.png")
    im.save(out)
    print("skins preview ->", out)


if __name__ == "__main__":
    gen_stat_icons()
    gen_demo_lrc()
    gen_preview()
    gen_skins_preview()
