#!/usr/bin/env python3
"""Render the original Genesis Lab earcons. No samples, plugins or external tools."""
from io import BytesIO
from math import cos, exp, pi, sin, sqrt, tanh
from pathlib import Path
from random import Random
import struct
import wave

OUT = Path(__file__).resolve().parents[1] / "app/src/main/assets/audio"
RATE = 44100
TAU = 2 * pi

# Partial ratios, relative gain and decay multiplier. Slightly stretched upper
# partials keep the glass attacks distinct from the rounded strings and pad.
GLASS = ((1, 1, 1), (2.01, .29, 2), (3.87, .13, 3.5), (5.32, .06, 6))
PLUCK = ((1, 1, 1), (2, .36, 1.9), (3, .19, 3), (4, .08, 4))
WOOD = ((1, 1, 1), (1.57, .39, 1.6), (2.86, .27, 2.4), (4.1, .14, 4))
# First odd harmonics of a triangle, band-limited and gently detuned.
PAD = ((1, 1, 1), (1.004, .42, 1), (3, -1/9, 1.2), (5, 1/25, 1.5), (7, -1/49, 2))


def render(name, seconds, score, peak, wet=.17):
    frames = round(seconds * RATE)
    mix = [0.] * frames
    for start, midi, gain, timbre, attack, decay, bend in score:
        frequency = 440 * 2 ** ((midi - 69) / 12)
        begin = round(start * RATE)
        for i in range(begin, frames):
            t = (i - begin) / RATE
            # Integrated exponential pitch glide, with no phase jump at note-on.
            phase = TAU * frequency * (t + bend * .028 * (1 - exp(-t / .028)))
            level = gain * (1 - exp(-t / attack))
            mix[i] += level * sum(amp * sin(phase * ratio) * exp(-t * damping / decay)
                                  for ratio, amp, damping in timbre)
    # Diffuse early reflections followed by a short, damped feedback tail.
    for ms, amount in ((31, 1.), (47, .78), (73, .56), (109, .36)):
        delay = round(ms * RATE / 1000)
        low = 0.
        for i in range(delay, frames):
            low += .47 * (mix[i - delay] - low)
            mix[i] += wet * amount * low
    return write_cue(name, mix, peak)


def write_cue(name, mix, peak):
    frames = len(mix)
    seconds = frames / RATE
    fade = min(.30, seconds * .32) * RATE
    samples = [tanh(x) * sin(.5 * pi * min(1, (frames - 1 - i) / fade)) ** 2
               for i, x in enumerate(mix)]
    scale = 32767 * peak / max(map(abs, samples))
    pcm = [round(x * scale) for x in samples]
    path = OUT / f"sfx_{name}.wav"
    output = BytesIO()
    with wave.open(output, "wb") as wav:
        wav.setparams((1, 2, RATE, 0, "NONE", "not compressed"))
        wav.writeframes(struct.pack(f"<{frames}h", *pcm))
    data = output.getvalue()
    if not path.exists() or path.read_bytes() != data:
        path.write_bytes(data)
    with wave.open(str(path), "rb") as wav:
        assert wav.getparams()[:5] == (1, 2, RATE, frames, "NONE")
        assert wav.readframes(frames) == struct.pack(f"<{frames}h", *pcm)
        assert pcm[0] == pcm[-1] == 0 and 1000 < max(map(abs, pcm)) < 32767
    print(f"{path.name:18} {seconds:.2f}s  {frames:5} frames  peak {peak:.2f}")
    return path.stat().st_size


