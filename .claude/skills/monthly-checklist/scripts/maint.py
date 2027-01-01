#!/usr/bin/env python3
"""Run records for the monthly maintenance checklist (docs/maintenance/).

The skill (../SKILL.md) uses this for everything that touches a record, so
records stay consistent: run ids, scope, results, redos, closing a run, and
version capture. Run it from anywhere in the repo:

    uv run --with pyyaml python3 .claude/skills/monthly-checklist/scripts/maint.py <command> ...

Commands:
    find                             open (and recent) runs, on this checkout and on
                                     origin/maintenance/* branches: where to resume
    validate                         checklist vs inventory, and the checklist itself
    next-id [--month YYYY.MM]        the next run id (YYYY.MM.N)
    start RUN [--hosts a,b] [--prepare x,y] [--devices]
                                     create the run's record. Scope defaults to everything;
                                     with --hosts/--prepare it's only those, plus the devices
                                     if --devices. It creates maintenance/RUN from origin/main,
                                     commits the record there and pushes it (--no-git skips that)
    save RUN [-m MESSAGE]            commit and push the run's record on its branch
    sync RUN                         add steps the checklist gained since the run started (open,
                                     or out-of-scope), and follow its step and host order;
                                     nothing is removed
    status RUN                       every step's current result; the next open one
    set RUN STEP RESULT [--reason R] [--notes N] [--field k=v ...] [--bring-into-scope]
                                     record a step's result. An earlier result is kept in its
                                     history, so a step can be redone, or a skipped one done
                                     later, until the run is closed. An out-of-scope step
                                     needs --bring-into-scope, which also brings in the rest
                                     of its host or device
    versions RUN HOST                capture a NixOS host's versions from its switched config
    set-versions RUN HOST k=v ...    record another platform's versions (os=..., pkg.<name>=...)
    carryover [RUN]                  the steps left deferred, skipped, unavailable or failed in the
                                     run before RUN (default: the latest run), to pick up next
    close RUN                        mark the run done (refuses while steps are open)
    history HOST [--package NAME]    a host's versions across every record, in run order

STEP is a path: prepare.<id>, storage_window.<id>, hosts.<host>.<step>,
devices.<device>.<step> or finish.<id>.
"""

from __future__ import annotations

import argparse
import datetime as dt
import json
import re
import subprocess
import sys
import tomllib
from pathlib import Path

import yaml

ROOT = Path(subprocess.run(["git", "rev-parse", "--show-toplevel"], capture_output=True, text=True, check=True).stdout.strip())
CHECKLIST = ROOT / "docs/maintenance/checklist.yaml"
RECORDS = ROOT / "docs/maintenance/records"
INVENTORY = ROOT / "infra/inventory/hosts"
NIXOS = ROOT / "infra/nixos"
RUN_ID = re.compile(r"^(\d{4})\.(\d{2})\.(\d+)$")
OPEN = None  # a step's result before anything is recorded
NEEDS_REASON = {"skipped", "unavailable"}
STORAGE_WINDOW_STEPS = ["shutdown", "verify", "startup"]


def die(message: str) -> None:
    print(f"error: {message}", file=sys.stderr)
    sys.exit(1)


def load_checklist() -> dict:
    return yaml.safe_load(CHECKLIST.read_text())


def load_inventory() -> dict[str, dict]:
    hosts = {}
    for path in sorted(INVENTORY.glob("*.toml")):
        host = tomllib.loads(path.read_text())
        hosts[host["name"]] = host
    return hosts


