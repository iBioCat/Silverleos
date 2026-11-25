#!/usr/bin/env python3
"""Placeholder sound effects for the three mobs.

The mod used to borrow vanilla samples for everything: the breeze's whoosh for the gas,
the allay's chirp for the Hollyphant, the llama's spit for the Silverfishyr. The task
list wants Dima's audio, and until it arrives these are synthesised stand-ins that at
least belong to the right creature — a rasp for the reveal, a wet spit, a slap, a gas
hiss, a screech, a chime and a low trumpet.

Everything is generated with the standard library plus `ffmpeg` (libvorbis), no samples,
no licences to track. Re-running overwrites: replacing a file with a real recording and
keeping the same name is exactly the upgrade path, no Java change involved.

    python tools/make-placeholder-sounds.py [--check]
"""

from __future__ import annotations

import argparse
import json
import math
import random
import shutil
import subprocess
import sys
import tempfile
import wave
from pathlib import Path

PROJECT = Path(__file__).resolve().parent.parent
RES = PROJECT / "src" / "client" / "resources" / "assets" / "silverfishyr"
SOUNDS_DIR = RES / "sounds"
SOUNDS_JSON = RES / "sounds.json"

RATE = 44100
PEAK = 0.55  # leave headroom: Minecraft stacks sounds at full volume


# ---------------------------------------------------------------- synthesis helpers


def noise(n: int, rng: random.Random) -> list[float]:
    return [rng.uniform(-1.0, 1.0) for _ in range(n)]


def lowpass(sig: list[float], cutoff: float) -> list[float]:
    """One-pole low pass — enough to turn white noise into wind or gravel."""
    alpha = 1.0 - math.exp(-2.0 * math.pi * cutoff / RATE)
    out, state = [], 0.0
    for x in sig:
        state += alpha * (x - state)
        out.append(state)
    return out


def highpass(sig: list[float], cutoff: float) -> list[float]:
    alpha = 1.0 - math.exp(-2.0 * math.pi * cutoff / RATE)
    out, state = [], 0.0
    for x in sig:
        state += alpha * (x - state)
        out.append(x - state)
    return out


def env(n: int, attack: float, decay: float, power: float = 2.0) -> list[float]:
    """Attack/decay envelope in seconds."""
    a = max(1, int(attack * RATE))
    out = []
    for i in range(n):
        if i < a:
            out.append((i / a) ** power)
        else:
            t = (i - a) / RATE
            out.append(math.exp(-t / max(decay, 1e-4)))
    return out


def tone(freq_from: float, freq_to: float, n: int, harmonics=(1.0,)) -> list[float]:
    """Glide from one frequency to another, summed over harmonics."""
    phase, out = 0.0, []
    for i in range(n):
        f = freq_from + (freq_to - freq_from) * (i / max(n - 1, 1))
        phase += 2.0 * math.pi * f / RATE
        out.append(sum(h * math.sin(phase * k) for k, h in enumerate(harmonics, start=1)))
    return out


def mix(*tracks: tuple[list[float], float]) -> list[float]:
    length = max(len(t) for t, _ in tracks)
    out = [0.0] * length
    for sig, gain in tracks:
        for i, x in enumerate(sig):
            out[i] += x * gain
    return out


def normalize(sig: list[float], peak: float = PEAK) -> list[float]:
    top = max((abs(x) for x in sig), default=0.0)
    return [x * peak / top for x in sig] if top else sig


