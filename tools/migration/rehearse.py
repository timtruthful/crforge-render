#!/usr/bin/env python3
"""Re-runs every bake from the committed locks and holds each output, file by file, to a baseline.

The baseline is the folder tools/migration/outputs/: for each bake, in <bake>.json, the SHA-256 of
every file it wrote, and the SHA-256 of what decides those bytes (the bake's scripts and lock, and the
Python modules requirements.txt pins); in baseline.json, the data version, the package and the
modules' versions all the entries were made with. One file a bake, so a change that moves one bake's
output rewrites that bake's file and no other (docs/validation.md). A version move (docs/migration.md) runs this twice: first on the current
package, to show the pipeline still reproduces the committed version byte for byte, and again after
the move, when the per-file diff is what changed in the renderer's assets.

Bakes run one at a time, each as its own `python -I` process, exactly as the Gradle `bake` tasks
run them, into <scratch>/<bake>. Each bake's own manifest is kept as <scratch>/<bake>.manifest.*
and its output is deleted once hashed, unless --keep: a full set is about 1.1 GB.

  rehearse.py --xapk <file> --python <bake python> --scratch <dir> [--only roster,hud,...]
              [--keep] [--write-baseline | --refresh]

Exit 0 when every bake ran and matched the baseline, 1 on any difference or refusal. The sources
are held to the locks by the bakes themselves, which refuse another package before writing.
--write-baseline writes the baseline from this run instead of comparing, after a reviewed move.

--refresh is the full validation's hold (tools/validate/validate.sh full, docs/validation.md). A
bake whose scripts, lock or modules are what the baseline records must reproduce it file by file,
or the run fails: the pipeline does not reproduce. A bake whose scripts, lock or modules changed
since has its entry rewritten from this run, and each output file that moved is listed, for review
in the baseline's diff. A change that moves a bake's output commits it and its entry itself
(committed.py write); --only, without --refresh, then holds that bake to reproduce it.

Run it as python3 -I. It reads no game file itself.
"""
import argparse
import hashlib
import json
import os
import shutil
import subprocess
import sys
import time

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import pins  # noqa: E402

ROOT = os.path.dirname(os.path.dirname(HERE))
BASELINE = os.path.join(HERE, "outputs")
# The baseline folder's file that is no bake's entry: what every entry was made from.
HEADER = "baseline.json"
HEADER_KEYS = ("dataVersion", "environment", "package")

# In the order the Gradle tasks run them. `code` is every file whose bytes decide the output:
# bake_effects and bake_hud import bake_roster, bake_roster and bake_audio import package_tables, and
# every bake reads version.properties.
BAKES = {
    "roster": {
        "script": "tools/bake/bake_roster.py",
        "lock": "tools/bake/roster.lock.json",
        "code": ["tools/bake/bake_roster.py", "tools/bake/package_tables.py", "tools/bake/roster.lock.json", "tools/bake/requirements.txt", "version.properties"],
        "manifest": "manifest.json",
        "lockFlag": "--lock",
    },
    "hud": {
        "script": "tools/bake/bake_hud.py",
        "lock": "tools/bake/hud.lock.json",
        "code": [
            "tools/bake/bake_hud.py", "tools/bake/bake_roster.py", "tools/bake/package_tables.py", "tools/bake/hud.lock.json", "tools/bake/requirements.txt",
            "version.properties",
        ],
        "manifest": "hud-manifest.json",
        "lockFlag": "--lock",
    },
    "effects": {
        "script": "tools/bake/bake_effects.py",
        "lock": "tools/bake/effects.lock.json",
        "code": [
            "tools/bake/bake_effects.py", "tools/bake/bake_roster.py", "tools/bake/package_tables.py", "tools/bake/effects.lock.json",
            "tools/bake/requirements.txt", "version.properties",
        ],
        "manifest": "effects-manifest.json",
        "lockFlag": "--lock",
    },
    "audio": {
        "script": "tools/audio/bake_audio.py",
        "lock": "tools/audio/audio.lock.json",
        "code": ["tools/audio/bake_audio.py", "tools/bake/package_tables.py", "tools/audio/audio.lock.json", "version.properties"],
        "manifest": "audio-manifest.tsv",
        "lockFlag": "--lock",
    },
}
MODULES = (
    "import sys; from importlib.metadata import version; "
    "print(sys.version.split()[0], *(n + '=' + version(n) for n in ('pillow', 'texture2ddecoder', 'zstandard')))"
)


