#!/usr/bin/env python3
"""The migration tools' rules. Usage: python3 -I tools/migration/test_migration.py (no game data needed)."""
import contextlib
import hashlib
import http.client
import io
import json
import os
import shutil
import sqlite3
import sys
import tempfile
import unittest
from unittest import mock
import zipfile

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

import cdn_package
import committed
import ledger
import pins
import rehearse

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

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

### t-005: database rows
- source: scdb:`sc3d/chr_prefab_<name>` (`model`)
- source:
    - table: `assets.scdb`:`AssetASMData`, for example `sc3d/anim/asm_archer`
    - table: `csv_client/sounds.csv`: rows that `assets.scdb` does not name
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
        self.assertEqual([e.id for e in self.entries], ["t-001", "t-002", "t-003", "t-004", "t-005"])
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
        self.assertEqual(out[-2:], ["## entries that cite no game file or database row: 1", "test.md t-003  code only"])

    def test_the_real_ledger_parses_and_every_locked_file_is_listed(self):
        root = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
        entries = ledger.read_ledger(root)
        self.assertGreater(len(entries), 100)
        self.assertEqual(len({e.key for e in entries}), len(entries), "entry ids repeat within a file")
        locks = ledger.read_locks(root)
        self.assertTrue(all(locks.values()))


def database(path, rows):
    """An assets.scdb of the package's schema: rows is {path: (assetType, uuid, meta data, asset data)}."""
    connection = sqlite3.connect(path)
    connection.execute(
        "CREATE TABLE meta(path TEXT PRIMARY KEY, assetType TEXT, shortid INTEGER, assetFilename TEXT, uuid TEXT,"
        " tags TEXT, data BLOB, format INTEGER, isbundle INTEGER, parent TEXT)"
    )
    connection.execute("CREATE TABLE asset(path TEXT PRIMARY KEY, data BLOB, extref TEXT, format INTEGER)")
    for name, (kind, uuid, meta, asset) in rows.items():
        connection.execute("INSERT INTO meta(path, assetType, uuid, data, format) VALUES (?, ?, ?, ?, 0)", (name, kind, uuid, meta))
        connection.execute("INSERT INTO asset(path, data, format) VALUES (?, ?, 0)", (name, asset))
    connection.commit()
    connection.close()
    return path


class Scdb(unittest.TestCase):
    def setUp(self):
        self.root = repo({})
        self.entries = ledger.read_ledger(self.root)
        self.old = database(os.path.join(self.root, "old.scdb"), {
            "sc3d/chr_prefab_archer": ("Prefab", "u1", b"m", b"a"),
            "sc3d/anim/asm_archer": ("AssetASMData", "u2", b"m", b"a"),
            "logic/gone": ("Logic", "u3", b"m", b"a"),
        })
        self.new = database(os.path.join(self.root, "new.scdb"), {
            "sc3d/chr_prefab_archer": ("Prefab", "u1", b"m2", b"a"),
            "sc3d/anim/asm_archer": ("AssetASMData", "u9", b"m", b"a2"),
            "soundbanks/new": ("Bank", "u4", b"m", b"a"),
        })

    def test_rows_are_read_from_source_lines_that_name_the_database(self):
        rows = {e.id: e.rows for e in self.entries}
        self.assertEqual(rows["t-005"], ["sc3d/chr_prefab_*", "sc3d/anim/asm_archer"])
        self.assertEqual(rows["t-001"], [])

    def test_a_row_diff_names_each_moved_field_and_the_entries_that_cite_the_row(self):
        out = ledger.cmd_scdb(type("A", (), {"old": self.old, "new": self.new, "root": self.root}), {}, self.entries)
        self.assertEqual(out[0], "assets.scdb: 3 rows, then 3; changed 2 (meta.data in 1), added 1, removed 1")
        at = out.index("sc3d/anim/asm_archer")
        self.assertEqual(out[at + 1 : at + 3], ["  fields: asset.data, meta.uuid", "  entries: test.md t-005"])
        at = out.index("sc3d/chr_prefab_archer")
        self.assertEqual(out[at + 1], "  fields: meta.data")
        self.assertIn("## by top folder: logic 1, sc3d 2, soundbanks 1", out)
        self.assertIn("test.md t-005  (2; derived on 16.635.3)", out)

    def test_a_split_and_a_container_read_as_the_database_they_hold(self):
        with open(self.old, "rb") as f:
            plain = f.read()
        split = os.path.join(self.root, "split.apk")
        with zipfile.ZipFile(split, "w") as apk:
            apk.writestr("assets/assets.scdb", plain)
        self.assertEqual(ledger.read_rows(split, self.root), ledger.read_rows(self.old, self.root))
        try:
            from compression import zstd
        except ImportError:
            self.skipTest("no zstd in this Python's standard library")
        packed = zstd.compress(plain)
        container = os.path.join(self.root, "container.scdb")
        with open(container, "wb") as f:
            f.write(b"scdb" + __import__("struct").pack("<4I", 1, 1, len(packed), len(plain)) + bytes(16) + packed)
        self.assertEqual(ledger.read_rows(container, self.root), ledger.read_rows(self.old, self.root))


