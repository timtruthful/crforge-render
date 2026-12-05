#!/usr/bin/env python3
"""Holds the committed baked assets to the bakes' baseline, the folder tools/migration/outputs/.

The renderer loads what is committed under plugin/baked/ and audio/baked/ (git-lfs, vision principle
10). rehearse.py shows that the bakes reproduce the baseline byte for byte; this holds the committed
files to that same baseline (one file a bake, outputs/<bake>.json), so the chain from the locks to
what a clone loads is closed:

  committed.py check [--root <repo>]               every held bake's committed folder is its baseline
  committed.py write --only <bake>[,<bake>...]     rewrite those entries (and no other bake's file)
                                                   from the committed folders

`check` fails when a committed file is missing, extra or has other bytes than its baseline entry, or
when a bake's scripts, lock or pinned modules (its code sha) changed since its entry was written: then
the committed output is stale and the bake has to be run again. A file still in its git-lfs pointer
form (a clone that skipped the LFS download) is held by the SHA-256 its pointer names, which is the
content's, so `check` needs no download.

`write` is for a change that moves a bake's output: run the bake's Gradle task (which regenerates
its committed folder), then `committed.py write --only <bake>`, and commit both. It also writes the
header's package from version.properties, and with `--python <bake python>` its modules; a version
move writes all four entries this way (docs/migration.md, step 6). rehearse.py then
holds the bake to reproduce the new entry byte for byte, in that change's validation and in the
full one (docs/validation.md).

The 3D bake (plugin/baked/3d) is committed but not in the baseline yet (`3d-migration` in
docs/parity/README.md), so neither command holds it.

Run it as python3 -I. It reads no game file.
"""
import argparse
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import pins  # noqa: E402
import rehearse  # noqa: E402

# The folder each held bake's committed output lives in, under the repository, by data version.
FOLDERS = {
    "roster": "plugin/baked/roster/crforge-render/{version}",
    "hud": "plugin/baked/hud/crforge-render/{version}",
    "effects": "plugin/baked/effects/crforge-render/{version}",
    "audio": "audio/baked/crforge-render-audio/{version}",
}
LFS_POINTER = b"version https://git-lfs.github.com/spec/v1\n"


def lfs_oid(path):
    """The SHA-256 a git-lfs pointer file names, or None when the file holds content."""
    if os.path.getsize(path) > 1024:
        return None
    with open(path, "rb") as f:
        text = f.read()
    if not text.startswith(LFS_POINTER):
        return None
    for line in text.decode("ascii", "replace").splitlines():
        if line.startswith("oid sha256:"):
            return line[len("oid sha256:"):].strip()
    return None


def committed_tree(folder):
    """({relative path: sha256}, pointer count) of a committed folder; a pointer counts as its content."""
    files = {}
    pointers = 0
    for here, _, names in os.walk(folder):
        for name in names:
            path = os.path.join(here, name)
            oid = lfs_oid(path)
            pointers += oid is not None
            files[os.path.relpath(path, folder).replace(os.sep, "/")] = oid or rehearse.sha256_file(path)
    return dict(sorted(files.items())), pointers


def folder(root, name, version):
    return os.path.join(root, *FOLDERS[name].format(version=version).split("/"))


def check(root, baseline):
    """Problems, one line each; none when every held bake's committed folder is its baseline."""
    version = pins.read_version(root)["dataVersion"]
    problems = []
    if baseline.get("dataVersion") != version:
        problems.append("the baseline is for %s, version.properties names %s" % (baseline.get("dataVersion"), version))
    for name, spec in rehearse.BAKES.items():
        entry = baseline.get("bakes", {}).get(name)
        where = FOLDERS[name].format(version=version)
        if entry is None:
            problems.append("%s: no baseline entry, tools/migration/outputs/%s.json" % (name, name))
            continue
        if entry["code"] != rehearse.code_sha(root, spec["code"]):
            problems.append(
                "%s: its scripts, lock or pinned modules changed since its committed output was baked;"
                " run its bake and then committed.py write --only %s" % (name, name)
            )
        path = folder(root, name, version)
        if not os.path.isdir(path):
            problems.append("%s: nothing committed at %s" % (name, where))
            continue
        files, _ = committed_tree(path)
        changed, added, removed = rehearse.compare(entry["files"], files)
        for label, paths in (("differs from its baseline", changed), ("is not in the baseline", added),
                             ("is missing", removed)):
            problems.extend("%s: %s/%s %s" % (name, where, p, label) for p in paths)
    return problems


def write(root, baseline, names, environment=None):
    named = pins.read_version(root)
    version = named["dataVersion"]
    bakes = dict(baseline.get("bakes", {}))
    for name in names:
        path = folder(root, name, version)
        if not os.path.isdir(path):
            raise SystemExit("committed: nothing committed at %s; run the bake first" % path)
        files, pointers = committed_tree(path)
        if pointers:
            print("%s: %d files are git-lfs pointers, held by the SHA-256 they name" % (name, pointers))
        bakes[name] = {"code": rehearse.code_sha(root, rehearse.BAKES[name]["code"]), "files": files,
                       "tree": rehearse.tree_sha(files)}
        print("%s: %d files, tree %s" % (name, len(files), bakes[name]["tree"][:16]))
    result = dict(baseline)
    result["bakes"] = bakes
    result["dataVersion"] = version
    # The header names what the entries were baked from: the package version.properties names, and
    # the bake Python's modules when --python says which Python baked them.
    result["package"] = named["package"]
    if environment is not None:
        result["environment"] = environment
    elif baseline.get("dataVersion") != version:
        result.pop("environment", None)
    return result


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    parser.add_argument("command", choices=("check", "write"))
    parser.add_argument("--only", help="write: a comma-separated subset of " + ",".join(FOLDERS))
    parser.add_argument("--python", help="write: the Python that baked them, whose modules the header records")
    parser.add_argument("--root", default=rehearse.ROOT)
    parser.add_argument("--baseline", default=None, help="the baseline folder; default: <root>/tools/migration/outputs")
    args = parser.parse_args(argv)
    path = args.baseline or os.path.join(args.root, "tools", "migration", "outputs")
    baseline = rehearse.load_baseline(path)
    if args.command == "check":
        problems = check(args.root, baseline)
        for line in problems:
            print("committed: " + line, file=sys.stderr)
        if not problems:
            print("committed: %s match their baseline entries file by file" % ", ".join(FOLDERS))
        return 1 if problems else 0
    if not args.only:
        parser.error("write needs --only")
    names = args.only.split(",")
    unknown = [n for n in names if n not in FOLDERS]
    if unknown:
        parser.error("unknown bake: %s" % ", ".join(unknown))
    environment = None
    if args.python:
        import subprocess

        modules = subprocess.run([args.python, "-I", "-c", rehearse.MODULES], capture_output=True, text=True)
        if modules.returncode != 0:
            raise SystemExit("committed: %s cannot import the bake's modules: %s" % (args.python, modules.stderr.strip()))
        environment = modules.stdout.strip()
    result = write(args.root, baseline, names, environment)
    rehearse.save_baseline(path, result, names)
    return 0


if __name__ == "__main__":
    sys.exit(main())
