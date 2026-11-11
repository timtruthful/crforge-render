#!/usr/bin/env python3
"""Joins a game-version diff to the provenance ledger: which bakes and which decisions a file feeds.

The ledger is docs/provenance/*.md (its README gives the entry format). Each entry's `asset:` and
`table:` source lines name game files, often as patterns (`sc/chr_*.sc`, `csv_logic/characters/*.toml`,
`sc/chr_{archer,knight}.sc`, `sc/<name>_<n>.sctx`). The locks under tools/ name every file each bake
reads, with its hash. This tool reads both, and never the game package.

  ledger.py deps <path>...       which bakes lock a file, and which entries cite it
  ledger.py diff <old> <new>     files changed, added and removed between two listings, each joined
                                 to its bakes and entries, then the entries to re-check
  ledger.py index                every locked file with its bakes and entries, then the entries that
                                 cite no game file (a file diff never reaches them)
  ledger.py scdb <old> <new>     assets.scdb row by row: each row changed, added and removed, with
                                 the fields that moved (meta.data counted apart), joined to the
                                 entries that cite the row, then the entries to re-check

A listing is a lock (tools/bake/*.lock.json, tools/audio/audio.lock.json: `sources`) or a content
fingerprint (`fingerprint.json`: `files[].file`, `files[].sha`). Paths are compared without the
package's `assets/` prefix. Lock hashes are SHA-256 prefixes (the 2D bakes) or SHA-1 (the audio bake)
and a fingerprint's are SHA-1, so diff two listings of the same kind: two of one bake's locks, or two
fingerprints.

Matching is by path text only, and is loose on purpose: `*` crosses `/`, a bare file name matches
that name in any folder, and a folder (`csv_logic/`) matches everything under it. It over-reports
rather than miss an entry. An entry that names its source only in prose, or by a code location
(`libg:`, `crforge:`), is not reached by any file and is listed apart by `index`
(docs/migration.md says when those are re-checked).

A fingerprint lists `assets.scdb` as one file, so `diff` reaches only the entries that cite the
database as a whole. `scdb` reads inside it (VM-10): each path's `meta` row (asset type, short id,
file name, uuid, tags, format, bundle flag, parent, and the SHA-1 of its `data`) and `asset` row
(the SHA-1 of its `data`, `extref`, `format`). An entry reaches a row when a source line of it that
mentions the database (`scdb:` or `assets.scdb`) names the row's path in backticks, with `<...>`
read as `*`. Either side of `scdb` is a database (plain SQLite, as the package holds it, or the
CDN's `scdb` container, unpacked with zstd; its XXH3 hash is not checked here, crforge's tables
check it), a split (`.apk`) or a raw package (`.xapk`, its split named in version.properties).

Usage: python3 -I tools/migration/ledger.py [--root <repo>] {deps,diff,index,scdb} ...
"""
import argparse
import fnmatch
import hashlib
import json
import os
import re
import shutil
import sqlite3
import struct
import sys
import tempfile
import zipfile
from collections import Counter
from pathlib import Path

LOCKS = {
    "roster": "tools/bake/roster.lock.json",
    "hud": "tools/bake/hud.lock.json",
    "effects": "tools/bake/effects.lock.json",
    "audio": "tools/audio/audio.lock.json",
    "3d": "tools/bake/3d.lock.json",
}
PROVENANCE = "docs/provenance"
# Extensions of the package's files, so that a bare name in prose is read as a file.
EXTENSIONS = (
    ".sc", ".sctx", ".csv", ".toml", ".json", ".bank", ".scdb", ".glb", ".rmat", ".ktx", ".shader",
    ".ogg", ".png", ".ttf", ".otf", ".tag", ".number",
)
ENTRY = re.compile(r"^### ([A-Za-z0-9][A-Za-z0-9_.-]*):\s*(.*)$")
SOURCE = re.compile(r"^\s+- (asset|table):\s*(.*)$")
# A line that may name a database row: a source line, or a `- source:` line that names it inline.
ROW_SOURCE = re.compile(r"^\s*- (?:source|asset|table):\s*(.*)$")
BACKTICKED = re.compile(r"`([^`]+)`")
VERSION = re.compile(r"^- version:\s*(.*)$")
# A path-like run: letters, digits and the pattern characters the ledger writes.
TOKEN = re.compile(r"[A-Za-z0-9_\-./*{}<>,]+")


