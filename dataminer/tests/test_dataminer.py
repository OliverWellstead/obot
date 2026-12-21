"""Tests for dataminer. Run: python3 -m unittest discover -s dataminer/tests -t ."""

from __future__ import annotations

import tempfile
import unittest
from pathlib import Path
from unittest import mock

from dataminer import cli
from dataminer import profile as profiles
from dataminer import sources
from dataminer import tasks as tasklib
from dataminer import video
from dataminer.cli import main
from dataminer.extract import extract

HERE = Path(__file__).resolve().parent
SAMPLES = HERE.parent / "samples"
PVP = SAMPLES / "pvp-guide.vtt"
CHAT = SAMPLES / "server-chat.log"
FARMING = SAMPLES / "farming.vtt"


class CaptionTests(unittest.TestCase):
    def test_scrolling_captions_are_dropped(self) -> None:
        units = sources.load(str(PVP))
        texts = [unit.text for unit in units]
        self.assertIn("first stay close, about 3 blocks away", texts)
        # This line only repeats the end of the line before it.
        self.assertNotIn("3 blocks away", texts)
        self.assertNotIn("[Music]", texts)
        self.assertFalse(any("<" in text for text in texts))

    def test_repeat_helper(self) -> None:
        self.assertTrue(sources._is_repeat("we fight the bot now", "fight the bot now"))
        self.assertTrue(sources._is_repeat("one two three four", "two three four five"))
        self.assertFalse(sources._is_repeat("first we farm", "then we mine"))

    def test_log_lines_lose_the_prefix_and_name(self) -> None:
        units = sources.load(str(CHAT))
        self.assertTrue(units)
        for unit in units:
            self.assertNotIn("[Server thread", unit.text)
            self.assertFalse(unit.text.startswith("<"))

    def test_missing_file_raises(self) -> None:
        with self.assertRaises(sources.SourceError):
            sources.load("does-not-exist.vtt")


class ExtractTests(unittest.TestCase):
    def test_strafe_sides(self) -> None:
        events = extract([sources.Unit("always strafe left when he swings", "t"),
                          sources.Unit("circle strafe right if he corners you", "t")])
        kinds = [event.kind for event in events]
        self.assertIn("strafe_left", kinds)
        self.assertIn("strafe_right", kinds)

    def test_distance_number(self) -> None:
        events = extract([sources.Unit("stay about 3 blocks away", "t")])
        self.assertEqual([event.value for event in events if event.kind == "distance"], [3.0])

    def test_cps_becomes_ticks(self) -> None:
        events = extract([sources.Unit("click around 10 cps", "t")])
        intervals = [event.value for event in events if event.kind == "hit_interval"]
        self.assertEqual(len(intervals), 1)
        self.assertAlmostEqual(intervals[0], 2.0)

    def test_negation_and_forget(self) -> None:
        events = extract([sources.Unit("never jump when he is close", "t"),
                          sources.Unit("do not forget to jump reset", "t")])
        jumps = [event for event in events if event.kind == "jump"]
        self.assertEqual(len(jumps), 2)
        self.assertTrue(jumps[0].avoid)
        self.assertFalse(jumps[1].avoid)

    def test_negated_events_do_not_change_the_profile(self) -> None:
        events = extract([sources.Unit("never jump when he is close", "t")])
        profile = profiles.build("x", events)
        self.assertEqual(profile["jump-rate"], 0.0)
        self.assertEqual(profile["samples"], 0)

    def test_plain_sentence_gives_nothing(self) -> None:
        self.assertEqual(extract([sources.Unit("the weather is nice today", "t")]), [])


