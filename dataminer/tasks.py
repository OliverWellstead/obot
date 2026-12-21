"""Identify Minecraft tasks in text and learn the steps of each task.

A task is a job a player does, for example farming. Each task knows:

  * words that name it, used to find it in text
  * the tools or items it needs
  * the actions it is made of, each with its own words

From text the tool builds an ordered list of steps. Order comes from words like
"first", "then" and "finally", and from the order the steps appear in the text.
Advice against a step ("do not bone meal the crops") is kept but marked avoid.
"""

from __future__ import annotations

import re
from collections import Counter
from dataclasses import dataclass, field
from functools import lru_cache

from .extract import is_negated
from .sources import Unit

@dataclass(frozen=True)
class Task:
    id: str
    label: str
    words: tuple[str, ...]
    tools: dict[str, str]
    actions: dict[str, tuple[str, ...]]

    def pattern(self) -> re.Pattern[str]:
        return _word_pattern(self.words)


TASKS: tuple[Task, ...] = (
    Task("farming", "Farming",
         words=("farm", "farming", "farmer", "wheat", "carrot", "carrots", "potato",
                "potatoes", "beetroot", "crop", "crops", "harvest", "seed", "seeds",
                "hoe", "farmland", "bonemeal", "bone meal", "irrigate", "irrigation",
                "replant", "composter", "sugar cane", "melon", "pumpkin"),
         tools={"hoe": "WOODEN_HOE", "seeds": "WHEAT_SEEDS", "water": "WATER_BUCKET",
                "bone meal": "BONE_MEAL", "bonemeal": "BONE_MEAL", "composter": "COMPOSTER",
                "axe": "IRON_AXE"},
         actions={
             "till_soil": ("till", "tilling", "hoe", "plow", "plough"),
             "add_water": ("water", "irrigat", "canal", "hydrat", "stream"),
             "plant": ("plant", "sow", "place the seeds", "plant the seeds", "replant"),
             "light_up": ("light", "torch", "lantern", "glowstone", "sunlight"),
             "grow": ("grow", "mature", "growth", "wait", "stage"),
             "harvest": ("harvest", "break the", "pick", "reap", "collect"),
             "bone_meal": ("bone meal", "bonemeal"),
             "store": ("chest", "store", "shulker", "hopper"),
         }),
    Task("mining", "Mining",
         words=("mine", "mining", "miner", "pickaxe", "ore", "ores", "diamond",
                "diamonds", "deepslate", "strip mine", "branch mine", "cave", "tunnel",
                "shaft", "bedrock", "vein", "obsidian", "coal", "iron"),
         tools={"pickaxe": "IRON_PICKAXE", "torch": "TORCH", "water": "WATER_BUCKET",
                "shulker": "SHULKER_BOX", "bucket": "BUCKET"},
         actions={
             "gather_tools": ("pickaxe", "bring", "gear", "torches"),
             "dig_down": ("dig down", "dig straight", "shaft", "staircase"),
             "strip_mine": ("strip mine", "strip mining", "branch mine", "tunnel"),
             "find_ore": ("find", "ore", "vein", "diamond", "y level", "deepslate"),
             "dig_ore": ("break the ore", "mine the", "dig the", "harvest the ore"),
             "light_up": ("torch", "light", "dark", "mobs spawn"),
             "escape": ("water bucket", "lava", "escape", "clutch"),
             "store": ("chest", "shulker", "store", "sort"),
         }),
    Task("building", "Building",
         words=("build", "building", "house", "base", "scaffold", "foundation",
                "wall", "roof", "blueprint", "structure", "pillar", "bridge",
                "cobblestone", "planks", "concrete", "terracotta"),
         tools={"blocks": "COBBLESTONE", "scaffold": "SCAFFOLDING",
                "pickaxe": "IRON_PICKAXE", "axe": "IRON_AXE"},
         actions={
             "plan": ("plan", "blueprint", "sketch", "design", "measure", "layout"),
             "flatten": ("flatten", "level the", "clear the", "dig out"),
             "foundation": ("foundation", "floor", "base layer", "frame"),
             "walls": ("wall", "walls", "corner", "pillar"),
             "roof": ("roof", "ceiling", "overhang"),
             "detail": ("detail", "decoration", "window", "door", "trapdoor", "stairs"),
             "light_up": ("light", "torch", "lantern", "sea lantern"),
         }),
    Task("trading", "Villager trading",
         words=("trade", "trades", "trading", "villager", "villagers", "emerald",
                "emeralds", "librarian", "fletcher", "cleric", "lectern", "workstation",
                "work station", "profession", "zombie villager", "cure", "discount"),
         tools={"emerald": "EMERALD", "lectern": "LECTERN",
                "brewing stand": "BREWING_STAND", "golden apple": "GOLDEN_APPLE",
                "potion": "POTION", "bed": "WHITE_BED"},
         actions={
             "get_villager": ("villager", "kidnap", "boat", "minecart"),
             "place_station": ("lectern", "workstation", "work station", "profession"),
             "reroll": ("reroll", "break the lectern", "trade you want", "mending"),
             "lock_trade": ("lock", "trade once", "never break"),
             "cure": ("cure", "zombie villager", "weakness", "golden apple"),
             "stock_up": ("emerald", "sell", "stock", "bulk"),
         }),
    Task("enchanting", "Enchanting",
         words=("enchant", "enchanting", "enchantment", "anvil", "bookshelf",
                "bookshelves", "lapis", "experience", "mending", "sharpness",
                "efficiency", "fortune", "unbreaking", "grindstone"),
         tools={"enchanting table": "ENCHANTING_TABLE", "bookshelf": "BOOKSHELF",
                "lapis": "LAPIS_LAZULI", "anvil": "ANVIL", "grindstone": "GRINDSTONE"},
         actions={
             "build_table": ("enchanting table", "craft", "diamond", "obsidian", "book"),
             "place_shelves": ("bookshelf", "bookshelves", "fifteen", "level 30"),
             "gather_lapis": ("lapis", "levels", "experience", "xp farm"),
             "enchant_item": ("enchant the", "enchant your", "roll", "enchantment"),
             "repair": ("anvil", "repair", "combine", "grindstone"),
         }),
    Task("breeding", "Animal breeding",
         words=("breed", "breeding", "cow", "cows", "chicken", "chickens", "sheep",
                "pigs", "animal", "animals", "barn", "pen", "fence", "leash"),
         tools={"wheat": "WHEAT", "carrot": "CARROT", "seeds": "WHEAT_SEEDS",
                "fence": "OAK_FENCE", "leash": "LEAD", "shears": "SHEARS"},
         actions={
             "build_pen": ("pen", "fence", "enclosure", "barn"),
             "gather_animals": ("lead", "lure", "bring", "wheat", "carrot"),
             "feed": ("feed", "breed", "love mode", "hearts"),
             "wait_baby": ("baby", "grow up", "wait", "minutes"),
             "collect": ("collect", "steak", "wool", "feather", "leather", "milk"),
         }),
    Task("fishing", "Fishing",
         words=("fish", "fishing", "rod", "bobber", "salmon", "cod", "afk fish",
                "treasure", "fishing rod"),
         tools={"rod": "FISHING_ROD", "boat": "OAK_BOAT", "chest": "CHEST"},
         actions={
             "get_rod": ("craft the rod", "fishing rod", "sticks", "string"),
             "cast": ("cast", "throw", "bobber", "right click"),
             "wait_bite": ("wait", "bite", "splash", "bobber goes down"),
             "reel": ("reel", "right click", "pull in", "catch"),
             "afk": ("afk", "automatic", "trapdoor", "note block"),
         }),
    Task("redstone", "Redstone",
         words=("redstone", "piston", "pistons", "repeater", "comparator", "observer",
                "lever", "button", "pressure plate", "dispenser", "dropper", "circuit",
                "tick delay", "item sorter", "sorting system", "daylight sensor",
                "redstone torch", "redstone block", "signal strength"),
         tools={"redstone dust": "REDSTONE", "repeater": "REPEATER",
                "comparator": "COMPARATOR", "piston": "PISTON", "observer": "OBSERVER",
                "redstone torch": "REDSTONE_TORCH", "lever": "LEVER",
                "hopper": "HOPPER", "slime block": "SLIME_BLOCK",
                "sticky piston": "STICKY_PISTON"},
         actions={
             "gather_parts": ("parts", "components", "bring the", "you need"),
             "power_source": ("lever", "button", "pressure plate", "redstone block",
                              "redstone torch", "power", "powered"),
             "place_dust": ("redstone dust", "dust", "wire", "line of redstone"),
             "add_delay": ("repeater", "delay", "slow", "timing"),
             "compare": ("comparator", "compare", "signal strength"),
             "test": ("test", "debug", "troubleshoot", "does not work", "check the signal"),
             "sort_items": ("item sorter", "sorting", "hopper", "filter"),
         }),
    Task("brewing", "Brewing",
         words=("brew", "brewing", "potion", "potions", "brewing stand", "blaze powder",
                "nether wart", "water bottle", "glass bottle", "awkward potion",
                "splash potion", "lingering potion", "swiftness", "healing potion",
                "fire resistance", "glistering melon", "fermented spider eye", "gunpowder"),
         tools={"brewing stand": "BREWING_STAND", "blaze powder": "BLAZE_POWDER",
                "nether wart": "NETHER_WART", "glass bottle": "GLASS_BOTTLE",
                "gunpowder": "GUNPOWDER", "blaze rod": "BLAZE_ROD",
                "glistering melon": "GLISTERING_MELON_SLICE",
                "fermented spider eye": "FERMENTED_SPIDER_EYE"},
         actions={
             "make_stand": ("brewing stand", "craft the stand", "blaze rod", "cobblestone"),
             "add_fuel": ("blaze powder", "fuel"),
             "fill_bottles": ("water bottle", "glass bottle", "fill the", "water source"),
             "base_potion": ("nether wart", "awkward potion", "base potion"),
             "add_ingredient": ("glistering melon", "magma cream", "rabbit's foot",
                                "spider eye", "add the", "ingredient"),
             "make_splash": ("gunpowder", "splash potion", "throw"),
             "extend": ("redstone dust", "extend", "longer", "duration", "dragon's breath",
                        "lingering"),
         }),
    Task("smelting", "Smelting",
         words=("smelt", "smelting", "furnace", "blast furnace", "fuel", "charcoal",
                "kiln", "cook", "ingot"),
         tools={"furnace": "FURNACE", "blast furnace": "BLAST_FURNACE",
                "coal": "COAL", "charcoal": "CHARCOAL", "bucket": "BUCKET"},
         actions={
             "build_furnace": ("craft the furnace", "furnace", "cobblestone"),
             "get_fuel": ("fuel", "coal", "charcoal", "lava bucket", "planks"),
             "load": ("put the ore", "load", "fill the furnace", "top slot"),
             "wait_smelt": ("wait", "smelt", "cook", "takes"),
             "collect": ("collect", "take out", "bottom slot", "output"),
         }),
)