def normalize(path):
    """A package path as listings and the ledger compare it: no `assets/` prefix, no leading `/`."""
    path = path.strip().lstrip("/")
    if path.startswith("assets/"):
        path = path[len("assets/") :]
    return path


def expand_braces(pattern):
    match = re.search(r"\{([^{}]*)\}", pattern)
    if not match:
        return [pattern]
    head, tail = pattern[: match.start()], pattern[match.end() :]
    return [p for choice in match.group(1).split(",") for p in expand_braces(head + choice + tail)]


def patterns_of(text):
    """The file patterns a source line names, normalized. Prose words are dropped."""
    found = []
    for raw in TOKEN.findall(text.replace("`", " ")):
        # `<dae6c6cc…>/fingerprint.json` reaches here as `>/fingerprint.json`: keep what follows.
        raw = raw.rsplit(">/", 1)[-1] if ">/" in raw and not raw.startswith("<") else raw
        raw = raw.strip(",.").lstrip(">")
        for token in expand_braces(raw) if "{" in raw else [raw]:
            token = re.sub(r"<[^<>]*>", "*", token)
            if "<" in token or ">" in token or "," in token:
                continue
            # `<sha>/fingerprint.json` spelled out: a content sha's folder on the CDN, not a path.
            token = normalize(re.sub(r"^[0-9a-f]{40}/", "", token))
            if not token or token in ("*", "/"):
                continue
            if token.endswith("/") or token.endswith(EXTENSIONS) or token.endswith("*"):
                if "/" in token or token.endswith(EXTENSIONS):
                    found.append(token)
    return sorted(set(found))


def rows_of(text):
    """The `assets.scdb` row paths a source line names: backticked paths on a line that mentions
    the database. File names (with a package extension) and prose are dropped."""
    if "scdb" not in text:
        return []
    found = []
    for raw in BACKTICKED.findall(text):
        raw = raw.strip()
        if "/" not in raw or " " in raw or raw.endswith(EXTENSIONS):
            continue
        for token in expand_braces(re.sub(r"<[^<>]*>", "*", raw)):
            found.append(normalize(token))
    return sorted(set(found))


def matches(pattern, path):
    if pattern.endswith("/"):
        return path.startswith(pattern)
    if "/" not in pattern:
        return fnmatch.fnmatchcase(path.rsplit("/", 1)[-1], pattern)
    return fnmatch.fnmatchcase(path, pattern)


class Entry:
    def __init__(self, file, ident, title):
        self.file, self.id, self.title = file, ident, title
        self.version = None
        self.patterns = []
        self.rows = []

    @property
    def key(self):
        return "%s %s" % (self.file, self.id)


def read_ledger(root):
    """Every entry of docs/provenance, in file then document order. The README's example is skipped."""
    entries = []
    folder = os.path.join(root, PROVENANCE)
    for name in sorted(os.listdir(folder)):
        if not name.endswith(".md") or name == "README.md":
            continue
        current = None
        with open(os.path.join(folder, name), encoding="utf-8") as f:
            for line in f:
                head = ENTRY.match(line)
                if head:
                    current = Entry(name, head.group(1), head.group(2).strip())
                    entries.append(current)
                    continue
                if current is None:
                    continue
                version = VERSION.match(line)
                if version and current.version is None:
                    current.version = version.group(1).strip()
                source = SOURCE.match(line)
                if source:
                    current.patterns.extend(p for p in patterns_of(source.group(2)) if p not in current.patterns)
                cited = ROW_SOURCE.match(line)
                if cited:
                    current.rows.extend(r for r in rows_of(cited.group(1)) if r not in current.rows)
    return entries


def read_listing(path):
    """{normalized path: hash} of a lock or a fingerprint."""
    with open(path, encoding="utf-8") as f:
        data = json.load(f)
    if isinstance(data.get("files"), list):
        return {normalize(item["file"]): item["sha"] for item in data["files"]}
    if isinstance(data.get("sources"), dict):
        return {normalize(name): sha for name, sha in data["sources"].items()}
    raise SystemExit("%s: neither a lock (`sources`) nor a fingerprint (`files`)" % path)


def read_locks(root):
    return {bake: read_listing(os.path.join(root, path)) for bake, path in LOCKS.items()}


def bakes_of(path, locks):
    return [bake for bake, sources in locks.items() if path in sources]


def entries_of(path, entries):
    return [e for e in entries if any(matches(p, path) for p in e.patterns)]


