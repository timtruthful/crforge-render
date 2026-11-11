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

Usage: python3 -I tools/migration/ledger.py [--root <repo>] {deps,diff,index} ...
"""
import argparse
import fnmatch
import json
import os
import re
import sys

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
    loose = [e for e in entries if not e.patterns]
    out.append("")
    out.append("## entries that cite no game file: %d" % len(loose))
    out.extend("%s  %s" % (e.key, e.title) for e in loose)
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
    args = parser.parse_args(argv)
    locks, entries = read_locks(args.root), read_ledger(args.root)
    command = {"deps": cmd_deps, "diff": cmd_diff, "index": cmd_index}[args.command]
    sys.stdout.write("\n".join(command(args, locks, entries)) + "\n")


if __name__ == "__main__":
    main()