def host_steps(checklist: dict, inventory: dict, entry: dict) -> list[str]:
    if "steps" in entry:
        # A host with its own order replaces its platform's defaults.
        return list(entry["steps"])
    host = inventory[entry["name"]]
    platform = checklist["platforms"][host["platform"]]
    if host["role"] == "tinker" and "sandbox" in platform:
        key = "sandbox"
    elif host["variant"] in platform:
        key = host["variant"]
    else:
        key = "default"
    if key not in platform:
        die(f"{entry['name']}: no default steps for platform {host['platform']}/{host['variant']}")
    steps = list(platform[key]) + list(entry.get("extra", []))
    if host.get("runtime", {}).get("kind") == "vm":
        # A VM has no hardware of its own: its hypervisor's cleaning covers it.
        steps = [s for s in steps if s != "clean"]
    return steps


def record_path(run: str) -> Path:
    if not RUN_ID.match(run):
        die(f"run id must be YYYY.MM.N, not {run!r}")
    return RECORDS / f"{run}.yaml"


def git(*args: str, check: bool = True) -> str:
    result = subprocess.run(["git", *args], capture_output=True, text=True, cwd=ROOT)
    if check and result.returncode != 0:
        die(f"git {' '.join(args)} failed:\n{result.stderr.strip()}")
    return result.stdout.strip()


def current_branch() -> str:
    return git("rev-parse", "--abbrev-ref", "HEAD")


def load_record(run: str) -> dict:
    path = record_path(run)
    if not path.exists():
        branch = f"maintenance/{run}"
        die(f"no record for run {run} in this checkout (on {current_branch()}). "
            f"Its record lives on {branch}: `git switch {branch}` (see `find`), or start it.")
    return yaml.safe_load(path.read_text())


def save_record(run: str, record: dict) -> None:
    path = record_path(run)
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(yaml.safe_dump(record, sort_keys=False, allow_unicode=True, width=100))


def today() -> str:
    return dt.date.today().isoformat()


# --- validate ----------------------------------------------------------------

def cmd_validate(_args) -> None:
    checklist, inventory = load_checklist(), load_inventory()
    problems = []
    names = [h["name"] for h in checklist["hosts"]]
    for name in sorted(set(inventory) - set(names)):
        problems.append(f"inventory host {name} isn't in checklist.yaml's hosts")
    for name in sorted(set(names) - set(inventory)):
        problems.append(f"checklist host {name} isn't in infra/inventory/hosts/")
    for name in sorted({n for n in names if names.count(n) > 1}):
        problems.append(f"host {name} is listed more than once")
    used = set()
    for entry in checklist["hosts"]:
        if entry["name"] not in inventory:
            continue
        steps = host_steps(checklist, inventory, entry)
        used |= set(steps)
        for step in entry.get("deferred", []):
            if step not in steps:
                problems.append(f"{entry['name']}: deferred step {step} isn't one of its steps")
    for device in checklist.get("devices", []):
        used |= set(device["steps"])
    for step in sorted(used - set(checklist["steps"])):
        problems.append(f"step {step} is used but not defined under steps")
    for step in sorted(set(checklist["steps"]) - used):
        problems.append(f"step {step} is defined but never used")
    for window_host in checklist["storage_window"]["before"][0]["hosts"]:
        if window_host not in inventory:
            problems.append(f"storage window host {window_host} isn't in the inventory")
    if problems:
        print("\n".join(problems))
        sys.exit(1)
    print(f"ok: {len(names)} hosts, {len(checklist['steps'])} steps, {len(checklist['prepare'])} prepare steps")


# --- next-id -----------------------------------------------------------------

def cmd_next_id(args) -> None:
    month = args.month
    if month is None:
        now = dt.date.today()
        # From the 15th on, maintenance is for next month's release.
        target = (now.replace(day=1) + dt.timedelta(days=32)).replace(day=1) if now.day >= 15 else now
        month = f"{target.year:04d}.{target.month:02d}"
    if not re.match(r"^\d{4}\.\d{2}$", month):
        die("--month must be YYYY.MM")
    used = []
    for path in RECORDS.glob(f"{month}.*.yaml"):
        m = RUN_ID.match(path.stem)
        if m:
            used.append(int(m.group(3)))
    git("fetch", "--quiet", "--tags", "origin", check=False)
    for tag in git("tag", "-l", f"v{month}.*").split():
        m = RUN_ID.match(tag.removeprefix("v"))
        if m:
            used.append(int(m.group(3)))
    for ref in git("branch", "-r", "--list", f"origin/maintenance/{month}.*").split():
        m = RUN_ID.match(ref.strip().removeprefix("origin/maintenance/"))
        if m:
            used.append(int(m.group(3)))
    print(f"{month}.{max(used) + 1 if used else 0}")


