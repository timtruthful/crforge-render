#!/usr/bin/env python3
"""Assembles a game package from the game's CDN, for a data version no client package is kept for.

The CDN serves a content set under `<base>/<content sha>/<path>`, listed by its `fingerprint.json`
(every file's SHA-1; the listing's own entries hash to the content sha, VM-06). A client package's
asset split holds the same files under `assets/` (docs/findings/version-migration.md: every listed
file of the 16.635.7 package has the listing's SHA-1), with three differences this tool reproduces
or records:

  - `assets.scdb`: the CDN serves the database as an `scdb` container (zstd); a package holds the
    plain SQLite. The container is checked by its listed SHA-1, then unpacked
    (ledger.unpack_scdb), as the package holds it.
  - `.assetdbhash`: a package's names the database by the container's SHA-1 (VM-08: on 16.635.3 it
    equals the CDN listing's `assets.scdb` entry). It is written with that entry's value, which
    the fetch has just checked against the container's bytes.
  - `fingerprint.json`: written as the CDN serves it. A package's own listing is in packed form
    (more entries, no `assets.scdb`); this one is already in CDN form, which pins.py reads too.

What a package holds and the CDN does not serve is absent: the client-bound files (VM-12: the
`.shader` files, `settings.csv`, `version.number`, `level/starting_home.json`), `build.tag`, and the
package's other splits. No bake reads any of them (docs/migration.md).

It writes `<out>`: a zip holding one stored entry, the split (`innerApk` in version.properties),
itself a zip of `assets/<path>` entries, stored, sorted, with a fixed date, so the same content
gives the same bytes. Fetched files are kept in `<work>/<content sha>/` and checked again by SHA-1
before reuse, so a run that stops can be run again. Paths in the listing are data: one that is
absolute or climbs out of the folder is refused.

  cdn_package.py --content-sha <sha> --out <package> --work <dir> [--threads 8] [--base <url>]

The whole 17.456.261206 set is 12,631 files and a 0.93 GB package; at 8 threads it took 13.5
minutes and 180 MB of memory (docs/migration.md, step 2, "The new package"). On a machine busy with other
work, give fewer threads (3): a run that is stopped and run again refetches nothing it has checked.
"""
import argparse
import concurrent.futures
import hashlib
import http.client
import json
import os
import sys
import time
import urllib.request
import zipfile

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)

import ledger  # noqa: E402
import pins  # noqa: E402

BASE = "https://game-assets.clashroyaleapp.com"
DATABASE = "assets.scdb"
LISTING = "fingerprint.json"
ASSETDBHASH = ".assetdbhash"
# A fixed entry date, so the package's bytes depend only on the content.
ZIP_DATE = (1980, 1, 1, 0, 0, 0)
RETRIES = 4


class Refused(Exception):
    pass


def sha1(data):
    return hashlib.sha1(data).hexdigest()


def safe_path(name):
    """A listing path, refused when it is absolute or leaves the folder."""
    parts = name.split("/")
    if not name or name.startswith("/") or "\\" in name or any(p in ("", ".", "..") for p in parts):
        raise Refused("the listing names an unsafe path: %r" % name)
    return name


def fetch(url, timeout=60):
    """A URL's bytes, retried with a growing pause; an HTTP error after the retries is refused.

    A body cut short (http.client.IncompleteRead, an HTTPException rather than an OSError) is
    retried the same way, so one dropped connection does not stop a run of thousands of files.
    """
    for attempt in range(RETRIES):
        try:
            with urllib.request.urlopen(url, timeout=timeout) as response:
                return response.read()
        except (OSError, ValueError, http.client.HTTPException) as error:
            if attempt == RETRIES - 1:
                raise Refused("could not fetch %s: %s" % (url, error))
            time.sleep(2**attempt)


def read_listing(base, content_sha):
    """The CDN's listing for a content set, held to the content sha it is served under (VM-06)."""
    data = fetch("%s/%s/%s" % (base, content_sha, LISTING))
    listing = json.loads(data)
    if listing.get("sha") != content_sha or pins.content_sha(listing["files"]) != content_sha:
        raise Refused(
            "the listing served under %s names %s and its entries hash to %s"
            % (content_sha, listing.get("sha"), pins.content_sha(listing["files"]))
        )
    for entry in listing["files"]:
        safe_path(entry["file"])
    return data, listing


