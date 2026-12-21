"""Load Minecraft content from files, videos, web pages and YouTube links.

A source is one of:

  * a local text file: .vtt .srt .txt .log .json .jsonl .md
  * a local video file: .mp4 .mkv .webm .mov .m4v .avi .ts
  * an http(s) link to a web page
  * a YouTube link (captions, or speech to text with --speech)

Every source becomes a list of Unit objects: plain text plus where it came from.
"""

from __future__ import annotations

import glob
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
import urllib.error
import urllib.parse
import urllib.request
from dataclasses import dataclass
from html.parser import HTMLParser
from pathlib import Path

from .video import VideoOptions

USER_AGENT = "dataminer/1.0 (local Minecraft training data tool)"
YOUTUBE_HOSTS = ("youtube.com", "youtu.be")
VIDEO_SUFFIXES = (".mp4", ".mkv", ".webm", ".mov", ".m4v", ".avi", ".ts")
CAPTION_SUFFIXES = (".vtt", ".srt")


class SourceError(Exception):
    """A source could not be read. The message says what to do."""


@dataclass
class Unit:
    """One piece of text and where it came from."""

    text: str
    source: str
    at: str = ""
    kind: str = "text"


# --- subtitles (.vtt and .srt) -------------------------------------------

_CUE_TIME = re.compile(r"\d{1,2}:\d{2}(?::\d{2})?[.,]\d{1,3}\s*-->")
_TAG = re.compile(r"<[^>]{0,120}>")
_NOISE = re.compile(r"^\[(?:music|applause|laughter|silence)\]$", re.I)
_WORD = re.compile(r"[a-z0-9']+")


def _is_repeat(previous: str, current: str) -> bool:
    """True when a caption only repeats the end of the caption before it.

    Auto captions on YouTube scroll the same words over several cues.
    """
    if not previous:
        return False
    before = previous.lower()
    now = current.lower()
    if now in before:
        return True
    before_words = _WORD.findall(before)
    now_words = _WORD.findall(now)
    for size in (4, 3):
        if len(before_words) >= size and len(now_words) >= size:
            if before_words[-size:] == now_words[:size]:
                return True
    return False


def _clean_caption(line: str) -> str:
    text = _TAG.sub(" ", line)
    text = text.replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
    text = text.replace("&nbsp;", " ").replace("&#39;", "'").replace("&quot;", '"')
    text = re.sub(r"\s+", " ", text).strip()
    if not text or _NOISE.match(text):
        return ""
    return text


def _caption_units(path: Path, label: str | None = None) -> list[Unit]:
    """Read a WebVTT or SRT file.

    YouTube auto captions repeat the same line in many cues, so a line that
    was already seen, or that repeats the line before it, is skipped.
    """
    source = label or str(path)
    units: list[Unit] = []
    seen: set[str] = set()
    at = ""
    previous = ""
    for raw in path.read_text(encoding="utf-8", errors="replace").splitlines():
        line = raw.strip()
        if not line or line == "WEBVTT":
            continue
        if line.startswith(("NOTE", "Kind:", "Language:", "STYLE", "REGION")):
            continue
        if _CUE_TIME.search(line):
            at = line.split("-->")[0].strip()
            continue
        if re.fullmatch(r"\d+", line):
            continue
        text = _clean_caption(line)
        if not text or text in seen or _is_repeat(previous, text):
            continue
        seen.add(text)
        previous = text
        units.append(Unit(text, source, at, "caption"))
    return units


# --- plain text, logs ----------------------------------------------------

_LOG_PREFIX = re.compile(r"^\[[^\]]{0,40}\]\s*(?:\[[^\]]{0,60}\]:?\s*)?")
_CHAT = re.compile(r"^<([^>]{1,32})>\s*(.*)$")
_DISCORD = re.compile(r"^([A-Za-z0-9_.\- ]{1,32}):\s+(.*)$")


def _text_units(path: Path) -> list[Unit]:
    source = str(path)
    units: list[Unit] = []
    for raw in path.read_text(encoding="utf-8", errors="replace").splitlines():
        line = raw.strip()
        if not line:
            continue
        line = _LOG_PREFIX.sub("", line)
        chat = _CHAT.match(line)
        if chat:
            line = chat.group(2).strip()
        else:
            talk = _DISCORD.match(line)
            if talk:
                line = talk.group(2).strip()
        if line:
            units.append(Unit(line, source))
    return units


