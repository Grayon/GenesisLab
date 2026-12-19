#!/usr/bin/env python3
"""Render Genesis Lab's mono SoundPool bank with only the Python standard library."""
from io import BytesIO
from math import cos, exp, pi, sin, sqrt, tanh
from pathlib import Path
from random import Random
import struct
import wave

OUT = Path(__file__).resolve().parents[1] / "app/src/main/assets/audio"
RATE = 44100
TAU = 2 * pi


def hz(key):
    return 440 * 2 ** ((key - 69) / 12)


def rise(x):
    """Half-cosine crossfade, clamped at the end of the attack."""
    return .5 - .5 * cos(pi * min(1., x))


class Sound:
    def __init__(self, name, seconds):
        self.name = name
        self.mix = [0.] * round(RATE * seconds)
        # Each cue has an independent sequence, even if the render order changes.
        self.rng = Random("GenesisLab/" + name)

    def span(self, start, decay):
        begin = round(RATE * start)
        return range(begin, min(len(self.mix), begin + round(9 * RATE * decay)))

    def glass(self, start, key, gain, decay, attack=.002, bend=0., fm=.85):
        """Celesta with a short FM mallet, a beating rim and two bright modes."""
        omega = TAU * hz(key)
        span = self.span(start, decay)
        for i in span:
            t = (i - span.start) / RATE
            p = omega * (t + bend * .021 * (1 - exp(-t / .021)))
            env = exp(-t / decay)
            index = fm * exp(-t / .026)
            carrier = sin(p + index * sin(2.014 * p))
            rim = sin(1.0032 * p + .11 * sin(TAU * 4.1 * t))
            sparkle = .19 * sin(2.003 * p) + .085 * sin(3.984 * p) * env
            self.mix[i] += gain * rise(t / attack) * env * (
                .72 * carrier + .28 * rim + env * sparkle + .045 * sin(5.37 * p) * index)

    def pluck(self, start, key, gain, decay, bend=.025, wood=False):
        """A rounded string or a short, inharmonic resonating body."""
        omega = TAU * hz(key)
        modes = ((1., 1., 1.), (1.58, .43, 1.42), (2.79, .28, 2.4), (4.15, .16, 3.3),
                 (6.31, .095, 5.)) if wood else (
            (1., .83, 1.), (.997, .17, 1.), (2., .36, 1.6), (3.002, .21, 2.3),
            (4.007, .12, 3.4), (5.014, .055, 4.1), (7.03, .034, 5.))
        span = self.span(start, decay)
        for i in span:
            t = (i - span.start) / RATE
            p = omega * (t + bend * .023 * (1 - exp(-t / .023)))
            sample = sum(a * sin(r * p) * exp(-d * t / decay) for r, a, d in modes)
            self.mix[i] += gain * rise(t / (.001 if wood else .003)) * sample

    def pad(self, start, keys, gain, attack, decay, brass=False):
        """Slowly open a two-pole low-pass over detuned voices and an octave bass."""
        for n, key in enumerate(keys):
            omega = TAU * hz(key)
            span = self.span(start + n * .018, decay)
            low = smooth = 0.
            for i in span:
                t = (i - span.start) / RATE
                bloom = rise(t / attack)
                env = bloom * exp(-max(0., t - attack) / decay)
                p = omega * (t - .0021 * (1 - exp(-12 * t)))
                drift = .18 * sin(TAU * .91 * t + n)
                voice = .54 * sin(p) + .26 * sin(.9958 * p + drift) + .2 * sin(1.005 * p)
                voice += (.43 if brass else .19) * sin(2 * p) + .14 * sin(3 * p + drift)
                if brass:
                    voice += .125 * sin(4 * p) + .09 * sin(5 * p) + .06 * sin(6 * p)
                if n == 0:
                    voice += .64 * sin(.5 * p)
                cutoff = 430 + (3300 if brass else 1550) * rise(t / (attack * 1.6)) * env
                alpha = 1 - exp(-TAU * cutoff / RATE)
                low += alpha * (voice - low)
                smooth += alpha * (low - smooth)
                self.mix[i] += gain * env * smooth / (1 + .12 * n)

    def noise(self, start, gain, attack, decay, freq, q=.7, kind="band", flutter=0.):
        """Biquad-filtered white noise. Gain denotes RMS before the envelope."""
        w = TAU * freq / RATE
        alpha = sin(w) / (2 * q)
        if kind == "low":
            b0 = b2 = (1 - cos(w)) / 2
            b1 = 2 * b0
        elif kind == "high":
            b0 = b2 = (1 + cos(w)) / 2
            b1 = -2 * b0
        else:
            b0, b1, b2 = alpha, 0., -alpha
        scale = 1 / (1 + alpha)
        a1, a2 = 2 * cos(w) * scale, (alpha - 1) * scale
        span = self.span(start, decay + attack)
        x1 = x2 = y1 = y2 = 0.
        filtered = []
        for _ in span:
            x = self.rng.uniform(-1, 1)
            y = scale * (b0 * x + b1 * x1 + b2 * x2) + a1 * y1 + a2 * y2
            x2, x1, y2, y1 = x1, x, y1, y
            filtered.append(y)
        rms = sqrt(sum(v * v for v in filtered) / len(span))
        for i, sample in zip(span, filtered):
            t = (i - span.start) / RATE
            env = rise(t / attack) * exp(-max(0., t - attack) / decay)
            if flutter:
                env *= .76 + .24 * sin(TAU * flutter * t)
            self.mix[i] += gain * env * sample / rms

    def crackle(self, start, duration, count, gain):
        """Clusters of very short impulses with occasional quieter double pops."""
        rand = self.rng.uniform
        for _ in range(count):
            t = start + duration * self.rng.random() ** 1.4
            level = gain * rand(.25, 1) * (1 - .7 * (t - start) / duration)
            freq = rand(1600, 6700)
            self.noise(t, level, .00018, rand(.001, .005), freq, 1.3)
            if self.rng.random() < .32:
                self.noise(t + rand(.005, .016), level * .55, .0002, .002, freq * .7)

    def arp(self, keys, step, gain, decay, start=0., harp=False):
        for n, key in enumerate(keys):
            t = start + n * step
            level = gain / (1 + .075 * n)
            if harp:
                self.pluck(t, key, level, decay)
                self.glass(t + .006, key + 12, level * .24, decay * .83, fm=.48)
            else:
                self.glass(t, key, level, decay)

    def room(self, wet, tail):
        """Early reflections feed four parallel damped combs and two allpasses."""
        frames = len(self.mix)
        early = [0.] * frames
        for delay, level in ((307, .42), (563, -.28), (829, .32), (1123, .21), (1699, -.16)):
            for i in range(delay, frames):
                early[i] += level * self.mix[i - delay]
        diffuse = [0.] * frames
        for delay in (1301, 1559, 1867, 2089):
            line = [0.] * delay
            feedback = .001 ** (delay / (RATE * tail))  # -60 dB at the requested tail
            low = 0.
            for i, dry in enumerate(self.mix):
                j = i % delay
                delayed = line[j]
                low += .48 * (delayed - low)
                line[j] = dry + early[i] * .5 + feedback * low
                diffuse[i] += .36 * delayed
        for delay in (241, 389):
            line = [0.] * delay
            for i, sample in enumerate(diffuse):
                j = i % delay
                diffuse[i] = line[j] - .62 * sample
                line[j] = sample + .62 * diffuse[i]
        for i in range(frames):
            self.mix[i] += wet * (early[i] + diffuse[i])

    def save(self, peak, wet=.19, tail=.57):
        self.room(wet, tail)
        frames = len(self.mix)
        # Remove subsonic drift before the soft knee. Subtract the remaining
        # weighted DC after saturation so the endpoint fades stay exactly zero.
        fade = min(.40 * RATE, frames * .34)
        window = [rise(i / (.0015 * RATE)) * rise((frames - 1 - i) / fade)
                  for i in range(frames)]
        dc = 0.
        for i, sample in enumerate(self.mix):
            dc += .0024 * (sample - dc)
            self.mix[i] = tanh(1.18 * (sample - dc))
        residual = sum(x * w for x, w in zip(self.mix, window)) / sum(window)
        samples = [(x - residual) * w for x, w in zip(self.mix, window)]
        scale = 32767 * peak / max(map(abs, samples))
        pcm = [round(x * scale) for x in samples]
        output = BytesIO()
        with wave.open(output, "wb") as wav:
            wav.setparams((1, 2, RATE, 0, "NONE", "not compressed"))
            wav.writeframes(struct.pack(f"<{frames}h", *pcm))
        path = OUT / f"sfx_{self.name}.wav"
        data = output.getvalue()
        if not path.exists() or path.read_bytes() != data:
            path.write_bytes(data)
        with wave.open(str(path), "rb") as wav:
            assert wav.getparams()[:5] == (1, 2, RATE, frames, "NONE"), path
            decoded = struct.unpack(f"<{frames}h", wav.readframes(frames))
            assert list(decoded) == pcm and not wav.readframes(1), path
            assert decoded[0] == decoded[-1] == 0 and abs(sum(decoded)) < frames, path
            assert 1000 < max(map(abs, decoded)) < 32767, path
        print(f"{path.name:18} {frames / RATE:.2f}s  {frames:5} frames  peak {peak:.2f}")
        return frames


