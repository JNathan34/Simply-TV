"""Rebuild Simply TV's original, dry navigation clicks. Python standard library only."""
import math
import random
import struct
import wave
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1] / 'assets' / 'sounds'
RATE = 48000


def render(name, length, body, sweep, decay, level, seed):
    # A soft contact transient and two short, inharmonic resonances. No samples.
    rng = random.Random(seed)
    slow, fast = 0., 0.
    values = []
    frames = int(RATE * length / 1000)
    for frame in range(frames):
        t = frame / RATE
        attack = (1 - math.exp(-t / .0008)) ** 2
        noise = rng.uniform(-1, 1)
        slow += .045 * (noise - slow)
        fast += .31 * (noise - fast)
        contact = (fast - slow) * .61 * math.exp(-t / .0042)
        theta = 2 * math.pi * (body * t + sweep * .006 * (1 - math.exp(-t / .006)))
        surface = math.sin(theta) * math.exp(-t / decay)
        rim = .24 * math.sin(2.43 * theta + .32) * math.exp(-t / (decay * .45))
        fade = min(1., (frames-frame-1) / (RATE * .004))
        values.append((contact + surface + rim) * attack * fade)
    peak = max(map(abs, values))
    pcm = [round(32767 * level * x / peak) for x in values]
    assert not pcm[0] and not pcm[-1] and max(map(abs, pcm)) < 12000
    with wave.open(str(ROOT / (name + '.wav')), 'wb') as out:
        out.setparams((1, 2, RATE, len(pcm), 'NONE', 'not compressed'))
        out.writeframes(struct.pack('<' + str(len(pcm)) + 'h', *pcm))


if __name__ == '__main__':
    ROOT.mkdir(exist_ok=True, parents=True)
    render('move', 49, 593, 185, .0082, .21, 11)
    render('select', 92, 735, -210, .0165, .29, 44)
    render('back', 73, 415, 257, .0125, .23, 51)
