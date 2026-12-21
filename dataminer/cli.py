"""Command line for dataminer."""

from __future__ import annotations

import argparse
import json
import sys
from collections import Counter
from pathlib import Path

from . import profile as profiles
from . import sources
from . import tasks as tasklib
from .extract import Event, extract
from .sources import Unit
from .video import VideoOptions


def _jsonl_line(event: Event) -> str:
    return json.dumps({
        "kind": event.kind,
        "value": round(event.value, 4),
        "source": event.source,
        "at": event.at,
        "avoid": event.avoid,
        "quote": event.quote,
    }, ensure_ascii=False)


def _video_options(args: argparse.Namespace) -> VideoOptions:
    return VideoOptions(
        speech=getattr(args, "speech", True),
        screen=getattr(args, "screen", False),
        model=getattr(args, "whisper_model", "base"),
        ocr_every=getattr(args, "ocr_every", 10),
        ocr_limit=getattr(args, "ocr_limit", 60),
    )


def _list_sources(path: str) -> list[str]:
    """Read source paths and links from a file, one per line."""
    items: list[str] = []
    text = Path(path).read_text(encoding="utf-8", errors="replace")
    for line in text.splitlines():
        item = line.strip()
        if item and not item.startswith("#"):
            items.append(item)
    return items


def _sources_of(args: argparse.Namespace) -> tuple[list[str], int]:
    """Sources from the command line plus every --from list file."""
    items = list(args.sources)
    failures = 0
    for path in args.from_file or []:
        try:
            found = _list_sources(path)
        except OSError as error:
            print(f"skipped list {path}: {error}", file=sys.stderr)
            failures += 1
            continue
        print(f"read {len(found)} sources from {path}")
        items.extend(found)
    return items, failures


def _read_sources(paths: list[str], args: argparse.Namespace) -> tuple[list[Unit], int]:
    units: list[Unit] = []
    failures = 0
    options = _video_options(args)
    for source in paths:
        try:
            loaded = sources.load(source, lang=args.lang, video=options)
        except sources.SourceError as error:
            print(f"skipped {source}: {error}", file=sys.stderr)
            failures += 1
            continue
        print(f"read {len(loaded)} text units from {source}")
        units.extend(loaded)
    return units, failures


def _event_report(events: list[Event], profile: dict[str, object], units: int) -> str:
    counts = Counter(event.kind for event in events if not event.avoid)
    avoided = sum(1 for event in events if event.avoid)
    lines = [
        f"Text units read: {units}",
        f"Events found: {len(events)} ({avoided} advice against, not counted)",
    ]
    for kind, count in sorted(counts.items(), key=lambda item: (-item[1], item[0])):
        lines.append(f"  {kind:14s} {count}")
    lines += [
        "",
        f"Profile {profile['name']!r}:",
        f"  samples          {profile['samples']}",
        f"  strafe left/right {profile['strafe-left']:.2f} / {profile['strafe-right']:.2f}",
        f"  jump rate        {profile['jump-rate']:.2f}",
        f"  sprint rate      {profile['sprint-rate']:.2f}",
        f"  avg distance     {profile['avg-distance']:.2f} blocks",
        f"  avg hit interval {profile['avg-hit-interval']:.1f} ticks",
        f"  hits             {profile['hits']}",
    ]
    if int(profile["samples"]) < 100:
        lines.append("  note             the plugin spec says 100+ samples are useful,"
                     " add more sources")
    return "\n".join(lines)


def _task_report(results: list[tasklib.TaskResult]) -> str:
    lines: list[str] = []
    for result in results:
        lines.append(f"Task {result.task.label} ({result.task.id})")
        lines.append(f"  mentions   {result.mentions}")
        lines.append(f"  confidence {result.confidence:.2f}")
        lines.append(f"  tools      {', '.join(result.tools) if result.tools else '(none found)'}")
        if result.confidence < 0.4:
            lines.append("  note       low confidence, add more videos about this task")
        lines.append("  steps")
        for step in result.steps:
            mark = " (avoid)" if step.avoid else ""
            amount = f" [{step.amount:g} {step.unit}]" if step.amount is not None else ""
            lines.append(f"    {step.order:2d}. {step.action:14s}{mark}{amount} {step.text}")
        lines.append("")
    return "\n".join(lines).rstrip()


