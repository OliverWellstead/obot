# Obot data format

The bot learns from duels and keeps one profile per player in
`plugins/Obot/learned.yml`. You can also give it a profile from a file, for
example from another server, so it fights you like that player does.

## Where files go

```
plugins/Obot/
  learned.yml          <- all profiles, written by the plugin
  data/
    sample.yml         <- written on first start, copy it to make your own
    steve.yml          <- exported and imported files live here
```

The plugin writes `data/sample.yml` when it starts and there is no sample yet.
Copy it, change the numbers and import the copy. `/obot data list` shows every
profile file in that folder.

Export a profile you already have:

```
/obot data export Steve
```

Import a file (the `.yml` suffix is optional):

```
/obot data import steve
/obot data import steve Alex
```

Without a player name the file goes to you. The file name is used as-is, so
`/obot data import steve` reads `plugins/Obot/data/steve.yml`.

## One profile

A file for `/obot data import` is a flat list of keys:

```yaml
name: Steve
samples: 480
duels: 12
wins: 5
losses: 7

strafe-left: 0.62
strafe-right: 0.38
jump-rate: 0.14
sprint-rate: 0.71
crit-rate: 0.25
bow-rate: 0.1
avg-distance: 2.8
avg-hit-interval: 11.5
hits: 84
```

The plugin also accepts the `learned.yml` shape, and uses the first profile in
it:

```yaml
profiles:
  6f1f0c1e-0000-0000-0000-000000000000:
    name: Steve
    samples: 480
    strafe-left: 0.62
    ...
```

## What each key means

| Key | Type | Meaning | Useful range |
| --- | --- | --- | --- |
| `name` | text | Name to show in `/obot stats`. | any |
| `samples` | whole number | How much data the numbers come from. The bot ignores a profile with 0 samples. Higher means the numbers count more. | 100 - 5000 |
| `duels` | whole number | Duels counted, for display only. | 0 - 100000 |
| `wins` | whole number | Duels the player won. | 0 - 100000 |
| `losses` | whole number | Duels the player lost. | 0 - 100000 |
| `hits` | whole number | Hits the player landed, for display only. | 0 - 100000 |
| `strafe-left` | decimal 0-1 | Share of strafing to the player's left. | 0.0 - 1.0 |
| `strafe-right` | decimal 0-1 | Share of strafing to the player's right. | 0.0 - 1.0 |
| `jump-rate` | decimal 0-1 | Share of sampled ticks where the player was jumping. | 0.0 - 1.0 |
| `sprint-rate` | decimal 0-1 | Share of sampled ticks where the player was sprinting. | 0.0 - 1.0 |
| `crit-rate` | decimal 0-1 | Share of the player's melee hits that were critical hits. | 0.0 - 1.0 |
| `bow-rate` | decimal 0-1 | Share of the player's hits that came from a bow or other projectile. | 0.0 - 1.0 |
| `avg-distance` | decimal, blocks | Average distance the player kept from the bot. | 1.0 - 8.0 |
| `avg-hit-interval` | decimal, ticks | Average ticks between two of the player's hits. 20 ticks = 1 second. | 5.0 - 40.0 |

`hits` may be 0. The bot then keeps its own hit speed and still uses the other
values. `wins` and `losses` are for display only; a duel that a player stops with
`/obot stop` counts as a duel, but not as a win or a loss.

Values outside the ranges are clamped when the file is read, so a bad number
does not break the bot.

## How the bot uses the numbers

- `strafe-left` and `strafe-right`: on the harder difficulties the bot strafes
  to the side the player uses less, so it is harder to follow.
- `samples`: a profile with many samples counts more than one with few.
- `avg-distance`: a player who keeps a lot of distance makes the bot move in.
- `sprint-rate`: a player who sprints a lot makes the bot lead its aim further
  ahead of the player.
- `jump-rate` and `crit-rate`: a player who jumps and lands critical hits a lot
  makes the bot jump more, to trade critical hits.
- `bow-rate`: a player who uses a bow a lot makes the bot move more when it sees
  the player draw a bow.
- `avg-hit-interval`: a player who hits fast makes the bot hit faster, up to the
  limit set by the difficulty. A slow player does not slow the bot down.
- `duels`, `wins`, `losses`, `hits`: shown in `/obot stats` only.

The difficulty setting decides how much of this the bot may use. `beginner`
learns nothing (learning 0.0). `unbeatable` uses everything (learning 1.0).

## Tips for good data

- Use at least 200 samples, or the profile has little effect.
- `strafe-left` and `strafe-right` should add up to about 1.0.
- Copy data only from players who agreed to it.
- `/obot reset <player>` deletes a profile again.