def split_with(files, listing, assetdbhash):
    """A split holding assets/<name> for each file, a packed listing and an .assetdbhash."""
    path = os.path.join(tempfile.mkdtemp(), "split.apk")
    with zipfile.ZipFile(path, "w") as apk:
        for name, data in files.items():
            apk.writestr("assets/" + name, data)
        apk.writestr("assets/fingerprint.json", json.dumps({"files": listing, "sha": "x", "version": "1"}))
        apk.writestr("assets/.assetdbhash", assetdbhash)
    return path


class Pins(unittest.TestCase):
    FILES = {"a.csv": b"a", "sc/b.sc": b"b", "assets.scdb": b"db", "shaders/s.shader": b"s", "settings.csv": b"x"}

    def listing(self):
        # One entry with no file in the package (the 6,685 `.json` entries of VM-07).
        return [
            {"file": "a.csv", "sha": hashlib.sha1(b"a").hexdigest()},
            {"file": "gone.json", "sha": "0" * 40},
            {"file": "sc/b.sc", "sha": hashlib.sha1(b"b").hexdigest()},
        ]

    def found(self, files=None, listing=None):
        with zipfile.ZipFile(split_with(files or self.FILES, listing or self.listing(), "f" * 40)) as apk:
            return pins.read_package(apk)

    def test_the_content_sha_is_the_listing_in_cdn_form(self):
        found = self.found()
        self.assertEqual([f["file"] for f in found["cdn"]], ["assets.scdb", "a.csv", "sc/b.sc"])
        expected = hashlib.sha1(("f" * 40 + hashlib.sha1(b"a").hexdigest() + hashlib.sha1(b"b").hexdigest()).encode()).hexdigest()
        self.assertEqual(found["sha"], expected)
        self.assertEqual(found["mismatched"], [])

    def test_the_files_no_listing_vouches_for_are_the_client_bound_ones(self):
        found = self.found()
        self.assertEqual(sorted(found["unlisted"]), [".assetdbhash", "fingerprint.json", "settings.csv", "shaders/s.shader"])
        self.assertEqual(found["scdb"], pins.short_sha(b"db"))

    def test_a_package_is_refused_on_its_listing_its_content_sha_or_its_client_files(self):
        found = self.found()
        version = {"dataVersion": "1", "contentSha": found["sha"]}
        lock = {"assetsScdb": found["scdb"], "clientFiles": dict(found["unlisted"])}
        self.assertEqual(pins.check_package(version, lock, found), [])
        self.assertEqual(len(pins.check_package(dict(version, contentSha="0"), lock, found)), 1)
        moved = self.found(files=dict(self.FILES, **{"shaders/s.shader": b"t", "sc/b.sc": b"c"}))
        problems = pins.check_package(version, lock, moved)
        self.assertTrue(any("do not match the package's own listing, such as sc/b.sc" in p for p in problems), problems)
        self.assertTrue(any("1 client-bound files changed" in p for p in problems), problems)

    def test_tables_and_the_fork_are_held_to_the_version(self):
        version = {"dataVersion": "16.635.3", "contentSha": "dae6"}
        tables, fork = tempfile.mkdtemp(), tempfile.mkdtemp()
        self.assertTrue(pins.check_tables(tables, version)[0].endswith("nothing says what they were built from"))
        with open(os.path.join(tables, "build.properties"), "w") as f:
            f.write("content_sha=dae6\ndata_version=16.635.3\n")
        self.assertEqual(pins.check_tables(tables, version), [])
        self.assertEqual(len(pins.check_tables(tables, dict(version, contentSha="0"))), 1)
        with open(os.path.join(fork, "crforge-data.lock"), "w") as f:
            f.write("# c\nversion=16.635.8\ncompatible=16.635.3 16.635.8\n")
        self.assertEqual(pins.check_fork(fork, version), [])
        self.assertEqual(len(pins.check_fork(fork, dict(version, dataVersion="16.402.20"))), 1)

    def test_every_lock_in_the_repository_names_the_version_under_work(self):
        version = pins.read_version(ROOT)
        self.assertEqual(pins.check_locks(ROOT, version), [])
        self.assertEqual(sorted(set(pins.LOCKS) - {pins.PACKAGE_LOCK, pins.BASELINE}), sorted(ledger.LOCKS.values()))