def write_wav(path: Path, sig: list[float]) -> None:
    frames = bytearray()
    for x in sig:
        v = int(max(-1.0, min(1.0, x)) * 32767)
        frames += v.to_bytes(2, "little", signed=True)
    with wave.open(str(path), "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(RATE)
        w.writeframes(bytes(frames))


# ---------------------------------------------------------------- the seven sounds


def silverfishyr_reveal(rng: random.Random) -> list[float]:
    """Carapace scraping on stone as it unfolds, with a low thump on top."""
    n = int(0.55 * RATE)
    rasp = highpass(lowpass(noise(n, rng), 2400), 500)
    rasp = [x * e for x, e in zip(rasp, env(n, 0.08, 0.22))]
    thump = tone(140, 70, n, (1.0, 0.35))
    thump = [x * e for x, e in zip(thump, env(n, 0.005, 0.10))]
    return normalize(mix((rasp, 1.0), (thump, 0.8)))


def silverfishyr_spit(rng: random.Random) -> list[float]:
    """Wet, short, and a little nasty."""
    n = int(0.22 * RATE)
    wet = lowpass(noise(n, rng), 1800)
    wet = [x * e for x, e in zip(wet, env(n, 0.002, 0.05))]
    body = tone(700, 180, n, (1.0, 0.5))
    body = [x * e for x, e in zip(body, env(n, 0.004, 0.07))]
    return normalize(mix((wet, 1.0), (body, 0.7)))


def silverfishyr_claw(rng: random.Random) -> list[float]:
    """A slap, not a punch: sharp transient, almost no tail."""
    n = int(0.14 * RATE)
    click = highpass(noise(n, rng), 1800)
    click = [x * e for x, e in zip(click, env(n, 0.001, 0.02))]
    body = tone(900, 260, n, (1.0, 0.4))
    body = [x * e for x, e in zip(body, env(n, 0.002, 0.03))]
    return normalize(mix((click, 1.0), (body, 0.55)))


def ionic_gas(rng: random.Random) -> list[float]:
    """A pressurised hiss that rises and falls like a valve opening."""
    n = int(1.3 * RATE)
    hiss = highpass(noise(n, rng), 2200)
    hiss = lowpass(hiss, 9000)
    shaped = []
    for i, x in enumerate(hiss):
        t = i / n
        # open → hold → close
        amp = math.sin(math.pi * t) ** 1.6
        shaped.append(x * amp)
    air = lowpass(noise(n, rng), 700)
    air = [x * e for x, e in zip(air, env(n, 0.15, 0.45))]
    return normalize(mix((shaped, 1.0), (air, 0.35)))


def ionic_scream(rng: random.Random) -> list[float]:
    """Thin, inhospitable shriek — the mob is a bag of gas, not a beast."""
    n = int(0.9 * RATE)
    base = tone(880, 380, n, (1.0, 0.45, 0.2))
    wobble = [1.0 + 0.06 * math.sin(2 * math.pi * 11.0 * i / RATE) for i in range(n)]
    base = [x * w for x, w in zip(base, wobble)]
    base = [x * e for x, e in zip(base, env(n, 0.03, 0.30))]
    breath = highpass(noise(n, rng), 2500)
    breath = [x * e for x, e in zip(breath, env(n, 0.05, 0.22))]
    return normalize(mix((base, 1.0), (breath, 0.3)))


def hollyphant_cast(rng: random.Random) -> list[float]:
    """A small bell: this is a blessing being handed over, not a weapon."""
    n = int(1.5 * RATE)
    parts = []
    for freq, gain in ((523.25, 1.0), (784.0, 0.55), (1046.5, 0.3), (1568.0, 0.12)):
        parts.append(([x * e for x, e in zip(tone(freq, freq, n), env(n, 0.004, 0.42))], gain))
    shimmer = highpass(noise(n, rng), 6000)
    shimmer = [x * e for x, e in zip(shimmer, env(n, 0.01, 0.10))]
    parts.append((shimmer, 0.15))
    return normalize(mix(*parts))


def hollyphant_cry(rng: random.Random) -> list[float]:
    """Low trumpet. Harmonics are what make it read as an elephant, not a kazoo.

    Short on purpose. It was a full second, and Dima's note on the hurt sound is "я бы
    обрезал, менее протяжным бы сделал": a mob that gets hit six times in a row was
    holding one long note through all six. Half a second with a tight decay leaves the
    trumpet recognisable and stops it overlapping itself.
    """
    n = int(0.55 * RATE)
    horn = tone(200, 128, n, (1.0, 0.6, 0.45, 0.3, 0.18))
    horn = [x * e for x, e in zip(horn, env(n, 0.015, 0.16))]
    breath = lowpass(noise(n, rng), 900)
    breath = [x * e for x, e in zip(breath, env(n, 0.03, 0.10))]
    return normalize(mix((horn, 1.0), (breath, 0.25)))


BUILDERS = {
    "silverfishyr_reveal": silverfishyr_reveal,
    "silverfishyr_spit": silverfishyr_spit,
    "silverfishyr_claw": silverfishyr_claw,
    "ionic_gas": ionic_gas,
    "ionic_scream": ionic_scream,
    "hollyphant_cast": hollyphant_cast,
    "hollyphant_cry": hollyphant_cry,
}


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--check", action="store_true", help="write nothing, just report")
    args = ap.parse_args()

    ffmpeg = shutil.which("ffmpeg")
    if not ffmpeg:
        print("ffmpeg is not on PATH; the ogg encode is the one step that needs it", file=sys.stderr)
        return 2

    SOUNDS_DIR.mkdir(parents=True, exist_ok=True)
    manifest = {}
    rng = random.Random(20261125)

    with tempfile.TemporaryDirectory() as tmp:
        tmpdir = Path(tmp)
        for name, build in BUILDERS.items():
            sig = build(rng)
            wav = tmpdir / f"{name}.wav"
            ogg = SOUNDS_DIR / f"{name}.ogg"
            write_wav(wav, sig)
            if args.check:
                print(f"would write {ogg.relative_to(PROJECT)} ({len(sig) / RATE:.2f}s)")
            else:
                subprocess.run(
                    [ffmpeg, "-y", "-loglevel", "error", "-i", str(wav),
                     "-c:a", "libvorbis", "-q:a", "4", str(ogg)],
                    check=True,
                )
                print(f"write   {ogg.relative_to(PROJECT)}  {ogg.stat().st_size} B")
            manifest[name] = {"sounds": [f"silverfishyr:{name}"]}

    text = json.dumps(manifest, indent="\t", ensure_ascii=False) + "\n"
    if args.check:
        print("would write sounds.json")
    else:
        SOUNDS_JSON.write_text(text, encoding="utf-8")
        print(f"write   {SOUNDS_JSON.relative_to(PROJECT)}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