def describe(path, locks, entries):
    bakes = bakes_of(path, locks)
    cited = entries_of(path, entries)
    lines = ["%s" % path, "  bakes: %s" % (", ".join(bakes) if bakes else "none (no bake reads it)")]
    if cited:
        lines.append("  entries:")
        lines.extend("    %s  %s" % (e.key, e.title) for e in cited)
    else:
        lines.append("  entries: none")
    return lines, bakes, cited


def cmd_deps(args, locks, entries):
    out = []
    for path in args.paths:
        out.extend(describe(normalize(path), locks, entries)[0])
    return out


def cmd_diff(args, locks, entries):
    old, new = read_listing(args.old), read_listing(args.new)
    changed = sorted(p for p in set(old) & set(new) if old[p] != new[p])
    added = sorted(set(new) - set(old))
    removed = sorted(set(old) - set(new))
    out = ["changed %d, added %d, removed %d" % (len(changed), len(added), len(removed))]
    recheck, unread = {}, []
    for label, paths in (("changed", changed), ("added", added), ("removed", removed)):
        if not paths:
            continue
        out.append("")
        out.append("## %s" % label)
        for path in paths:
            lines, bakes, cited = describe(path, locks, entries)
            out.extend(lines)
            for e in cited:
                recheck.setdefault(e.key, (e, set()))[1].add(path)
            if not bakes and not cited:
                unread.append(path)
    out.append("")
    out.append("## entries to re-check: %d" % len(recheck))
    for key in sorted(recheck, key=lambda k: (recheck[k][0].file, k)):
        e, paths = recheck[key]
        out.append("%s  (%s; derived on %s)" % (key, len(paths), e.version or "no version line"))
    out.append("")
    out.append("## read by no bake and cited by no entry: %d" % len(unread))
    out.extend(unread)
    return out


def cmd_index(args, locks, entries):
    out = []
    paths = sorted(set().union(*locks.values()))
    for path in paths:
        out.extend(describe(path, locks, entries)[0])
    loose = [e for e in entries if not e.patterns and not e.rows]
    out.append("")
    out.append("## entries that cite no game file or database row: %d" % len(loose))
    out.extend("%s  %s" % (e.key, e.title) for e in loose)
    return out


SQLITE_MAGIC = b"SQLite format 3\x00"
SCDB_MAGIC = b"scdb"
SCDB_HEADER = 36


def unzstd(data, size):
    """One zstd frame, by the standard library (Python 3.14) or the bake's `zstandard`."""
    try:
        from compression import zstd

        return zstd.decompress(data)
    except ImportError:
        pass
    try:
        import zstandard
    except ImportError:
        raise SystemExit("an scdb container needs zstd: Python 3.14, or the bake's Python (`zstandard`)")
    return zstandard.ZstdDecompressor().decompress(data, max_output_size=size)


def unpack_scdb(served):
    """The SQLite database an `scdb` container holds (crforge T/AssetDatabase.java: the magic, then
    little-endian version 1, compression 1 for zstd, the packed and plain sizes, a 16-byte XXH3
    hash, then one zstd frame). The hash is not checked: the standard library has no XXH3."""
    version, compression, packed, size = struct.unpack_from("<4I", served, 4)
    if version != 1 or compression != 1:
        raise SystemExit("an scdb container of version %d, compression %d; this reads version 1 with zstd" % (version, compression))
    database = unzstd(served[SCDB_HEADER : SCDB_HEADER + packed], size)
    if len(database) != size:
        raise SystemExit("the scdb container declares %d bytes and holds %d" % (size, len(database)))
    return database


def database_bytes(path, root):
    """The plain SQLite bytes of `assets.scdb` from a database, a container, a split or a package."""
    if zipfile.is_zipfile(path):
        with zipfile.ZipFile(path) as archive:
            if "assets/assets.scdb" in archive.namelist():
                return archive.read("assets/assets.scdb")
            sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
            import pins

            inner = pins.read_version(root)["innerApk"]
            with tempfile.TemporaryDirectory(prefix="ledger-") as work:
                split = os.path.join(work, inner)
                with archive.open(inner) as source, open(split, "wb") as target:
                    shutil.copyfileobj(source, target, 1 << 20)
                with zipfile.ZipFile(split) as apk:
                    return apk.read("assets/assets.scdb")
    with open(path, "rb") as f:
        data = f.read()
    if data.startswith(SCDB_MAGIC):
        return unpack_scdb(data)
    if data.startswith(SQLITE_MAGIC):
        return data
    raise SystemExit("%s: neither an SQLite database, an scdb container, a split nor a package" % path)


