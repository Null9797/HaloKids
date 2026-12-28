"""Prepare HaloKids offline AAC assets from individually named 24 kHz PCM recordings on macOS."""
import argparse
import io
from pathlib import Path
import re
import subprocess
from tempfile import TemporaryDirectory
import wave
from zipfile import ZipFile

import numpy as np


RATE = 24000
ROOT = Path(__file__).resolve().parents[1]


def picture_words(root=ROOT):
    bank = root / 'app/src/main/java/studio/halohome/halokids/core/PictureBank.kt'
    pictures = {
        key: (word, family)
        for key, word, family in re.findall(
            r'^\s*[A-Z]+\("([a-z]+)", "([^"]+)", "[^"]+", "([a-z]+)"\)',
            bank.read_text(encoding='utf-8'),
            re.M,
        )
    }
    if not pictures:
        raise ValueError('No picture quiz IDs found')
    return pictures


def expected_keys(root=ROOT):
    pictures = picture_words(root)
    keys = {'preview', 'soon', 'rest', 'daily', 'closed', 'find-stars', 'quiz-correct', 'quiz-try',
            'lead-use', 'lead-day', 'lead-wait', 'span-zero', 'span-short',
            'rest-challenge-invite'}
    keys.update(f'{action}-{key}' for key in pictures for action in ('pick', 'find'))
    keys.update(f'pick-number-{n}' for n in range(1, 6))
    keys.update(f'hour-{n}' for n in range(1, 13))
    keys.update(f'minutes-{n}' for n in range(1, 60))
    keys.update(f'{kind}-{key}' for key in pictures for kind in ('clue', 'count'))
    keys.update(f'number-{i}' for i in range(1, 6))
    keys.update(('same', 'different', 'double', 'next', 'middle', 'left', 'right'))
    return keys


def master_pcm(pcm):
    samples = np.frombuffer(pcm, '<i2').astype(float) / 32768
    amplified = samples * 10 ** (3 / 20.0)
    knee, ceiling = 0.73, 0.89
    magnitude = np.abs(amplified)
    limited = knee + (ceiling - knee) * np.tanh((magnitude - knee) / (ceiling - knee))
    shaped = np.copysign(np.where(magnitude <= knee, magnitude, limited), amplified)
    return np.round(shaped * 32767).astype('<i2').tobytes()


def prepare(data, key):
    with wave.open(io.BytesIO(data)) as source:
        if (source.getnchannels(), source.getsampwidth(), source.getframerate()) != (1, 2, RATE):
            raise ValueError(f'Expected mono 24 kHz PCM16 for {key}')
        samples = np.frombuffer(source.readframes(source.getnframes()), '<i2').astype(float) / 32768
    window = RATE // 100
    blocks = samples[:len(samples) // window * window].reshape(-1, window)
    energy = np.sqrt(np.mean(blocks ** 2, axis=1))
    audible = np.flatnonzero(energy > 0.002)
    if len(audible) < 8:
        raise ValueError(f'Empty or silent recording: {key}')
    active = energy[energy > energy.max() * 0.08]
    gain = np.clip(0.20 / np.sqrt(np.mean(active ** 2)), 0.75, 1.35)
    gain = min(gain, 0.94 / np.abs(samples).max())
    # Leave room around unvoiced consonants. Shorter tails join durations without a sentence pause.
    time_part = key.startswith(('lead-', 'hour-', 'span-', 'minutes-'))
    start = max(0, (audible[0] - 5) * window)
    end = min(len(samples), (audible[-1] + (5 if time_part else 10) + 1) * window)
    clip = samples[start:end] * gain
    fade = np.linspace(0, 1, RATE // 500)
    clip[:len(fade)] *= fade
    clip[-len(fade):] *= fade[::-1]
    return master_pcm(np.round(clip * 32767).astype('<i2').tobytes())


def convert(archive, output):
    required = expected_keys()
    output.mkdir(parents=True, exist_ok=True)
    if any(output.iterdir()):
        raise ValueError('Choose a new or empty output directory')
    with ZipFile(archive) as source, TemporaryDirectory(dir=output.parent) as tmp:
        working = Path(tmp)
        names = {}
        for entry in source.infolist():
            path = Path(entry.filename)
            if path.suffix.lower() != '.wav' or '__MACOSX' in path.parts or path.name.startswith('.'):
                continue
            key = path.stem
            if key in names or key not in required or entry.file_size > 12_000_000:
                raise ValueError(f'Unexpected input: {key}')
            names[key] = entry
        if set(names) != required:
            raise ValueError(f'Missing voice assets: {sorted(required - set(names))}')
        pcm_path = working / 'source.wav'
        for key, entry in sorted(names.items()):
            pcm = prepare(source.read(entry), key)
            with wave.open(str(pcm_path), 'wb') as file:
                file.setparams((1, 2, RATE, 0, 'NONE', 'not compressed'))
                file.writeframes(pcm)
            dest = working / (key + '.m4a')
            subprocess.run(['afconvert', '-f', 'm4af', '-d', 'aac@24000', '-c', '1', '-b', '64000',
                            str(pcm_path), str(dest)], check=True, capture_output=True)
        for key in sorted(required):
            filename = key + '.m4a'
            (working / filename).rename(output / filename)
    print(f'Prepared {len(required)} offline clips in {output}')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('archive', type=Path)
    parser.add_argument('output', type=Path)
    args = parser.parse_args()
    convert(args.archive, args.output)
