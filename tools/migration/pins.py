#!/usr/bin/env python3
"""Holds the renderer's version inputs to the one place that names the version under work.

version.properties, at the repository root, names the data version, its content sha in CDN form,
the raw package's file name and the split inside it that holds the game's assets/. This tool holds
the other inputs to it (docs/migration.md, "What pins a version"):

  - every lock (tools/bake/*.lock.json, tools/audio/audio.lock.json, tools/migration/package.lock.json)
    and the output baseline's header (tools/migration/outputs/baseline.json) name the same `dataVersion`;
  - --tables <dir>: crforge's built tables name the same `data_version` and `content_sha` in their
    build.properties. Folder name alone decides nothing;
  - --fork <dir>: crforge's crforge-data.lock lists the data version among its `compatible` ones,
    so the renderer is on a version crforge plays (VM-02);
  - --xapk <file>: the package is that content (package identity, VM-08). Every file its own listing
    (assets/fingerprint.json; a package assembled from the CDN by cdn_package.py carries the CDN's)
    names, and that it holds, has the listed SHA-1; the listing, normalized
    to CDN form (those entries, with `assets.scdb` first at the value of assets/.assetdbhash),
    hashes to `contentSha`; and the files no listing vouches for (VM-12: the client-bound files,
    such as the 139 `.shader` files and settings.csv, and the listing's own files), and the
    database itself, have the hashes tools/migration/package.lock.json holds.

  pins.py check [--tables <dir>] [--fork <dir>] [--xapk <file> [--work <dir>]]
  pins.py write-lock --xapk <file> [--work <dir>]     writes package.lock.json from this package

`check` exits 1 naming each input that differs, and 0 when every one asked for matches. Without
--xapk, --tables or --fork it reads only the repository. `write-lock` refuses a package whose
listing does not hash to `contentSha` or whose files do not match its listing: a version move
changes version.properties first.

How `.assetdbhash` is computed is Unknown (VM-08), so the database is pinned by its own SHA-256 in
the lock rather than through it. Run it as python3 -I, on a package treated as untrusted: it is
read as data and nothing in it runs. The split is copied to --work (a temporary folder by default),
and the copy is deleted when the work folder is temporary.
"""
import argparse
import hashlib
import json
import os
import shutil
import sys
import tempfile
import zipfile

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
VERSION = "version.properties"
PACKAGE_LOCK = "tools/migration/package.lock.json"
BASELINE = "tools/migration/outputs/baseline.json"
# Every lock that names the data version. ledger.LOCKS lists the bakes' locks, and the package's own.
LOCKS = (
    "tools/bake/roster.lock.json",
    "tools/bake/hud.lock.json",
    "tools/bake/effects.lock.json",
    "tools/bake/3d.lock.json",
    "tools/audio/audio.lock.json",
    PACKAGE_LOCK,
    BASELINE,
)
KEYS = ("dataVersion", "contentSha", "package", "innerApk")


def read_properties(path):
    """A `key=value` file (version.properties, build.properties, crforge-data.lock) as a dict."""
    values = {}
    with open(path, encoding="utf-8") as f:
        for line in f:
            line = line.strip()
            if line and not line.startswith("#") and "=" in line:
                key, value = line.split("=", 1)
                values[key.strip()] = value.strip()
    return values


def read_version(root):
    version = read_properties(os.path.join(root, VERSION))
    missing = [k for k in KEYS if not version.get(k)]
    if missing:
        raise SystemExit("%s names no %s" % (VERSION, ", ".join(missing)))
    return version


def short_sha(data):
    """The first 16 hex digits of a SHA-256, as the 2D bakes' locks hold them."""
    return hashlib.sha256(data).hexdigest()[:16]


def content_sha(files):
    """VM-06: the SHA-1 of the listed shas, concatenated in list order as lowercase hex."""
    return hashlib.sha1("".join(f["sha"] for f in files).encode("ascii")).hexdigest()


