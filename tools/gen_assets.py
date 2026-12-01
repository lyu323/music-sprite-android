#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
生成 3 套换装立绘的 PNG 序列帧（透明底）。
换成自己的立绘时：保持同名覆盖即可，命名规范见 README。

输出：app/src/main/assets/skins/skin{0,1,2}/*.png
"""
import os
import math
from PIL import Image, ImageDraw, ImageColor

OUT = os.path.join(os.path.dirname(__file__), "..", "app", "src", "main", "assets", "skins")
W, H = 256, 320
S = 3  # 超采样倍数，抗锯齿

SKINS = [
    dict(name="星海蓝", hair="#7EC8FF", hair_dark="#3B7FD1", cloth="#FFFFFF",
         cloth2="#BFE3FF", accent="#FFE07A", eye="#264A7A", cheek="#FF9DB4", deco="star"),
    dict(name="樱粉",   hair="#FFB3D1", hair_dark="#E46A9C", cloth="#FFF3F7",
         cloth2="#FFC2D8", accent="#FF6F91", eye="#7A3B57", cheek="#FF7E9E", deco="bow"),
    dict(name="夜曜紫", hair="#B79BFF", hair_dark="#5B3FA8", cloth="#2B2540",
         cloth2="#6C5BA8", accent="#FFD166", eye="#E8DCFF", cheek="#C77DFF", deco="headset"),
]

STATES = {
    "idle":  4,   # 呼吸
    "blink": 2,   # 眨眼
    "sing":  4,   # 张嘴唱歌
    "happy": 4,   # 开心跳跃
}


def rr(d, box, r, fill, outline=None, width=1):
    d.rounded_rectangle(box, radius=r, fill=fill, outline=outline, width=width)


def star(d, cx, cy, r, fill):
    pts = []
    for i in range(10):
        a = -math.pi / 2 + i * math.pi / 5
        rad = r if i % 2 == 0 else r * 0.45
        pts.append((cx + math.cos(a) * rad, cy + math.sin(a) * rad))
    d.polygon(pts, fill=fill)


def draw_frame(sk, state, i):
    im = Image.new("RGBA", (W * S, H * S), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    X = lambda v: int(v * S)
    hair, dark, cloth, cloth2, accent = (sk[k] for k in
                                        ("hair", "hair_dark", "cloth", "cloth2", "accent"))
    eye, cheek, deco = sk["eye"], sk["cheek"], sk["deco"]

    # 动作参数
    bob = [0, -3, -6, -3][i % 4] if state == "idle" else 0
    jump = -16 if state == "happy" else 0
    mouth_open = (state == "sing")
    closed = (state == "blink")
    cy = 148 + bob + jump
    cx = 128

    # 影子
    d.ellipse([X(70), X(292), X(186), X(305)], fill=(40, 40, 70, 55))

    # 腿
    d.line([X(cx - 20), X(cy + 92), X(cx - 24), X(cy + 130)], fill=cloth2, width=X(11))
    d.line([X(cx + 20), X(cy + 92), X(cx + 24), X(cy + 130)], fill=cloth2, width=X(11))
    rr(d, [X(cx - 38), X(cy + 126), X(cx - 8), X(cy + 138)], X(6), dark)
    rr(d, [X(cx + 8), X(cy + 126), X(cx + 38), X(cy + 138)], X(6), dark)

    # 裙子 / 身体
    d.polygon([(X(cx - 34), X(cy + 40)), (X(cx + 34), X(cy + 40)),
               (X(cx + 58), X(cy + 104)), (X(cx - 58), X(cy + 104))], fill=cloth2)
    rr(d, [X(cx - 34), X(cy + 30), X(cx + 34), X(cy + 78)], X(18), cloth, dark, X(2))
    # 领口装饰
    d.polygon([(X(cx - 14), X(cy + 30)), (X(cx + 14), X(cy + 30)),
               (X(cx), X(cy + 50))], fill=accent)
    # 裙摆波浪
    for k in range(5):
        bx = cx - 50 + k * 25
        d.ellipse([X(bx), X(cy + 98), X(bx + 25), X(cy + 116)], fill=cloth2)

    # 手臂
    arm = -8 if state == "happy" else (4 if state == "sing" else 0)
    d.line([X(cx - 32), X(cy + 46), X(cx - 54), X(cy + 74 + arm)], fill=cloth, width=X(13))
    d.line([X(cx + 32), X(cy + 46), X(cx + 54), X(cy + 74 - arm)], fill=cloth, width=X(13))
    d.ellipse([X(cx - 62), X(cy + 68 + arm), X(cx - 46), X(cy + 84 + arm)], fill=accent)
    d.ellipse([X(cx + 46), X(cy + 68 - arm), X(cx + 62), X(cy + 84 - arm)], fill=accent)

    # 后发
    d.ellipse([X(cx - 62), X(cy - 92), X(cx + 62), X(cy + 72)], fill=dark)
    # 脸
    d.ellipse([X(cx - 52), X(cy - 66), X(cx + 52), X(cy + 40)], fill="#FFF3E6")
    # 前发（刘海）
    d.polygon([(X(cx - 56), X(cy - 52)), (X(cx + 56), X(cy - 52)),
               (X(cx + 52), X(cy - 76)), (X(cx + 20), X(cy - 88)),
               (X(cx - 8), X(cy - 72)), (X(cx - 34), X(cy - 86))], fill=hair)
    d.ellipse([X(cx - 60), X(cy - 74), X(cx - 26), X(cy + 22)], fill=hair)
    d.ellipse([X(cx + 26), X(cy - 74), X(cx + 60), X(cy + 22)], fill=hair)
    # 发丝高光
    d.arc([X(cx - 44), X(cy - 70), X(cx + 44), X(cy - 20)], 200, 340,
          fill="#FFFFFF", width=X(4))

    # 眼睛
    if closed:
        d.arc([X(cx - 32), X(cy - 14), X(cx - 8), X(cy + 2)], 0, 180, fill=eye, width=X(4))
        d.arc([X(cx + 8), X(cy - 14), X(cx + 32), X(cy + 2)], 0, 180, fill=eye, width=X(4))
    else:
        for ex in (cx - 22, cx + 22):
            d.ellipse([X(ex - 9), X(cy - 16), X(ex + 9), X(cy + 8)], fill=eye)
            d.ellipse([X(ex - 3), X(cy - 12), X(ex + 4), X(cy - 3)], fill="#FFFFFF")
            d.ellipse([X(ex + 5), X(cy + 2), X(ex + 8), X(cy + 5)], fill="#FFFFFF")
    # 腮红
    blush = (*ImageColor.getrgb(cheek), 130)
    d.ellipse([X(cx - 42), X(cy + 8), X(cx - 26), X(cy + 20)], fill=blush)
    d.ellipse([X(cx + 26), X(cy + 8), X(cx + 42), X(cy + 20)], fill=blush)
    # 嘴
    if mouth_open:
        mh = [5, 12, 18, 12][i % 4]
        d.ellipse([X(cx - 9), X(cy + 20), X(cx + 9), X(cy + 20 + mh)], fill="#D9587E")
    else:
        d.arc([X(cx - 9), X(cy + 16), X(cx + 9), X(cy + 30)], 0, 180,
              fill="#B5627C", width=X(3))

    # 换装标志物
    if deco == "star":
        star(d, X(cx + 44), X(cy - 74), X(15), accent)
        star(d, X(cx - 50), X(cy - 30), X(7), accent)
    elif deco == "bow":
        d.polygon([(X(cx + 34), X(cy - 82)), (X(cx + 62), X(cy - 96)),
                   (X(cx + 60), X(cy - 66))], fill=accent)
        d.polygon([(X(cx + 34), X(cy - 82)), (X(cx + 62), X(cy - 66)),
                   (X(cx + 62), X(cy - 96))], fill=accent)
        d.ellipse([X(cx + 30), X(cy - 88), X(cx + 44), X(cy - 74)], fill=accent)
    else:  # headset
        d.arc([X(cx - 58), X(cy - 86), X(cx + 58), X(cy + 30)], 190, 350,
              fill=accent, width=X(7))
        rr(d, [X(cx - 66), X(cy - 24), X(cx - 48), X(cy + 14)], X(7), accent)
        rr(d, [X(cx + 48), X(cy - 24), X(cx + 66), X(cy + 14)], X(7), accent)

    # 开心/唱歌时的漂浮音符与星星
    if state in ("happy", "sing"):
        for k, (dx, dy) in enumerate([(-72, -96 + i * 4), (70, -70 - i * 5), (-58, 30)]):
            c = accent if k != 1 else "#FFFFFF"
            d.ellipse([X(cx + dx - 6), X(cy + dy - 4), X(cx + dx + 6), X(cy + dy + 6)], fill=c)
            d.line([X(cx + dx + 5), X(cy + dy + 3), X(cx + dx + 5), X(cy + dy - 16)],
                   fill=c, width=X(3))
            d.line([X(cx + dx + 5), X(cy + dy - 16), X(cx + dx + 14), X(cy + dy - 20)],
                   fill=c, width=X(3))

    return im.resize((W, H), Image.LANCZOS)


def main():
    for si, sk in enumerate(SKINS):
        folder = os.path.join(OUT, "skin%d" % si)
        os.makedirs(folder, exist_ok=True)
        n = 0
        for state, count in STATES.items():
            for i in range(count):
                draw_frame(sk, state, i).save(os.path.join(folder, "%s_%d.png" % (state, i)))
                n += 1
        print("skin%d %s: %d frames -> %s" % (si, sk["name"], n, folder))
    print("done.")


if __name__ == "__main__":
    main()
