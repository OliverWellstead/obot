"""Find behaviour in plain text.

The input is text (a video transcript, a chat log, a wiki page). The output is
a list of Event objects. One event is one thing a player did, found by keyword.
When the sentence has a number ("3 blocks", "10 cps") that number goes into the
event value.

Advice against something ("do not jump", "never strafe") is marked with
avoid=True, so it does not change the learned rates.
"""

from __future__ import annotations

import re
from dataclasses import dataclass

from .sources import Unit

# Movement and attacks.
STRAFE = re.compile(r"\b(straf\w*|side[- ]?step\w*|a[- ]?d\s*straf\w*|circle\s*straf\w*)\b", re.I)
JUMP = re.compile(r"\b(jump\w*|b[- ]?hop\w*|crit(?:ical)?s?|jump[- ]?reset\w*)\b", re.I)
SPRINT = re.compile(r"\b(sprint\w*|w[- ]?tap\w*|s[- ]?tap\w*|sprint[- ]?reset\w*)\b", re.I)
HIT = re.compile(r"\b(hit\w*|attack\w*|combo\w*|swing\w*)\b", re.I)

# Numbers.
CPS = re.compile(r"(\d+(?:\.\d+)?)\s*(?:cps|clicks?\s+per\s+second)", re.I)
TICKS = re.compile(r"every\s+(\d+)\s+ticks?", re.I)
BLOCKS = re.compile(r"(\d+(?:\.\d+)?)\s*(?:blocks?|b)\b", re.I)
DISTANCE_WORDS = re.compile(
    r"\b(reach|distance|spacing|apart|blocks?\s+away|close\s+range|far\s+away|gap)\b", re.I)

LEFT = re.compile(r"\bleft\b", re.I)
RIGHT = re.compile(r"\bright\b", re.I)

# Advice that says "do this" by saying what not to forget.
FORGET = re.compile(r"\b(?:do\s+not|don'?t|never)\s+forget\b", re.I)
NEGATION = re.compile(r"\b(not|never|avoid|don'?t|do not|without|stop)\b", re.I)

# Gear and special actions.
KINDS = {
    "shield": re.compile(r"\b(shield\w*|block[- ]?hit\w*|blocking)\b", re.I),
    "totem": re.compile(r"\b(totems?|undying|totem[- ]?pop\w*)\b", re.I),
    "potion": re.compile(r"\b(potions?|heals?|healing|healed|golden\s+apples?|gapples?|soup)\b", re.I),
    "ranged": re.compile(r"\b(bows?|arrow\w*|shoot\w*|crossbow)\b", re.I),
    "crystal": re.compile(r"\b(crystals?|end\s+crystal\w*)\b", re.I),
    "mace": re.compile(r"\b(maces?|slam\w*)\b", re.I),
    "pearl": re.compile(r"\b(pearls?)\b", re.I),
}

QUOTE_LIMIT = 160
WINDOW = 28


@dataclass
class Event:
    """One thing a player did, as found in the text."""

    kind: str
    value: float
    source: str
    at: str
    quote: str
    avoid: bool = False


def is_negated(text: str, position: int) -> bool:
    """True when the words just before position say "do not" or "never"."""
    window = text[max(0, position - WINDOW):position]
    if FORGET.search(window):
        return False
    return bool(NEGATION.search(window))


def _interval(text: str) -> tuple[float | None, int]:
    """Ticks between two hits, from "10 cps" or "every 8 ticks"."""
    match = CPS.search(text)
    if match:
        cps = float(match.group(1))
        if 1.0 <= cps <= 30.0:
            return 20.0 / cps, match.start()
    match = TICKS.search(text)
    if match:
        ticks = float(match.group(1))
        if 1.0 <= ticks <= 100.0:
            return ticks, match.start()
    return None, 0


def _events_in(unit: Unit) -> list[Event]:
    text = unit.text
    found: list[tuple[str, float, bool]] = []

    interval, position = _interval(text)
    if interval is not None:
        found.append(("hit_interval", interval, is_negated(text, position)))

    match = STRAFE.search(text)
    if match:
        avoid = is_negated(text, match.start())
        side_left = bool(LEFT.search(text))
        side_right = bool(RIGHT.search(text))
        if side_left and not side_right:
            found.append(("strafe_left", 1.0, avoid))
        elif side_right and not side_left:
            found.append(("strafe_right", 1.0, avoid))
        else:
            # No clear side: keep it neutral, the profile splits it evenly.
            found.append(("strafe", 1.0, avoid))

    match = JUMP.search(text)
    if match:
        found.append(("jump", 1.0, is_negated(text, match.start())))
    match = SPRINT.search(text)
    if match:
        found.append(("sprint", 1.0, is_negated(text, match.start())))
    match = HIT.search(text)
    if match and interval is None:
        found.append(("hit", 1.0, is_negated(text, match.start())))

    for kind, pattern in KINDS.items():
        hit = pattern.search(text)
        if hit:
            found.append((kind, 1.0, is_negated(text, hit.start())))

    if DISTANCE_WORDS.search(text):
        for match in BLOCKS.finditer(text):
            blocks = float(match.group(1))
            if 1.0 <= blocks <= 8.0:
                found.append(("distance", blocks, is_negated(text, match.start())))
                break

    if not found:
        return []
    quote = text if len(text) <= QUOTE_LIMIT else text[: QUOTE_LIMIT - 3] + "..."
    return [Event(kind, value, unit.source, unit.at, quote, avoid)
            for kind, value, avoid in found]


def extract(units: list[Unit]) -> list[Event]:
    """Turn text units into events. Lines without a keyword give nothing."""
    events: list[Event] = []
    for unit in units:
        events.extend(_events_in(unit))
    return events