# --- start -------------------------------------------------------------------

def step_entry(in_scope: bool) -> dict:
    return {"result": OPEN} if in_scope else {"result": "out-of-scope"}


CARRY_RESULTS = ("deferred", "skipped", "unavailable", "failed")


def previous_run(before: str | None) -> str | None:
    """The latest run with a record, older than `before` (or the latest of all)."""
    runs = [p.stem for p in sorted(RECORDS.glob("*.yaml"), key=run_sort_key) if RUN_ID.match(p.stem)]
    if before:
        key = tuple(int(x) for x in RUN_ID.match(before).groups())
        runs = [r for r in runs if tuple(int(x) for x in RUN_ID.match(r).groups()) < key]
    return runs[-1] if runs else None


def carryover_items(run: str) -> list[dict]:
    """Host, device, prepare and window steps that `run` left undone, to carry forward.
    Its own finish steps aren't carried: they belong to that run."""
    record = yaml.safe_load(record_path(run).read_text())
    items = []
    for path, entry in iter_steps(record):
        if path.startswith("finish."):
            continue
        result = entry.get("result")
        if result in CARRY_RESULTS:
            item = {"step": path, "result": result}
            if entry.get("reason"):
                item["reason"] = entry["reason"]
            items.append(item)
    return items


def cmd_carryover(args) -> None:
    if args.run:
        record_path(args.run)  # validates the id
        source = previous_run(args.run) if not record_path(args.run).exists() or args.before else args.run
    else:
        source = previous_run(None)
    if not source:
        die("no earlier run to carry over from")
    items = carryover_items(source)
    print(f"carried over from {source}: {len(items) or 'nothing'}")
    for item in items:
        reason = f"  ({item['reason']})" if item.get("reason") else ""
        print(f"  {item['result']:12} {item['step']}{reason}")


