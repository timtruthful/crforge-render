#!/usr/bin/env python3
"""Re-runs every bake from the committed locks and holds each output, file by file, to a baseline.

The baseline is tools/migration/outputs.json: for each bake, the SHA-256 of every file it wrote, and
the SHA-256 of what decides those bytes (the bake's scripts and lock, and the Python modules
requirements.txt pins). A version move (docs/migration.md) runs this twice: first on the current
package, to show the pipeline still reproduces the committed version byte for byte, and again after
the move, when the per-file diff is what changed in the renderer's assets.

Bakes run one at a time, each as its own `python -I` process, exactly as the Gradle `bake` tasks
run them, into <scratch>/<bake>. Each bake's own manifest is kept as <scratch>/<bake>.manifest.*
and its output is deleted once hashed, unless --keep: a full set is about 1.1 GB.

  rehearse.py --xapk <file> --python <bake python> --scratch <dir> [--only roster,hud,...]
              [--keep] [--write-baseline]

Exit 0 when every bake ran and matched the baseline, 1 on any difference or refusal. The sources
are held to the locks by the bakes themselves, which refuse another package before writing.
--write-baseline writes outputs.json from this run instead of comparing, after a reviewed move.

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
ROOT = os.path.dirname(os.path.dirname(HERE))
BASELINE = os.path.join(HERE, "outputs.json")

# In the order the Gradle tasks run them. `code` is every file whose bytes decide the output:
# bake_effects and bake_hud import bake_roster.
BAKES = {
    "roster": {
        "script": "tools/bake/bake_roster.py",
        "lock": "tools/bake/roster.lock.json",
        "code": ["tools/bake/bake_roster.py", "tools/bake/roster.lock.json", "tools/bake/requirements.txt"],
        "manifest": "manifest.json",
        "lockFlag": "--lock",
    },
    "hud": {
        "script": "tools/bake/bake_hud.py",
        "lock": "tools/bake/hud.lock.json",
        "code": ["tools/bake/bake_hud.py", "tools/bake/bake_roster.py", "tools/bake/hud.lock.json", "tools/bake/requirements.txt"],
        "manifest": "hud-manifest.json",
        "lockFlag": "--lock",
    },
    "effects": {
        "script": "tools/bake/bake_effects.py",
        "lock": "tools/bake/effects.lock.json",
        "code": ["tools/bake/bake_effects.py", "tools/bake/bake_roster.py", "tools/bake/effects.lock.json", "tools/bake/requirements.txt"],
        "manifest": "effects-manifest.json",
        "lockFlag": "--lock",
    },
    "audio": {
        "script": "tools/audio/bake_audio.py",
        "lock": "tools/audio/audio.lock.json",
        "code": ["tools/audio/bake_audio.py", "tools/audio/audio.lock.json"],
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


def compare(expected, actual):
    """(changed, added, removed) output paths of a bake against its baseline."""
    changed = sorted(p for p in set(expected) & set(actual) if expected[p] != actual[p])
    added = sorted(set(actual) - set(expected))
    removed = sorted(set(expected) - set(actual))
    return changed, added, removed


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
    parser.add_argument("--write-baseline", action="store_true")
    parser.add_argument("--root", default=ROOT)
    parser.add_argument("--baseline", default=BASELINE)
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
    baseline = {}
    if os.path.exists(args.baseline):
        with open(args.baseline, encoding="utf-8") as f:
            baseline = json.load(f)

    failed = False
    result = dict(baseline.get("bakes", {})) if args.write_baseline else {}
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
        expected = baseline.get("bakes", {}).get(name)
        if expected is None:
            print(line + ", no baseline")
            failed = True
            continue
        changed, added, removed = compare(expected["files"], files)
        if not (changed or added or removed):
            print(line + ", identical to the baseline")
            continue
        failed = True
        why = "" if expected["code"] == code else " (its scripts or lock changed since the baseline)"
        print(line + ", differs%s: %d changed, %d added, %d removed" % (why, len(changed), len(added), len(removed)))
        for label, paths in (("changed", changed), ("added", added), ("removed", removed)):
            for path in paths:
                print("  %s %s" % (label, path))
    if baseline.get("environment") and baseline["environment"] != environment and not args.write_baseline:
        print("environment: %s here, %s in the baseline" % (environment, baseline["environment"]))

    if args.write_baseline and not failed:
        dataVersion = json.load(open(os.path.join(args.root, BAKES["roster"]["lock"]), encoding="utf-8"))["dataVersion"]
        with open(args.baseline, "w", encoding="utf-8", newline="\n") as f:
            json.dump(
                {"dataVersion": dataVersion, "package": os.path.basename(args.xapk), "environment": environment, "bakes": result},
                f, indent=1, sort_keys=True,
            )
            f.write("\n")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