# --- JSON and JSONL ------------------------------------------------------

_TEXT_KEYS = (
    "text", "body", "content", "selftext", "message", "comment",
    "title", "description", "transcript", "caption", "line",
)


def _json_units(path: Path) -> list[Unit]:
    source = str(path)
    raw = path.read_text(encoding="utf-8", errors="replace")
    if path.suffix.lower() == ".jsonl":
        nodes: list[object] = []
        for line in raw.splitlines():
            line = line.strip()
            if not line:
                continue
            try:
                nodes.append(json.loads(line))
            except json.JSONDecodeError:
                continue
    else:
        try:
            nodes = [json.loads(raw)]
        except json.JSONDecodeError as error:
            raise SourceError(f"{path} is not valid JSON: {error}") from error

    units: list[Unit] = []

    def walk(node: object) -> None:
        if isinstance(node, str):
            text = node.strip()
            if text:
                units.append(Unit(text, source))
            return
        if isinstance(node, list):
            for item in node:
                walk(item)
            return
        if isinstance(node, dict):
            picked = False
            for key in _TEXT_KEYS:
                value = node.get(key)
                if isinstance(value, str) and value.strip():
                    units.append(Unit(value.strip(), source))
                    picked = True
            if not picked:
                for value in node.values():
                    if isinstance(value, (list, dict)):
                        walk(value)

    for node in nodes:
        walk(node)
    return units


# --- web pages -----------------------------------------------------------

class _PageText(HTMLParser):
    SKIP = {"script", "style", "noscript", "svg", "head"}

    def __init__(self) -> None:
        super().__init__(convert_charrefs=True)
        self.parts: list[str] = []
        self._skip = 0

    def handle_starttag(self, tag: str, attrs) -> None:
        if tag in self.SKIP:
            self._skip += 1
        if tag in ("p", "div", "br", "li", "h1", "h2", "h3", "tr"):
            self.parts.append("\n")

    def handle_endtag(self, tag: str) -> None:
        if tag in self.SKIP and self._skip > 0:
            self._skip -= 1
        if tag in ("p", "div", "li", "h1", "h2", "h3", "tr"):
            self.parts.append("\n")

    def handle_data(self, data: str) -> None:
        if self._skip == 0:
            self.parts.append(data)

    def text(self) -> str:
        return "".join(self.parts)


def _web_units(url: str) -> list[Unit]:
    request = urllib.request.Request(url, headers={"User-Agent": USER_AGENT})
    try:
        with urllib.request.urlopen(request, timeout=30) as response:
            charset = response.headers.get_content_charset() or "utf-8"
            raw = response.read().decode(charset, errors="replace")
    except (urllib.error.URLError, TimeoutError) as error:
        raise SourceError(f"Could not open {url}: {error}") from error

    parser = _PageText()
    parser.feed(raw)
    units: list[Unit] = []
    for line in parser.text().splitlines():
        text = re.sub(r"\s+", " ", line).strip()
        if len(text) > 2:
            units.append(Unit(text, url))
    if not units:
        raise SourceError(f"{url} had no readable text.")
    return units


# --- video files ---------------------------------------------------------

def _video_units(path: Path, options: VideoOptions | None, lang: str) -> list[Unit]:
    from . import video as video_reader

    chosen = options or VideoOptions()
    try:
        rows, notes = video_reader.load_video(str(path), str(path), chosen, lang)
    except video_reader.VideoError as error:
        raise SourceError(str(error)) from error
    for note in notes:
        print(f"note: {note}", file=sys.stderr)
    return [Unit(text, str(path), at, kind) for kind, text, at in rows]


# --- YouTube -------------------------------------------------------------

def _is_url(source: str) -> bool:
    return source.startswith(("http://", "https://"))


def is_youtube(source: str) -> bool:
    host = urllib.parse.urlparse(source).netloc.lower()
    return any(name in host for name in YOUTUBE_HOSTS)


def _ytdlp() -> str:
    exe = shutil.which("yt-dlp")
    if exe is None:
        raise SourceError(
            "Video links need yt-dlp. Install it with:\n"
            "  python3 -m pip install yt-dlp\n"
            "You can also save the video or the subtitles and pass the file."
        )
    return exe