def sha256_file(path):
    digest = hashlib.sha256()
    with open(path, "rb") as f:
        for block in iter(lambda: f.read(1 << 20), b""):
            digest.update(block)
    return digest.hexdigest()


def tree(folder):
    """{relative path: sha256} of every file under a folder, `/`-separated."""
    files = {}
    for here, _, names in os.walk(folder):
        for name in names:
            path = os.path.join(here, name)
            files[os.path.relpath(path, folder).replace(os.sep, "/")] = sha256_file(path)
    return dict(sorted(files.items()))


def tree_sha(files):
    text = "".join("%s  %s\n" % (sha, path) for path, sha in sorted(files.items()))
    return hashlib.sha256(text.encode("utf-8")).hexdigest()


def code_sha(root, paths):
    digest = hashlib.sha256()
    for path in paths:
        digest.update(path.encode("utf-8") + b"\0")
        digest.update(sha256_file(os.path.join(root, path)).encode("ascii"))
    return digest.hexdigest()


def load_baseline(folder):
    """The baseline folder as one dict: the header's keys, and "bakes", each <bake>.json by name.

    An absent folder is an empty baseline. A file that is neither the header nor a bake's entry is
    refused, so a misnamed entry is not silently left out."""
    baseline = {}
    if not os.path.isdir(folder):
        return baseline
    names = sorted(os.listdir(folder))
    if HEADER in names:
        with open(os.path.join(folder, HEADER), encoding="utf-8") as f:
            baseline.update(json.load(f))
    bakes = {}
    for name in names:
        if name == HEADER:
            continue
        stem, ext = os.path.splitext(name)
        if ext != ".json" or stem not in BAKES:
            raise SystemExit("rehearse: %s is no bake's baseline entry (%s)" % (os.path.join(folder, name), ", ".join(BAKES)))
        with open(os.path.join(folder, name), encoding="utf-8") as f:
            bakes[stem] = json.load(f)
    baseline["bakes"] = bakes
    return baseline


def dump(path, value):
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        json.dump(value, f, indent=1, sort_keys=True)
        f.write("\n")


def save_baseline(folder, baseline, names=None):
    """Writes the header and the entries of `names` (every bake in the baseline when None)."""
    os.makedirs(folder, exist_ok=True)
    dump(os.path.join(folder, HEADER), {k: baseline[k] for k in HEADER_KEYS if k in baseline})
    for name in (names if names is not None else baseline.get("bakes", {})):
        dump(os.path.join(folder, name + ".json"), baseline["bakes"][name])


def compare(expected, actual):
    """(changed, added, removed) output paths of a bake against its baseline."""
    changed = sorted(p for p in set(expected) & set(actual) if expected[p] != actual[p])
    added = sorted(set(actual) - set(expected))
    removed = sorted(set(expected) - set(actual))
    return changed, added, removed


def hold(expected, files, code, environment, baseline_environment, refresh):
    """Holds one bake's output to its baseline entry.

    Returns (entry to write or None, failed, lines). `code` is the bake's code sha now; without
    `refresh` nothing is written. With it, an entry is rewritten only when the code or the modules
    moved since the baseline, so a difference with neither moved still fails."""
    if expected is None:
        if refresh:
            return {"code": code, "files": files, "tree": tree_sha(files)}, False, ["no baseline, written from this run"]
        return None, True, ["no baseline"]
    changed, added, removed = compare(expected["files"], files)
    moved = expected["code"] != code or (baseline_environment or environment) != environment
    entry = {"code": code, "files": files, "tree": tree_sha(files)}
    if not (changed or added or removed):
        if refresh and expected["code"] != code:
            return entry, False, ["identical to the baseline; its scripts or lock changed, so its code sha is refreshed"]
        return None, False, ["identical to the baseline"]
    if refresh and moved:
        why = "its scripts or lock changed" if expected["code"] != code else "the bake's modules changed"
        head = "differs, and %s: refreshed, review %d changed, %d added, %d removed" % (why, len(changed), len(added), len(removed))
    elif refresh:
        head = "differs, with its scripts, lock and modules unchanged: the bake does not reproduce the baseline"
    else:
        why = "" if expected["code"] == code else " (its scripts or lock changed since the baseline)"
        head = "differs%s: %d changed, %d added, %d removed" % (why, len(changed), len(added), len(removed))
    lines = [head]
    for label, paths in (("changed", changed), ("added", added), ("removed", removed)):
        lines.extend("  %s %s" % (label, path) for path in paths)
    if refresh and moved:
        return entry, False, lines
    return None, True, lines