def interactions():
    s = Sound("spawn", .22)
    s.pluck(0, 74, .62, .066, bend=-.38)
    s.pluck(.002, 55, .34, .035, wood=True)
    s.glass(.032, 86, .33, .058, bend=-.07)
    s.noise(0, .041, .014, .027, 2700)
    yield s.save(.54, .14, .28)

    s = Sound("select", .14)
    s.glass(0, 83, .55, .036, fm=.58)
    s.glass(.026, 91, .21, .033)
    s.pluck(0, 67, .25, .021, wood=True)
    yield s.save(.39, .12, .21)

    s = Sound("grab", .11)
    s.noise(0, .079, .008, .014, 4100, kind="high")
    s.pluck(0, 74, .3, .019, wood=True)
    s.glass(.005, 86, .51, .027, bend=-.16, fm=1.27)
    s.glass(.014, 98, .14, .018)
    yield s.save(.42, .09, .16)

    s = Sound("magnet", .24)
    s.glass(0, 67, .45, .077, .012, bend=-.29, fm=.25)
    s.glass(.039, 74, .32, .068, .009, bend=-.13, fm=.33)
    s.glass(.076, 79, .22, .052, .006, fm=.48)
    s.noise(0, .029, .045, .037, 1700)
    yield s.save(.41, .16, .29)

    s = Sound("combine", .55)
    s.pluck(0, 50, .52, .061, bend=.18, wood=True)
    s.arp((55, 62, 67, 71, 74), .021, .36, .135, .008, harp=True)
    s.glass(.124, 79, .19, .122, .011)
    yield s.save(.61)

    s = Sound("reject", .20)
    for t, key, level in ((0, 62, .68), (.082, 55, .57)):
        s.pluck(t, key, level, .031, bend=.14, wood=True)
        s.noise(t, .067, .0006, .006, 1150, 1.2)
    yield s.save(.46, .08, .19)


