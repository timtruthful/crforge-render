#!/usr/bin/env python3
"""The migration tools' rules. Usage: python3 -I tools/migration/test_migration.py (no game data needed)."""
import json
import os
import sys
import tempfile
import unittest

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

import ledger
import rehearse

LEDGER = """# Provenance: test

### t-001: a sprite
- decision: draw it.
- source:
    - asset: `sc/chr_{archer,knight}.sc`, clip `idle`
    - table: `assets/csv_logic/characters/*.toml`:`FileName`
    - libg: the draw call
- version: 16.635.3
- confidence: Known.

### t-002: atlases and a bare name
- source:
    - asset: `sc/<name>_<n>.sctx`, matched by file name
    - table: `effects.json`: `RenderableComponents`
    - table: `<dae6c6cc7e9126338da0c606e47e48a9ef80462c>/fingerprint.json`
- version: 16.635.3

### t-003: code only
- source:
    - libg: a routine
    - crforge: core/Foo.java:12
- version: 16.402.20

### t-004: a folder
- source:
    - table: `csv_logic/` rows, for example `csv_logic/characters/archer.toml`:`CHARACTER.Archer`
- version: 16.635.3
"""


def repo(locks):
    """A repository holding the ledger above and the given locks ({bake: {path: sha}})."""
    root = tempfile.mkdtemp()
    os.makedirs(os.path.join(root, "docs", "provenance"))
    with open(os.path.join(root, "docs", "provenance", "test.md"), "w", encoding="utf-8") as f:
        f.write(LEDGER)
    with open(os.path.join(root, "docs", "provenance", "README.md"), "w", encoding="utf-8") as f:
        f.write("### <decision-id>: <short decision>\n- source:\n    - asset:   <path inside the assets archive>\n")
    for bake, path in ledger.LOCKS.items():
        os.makedirs(os.path.dirname(os.path.join(root, path)), exist_ok=True)
        with open(os.path.join(root, path), "w", encoding="utf-8") as f:
            json.dump({"sources": locks.get(bake, {})}, f)
    return root


class Patterns(unittest.TestCase):
    def test_braces_expand_and_the_assets_prefix_goes(self):
        self.assertEqual(ledger.patterns_of("`sc/chr_{archer,knight}.sc`, clip `idle`"), ["sc/chr_archer.sc", "sc/chr_knight.sc"])
        self.assertEqual(ledger.patterns_of("`assets/csv_logic/characters/*.toml`:`FileName`"), ["csv_logic/characters/*.toml"])

    def test_placeholders_are_wildcards_and_a_cdn_sha_folder_is_dropped(self):
        self.assertEqual(ledger.patterns_of("`sc/<name>_<n>.sctx`, matched"), ["sc/*_*.sctx"])
        self.assertEqual(ledger.patterns_of("`<dae6c6cc…>/assets.scdb` (container)"), ["assets.scdb"])
        self.assertEqual(
            ledger.patterns_of("`062a11e0500c03cc041f123413b1ef1846b539a4/fingerprint.json` (16.635.8)"), ["fingerprint.json"]
        )

    def test_prose_is_not_a_path(self):
        self.assertEqual(ledger.patterns_of("the 45 files and atlases in the lock, read by the bake"), [])

    def test_a_bare_name_matches_in_any_folder_and_a_folder_matches_below_it(self):
        self.assertTrue(ledger.matches("effects.json", "legacy_vfx/effects.json"))
        self.assertFalse(ledger.matches("effects.json", "legacy_vfx/emitters.json"))
        self.assertTrue(ledger.matches("csv_logic/", "csv_logic/characters/archer.toml"))
        self.assertFalse(ledger.matches("csv_logic/", "csv_client/texts.csv"))