TASK_BY_ID = {task.id: task for task in TASKS}

# A line that asks for gear, not a step of the job itself.
GEAR_LINE = re.compile(
    r"\b(you need|you'll need|you will need|need a|bring|grab|get a|gather|required)\b", re.I)
GEAR_ACTION = "gather_tools"

AMOUNT = re.compile(
    r"(\d+(?:\.\d+)?)\s*(blocks?|stacks?|seeds?|buckets?|plots?|levels?|minutes?|seconds?)",
    re.I)

MAX_STEPS = 40
MAX_STEPS_PER_ACTION = 3


@lru_cache(maxsize=None)
def _word_pattern(words: tuple[str, ...]) -> re.Pattern[str]:
    parts = [re.escape(word).replace(r"\ ", r"\s+") for word in words]
    return re.compile(r"\b(?:" + "|".join(parts) + r")\b", re.I)


@dataclass
class Step:
    """One step of a task, as found in the text."""

    task: str
    action: str
    text: str
    source: str
    at: str
    avoid: bool = False
    amount: float | None = None
    unit: str = ""
    order: int = 0


@dataclass
class TaskResult:
    task: Task
    mentions: int
    confidence: float
    tools: list[str]
    steps: list[Step] = field(default_factory=list)


def _amount(text: str) -> tuple[float | None, str]:
    match = AMOUNT.search(text)
    if not match:
        return None, ""
    return float(match.group(1)), match.group(2).lower()