class CdnPackage(unittest.TestCase):
    """A package assembled from a content set the CDN serves: a fake CDN in a folder, by file://."""

    FILES = {"a.csv": b"a", "sc/b.sc": b"b"}

    def setUp(self):
        try:
            from compression import zstd
        except ImportError:
            self.skipTest("no zstd in this Python's standard library")
        self.root = tempfile.mkdtemp()
        with open(database(os.path.join(self.root, "db.sqlite"), {"sc3d/x": ("Prefab", "u", b"m", b"a")}), "rb") as f:
            self.plain = f.read()
        packed = zstd.compress(self.plain)
        container = b"scdb" + __import__("struct").pack("<4I", 1, 1, len(packed), len(self.plain)) + bytes(16) + packed
        self.served = dict(self.FILES, **{"assets.scdb": container})
        self.cdn = os.path.join(self.root, "cdn")

    def serve(self, files=None, listing=None, sha=None):
        files = files or self.served
        entries = listing or [{"file": "assets.scdb", "sha": hashlib.sha1(files["assets.scdb"]).hexdigest()}] + [
            {"file": n, "sha": hashlib.sha1(d).hexdigest()} for n, d in files.items() if n != "assets.scdb"]
        content = sha or pins.content_sha(entries)
        for name, data in files.items():
            path = os.path.join(self.cdn, content, *name.split("/"))
            os.makedirs(os.path.dirname(path), exist_ok=True)
            with open(path, "wb") as f:
                f.write(data)
        with open(os.path.join(self.cdn, content, "fingerprint.json"), "w") as f:
            json.dump({"files": entries, "sha": content, "version": "17.456.261206"}, f)
        return content

    def assemble(self, content, name="p.xapk"):
        out = os.path.join(self.root, name)
        args = ["--content-sha", content, "--out", out, "--work", os.path.join(self.root, "work"),
                "--base", "file://" + self.cdn, "--threads", "2"]
        with contextlib.redirect_stdout(io.StringIO()), contextlib.redirect_stderr(io.StringIO()):
            return cdn_package.main(args), out

    def test_the_package_holds_the_content_as_a_client_package_does_and_is_that_content(self):
        content = self.serve()
        code, out = self.assemble(content)
        self.assertEqual(code, 0)
        inner = pins.read_version(ROOT)["innerApk"]
        with zipfile.ZipFile(out) as package:
            self.assertEqual(package.namelist(), [inner])
            split = os.path.join(self.root, "split.apk")
            with open(split, "wb") as f:
                f.write(package.read(inner))
        with zipfile.ZipFile(split) as apk:
            self.assertEqual(sorted(apk.namelist()), ["assets/.assetdbhash", "assets/a.csv", "assets/assets.scdb",
                                                      "assets/fingerprint.json", "assets/sc/b.sc"])
            self.assertEqual(apk.read("assets/assets.scdb"), self.plain)
            self.assertEqual(apk.read("assets/.assetdbhash").decode(), hashlib.sha1(self.served["assets.scdb"]).hexdigest())
            found = pins.read_package(apk)
        self.assertEqual((found["sha"], found["mismatched"]), (content, []))
        self.assertEqual(sorted(found["unlisted"]), [".assetdbhash", "fingerprint.json"])
        # Run again from the work folder's checked copies: the same bytes.
        code, again = self.assemble(content, "q.xapk")
        with open(out, "rb") as a, open(again, "rb") as b:
            self.assertEqual(a.read(), b.read())

    def test_a_file_that_is_not_its_listed_bytes_is_refused(self):
        content = self.serve()
        with open(os.path.join(self.cdn, content, "a.csv"), "wb") as f:
            f.write(b"tampered")
        self.assertEqual(self.assemble(content)[0], 1)

    def test_a_listing_that_is_not_its_content_sha_or_names_an_unsafe_path_is_refused(self):
        self.assertEqual(self.assemble(self.serve(sha="0" * 40))[0], 1)
        entries = [{"file": "../x", "sha": "0" * 40}]
        self.assertEqual(self.assemble(self.serve(files=self.served, listing=entries))[0], 1)