def cmd_start(args) -> None:
    run = args.run
    path = record_path(run)
    if path.exists():
        die(f"run {run} already has a record; use status/set, or pick the next id")
    checklist, inventory = load_checklist(), load_inventory()
    prepare_ids = [p["id"] for p in checklist["prepare"]]
    host_names = [h["name"] for h in checklist["hosts"]]
    want_prepare = set(args.prepare.split(",")) if args.prepare else set(prepare_ids)
    want_hosts = set(args.hosts.split(",")) if args.hosts else set(host_names)
    for unknown in sorted(want_prepare - set(prepare_ids)):
        die(f"unknown prepare step {unknown}")
    for unknown in sorted(want_hosts - set(host_names)):
        die(f"unknown host {unknown}")
    full = not args.prepare and not args.hosts
    with_devices = full or args.devices
    yyyy, mm, _ = RUN_ID.match(run).groups()
    record = {
        "run": run,
        "status": "open",
        "branch": checklist["run"]["branch"].replace("{run}", run),
        "release": checklist["run"]["tag"].replace("{run}", run),
        "started": today(),
        "finished": None,
        "scope": "all" if full else {
            "prepare": [p for p in prepare_ids if p in want_prepare],
            "hosts": [h for h in host_names if h in want_hosts],
            "devices": with_devices,
        },
        "prepare": {pid: step_entry(pid in want_prepare) for pid in prepare_ids},
    }
    window_hosts = [h["name"] for h in checklist["hosts"] if h.get("window") == "storage"]
    if any(h in want_hosts for h in window_hosts):
        record["storage_window"] = {s: {"result": OPEN} for s in STORAGE_WINDOW_STEPS}
    record["hosts"] = {}
    for entry in checklist["hosts"]:
        name = entry["name"]
        in_scope = name in want_hosts
        steps = {s: step_entry(in_scope) for s in host_steps(checklist, inventory, entry)}
        record["hosts"][name] = {"steps": steps, "versions": {}}
    record["devices"] = {
        d["name"]: {"steps": {s: step_entry(with_devices) for s in d["steps"]}, "versions": {}}
        for d in checklist.get("devices", [])
    }
    record["finish"] = {f["id"]: {"result": OPEN} for f in checklist["finish"]}
    source = previous_run(run)
    if source:
        # What the last run left undone, so this run picks it up: each item is a step this
        # run has too (do it as usual), listed so it isn't forgotten.
        record["carried_over"] = {"from": source, "items": carryover_items(source)}
    branch = record["branch"]
    if not args.no_git:
        if git("status", "--porcelain"):
            die("the checkout has uncommitted changes; commit or stash them first")
        git("fetch", "--quiet", "origin")
        if git("branch", "--list", branch) or git("branch", "-r", "--list", f"origin/{branch}"):
            die(f"{branch} already exists; resume that run, or pick the next id")
        git("switch", "--quiet", "-c", branch, "origin/main")
    save_record(run, record)
    if not args.no_git:
        git("add", str(path))
        git("commit", "--quiet", "-m", f"Maintenance {run}: start")
        git("push", "--quiet", "-u", "origin", branch)
        print(f"started run {run} on {branch} (pushed): {path.relative_to(ROOT)}")
    else:
        print(f"started run {run}: {path.relative_to(ROOT)} (no git)")
    carried = record.get("carried_over")
    if carried and carried["items"]:
        print(f"carried over from {carried['from']} ({len(carried['items'])}): see `status {run}`")


# --- save --------------------------------------------------------------------

def cmd_save(args) -> None:
    record = load_record(args.run)
    branch = record["branch"]
    if current_branch() != branch:
        die(f"switch to {branch} first (on {current_branch()})")
    path = record_path(args.run)
    git("add", str(path))
    if not git("diff", "--cached", "--name-only"):
        print("nothing to save")
        return
    git("commit", "--quiet", "-m", args.message or f"Maintenance {args.run}: update record")
    git("push", "--quiet", "origin", branch)
    print(f"saved and pushed {path.relative_to(ROOT)} on {branch}")


# --- sync --------------------------------------------------------------------

def cmd_sync(args) -> None:
    record = load_record(args.run)
    if record["status"] != "open":
        die(f"run {args.run} is closed")
    checklist, inventory = load_checklist(), load_inventory()
    scope = record["scope"]
    added = []
    for entry in checklist["hosts"]:
        name = entry["name"]
        data = record["hosts"].setdefault(name, {"steps": {}, "versions": {}})
        in_scope = scope == "all" or name in scope["hosts"]
        wanted = host_steps(checklist, inventory, entry)
        old = data["steps"]
        new = {}
        for step in wanted:
            if step in old:
                new[step] = old[step]
            else:
                new[step] = step_entry(in_scope)
                added.append(f"hosts.{name}.{step}")
        for step, value in old.items():  # never drop a recorded step
            if step not in new:
                new[step] = value
        data["steps"] = new
    # Hosts follow the checklist's order (a reordered checklist reorders the run).
    order = [e["name"] for e in checklist["hosts"]]
    hosts = record["hosts"]
    reordered = {h: hosts[h] for h in order if h in hosts}
    reordered.update({h: v for h, v in hosts.items() if h not in reordered})
    if list(reordered) != list(hosts):
        added.append("(hosts reordered to the checklist's order)")
    record["hosts"] = reordered
    for pid in [p["id"] for p in checklist["prepare"]]:
        if pid not in record["prepare"]:
            record["prepare"][pid] = step_entry(scope == "all" or pid in scope["prepare"])
            added.append(f"prepare.{pid}")
    for fid in [f["id"] for f in checklist["finish"]]:
        if fid not in record["finish"]:
            record["finish"][fid] = {"result": OPEN}
            added.append(f"finish.{fid}")
    save_record(args.run, record)
    print("added: " + (", ".join(added) if added else "nothing (already in step with the checklist)"))


