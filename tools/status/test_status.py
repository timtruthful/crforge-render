#!/usr/bin/env python3
"""The status summary's rules. Usage: python3 -I tools/status/test_status.py (no game data or network)."""
import contextlib
import io
import json
import os
import shutil
import subprocess
import sys
import tempfile
import unittest

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

import status

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

PARITY = """# Parity

## States

| State | Meaning |
|---|---|
| `matched` | Agrees with its stated reference |
| `unknown` | Open |

### Units

| Subject | State | What is matched | What is not, and what is missing | Provenance |
|---|---|---|---|---|
| `king-attack` | tracked-gap | Nothing | Follow-up: [#53](https://github.com/o/r/issues/53) | `king-tower` |
| `camera` | approximated | The factors | Issue #43 and #74; see [the actors](#the-3d-actors) and `&#124;` | `arena-camera` |
| `audio-deploy-timer`, `audio-emotes` | tracked-gap | Nothing | Not read | none yet |
| `sim-parity` (W-20 gate 1) | matched | Held | Only the traces | `w20-gates` |
| `river` | aproximated | A typo in the state | | |

| Gate | W-20 | Traces |
|---|---|---|
| `SimTracesTest` | 1 | every trace |
"""

EFFECTS = """# Effects

| Subject | State | What holds | What is missing | Provenance |
|---|---|---|---|---|
| `projectile-trail` | approximated | Runs | (#80) | `effects-trail` |
| `screen-shake` | tracked-gap | 62 effects | No shake | `effects-bake` |
"""

ENTRIES = """# Parity

## Format

```
#### `example`

**State:** matched
```

### Units

Prose about the section, naming #99, which no entry holds.

#### `king-attack`

**State:** tracked-gap

**What is matched:** Nothing

**What is not, and what is missing:** Follow-up: [#53](https://github.com/o/r/issues/53)

A second paragraph, naming issue #54; see [the actors](#the-3d-actors).

**Provenance:** `king-tower`

#### `audio-deploy-timer`, `audio-emotes`

**State:** `approximated`

#### `sim-parity` (W-20 gate 1)

**State:** matched

**What holds:** Held (#7)

### Not an entry

No state line follows this heading, so it holds no row, and #8 belongs to none.

| Subject | State | What is matched | What is not, and what is missing | Provenance |
|---|---|---|---|---|
| `camera` | approximated | The factors | Issue #43 | `arena-camera` |
"""


def issue(number, labels=(), milestone=None, body="", title=None, state="OPEN"):
    return {"number": number, "title": title or f"issue {number}", "state": state,
            "labels": [{"name": l} for l in labels], "body": body,
            "milestone": {"title": milestone, "number": {"2D": 2, "Sound": 4}.get(milestone, 9)} if milestone else None}


class ParityTest(unittest.TestCase):
    def test_reads_only_subject_state_tables(self):
        rows = status.parse_parity(PARITY, "README.md")
        self.assertEqual([r.ids for r in rows], [("king-attack",), ("camera",), ("audio-deploy-timer", "audio-emotes"),
                                                 ("sim-parity",), ("river",)])
        self.assertEqual([r.state for r in rows], ["tracked-gap", "approximated", "tracked-gap", "matched", "aproximated"])
        self.assertEqual(rows[0].line, 14)

    def test_a_row_names_issues_by_number_or_link_not_anchors_or_entities(self):
        rows = status.parse_parity(PARITY, "README.md")
        self.assertEqual(rows[0].issues, {53})
        self.assertEqual(rows[1].issues, {43, 74})
        self.assertEqual(rows[2].issues, frozenset())

    def test_a_table_ends_at_the_first_line_that_is_not_one(self):
        rows = status.parse_parity(PARITY.replace("| `camera`", "\n| `camera`"), "README.md")
        self.assertEqual([r.ids[0] for r in rows], ["king-attack"])

    def test_reads_entries_from_their_heading_to_the_next_and_tables_beside_them(self):
        rows = status.parse_parity(ENTRIES, "README.md")
        self.assertEqual([r.ids for r in rows], [("king-attack",), ("audio-deploy-timer", "audio-emotes"),
                                                 ("sim-parity",), ("camera",)])
        self.assertEqual([r.state for r in rows], ["tracked-gap", "approximated", "matched", "approximated"])
        self.assertEqual([r.line for r in rows], [15, 27, 31, 43])
        self.assertEqual([set(r.issues) for r in rows], [{53, 54}, set(), {7}, {43}])

    def test_state_problems_name_a_state_outside_the_list(self):
        rows = status.parse_parity(PARITY, "README.md")
        self.assertEqual([r.ids for r in status.state_problems(rows)], [("river",)])

    def test_every_committed_row_has_a_state_from_the_list(self):
        rows = status.parity_rows(os.path.join(ROOT, "docs", "parity"))
        self.assertGreater(len(rows), 100)
        self.assertEqual({r.file for r in rows} >= {"README.md", "effects.md", "audio.md"}, True)
        self.assertEqual([(r.file, r.line, r.state) for r in status.state_problems(rows)], [])
        self.assertTrue(all(r.ids and all(r.ids) for r in rows))


