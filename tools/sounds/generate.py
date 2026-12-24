#!/usr/bin/env python3
"""Synthesise every sound in Focus Tasks (numpy only, deterministic). Output is CC0.

Usage: python3 tools/sounds/generate.py [name ...]   (e.g. noise_rain alarm_chimes)

Loops are rendered circularly: filters and reverb work in the FFT domain over the whole
loop, and events wrap modulo the loop length, so the last sample flows into the first.
"""
import subprocess
import sys
import zlib
from pathlib import Path

import numpy as np

SR = 44100
ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / "app/src/main/res/raw"
TAU = 2 * np.pi

# Loudness targets (LUFS) and peak ceiling (linear, before lossy encoding).
TARGET = {"noise": -23.0, "alarm": -16.0, "cue": -18.0}
CEILING = 10 ** (-2.0 / 20)


# ---------------------------------------------------------------- helpers

def secs(t):
    return int(round(t * SR))


def times(n):
    return np.arange(n) / SR


def shape(x, fn):
    """Zero-phase circular filter: multiply the spectrum by fn(frequency)."""
    f = np.fft.rfftfreq(len(x), 1 / SR)
    return np.fft.irfft(np.fft.rfft(x) * fn(f), len(x))


def lp(fc, order=2):
    return lambda f: 1 / np.sqrt(1 + (f / fc) ** (2 * order))


def hp(fc, order=2):
    return lambda f: 1 - 0 * f if fc <= 0 else (f / fc) ** order / np.sqrt(1 + (f / fc) ** (2 * order))


def band(x, lo, hi, order=2):
    return shape(x, lambda f: hp(lo, order)(f) * lp(hi, order)(f))


def colour(rng, n, exponent):
    """Noise with power ~ 1/f**exponent (0 white, 1 pink, 2 brown), unit RMS."""
    y = shape(rng.standard_normal(n),
              lambda f: np.maximum(f, 20.0) ** (-exponent / 2) * hp(20, 4)(f))
    return y / np.std(y)


def slow(rng, n, rate):
    """Periodic random modulator in 0..1 that varies about `rate` times a second."""
    y = shape(rng.standard_normal(n), lambda f: np.exp(-(f / rate) ** 2) * (f > 0))
    y -= y.min()
    return y / y.max()


def add(buf, start, sig, gain=1.0):
    """Mix sig into buf at sample `start`, wrapping around the end."""
    idx = (np.arange(len(sig)) + int(start)) % len(buf)
    np.add.at(buf, idx, sig * gain)


def fade(sig, a=0.003, r=0.01):
    sig = sig.copy()
    na, nr = min(secs(a), len(sig)), min(secs(r), len(sig))
    sig[:na] *= np.sin(np.linspace(0, np.pi / 2, na)) ** 2
    sig[len(sig) - nr:] *= np.cos(np.linspace(0, np.pi / 2, nr)) ** 2
    return sig


def reverb(x, rng, decay, wet, tone=4000, circular=True):
    n_ir = min(secs(decay * 1.2), len(x))
    ir = rng.standard_normal(n_ir) * 10 ** (-3 * times(n_ir) / decay)
    ir[:secs(0.008)] = 0
    ir = band(np.pad(ir, (0, secs(0.05))), 150, tone)[:n_ir]
    ir /= np.sqrt(np.sum(ir ** 2))
    n = len(x) if circular else len(x) + n_ir
    w = np.fft.irfft(np.fft.rfft(x, n) * np.fft.rfft(ir, n), n)[:len(x)]
    return x + wet * w


def modal(rng, dur, f0, partials, attack=0.002, beat=0.0):
    """Struck resonator: partials are (ratio, amplitude, decay seconds to -60 dB).

    `beat` splits each mode into a detuned pair, as imperfectly round bells do.
    """
    t = times(secs(dur))
    y = np.zeros_like(t)
    for ratio, amp, t60 in partials:
        f = f0 * ratio
        if f > SR * 0.45:
            continue
        env = np.exp(-6.91 * t / t60)
        ph = rng.uniform(0, TAU)
        if beat:
            d = beat * rng.uniform(0.6, 1.4)
            y += amp * env * 0.5 * (np.sin(TAU * f * t + ph) + np.sin(TAU * (f + d) * t + ph))
        else:
            y += amp * env * np.sin(TAU * f * t + ph)
    return fade(y, attack, 0.05)


def burst(rng, dur, lo, hi, t60):
    n = secs(dur)
    pad = secs(0.02)
    y = band(rng.standard_normal(n + 2 * pad), lo, hi)[pad:pad + n]
    return fade(y * np.exp(-6.91 * times(n) / t60), 0.0005, 0.003)


def poisson(rng, total, rate):
    return rng.uniform(0, total, rng.poisson(rate * total / SR))