def _task_jsonl_line(step: tasklib.Step) -> str:
    return json.dumps({
        "task": step.task,
        "action": step.action,
        "order": step.order,
        "avoid": step.avoid,
        "amount": step.amount,
        "unit": step.unit,
        "text": step.text,
        "source": step.source,
        "at": step.at,
    }, ensure_ascii=False)


def mine(args: argparse.Namespace) -> int:
    paths, list_failures = _sources_of(args)
    if not paths:
        print("No sources to read. Give a file, a link or a --from list.", file=sys.stderr)
        return 1
    units, failures = _read_sources(paths, args)
    failures += list_failures
    if not units:
        print("No text was read, so nothing was mined.", file=sys.stderr)
        return 1

    events = extract(units)
    name = args.name or _default_name(paths[0])
    player_id = args.uuid or profiles.id_for(name)
    profile = profiles.build(name, events)

    found = tasklib.detect(units)
    print()
    print(_event_report(events, profile, len(units)))
    if found:
        print("Tasks in the text: " + ", ".join(
            f"{task_id} ({count})" for task_id, count in found.most_common()))

    if args.jsonl:
        path = Path(args.jsonl)
        path.parent.mkdir(parents=True, exist_ok=True)
        with path.open("w", encoding="utf-8") as handle:
            for event in events:
                handle.write(_jsonl_line(event) + "\n")
        print(f"\nWrote {len(events)} events to {path}")

    if args.merge:
        target = Path(args.merge)
        existing = target.read_text(encoding="utf-8") if target.is_file() else ""
        updated = profiles.merge(existing, player_id, profile)
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_text(updated, encoding="utf-8")
        print(f"Merged profile {player_id} into {target}")
    elif args.data_dir:
        folder = Path(args.data_dir)
        folder.mkdir(parents=True, exist_ok=True)
        target = folder / (profiles.safe_file_name(name) + ".yml")
        target.write_text(profiles.flat_file(name, profile), encoding="utf-8")
        print(f"\nWrote import file {target}")
        print(f"On the server run: /obot data import {target.stem}")
    elif args.out:
        path = Path(args.out)
        path.parent.mkdir(parents=True, exist_ok=True)
        if args.format == "flat":
            path.write_text(profiles.flat_file(name, profile), encoding="utf-8")
            print(f"\nWrote import file to {path}")
        else:
            path.write_text(profiles.learned_file([(player_id, profile)]), encoding="utf-8")
            print(f"\nWrote learned.yml to {path}")

    if args.json:
        print()
        print(json.dumps({"uuid": player_id, "profile": profile}, indent=2))

    return 0 if failures == 0 else 2


def learn(args: argparse.Namespace) -> int:
    paths, list_failures = _sources_of(args)
    if not paths:
        print("No sources to read. Give a file, a link or a --from list.", file=sys.stderr)
        return 1
    units, failures = _read_sources(paths, args)
    failures += list_failures
    if not units:
        print("No text was read, so nothing was learned.", file=sys.stderr)
        return 1

    try:
        results = tasklib.learn(units, args.task)
    except ValueError as error:
        print(str(error), file=sys.stderr)
        return 1

    if not results:
        print("\nNo task was found in this text.", file=sys.stderr)
        print("Tasks this tool knows: " + ", ".join(tasklib.TASK_BY_ID), file=sys.stderr)
        return 1

    print()
    print(_task_report(results))

    if args.jsonl:
        path = Path(args.jsonl)
        path.parent.mkdir(parents=True, exist_ok=True)
        with path.open("w", encoding="utf-8") as handle:
            for result in results:
                for step in result.steps:
                    handle.write(_task_jsonl_line(step) + "\n")
        print(f"\nWrote steps to {path}")

    if args.merge:
        path = Path(args.merge)
        existing = path.read_text(encoding="utf-8") if path.is_file() else ""
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(tasklib.merge_plan(existing, results), encoding="utf-8")
        print(f"\nMerged {len(results)} task(s) into {path}")
    elif args.out:
        path = Path(args.out)
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(tasklib.to_yaml(results), encoding="utf-8")
        print(f"\nWrote task data to {path}")

    if args.json:
        print()
        print(json.dumps([
            {
                "task": result.task.id,
                "label": result.task.label,
                "mentions": result.mentions,
                "confidence": result.confidence,
                "tools": result.tools,
                "steps": [
                    {"order": step.order, "action": step.action, "avoid": step.avoid,
                     "amount": step.amount, "unit": step.unit, "text": step.text,
                     "source": step.source, "at": step.at}
                    for step in result.steps
                ],
            }
            for result in results
        ], indent=2))

    return 0 if failures == 0 else 2


