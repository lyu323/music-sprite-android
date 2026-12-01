#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
桌面音乐精灵 · 最小可跑原型
--------------------------------------------------
一只无边框、透明、置顶的小精灵，会跟着音乐的
低/中/高频做出呼吸、眨眼、张嘴和频谱跳动。

运行：
    pip install PyQt5 pygame numpy
    python 桌面音乐精灵.py 你的歌.mp3
    python 桌面音乐精灵.py          # 不传文件则播放内置合成节拍

交互：
    左键拖动   / 双击暂停·继续 / 右键退出
"""

import os
import sys
import time
import wave
import numpy as np
import pygame
from PyQt5.QtCore import Qt, QTimer, QRectF, QLineF
from PyQt5.QtGui import (QPainter, QColor, QBrush, QPen, QRadialGradient,
                         QFont)
from PyQt5.QtWidgets import QApplication, QWidget, QMenu, QAction

FPS = 30                 # 画面刷新率
SR = 44100               # 音频采样率
WIN = 260                # 精灵窗口边长
BANDS = 16               # 底部频谱条数量


# ---------- 1. 音频分析：把整首歌预计算成「每帧的能量表」 ----------
def build_frames(path):
    """返回 [(低频, 中频, 高频, [16段频谱]), ...]，每帧对应 1/FPS 秒。"""
    pygame.mixer.init(frequency=SR, size=-16, channels=2, buffer=1024)
    sound = pygame.mixer.Sound(path)
    arr = pygame.sndarray.array(sound)          # (n,) 或 (n, channels)
    x = np.asarray(arr, dtype=np.float32)
    if x.ndim == 2:
        x = x.mean(axis=1)
    x /= 32768.0
    sr = pygame.mixer.get_init()[0]
    hop = max(256, sr // FPS)
    n = len(x) // hop

    rms, lows, mids, highs, bands_all = [], [], [], [], []
    win = np.hanning(hop).astype(np.float32)
    freqs = np.fft.rfftfreq(hop, 1.0 / sr)
    edges = np.geomspace(60, min(12000, sr / 2), BANDS + 1)

    for i in range(n):
        seg = x[i * hop:(i + 1) * hop] * win
        rms.append(float(np.sqrt(np.mean(seg ** 2))))
        spec = np.abs(np.fft.rfft(seg))
        def energy(lo, hi):
            m = (freqs >= lo) & (freqs < hi)
            return float(spec[m].mean()) if m.any() else 0.0
        lows.append(energy(20, 250))
        mids.append(energy(250, 2000))
        highs.append(energy(2000, 12000))
        bands_all.append([energy(edges[k], edges[k + 1]) for k in range(BANDS)])

    def norm(v, q=92):
        v = np.asarray(v, dtype=np.float32)
        top = max(np.percentile(v, q), 1e-6)
        return np.clip(v / top, 0, 1)

    lo, mi, hi = norm(lows), norm(mids), norm(highs)
    bd = np.clip(np.asarray(bands_all) / max(np.percentile(bands_all, 92), 1e-6), 0, 1)
    return [(float(lo[i]), float(mi[i]), float(hi[i]), bd[i].tolist()) for i in range(n)]


def make_demo_wav(path="demo_beat.wav"):
    """没给音频时，合成一段 6 秒鼓点 + 和弦，方便直接看效果。"""
    t = np.arange(0, 6, 1 / SR)
    beat = (np.sin(2 * np.pi * 2 * t) > 0.6).astype(np.float32) * \
           np.exp(-np.mod(t, 0.5) * 18) * 0.5 * np.sin(2 * np.pi * 55 * t)
    pad = sum(0.06 * np.sin(2 * np.pi * f * t) for f in (220, 277, 330))
    hat = np.random.default_rng(0).normal(0, 0.05, len(t)) * \
          (np.mod(t, 0.25) < 0.02)
    y = np.clip(beat + pad + hat, -1, 1)
    with wave.open(path, "wb") as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR)
        w.writeframes((y * 32767).astype(np.int16).tobytes())
    return path


# ---------- 2. 精灵本体：透明窗口 + QPainter 手绘 ----------
class Sprite(QWidget):
    def __init__(self, frames, title):
        super().__init__()
        self.frames = frames or [(0, 0, 0, [0] * BANDS)]
        self.title = title
        self.setWindowFlags(Qt.FramelessWindowHint |
                            Qt.WindowStaysOnTopHint |
                            Qt.Tool)                 # 无边框 / 置顶 / 不占任务栏
        self.setAttribute(Qt.WA_TranslucentBackground, True)
        self.resize(WIN, WIN)
        self.move(120, 160)

        self.level = [0.0, 0.0, 0.0]
        self.bands = [0.0] * BANDS
        self.t0 = time.perf_counter()
        self.paused_at = None
        self.blink = 0
        self.drag = None

        self.timer = QTimer(self)
        self.timer.timeout.connect(self.tick)
        self.timer.start(1000 // FPS)

    def bind_sound(self, path):
        self._path = path
        pygame.mixer.Sound(path).play(loops=-1)

    # --- 每帧：按播放进度取对应能量，做平滑 ---
    def tick(self):
        if self.paused_at is not None:
            return
        idx = int((time.perf_counter() - self.t0) * FPS) % len(self.frames)
        lo, mi, hi, bd = self.frames[idx]
        for i, v in enumerate((lo, mi, hi)):
            self.level[i] = self.level[i] * 0.72 + v * 0.28
        self.bands = [self.bands[k] * 0.6 + bd[k] * 0.4 for k in range(BANDS)]
        self.blink = (self.blink + 1) % 150       # 每 5 秒眨一次眼
        self.update()

    # --- 绘制 ---
    def paintEvent(self, _):
        p = QPainter(self)
        p.setRenderHint(QPainter.Antialiasing)
        cx, cy = WIN / 2, WIN / 2 - 14
        lo, mi, hi = self.level
        r = 46 + lo * 14                          # 低频 → 身体呼吸

        # 光晕
        g = QRadialGradient(cx, cy, 96 + hi * 24, cx, cy)
        g.setColorAt(0, QColor(150, 220, 255, 150))
        g.setColorAt(1, QColor(120, 160, 255, 0))
        p.setPen(Qt.NoPen); p.setBrush(QBrush(g))
        p.drawEllipse(QRectF(cx - 120, cy - 120, 240, 240))

        # 身体
        body = QRadialGradient(cx, cy, r, cx - 16, cy - 20)
        body.setColorAt(0, QColor(255, 255, 255))
        body.setColorAt(0.55, QColor(150, 215, 255))
        body.setColorAt(1, QColor(90, 140, 235))
        p.setBrush(QBrush(body)); p.setPen(QPen(QColor(255, 255, 255, 180), 1.5))
        p.drawEllipse(QRectF(cx - r, cy - r, r * 2, r * 2))

        # 眼睛（眨眼）
        eye_h = 2 if 145 < self.blink < 152 else 11
        p.setBrush(QColor(40, 60, 95)); p.setPen(Qt.NoPen)
        for dx in (-16, 16):
            p.drawEllipse(QRectF(cx + dx - 5, cy - 8, 10, eye_h))

        # 嘴巴（中频 → 张合）
        p.setBrush(QColor(255, 140, 170))
        mh = 3 + mi * 13
        p.drawEllipse(QRectF(cx - 9, cy + 10, 18, mh))

        # 头顶音符（高频 → 闪烁）
        p.setPen(QPen(QColor(255, 255, 255, int(90 + hi * 165)), 2))
        p.setBrush(Qt.NoBrush)
        p.drawEllipse(QRectF(cx + 30 - hi * 3, cy - r - 26, 10, 7))
        p.drawLine(QLineF(cx + 39 - hi * 3, cy - r - 23,
                          cx + 39 - hi * 3, cy - r - 40))

        # 底部频谱条
        p.setPen(Qt.NoPen)
        bw = 9
        x0 = cx - (BANDS * (bw + 3) - 3) / 2
        for k, v in enumerate(self.bands):
            h = 3 + v * 34
            p.setBrush(QColor(120 + int(v * 130), 200, 255, 220))
            p.drawRoundedRect(QRectF(x0 + k * (bw + 3), WIN - 34 - h, bw, h), 3, 3)

        # 歌名气泡
        p.setPen(QColor(60, 90, 145, 230))
        f = QFont(); f.setPointSize(9); p.setFont(f)
        p.drawText(12, 20, self.title)
        p.end()

    # --- 交互 ---
    def mousePressEvent(self, e):
        if e.button() == Qt.LeftButton:
            self.drag = e.globalPos() - self.frameGeometry().topLeft()

    def mouseMoveEvent(self, e):
        if self.drag and e.buttons() & Qt.LeftButton:
            self.move(e.globalPos() - self.drag)

    def mouseReleaseEvent(self, _):
        self.drag = None

    def mouseDoubleClickEvent(self, _):
        now = time.perf_counter()
        if self.paused_at is None:
            self.paused_at = now - self.t0
            pygame.mixer.pause()
        else:
            self.t0 = now - self.paused_at
            self.paused_at = None
            pygame.mixer.unpause()

    def contextMenuEvent(self, e):
        m = QMenu(self)
        a = QAction("退出精灵", self)
        a.triggered.connect(QApplication.instance().quit)
        m.addAction(a)
        m.exec_(e.globalPos())


# ---------- 3. 启动 ----------
if __name__ == "__main__":
    path = sys.argv[1] if len(sys.argv) > 1 else make_demo_wav()
    if not os.path.exists(path):
        sys.exit(f"找不到音频文件：{path}")

    frames = build_frames(path)
    title = "♪ " + os.path.splitext(os.path.basename(path))[0]

    app = QApplication(sys.argv)
    s = Sprite(frames, title)
    s.bind_sound(path)
    s.show()
    sys.exit(app.exec_())
