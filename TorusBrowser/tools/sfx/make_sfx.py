# SPDX-License-Identifier: GPL-3.0-only
# Torus Browser – Copyright (C) 2026 Jonathan Jackson – torusapps.com
# Forks must keep the torusapps.com credit. See NOTICE.
"""Original sound effects for Torus Browser, synthesised from scratch (no samples).
opening.wav: an airy rise for the light trails, then a soft glassy chime as the shield lands (t = 1.25 s).
burn.wav: a soft whoosh of flame that swells and dies away."""
import numpy as np
from scipy.signal import butter, sosfilt, sosfiltfilt
from scipy.io import wavfile

SR = 44100
rng = np.random.default_rng(11)


def env_adsr(n, a, d, s_level, r, sr=SR):
    t = np.arange(n) / sr
    e = np.zeros(n)
    a_n, d_n, r_n = int(a * sr), int(d * sr), int(r * sr)
    e[:a_n] = np.linspace(0, 1, a_n, endpoint=False) ** 2
    e[a_n:a_n + d_n] = np.linspace(1, s_level, d_n, endpoint=False)
    e[a_n + d_n:n - r_n] = s_level
    e[n - r_n:] = np.linspace(s_level, 0, r_n) ** 1.5
    return e


def bell(freq, dur, amp, decay):
    """A glassy bell: a few inharmonic partials with their own decays and a touch of shimmer."""
    n = int(dur * SR)
    t = np.arange(n) / SR
    out = np.zeros(n)
    partials = [(1.0, 1.0, 1.0), (2.0, 0.42, 1.6), (2.76, 0.22, 2.3), (4.07, 0.10, 3.4), (5.4, 0.05, 4.5)]
    for ratio, a, dk in partials:
        f = freq * ratio
        vib = 1 + 0.0018 * np.sin(2 * np.pi * 5.2 * t)
        out += a * np.sin(2 * np.pi * f * t * vib) * np.exp(-t * decay * dk)
    attack = np.minimum(1, t / 0.004)
    return amp * out * attack


def swept(noise, n_out, design, block=2048):
    """Time-varying filtered noise without clicks: each frame is filtered with a warm-up,
    Hann-windowed and overlap-added at 50 %, so the filter moves smoothly."""
    out = np.zeros(n_out + block)
    win = np.hanning(block + 1)[:block]
    hop = block // 2
    warm = 1024
    padded = np.concatenate([rng.standard_normal(warm), noise, np.zeros(block)])
    for k in range(0, n_out, hop):
        sos = design(k / n_out)
        seg = padded[k:k + warm + block]
        y = sosfilt(sos, seg)[warm:warm + block]
        out[k:k + block] += y * win
    return out[:n_out]


def place(buf, sig, at):
    i = int(at * SR)
    j = min(len(buf), i + len(sig))
    buf[i:j] += sig[: j - i]


def norm(x, peak_db):
    p = np.max(np.abs(x))
    return x / p * (10 ** (peak_db / 20)) if p > 0 else x


def fade_tail(x, sec):
    n = int(sec * SR)
    x[-n:] *= np.linspace(1, 0, n) ** 2
    return x


def opening():
    dur = 2.9
    n = int(dur * SR)
    t = np.arange(n) / SR
    buf = np.zeros(n)

    # Airy rise: band-passed noise whose band sweeps upward while the trails spiral in (0 - 1.3 s)
    noise = rng.standard_normal(n)
    rn = int(1.45 * SR)

    def band(frac):
        lo = 300 + 2400 * frac ** 1.6
        return butter(2, [lo / (SR / 2), min(lo * 2.2, 16000) / (SR / 2)], btype="band", output="sos")
    rise = np.zeros(n)
    rise[:rn] = swept(noise[:rn], rn, band)
    rise_env = np.clip(t / 1.1, 0, 1) ** 2 * np.exp(-np.clip(t - 1.30, 0, None) * 9)
    buf += 0.22 * rise * rise_env

    # A low warm pad underneath (sub sine) that blooms with the glow
    pad_env = np.clip(t / 0.9, 0, 1) ** 2 * np.exp(-np.clip(t - 1.3, 0, None) * 2.2)
    buf += 0.10 * (np.sin(2 * np.pi * 110 * t) + 0.5 * np.sin(2 * np.pi * 164.8 * t)) * pad_env

    # Sparkles riding the trails
    for i in range(9):
        at = 0.25 + i * 0.11 + rng.uniform(-0.02, 0.02)
        f = 1760 * 2 ** (rng.integers(0, 7) / 12) * (1 + i * 0.04)
        place(buf, bell(f, 0.5, 0.035 + 0.01 * i / 9, 9.0), at)

    # The chime as the shield lands: E major add9 shimmer, slightly spread
    chord = [(659.25, 0.34, 0.0), (987.77, 0.24, 0.018), (1318.51, 0.17, 0.036), (1479.98, 0.11, 0.055)]
    for f, a, d in chord:
        place(buf, bell(f, 1.6, a, 2.6), 1.30 + d)
    # soft low body under the chime
    place(buf, bell(329.63, 1.6, 0.16, 3.2), 1.30)

    # Gentle room: a few short reflections, low-passed
    rev = np.zeros(n)
    for dly, g in [(0.031, 0.35), (0.053, 0.28), (0.089, 0.22), (0.137, 0.16), (0.211, 0.11), (0.317, 0.07)]:
        i = int(dly * SR)
        rev[i:] += g * buf[: n - i]
    sos = butter(2, 5200 / (SR / 2), output="sos")
    buf = buf + 0.5 * sosfiltfilt(sos, rev)

    buf = fade_tail(buf, 0.6)
    return norm(buf, -6.0)


def burn():
    dur = 1.35
    n = int(dur * SR)
    t = np.arange(n) / SR
    noise = rng.standard_normal(n)

    def lp(frac):
        cut = 400 + 5200 * np.sin(np.pi * min(1, frac * 1.15)) ** 1.3
        return butter(2, cut / (SR / 2), output="sos")
    out = swept(noise, n, lp, block=1024)
    env = np.clip(t / 0.18, 0, 1) ** 1.5 * np.exp(-np.clip(t - 0.35, 0, None) * 3.6)
    out *= env * 0.5
    # crackle
    for _ in range(26):
        at = rng.uniform(0.08, 0.9)
        L = int(0.006 * SR)
        click = rng.standard_normal(L) * np.exp(-np.linspace(0, 6, L))
        place(out, 0.18 * click * np.exp(-at * 2), at)
    # low thump that starts it
    thump = np.sin(2 * np.pi * (70 - 25 * np.clip(t / 0.4, 0, 1)) * t) * np.exp(-t * 6) * 0.55
    out += thump
    sos = butter(2, 30 / (SR / 2), btype="high", output="sos")
    out = sosfilt(sos, out)
    out = fade_tail(out, 0.35)
    return norm(out, -7.0)


for name, sig in (("opening", opening()), ("burn", burn())):
    wavfile.write(f"{name}.wav", SR, (sig * 32767).astype(np.int16))
    print(name, len(sig) / SR)