def milestones():
    s = Sound("discover", .85)
    s.pad(0, (55, 62, 71), .166, .135, .21)
    s.arp((67, 71, 74, 79, 86, 91), .072, .41, .192)
    s.glass(.398, 83, .18, .21, .043, fm=.23)
    s.noise(.04, .022, .23, .15, 5500)
    yield s.save(.65, .26, .89)

    s = Sound("evolve", .95)
    s.pad(0, (48, 55, 64, 67, 74), .245, .21, .34)
    s.arp((60, 67, 74, 76, 79), .091, .27, .198, .012, harp=True)
    s.glass(.408, 86, .19, .208, .039, fm=.26)
    yield s.save(.62, .25, 1.)

    s = Sound("bonus", .50)
    s.pluck(0, 67, .4, .09)
    s.arp((83, 86, 93, 91), .052, .42, .103)
    s.glass(.198, 98, .12, .072, .006)
    yield s.save(.51, .2, .51)

    s = Sound("finale", 1.80)
    s.pad(0, (43, 50, 59, 62, 69), .25, .27, .73, brass=True)
    s.arp((55, 62, 67, 71, 74, 79, 83, 86), .092, .33, .245, .033, harp=True)
    s.noise(.21, .034, .47, .22, 4100)
    for key, amplitude in ((67, .25), (79, .23), (86, .17), (91, .146)):
        s.glass(.81, key, amplitude, .33, .018, fm=.51)
    s.glass(1.053, 98, .108, .215, .009)
    yield s.save(.72, .29, 1.55)


