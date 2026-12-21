# dataminer - training data from Minecraft content

This tool learns from Minecraft videos and text. It writes two things:

1. **Player behaviour** for the Obot bot in `../obot`, in the format of
   `obot/DATA-FORMAT.md`.
2. **Task plans**: it finds a job in the content ("this is a farming video") and
   learns the steps to do it, in order, with the tools it needs.

## What it reads

| Source | What is read |
| --- | --- |
| Video file (`.mp4`, `.mkv`, `.webm`, `.mov`, `.m4v`, `.avi`, `.ts`) | speech with Whisper, text on screen with OCR |
| YouTube link | subtitles, title, description and tags; speech with whisper if there are no subtitles, or with `--speech` |
| `.vtt` / `.srt` | subtitles |
| `.txt`, `.log`, `.md` | lines; chat prefixes and names are removed |
| `.json`, `.jsonl` | every text field, for example a Reddit or Discord export |
| web link | the readable text of the page |

The picture itself is not understood. No tool here can see a fight, a block
placement or a click. A video teaches the bot through its words: the speech and
the text on the screen (chat, quest text, item names, tutorial titles).

## Install

Python 3.9 or newer. Text sources need nothing more.

For video:

```bash
brew install ffmpeg                       # needed by Whisper and by OCR
python3 -m pip install faster-whisper     # speech to text (recommended)
brew install tesseract                    # only for text on screen (--screen)
python3 -m pip install yt-dlp             # only for links
```

`openai-whisper` also works instead of `faster-whisper`. The first run
downloads the speech model: `tiny` is fast, `base` is the default, `small` and
`medium` are better but slower.

## Use

From the folder above `dataminer`:

```bash
# 1. player behaviour from a video
python3 -m dataminer mine gameplay.mp4 --speech --name Notch

# 2. task plan from a tutorial video
python3 -m dataminer learn "https://www.youtube.com/watch?v=..." --task farming

# 3. text sources together
python3 -m dataminer learn talk.vtt chat.log --task mining -o mining.yml

# 3b. many videos from one list file, one plan
python3 -m dataminer learn video1.mp4 --task farming -o plan.yml
python3 -m dataminer learn video2.mp4 --task farming --merge plan.yml
python3 -m dataminer learn --from videos.txt --task farming --merge plan.yml

# 4. put a profile into the server
python3 -m dataminer mine video.mp4 --name Notch --data-dir plugins/Obot/data
#    then on the server:  /obot data import Notch
```

Or use the wrapper: `./dataminer/mine.sh mine ...`.

### `mine` - player behaviour

Options:

| Option | Meaning |
| --- | --- |
| `-n, --name` | profile name, shown by `/obot stats` |
| `--uuid` | player UUID to train. Default: a stable id from the name |
| `-o, --out` | write a new file (default `mined-learned.yml`) |
| `--format` | `learned` (default) or `flat` for the `-o` file |
| `--data-dir DIR` | write `<name>.yml` for `/obot data import` |
| `--merge FILE` | add or replace the profile in an existing `learned.yml` |
| `--jsonl FILE` | write every event as one JSON line |
| `--json` | print the profile as JSON |
| `--from FILE` | read paths and links from a list file, one per line (`#` is a comment) |

### `learn` - task plans

Options:

| Option | Meaning |
| --- | --- |
| `--task ID` | only this task. Without it, every task found is learned |
| `-o, --out` | task plan file (default `tasks.yml`) |
| `--merge FILE` | add or replace these tasks in an existing plan, keep the other tasks |
| `--jsonl FILE` | write every step as one JSON line |
| `--json` | print the result as JSON |
| `--from FILE` | read paths and links from a list file, one per line (`#` is a comment) |

Tasks it knows: `farming`, `mining`, `building`, `trading`, `enchanting`,
`breeding`, `fishing`, `smelting`, `redstone`, `brewing`. Each task has its own
words and steps. Add a task in `tasks.py` with a few words, tools and actions.

One video gives a thin plan. Run `learn` again with `--merge plan.yml` on the
next video to grow the same plan. The steps come from the newest video, and the
other tasks in the file stay as they are.

The report says `note` when the data is thin: under 100 samples for a profile,
or under 0.40 confidence for a task. Add more sources before you trust it.

### Video options, for both commands

| Option | Meaning |
| --- | --- |
| `--speech / --no-speech` | read the speech with Whisper (default: on) |
| `--screen / --no-screen` | read text on screen with OCR (default: off) |
| `--whisper-model NAME` | `tiny`, `base`, `small`, `medium`, `large` (default: `base`) |
| `--ocr-every SECONDS` | one screen frame every N seconds (default: 10) |
| `--ocr-limit N` | most frames per video (default: 60) |
| `--lang` | language for subtitles and speech (default: `en`) |

A 10 minute video with speech takes about a minute on `base`. `--screen` is
slower: one OCR call per frame, so keep `--ocr-limit` small.

## The task plan format

`learn` writes `tasks.yml`:

