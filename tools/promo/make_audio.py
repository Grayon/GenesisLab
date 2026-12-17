#!/usr/bin/env python3
"""Synthesize the 30 s 'Genesis' cue. Python 3 standard library only."""
from array import array
from math import cos, exp, log10, pi, sin, sqrt, tanh, tau
from pathlib import Path
from random import Random
import sys
import wave

HERE = Path(__file__).resolve().parent
SAMPLES = HERE.parents[1] / "app/src/main/assets/audio"
SR, FPS = 44100, 30
N = 30 * SR
rng = Random(234029)
left, right = [0.] * N, [0.] * N


def smooth(x):
    x = max(0., min(x, 1.))
    return x * x * (3. - 2. * x)


def note(midi):
    return 440. * 2 ** ((midi - 69) / 12.)


def window(start, length):
    a = round(start * SR)
    return a, range(max(0, a), min(round((start + length) * SR), N))


def bow(start, end, key, level, pan, attack, release):
    """Faded string divisi. Partial phase shifts and stereo beating evolve independently."""
    low = key < 48
    origin, frames = window(start, end - start + release)
    omega = tau * note(key)
    phase = rng.uniform(0, tau)
    detune = omega * (.0015 if low else .0027)
    l, r = level * sqrt(1 - pan), level * sqrt(1 + pan)
    hold = end - start
    for i in frames:
        t = (i - origin) / SR
        env = smooth(t / attack) * smooth((hold + release - t) / release)
        w = omega * t + phase + .06 * sin(3.8 * t + phase)
        chorus = t * detune + .25 * sin(t * 2.12)
        main = sin(w) + .31 * sin(2 * w + .27) + .135 * sin(3 * w + .1)
        air = (.06 + .037 * sin(1.8 * t)) * sin(5 * w + chorus) + .043 * sin(4 * w)
        body = main + air
        left[i] += l * env * (body + .37 * sin(w + chorus + .6))
        right[i] += r * env * (body + .37 * sin(w - chorus - .6))


def bell(start, key, gain, pan, decay=.46, soft=False):
    origin, frames = window(start, 6 * decay)
    omega = note(key) * tau
    l, r = gain * sqrt(1 - pan), gain * sqrt(1 + pan)
    for i in frames:
        t = (i - origin) / SR
        w = omega * t
        damp = exp(-t / decay)
        env = (1 - exp(-t * (78 if soft else 380))) * damp
        env *= min(1, (6 * decay - t) * 24)
        pure = sin(w + .36 * exp(-24 * t)) + .41 * sin(1.002 * w + .18)
        tine = .37 * sin(w * 2.006) + .132 * sin(w * 3.993) + .064 * sin(w * 6.87)
        s = env * (pure + damp * tine)
        left[i] += l * s
        right[i] += r * s


def pulse(start, root, gain):
    origin, frames = window(start, 1.46)
    for i in frames:
        t = (i - origin) / SR
        w = tau * (note(root) * t + 2.48 * (1 - exp(-34 * t)))
        s = gain * (sin(w) + .29 * sin(2*w)) * (1 - exp(-130*t)) * exp(-5.7*t)
        left[i] += s
        right[i] += s


def swell(hit, length, gain):
    """Rising filtered breath and an airy trail across the cut."""
    origin, frames = window(hit - length, length + 1.2)
    for dest in (left, right):
        lp = hp = 0.
        for i in frames:
            t = (i - origin) / SR
            rise = smooth(t / length)
            lp += (.04 + .27 * rise) * (rng.uniform(-1., 1.) - lp)
            hp += .042 * (lp - hp)
            env = rise ** 3 * exp(-4.8 * max(0, t - length))
            dest[i] += gain * (lp - hp) * env


