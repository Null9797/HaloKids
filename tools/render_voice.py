"""Generate HaloKids offline Mandarin clips from the approved synthetic voice reference."""

import argparse
from io import BytesIO
import json
from pathlib import Path
import subprocess
import time
import wave

import mlx.core as mx
from mlx_audio.tts.utils import load_model
import numpy as np

from import_voice import RATE, expected_keys, picture_words, prepare


def chinese_number(number):
    digits = "零一二三四五六七八九"
    if number < 10:
        return digits[number]
    tens, units = divmod(number, 10)
    return (digits[tens] if tens > 1 else "") + "十" + (digits[units] if units else "")


def quantity(number, unit):
    word = "两" if number == 2 else chinese_number(number)
    return word + unit


def voice_lines(project):
    lines = {
        "preview": "这一段还能看十五分钟。时间到啦，让眼睛休息一下吧！",
        "soon": "还剩不到一分钟，准备休息啦。",
        "rest": "时间到啦，让眼睛休息一下吧。",
        "rest-challenge-invite": "也可以点蓝色按钮，答题获得观看时间。",
        "daily": "今天的观看时间用完啦。明天见！",
        "closed": "现在是休息时段，我们待会儿见。",
        "lead-use": "这一段还能看，",
        "lead-day": "今天一共还能看，",
        "lead-wait": "再休息，",
        "span-zero": "零分钟。",
        "span-short": "不到一分钟。",
        "find-stars": "数一数，有几颗星星？",
        "quiz-correct": "答对啦，真棒！",
        "quiz-try": "没关系，我们一起看看正确答案吧。",
    }
    for prefix, unit, count in (("minutes", "分钟", 59), ("hour", "小时", 12),
                                ("pick-number", "颗星星", 5)):
        for number in range(1, count + 1):
            lines[f"{prefix}-{number}"] = quantity(number, unit) + "。"
    script = project / 'app/src/main/java/studio/halohome/halokids/core/Clues.kt'
    import re
    clues = dict(re.findall(r'Picture\.([A-Z]+) to "([^"]+)"', script.read_text(encoding='utf-8')))
    for key, (word, family) in picture_words(project).items():
        lines[f"clue-{key}"] = clues[key.upper()]
        lines[f"count-{key}"] = "看看这里，有几本书？" if key == "book" else f"数一数，{word}有多少？"
        lines[f"find-{key}"] = f"请找出{word}。"
        lines[f"pick-{key}"] = f"这是{word}。"
    for i in range(1, 6):
        lines[f"number-{i}"] = f"数字{chinese_number(i)}。"
    lines.update({
        "same": "找一找，哪一个和上面的图案一样？",
        "different": "看一看，哪一个跟另外两个不一样？",
        "double": "找一找，哪个图案有两个？",
        "next": "看规律，接下来是哪一个？",
        "middle": "看一看，哪一个在中间？",
        "left": "找一找，哪一个在最左边？",
        "right": "找一找，哪一个在最右边？",
        "quiz-correct": "答对啦，真厉害！",
        "quiz-try": "没关系，一起找找正确答案吧。",
    })
    required = expected_keys(project)
    if lines.keys() != required:
        raise ValueError(f"Voice key difference: {sorted(lines.keys() ^ required)}")
    return lines


def pcm_wave(destination, pcm):
    with wave.open(destination, "wb") as file:
        file.setparams((1, 2, RATE, 0, "NONE", "not compressed"))
        file.writeframes(pcm)


def save_result(key, audio, output):
    if not np.isfinite(audio).all() or not RATE * 0.15 < len(audio) < RATE * 10:
        raise ValueError(f"{key}: invalid audio duration or samples")
    source = BytesIO()
    pcm_wave(source, np.rint(np.clip(audio, -1, 1) * 32767).astype("<i2").tobytes())
    cleaned = prepare(source.getvalue(), key)
    wav = output / "wav" / f"{key}.wav"
    pcm_wave(str(wav), cleaned)
    encoded = output / "assets" / f"{key}.new"
    subprocess.run(
        ["/usr/bin/afconvert", "-f", "m4af", "-d", "aac@24000", "-c", "1", "-b", "64000",
         str(wav), str(encoded)],
        check=True,
    )
    encoded.replace(output / "assets" / f"{key}.m4a")
    return len(cleaned) / 2 / RATE


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--project", type=Path, default=Path(__file__).resolve().parents[1])
    parser.add_argument("--model", type=Path, required=True)
    parser.add_argument("--reference", type=Path, required=True)
    parser.add_argument("--reference-transcript", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--batch-size", type=int, default=8)
    parser.add_argument("--seed", type=int, default=504401)
    parser.add_argument("--only", nargs="+")
    args = parser.parse_args()
    if not 1 <= args.batch_size <= 16:
        parser.error("--batch-size must be between 1 and 16")
    lines = voice_lines(args.project)
    for folder in ("wav", "assets"):
        (args.output / folder).mkdir(parents=True, exist_ok=True)
    (args.output / "lines.json").write_text(
        json.dumps(lines, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
    )
    if args.only:
        unknown = set(args.only) - lines.keys()
        if unknown:
            parser.error(f"Unknown asset keys: {sorted(unknown)}")
        keys = set(args.only)
    else:
        keys = {key for key in lines if not (args.output / "assets" / f"{key}.m4a").is_file()}
    if not keys:
        print("All requested keys already exist.", flush=True)
        return

    with wave.open(str(args.reference), "rb") as reference:
        if (reference.getnchannels(), reference.getsampwidth(), reference.getframerate()) != (1, 2, RATE):
            raise ValueError("The reference must be a mono 24 kHz PCM16 WAV.")
        wave_samples = np.frombuffer(reference.readframes(reference.getnframes()), "<i2")
    ref_audio = mx.array(wave_samples.astype(np.float32) / 32768)
    ref_text = args.reference_transcript.read_text(encoding="utf-8").strip()
    if not ref_text:
        raise ValueError("The reference transcript is empty.")
    print(f"Loading the reference-conditioned model for {len(keys)} lines", flush=True)
    model = load_model(args.model)
    work = sorted(keys, key=lambda key: (len(lines[key]), key))
    reviewed = 0
    failures = []
    for index in range(0, len(work), args.batch_size):
        keys = work[index : index + args.batch_size]
        start = time.monotonic()
        mx.random.seed(args.seed + index)
        received = set()
        for result in model.batch_generate(
            texts=[lines[key] for key in keys],
            ref_audio=ref_audio,
            ref_text=ref_text,
            lang_code="chinese",
            max_tokens=128,
            temperature=0.68,
            top_p=0.90,
        ):
            if result.sample_rate != RATE:
                raise ValueError(f"Unexpected output sample rate: {result.sample_rate}")
            key = keys[result.sequence_idx]
            received.add(key)
            try:
                seconds = save_result(key, np.asarray(result.audio, dtype=np.float32).reshape(-1), args.output)
            except ValueError as problem:
                failures.append(str(problem))
            else:
                reviewed += 1
                print(f"{key} · {seconds:.2f}s", flush=True)
        failures.extend(f"{key}: missing generation result" for key in keys if key not in received)
        print(f"{reviewed}/{len(work)} clips produced · batch {time.monotonic() - start:.1f}s", flush=True)
    if failures:
        raise ValueError("\n".join(failures))


if __name__ == "__main__":
    main()