def midi(note):
    return 440 * 2 ** ((note - 69) / 12)


# ---------------------------------------------------------------- voices (babble)

VOWELS = [(730, 1090, 2440), (530, 1840, 2480), (270, 2290, 3010), (570, 840, 2410),
          (300, 870, 2240), (660, 1720, 2410), (490, 1350, 1690), (440, 1020, 2240)]


def syllable(rng, dur, f0, vowel, scale, whisper=False):
    n = secs(dur)
    t = times(n)
    formants = [v * scale for v in vowel]
    gains = (1.0, 0.55, 0.25)

    def resonance(f):
        return sum(g / (1 + ((f - fc) / (45 + fc * 0.05)) ** 2) for fc, g in zip(formants, gains))

    if whisper:
        y = shape(rng.standard_normal(n), lambda f: resonance(f) * hp(400)(f))
    else:
        contour = f0 * (1 + rng.uniform(-0.12, 0.12) * t / dur)
        phase = TAU * np.cumsum(contour) / SR
        y = np.zeros(n)
        for k in range(1, int(3800 / f0) + 1):
            y += resonance(k * f0) / k ** 0.6 * np.sin(k * phase)
        y += 0.03 * band(rng.standard_normal(n), 1500, 4500)
    env = np.sin(np.pi * np.clip(t / dur, 0, 1)) ** rng.uniform(0.7, 1.6)
    y *= env
    return y / (np.sqrt(np.mean(y ** 2)) + 1e-9)


def babble(rng, n, voices, whisper=False, talk=0.65):
    """Many independent talkers producing nonsense syllables in phrases."""
    out = np.zeros(n)
    for _ in range(voices):
        male = rng.random() < 0.5
        f0 = rng.uniform(95, 140) if male else rng.uniform(170, 250)
        scale = rng.uniform(0.92, 1.02) if male else rng.uniform(1.08, 1.2)
        level = 10 ** (rng.uniform(-12, 0) / 20)
        track = np.zeros(n)
        pos, end = rng.uniform(0, n), 0
        while end < n:
            phrase = rng.uniform(0.8, 3.5)
            pitch = f0 * rng.uniform(0.9, 1.15)
            done = 0.0
            while done < phrase and end < n:
                d = rng.uniform(0.09, 0.26)
                s = syllable(rng, d, pitch * rng.uniform(0.9, 1.12),
                             VOWELS[rng.integers(len(VOWELS))], scale, whisper)
                add(track, pos, s, rng.uniform(0.4, 1.0))
                if rng.random() < 0.35:  # consonant
                    add(track, pos - secs(0.02), burst(rng, 0.04, 1800, 6000, 0.03), 0.25)
                step = secs(d * rng.uniform(0.75, 1.05))
                pos += step
                end += step
                done += step / SR
            gap = secs(phrase * (1 - talk) / talk * rng.uniform(0.4, 1.8))
            pos += gap
            end += gap
        out += level * track
    return out / np.std(out)


# ---------------------------------------------------------------- loops

def white(rng, n):
    return shape(colour(rng, n, 0), lp(16000, 4))


def pink(rng, n):
    return colour(rng, n, 1)


def brown(rng, n):
    return colour(rng, n, 2)