def score():
    # Broad harmonic rhythm in G. Suspensions resolve under the final native Gadd9 chime.
    harmony = [
        (-.25, 4.85, (31,43,50,59,62,69), .62),
        (4.50, 8.32, (36,43,52,55,62,67), .83),
        (8.02, 10.60,(40,47,55,59,62,67), .82),
        (10.12,12.68,(36,48,52,55,59,62), .89),
        (12.27,15.41,(28,40,47,55,59,64), .91),
        (15.04,18.19,(36,43,52,55,62,67), .96),
        (17.81,20.92,(38,45,50,57,62,67), 1.02),
        (20.68,24.38,(31,43,50,59,62,69), 1.12),
        (23.89,26.86,(36,43,52,55,62,71), .89),
        (26.35,28.05,(31,43,50,59,62,67), .73),
    ]
    for a, b, notes, scale in harmony:
        for j, key in enumerate(notes):
            vol = (.127,.084,.064,.056,.041,.030)[j]
            pan = (0.,-.14,.21,-.47,.54,-.26)[j]
            bow(a + .032*j, b, key, scale * vol, pan, 1.32 if a < 0 else .67,
                1.95 if b > 27 else .93)
    for j, key in enumerate((55,62,67,71,74,79)):
        bow(19.2 + .25*j, 23.16, key, .022 - j*.0022, (-1)**j*.62, 1.74, 1.25)
    # A three-note call, then a glass ostinato. Leave room for the discoveries.
    for t, k, v in ((.38,74,.064),(1.08,79,.059),(1.83,83,.038),(2.58,74,.05),
                    (3.28,67,.063),(4.02,71,.041),(4.8,74,.046)):
        bell(t, k, v, rng.uniform(-.38,.38), .86, True)
    patterns = [
        (5, (60,67,74,76,79,74,67,76,72,67,74,79), .065),
        (8, (64,71,74,79,83,79,74,71), .069),
        (10,(60,67,71,74,76,79,83,86,79,74), .057),
        (13,(52,59,64,67,71,76,79,83,86), .047),
        (15.5,(60,67,72,74,76,79,76,74,72,67), .072),
        (18, (62,69,74,79,81,86,81,79,74,69), .068),
    ]
    for start, seq, level in patterns:
        for j,k in enumerate(seq):
            bell(start + .25*j, k, level*(1.,.47,.74,.42)[j%4], .51*sin(j*1.93),
                 .42 if k >= 77 else .54)
    for t, k in ((21.5,79),(22.25,86),(23,83),(23.5,81),(24,79),(24.75,76),
                 (25.5,74),(26,71),(26.52,74),(27,67),(27.06,74),(27.15,83),(27.56,79)):
        bell(t, k, .071 if t < 27 else .055, rng.uniform(-.5,.5), .94, True)
    for i, key in enumerate((36,36,36,40,40,36,36,28,28,28,36,36,36,38,38,38)):
        pulse(i+5, key, .106 if i%2 else .16)
        if i in (2,6,8,11,13,14):
            pulse(i+5.75, key+12, .057)
    for t,k,g in ((2.3,31,.12),(4.3,31,.24),(6.37,36,.20),(12.8,28,.26),
                  (14.1,28,.22),(15.5,36,.16),(21,31,.31),(24,36,.13),(27,31,.15)):
        pulse(t,k,g)
    for t, duration, gain in ((2.32,1.4,.035),(4.3,.63,.067),(6.37,1.1,.062),
                              (10.55,.74,.036),(12.8,1.42,.115),(14.1,.72,.08),
                              (15.5,1.7,.105),(21,2.85,.14),(26.97,1.64,.054)):
        swell(t, duration, gain)


def game_fx(frame, name, gain, pan=0.):
    """Place original PCM at the picture frame, without time or pitch changes."""
    with wave.open(str(SAMPLES / f"sfx_{name}.wav"), "rb") as f:
        assert f.getparams()[:3] == (1, 2, SR)
        raw = array("h", f.readframes(f.getnframes()))
    if sys.byteorder != "little":
        raw.byteswap()
    start = frame * (SR // FPS)
    for i, v in enumerate(raw, start):
        # Leave transform-codec headroom on the first, very bright leader snaps.
        # Keep the body of the rumble and the soundtrack at their original level.
        if name == "thunder":
            v *= .57 + .43 * smooth(((i-start)/SR - .072) / .075)
        left[i] += v * gain * sqrt(1 - pan) / 32768.
        right[i] += v * gain * sqrt(1 + pan) / 32768.


def master():
    # Diffuse, stereo feedback paths with high-frequency damping.
    for ms, amount, damping in ((71,.14,.35),(113,.124,.27),(173,.096,.32),(313,.092,.21)):
        d = round(SR * ms / 1000)
        l = r = 0.
        for i in range(d + 149, N):
            l += damping * (right[i-d] - l)
            r += damping * (left[i-d-149] - r)
            left[i] += amount * l
            right[i] += amount * r
    # Soft saturation, a linked stereo peak reference and triangular dither.
    for i in range(N):
        gain = 1.42 * smooth(i / (SR*.5)) * smooth((N-1-i) / (SR*1.52))
        # Ease the linked bus down for the crest of each thunderclap. The
        # surrounding sustained notes, including the low rumble, stay intact.
        t = i / SR
        if 12.75 < t < 14.3:
            for hit in (12.8, 14.1):
                gain *= 1 - .24 * smooth((t-hit+.045)/.045) * smooth((hit+.17-t)/.10)
        left[i] = tanh(gain * left[i])
        right[i] = tanh(gain * right[i])
    peak = max(max(map(abs, left)), max(map(abs, right)))
    scale = (32768 * 10**(-1.5 / 20) - 1) / peak
    pcm = array("h")
    for l,r in zip(left, right):
        pcm.append(round(scale*l + rng.random() - rng.random()))
        pcm.append(round(scale*r + rng.random() - rng.random()))
    pcm[0] = pcm[1] = pcm[-2] = pcm[-1] = 0
    p = max(map(abs,pcm))/32768.
    rms = sqrt(sum(v*v for v in pcm) / len(pcm)) / 32768.
    assert len(pcm) == N*2 and p < .9 and abs(20*log10(p)+1.5) < .003
    if sys.byteorder != "little":
        pcm.byteswap()
    with wave.open(str(HERE / "promo_audio.wav"), "wb") as f:
        f.setparams((2,2,SR,N,"NONE","not compressed"))
        f.writeframes(pcm.tobytes())
    print(f"WAV: {N} frames, {SR} Hz stereo PCM16, peak {20*log10(p):.3f} dBFS, RMS {20*log10(rms):.2f} dBFS")


if __name__ == "__main__":
    score()
    for cue in [(96,"spawn",.37,-.36),(104,"spawn",.29,.34),(129,"combine",.62),
                (131,"discover",.43),(164,"evolve",.57),(184,"combine",.30),
                (191,"evolve",.58),(261,"discover",.53,-.19),(283,"spawn",.32,-.08),(310,"combine",.38),
                (318,"discover",.50,.19),(384,"thunder",.94),(423,"thunder",.63,.17),
                (470,"evolve",.64),(504,"discover",.39),(595,"combine",.5),
                (630,"finale",.84),(810,"spawn",.19)]:
        game_fx(*cue)
    master()
