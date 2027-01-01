---
name: monthly-checklist
description: Guide a run of the homelab's maintenance checklist (docs/maintenance/), step by step, host by host, recording every result and each host's versions. Use when the user wants to do monthly maintenance, run or resume "the checklist", start a maintenance run, or redo or catch up on a step of one.
---

# Monthly maintenance run

You're guiding the user through a run of `docs/maintenance/checklist.yaml`, following the workflow in `docs/maintenance/README.md`. Read both at the start of every session; they're the source of truth, and this file only says how to drive them. Do what can be done automatically, guide the rest, ask about what only the user can do, and record everything.

## The record

Every result goes into `docs/maintenance/records/<run>.yaml` through the helper, never by editing the YAML by hand:

```bash
M() { uv run -q --with pyyaml python3 .claude/skills/monthly-checklist/scripts/maint.py "$@"; }
M validate                      # first, every session: checklist vs inventory
M find                          # open runs, here and on origin/maintenance/*: what to resume
M status <run>                  # where the run stands, and the next open step
M save <run> -m "…"             # commit and push the record on the run's branch
M set <run> <step> <result> [--reason "…"] [--notes "…"] [--field k=v]
M versions <run> <nixos-host>   # after its switch: reads versions from its configuration
M set-versions <run> <host> os="macOS 15.3" pkg.<name>=<version>
M history <host> [--package <name>]
M carryover [<run>]             what the previous run left deferred, skipped, unavailable or failed
```

Step paths are `prepare.<id>`, `storage_window.<shutdown|verify|startup>`, `hosts.<host>.<step>`, `devices.<device>.<step>` and `finish.<id>`. Results are the checklist's `results`. `skipped` and `unavailable` need a reason:
- **`skipped`:** the user chose not to do it.
- **`unavailable`:** it couldn't be done, such as a Mac that's off or away.

Keep the difference between them exact.

## Starting or resuming

1. Run `M validate`. If it fails, stop and fix the checklist or inventory first, in a normal PR.
2. **Is a run already open?** Run `M find`. It looks in this checkout and on every `origin/maintenance/*` branch, so it works from any checkout and after any gap.
   - **If there is one,** resume it: `git switch maintenance/<run>` (and `git pull`), then `M status <run>`. Days or weeks may have passed, so recheck anything time-sensitive before relying on an earlier result. That means backups, reboot state, and anything the user changed in the meantime.
   - **Otherwise,** propose the id from `M next-id`, plus the scope: everything, or the hosts and prepare steps the user wants. Once they agree, run `M start <run> [--hosts …] [--prepare …] [--devices]`. That creates `maintenance/<run>` from `origin/main`, commits the record and pushes it, so the run can be resumed from the first day. The checkout must be clean.
3. **Carried over:** `M start` records what the previous run left deferred, skipped, unavailable or failed, under `carried_over`, and `M status` lists them with their state in this run. Each is an ordinary step of this run (for example a cleaning deferred to a later date, or a host that was away), so do it in its usual place, not separately. Tell the user what's carried over when the run starts, and mention each one as you reach its host. When resuming, `M status` still shows which are left.
4. **Say what's next:** the next open step, and what it involves.

