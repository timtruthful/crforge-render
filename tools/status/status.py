#!/usr/bin/env python3
"""Where the renderer stands, generated rather than written by hand (docs/map.md, "How work is tracked").

Usage:
  python3 -I tools/status/status.py [--root DIR] [--issues FILE] [--repo OWNER/NAME] [--git-ref REF] [--check]

Prints Markdown for a pull request into main:
- the parity rows of docs/parity/*.md by state;
- the open issues by milestone and by label;
- the open issues a commit reachable from --git-ref (default HEAD) says it closes, as "Closes #N"
  lines: GitHub closes an issue only when such a line reaches main;
- the checks: every open fidelity issue (label `gaps`) names its parity row on a `Parity:` line of
  its body and that row names the issue back; every row's state is one of the list's; every open
  issue has a milestone. Other issues (bugs, product and engineering work) are never held to a row.

The issues come from `gh issue list` (run in --root, or for --repo), or from --issues, a JSON file
of the same command's output (`--json number,title,labels,milestone,body`). Without gh the report
says so and gives the parity part. With --check the script exits 1 when a check fails or the
issues cannot be read; otherwise it exits 0 whatever it finds.
"""
import argparse
import collections
import json
import os
import re
import subprocess
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

# docs/parity/README.md, "States", in the order the list gives them.
STATES = ("matched", "tracked-gap", "approximated", "placeholder", "unknown")
# A fidelity issue: what it tracks looks or sounds unlike the game, so it belongs to a parity row.
GAP_LABEL = "gaps"

Row = collections.namedtuple("Row", "file line ids state issues")
Issue = collections.namedtuple("Issue", "number title labels milestone milestone_number body")

# A parity row is either an entry, a heading whose next line that is not blank starts `**State:**`
# and which runs to the next heading (docs/parity/README.md, "Format"), or a line of a table whose
# header starts `| Subject | State |`; other tables (the states themselves, the gate list, the
# generated per-form tables) are not rows.
_HEADING = re.compile(r"^#{2,6}[ \t]+(.+?)[ \t#]*$")
_STATE_LINE = re.compile(r"^\*\*State:?\*\*:?[ \t]*(.*)$")
_ISSUE_IN_ROW = re.compile(r"(?:(?<![\w/&])#|/issues/)(\d+)\b")
# `Parity: `row-id`, `row-id``, also bold or as a list item.
_PARITY_LINE = re.compile(r"^[ \t]*(?:[-*][ \t]+)?(?:\*\*)?Parity(?:\*\*)?[ \t]*:(?:\*\*)?(.*)$", re.I | re.M)
# GitHub's closing keywords, each followed by its own issue number.
_CLOSING = re.compile(r"\b(?:close[sd]?|fix(?:e[sd])?|resolve[sd]?)\b:?[ \t]+#(\d+)\b", re.I)
_NEGATED = re.compile(r"\b(?:not|never)[ \t]+$|n't[ \t]+$", re.I)


def _cells(line):
    return [cell.strip() for cell in line.strip().strip("|").split("|")]


def parse_parity(text, file):
    """The rows of one parity file, entries and `| Subject | State |` table lines, in order."""
    lines = text.splitlines()
    rows = []
    in_table = False
    entry = None  # [line number, ids, state, issues] of the entry being read
    fenced = False  # inside a ``` block, which holds examples, not rows

    def close():
        if entry:
            rows.append(Row(file, entry[0], entry[1], entry[2], frozenset(entry[3])))

    for number, line in enumerate(lines, 1):
        if line.lstrip().startswith("```"):
            fenced = not fenced
            continue
        if fenced:
            continue
        heading = _HEADING.match(line)
        if heading:
            close()
            entry = None
            following = next((l for l in lines[number:] if l.strip()), "")  # the next line not blank
            state = _STATE_LINE.match(following.strip())
            if state:
                ids = tuple(re.findall(r"`([^`]+)`", heading.group(1))) or (heading.group(1),)
                entry = [number, ids, state.group(1).strip("`* "), set()]
        if entry is not None:
            entry[3].update(int(n) for n in _ISSUE_IN_ROW.findall(line))
        if not line.lstrip().startswith("|"):
            in_table = False
            continue
        cells = _cells(line)
        if len(cells) >= 2 and cells[0] == "Subject" and cells[1] == "State":
            in_table = True
            continue
        if not in_table or len(cells) < 2 or set(cells[0]) <= set("-: "):
            continue
        ids = tuple(re.findall(r"`([^`]+)`", cells[0])) or (cells[0],)
        issues = frozenset(int(n) for n in _ISSUE_IN_ROW.findall(line))
        rows.append(Row(file, number, ids, cells[1].strip("`* "), issues))
    close()
    return sorted(rows, key=lambda row: row.line)