class CdnFetch(unittest.TestCase):
    """A fetch retries a body cut short, as it retries a dropped connection, up to RETRIES tries."""

    def run_fetch(self, outcomes):
        calls = []

        class Response:
            def __init__(self, outcome):
                self.outcome = outcome

            def __enter__(self):
                return self

            def __exit__(self, *exc):
                return False

            def read(self):
                if isinstance(self.outcome, Exception):
                    raise self.outcome
                return self.outcome

        def urlopen(url, timeout):
            calls.append(url)
            return Response(outcomes[min(len(calls), len(outcomes)) - 1])

        with mock.patch.object(cdn_package.urllib.request, "urlopen", urlopen), \
                mock.patch.object(cdn_package.time, "sleep", lambda s: None):
            try:
                return cdn_package.fetch("https://cdn.invalid/x"), len(calls)
            except cdn_package.Refused as refused:
                return refused, len(calls)

    def test_a_body_cut_short_is_fetched_again(self):
        cut = http.client.IncompleteRead(b"par", 4)
        self.assertEqual(self.run_fetch([cut, cut, b"data"]), (b"data", 3))

    def test_a_body_cut_short_every_time_is_refused_after_the_retries(self):
        got, calls = self.run_fetch([http.client.IncompleteRead(b"", 4)])
        self.assertIsInstance(got, cdn_package.Refused)
        self.assertIn("IncompleteRead", got.args[0])
        self.assertEqual(calls, cdn_package.RETRIES)


class VersionReaders(unittest.TestCase):
    """version-constants: the readers return what version.properties holds, whatever it holds."""
    TEXT = "# the version under work\ndataVersion=9.9.9\ncontentSha=abc\npackage=x.xapk\ninnerApk=split_9.apk\n"

    def write(self, text):
        folder = tempfile.mkdtemp()
        self.addCleanup(shutil.rmtree, folder)
        path = os.path.join(folder, pins.VERSION)
        with open(path, "w", encoding="utf-8") as f:
            f.write(text)
        return folder, path

    def test_pins_reads_each_value(self):
        folder, _ = self.write(self.TEXT)
        self.assertEqual(pins.read_version(folder),
                         {"dataVersion": "9.9.9", "contentSha": "abc", "package": "x.xapk", "innerApk": "split_9.apk"})

    def test_pins_refuses_a_missing_key(self):
        folder, _ = self.write(self.TEXT.replace("innerApk=split_9.apk\n", ""))
        with self.assertRaises(SystemExit) as raised:
            pins.read_version(folder)
        self.assertIn("innerApk", str(raised.exception))

    def test_the_bake_reads_the_same_values(self):
        sys.path.insert(0, os.path.join(ROOT, "tools", "bake"))
        try:
            import bake_roster
        except ImportError as e:
            self.skipTest("the bake's imports are missing: %s" % e)
        finally:
            sys.path.pop(0)
        _, path = self.write(self.TEXT)
        self.assertEqual(bake_roster.read_version(path)["innerApk"], "split_9.apk")
        self.assertEqual(bake_roster.read_version(path)["dataVersion"], "9.9.9")