```yaml
tasks:
  farming:
    label: 'Farming'
    confidence: 0.64
    mentions: 16
    sources:
      - 'farming.vtt'
    tools:
      - WATER_BUCKET
      - WOODEN_HOE
    steps:
      - order: 1
        action: 'till_soil'
        avoid: false
        text: 'first you need a hoe and a water bucket'
        source: 'farming.vtt'
        at: '00:00:00.000'
      - order: 2
        action: 'add_water'
        avoid: false
        amount: 4
        unit: 'blocks'
        text: 'then place water in the middle so the crops stay hydrated'
        source: 'farming.vtt'
        at: '00:00:09.000'
```

| Key | Meaning |
| --- | --- |
| `confidence` | how much text talked about the task: 1.0 at 25 lines or more |
| `mentions` | lines that named the task |
| `tools` | items the text asked for, as Bukkit material names |
| `steps[].order` | place in the plan, in the order the text gives the steps |
| `steps[].action` | the part of the job, for example `till_soil` |
| `steps[].avoid` | true when the text says **not** to do this step |
| `steps[].amount` / `unit` | a number in the step, for example 4 blocks |
| `steps[].text` | the sentence it came from, so you can check it |
| `steps[].at` | time in the video, or the subtitle time |

How order is chosen:

- The text order is the plan order. A tutorial says "first ... then ..." in
  that order, so this follows what the player said.
- One line gives one step: the action whose words come first in the line.
  "test the circuit with the lever" is a test, not a power source.
- A line that asks for gear ("you need a hoe and a bucket") becomes one
  `gather_tools` step, not an action of the job.
- Each action appears at most three times, so one repeated phrase cannot fill
  the plan.
- The `confidence` value shows how much text was used. Use several videos for a
  plan you trust.

## The player profile format

The full spec is `obot/DATA-FORMAT.md`. dataminer writes both accepted
shapes.

Flat import file, for `plugins/Obot/data/<name>.yml`:

```yaml
name: Notch
samples: 480
duels: 0
wins: 0
losses: 0
strafe-left: 0.6200
strafe-right: 0.3800
jump-rate: 0.1400
sprint-rate: 0.7100
avg-distance: 2.8000
avg-hit-interval: 11.5000
hits: 84
```

`learned.yml` entry, the same values under a player UUID:

```yaml
profiles:
  <player-uuid>:
    name: 'Notch'
    samples: 480
    ...
```

Keys and useful ranges from the spec:

| Key | Type | Meaning | Useful range |
| --- | --- | --- | --- |
| `name` | text | name in `/obot stats` | any |
| `samples` | whole number | how much data the numbers come from | 100 - 5000 |
| `duels` / `wins` / `losses` | whole number | duel counters, display only | 0 - 100000 |
| `hits` | whole number | hits landed, display only | 0 - 100000 |
| `strafe-left` / `strafe-right` | 0.0 - 1.0 | share of strafing to each side, together 1.0 | 0.0 - 1.0 |
| `jump-rate` | 0.0 - 1.0 | share of samples with a jump | 0.0 - 1.0 |
| `sprint-rate` | 0.0 - 1.0 | share of samples with sprint | 0.0 - 1.0 |
| `avg-distance` | blocks | gap the player likes | 1.0 - 8.0 |
| `avg-hit-interval` | ticks | ticks between two hits, 20 ticks = 1 s | 5.0 - 40.0 |

How mined numbers are made:

| Key | Comes from |
| --- | --- |
| `strafe-left` / `strafe-right` | lines with "strafe" and "left" or "right"; lines without a side split 0.5 / 0.5 |
| `jump-rate` | share of movement lines that mention jump, crit, jump reset |
| `sprint-rate` | share of movement lines that mention sprint, w-tap, s-tap |
| `avg-distance` | mean of numbers next to "blocks" in a distance sentence, else 3.0 |
| `avg-hit-interval` | mean of `20 / cps` for "X cps", or "every X ticks", else 20.0 |
| `samples` | count of movement and hit events |
| `hits` | count of hit, attack, combo events |

Advice against something ("never jump", "do not strafe") is marked `avoid` and
does not change a rate. "Do not forget X" counts as advice **for** X.

The bot has no neural network. It adapts through these numbers, so a mined
profile changes its behaviour through the same path as a real duel. `duels`,
`wins` and `losses` stay at 0 for mined data because no duel happened.

`samples` is the number of events found. The spec says 100 or more is useful.
One short video may not reach that, so add more sources to the same command.

## Files

```
dataminer/
  __main__.py     python3 -m dataminer
  cli.py          mine and learn commands, report, file output
  sources.py      files, videos, web pages, YouTube -> text units
  video.py        speech to text (Whisper) and text on screen (OCR)
  extract.py      text -> behaviour events, with negation checks
  profile.py      events -> player profile, learned.yml, merge
  tasks.py        task list, task detection, step learning, task plan
  mine.sh         wrapper script
  samples/        example transcript, chat log, farming and redstone captions
  tests/          unit tests
```

## Test

```bash
python3 -m unittest discover -s dataminer/tests -t .
```

## Limits

- English keywords only. Other languages need more words in `extract.py` and
  `tasks.py`.
- No picture analysis. A montage with music and no speech adds nothing.
- Whisper reads words, not actions. It gives no tick data, so `mine` values from
  a video are estimates.
- The task plan is a list of steps from words. It cannot show a build, and it
  cannot check that a step works.
- A source with a lot of off-topic text adds noise. Pick videos and pages about
  the topic you want.