def cdn_form(listing, held, assetdbhash):
    """VM-08: a packed listing in CDN form. Entries with no file in the package go, and
    `assets.scdb` comes first at the `.assetdbhash` value. Returns the normalized file list.

    A package assembled from the CDN (cdn_package.py) carries the CDN's listing, already in that
    form: its own `assets.scdb` entry is dropped here and stands first at `.assetdbhash`, which the
    assembly wrote from it. A client package's packed listing has no such entry."""
    kept = [f for f in listing["files"] if f["file"] in held and f["file"] != "assets.scdb"]
    return [{"file": "assets.scdb", "sha": assetdbhash}] + kept


def read_package(apk):
    """What the identity rests on, from an open split: {listing, cdn, sha, mismatched, unlisted, scdb}.

    `mismatched` names the listed files whose SHA-1 is not the listing's. `unlisted` maps every file
    under assets/ that no listing vouches for (neither the packed listing nor, as assets.scdb, the
    CDN one) to its short SHA-256; `scdb` is the database's."""
    names = {n[len("assets/") :] for n in apk.namelist() if n.startswith("assets/") and not n.endswith("/")}
    listing = json.loads(apk.read("assets/fingerprint.json"))
    assetdbhash = apk.read("assets/.assetdbhash").decode("ascii").strip()
    cdn = cdn_form(listing, names, assetdbhash)
    mismatched = [f["file"] for f in cdn[1:] if hashlib.sha1(apk.read("assets/" + f["file"])).hexdigest() != f["sha"]]
    listed = {f["file"] for f in listing["files"]} | {"assets.scdb"}
    unlisted = {name: short_sha(apk.read("assets/" + name)) for name in sorted(names - listed)}
    return {
        "listing": listing,
        "cdn": cdn,
        "sha": content_sha(cdn),
        "mismatched": mismatched,
        "unlisted": unlisted,
        "scdb": short_sha(apk.read("assets/assets.scdb")),
    }


def open_split(xapk, inner, work):
    """The split's path in `work`, copied out of the package: it is deflated there, so not seekable."""
    os.makedirs(work, exist_ok=True)
    path = os.path.join(work, inner)
    with zipfile.ZipFile(xapk) as package, package.open(inner) as source, open(path + ".tmp", "wb") as target:
        shutil.copyfileobj(source, target, 1 << 20)
    os.replace(path + ".tmp", path)
    return path


def check_package(version, lock, found):
    """Problems with a package against version.properties and package.lock.json, as lines."""
    problems = []
    if found["mismatched"]:
        problems.append(
            "package: %d files do not match the package's own listing, such as %s"
            % (len(found["mismatched"]), ", ".join(found["mismatched"][:5]))
        )
    if found["sha"] != version["contentSha"]:
        problems.append(
            "package: its listing in CDN form hashes to %s; %s names %s (version %s)"
            % (found["sha"], VERSION, version["contentSha"], version["dataVersion"])
        )
    if lock is None:
        problems.append("package: %s is missing; write it with `pins.py write-lock --xapk <package>`" % PACKAGE_LOCK)
        return problems
    if found["scdb"] != lock.get("assetsScdb"):
        problems.append("package: assets.scdb hashes to %s, the lock says %s" % (found["scdb"], lock.get("assetsScdb")))
    expected = lock.get("clientFiles", {})
    for label, paths in (
        ("changed", sorted(p for p in set(expected) & set(found["unlisted"]) if expected[p] != found["unlisted"][p])),
        ("added", sorted(set(found["unlisted"]) - set(expected))),
        ("removed", sorted(set(expected) - set(found["unlisted"]))),
    ):
        if paths:
            problems.append(
                "package: %d client-bound files %s against the lock, such as %s" % (len(paths), label, ", ".join(paths[:5]))
            )
    return problems


def check_locks(root, version):
    problems = []
    for path in LOCKS:
        full = os.path.join(root, path)
        if not os.path.exists(full):
            problems.append("%s: missing" % path)
            continue
        with open(full, encoding="utf-8") as f:
            named = json.load(f).get("dataVersion")
        if named != version["dataVersion"]:
            problems.append("%s: names data version %s, %s names %s" % (path, named, VERSION, version["dataVersion"]))
    return problems