class Rehearse(unittest.TestCase):
    FILES = {"a.png": "1", "b.json": "2"}

    def entry(self, files, code="c"):
        return {"code": code, "files": files, "tree": rehearse.tree_sha(files)}

    def test_an_unchanged_bake_must_reproduce_even_when_refreshing(self):
        moved = dict(self.FILES, **{"a.png": "9"})
        entry, failed, lines = rehearse.hold(self.entry(self.FILES), moved, "c", "env", "env", refresh=True)
        self.assertIsNone(entry)
        self.assertTrue(failed)
        self.assertIn("does not reproduce", lines[0])
        self.assertEqual(lines[1:], ["  changed a.png"])

    def test_a_changed_bake_is_refreshed_and_its_moved_files_listed(self):
        moved = {"a.png": "9", "c.png": "3"}
        entry, failed, lines = rehearse.hold(self.entry(self.FILES), moved, "c2", "env", "env", refresh=True)
        self.assertFalse(failed)
        self.assertEqual(entry, self.entry(moved, "c2"))
        self.assertEqual(lines[1:], ["  changed a.png", "  added c.png", "  removed b.json"])
        entry, failed, _ = rehearse.hold(self.entry(self.FILES), moved, "c", "env2", "env", refresh=True)
        self.assertEqual((entry["code"], failed), ("c", False))

    def test_identical_output_refreshes_only_a_moved_code_sha(self):
        self.assertEqual(rehearse.hold(self.entry(self.FILES), self.FILES, "c", "env", "env", refresh=True)[:2], (None, False))
        entry, failed, _ = rehearse.hold(self.entry(self.FILES), self.FILES, "c2", "env", "env", refresh=True)
        self.assertEqual((entry["code"], failed), ("c2", False))

    def test_without_refresh_any_difference_fails_and_nothing_is_written(self):
        entry, failed, lines = rehearse.hold(self.entry(self.FILES), {"a.png": "1"}, "c2", "env", "env", refresh=False)
        self.assertEqual((entry, failed), (None, True))
        self.assertIn("its scripts or lock changed since the baseline", lines[0])
        self.assertEqual(rehearse.hold(None, self.FILES, "c", "env", "env", refresh=False)[:2], (None, True))
        self.assertFalse(rehearse.hold(None, self.FILES, "c", "env", "env", refresh=True)[1])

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
        baseline = rehearse.load_baseline(rehearse.BASELINE)
        self.assertEqual(sorted(baseline["bakes"]), sorted(rehearse.BAKES))
        self.assertEqual(sorted(k for k in baseline if k != "bakes"), sorted(rehearse.HEADER_KEYS))
        for name, bake in baseline["bakes"].items():
            self.assertEqual(bake["tree"], rehearse.tree_sha(bake["files"]), name)

    def test_the_baseline_is_one_file_a_bake_and_a_header(self):
        folder = tempfile.mkdtemp()
        self.addCleanup(shutil.rmtree, folder)
        baseline = {"dataVersion": "9.9.9", "environment": "env", "package": "x.xapk",
                    "bakes": {"hud": {"code": "c", "files": {"a.png": "1"}, "tree": "t"},
                              "roster": {"code": "d", "files": {}, "tree": "u"}}}
        rehearse.save_baseline(folder, baseline)
        self.assertEqual(sorted(os.listdir(folder)), ["baseline.json", "hud.json", "roster.json"])
        self.assertEqual(rehearse.load_baseline(folder), baseline)
        with open(os.path.join(folder, "roster.json"), "rb") as f:
            roster = f.read()
        # Writing one bake's entry leaves every other bake's file as it was.
        baseline["bakes"]["hud"]["code"] = "c2"
        baseline["bakes"]["roster"]["code"] = "not written"
        rehearse.save_baseline(folder, baseline, ["hud"])
        with open(os.path.join(folder, "roster.json"), "rb") as f:
            self.assertEqual(f.read(), roster)
        self.assertEqual(rehearse.load_baseline(folder)["bakes"]["hud"]["code"], "c2")

    def test_a_file_that_is_no_bakes_entry_is_refused(self):
        folder = tempfile.mkdtemp()
        self.addCleanup(shutil.rmtree, folder)
        with open(os.path.join(folder, "efects.json"), "w", encoding="utf-8") as f:
            f.write("{}\n")
        with self.assertRaises(SystemExit):
            rehearse.load_baseline(folder)
        self.assertEqual(rehearse.load_baseline(os.path.join(folder, "absent")), {})


