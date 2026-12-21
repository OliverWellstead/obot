"""Learn from videos: the spoken words and the text on the screen.

Two things are read from a video:

  * the speech, with Whisper (speech to text), which needs the ``faster-whisper``
    or ``openai-whisper`` package and ffmpeg
  * the text on screen, with OCR, which needs ffmpeg and the ``tesseract`` program

The picture itself is not understood. No tool here can see a fight or count a
player's clicks. Speech and on-screen text are what teach the bot and the task
steps, so a video with talking or with text on screen gives the most data.
"""

from __future__ import annotations

import os
import re
import shutil
import subprocess
import tempfile
from dataclasses import dataclass
from pathlib import Path

WHISPER_HINT = (
    "Speech to text needs a Whisper package. Install one:\n"
    "  python3 -m pip install faster-whisper     (recommended, faster)\n"
    "  python3 -m pip install openai-whisper     (needs torch)\n"
    "ffmpeg must be installed too, for example: brew install ffmpeg"
)
FFMPEG_HINT = "ffmpeg is not installed. Install it with: brew install ffmpeg"
OCR_HINT = (
    "Reading text on screen needs the tesseract program:\n"
    "  brew install tesseract\n"
    "Skip this part with --no-screen."
)

_KEEP = re.compile(r"[A-Za-z][A-Za-z0-9 ,.'!?:\-]{2,}")


@dataclass
class VideoOptions:
    """What to read from a video."""

    speech: bool = True
    screen: bool = False
    model: str = "base"
    ocr_every: int = 10
    ocr_limit: int = 60


class VideoError(Exception):
    """A video could not be read. The message says what to install."""


def _which(name: str) -> str | None:
    return shutil.which(name)


def stamp(seconds: float) -> str:
    """Seconds to mm:ss or h:mm:ss, the same shape as subtitle times."""
    total = int(max(0.0, seconds))
    hours, rest = divmod(total, 3600)
    minutes, secs = divmod(rest, 60)
    if hours:
        return f"{hours}:{minutes:02d}:{secs:02d}"
    return f"{minutes:02d}:{secs:02d}"


def _backend():
    """Return ("faster", module) / ("openai", module) / None."""
    try:
        import faster_whisper  # type: ignore

        return "faster", faster_whisper
    except ImportError:
        pass
    try:
        import whisper  # type: ignore

        return "openai", whisper
    except ImportError:
        return None


def transcribe(path: str, source: str, options: VideoOptions, lang: str = "en"):
    """Speech to text. Returns (kind, text, at) tuples."""
    if not Path(path).is_file():
        raise VideoError(f"No such video: {path}")
    backend = _backend()
    if backend is None:
        raise VideoError(WHISPER_HINT)
    kind, module = backend
    rows: list[tuple[str, str, str]] = []
    try:
        if kind == "faster":
            model = module.WhisperModel(options.model, device="auto", compute_type="int8")
            segments, _info = model.transcribe(path, language=lang or None, vad_filter=True)
            for segment in segments:
                text = segment.text.strip()
                if text:
                    rows.append(("speech", text, stamp(segment.start)))
        else:
            model = module.load_model(options.model)
            result = model.transcribe(path, language=lang or None)
            for segment in result.get("segments", []):
                text = str(segment.get("text", "")).strip()
                if text:
                    rows.append(("speech", text, stamp(float(segment.get("start", 0.0)))))
    except Exception as error:  # noqa: BLE001 - keep the CLI usable
        raise VideoError(f"Speech to text failed for {source}: {error}") from error
    if not rows:
        raise VideoError(f"No speech was found in {source}.")
    return rows


def screen_lines(raw_texts: list[str]) -> list[str]:
    """Keep real lines from OCR output and drop repeats and noise."""
    lines: list[str] = []
    seen: set[str] = set()
    for raw in raw_texts:
        for line in raw.splitlines():
            text = re.sub(r"\s+", " ", line).strip(" |_[]{}()<>")
            if len(text) < 3 or not _KEEP.search(text):
                continue
            letters = sum(char.isalpha() for char in text)
            if letters < len(text) * 0.4:
                continue
            key = text.lower()
            if key in seen:
                continue
            seen.add(key)
            lines.append(text)
    return lines


def ocr(path: str, source: str, options: VideoOptions, lang: str = "en") -> list[str]:
    """Text on screen, one frame every few seconds. Returns (kind, text, at) rows."""
    ffmpeg = _which("ffmpeg")
    if ffmpeg is None:
        raise VideoError(FFMPEG_HINT)
    tesseract = _which("tesseract")
    if tesseract is None:
        raise VideoError(OCR_HINT)

    rows: list[tuple[str, str, str]] = []
    with tempfile.TemporaryDirectory(prefix="dataminer-frames-") as tmp:
        command = [
            ffmpeg, "-hide_banner", "-loglevel", "error", "-i", path,
            "-vf", f"fps=1/{max(1, options.ocr_every)}",
            "-frames:v", str(max(1, options.ocr_limit)),
            os.path.join(tmp, "frame_%05d.png"),
        ]
        subprocess.run(command, capture_output=True, text=True)
        frames = sorted(Path(tmp).glob("frame_*.png"))
        if not frames:
            raise VideoError(f"ffmpeg could not read frames from {source}.")

        collected: list[str] = []
        for index, frame in enumerate(frames):
            result = subprocess.run(
                [tesseract, str(frame), "stdout", "-l", lang[:2] or "en", "--psm", "6"],
                capture_output=True, text=True)
            collected.extend(screen_lines([result.stdout]))
            # Rough time of the frame, so every line has a place in the video.
            rows.append(("screen", "", stamp(index * max(1, options.ocr_every))))

    lines = screen_lines(collected)
    if not lines:
        raise VideoError(f"No readable text was found on screen in {source}.")
    return [("screen", line, "") for line in lines]


def load_video(path: str, source: str, options: VideoOptions | None = None,
               lang: str = "en"):
    """Read a video into (kind, text, at) rows, plus a list of notes.

    Raises VideoError when nothing at all could be read.
    """
    options = options or VideoOptions()
    rows: list[tuple[str, str, str]] = []
    notes: list[str] = []

    if options.speech:
        try:
            rows.extend(transcribe(path, source, options, lang))
        except VideoError as error:
            notes.append(str(error))
    if options.screen:
        try:
            rows.extend(ocr(path, source, options, lang))
        except VideoError as error:
            notes.append(str(error))

    if not rows:
        detail = " ".join(notes) if notes else "Nothing was read."
        raise VideoError(f"Nothing could be read from {source}. {detail}")
    rows.sort(key=_row_seconds)
    return rows, notes


_SORT_STAMP = re.compile(r"^(?:(\d+):)?(\d{1,2}):(\d{2})$")


def _row_seconds(row: tuple[str, str, str]) -> float:
    match = _SORT_STAMP.match(row[2] or "")
    if not match:
        return float("inf")
    hours, minutes, secs = match.groups()
    return int(hours or 0) * 3600 + int(minutes) * 60 + int(secs)