META = ("assetType", "shortid", "assetFilename", "uuid", "tags", "data", "format", "isbundle", "parent")
ASSET = ("data", "extref", "format")


def read_rows(path, root):
    """{path: {field: value}} of a database's `meta` and `asset` tables, `data` as its SHA-1.
    Fields are named `meta.<column>` and `asset.<column>`; a path missing from one table has none
    of its fields."""
    with tempfile.TemporaryDirectory(prefix="ledger-") as work:
        db = os.path.join(work, "assets.scdb")
        with open(db, "wb") as f:
            f.write(database_bytes(path, root))
        connection = sqlite3.connect(Path(db).as_uri() + "?mode=ro&immutable=1", uri=True)
        try:
            rows = {}
            for table, columns in (("meta", META), ("asset", ASSET)):
                query = "SELECT path, %s FROM %s" % (", ".join(columns), table)
                for record in connection.execute(query):
                    fields = rows.setdefault(record[0], {})
                    for column, value in zip(columns, record[1:]):
                        if column == "data":
                            value = None if value is None else hashlib.sha1(value if isinstance(value, bytes) else str(value).encode("utf-8")).hexdigest()
                        fields["%s.%s" % (table, column)] = value
        finally:
            connection.close()
    return rows


def row_entries(path, entries):
    return [e for e in entries if any(fnmatch.fnmatchcase(path, r) for r in e.rows)]


def cmd_scdb(args, locks, entries):
    old, new = read_rows(args.old, args.root), read_rows(args.new, args.root)
    changed = {p: sorted(f for f in set(old[p]) | set(new[p]) if old[p].get(f) != new[p].get(f)) for p in set(old) & set(new)}
    changed = {p: fields for p, fields in changed.items() if fields}
    added = sorted(set(new) - set(old))
    removed = sorted(set(old) - set(new))
    out = [
        "assets.scdb: %d rows, then %d; changed %d (meta.data in %d), added %d, removed %d"
        % (len(old), len(new), len(changed), sum("meta.data" in f for f in changed.values()), len(added), len(removed))
    ]
    recheck = {}
    for label, paths in (("changed", sorted(changed)), ("added", added), ("removed", removed)):
        if not paths:
            continue
        out.append("")
        out.append("## %s" % label)
        for path in paths:
            out.append(path)
            if label == "changed":
                out.append("  fields: %s" % ", ".join(changed[path]))
            cited = row_entries(path, entries)
            out.append("  entries: %s" % (", ".join(e.key for e in cited) if cited else "none"))
            for e in cited:
                recheck.setdefault(e.key, (e, set()))[1].add(path)
    moved = sorted(changed) + added + removed
    if moved:
        folders = Counter(p.split("/", 1)[0] for p in moved)
        out.append("")
        out.append("## by top folder: %s" % ", ".join("%s %d" % (f, n) for f, n in sorted(folders.items())))
    out.append("")
    out.append("## entries to re-check: %d" % len(recheck))
    for key in sorted(recheck, key=lambda k: (recheck[k][0].file, k)):
        e, paths = recheck[key]
        out.append("%s  (%s; derived on %s)" % (key, len(paths), e.version or "no version line"))
    whole = [e for e in entries if any(matches(p, "assets.scdb") for p in e.patterns)] if moved else []
    out.append("")
    out.append("## entries that cite the database as a whole: %d" % len(whole))
    out.extend("%s  (derived on %s)" % (e.key, e.version or "no version line") for e in whole)
    return out


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    parser.add_argument("--root", default=os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__)))))
    sub = parser.add_subparsers(dest="command", required=True)
    deps = sub.add_parser("deps")
    deps.add_argument("paths", nargs="+")
    diff = sub.add_parser("diff")
    diff.add_argument("old")
    diff.add_argument("new")
    sub.add_parser("index")
    scdb = sub.add_parser("scdb")
    scdb.add_argument("old")
    scdb.add_argument("new")
    args = parser.parse_args(argv)
    locks, entries = read_locks(args.root), read_ledger(args.root)
    command = {"deps": cmd_deps, "diff": cmd_diff, "index": cmd_index, "scdb": cmd_scdb}[args.command]
    sys.stdout.write("\n".join(command(args, locks, entries)) + "\n")


if __name__ == "__main__":
    main()