def tick_tock(rng, n):
    out = np.zeros(n)
    for i in range(n // SR):
        tock = i % 2
        f0 = 1500 if tock else 2100
        body = modal(rng, 0.16, f0, [(1, 1, 0.05), (1.73, 0.5, 0.03), (2.9, 0.3, 0.02),
                                     (0.31, 0.45, 0.09)], attack=0.0008)
        add(out, secs(i + 0.25), body)
        add(out, secs(i + 0.25), burst(rng, 0.02, 2500, 9000, 0.008), 0.6)
        add(out, secs(i + 0.285), burst(rng, 0.015, 3000, 8000, 0.006), 0.2)  # escapement
    return reverb(out, rng, 0.35, 0.25) + 0.001 * colour(rng, n, 1)


def countdown(rng, n):
    """Wind-up kitchen timer: five brisk ratchet ticks a second over a spring whirr."""
    out = np.zeros(n)
    for i in range(n * 5 // SR):
        accent = 1.0 if i % 5 == 0 else 0.55
        f0 = 3200 * (1.06 if i % 2 else 1.0)
        click = modal(rng, 0.06, f0, [(1, 1, 0.022), (0.43, 0.6, 0.035), (1.57, 0.35, 0.012)],
                      attack=0.0005)
        add(out, secs(i * 0.2 + 0.05), click, accent * rng.uniform(0.9, 1.05))
        add(out, secs(i * 0.2 + 0.05), burst(rng, 0.012, 3000, 10000, 0.005), 0.4 * accent)
    whirr = band(colour(rng, n, 1), 900, 3000) * (1 + 0.5 * np.sin(TAU * 20 * times(n)))
    return reverb(out, rng, 0.25, 0.15) + 0.012 * whirr


def rain(rng, n):
    bed = band(colour(rng, n, 0.8), 350, 9000, 1) * (0.85 + 0.3 * slow(rng, n, 0.2))
    out = 0.55 * bed + 0.25 * band(colour(rng, n, 2), 60, 500)
    drops = np.zeros(n)
    for pos in poisson(rng, n, 420):  # fine spatter
        lo = rng.uniform(1500, 6000)
        add(drops, pos, burst(rng, 0.008, lo, lo * 1.8, 0.005), rng.lognormal(-2.2, 0.7))
    for pos in poisson(rng, n, 18):  # fat drops on leaves and sills
        f0 = rng.uniform(600, 2600)
        ping = modal(rng, 0.06, f0, [(1, 1, rng.uniform(0.015, 0.05))], attack=0.0005)
        add(drops, pos, ping, rng.lognormal(-1.6, 0.5))
    return out + reverb(drops, rng, 0.4, 0.3)


def bubble(rng, f0, t60, rise):
    t = times(secs(t60 * 1.2))
    f = f0 * (1 + rise * t / t60)
    return fade(np.sin(TAU * np.cumsum(f) / SR) * np.exp(-6.91 * t / t60), 0.002, 0.004)


def stream(rng, n):
    flow = slow(rng, n, 0.7)
    out = 0.16 * band(colour(rng, n, 1), 300, 5000, 1) * (0.7 + 0.6 * flow)
    out += 0.08 * band(colour(rng, n, 1.5), 150, 900) * (0.6 + 0.8 * slow(rng, n, 3))
    bubbles = np.zeros(n)
    for pos in poisson(rng, n, 230):
        f0 = 350 * 2 ** rng.gamma(2.0, 0.7)
        s = bubble(rng, min(f0, 4000), rng.uniform(0.02, 0.09), rng.uniform(0.1, 0.9))
        add(bubbles, pos, s, rng.lognormal(-2.0, 0.6) * (0.5 + flow[int(pos)]))
    return out + reverb(bubbles, rng, 0.3, 0.2, 6000)


def ocean(rng, n):
    t = times(n)
    total = n / SR
    env = np.zeros(n)
    foam = np.zeros(n)
    waves = 5
    for i in range(waves):
        crest = (i + rng.uniform(0.3, 0.7)) * total / waves
        rise, fall = rng.uniform(2.2, 3.4), rng.uniform(2.0, 3.2)
        amp = rng.uniform(0.6, 1.0)

        def pulse(centre, up, down):
            d = (t - centre + total / 2) % total - total / 2
            return np.where(d < 0, np.exp(-(d / (up / 2)) ** 2), np.exp(-np.abs(d / down) ** 1.3))

        env += amp * pulse(crest, rise, fall)
        foam += amp * pulse(crest + 0.9, 1.1, fall * 0.9)
    deep = band(colour(rng, n, 2), 40, 450)
    mid = band(colour(rng, n, 1), 250, 2200, 1)
    hiss = band(colour(rng, n, 0.3), 1800, 9000, 1) * (0.7 + 0.6 * slow(rng, n, 9))
    return deep * (0.18 + 0.5 * env) + mid * (0.04 + 0.55 * env ** 1.6) + hiss * (0.01 + 0.22 * foam ** 2)


def moving_band(rng, n, centres, position, width):
    """Time-varying band-pass: crossfade a bank of bands according to `position` (0..1)."""
    src = colour(rng, n, 1)
    pos = position * (len(centres) - 1)
    out = np.zeros(n)
    for i, fc in enumerate(centres):
        weight = np.clip(1 - np.abs(pos - i), 0, 1)
        y = shape(src, lambda f: 1 / (1 + ((f - fc) / (fc * width)) ** 2))
        out += weight * y / np.std(y)
    return out


def wind(rng, n):
    gust = 0.65 * slow(rng, n, 0.12) + 0.35 * slow(rng, n, 0.45)
    centres = np.geomspace(180, 950, 9)
    out = moving_band(rng, n, centres, gust, 0.45) * (0.25 + gust ** 1.7)
    whistle = moving_band(rng, n, np.geomspace(620, 1150, 14), slow(rng, n, 0.2), 0.03)
    out += 0.12 * whistle * np.clip(gust - 0.45, 0, 1) * 2
    out += 0.5 * band(colour(rng, n, 2), 30, 220) * (0.4 + gust)
    return out


def crickets(rng, n):
    total = n / SR
    out = np.zeros(n)
    for c in range(7):
        freq = rng.uniform(3900, 5200)
        level = 10 ** (rng.uniform(-20, 0) / 20)
        chirps = int(total / rng.uniform(0.55, 1.3))  # whole chirps per loop
        period, offset = total / chirps, rng.uniform(0, total)
        pulses = int(rng.integers(3, 6))
        rest = slow(rng, n, 0.1)
        for i in range(chirps):
            start = secs(offset + i * period + rng.uniform(-0.03, 0.03))
            if rest[start % n] < 0.22 and c > 1:
                continue
            for p in range(pulses):
                t = times(secs(0.016))
                s = np.sin(TAU * freq * t) + 0.12 * np.sin(TAU * 2 * freq * t)
                s *= np.sin(np.pi * t / t[-1]) ** 2
                add(out, start + secs(p * 0.031), s, level * (0.7 if p == 0 else 1))
    night = 0.012 * band(colour(rng, n, 1.2), 80, 2500)
    trill = 0.012 * np.sin(TAU * 3100 * times(n)) * (0.5 + 0.5 * np.sin(TAU * 38 * times(n)))
    return reverb(out, rng, 0.9, 0.35, 7000) + night + trill * slow(rng, n, 0.15)


def bonfire(rng, n):
    flicker = slow(rng, n, 4)
    out = 0.20 * band(colour(rng, n, 2), 50, 600) * (0.6 + 0.8 * flicker)
    out += 0.025 * band(colour(rng, n, 0.8), 1500, 7000, 1) * (0.3 + slow(rng, n, 0.6))
    crack = np.zeros(n)
    for pos in poisson(rng, n, 4.5):  # clusters of crackles
        for _ in range(int(rng.geometric(0.3))):
            lo = rng.uniform(700, 3500)
            add(crack, pos + rng.uniform(0, secs(0.12)),
                burst(rng, 0.012, lo, lo * 3, rng.uniform(0.002, 0.009)),
                min(rng.lognormal(-1.6, 0.8), 0.9))
    for pos in poisson(rng, n, 0.35):  # logs popping
        add(crack, pos, modal(rng, 0.12, rng.uniform(250, 600), [(1, 1, 0.06), (2.3, 0.5, 0.03)]), 0.5)
        add(crack, pos, burst(rng, 0.05, 500, 5000, 0.03), 0.8)
    return out + reverb(crack, rng, 0.3, 0.15, 6000)


def clink(rng, out, pos, level):
    f0 = rng.uniform(1700, 3600)
    s = modal(rng, 0.5, f0, [(1, 1, 0.22), (1.51, 0.6, 0.15), (2.37, 0.4, 0.08)], attack=0.0005)
    add(out, pos, s, level)
    add(out, pos, burst(rng, 0.01, 3000, 9000, 0.006), level * 0.6)


def cafe(rng, n):
    talk = band(babble(rng, n, 22), 120, 3800)
    room = reverb(talk, rng, 0.9, 0.9, 3000)
    out = room / np.std(room) * (0.85 + 0.3 * slow(rng, n, 0.3))
    fx = np.zeros(n)
    for pos in poisson(rng, n, 0.6):
        level = rng.uniform(0.25, 0.9)
        clink(rng, fx, pos, level)
        if rng.random() < 0.4:
            clink(rng, fx, pos + secs(rng.uniform(0.08, 0.25)), level * 0.6)
    for start in (n * 0.18, n * 0.69):  # steam wand
        d = 2.6
        s = band(rng.standard_normal(secs(d)), 2500, 9000) * (0.8 + 0.2 * np.sin(TAU * 27 * times(secs(d))))
        add(fx, start, fade(s, 0.5, 0.8), 0.12)
    out += reverb(fx, rng, 0.7, 0.5, 6000)
    return out + 0.25 * band(colour(rng, n, 2), 40, 300)


def page_turn(rng):
    dur = rng.uniform(0.45, 0.8)
    n = secs(dur)
    env = np.sin(np.pi * np.linspace(0, 1, n)) ** 2
    y = band(rng.standard_normal(n), 1200, 8000, 1) * env * (0.25 + slow(rng, n, 25) ** 2)
    for pos in poisson(rng, n, 30):
        add(y, pos, burst(rng, 0.006, 2500, 9000, 0.004), 1.5 * env[int(pos)])
    return fade(y, 0.02, 0.05)


def scribble(rng, lo=2000, hi=7000):
    dur = rng.uniform(1.0, 3.0)
    n = secs(dur)
    y = np.zeros(n)
    pos = 0
    while pos < n - secs(0.2):
        d = rng.uniform(0.05, 0.16)
        s = band(rng.standard_normal(secs(d)), lo, hi) * np.sin(np.pi * np.linspace(0, 1, secs(d)))
        add(y, pos, s, rng.uniform(0.3, 1))
        pos += secs(d * rng.uniform(1.0, 1.9))
    return y


def creak(rng):
    n = secs(rng.uniform(0.25, 0.6))
    f = rng.uniform(70, 130) * (1 + 0.6 * slow(rng, n, 5))
    pulses = np.diff(np.floor(np.cumsum(f) / SR), prepend=0)
    y = band(pulses + 0.02 * rng.standard_normal(n), 350, 1800)
    return fade(y / np.max(np.abs(y)), 0.05, 0.1)


def library(rng, n):
    out = 0.012 * band(colour(rng, n, 2), 40, 500) + 0.0025 * band(colour(rng, n, 1), 200, 5000)
    fx = np.zeros(n)
    total = n / SR
    for i in range(6):
        add(fx, secs((i + rng.uniform(0.1, 0.7)) * total / 6), page_turn(rng), rng.uniform(0.04, 0.09))
    for i in range(5):
        add(fx, secs((i + rng.uniform(0.2, 0.9)) * total / 5), scribble(rng), rng.uniform(0.012, 0.025))
    for pos in (0.22 * n, 0.74 * n):
        add(fx, pos, creak(rng), 0.06)
    for pos in poisson(rng, n, 0.25):  # soft taps: books set down
        add(fx, pos, modal(rng, 0.15, rng.uniform(140, 280), [(1, 1, 0.09), (2.4, 0.4, 0.04)]), 0.08)
    whispers = babble(rng, n, 3, whisper=True, talk=0.25)
    out += reverb(fx, rng, 1.1, 0.5, 5000)
    return out + 0.004 * reverb(whispers, rng, 1.3, 1.0, 3500)


def classroom(rng, n):
    talk = band(babble(rng, n, 11, talk=0.5), 180, 4200)
    room = reverb(talk, rng, 1.2, 0.9, 3500)
    out = 0.09 * room / np.std(room) * (0.6 + 0.8 * slow(rng, n, 0.15))
    fx = np.zeros(n)
    total = n / SR
    for i in range(5):  # chalk: taps then strokes
        start = secs((i + rng.uniform(0.1, 0.6)) * total / 5)
        add(fx, start, scribble(rng, 1500, 5500), 0.05)
        for k in range(int(rng.integers(3, 7))):
            add(fx, start + secs(k * rng.uniform(0.18, 0.35)),
                modal(rng, 0.05, rng.uniform(900, 1600), [(1, 1, 0.025), (2.7, 0.5, 0.012)]),
                rng.uniform(0.1, 0.3))
    for pos in poisson(rng, n, 0.22):
        add(fx, pos, page_turn(rng), 0.08)
    for pos in poisson(rng, n, 0.15):
        add(fx, pos, creak(rng), 0.12)
    out += reverb(fx, rng, 1.0, 0.5, 6000)
    return out + 0.02 * band(colour(rng, n, 2), 40, 400)


def chirp(dur, f_start, f_end, trill=0.0, depth=0.0):
    t = times(secs(dur))
    f = f_start + (f_end - f_start) * (t / dur) + depth * np.sin(TAU * trill * t)
    ph = TAU * np.cumsum(f) / SR
    y = np.sin(ph) + 0.08 * np.sin(2 * ph)
    return y * np.clip(np.sin(np.pi * t / t[-1]), 0, None) ** 1.5


def forest(rng, n):
    breeze = slow(rng, n, 0.15)
    out = 0.05 * band(colour(rng, n, 1), 150, 1200) * (0.5 + breeze)
    out += 0.022 * band(colour(rng, n, 0.5), 2500, 8000, 1) * breeze ** 2 * (0.5 + slow(rng, n, 7))
    near, far = np.zeros(n), np.zeros(n)
    for pos in poisson(rng, n, 0.28):  # warbler: quick rising or falling notes
        f, t = rng.uniform(3000, 5000), pos
        for _ in range(int(rng.integers(3, 8))):
            d = rng.uniform(0.05, 0.12)
            add(near, t, chirp(d, f, f * rng.uniform(0.75, 1.35)), rng.uniform(0.04, 0.1))
            t += secs(d + rng.uniform(0.02, 0.07))
            f *= rng.uniform(0.9, 1.1)
    for pos in poisson(rng, n, 0.12):  # whistler: two slow notes
        f = rng.uniform(1900, 2600)
        add(far, pos, chirp(0.35, f, f * 1.02), 0.09)
        add(far, pos + secs(0.45), chirp(0.45, f * 0.8, f * 0.78), 0.09)
    for pos in poisson(rng, n, 0.1):  # trill
        f = rng.uniform(4200, 5800)
        add(far, pos, chirp(rng.uniform(0.5, 1.1), f, f * 0.95, 22, 500), 0.05)
    for start in (n * 0.31, n * 0.83):  # distant dove
        for k, (d, gap) in enumerate([(0.28, 0), (0.5, 0.4), (0.3, 1.05)]):
            add(far, start + secs(gap), chirp(d, 520, 480), 0.12)
    return out + reverb(near, rng, 0.8, 0.35, 8000) + reverb(far, rng, 1.6, 1.1, 6000)


# ---------------------------------------------------------------- alarms

BELL = [(0.5, 0.35, 1.0), (1.0, 1.0, 0.85), (1.19, 0.6, 0.65), (1.5, 0.35, 0.5),
        (2.0, 0.55, 0.45), (2.51, 0.25, 0.32), (3.01, 0.2, 0.25), (4.17, 0.12, 0.16)]
TUBE = [(1.0, 1.0, 1.0), (2.76, 0.45, 0.45), (5.4, 0.2, 0.2), (8.9, 0.07, 0.1)]
BOWL = [(1.0, 1.0, 1.0), (2.71, 0.55, 0.7), (5.0, 0.25, 0.4), (7.9, 0.1, 0.22)]
BAR = [(1.0, 1.0, 1.0), (3.93, 0.3, 0.18), (9.2, 0.08, 0.07)]  # marimba
TINE = [(1.0, 1.0, 1.0), (5.95, 0.18, 0.1), (2.0, 0.08, 0.4)]  # kalimba / music box


def scaled(partials, t60):
    return [(r, a, d * t60) for r, a, d in partials]


def hit(rng, out, at, note, partials, t60, gain=1.0, beat=0.0, mallet=0.0):
    pos = secs(at)
    dur = min(t60, (len(out) - pos) / SR)
    s = modal(rng, dur, midi(note), scaled(partials, t60), beat=beat)
    out[pos:pos + len(s)] += gain * s
    if mallet:
        m = burst(rng, 0.02, 300, 2500, 0.012)
        out[pos:pos + len(m)] += gain * mallet * m


def finish(rng, out, decay=1.2, wet=0.25, tail=0.6):
    out = reverb(out, rng, decay, wet, 7000, circular=False)
    return fade(out, 0.001, tail)


def alarm_temple_bell(rng, n):
    out = np.zeros(n)
    for at, g in ((0.05, 1.0), (2.3, 0.85), (4.6, 0.75)):
        hit(rng, out, at, 62, BELL, 4.0, g, beat=1.2, mallet=0.3)
    return finish(rng, out, 1.8, 0.3, 1.0)


def alarm_chimes(rng, n):
    out = np.zeros(n)
    for i, note in enumerate([84, 79, 76, 81, 72, 79, 84, 88]):
        hit(rng, out, 0.05 + i * 0.36 + rng.uniform(-0.04, 0.04), note, TUBE, 3.0,
            rng.uniform(0.6, 0.9), beat=0.8)
    return finish(rng, out, 1.5, 0.35, 1.0)


def alarm_marimba(rng, n):
    out = np.zeros(n)
    for r in range(2):
        for i, note in enumerate([60, 64, 67, 72, 76, 72, 79]):
            hit(rng, out, 0.05 + r * 2.1 + i * 0.17, note, BAR, 1.1, 0.8, mallet=0.15)
    return finish(rng, out, 0.8, 0.2)


def alarm_soft_digital(rng, n):
    out = np.zeros(n)
    for r in range(4):
        for i, note in enumerate([81, 81, 85]):
            t = times(secs(0.24 if i == 2 else 0.13))
            f = midi(note)
            s = np.sin(TAU * f * t) + 0.18 * np.sin(TAU * 2 * f * t) + 0.05 * np.sin(TAU * 3 * f * t)
            s = fade(s, 0.015, 0.06)
            pos = secs(0.05 + r * 1.1 + i * 0.19)
            out[pos:pos + len(s)] += s * (0.55 + 0.15 * r)
    return finish(rng, out, 0.6, 0.18, 0.2)


def alarm_singing_bowl(rng, n):
    out = np.zeros(n)
    hit(rng, out, 0.05, 57, BOWL, 9.0, 1.0, beat=1.8, mallet=0.12)
    hit(rng, out, 3.6, 64, BOWL, 6.0, 0.5, beat=2.3, mallet=0.08)
    return finish(rng, out, 2.0, 0.25, 2.0)


def alarm_music_box(rng, n):
    out = np.zeros(n)
    # Original little waltz in G pentatonic.
    for i, note in enumerate([79, 83, 86, 91, 88, 86, 83, 81, 86, 83, 81, 79, 74, 79]):
        hit(rng, out, 0.05 + i * 0.3 + rng.uniform(-0.008, 0.008), note, TINE, 1.8, 0.7)
        if i % 4 == 0:
            hit(rng, out, 0.05 + i * 0.3, [67, 64, 62, 67][i // 4], TINE, 2.0, 0.5)
    return finish(rng, out, 1.0, 0.3, 0.8)


def pluck(rng, note, dur, bright=0.5):
    """Karplus-Strong string, computed one period at a time."""
    period = int(round(SR / midi(note) - 0.5))
    n = secs(dur)
    y = np.zeros(n + period + 1)
    seg = rng.uniform(-1, 1, period)
    seg = bright * seg + (1 - bright) * np.convolve(seg, np.ones(6) / 6, "same")
    pos, prev = 0, 0.0
    while pos < n:
        y[pos:pos + period] = seg
        shifted = np.concatenate(([prev], seg[:-1]))
        prev = seg[-1]
        seg = 0.997 * 0.5 * (seg + shifted)
        pos += period
    return fade(y[:n], 0.002, 0.2)


def alarm_harp(rng, n):
    out = np.zeros(n)
    notes = [50, 57, 62, 66, 69, 74, 78, 81]
    for r, (start, order) in enumerate([(0.05, notes), (1.7, notes[::-1]), (3.3, notes)]):
        for i, note in enumerate(order):
            s = pluck(rng, note, min(2.5, n / SR - start - i * 0.11))
            pos = secs(start + i * 0.11)
            out[pos:pos + len(s)] += 0.5 * s
    return finish(rng, out, 1.4, 0.3, 1.0)


def alarm_kalimba(rng, n):
    out = np.zeros(n)
    for r in range(2):
        for i, (beat, note) in enumerate([(0, 72), (1, 76), (2, 79), (3.5, 81), (4.5, 79), (6, 84)]):
            hit(rng, out, 0.05 + r * 2.0 + beat * 0.22, note, TINE, 1.4, 0.8, mallet=0.1)
    return finish(rng, out, 0.9, 0.22)


def alarm_sunrise(rng, n):
    """Swelling pad chord with a few glass notes on top."""
    out = np.zeros(n)
    t = times(n)
    for i, note in enumerate([48, 55, 60, 64, 67, 74]):
        start = i * 0.45
        tt = np.clip(t - start, 0, None)
        f = midi(note)
        env = (1 - np.exp(-tt / 0.8)) * (t > start)
        for d in (-0.4, 0.0, 0.5):
            out += 0.09 * env * (np.sin(TAU * (f + d) * t) + 0.2 * np.sin(TAU * 2 * (f + d) * t))
    for at, note in ((2.6, 84), (3.3, 88), (4.0, 91), (4.9, 96)):
        hit(rng, out, at, note, TUBE, 2.0, 0.35)
    return finish(rng, out, 1.6, 0.35, 1.5)


def alarm_bright_bells(rng, n):
    out = np.zeros(n)
    for r in range(3):
        for i, note in enumerate([88, 84, 79]):
            hit(rng, out, 0.05 + r * 1.3 + i * 0.22, note, BELL, 1.6, 0.8, beat=2.0, mallet=0.15)
    return finish(rng, out, 1.0, 0.25, 0.8)


# ---------------------------------------------------------------- cues

def cue_start(rng, n):
    out = np.zeros(n)
    hit(rng, out, 0.01, 72, BAR, 0.6, mallet=0.1)
    hit(rng, out, 0.13, 79, BAR, 0.7, mallet=0.1)
    return finish(rng, out, 0.5, 0.15, 0.2)


def cue_tick_warning(rng, n):
    out = np.zeros(n)
    hit(rng, out, 0.005, 88, [(1, 1, 1), (2.7, 0.35, 0.4), (0.5, 0.3, 1.2)], 0.14, mallet=0.3)
    return fade(out, 0.0005, 0.05)


def cue_coin(rng, n):
    out = np.zeros(n)
    metal = [(1, 1, 1), (1.47, 0.4, 0.6), (2.09, 0.25, 0.4)]
    hit(rng, out, 0.005, 95, metal, 0.25, 0.8)
    hit(rng, out, 0.085, 100, metal, 0.55, 1.0)
    return finish(rng, out, 0.4, 0.12, 0.15)


def cue_grow(rng, n):
    out = np.zeros(n)
    t = times(n)
    rise = chirp(0.8, 260, 780)
    out[:len(rise)] += 0.18 * rise
    for i, note in enumerate([72, 76, 79, 83, 86]):
        hit(rng, out, 0.15 + i * 0.11, note, TINE, 0.9, 0.55)
    return finish(rng, out, 0.8, 0.25, 0.4)


# name -> (builder, seconds)
SOUNDS = {
    "noise_tick_tock": (tick_tock, 30), "noise_countdown": (countdown, 30),
    "noise_rain": (rain, 45), "noise_stream": (stream, 40), "noise_ocean": (ocean, 45),
    "noise_wind": (wind, 45), "noise_crickets": (crickets, 40), "noise_bonfire": (bonfire, 40),
    "noise_cafe": (cafe, 45), "noise_library": (library, 50), "noise_classroom": (classroom, 45),
    "noise_forest": (forest, 50), "noise_white": (white, 30), "noise_pink": (pink, 30),
    "noise_brown": (brown, 30),
    "alarm_temple_bell": (alarm_temple_bell, 7.8), "alarm_chimes": (alarm_chimes, 6),
    "alarm_marimba": (alarm_marimba, 5), "alarm_soft_digital": (alarm_soft_digital, 4.6),
    "alarm_singing_bowl": (alarm_singing_bowl, 8), "alarm_music_box": (alarm_music_box, 5.8),
    "alarm_harp": (alarm_harp, 6), "alarm_kalimba": (alarm_kalimba, 5),
    "alarm_sunrise": (alarm_sunrise, 7), "alarm_bright_bells": (alarm_bright_bells, 5),
    "cue_start": (cue_start, 0.9), "cue_tick_warning": (cue_tick_warning, 0.18),
    "cue_coin": (cue_coin, 0.7), "cue_grow": (cue_grow, 1.6),
}


# ---------------------------------------------------------------- mastering

def k_weight(f):
    """Magnitude of the ITU-R BS.1770 K-weighting filter (coefficients are 48 kHz)."""
    z = np.exp(-1j * TAU * np.minimum(f, 23999) / 48000)

    def biquad(b, a):
        return (b[0] + b[1] * z + b[2] * z * z) / (1 + a[0] * z + a[1] * z * z)

    return np.abs(biquad((1.53512485958697, -2.69169618940638, 1.19839281085285),
                         (-1.69065929318241, 0.73248077421585))
                  * biquad((1.0, -2.0, 1.0), (-1.99004745483398, 0.99007225036621)))


def loudness(x, kind):
    """Loops: BS.1770 integrated (gated). Alarms and cues: loudest 400 ms window."""
    y = shape(np.pad(x, (0, max(0, secs(0.4) - len(x)))), k_weight)
    win, hop = secs(0.4), secs(0.1)
    p = np.array([np.mean(y[i:i + win] ** 2) for i in range(0, len(y) - win + 1, hop)])
    db = -0.691 + 10 * np.log10(p + 1e-12)
    if kind != "noise":
        return float(db.max())
    gate = db > -70
    rel = -0.691 + 10 * np.log10(p[gate].mean()) - 10
    return float(-0.691 + 10 * np.log10(p[db > max(rel, -70)].mean()))


def soft_clip(x):
    knee = CEILING * 0.6
    over = np.abs(x) > knee
    y = x.copy()
    y[over] = np.sign(x[over]) * (knee + (CEILING - knee) * np.tanh((np.abs(x[over]) - knee) / (CEILING - knee)))
    return y


def master(x, kind):
    x = shape(x, hp(25, 2)) if kind == "noise" else x - x.mean()
    x = x / np.max(np.abs(x))
    # Spiky material (ticks, crackles) may not reach the target: limit at most ~6 dB of peak.
    max_gain = 2.0 * CEILING / np.quantile(np.abs(x), 0.99995)
    gain = 1.0
    for _ in range(4):
        have = loudness(soft_clip(x * gain), kind)
        gain = min(gain * 10 ** ((TARGET[kind] - have) / 20), max_gain)
    return soft_clip(x * gain)


def quietest_seam(x):
    """Rotate a loop so that the file boundary falls in its calmest 10 ms."""
    w = secs(0.01)
    power = shape(x ** 2, lambda f: np.sinc(f * w / SR))
    return np.roll(x, -int(np.argmin(power)))


def render(name):
    builder, dur = SOUNDS[name]
    kind = name.split("_")[0]
    rng = np.random.default_rng(zlib.crc32(name.encode()))
    x = builder(rng, secs(dur))[:secs(dur)]
    x = master(x, kind)
    if kind == "noise":
        x = quietest_seam(x)
    else:
        x = fade(x, 0.001, min(0.08, dur / 3))
    return x


def encode(x, path):
    subprocess.run(
        ["ffmpeg", "-v", "error", "-y", "-f", "f32le", "-ar", str(SR), "-ac", "1", "-i", "-",
         "-map_metadata", "-1", "-fflags", "+bitexact", "-flags:a", "+bitexact",
         "-c:a", "libvorbis", "-b:a", "72k", str(path)],
        input=x.astype("<f4").tobytes(), check=True)


def main(names):
    OUT.mkdir(parents=True, exist_ok=True)
    for name in names or SOUNDS:
        path = OUT / f"{name}.ogg"
        encode(render(name), path)
        print(f"{name}: {path.stat().st_size // 1024} KB", flush=True)


if __name__ == "__main__":
    main(sys.argv[1:])