def parity_rows(parity_dir):
    """Every row of every docs/parity/*.md, by file name."""
    rows = []
    for name in sorted(os.listdir(parity_dir)):
        if name.endswith(".md"):
            with open(os.path.join(parity_dir, name), encoding="utf-8") as f:
                rows += parse_parity(f.read(), name)
    return rows


def parity_named(body):
    """The row ids an issue's `Parity:` lines name."""
    named = []
    for match in _PARITY_LINE.finditer(body or ""):
        named += re.findall(r"`([^`]+)`", match.group(1))
    return named


def closed_by(messages):
    """Issue numbers the commit messages close by GitHub's keywords, skipping "does not close #N"."""
    closed = set()
    for match in _CLOSING.finditer(messages or ""):
        if not _NEGATED.search(messages[max(0, match.start() - 20):match.start()]):
            closed.add(int(match.group(1)))
    return closed


def normalise(raw):
    """gh's JSON issues, open ones only, as Issue tuples sorted by number."""
    issues = []
    for item in raw:
        if str(item.get("state", "OPEN")).upper() != "OPEN":
            continue
        milestone = item.get("milestone") or {}
        labels = tuple(sorted(l["name"] if isinstance(l, dict) else str(l) for l in item.get("labels") or ()))
        issues.append(Issue(int(item["number"]), item.get("title", ""), labels, milestone.get("title"),
                            milestone.get("number"), item.get("body") or ""))
    return sorted(issues, key=lambda i: i.number)


def link_problems(issues, rows, closed=()):
    """(issue, problem) for each open fidelity issue not tied to its row both ways."""
    by_id = collections.defaultdict(list)
    for row in rows:
        for rid in row.ids:
            by_id[rid].append(row)
    problems = []
    for issue in issues:
        if GAP_LABEL not in issue.labels or issue.number in closed:
            continue
        named = parity_named(issue.body)
        if not named:
            problems.append((issue, "names no parity row: add a `Parity:` line naming its row id"))
        for rid in named:
            found = by_id.get(rid)
            if not found:
                problems.append((issue, f"names `{rid}`, which no parity row has"))
            elif not any(issue.number in row.issues for row in found):
                where = ", ".join(sorted({row.file for row in found}))
                problems.append((issue, f"names `{rid}` ({where}), whose row does not name #{issue.number}"))
    return problems


def state_problems(rows):
    return [row for row in rows if row.state not in STATES]


def _table(header, rows, right=()):
    align = ["--:" if i in right else "---" for i in range(len(header))]
    lines = ["| " + " | ".join(header) + " |", "|" + "|".join(align) + "|"]
    lines += ["| " + " | ".join(str(c) for c in r) + " |" for r in rows]
    return lines