class Ledger(unittest.TestCase):
    def setUp(self):
        self.root = repo({"roster": {"assets/sc/chr_archer.sc": "a1", "assets/csv_logic/characters/archer.toml": "b1"},
                          "audio": {"csv_client/sounds.csv": "c1"}})
        self.locks, self.entries = ledger.read_locks(self.root), ledger.read_ledger(self.root)

    def test_entries_and_versions_are_read_and_the_readme_example_is_not(self):
        self.assertEqual([e.id for e in self.entries], ["t-001", "t-002", "t-003", "t-004"])
        self.assertEqual(self.entries[2].patterns, [])
        self.assertEqual(self.entries[2].version, "16.402.20")

    def test_a_file_reaches_its_bakes_and_every_entry_that_cites_it(self):
        self.assertEqual(ledger.bakes_of("sc/chr_archer.sc", self.locks), ["roster"])
        self.assertEqual([e.id for e in ledger.entries_of("csv_logic/characters/archer.toml", self.entries)], ["t-001", "t-004"])
        self.assertEqual([e.id for e in ledger.entries_of("sc/chr_archer_0.sctx", self.entries)], ["t-002"])

    def test_a_diff_lists_what_moved_joins_it_and_names_what_nothing_reads(self):
        old, new = os.path.join(self.root, "old.json"), os.path.join(self.root, "new.json")
        with open(old, "w") as f:
            json.dump({"files": [{"file": "sc/chr_archer.sc", "sha": "1"}, {"file": "sc/gone.sc", "sha": "2"}]}, f)
        with open(new, "w") as f:
            json.dump({"files": [{"file": "sc/chr_archer.sc", "sha": "9"}, {"file": "music/new.ogg", "sha": "3"}]}, f)
        args = type("A", (), {"old": old, "new": new})
        out = ledger.cmd_diff(args, self.locks, self.entries)
        self.assertEqual(out[0], "changed 1, added 1, removed 1")
        self.assertIn("test.md t-001  (1; derived on 16.635.3)", out)
        tail = out[out.index("## read by no bake and cited by no entry: 2") + 1 :]
        self.assertEqual(tail, ["music/new.ogg", "sc/gone.sc"])

    def test_the_index_lists_entries_no_file_reaches(self):
        out = ledger.cmd_index(None, self.locks, self.entries)
        self.assertEqual(out[-2:], ["## entries that cite no game file: 1", "test.md t-003  code only"])

    def test_the_real_ledger_parses_and_every_locked_file_is_listed(self):
        root = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
        entries = ledger.read_ledger(root)
        self.assertGreater(len(entries), 100)
        self.assertEqual(len({e.key for e in entries}), len(entries), "entry ids repeat within a file")
        locks = ledger.read_locks(root)
        self.assertTrue(all(locks.values()))


class Rehearse(unittest.TestCase):
    def test_compare_names_each_changed_added_and_removed_output(self):
        self.assertEqual(
            rehearse.compare({"a.png": "1", "b.json": "2", "c.png": "3"}, {"a.png": "1", "b.json": "9", "d.png": "4"}),
            (["b.json"], ["d.png"], ["c.png"]),
        )

    def test_tree_and_its_digest_do_not_depend_on_walk_order(self):
        folder = tempfile.mkdtemp()
        os.makedirs(os.path.join(folder, "sc"))
        for name, data in (("sc/b.png", b"b"), ("a.json", b"a")):
            with open(os.path.join(folder, name), "wb") as f:
                f.write(data)
        files = rehearse.tree(folder)
        self.assertEqual(list(files), ["a.json", "sc/b.png"])
        self.assertEqual(rehearse.tree_sha(files), rehearse.tree_sha(dict(reversed(list(files.items())))))

    def test_every_bake_names_files_that_exist(self):
        for name, spec in rehearse.BAKES.items():
            for path in [spec["script"], spec["lock"]] + spec["code"]:
                self.assertTrue(os.path.exists(os.path.join(rehearse.ROOT, path)), "%s: %s" % (name, path))

    def test_the_committed_baseline_covers_every_bake(self):
        with open(rehearse.BASELINE, encoding="utf-8") as f:
            baseline = json.load(f)
        self.assertEqual(sorted(baseline["bakes"]), sorted(rehearse.BAKES))
        for name, bake in baseline["bakes"].items():
            self.assertEqual(bake["tree"], rehearse.tree_sha(bake["files"]), name)


if __name__ == "__main__":
    unittest.main()