class ProfileTests(unittest.TestCase):
    def test_ranges_and_strafe_split(self) -> None:
        events = extract(sources.load(str(PVP)))
        profile = profiles.build("Notch", events)
        self.assertGreater(profile["samples"], 0)
        self.assertAlmostEqual(profile["strafe-left"] + profile["strafe-right"], 1.0, places=3)
        for key in ("jump-rate", "sprint-rate"):
            self.assertGreaterEqual(profile[key], 0.0)
            self.assertLessEqual(profile[key], 1.0)
        self.assertGreaterEqual(profile["avg-distance"], 1.0)
        self.assertLessEqual(profile["avg-distance"], 8.0)
        self.assertGreaterEqual(profile["avg-hit-interval"], 5.0)
        self.assertLessEqual(profile["avg-hit-interval"], 40.0)

    def test_flat_file_is_the_import_shape(self) -> None:
        profile = profiles.build("Notch", [])
        text = profiles.flat_file("Notch", profile)
        self.assertTrue(text.splitlines()[-12].startswith("name: "))
        self.assertIn("\nstrafe-left: ", text)
        self.assertNotIn("profiles:", text)
        self.assertEqual(profiles.safe_file_name("Notch_1.0 / main"), "Notch_1.0___main")

    def test_block_has_every_key_the_plugin_reads(self) -> None:
        block = profiles.learned_block(profiles.id_for("Notch"), profiles.build("Notch", []))
        for key in profiles.ORDER:
            self.assertIn(f"    {key}: ", block)

    def test_upsert_replaces_one_profile_and_keeps_the_rest(self) -> None:
        existing = "profiles:\n  aaaa-other:\n    name: 'Other'\n    duels: 3\n"
        player_id = profiles.id_for("Notch")
        once = profiles.merge(existing, player_id, profiles.build("Notch", []))
        twice = profiles.merge(once, player_id, profiles.build("Notch", []))
        self.assertIn("aaaa-other", twice)
        self.assertEqual(twice.count(f"  {player_id}:"), 1)
        self.assertIn("    name: 'Other'", twice)

    def test_upsert_creates_missing_section(self) -> None:
        text = profiles.merge("", "id-1", profiles.build("X", []))
        self.assertTrue(text.startswith("profiles:\n"))
        self.assertIn("  id-1:", text)


class TaskTests(unittest.TestCase):
    def test_detect_finds_farming(self) -> None:
        scores = tasklib.detect(sources.load(str(FARMING)))
        self.assertIn("farming", scores)
        self.assertGreater(scores["farming"], 5)

    def test_steps_are_ordered_and_tools_found(self) -> None:
        results = tasklib.learn(sources.load(str(FARMING)), "farming")
        self.assertEqual(len(results), 1)
        result = results[0]
        actions = [step.action for step in result.steps]
        for action in ("gather_tools", "till_soil", "add_water", "plant", "harvest"):
            self.assertIn(action, actions)
        self.assertEqual(actions.count("gather_tools"), 1)
        self.assertIn("WATER_BUCKET", result.tools)
        self.assertIn("WOODEN_HOE", result.tools)
        orders = {step.action: step.order for step in result.steps}
        self.assertLess(orders["till_soil"], orders["add_water"])
        self.assertEqual([step.order for step in result.steps],
                         list(range(1, len(result.steps) + 1)))

    def test_avoid_step_and_forget_advice(self) -> None:
        result = tasklib.learn(sources.load(str(FARMING)), "farming")[0]
        bone_meal = [step for step in result.steps if step.action == "bone_meal"]
        self.assertTrue(bone_meal)
        self.assertTrue(all(step.avoid for step in bone_meal))
        light = [step for step in result.steps if step.action == "light_up"]
        self.assertTrue(light)
        self.assertFalse(light[0].avoid)

    def test_unknown_task_is_rejected(self) -> None:
        with self.assertRaises(ValueError):
            tasklib.learn([], "gardening")

    def test_yaml_has_steps_and_quoted_text(self) -> None:
        text = tasklib.to_yaml(tasklib.learn(sources.load(str(FARMING)), "farming"))
        self.assertIn("tasks:\n  farming:", text)
        self.assertIn("    steps:", text)
        self.assertIn("        action: 'till_soil'", text)

    def test_redstone_steps(self) -> None:
        units = [
            sources.Unit("you need a lever and some redstone dust", "t"),
            sources.Unit("place the lever on the block to power the piston", "t"),
            sources.Unit("put a repeater after three blocks to add delay", "t"),
        ]
        result = tasklib.learn(units, "redstone")[0]
        actions = [step.action for step in result.steps]
        self.assertIn("gather_tools", actions)
        self.assertIn("power_source", actions)
        self.assertIn("add_delay", actions)
        self.assertIn("REPEATER", result.tools)

    def test_brewing_steps(self) -> None:
        units = [
            sources.Unit("craft a brewing stand with a blaze rod and cobblestone", "t"),
            sources.Unit("fill the glass bottle with water", "t"),
            sources.Unit("add nether wart to make an awkward potion", "t"),
            sources.Unit("then add gunpowder for a splash potion", "t"),
        ]
        result = tasklib.learn(units, "brewing")[0]
        actions = [step.action for step in result.steps]
        self.assertIn("make_stand", actions)
        self.assertIn("fill_bottles", actions)
        self.assertIn("base_potion", actions)
        self.assertIn("make_splash", actions)
        self.assertIn("GLASS_BOTTLE", result.tools)