class Committed(unittest.TestCase):
    """committed-assets: what a clone loads is held to the bakes' baseline, pointers included."""

    def setUp(self):
        self.root = tempfile.mkdtemp()
        self.addCleanup(shutil.rmtree, self.root)
        with open(os.path.join(self.root, pins.VERSION), "w", encoding="utf-8") as f:
            f.write("dataVersion=9.9.9\ncontentSha=abc\npackage=x.xapk\ninnerApk=split_9.apk\n")
        for spec in rehearse.BAKES.values():
            for path in spec["code"]:
                full = os.path.join(self.root, path)
                os.makedirs(os.path.dirname(full) or self.root, exist_ok=True)
                if not os.path.exists(full):
                    with open(full, "w", encoding="utf-8") as f:
                        f.write(path)
        self.baseline = {"dataVersion": "9.9.9", "bakes": {}}
        for name in rehearse.BAKES:
            self.put(name, "a.png", b"art of " + name.encode())
        with contextlib.redirect_stdout(io.StringIO()):
            self.baseline = committed.write(self.root, self.baseline, list(rehearse.BAKES))

    def put(self, name, relative, data):
        path = os.path.join(committed.folder(self.root, name, "9.9.9"), relative)
        os.makedirs(os.path.dirname(path), exist_ok=True)
        with open(path, "wb") as f:
            f.write(data)
        return path

    def test_a_folder_written_to_the_baseline_checks_clean(self):
        self.assertEqual(committed.check(self.root, self.baseline), [])

    def test_a_pointer_is_held_by_the_sha_it_names(self):
        sha = hashlib.sha256(b"art of hud").hexdigest()
        self.put("hud", "a.png", committed.LFS_POINTER + ("oid sha256:%s\nsize 10\n" % sha).encode())
        self.assertEqual(committed.check(self.root, self.baseline), [])
        self.put("hud", "a.png", committed.LFS_POINTER + ("oid sha256:%s\nsize 10\n" % ("0" * 64)).encode())
        self.assertEqual(len(committed.check(self.root, self.baseline)), 1)

    def test_changed_extra_and_missing_files_are_each_named(self):
        self.put("roster", "a.png", b"other")
        self.put("roster", "sc/new.png", b"new")
        os.remove(os.path.join(committed.folder(self.root, "audio", "9.9.9"), "a.png"))
        problems = committed.check(self.root, self.baseline)
        self.assertTrue(any("roster" in p and "a.png differs" in p for p in problems), problems)
        self.assertTrue(any("sc/new.png is not in the baseline" in p for p in problems), problems)
        self.assertTrue(any("audio" in p and "a.png is missing" in p for p in problems), problems)

    def test_a_bake_whose_code_moved_since_its_output_is_stale(self):
        with open(os.path.join(self.root, rehearse.BAKES["effects"]["lock"]), "a", encoding="utf-8") as f:
            f.write("moved")
        problems = committed.check(self.root, self.baseline)
        self.assertTrue(any(p.startswith("effects:") and "write --only effects" in p for p in problems), problems)

    def test_another_version_is_refused(self):
        self.baseline["dataVersion"] = "1.0.0"
        self.assertTrue(any("version.properties" in p for p in committed.check(self.root, self.baseline)))

    def test_every_held_bake_has_a_committed_folder(self):
        self.assertEqual(sorted(committed.FOLDERS), sorted(rehearse.BAKES))

    def test_the_repository_holds_its_committed_assets_to_the_baseline(self):
        self.assertEqual(committed.check(ROOT, rehearse.load_baseline(rehearse.BASELINE)), [])


if __name__ == "__main__":
    unittest.main()