def _ytdlp_captions(url: str, lang: str) -> list[Unit]:
    """Subtitles plus title, description and tags."""
    exe = _ytdlp()
    units: list[Unit] = []
    with tempfile.TemporaryDirectory(prefix="dataminer-") as tmp:
        command = [
            exe, "--skip-download",
            "--write-subs", "--write-auto-subs",
            "--sub-langs", f"{lang}.*,{lang}",
            "--sub-format", "vtt",
            "--write-info-json",
            "--no-warnings", "--ignore-errors", "--retries", "2",
            "-o", os.path.join(tmp, "%(id)s.%(ext)s"),
            url,
        ]
        done = subprocess.run(command, capture_output=True, text=True)
        for caption in sorted(glob.glob(os.path.join(tmp, "*.vtt"))):
            units.extend(_caption_units(Path(caption), label=url))
        for info_path in sorted(glob.glob(os.path.join(tmp, "*.info.json"))):
            try:
                info = json.loads(Path(info_path).read_text(encoding="utf-8"))
            except (OSError, json.JSONDecodeError):
                continue
            for key in ("title", "description"):
                value = info.get(key)
                if isinstance(value, str):
                    for line in value.splitlines():
                        if line.strip():
                            units.append(Unit(line.strip(), url))
            for tag in info.get("tags") or []:
                if isinstance(tag, str) and tag.strip():
                    units.append(Unit(tag.strip(), url))
        if not units:
            hint = ""
            if done.returncode != 0 and done.stderr:
                hint = " yt-dlp said: " + done.stderr.strip().splitlines()[-1]
            raise SourceError(f"No subtitles or text were found for {url}.{hint}")
    return units


def _ytdlp_download(url: str, folder: str, audio_only: bool) -> str:
    """Download the video or only its audio, and return the file path."""
    exe = _ytdlp()
    command = [exe, "--no-warnings", "--retries", "2", "--no-playlist"]
    if audio_only:
        command += ["-f", "bestaudio/best"]
    command += ["-o", os.path.join(folder, "video.%(ext)s"), url]
    done = subprocess.run(command, capture_output=True, text=True)
    files = [path for path in sorted(glob.glob(os.path.join(folder, "video.*")))
             if not path.endswith((".json", ".vtt", ".part"))]
    if not files:
        hint = ""
        if done.stderr:
            hint = " yt-dlp said: " + done.stderr.strip().splitlines()[-1]
        raise SourceError(f"Could not download {url}.{hint}")
    return files[0]


def _youtube_units(url: str, lang: str, options: VideoOptions | None) -> list[Unit]:
    chosen = options or VideoOptions()
    if chosen.screen:
        # Text on screen needs the picture, not only the sound.
        with tempfile.TemporaryDirectory(prefix="dataminer-") as tmp:
            path = _ytdlp_download(url, tmp, audio_only=False)
            units = _video_units(Path(path), chosen, lang)
            for unit in units:
                unit.source = url
            return units

    try:
        return _ytdlp_captions(url, lang)
    except SourceError as caption_error:
        if not chosen.speech:
            raise
        print(f"note: no captions, reading the speech instead ({caption_error})",
              file=sys.stderr)

    with tempfile.TemporaryDirectory(prefix="dataminer-") as tmp:
        path = _ytdlp_download(url, tmp, audio_only=True)
        units = _video_units(Path(path), chosen, lang)
        for unit in units:
            unit.source = url
        return units


# --- public API ----------------------------------------------------------

def load(source: str, lang: str = "en", video: VideoOptions | None = None) -> list[Unit]:
    """Read one source into text units. Raises SourceError when it fails."""
    if _is_url(source):
        if is_youtube(source):
            return _youtube_units(source, lang, video)
        return _web_units(source)

    path = Path(source)
    if not path.is_file():
        raise SourceError(f"No such file: {source}")

    suffix = path.suffix.lower()
    if suffix in CAPTION_SUFFIXES:
        return _caption_units(path)
    if suffix in VIDEO_SUFFIXES:
        return _video_units(path, video, lang)
    if suffix in (".json", ".jsonl"):
        return _json_units(path)
    return _text_units(path)