def thunder():
    s = Sound("thunder", 1.55)
    # Leaders, discharge, secondary forks, then a return stroke.
    for t, gain, decay in ((0, .32, .006), (.013, .19, .004), (.027, .14, .003),
                           (.040, .65, .019), (.056, .27, .009), (.088, .22, .011),
                           (.118, .17, .005), (.204, .34, .015), (.219, .14, .006)):
        s.noise(t, gain, .00021, decay, 2800, .53)
        s.noise(t, gain * .38, .00014, decay * .52, 5100, kind="high")
    s.crackle(.035, .19, 11, .113)
    # A falling shock front beneath several spatially separated rolls.
    begin = round(.044 * RATE)
    for i in range(begin, len(s.mix)):
        t = (i - begin) / RATE
        p = TAU * (43 * t + 96 * .049 * (1 - exp(-t / .049)))
        s.mix[i] += .68 * (sin(p) + .25 * sin(2 * p)) * rise(t / .006) * exp(-t / .158)
    s.noise(.04, .29, .009, .127, 345, kind="low")
    for t, freq, gain, decay, flutter in ((.053, 56, .24, .61, 2.3), (.073, 106, .21, .44, 3.7),
                                          (.195, 166, .155, .25, 5.3), (.33, 72, .19, .47, 2.8),
                                          (.67, 92, .116, .31, 3.9)):
        s.noise(t, gain, .036, decay, freq, 1.9, flutter=flutter)
    dry = s.mix.copy()
    for ms, gain, damping in ((65, .31, .29), (164, .26, .14), (293, .21, .065),
                              (472, .155, .032), (729, .10, .018)):
        delay = round(ms * RATE / 1000)
        echo = 0.
        for i in range(delay, len(dry)):
            echo += damping * (dry[i - delay] - echo)
            s.mix[i] += gain * echo
    return s.save(.86, .24, 1.25)


def elements():
    s = Sound("rain", .92)
    s.noise(0, .064, .084, .42, 3600, .48, flutter=3.1)
    s.noise(.012, .043, .17, .37, 980, kind="low")
    s.noise(.03, .027, .11, .36, 6200, kind="high")
    for t, key in ((.014, 79), (.115, 86), (.197, 83), (.359, 91), (.487, 74), (.581, 86)):
        s.glass(t, key, .182, .076, bend=-.34, fm=.34)
        s.noise(t, .055, .001, .012, 2600, 1.8)
    yield s.save(.53, .23, .71)

    s = Sound("ice", .78)
    s.crackle(0, .24, 15, .074)
    s.noise(0, .037, .061, .246, 6800, 1.2)
    s.arp((91, 98, 95, 86, 93, 83, 79), .041, .278, .151)
    for key in (86, 93, 98):
        s.glass(.14, key, .09, .31, .13, fm=.14)
    yield s.save(.56, .27, .83)

    s = Sound("fire", .72)
    s.noise(0, .163, .074, .198, 270, kind="low", flutter=4.1)
    s.noise(.018, .073, .124, .141, 780, .58)
    s.crackle(.008, .55, 32, .159)
    s.pad(.012, (50, 57, 62), .126, .123, .193)
    yield s.save(.61, .155, .52)

    s = Sound("rainbow", 1.08)
    # C Lydian: the raised fourth (F#) glints against the C/G pedal.
    s.pad(0, (48, 55, 64), .136, .17, .36)
    s.arp((60, 64, 67, 71, 74, 78, 79, 83, 86, 90, 91), .054, .362, .181, harp=True)
    s.glass(.596, 95, .127, .21, .052, fm=.26)
    yield s.save(.61, .28, 1.08)

    s = Sound("sun", 1.02)
    s.pad(0, (43, 50, 55, 59, 62, 67), .234, .254, .345, brass=True)
    s.noise(.024, .031, .271, .184, 3200)
    for n, key in enumerate((67, 74, 79, 83, 86, 91)):
        s.glass(.13 + .056 * n, key, .127, .237, .062, fm=.32)
    yield s.save(.64, .236, 1.03)

    s = Sound("cosmos", 1.26)
    s.pad(0, (40, 47, 54, 59, 62), .245, .191, .52)
    s.glass(.013, 64, .227, .37, .023, fm=.48)
    s.arp((98, 95, 90, 86, 83, 78, 76), .087, .197, .225, .103)
    s.noise(.084, .018, .292, .285, 4700)
    yield s.save(.64, .325, 1.46)


def generate():
    OUT.mkdir(parents=True, exist_ok=True)
    frame_counts = [*interactions(), *milestones(), thunder(), *elements()]
    # playthrough_test.py matches AudioFlinger tracks by (rate, frame_count).
    assert len(frame_counts) == len(set(frame_counts)) == 17, frame_counts
    assert len(list(OUT.glob("*.wav"))) == 17
    size = sum(path.stat().st_size for path in OUT.rglob("*") if path.is_file())
    assert size < 2_600_000, size
    print(f"Verified 17 unique 44.1 kHz mono PCM16 cues, {size} bytes")


if __name__ == "__main__":
    generate()