def render_thunder():
    rng = Random(0xB017)
    frames = round(1.55 * RATE)
    mix = [0.] * frames

    # Leader snaps, the main discharge at 40 ms and a quieter return stroke at 200 ms.
    for start, gain, decay in ((0, 1.25, .007), (.012, .63, .004), (.027, .48, .003),
                               (.040, 2.1, .021), (.053, .82, .009), (.086, .61, .012),
                               (.118, .43, .005), (.200, .86, .013), (.213, .36, .006)):
        begin = round(start * RATE)
        low = band = 0.
        for i in range(round(7 * decay * RATE)):
            t = i / RATE
            noise = rng.uniform(-1, 1)
            low += .22 * (noise - low)
            band += .76 * (noise - low - band)
            mix[begin + i] += gain * band * (1 - exp(-t / .00018)) * exp(-t / decay)

    # Independent broad noise resonances. Staggering the swells lets the low end
    # roll on after the bright, close part of the thunder has died away.
    onset = round(.060 * RATE)
    for hz, gain, decay, rate, phase in ((47, .38, .76, 2.3, .2),
                                         (73, .43, .63, 3.7, 1.1),
                                         (112, .32, .45, 5.1, -.4)):
        omega = TAU * hz / RATE
        alpha = sin(omega) / (2 * 2.4)
        b = alpha / (1 + alpha)
        a1, a2 = 2 * cos(omega) / (1 + alpha), (1 - alpha) / (1 + alpha)
        x1 = x2 = y1 = y2 = low = 0.
        level = gain * sqrt(3 / b)
        for i in range(onset, frames):
            t = (i - onset) / RATE
            x = rng.uniform(-1, 1)
            y = b * (x - x2) + a1 * y1 - a2 * y2
            x2, x1, y2, y1 = x1, x, y1, y
            low += .023 * (y - low)
            swell = .76 + .24 * sin(TAU * rate * t + phase)
            mix[i] += level * low * swell * (1 - exp(-t / .012)) * exp(-t / decay)

    # A falling pressure pulse under the crack, then increasingly muffled echoes.
    for i in range(onset, frames):
        t = (i - onset) / RATE
        phase = TAU * (45 * t + 85 * .052 * (1 - exp(-t / .052)))
        mix[i] += .76 * sin(phase) * (1 - exp(-t / .003)) * exp(-t / .142)
    for ms, gain, damping in ((53, .28, .34), (137, .24, .14), (241, .18, .067), (383, .13, .032)):
        delay = round(ms * RATE / 1000)
        echo = 0.
        for i in range(delay, frames):
            echo += damping * (mix[i - delay] - echo)
            mix[i] += gain * echo
    return write_cue("thunder", mix, .86)


def generate():
    OUT.mkdir(parents=True, exist_ok=True)
    sizes = [
        render("spawn", .22, [(0, 79, .8, PLUCK, .002, .057, -.42),
                              (.036, 86, .27, GLASS, .004, .065, -.045)], .55),
        render("select", .14, [(0, 86, .55, GLASS, .003, .043, 0),
                               (.03, 91, .23, GLASS, .003, .046, 0)], .38),
        render("combine", .55, [(.019 * i, key, .44, PLUCK, .006, .17, 0)
                                for i, key in enumerate((55, 62, 67, 71, 74))], .62),
        render("discover", .85, [(.076 * i, key, .57 - i * .036, GLASS, .004, .235, 0)
                                 for i, key in enumerate((67, 71, 74, 79, 86, 91))], .63, .23),
        render("reject", .20, [(0, 62, .7, WOOD, .001, .024, .12),
                               (.086, 55, .56, WOOD, .001, .03, .1)], .46, .07),
        render("evolve", .95, [(.085 * i, key, .47, PAD, .052, .31, -.025)
                               for i, key in enumerate((48, 55, 64, 67, 74, 79))], .64, .23),
        render("bonus", .50, [(.047 * i, key, .45, GLASS, .003, .112, 0)
                              for i, key in enumerate((86, 93, 98, 95))], .47, .22),
        render("finale", 1.8, [(.052 * i, key, .58, PAD, .20, .82, -.04)
                               for i, key in enumerate((31, 43, 50, 59, 62, 69))] +
               [(.19 + .104 * i, key, .15 + i * .045, PLUCK, .005, .28, 0)
                for i, key in enumerate((55, 62, 67, 71, 74, 79, 83, 86, 91, 98))], .72, .24),
        render_thunder(),
    ]
    assert len(sizes) == 9 and sum(sizes) < 1_200_000
    print(f"Verified 44.1 kHz mono PCM16, {sum(sizes)} bytes")


if __name__ == "__main__":
    generate()