# --- find --------------------------------------------------------------------

def cmd_find(_args) -> None:
    git("fetch", "--quiet", "origin", check=False)
    seen = {}
    for path in RECORDS.glob("*.yaml"):
        if RUN_ID.match(path.stem):
            record = yaml.safe_load(path.read_text())
            seen[record["run"]] = (record.get("status"), "this checkout")
    for ref in git("branch", "-r", "--list", "origin/maintenance/*").split():
        ref = ref.strip()
        run = ref.removeprefix("origin/maintenance/")
        if not RUN_ID.match(run):
            continue
        shown = git("show", f"{ref}:docs/maintenance/records/{run}.yaml", check=False)
        status = (yaml.safe_load(shown) or {}).get("status") if shown else "no record"
        seen.setdefault(run, (status, ref))
    if not seen:
        print("no runs yet; start one with next-id and start")
        return
    for run in sorted(seen, key=lambda r: tuple(int(x) for x in RUN_ID.match(r).groups())):
        status, where = seen[run]
        print(f"  {run:12} {status or '?':8} {where}")
    open_runs = [r for r, (st, _) in seen.items() if st == "open"]
    if open_runs:
        print(f"resume: git switch maintenance/{open_runs[-1]} && maint.py status {open_runs[-1]}")


# --- status ------------------------------------------------------------------

def iter_steps(record: dict):
    """Every (path, entry) in run order."""
    for pid, entry in record["prepare"].items():
        yield f"prepare.{pid}", entry
    # The window wraps its hosts: shutdown, then the window's hosts, then the
    # rest of the window (verify, startup), then the other hosts.
    window = dict(record.get("storage_window") or {})
    window_hosts = {h["name"] for h in load_checklist()["hosts"] if h.get("window") == "storage"}
    if "shutdown" in window:
        yield "storage_window.shutdown", window.pop("shutdown")
    hosts = list(record["hosts"].items())
    last_window = max((i for i, (h, _) in enumerate(hosts) if h in window_hosts), default=-1)
    for i, (host, data) in enumerate(hosts):
        for step, entry in data["steps"].items():
            yield f"hosts.{host}.{step}", entry
        if i == last_window:
            for sid, entry in list(window.items()):
                yield f"storage_window.{sid}", entry
            window = {}
    for sid, entry in window.items():  # no window hosts in the record
        yield f"storage_window.{sid}", entry
    for device, data in record["devices"].items():
        for step, entry in data["steps"].items():
            yield f"devices.{device}.{step}", entry
    for fid, entry in record["finish"].items():
        yield f"finish.{fid}", entry


def cmd_status(args) -> None:
    record = load_record(args.run)
    print(f"run {record['run']} ({record['status']}), started {record['started']}, scope: "
          f"{'all' if record['scope'] == 'all' else json.dumps(record['scope'])}")
    first_open = None
    counts: dict[str, int] = {}
    for path, entry in iter_steps(record):
        result = entry.get("result") or "open"
        counts[result] = counts.get(result, 0) + 1
        if result == "out-of-scope":
            continue
        if result == "open" and first_open is None:
            first_open = path
        extra = f"  ({entry['reason']})" if entry.get("reason") else ""
        redone = f"  [{len(entry['history'])} earlier]" if entry.get("history") else ""
        print(f"  {result:12} {path}{extra}{redone}")
    print("totals:", ", ".join(f"{k} {v}" for k, v in sorted(counts.items())))
    carried = record.get("carried_over") or {}
    if carried.get("items"):
        steps = dict(iter_steps(record))
        pending = 0
        print(f"carried over from {carried['from']}:")
        for item in carried["items"]:
            here = steps.get(item["step"])
            now = (here or {}).get("result") or ("open" if here is not None else "not in this run")
            if now not in ("ok", "not-needed"):
                pending += 1
            reason = f"  ({item['reason']})" if item.get("reason") else ""
            print(f"  {item['result']:12} {item['step']}{reason}  -> here: {now}")
        print(f"carried over, still to do: {pending} of {len(carried['items'])}")
    print(f"next: {first_open}" if first_open else "next: nothing open; close the run when you're happy with it")