class PlanMergeTests(unittest.TestCase):
    def test_merge_replaces_one_task_and_keeps_the_rest(self) -> None:
        farm = tasklib.learn(sources.load(str(FARMING)), "farming")
        existing = tasklib.to_yaml(farm)
        units = [sources.Unit("mine the ore with a pickaxe and a torch", "t"),
                 sources.Unit("strip mine at y level minus fifty eight", "t")]
        merged = tasklib.merge_plan(existing, tasklib.learn(units, "mining"))
        self.assertEqual(merged.count("  farming:"), 1)
        self.assertEqual(merged.count("  mining:"), 1)
        again = tasklib.merge_plan(merged, farm)
        self.assertEqual(again.count("  farming:"), 1)
        self.assertIn("  mining:", again)

    def test_merge_creates_the_tasks_section(self) -> None:
        text = tasklib.merge_plan("", tasklib.learn(sources.load(str(FARMING)), "farming"))
        self.assertTrue(text.startswith("tasks:\n  farming:\n"))


class VideoTests(unittest.TestCase):
    def test_speech_rows_become_text_units(self) -> None:
        class Segment:
            text = " first you need a hoe"
            start = 65.0

        class Model:
            def transcribe(self, path, **kwargs):
                return [Segment()], None

        class Module:
            WhisperModel = staticmethod(lambda *args, **kwargs: Model())

        with tempfile.NamedTemporaryFile(suffix=".mp4") as handle:
            with mock.patch.object(video, "_backend", return_value=("faster", Module)):
                rows = video.transcribe(handle.name, handle.name, video.VideoOptions())
        self.assertEqual(rows, [("speech", "first you need a hoe", "01:05")])

    def test_video_file_goes_through_the_video_reader(self) -> None:
        with tempfile.NamedTemporaryFile(suffix=".mp4") as handle:
            with mock.patch("dataminer.video.load_video",
                            return_value=([("speech", "farm wheat", "00:01")], [])):
                units = sources.load(handle.name)
        self.assertEqual(units[0].text, "farm wheat")
        self.assertEqual(units[0].kind, "speech")

    def test_stamp(self) -> None:
        self.assertEqual(video.stamp(0), "00:00")
        self.assertEqual(video.stamp(75.4), "01:15")
        self.assertEqual(video.stamp(3675), "1:01:15")

    def test_screen_lines_filter_noise(self) -> None:
        lines = video.screen_lines(["wheat farm", "wheat farm", "|", ":::", "you need 4 blocks"])
        self.assertEqual(lines, ["wheat farm", "you need 4 blocks"])

    def test_speech_without_a_whisper_package_says_what_to_install(self) -> None:
        with mock.patch.object(video, "_backend", return_value=None):
            with self.assertRaises(video.VideoError) as caught:
                video.transcribe(str(FARMING), "x", video.VideoOptions())
        self.assertIn("faster-whisper", str(caught.exception))

    def test_video_with_nothing_to_read_raises(self) -> None:
        options = video.VideoOptions(speech=False, screen=False)
        with self.assertRaises(video.VideoError):
            video.load_video(str(FARMING), "x", options)

    def test_notes_are_kept_when_one_part_fails(self) -> None:
        options = video.VideoOptions(speech=True, screen=True)
        with mock.patch.object(video, "transcribe", return_value=[("speech", "farm wheat", "00:01")]), \
                mock.patch.object(video, "ocr", side_effect=video.VideoError("no tesseract")):
            rows, notes = video.load_video(str(FARMING), "x", options)
        self.assertEqual(rows, [("speech", "farm wheat", "00:01")])
        self.assertEqual(notes, ["no tesseract"])


