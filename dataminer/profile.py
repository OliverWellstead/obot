"""Turn events into a profile that the Obot plugin can read.

Obot keeps one profile per player in plugins/Obot/learned.yml. The keys and
their meaning come from obot/src/main/java/dev/obot/pvpbot/Learner.java:

    name              player name shown in /obot stats
    duels             finished duels
    wins / losses     results of those duels
    samples           how many movement samples were seen
    strafe-left       share of strafes to the left (0.0 - 1.0)
    strafe-right      share of strafes to the right (0.0 - 1.0)
    jump-rate         share of samples with a jump (0.0 - 1.0)
    sprint-rate       share of samples with sprint (0.0 - 1.0)
    avg-distance      blocks the player likes between them and the bot
    avg-hit-interval  ticks between two hits (20 ticks = 1 second)
    hits              hits counted

Mined data is an estimate from words, not from ticks, so the numbers are
rounded to four decimals and clamped to a range the plugin can use.
"""

from __future__ import annotations

import re
import uuid
from collections import Counter

from .extract import Event

ORDER = (
    "name", "duels", "wins", "losses", "samples",
    "strafe-left", "strafe-right", "jump-rate", "sprint-rate",
    "avg-distance", "avg-hit-interval", "hits",
)

# A fixed namespace keeps the same profile id for the same name.
NAMESPACE = uuid.UUID("8f0c1b52-4a2e-4f5c-9b1d-6c3a0e5b7d21")


def id_for(name: str) -> str:
    """Stable UUID for a mined profile, so a re-run updates the same entry."""
    return str(uuid.uuid5(NAMESPACE, name))


def _clamp(value: float, low: float, high: float) -> float:
    return max(low, min(high, value))


def _mean(values: list[float], default: float) -> float:
    return sum(values) / len(values) if values else default


def build(name: str, events: list[Event]) -> dict[str, object]:
    """Aggregate events into one profile dictionary.

    Events marked avoid are advice against something, so they are left out.
    """
    events = [event for event in events if not event.avoid]
    counts = Counter(event.kind for event in events)

    left = counts["strafe_left"] + 0.5 * counts["strafe"]
    right = counts["strafe_right"] + 0.5 * counts["strafe"]
    strafe_total = left + right
    if strafe_total > 0:
        strafe_left = left / strafe_total
        strafe_right = right / strafe_total
    else:
        strafe_left = 0.5
        strafe_right = 0.5

    actions = strafe_total + counts["jump"] + counts["sprint"]
    jump_rate = 0.0 if actions == 0 else min(1.0, counts["jump"] / actions)
    sprint_rate = 0.0 if actions == 0 else min(1.0, counts["sprint"] / actions)

    distances = [e.value for e in events if e.kind == "distance"]
    intervals = [e.value for e in events if e.kind == "hit_interval"]
    avg_distance = _clamp(_mean(distances, 3.0), 1.0, 8.0)
    avg_interval = _clamp(_mean(intervals, 20.0), 5.0, 40.0)

    samples = int(round(strafe_total + counts["jump"] + counts["sprint"] + counts["hit"]))

    return {
        "name": name,
        "duels": 0,
        "wins": 0,
        "losses": 0,
        "samples": samples,
        "strafe-left": round(strafe_left, 4),
        "strafe-right": round(strafe_right, 4),
        "jump-rate": round(jump_rate, 4),
        "sprint-rate": round(sprint_rate, 4),
        "avg-distance": round(avg_distance, 4),
        "avg-hit-interval": round(avg_interval, 4),
        "hits": counts["hit"],
    }


def _scalar(value: object) -> str:
    if isinstance(value, str):
        return "'" + value.replace("'", "''") + "'"
    if isinstance(value, int):
        return str(value)
    return f"{float(value):.4f}"


def learned_block(player_id: str, profile: dict[str, object]) -> str:
    """One profile as YAML lines, indented under profiles: the plugin style."""
    lines = [f"  {player_id}:"]
    for key in ORDER:
        lines.append(f"    {key}: {_scalar(profile[key])}")
    return "\n".join(lines) + "\n"


def flat_file(name: str, profile: dict[str, object]) -> str:
    """One profile as a flat file for /obot data import.

    The plugin reads this shape from plugins/Obot/data/<name>.yml. See
    obot/DATA-FORMAT.md.
    """
    lines = [
        f"# dataminer profile {name!r} for /obot data import.",
        "# Put this file in plugins/Obot/data/<name>.yml, then run:",
        "#   /obot data import <name>",
    ]
    for key in ORDER:
        lines.append(f"{key}: {_scalar(profile[key])}")
    return "\n".join(lines) + "\n"


def safe_file_name(name: str) -> str:
    """File name the plugin can read, without spaces or slashes."""
    clean = "".join(char if (char.isalnum() or char in "-_.") else "_" for char in name)
    return clean.strip("_.") or "mined"


def learned_file(entries: list[tuple[str, dict[str, object]]]) -> str:
    """A full learned.yml with a header comment."""
    body = "".join(learned_block(player_id, profile) for player_id, profile in entries)
    return (
        "# Written by dataminer. Put these entries under profiles: in\n"
        "# plugins/Obot/learned.yml, then run /obot reload.\n"
        "profiles:\n" + body
    )


_PROFILE_KEY = re.compile(r"^  (\S+):\s*$")


def upsert(existing: str, player_id: str, profile: dict[str, object]) -> str:
    """Add or replace one profile in an existing learned.yml text."""
    block = learned_block(player_id, profile)
    lines = existing.splitlines()
    if not any(line.strip() == "profiles:" for line in lines):
        if lines and lines[-1].strip():
            lines.append("")
        lines.append("profiles:")
        lines.append(block.rstrip("\n"))
        return "\n".join(lines) + "\n"

    start = next(i for i, line in enumerate(lines) if line.strip() == "profiles:")
    replace_from = None
    replace_to = len(lines)
    for index in range(start + 1, len(lines)):
        match = _PROFILE_KEY.match(lines[index])
        if not match:
            continue
        if match.group(1) == player_id:
            replace_from = index
            for after in range(index + 1, len(lines)):
                if _PROFILE_KEY.match(lines[after]) or (
                        lines[after].strip() and not lines[after].startswith("    ")):
                    replace_to = after
                    break
            else:
                replace_to = len(lines)
            break

    block_lines = block.rstrip("\n").splitlines()
    if replace_from is None:
        if start + 1 < len(lines) and lines[start + 1].strip() == "":
            start += 1
        new_lines = lines[:start + 1] + block_lines + lines[start + 1:]
    else:
        new_lines = lines[:replace_from] + block_lines + lines[replace_to:]
    return "\n".join(new_lines).rstrip("\n") + "\n"


def merge(existing: str, player_id: str, profile: dict[str, object]) -> str:
    """Readable alias for upsert."""
    return upsert(existing, player_id, profile)