# --- set ---------------------------------------------------------------------

def find_entry(record: dict, step_path: str) -> tuple[dict, str, str | None]:
    """The step's entry, its section, and its host or device (None for fleet steps)."""
    section, _, rest = step_path.partition(".")
    if section in ("prepare", "finish", "storage_window"):
        entries = record.get(section) or {}
        if rest not in entries:
            die(f"no step {step_path} in this run")
        return entries[rest], section, None
    if section in ("hosts", "devices"):
        for name, data in record[section].items():
            if rest.startswith(name + "."):
                step = rest[len(name) + 1:]
                if step not in data["steps"]:
                    die(f"{name} has no step {step} (it has: {', '.join(data['steps'])})")
                return data["steps"][step], section, name
        die(f"no {section[:-1]} in {step_path}")
    die(f"step path must start with prepare, storage_window, hosts, devices or finish: {step_path}")


def bring_into_scope(record: dict, section: str, name: str | None, step_path: str) -> None:
    """Open an out-of-scope step, and the rest of its host or device, and widen the scope."""
    scope = record["scope"]
    if section in ("hosts", "devices"):
        for entry in record[section][name]["steps"].values():
            if entry.get("result") == "out-of-scope":
                entry["result"] = OPEN
        if scope != "all":
            if section == "hosts" and name not in scope["hosts"]:
                order = list(record["hosts"])
                scope["hosts"] = sorted(scope["hosts"] + [name], key=order.index)
            if section == "devices":
                scope["devices"] = True
    else:
        entry, _, _ = find_entry(record, step_path)
        entry["result"] = OPEN
        if scope != "all" and section == "prepare":
            order = list(record["prepare"])
            step_id = step_path.split(".", 1)[1]
            scope["prepare"] = sorted(set(scope["prepare"]) | {step_id}, key=order.index)
    print(f"brought {name or step_path} into this run's scope")


def cmd_set(args) -> None:
    record = load_record(args.run)
    if record["status"] != "open":
        die(f"run {args.run} is closed; start the next run (next-id) to do more")
    results = load_checklist()["results"]
    if args.result not in results:
        die(f"result must be one of: {', '.join(results)}")
    if args.result in NEEDS_REASON and not args.reason:
        die(f"{args.result} needs --reason")
    entry, section, name = find_entry(record, args.step)
    if entry.get("result") == "out-of-scope":
        if not args.bring_into_scope:
            die(f"{args.step} is out of this run's scope; add --bring-into-scope to include it")
        bring_into_scope(record, section, name, args.step)
    if entry.get("result") is not OPEN:
        # A redo, or doing a step that was skipped: keep what was there.
        previous = {k: v for k, v in entry.items() if k != "history"}
        entry.setdefault("history", []).append(previous)
    history = entry.get("history")
    entry.clear()
    entry.update({"result": args.result, "date": today()})
    if args.reason:
        entry["reason"] = args.reason
    if args.notes:
        entry["notes"] = args.notes
    for field in args.field or []:
        key, _, value = field.partition("=")
        entry[key] = value
    if history:
        entry["history"] = history
    save_record(args.run, record)
    print(f"{args.step}: {args.result}" + (f" (earlier: {', '.join(h['result'] for h in history)})" if history else ""))


# --- versions ----------------------------------------------------------------