class IssueTest(unittest.TestCase):
    def rows(self):
        return status.parse_parity(PARITY, "README.md") + status.parse_parity(EFFECTS, "effects.md")

    def test_parity_lines_name_row_ids_in_any_of_their_forms(self):
        body = "Text with `facing` in it.\n\nParity: `king-attack`, `camera`\n- **Parity:** `river`\n**Parity**: `x`"
        self.assertEqual(status.parity_named(body), ["king-attack", "camera", "river", "x"])
        self.assertEqual(status.parity_named("No line here; `king-attack` alone is not a link"), [])
        self.assertEqual(status.parity_named(None), [])

    def test_a_fidelity_issue_and_its_row_name_each_other(self):
        issues = status.normalise([issue(53, ["rendering", "gaps"], "2D", "Parity: `king-attack`"),
                                   issue(80, ["effects", "gaps"], "Effects", "Parity: `projectile-trail`")])
        self.assertEqual(status.link_problems(issues, self.rows()), [])

    def test_link_problems_name_what_is_missing(self):
        issues = status.normalise([
            issue(1, ["gaps"], "2D", "No line"),
            issue(2, ["gaps"], "2D", "Parity: `no-such-row`"),
            issue(3, ["gaps"], "2D", "Parity: `screen-shake`, `camera`"),
            issue(43, ["gaps"], "2D", "Parity: `camera`"),
        ])
        problems = [(i.number, p) for i, p in status.link_problems(issues, self.rows())]
        self.assertEqual(problems, [
            (1, "names no parity row: add a `Parity:` line naming its row id"),
            (2, "names `no-such-row`, which no parity row has"),
            (3, "names `screen-shake` (effects.md), whose row does not name #3"),
            (3, "names `camera` (README.md), whose row does not name #3"),
        ])

    def test_only_fidelity_issues_are_held_to_a_row(self):
        issues = status.normalise([issue(68, ["enhancement", "assets"], "Assets and packaging"),
                                   issue(91, ["bug", "rendering"], "2D"),
                                   issue(40, [], "Assets and packaging")])
        self.assertEqual(status.link_problems(issues, self.rows()), [])

    def test_an_issue_a_commit_closes_is_not_held_to_a_row(self):
        issues = status.normalise([issue(45, ["gaps"], "Version moves", "No line")])
        self.assertEqual(status.link_problems(issues, self.rows(), closed={45}), [])

    def test_normalise_keeps_open_issues_sorted(self):
        issues = status.normalise([issue(9, ["b", "a"]), issue(3, state="CLOSED"), issue(2, milestone="2D")])
        self.assertEqual([(i.number, i.labels, i.milestone, i.milestone_number) for i in issues],
                         [(2, (), "2D", 2), (9, ("a", "b"), None, None)])


class ClosedByTest(unittest.TestCase):
    def test_closing_keywords_each_name_their_own_issue(self):
        log = "feat: x (#61)\n\nCloses #45, closes #46, closes #47.\n\nFixes #28. Resolved: #7\nfix #9\nRefs #62\nPart of #65\n#64"
        self.assertEqual(status.closed_by(log), {45, 46, 47, 28, 7, 9})

    def test_a_negated_close_does_not_count(self):
        self.assertEqual(status.closed_by("Refs #64. This does not close #64, and won't fix #72. Closes #41's part"), {41})

    def test_no_log_closes_nothing(self):
        self.assertEqual(status.closed_by(""), set())
        self.assertEqual(status.closed_by(None), set())