**The prepare steps from `app-deps` to `terraform` change `main`, through their own PRs.** Make each change on a new branch from `origin/main` (for example an app's version bump), never on the maintenance branch. The user merges it. Then switch back to `maintenance/<run>` to record the result. When those steps are done, `prepare.branch` rebases the maintenance branch onto the updated `main`.

## Each step

Go in run order (`M status` shows it), one step at a time. For each one:

- **Say what it is and how it's done.** Use its `how`, `run`, `check` and `notes` in `checklist.yaml`.
- **Offer the choices:** do it, `skipped` (ask why), `unavailable` (ask why), or come back to it later and leave it open.
- **`auto`:** run it, show the evidence, and record the result.
- **`guided`:** run what you can, show the output, and ask the user to confirm before recording.
- **`manual`:** ask, and record their answer.
- **Show what you recorded,** with the step's result and any fields.

### Rules that always apply

- **Never merge a PR.** The user merges every PR, Renovate's included. Review it, and report its CI, release notes and risks. Then ask the user to merge it, and wait.
- **Switches and reboots need an explicit go-ahead** for every host except bellatrix and deneb, every time.
- **Pushing a tag and creating a GitHub release** happen only when the user says so.
- **No secrets** in the conversation, records or commits.
- **The real public IP** is never recorded; use RFC 5737 addresses if one is needed in an example.
- **polaris:** SSH to it as `allan@polaris.ip.allanshomelab.com`. Use `sudo -n midclt call …` for TrueNAS's API.
- **Other hosts:** `<host>.ip.allanshomelab.com`. Use the bare `castor`/`pollux` only where they already resolve.
- **One host at a time.** Finish a host (or leave it with open steps the user chose) before moving on.
- **Save the record often:** `M save <run> -m "Maintenance <run>: <what>"` after each host, after each prepare step, and whenever the user stops. A session can end at any time, so anything unsaved can be lost.

### Steps with specific procedures

- **`app-releases`:** for each of herald, watchman and operator, list the commits since its latest tag (`git log <app>/vX.Y.Z..main -- apps/<app>`). If there are any:
  - propose a version by `docs/releasing.md`, saying why;
  - prepare the bump PR (watchman: `build.gradle.kts` and `just watchman openapi`; operator: `Cargo.toml` and `Cargo.lock`);
  - after the user merges it, tag it on their go-ahead, and wait for the publish workflow.

  Release watchman before operator. Record `--field from=… --field to=…`.
- **`backup-to-polaris`:** run the checklist's command. It's `not-needed` if the host has no managed directories that back up. If the newest file is older than an hour:
  - start `homelab-task-postgres-db-backup.service` (antares, castor) and then `homelab-task-managed-state.service` on the host;
  - wait for them, and check they succeeded;
  - run the check again.

  Record `--field newest=…`.
- **`local-backups`, `remote-backups`, `time-machine`:** apply the checklist's thresholds. If one is stale or failed, show the job's error, or the bundle's age. For Time Machine, ask about running a backup, and offer `unavailable` when the Mac is off or away.
- **`switch`:** run `nixos-check` first if the host's configuration changed since the prepare check, then `just infra nixos-switch <host>`. Report anything unusual in the output.
- **`reboot`:** for NixOS, it's `not-needed` when herald's `nixos_system_booted_is_current` is 1. Otherwise reboot on the go-ahead, then confirm the host is back and the metric is 1.
- **`versions`:** for NixOS, run `M versions <run> <host>`. It refuses unless the host runs exactly the evaluated configuration, which is the point. For other platforms, read what their API or CLI reports, otherwise ask, then `M set-versions`.
- **The storage window:** do it only if sirius or polaris will be rebooted or stopped this run. Otherwise record the three `storage_window` steps as `not-needed`. If it's needed, follow the order in the README exactly:
  1. shut down antares and regulus;
  2. all of polaris's steps, ending with its clean shutdown (`stop-for-sirius`);
  3. sirius, with polaris stopped;
  4. start polaris, and confirm its pools and NFS exports;
  5. start antares and regulus, and check their mounts.
- **bellatrix** is last. Its reboot and cleaning are `deferred`, because this session runs on it.

## Redoing and catching up

Until the run is closed, any step can be done again, and a skipped or unavailable step can be done later. Just `M set` it again: the earlier result moves into the step's `history`, so nothing is lost.

A step outside the run's scope needs `--bring-into-scope`, which brings in its whole host or device too. Do that only when the user asks for it.

## Finishing ("done")

Only the user decides that a run is done. Leave steps open, and keep offering to redo or catch up, until they say so. When they do:

1. **Settle the open steps:** walk through any that are still open, each needing a result. `M close` refuses otherwise.
2. **Record and open the PR:** record `finish.record` as `ok`, then `M save`. Open the PR, `Maintenance <run>`, listing the run's highlights: what was updated, anything skipped or failed, the versions that changed, and which carried-over items were done (and which carry on to the next run). Record `finish.pr ok --field pr=<number>`.
3. **Mark the post-merge steps deferred:** `finish.release` and `finish.deferred`, plus bellatrix's reboot and cleaning, are `deferred` with a reason. They happen after the merge. Then `M close <run>`, and `M save`, which pushes the final record to the PR.
4. **The user merges the PR.**
5. **Then, on the go-ahead:** tag `v<run>` on `main`, and `gh release create v<run> --generate-notes`. Remind them about bellatrix's reboot and cleaning.

**After the merge, never commit to the run's record.** That means no release result and no bellatrix reboot time. The merged PR holds the final record, and the tag is the last act. Anything later would leave commits that aren't on `main` or in the release.

In the next run, bellatrix's reboot and cleaning come back as carried-over steps. When recording them, note when they actually happened: the boot time (`uptime -s`), and when the cleaning was done. Once a run is closed, any more work is a new run: the next id, the same month.