NIX_VERSIONS = r"""
c: let
  ver = p: if p != null && p ? version then p.version else null;
  svc = s: if (s.enable or false) && (s ? package) then ver s.package else null;
  tag = image: let
    noDigest = builtins.head (builtins.split "@" image);
    parts = builtins.filter builtins.isString (builtins.split ":" noDigest);
  in if builtins.length parts > 1 then builtins.elemAt parts (builtins.length parts - 1) else "latest";
  homelab = c.services.homelab or {};
  compose = name: let m = homelab.${name} or {}; in if (m.enable or false) then (m.version or null) else null;
in {
  os = "NixOS " + c.system.nixos.version;
  kernel = c.boot.kernelPackages.kernel.version;
  toplevel = c.system.build.toplevel.outPath;
  packages =
    (builtins.mapAttrs (_: v: tag v.image) c.virtualisation.oci-containers.containers)
    // {
      prometheus = svc (c.services.prometheus or {});
      alertmanager = svc (c.services.prometheus.alertmanager or {});
      grafana = svc (c.services.grafana or {});
      traefik = svc (c.services.traefik or {});
      gatus = svc (c.services.gatus or {});
      authentik = compose "authentikCompose";
      immich = compose "immichCompose";
    };
}
"""


def ssh_target(host: str) -> str:
    return f"{host}.ip.allanshomelab.com"


def cmd_versions(args) -> None:
    record = load_record(args.run)
    if record["status"] != "open":
        die(f"run {args.run} is closed")
    inventory = load_inventory()
    if args.host not in inventory or inventory[args.host]["platform"] != "nixos":
        die(f"{args.host} isn't a NixOS host; use set-versions")
    evaluated = subprocess.run(
        ["nix", "eval", "--json", f".#nixosConfigurations.{args.host}.config", "--apply", NIX_VERSIONS],
        capture_output=True, text=True, cwd=NIXOS,
    )
    if evaluated.returncode != 0:
        die(f"nix eval failed:\n{evaluated.stderr[-2000:]}")
    data = json.loads(evaluated.stdout)
    running = subprocess.run(
        ["ssh", "-o", "BatchMode=yes", "-o", "ConnectTimeout=10", ssh_target(args.host), "readlink -f /run/current-system"],
        capture_output=True, text=True,
    )
    current = running.stdout.strip()
    if running.returncode != 0 or current != data["toplevel"]:
        die(
            f"{args.host} isn't running the evaluated configuration, so its versions can't be read from it.\n"
            f"  evaluated: {data['toplevel']}\n  running:   {current or running.stderr.strip()}\n"
            "Switch it first (or record its versions with set-versions)."
        )
    versions = {
        "os": data["os"],
        "kernel": data["kernel"],
        "system": data["toplevel"],
        "packages": {k: v for k, v in sorted(data["packages"].items()) if v is not None},
    }
    record["hosts"][args.host]["versions"] = versions
    step = record["hosts"][args.host]["steps"].get("versions")
    if step is not None and step.get("result") != "out-of-scope":
        if step.get("result") is not OPEN:
            step.setdefault("history", []).append({k: v for k, v in step.items() if k != "history"})
        history = step.get("history")
        step.clear()
        step.update({"result": "ok", "date": today()})
        if history:
            step["history"] = history
    save_record(args.run, record)
    print(f"{args.host}: {versions['os']}, kernel {versions['kernel']}, {len(versions['packages'])} packages")


def cmd_set_versions(args) -> None:
    record = load_record(args.run)
    if record["status"] != "open":
        die(f"run {args.run} is closed")
    for section in ("hosts", "devices"):
        if args.host in record[section]:
            target = record[section][args.host].setdefault("versions", {})
            break
    else:
        die(f"no host or device {args.host} in this run")
    for pair in args.values:
        key, _, value = pair.partition("=")
        if key.startswith("pkg."):
            target.setdefault("packages", {})[key[4:]] = value
        else:
            target[key] = value
    save_record(args.run, record)
    print(f"{args.host}: {json.dumps(target)}")