def _default_name(source: str) -> str:
    stem = Path(source).stem if not sources._is_url(source) else "mined"
    clean = "".join(char if char.isalnum() or char in "-_" else "_" for char in stem)
    return f"Mined_{clean[:20]}"


def _add_source_args(parser: argparse.ArgumentParser) -> None:
    parser.add_argument("--from", dest="from_file", action="append", metavar="FILE",
                        help="read source paths and links from a file, one per line "
                             "(# starts a comment); use it more than once")


def _add_video_args(parser: argparse.ArgumentParser) -> None:
    parser.add_argument("--speech", action=argparse.BooleanOptionalAction, default=True,
                        help="read the speech of a video with Whisper (default: on)")
    parser.add_argument("--screen", action=argparse.BooleanOptionalAction, default=False,
                        help="read text on screen with OCR (default: off, needs tesseract)")
    parser.add_argument("--whisper-model", default="base",
                        help="Whisper model: tiny, base, small, medium, large (default: base)")
    parser.add_argument("--ocr-every", type=int, default=10, metavar="SECONDS",
                        help="one screen frame every N seconds (default: 10)")
    parser.add_argument("--ocr-limit", type=int, default=60, metavar="N",
                        help="most frames to read per video (default: 60)")
    parser.add_argument("--lang", default="en",
                        help="language for subtitles and speech (default: en)")


def build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(
        prog="dataminer",
        description="Mine Minecraft text and videos into training data for the "
                    "Obot plugin and into task plans.",
    )
    sub = parser.add_subparsers(dest="command", required=True)

    mine_parser = sub.add_parser("mine", help="mine player behaviour into a profile")
    mine_parser.add_argument("sources", nargs="*",
                             help="files, videos, web links or YouTube links")
    mine_parser.add_argument("-n", "--name", help="profile name (default: from the first source)")
    mine_parser.add_argument("--uuid", help="player UUID to train (default: stable id from the name)")
    mine_parser.add_argument("-o", "--out", default="mined-learned.yml",
                             help="write a new learned.yml here (default: mined-learned.yml)")
    mine_parser.add_argument("--format", choices=("learned", "flat"), default="learned",
                             help="shape of -o output: learned.yml (default) or flat import file")
    mine_parser.add_argument("--data-dir", metavar="DIR",
                             help="write <name>.yml for /obot data import, for example "
                                  "plugins/Obot/data")
    mine_parser.add_argument("--merge", metavar="LEARNED_YML",
                             help="add or replace the profile inside an existing learned.yml")
    mine_parser.add_argument("--jsonl", metavar="FILE",
                             help="write every event as one JSON line")
    mine_parser.add_argument("--json", action="store_true", help="print the profile as JSON")
    _add_source_args(mine_parser)
    _add_video_args(mine_parser)
    mine_parser.set_defaults(func=mine)

    learn_parser = sub.add_parser("learn", help="learn a task, for example farming")
    learn_parser.add_argument("sources", nargs="*",
                              help="files, videos, web links or YouTube links")
    learn_parser.add_argument("--task", help="only this task, for example farming")
    learn_parser.add_argument("-o", "--out", default="tasks.yml",
                              help="write the task plan here (default: tasks.yml)")
    learn_parser.add_argument("--merge", metavar="TASKS_YML",
                              help="add or replace the learned tasks in an existing plan, "
                                   "so several videos build one plan")
    learn_parser.add_argument("--jsonl", metavar="FILE",
                              help="write every learned step as one JSON line")
    learn_parser.add_argument("--json", action="store_true", help="print the result as JSON")
    _add_source_args(learn_parser)
    _add_video_args(learn_parser)
    learn_parser.set_defaults(func=learn)
    return parser


def main(argv: list[str] | None = None) -> int:
    parser = build_parser()
    args = parser.parse_args(argv)
    return args.func(args)