class ReportTest(unittest.TestCase):
    def setUp(self):
        self.rows = status.parse_parity(PARITY, "README.md") + status.parse_parity(EFFECTS, "effects.md")

    def test_counts_rows_and_issues_and_lists_what_a_commit_closes(self):
        issues = status.normalise([
            issue(53, ["rendering", "gaps"], "2D", "Parity: `king-attack`"),
            issue(91, ["bug", "rendering"], "2D"),
            issue(48, ["audio", "gaps"], "Sound", "Parity: `audio-emotes`"),
            issue(30, ["hud"], None),
        ])
        text, ok = status.report(self.rows, issues, closed={30}, ref="`abc1234`")
        self.assertFalse(ok)
        self.assertIn("from `docs/parity/` at `abc1234`", text)
        self.assertIn("| `README.md` | 1 | 2 | 1 | 0 | 0 | 5 |", text)
        self.assertIn("| `effects.md` | 0 | 1 | 1 | 0 | 0 | 2 |", text)
        self.assertIn("| All | 1 | 3 | 2 | 0 | 0 | 7 |", text)
        self.assertLess(text.index("| `README.md`"), text.index("| `effects.md`"))
        self.assertIn("| 2D | 2 | 1 | 1 |\n| Sound | 1 | 0 | 1 |\n| No milestone | 1 | 0 | 0 |\n| All | 4 | 1 | 2 |", text)
        self.assertIn("| `rendering` | 2 |", text)
        self.assertIn("| no label | 0 |", text)
        self.assertIn("Closes #30\n", text)
        self.assertNotIn("Closes #53", text)
        self.assertIn("#48 issue 48: names `audio-emotes` (README.md), whose row does not name #48", text)
        self.assertIn("- Open issues with a milestone: 1 without.\n  - #30 issue 30", text)
        self.assertIn("`README.md` line 18, `river`: `aproximated`", text)

    def test_all_clear(self):
        good = [r for r in self.rows if r.state != "aproximated"]
        issues = status.normalise([issue(53, ["gaps"], "2D", "Parity: `king-attack`")])
        text, ok = status.report(good, issues, closed=set())
        self.assertTrue(ok)
        self.assertIn("both ways: all.", text)
        self.assertIn("with a milestone: all.", text)
        self.assertIn("one of the list's: all.", text)
        self.assertIn("### Open, but closed by a commit on this branch\n\nNone.", text)

    def test_without_issues_it_still_reports_the_parity_rows(self):
        text, ok = status.report(self.rows, None, set(), issues_error="gh: not found")
        self.assertFalse(ok)
        self.assertIn("| All | 1 | 3 | 2 | 0 | 0 | 7 |", text)
        self.assertIn("Not read: gh: not found.", text)
        self.assertIn("### Checks\n\n- Parity rows whose state is one of the list's: 1 not.", text)
        self.assertNotIn("milestone", text)


class MainTest(unittest.TestCase):
    def test_reads_a_checkout_and_an_issues_file(self):
        tmp = tempfile.mkdtemp()
        self.addCleanup(shutil.rmtree, tmp)
        os.makedirs(os.path.join(tmp, "docs", "parity"))
        with open(os.path.join(tmp, "docs", "parity", "README.md"), "w") as f:
            f.write(PARITY.replace("| `river` | aproximated", "| `river` | approximated"))
        git = ["git", "-C", tmp, "-c", "user.name=t", "-c", "user.email=t@example.invalid", "-c", "commit.gpgsign=false"]
        subprocess.run(git[:3] + ["init", "-q"], check=True)
        subprocess.run(git + ["add", "."], check=True)
        subprocess.run(git + ["commit", "-q", "-m", "fix: a thing\n\nFixes #91"], check=True)
        issues = os.path.join(tmp, "issues.json")
        with open(issues, "w") as f:
            json.dump([issue(91, ["bug"], "2D"), issue(53, ["gaps"], "2D", "Parity: `king-attack`")], f)

        out = io.StringIO()
        with contextlib.redirect_stdout(out):
            code = status.main(["--root", tmp, "--issues", issues, "--check"])
        self.assertEqual(code, 0, out.getvalue())
        self.assertIn("Closes #91\n", out.getvalue())
        self.assertIn("| All | 1 | 2 | 2 | 0 | 0 | 5 |", out.getvalue())

        with open(issues, "w") as f:
            json.dump([issue(53, ["gaps"], None, "Parity: `camera`")], f)
        out = io.StringIO()
        with contextlib.redirect_stdout(out):
            self.assertEqual(status.main(["--root", tmp, "--issues", issues, "--check"]), 1)
            self.assertEqual(status.main(["--root", tmp, "--issues", issues]), 0)

    def test_an_unreadable_issues_file_is_reported_not_raised(self):
        issues, error = status.read_issues(ROOT, path=os.path.join(tempfile.gettempdir(), "no-such-file.json"))
        self.assertIsNone(issues)
        self.assertIn("FileNotFoundError", error)


if __name__ == "__main__":
    unittest.main()