def detect(units: list[Unit]) -> Counter[str]:
    """Count how many text units talk about each task."""
    scores: Counter[str] = Counter()
    for unit in units:
        for task in TASKS:
            if task.pattern().search(unit.text):
                scores[task.id] += 1
    return scores


def _steps_for(task: Task, units: list[Unit]) -> list[Step]:
    """Steps in the order the text gives them.

    A tutorial video says "first ... then ..." in that order, so the text is
    the best order. A line that asks for gear becomes one gather_tools step.
    """
    steps: list[Step] = []
    per_action: Counter[str] = Counter()
    seen: set[tuple[str, str]] = set()

    def add(action: str, text: str, unit: Unit, avoid: bool) -> None:
        if per_action[action] >= MAX_STEPS_PER_ACTION:
            return
        key = (action, text.lower()[:48])
        if key in seen:
            return
        seen.add(key)
        per_action[action] += 1
        amount, amount_unit = _amount(text)
        steps.append(Step(task.id, action, text, unit.source, unit.at,
                          avoid=avoid, amount=amount, unit=amount_unit))

    for unit in units:
        gear = GEAR_LINE.search(unit.text)
        if gear:
            add(GEAR_ACTION, unit.text, unit, is_negated(unit.text, gear.start()))
            continue
        # One line gives one step: the action whose words come first.
        # "test the circuit with the lever" is a test, not a power source.
        first_action = ""
        first_at = len(unit.text) + 1
        for action, words in task.actions.items():
            match = _word_pattern(words).search(unit.text)
            if match and match.start() < first_at:
                first_action = action
                first_at = match.start()
        if first_action:
            add(first_action, unit.text, unit, is_negated(unit.text, first_at))

    limited = steps[:MAX_STEPS]
    for order, step in enumerate(limited, start=1):
        step.order = order
    return limited


