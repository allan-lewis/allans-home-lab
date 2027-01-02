# Monthly maintenance

Once a month, every machine in the homelab is brought up to date one host at a time, what each one runs is recorded, and the repo gets a monthly release. The steps are in [`checklist.yaml`](checklist.yaml), and each run's results go in [`records/`](records/). The monthly-checklist skill (#817) walks through it, does what it can itself, and asks for the rest. This page is the workflow it follows, and you can follow it by hand too.

```
on main:    app deps ─► app releases ─► Renovate run ─► infra deps ─► Terraform
on branch:  maintenance/<run> ─► flakes, templates ─► host by host ─► record ─► PR ─► merge
on main:    tag v<run>
```

## Runs

Each pass through the checklist is a **run**, identified as `<yyyy>.<mm>.<n>`, e.g. `2027.01.0`:
- `<yyyy>.<mm>` is the release month. Maintenance usually happens in the last days of the previous month, or the first days of this one.
- `<n>` is the run's number within that month, starting at `0`.

The id names the branch (`maintenance/2027.01.0`), the record (`records/2027.01.0.yaml`) and the tag (`v2027.01.0`).

- **Most months have one full run.** You can run again whenever it's needed, for example to patch one host or redo a step. A second run in January is `2027.01.1`, with its own branch, record and tag.
- **A run can cover a subset:** pick the prepare steps and hosts it includes. The record lists them as its `scope`, and everything else is `out-of-scope`.
- **A run stays open until you call it done.** Until then:
  - any step can be done again;
  - a skipped or unavailable step can be done later;
  - a step outside the scope can be brought in.

  Earlier results are kept in the step's `history`. Once a run is closed, more work is a new run.
- **Any step can be skipped,** with a reason. The record keeps the difference between `skipped` (you chose not to) and `unavailable` (it couldn't be done, such as a Mac that's away). The full list of results is in `checklist.yaml` (`results`).

## 1. On main: dependencies, app releases and Terraform

A run starts with the **runway checks**: `just infra all-runway` validates that VMs can be managed.

Renovate opens PRs against `main` for the apps' Go, Gradle and Cargo dependencies, container images, the compose-driven versions, node_exporter, Terraform providers and GitHub Actions. Its [Dependency Dashboard](https://github.com/allan-lewis/allans-home-lab/issues/155) lists everything pending. The NixOS flake inputs aren't among them: the maintenance branch updates those.

**For every PR:**
- **Merge only what CI passed,** one at a time, into `main`. A PR whose checks fail stays open, with a comment on why. For example, Leptos 0.8.20+ breaks operator's build, so lock-file maintenance PRs that pull it in wait for a fix upstream.
- **Read the release notes of anything major.** Majors are separate PRs.
- **Merging deploys nothing.** The host-by-host switches do.

**In this order:**

1. **The apps' dependencies.** These are the PRs touching `apps/`, plus each app's own workflow (`herald.yml`, `watchman.yml`, `operator.yml`).
2. **Release each app that changed.** For herald, watchman and operator, check for changes since the app's latest tag: `git rev-list <app>/vX.Y.Z..main -- apps/<app>`. For each app that has changes:
   - pick the version by [releasing](../releasing.md): dependency updates and fixes are a patch, new features a minor, contract breaks a major;
   - bump it in a PR (watchman: `build.gradle.kts` plus `just watchman openapi`; operator: `Cargo.toml` and `Cargo.lock`; herald has no version in code), and merge it;
   - tag `main` with `<app>/vX.Y.Z`, and wait for the publish workflow.

   If watchman and operator both release, watchman goes first.
3. **Have Renovate pick up the new images.** Tick the re-run checkbox on the Dependency Dashboard, and wait for the bump PRs.
4. **infra's dependencies:**
   - **Image pins,** the apps' new versions included. Deploy watchman before an operator that depends on it.
   - **Compose-driven versions** (authentik, immich). Their version also selects the upstream compose file fetched at service start, so read the release notes.
   - **node_exporter.**
   - **Terraform providers.**
   - **Repo-level GitHub Actions and workflows,** the ones not specific to one app, such as `maintenance.yml`. Each app's own workflow goes with its dependencies in step 1.
5. **Terraform.** Run `just infra all-terraform-upgrade` to re-initialise the providers, then `just infra all-terraform deneb apply 0` to dry-run a host. Record the provider versions from `infra/shared/terraform/roots/host_provisioning/.terraform.lock.hcl`.

Only then create the maintenance branch, so it starts from every version the run deploys.

## 2. The maintenance branch

**At the start of the run,** `maint.py start <run>` creates `maintenance/<run>` from `origin/main`, commits the new record to it and pushes it. So the run can be picked up again from day one, from any session or checkout.

**After step 1** (once everything on `main` has merged), rebase the branch onto the updated `main`. Until then it holds only record commits, so it's trivial:

```bash
git fetch origin && git rebase origin/main && git push --force-with-lease
```

The branch then starts from every version the run deploys. Everything else the run changes is committed here too: the flake bumps, any fix a host needs during operations, and every update to the record. Hosts are switched from this branch, and it merges into `main` at the end. Until then:

- **Don't merge other `infra/` PRs into `main`** mid-month. If one must go in, rebase the branch onto `main`, and re-switch the hosts already done.
- **App PRs** (`apps/…`) can merge any time, because they deploy only through a release and a Renovate bump.

## 3. Prepare (fleet-wide)

On the maintenance branch, in this order, before touching any host:

1. **Fleet flake:** `just infra nixos-flake-update` refreshes `infra/nixos/flake.lock`.
2. **Template flake:** `just infra nixos-template-flake-update` refreshes `infra/nixos/template/flake.lock`. Its nixpkgs should equal the fleet's, so rebuilt VMs start where the fleet is.
3. **Check every NixOS host's configuration evaluates:** `just infra nixos-check <host>` for each. It evaluates the host's whole system without building it or touching the host.
4. **Sandbox VM artifacts,** in this order:
   1. the Arch ISO;
   2. the Arch template, which installs from that ISO;
   3. the NixOS and Ubuntu templates, which deneb and altair rebuild from (vega uses Arch's).

   Then commit the new manifests and `spec/*-stable.json` pointers to the branch, and clean up:
   - **On sirius:** list the VM templates and ISOs, keep each one a `spec/*-stable.json` points to, and remove the rest, one at a time, each with your go-ahead.
   - **In the repo:** delete the `infra/**/artifacts/` manifests that no stable pointer names. Git history keeps them. The TrueNAS boot disk and template need polaris stopped, so they're done as polaris's own steps, in the storage window.

Commit the two lock files to the branch.

## 4. Host by host

The order is in `checklist.yaml`, in three parts:

1. **The storage window: polaris, then sirius.** polaris (the NAS, a VM on sirius) serves NFS to antares (`/data/immich`, `/data/media-library`) and regulus (`/data/media-library`), so their downtime affects the rest of the lab. If either will be rebooted or stopped this month:
   1. shut down antares and regulus;
   2. do all of polaris's work. polaris has its own order:
      - its backup checks (replication, rsync, the Macs' Time Machine) and config export, done before the window while it still serves NFS;
      - then its OS and Tailscale upgrades, and a reboot;
      - then the boot-disk capture, with polaris stopped;
      - then the new TrueNAS template, and a rebuild from it. The old VM is moved aside (`truenas-set-aside`), never destroyed, so `truenas-roll-back` can bring it back; you delete it by hand once the new one has proven out.

      - then its versions, and a clean shutdown, ready for sirius.

      Every TrueNAS action changes something, so each one waits for an explicit go-ahead;
   3. do sirius, with polaris shut down. No VM starts with sirius (Terraform sets `on_boot = false`), so nothing comes back by itself;
   4. start polaris, and confirm its pools are imported and its NFS exports are up;
   5. start antares and regulus again, and check their mounts.

   If neither will be rebooted or stopped, skip the shut-down and start-up. Scheduled backups to polaris that run during the window may fail once. They recover on their next run, and each host's backups step comes later.
2. **The rest of the lab:**
   - deneb first, as the sandbox that proves the month's flake;
   - then the other sandboxes, the media and app hosts;
   - castor last of the NixOS servers, since it runs Traefik, Authentik and Prometheus;
   - then the appliances and the workstations.
3. **bellatrix last.** It hosts the session guiding the month. Its backups, switch and versions happen in-session, but its **reboot and cleaning wait until after the release**, and are recorded as `deferred`.

A host's steps depend on its platform. Before a NixOS host is switched, its backups on polaris are confirmed fresh: `~/.scripts/recent-files.sh`, run in `backups-automated/<host>` on polaris (as `allan@polaris.ip.allanshomelab.com`), lists the newest files, which should be from the last hourly managed-state run. If they aren't, a backup is started on the host and the check repeated. A switch can restore managed state, so a fresh copy has to exist first. Then it's switched, rebooted if needed, its versions recorded, and it's cleaned. Some hosts have extra steps, such as polaris's replication and the Macs' Time Machine checks, or electra's Quicken.

- **Switches and reboots need your go-ahead,** except on bellatrix and deneb ([development](../development.md#deploying)).
- **Hosts switch from the maintenance branch** (`just infra nixos-switch <host>` on the branch). A NixOS host's versions are recorded once its `/run/current-system` equals what the branch evaluates to.
- **If a host needs a fix,** commit it to the branch, re-check, and re-switch any host it affects.
- **Backups that are checked automatically.** These read from polaris, as `allan@polaris.ip.allanshomelab.com`, with `sudo midclt` for TrueNAS's API:
  - **polaris's replication to rigel** (`remote-backups`): every replication task's last run is `FINISHED`, within its snapshot schedule plus 12h. pool1 runs daily, so 36h. pool0 runs weekly on Saturdays, so 7.5 days.
  - **polaris's rsync to canopus** (`local-backups`): every rsync task's last run is `SUCCESS`, within 36h (it runs daily).
  - **Time Machine for electra and mimosa** (a polaris step, before the storage window, so the Macs' backups are known before polaris is touched): the newest file in the Mac's bundle in `/mnt/pool1/timemachine/allan/` is under 24h old. A bundle keeps the Mac's name from when its backups began (electra's is `gan.sparsebundle`, and mimosa's is `tak.sparsebundle`).

  A stale or failed one shows its error, or asks for a backup to be run, then checks again.
- **Stopping part-way is fine.** The record shows what's done, and the skill picks up from there.

## 5. Finish and release

The record is finished and the run closed **before** the PR merges, so the merged PR holds the final record. The tag comes last, and nothing about the run is committed after it.

1. **Commit the run's record** (`records/<run>.yaml`) to the branch.
2. **Open the PR,** titled `Maintenance <run>`, with the flake bumps, any fixes and the record, and record its number (`finish.pr`).
3. **Record the post-merge steps as `deferred`:** `finish.release`, `finish.deferred`, and bellatrix's reboot and cleaning. They happen after the merge.
4. **Close the run** (`maint.py close <run>`), and push the record to the PR.
5. **Merge the PR** once its checks pass.
6. **Tag `main` and publish the release:**
   ```bash
   git switch main && git pull
   git tag -a v<run> -m "Maintenance release <run>"
   git push origin v<run>
   gh release create v<run> --generate-notes
   ```
   This isn't recorded in the run's record: the tag and the release are the record.
7. **Then bellatrix's deferred steps:** reboot it if it needs one, and clean it. Don't commit them to the closed run. The next run carries bellatrix's reboot and cleaning over (`carried_over`), and its record notes when they happened, for example the boot time.

These repo-wide tags never clash with the apps' own `<app>/vX.Y.Z` tags.

## The skill and its helper

The `monthly-checklist` skill (`.claude/skills/monthly-checklist/`) guides a run. Everything it records goes through its helper, which you can also run yourself:

```bash
uv run -q --with pyyaml python3 .claude/skills/monthly-checklist/scripts/maint.py <command>
```

| Command | What it does |
|---|---|
| `validate` | Checks the checklist against the inventory. CI runs it too. |
| `find` | Find open runs, in this checkout and on `origin/maintenance/*`: what to resume. |
| `next-id`, `start`, `status` | Pick a run's id; create its branch and record, then commit and push them; see what's left. |
| `save` | Commit and push the record on the run's branch. |
| `set` | Record a step's result, keeping any earlier one. |
| `versions`, `set-versions` | Record what a host runs. |
| `sync` | Add steps the checklist gained mid-run to an open run's record. |
| `carryover` | What the previous run left deferred, skipped, unavailable or failed. `start` records these in the new run (`carried_over`), and `status` shows which are still to do. |
| `close` | Close a run. It refuses while steps are open. |
| `history <host> [--package <name>]` | A host's versions across every run. |

## Records

One YAML file per run, in `records/<run>.yaml`. It's the source for **what ran where, when**: a host's version history is that host's `versions` across the records, in run order.

```yaml
run: 2027.01.0
branch: maintenance/2027.01.0
release: v2027.01.0
started: 2026-12-29
finished: 2027-01-02
scope: all            # or a list, e.g. { prepare: [flake-fleet, nixos-check], hosts: [castor] }

prepare:
  runway: { date: 2026-12-29, result: pass }
  renovate: { date: 2026-12-29, merged: [812, 813] }
  flake-fleet: { date: 2026-12-29, nixpkgs_rev: a70507a }
  flake-template: { date: 2026-12-29, nixpkgs_rev: a70507a }

hosts:
  castor:
    steps:
      backup-to-polaris: { date: 2026-12-30, result: ok, newest: "2026-12-30 10:10" }
      switch: { date: 2026-12-30, result: ok }
      reboot: { date: 2026-12-30, result: not-needed }
      clean: { date: 2026-12-31, result: skipped, reason: "rack moved next month; clean then" }
    versions:
      os: NixOS 26.11.20261223.a70507a
      kernel: "7.4"
      packages:
        prometheus: 3.16.0
        grafana: 13.3.3
        traefik: 3.8.3
        vaultwarden: 1.38.0
        homelab-herald: 1.0.0
  electra:
    steps:
      os-upgrade: { date: 2027-01-01, from: "15.2", to: "15.3" }
      time-machine: { date: 2027-01-01, result: unavailable, reason: "away; can't back up over the VPN", newest: 2026-12-23 }
    versions:
      os: macOS 15.3

devices:
  "Allan's iPhone":
    versions: { os: iOS 20.2 }

finish:
  pr: 900
  release: v2027.01.0
```

- **Dates** are the day a step was done, or was skipped.
- **`result`** is one of `checklist.yaml`'s `results`:
  - `ok` or `failed`;
  - `not-needed`;
  - `skipped` (you chose not to; `reason` required);
  - `unavailable` (couldn't be done; `reason` required);
  - `deferred`;
  - `out-of-scope`.
- **`versions.packages`:**
  - **NixOS hosts:** every container, by name, at its image tag; the native services, such as Prometheus; and versioned compose apps (Authentik, immich). All of it is read from the switched configuration, so it needs no manual entry.
  - **Other platforms:** whatever their API or CLI reports, otherwise what you enter.
- **`notes`** can go at any level, for anything worth remembering next run.