def report(rows, issues, closed, issues_error=None, ref=""):
    """The status as Markdown, and whether every check passed."""
    out = ["## Renderer status", ""]
    out += [f"Generated by `tools/status/status.py` from `docs/parity/`{' at ' + ref if ref else ''} and the "
            "open issues on GitHub. The phases are in [`docs/map.md`](docs/map.md); the link rule is in "
            "[`docs/parity/README.md`](docs/parity/README.md), \"Issues\".", ""]

    out += ["### Parity rows by state", ""]
    files = sorted({row.file for row in rows}, key=lambda f: (f != "README.md", f))
    counts = {f: collections.Counter(row.state for row in rows if row.file == f) for f in files}
    total = collections.Counter(row.state for row in rows)
    body = [[f"`{f}`"] + [counts[f][s] for s in STATES] + [sum(counts[f].values())] for f in files]
    body.append(["All"] + [total[s] for s in STATES] + [len(rows)])
    out += _table(["List"] + list(STATES) + ["Rows"], body, right=range(1, len(STATES) + 2)) + [""]

    ok = True
    bad_states = state_problems(rows)
    if issues is None:
        out += ["### Issues", "", f"Not read: {issues_error or 'no issues given'}.", ""]
        ok = False
    else:
        out += ["### Open issues by milestone", ""]
        groups = collections.OrderedDict()
        for issue in sorted(issues, key=lambda i: (i.milestone is None, i.milestone_number or 0, i.milestone or "")):
            groups.setdefault(issue.milestone or "No milestone", []).append(issue)
        body = [[name, len(group), sum("bug" in i.labels for i in group), sum(GAP_LABEL in i.labels for i in group)]
                for name, group in groups.items()]
        body.append(["All", len(issues), sum("bug" in i.labels for i in issues),
                     sum(GAP_LABEL in i.labels for i in issues)])
        out += _table(["Milestone", "Open", "bug", GAP_LABEL], body, right=(1, 2, 3)) + [""]

        out += ["### Open issues by label", ""]
        labels = collections.Counter(label for i in issues for label in i.labels)
        body = [[f"`{name}`", n] for name, n in sorted(labels.items(), key=lambda kv: (-kv[1], kv[0]))]
        body.append(["no label", sum(not i.labels for i in issues)])
        out += _table(["Label", "Open"], body, right=(1,)) + [""]

        done = [i for i in issues if i.number in closed]
        out += ["### Open, but closed by a commit on this branch", ""]
        if done:
            out += ["A commit here closes these, and GitHub closes an issue only when its closing line reaches "
                    "main. A pull request into main carries these lines in its body:", ""]
            out += [f"Closes #{i.number}" for i in done] + [""]
            out += [f"- #{i.number} {i.title}" for i in done] + [""]
        else:
            out += ["None.", ""]

    out += ["### Checks", ""]
    if issues is not None:
        links = link_problems(issues, rows, closed)
        orphans = [i for i in issues if not i.milestone]
        out += [f"- Fidelity issues (label `{GAP_LABEL}`) tied to their parity rows both ways: "
                + ("all." if not links else f"{len(links)} not.")]
        out += [f"  - #{i.number} {i.title}: {problem}" for i, problem in links]
        out += ["- Open issues with a milestone: " + ("all." if not orphans else f"{len(orphans)} without.")]
        out += [f"  - #{i.number} {i.title}" for i in orphans]
        ok = ok and not links and not orphans
    out += ["- Parity rows whose state is one of the list's: " + ("all." if not bad_states else f"{len(bad_states)} not.")]
    out += [f"  - `{row.file}` line {row.line}, `{', '.join(row.ids)}`: `{row.state}`" for row in bad_states]
    ok = ok and not bad_states
    return "\n".join(out) + "\n", ok


def read_issues(root, repo=None, path=None):
    """(issues, error): from a JSON file, or from gh in root."""
    try:
        if path:
            with open(path, encoding="utf-8") as f:
                return normalise(json.load(f)), None
        command = ["gh", "issue", "list", "--state", "open", "--limit", "1000",
                   "--json", "number,title,labels,milestone,body"]
        if repo:
            command += ["--repo", repo]
        run = subprocess.run(command, cwd=root, capture_output=True, text=True, timeout=120)
        if run.returncode != 0:
            return None, f"`{' '.join(command[:3])}` failed: {run.stderr.strip() or run.returncode}"
        return normalise(json.loads(run.stdout)), None
    except (OSError, ValueError, KeyError, subprocess.SubprocessError) as e:
        return None, f"{type(e).__name__}: {e}"


def read_commits(root, ref):
    """(all commit messages reachable from ref, its short sha), or ("", "") without git."""
    try:
        log = subprocess.run(["git", "-C", root, "log", "--format=%B", ref], capture_output=True, text=True, timeout=120)
        sha = subprocess.run(["git", "-C", root, "rev-parse", "--short", ref], capture_output=True, text=True, timeout=30)
    except (OSError, subprocess.SubprocessError):
        return "", ""
    return (log.stdout if log.returncode == 0 else ""), (sha.stdout.strip() if sha.returncode == 0 else "")


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    parser.add_argument("--root", default=ROOT, help="the checkout to read docs/parity and git from")
    parser.add_argument("--issues", help="a JSON file of gh issue list output, instead of asking gh")
    parser.add_argument("--repo", help="OWNER/NAME for gh, instead of the checkout's remote")
    parser.add_argument("--git-ref", default="HEAD", help="the commit whose history's closing lines count")
    parser.add_argument("--check", action="store_true", help="exit 1 when a check fails or issues are unread")
    args = parser.parse_args(argv)

    rows = parity_rows(os.path.join(args.root, "docs", "parity"))
    issues, error = read_issues(args.root, args.repo, args.issues)
    messages, sha = read_commits(args.root, args.git_ref)
    text, ok = report(rows, issues, closed_by(messages), error, f"`{sha}`" if sha else "")
    sys.stdout.write(text)
    return 1 if args.check and not ok else 0


if __name__ == "__main__":
    sys.exit(main())