class CliTests(unittest.TestCase):
    def test_mine_writes_yaml_and_jsonl(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            yaml_path = Path(tmp) / "learned.yml"
            jsonl_path = Path(tmp) / "events.jsonl"
            code = main(["mine", str(PVP), str(CHAT), "-n", "MinedDemo",
                         "-o", str(yaml_path), "--jsonl", str(jsonl_path)])
            self.assertEqual(code, 0)
            self.assertIn("name: 'MinedDemo'", yaml_path.read_text(encoding="utf-8"))
            self.assertGreater(len(jsonl_path.read_text(encoding="utf-8").splitlines()), 10)

    def test_mine_writes_import_file(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            code = main(["mine", str(PVP), "-n", "My Player", "--data-dir", tmp])
            self.assertEqual(code, 0)
            written = Path(tmp) / "My_Player.yml"
            self.assertIn("name: 'My Player'", written.read_text(encoding="utf-8"))

    def test_learn_writes_task_plan(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            out = Path(tmp) / "tasks.yml"
            steps = Path(tmp) / "steps.jsonl"
            code = main(["learn", str(FARMING), "--task", "farming",
                         "-o", str(out), "--jsonl", str(steps)])
            self.assertEqual(code, 0)
            text = out.read_text(encoding="utf-8")
            self.assertIn("  farming:", text)
            self.assertIn("confidence:", text)
            self.assertTrue(steps.read_text(encoding="utf-8").strip().startswith("{"))

    def test_learn_without_a_task_fails_clearly(self) -> None:
        code = main(["learn", str(CHAT), "--task", "farming", "-o", "/dev/null"])
        self.assertEqual(code, 1)

    def test_from_list_reads_every_line(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            listing = Path(tmp) / "list.txt"
            listing.write_text(f"# my videos\n{PVP}\n\n{CHAT}\n", encoding="utf-8")
            out = Path(tmp) / "learned.yml"
            code = main(["mine", "--from", str(listing), "-n", "ListDemo", "-o", str(out)])
            self.assertEqual(code, 0)
            self.assertIn("name: 'ListDemo'", out.read_text(encoding="utf-8"))

    def test_learn_merge_grows_one_plan(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            plan = Path(tmp) / "plan.yml"
            self.assertEqual(main(["learn", str(FARMING), "--task", "farming",
                                   "-o", str(plan)]), 0)
            self.assertEqual(main(["learn", str(FARMING), "--task", "farming",
                                   "--merge", str(plan)]), 0)
            text = plan.read_text(encoding="utf-8")
            self.assertEqual(text.count("  farming:"), 1)

    def test_thin_data_gets_a_note(self) -> None:
        events = extract([sources.Unit("strafe left", "t")])
        text = cli._event_report(events, profiles.build("Thin", events), 1)
        self.assertIn("100+ samples", text)

    def test_low_confidence_gets_a_note(self) -> None:
        weak = tasklib.TaskResult(tasklib.TASK_BY_ID["farming"], 2, 0.1, [], [])
        self.assertIn("low confidence", cli._task_report([weak]))


if __name__ == "__main__":
    unittest.main()