def learn(units: list[Unit], task_id: str | None = None) -> list[TaskResult]:
    """Build one result per task found in the text, best first."""
    if task_id is not None and task_id not in TASK_BY_ID:
        raise ValueError(f"unknown task {task_id!r}. Tasks: {', '.join(TASK_BY_ID)}")

    chosen = [TASK_BY_ID[task_id]] if task_id else list(TASKS)
    results: list[TaskResult] = []
    for task in chosen:
        matched = [unit for unit in units if task.pattern().search(unit.text)]
        if not matched:
            continue
        steps = _steps_for(task, matched)
        if not steps:
            continue
        joined = "\n".join(unit.text for unit in matched)
        tools = sorted({material for word, material in task.tools.items()
                        if _word_pattern((word,)).search(joined)})
        confidence = round(min(1.0, len(matched) / 25.0), 2)
        results.append(TaskResult(task, len(matched), confidence, tools, steps))

    results.sort(key=lambda result: (-result.mentions, result.task.id))
    return results


# --- output ---------------------------------------------------------------

def _scalar(value: object) -> str:
    if isinstance(value, bool):
        return "true" if value else "false"
    if isinstance(value, str):
        return "'" + value.replace("'", "''") + "'"
    if isinstance(value, int):
        return str(value)
    return f"{float(value):.2f}"


def _task_lines(result: TaskResult) -> list[str]:
    """The YAML lines of one task, indented under tasks:"""
    lines = [f"  {result.task.id}:"]
    lines.append(f"    label: {_scalar(result.task.label)}")
    lines.append(f"    confidence: {result.confidence:.2f}")
    lines.append(f"    mentions: {result.mentions}")
    sources = []
    for step in result.steps:
        if step.source not in sources:
            sources.append(step.source)
    lines.append("    sources:")
    for source in sources:
        lines.append(f"      - {_scalar(source)}")
    lines.append("    tools:")
    if result.tools:
        for material in result.tools:
            lines.append(f"      - {material}")
    else:
        lines.append("      - '(none found)'")
    lines.append("    steps:")
    for step in result.steps:
        lines.append(f"      - order: {step.order}")
        lines.append(f"        action: {_scalar(step.action)}")
        lines.append(f"        avoid: {_scalar(step.avoid)}")
        if step.amount is not None:
            lines.append(f"        amount: {step.amount:g}")
            lines.append(f"        unit: {_scalar(step.unit)}")
        lines.append(f"        text: {_scalar(step.text)}")
        lines.append(f"        source: {_scalar(step.source)}")
        if step.at:
            lines.append(f"        at: {_scalar(step.at)}")
    return lines


def to_yaml(results: list[TaskResult]) -> str:
    lines = [
        "# Written by dataminer. Tasks, their tools and their learned steps.",
        "# Read it as a plan: steps are in the order the sources give them.",
        "tasks:",
    ]
    for result in results:
        lines.extend(_task_lines(result))
    return "\n".join(lines) + "\n"


_TASK_KEY = re.compile(r"^  (\S+):\s*$")


def merge_plan(existing: str, results: list[TaskResult]) -> str:
    """Add or replace tasks in an existing plan and keep the other tasks.

    Use it to grow one plan from several videos:
        learn first.mp4 --task farming -o plan.yml
        learn second.mp4 --task farming --merge plan.yml
    """
    text = existing
    for result in results:
        text = _upsert_task(text, result)
    return text


def _upsert_task(text: str, result: TaskResult) -> str:
    lines = text.splitlines()
    block = _task_lines(result)
    if not any(line.strip() == "tasks:" for line in lines):
        if lines and lines[-1].strip():
            lines.append("")
        lines.append("tasks:")
        lines.extend(block)
        return "\n".join(lines) + "\n"

    start = next(i for i, line in enumerate(lines) if line.strip() == "tasks:")
    for index in range(start + 1, len(lines)):
        match = _TASK_KEY.match(lines[index])
        if match is None or match.group(1) != result.task.id:
            continue
        end = len(lines)
        for after in range(index + 1, len(lines)):
            if _TASK_KEY.match(lines[after]):
                end = after
                break
        merged = lines[:index] + block + lines[end:]
        return "\n".join(merged).rstrip("\n") + "\n"

    merged = lines + block
    return "\n".join(merged).rstrip("\n") + "\n"