def run_bake(name, spec, args, root):
    out = os.path.join(args.scratch, name)
    work = os.path.join(args.scratch, "work", "audio" if name == "audio" else "bake")
    if os.path.exists(out):
        shutil.rmtree(out)
    os.makedirs(work, exist_ok=True)
    command = [
        args.python, "-I", os.path.join(root, spec["script"]),
        "--xapk", args.xapk, spec["lockFlag"], os.path.join(root, spec["lock"]),
        "--work", work, "--out", out,
    ]
    started = time.time()
    with open(os.path.join(args.scratch, name + ".log"), "w", encoding="utf-8") as log:
        done = subprocess.run(command, stdout=log, stderr=subprocess.STDOUT)
    seconds = time.time() - started
    if done.returncode != 0:
        return None, seconds
    files = tree(out)
    shutil.copyfile(os.path.join(out, spec["manifest"]), os.path.join(args.scratch, name + "." + spec["manifest"]))
    if not args.keep:
        shutil.rmtree(out)
    return files, seconds


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    parser.add_argument("--xapk", required=True)
    parser.add_argument("--python", required=True, help="a Python with tools/bake/requirements.txt")
    parser.add_argument("--scratch", required=True, help="outside the repository; about 0.7 GB at the peak")
    parser.add_argument("--only", help="a comma-separated subset of " + ",".join(BAKES))
    parser.add_argument("--keep", action="store_true", help="keep each bake's output under <scratch>")
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--write-baseline", action="store_true", help="write the baseline from this run")
    mode.add_argument("--refresh", action="store_true", help="hold unchanged bakes, rewrite the entries of changed ones")
    parser.add_argument("--root", default=ROOT)
    parser.add_argument("--baseline", default=BASELINE, help="the baseline folder (default tools/migration/outputs)")
    args = parser.parse_args(argv)
    names = args.only.split(",") if args.only else list(BAKES)
    unknown = [n for n in names if n not in BAKES]
    if unknown:
        parser.error("unknown bake: %s" % ", ".join(unknown))
    os.makedirs(args.scratch, exist_ok=True)

    modules = subprocess.run([args.python, "-I", "-c", MODULES], capture_output=True, text=True)
    if modules.returncode != 0:
        print("rehearse: %s cannot import the bake's modules: %s" % (args.python, modules.stderr.strip()), file=sys.stderr)
        return 1
    environment = modules.stdout.strip()
    baseline = load_baseline(args.baseline)

    failed = False
    result = dict(baseline.get("bakes", {}))
    refreshed = []
    for name in names:
        spec = BAKES[name]
        code = code_sha(args.root, spec["code"])
        files, seconds = run_bake(name, spec, args, args.root)
        if files is None:
            print("%s: the bake failed or refused, see %s" % (name, os.path.join(args.scratch, name + ".log")))
            failed = True
            continue
        line = "%s: %d files, tree %s, %.0f s" % (name, len(files), tree_sha(files)[:16], seconds)
        if args.write_baseline:
            result[name] = {"code": code, "files": files, "tree": tree_sha(files)}
            print(line + ", written to the baseline")
            continue
        entry, bad, lines = hold(
            baseline.get("bakes", {}).get(name), files, code, environment, baseline.get("environment"), args.refresh
        )
        print(line + ", " + lines[0])
        for detail in lines[1:]:
            print(detail)
        failed = failed or bad
        if entry is not None:
            result[name] = entry
            refreshed.append(name)
    if baseline.get("environment") and baseline["environment"] != environment and not args.write_baseline:
        print("environment: %s here, %s in the baseline" % (environment, baseline["environment"]))
    if args.refresh and refreshed and not failed:
        print("refreshed in %s: %s; review its diff and commit it" % (os.path.relpath(args.baseline, args.root), ", ".join(refreshed)))

    if (args.write_baseline or (args.refresh and refreshed)) and not failed:
        dataVersion = pins.read_version(args.root)["dataVersion"]
        written = names if args.write_baseline else refreshed
        save_baseline(
            args.baseline,
            {"dataVersion": dataVersion, "package": os.path.basename(args.xapk), "environment": environment, "bakes": result},
            written,
        )
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