def check_tables(tables, version):
    path = os.path.join(tables, "build.properties")
    if not os.path.exists(path):
        return ["tables: %s has no build.properties, so nothing says what they were built from" % tables]
    built = read_properties(path)
    problems = []
    for theirs, ours in (("data_version", "dataVersion"), ("content_sha", "contentSha")):
        if built.get(theirs) != version[ours]:
            problems.append(
                "tables: %s names %s %s, %s names %s" % (path, theirs, built.get(theirs), VERSION, version[ours])
            )
    return problems


def check_fork(fork, version):
    path = os.path.join(fork, "crforge-data.lock")
    if not os.path.exists(path):
        return ["fork: %s has no crforge-data.lock" % fork]
    lock = read_properties(path)
    if version["dataVersion"] not in lock.get("compatible", "").split():
        return [
            "fork: %s does not list %s among its compatible data versions (%s): crforge does not play it"
            % (path, version["dataVersion"], lock.get("compatible", ""))
        ]
    return []


def with_split(args, version, use):
    """Runs use(found) on the package's split, cleaning a temporary work folder after."""
    work = args.work or tempfile.mkdtemp(prefix="pins-")
    try:
        with zipfile.ZipFile(open_split(args.xapk, version["innerApk"], work)) as apk:
            return use(read_package(apk))
    finally:
        if args.work:
            os.remove(os.path.join(work, version["innerApk"]))
        else:
            shutil.rmtree(work, ignore_errors=True)


def cmd_check(args):
    version = read_version(args.root)
    problems = check_locks(args.root, version)
    checked = ["the locks name %s" % version["dataVersion"]]
    if args.tables:
        problems += check_tables(args.tables, version)
        checked.append("the tables at %s" % args.tables)
    if args.fork:
        problems += check_fork(args.fork, version)
        checked.append("the fork at %s" % args.fork)
    if args.xapk:
        lock_path = os.path.join(args.root, PACKAGE_LOCK)
        lock = None
        if os.path.exists(lock_path):
            with open(lock_path, encoding="utf-8") as f:
                lock = json.load(f)
        problems += with_split(args, version, lambda found: check_package(version, lock, found))
        checked.append("the package %s" % os.path.basename(args.xapk))
    for line in problems:
        print("pins: " + line)
    if problems:
        return 1
    print("pins: %s (content %s): %s" % (version["dataVersion"], version["contentSha"][:8], "; ".join(checked)))
    return 0


def cmd_write_lock(args):
    version = read_version(args.root)

    def write(found):
        if found["mismatched"] or found["sha"] != version["contentSha"]:
            for line in check_package(version, {}, found)[:2]:
                print("pins: " + line)
            print("pins: refused: the package is not the content %s names" % VERSION)
            return 1
        lock = {"dataVersion": version["dataVersion"], "assetsScdb": found["scdb"], "clientFiles": found["unlisted"]}
        with open(os.path.join(args.root, PACKAGE_LOCK), "w", encoding="utf-8", newline="\n") as f:
            json.dump(lock, f, indent=2, sort_keys=True)
            f.write("\n")
        print("pins: wrote %s: %d client-bound files and assets.scdb" % (PACKAGE_LOCK, len(found["unlisted"])))
        return 0

    return with_split(args, version, write)


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    parser.add_argument("--root", default=ROOT)
    sub = parser.add_subparsers(dest="command", required=True)
    check = sub.add_parser("check")
    check.add_argument("--tables", help="crforge's built tables for the version (holding build.properties)")
    check.add_argument("--fork", help="the crforge checkout (holding crforge-data.lock)")
    check.add_argument("--xapk", help="the raw game package")
    check.add_argument("--work", help="where the split is copied (default: a temporary folder)")
    write = sub.add_parser("write-lock")
    write.add_argument("--xapk", required=True)
    write.add_argument("--work")
    args = parser.parse_args(argv)
    return {"check": cmd_check, "write-lock": cmd_write_lock}[args.command](args)


if __name__ == "__main__":
    sys.exit(main())