def fetch_file(base, content_sha, folder, entry):
    """One listed file in the work folder, fetched unless a copy with its SHA-1 is there."""
    path = os.path.join(folder, *entry["file"].split("/"))
    if os.path.exists(path):
        with open(path, "rb") as f:
            if sha1(f.read()) == entry["sha"]:
                return False
    data = fetch("%s/%s/%s" % (base, content_sha, entry["file"]))
    if sha1(data) != entry["sha"]:
        raise Refused("%s: SHA-1 %s, the listing says %s" % (entry["file"], sha1(data), entry["sha"]))
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path + ".part", "wb") as f:
        f.write(data)
    os.replace(path + ".part", path)
    return True


def fetch_all(base, content_sha, work, threads, log=print):
    """Every file of the content set in `<work>/<content sha>/`, each checked by SHA-1; the listing."""
    folder = os.path.join(work, content_sha)
    os.makedirs(folder, exist_ok=True)
    data, listing = read_listing(base, content_sha)
    entries = listing["files"]
    fetched, done = 0, 0
    with concurrent.futures.ThreadPoolExecutor(max_workers=threads) as pool:
        for got in pool.map(lambda e: fetch_file(base, content_sha, folder, e), entries):
            fetched += got
            done += 1
            if done % 1000 == 0:
                log("cdn_package: %d of %d files (%d fetched)" % (done, len(entries), fetched))
    log("cdn_package: %d files checked by SHA-1, %d fetched" % (len(entries), fetched))
    return folder, data, listing


def write_package(folder, listing_bytes, listing, out, inner):
    """The package from a checked folder: `<out>` holding the split `inner`, of `assets/<path>`."""
    names = sorted(e["file"] for e in listing["files"])
    database = next((e for e in listing["files"] if e["file"] == DATABASE), None)
    if database is None:
        raise Refused("the listing has no %s entry" % DATABASE)

    def entry(archive, name, data):
        info = zipfile.ZipInfo("assets/" + name, ZIP_DATE)
        info.compress_type = zipfile.ZIP_STORED
        info.external_attr = 0o644 << 16
        archive.writestr(info, data)

    split = out + "." + inner + ".part"
    with zipfile.ZipFile(split, "w", zipfile.ZIP_STORED) as archive:
        extra = {ASSETDBHASH: database["sha"].encode("ascii"), LISTING: listing_bytes}
        for name in sorted(set(names) | set(extra)):
            if name in extra:
                entry(archive, name, extra[name])
                continue
            with open(os.path.join(folder, *name.split("/")), "rb") as f:
                data = f.read()
            if name == DATABASE:
                data = ledger.unpack_scdb(data)
            entry(archive, name, data)
    with zipfile.ZipFile(out + ".part", "w", zipfile.ZIP_STORED) as package:
        info = zipfile.ZipInfo(inner, ZIP_DATE)
        info.external_attr = 0o644 << 16
        with open(split, "rb") as source, package.open(info, "w", force_zip64=True) as target:
            while chunk := source.read(1 << 20):
                target.write(chunk)
    os.remove(split)
    os.replace(out + ".part", out)


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    parser.add_argument("--content-sha", required=True, help="the content set, in CDN form")
    parser.add_argument("--out", required=True, help="the package to write")
    parser.add_argument("--work", required=True, help="where fetched files are kept, outside the repository")
    parser.add_argument("--threads", type=int, default=8)
    parser.add_argument("--base", default=BASE, help="the CDN's root URL")
    parser.add_argument("--root", default=pins.ROOT)
    args = parser.parse_args(argv)
    inner = pins.read_version(args.root)["innerApk"]
    try:
        folder, listing_bytes, listing = fetch_all(args.base, args.content_sha, args.work, args.threads)
        write_package(folder, listing_bytes, listing, args.out, inner)
    except Refused as refused:
        print("cdn_package: refused: %s" % refused, file=sys.stderr)
        return 1
    print("cdn_package: wrote %s (%s %s, %d files)" % (args.out, listing.get("version"), args.content_sha, len(listing["files"])))
    return 0


if __name__ == "__main__":
    sys.exit(main())