# --- close -------------------------------------------------------------------

def cmd_close(args) -> None:
    record = load_record(args.run)
    if record["status"] != "open":
        die(f"run {args.run} is already closed")
    still_open = [p for p, e in iter_steps(record) if e.get("result") is OPEN]
    if still_open:
        die("these steps have no result yet (do them, or record skipped/unavailable/not-needed):\n  "
            + "\n  ".join(still_open))
    record["status"] = "done"
    record["finished"] = today()
    save_record(args.run, record)
    print(f"run {args.run} closed")


# --- history -----------------------------------------------------------------

def run_sort_key(path: Path):
    m = RUN_ID.match(path.stem)
    return tuple(int(x) for x in m.groups()) if m else (0, 0, 0)


def cmd_history(args) -> None:
    rows = []
    for path in sorted(RECORDS.glob("*.yaml"), key=run_sort_key):
        if not RUN_ID.match(path.stem):
            continue
        record = yaml.safe_load(path.read_text())
        for section in ("hosts", "devices"):
            versions = (record.get(section, {}).get(args.host) or {}).get("versions") or {}
            if versions:
                rows.append((record["run"], versions))
    if not rows:
        print(f"no versions recorded for {args.host}")
        return
    for run, versions in rows:
        if args.package:
            value = (versions.get("packages") or {}).get(args.package)
            print(f"{run}  {args.package} {value if value is not None else '-'}")
        else:
            packages = versions.get("packages") or {}
            summary = ", ".join(f"{k} {v}" for k, v in packages.items())
            print(f"{run}  {versions.get('os', '-')}" + (f", kernel {versions['kernel']}" if versions.get("kernel") else "")
                  + (f"\n        {summary}" if summary else ""))


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = parser.add_subparsers(dest="command", required=True)
    sub.add_parser("validate").set_defaults(func=cmd_validate)
    p = sub.add_parser("next-id"); p.add_argument("--month"); p.set_defaults(func=cmd_next_id)
    p = sub.add_parser("start"); p.add_argument("run"); p.add_argument("--hosts"); p.add_argument("--prepare")
    p.add_argument("--devices", action="store_true"); p.add_argument("--no-git", action="store_true")
    p.set_defaults(func=cmd_start)
    sub.add_parser("find").set_defaults(func=cmd_find)
    p = sub.add_parser("save"); p.add_argument("run"); p.add_argument("-m", "--message"); p.set_defaults(func=cmd_save)
    p = sub.add_parser("sync"); p.add_argument("run"); p.set_defaults(func=cmd_sync)
    p = sub.add_parser("status"); p.add_argument("run"); p.set_defaults(func=cmd_status)
    p = sub.add_parser("carryover"); p.add_argument("run", nargs="?"); p.add_argument("--before", action="store_true", help="treat RUN as the new run, and show what the run before it left")
    p.set_defaults(func=cmd_carryover)
    p = sub.add_parser("set"); p.add_argument("run"); p.add_argument("step"); p.add_argument("result")
    p.add_argument("--reason"); p.add_argument("--notes"); p.add_argument("--field", action="append")
    p.add_argument("--bring-into-scope", action="store_true"); p.set_defaults(func=cmd_set)
    p = sub.add_parser("versions"); p.add_argument("run"); p.add_argument("host"); p.set_defaults(func=cmd_versions)
    p = sub.add_parser("set-versions"); p.add_argument("run"); p.add_argument("host"); p.add_argument("values", nargs="+")
    p.set_defaults(func=cmd_set_versions)
    p = sub.add_parser("close"); p.add_argument("run"); p.set_defaults(func=cmd_close)
    p = sub.add_parser("history"); p.add_argument("host"); p.add_argument("--package"); p.set_defaults(func=cmd_history)
    args = parser.parse_args()
    args.func(args)


if __name__ == "__main__":
    main()
