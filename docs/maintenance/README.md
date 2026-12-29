# Monthly maintenance

Once a month, every machine in the homelab is brought up to date one host at a time, what each one runs is recorded, and the repo gets a monthly release. The steps are in [`checklist.yaml`](checklist.yaml), and each month's results go in [`records/`](records/). The monthly-checklist skill (#817) walks through it, does what it can itself, and asks for the rest. This page is the workflow it follows, and you can follow it by hand too.

```
merge Renovate PRs ─► maintenance/<month> branch ─► prepare ─► host by host ─► record ─► PR ─► merge ─► v<yyyy>.<mm>.0
      (main)               (from main)          (flakes, templates)                                      (tag on main)
```

`<month>` is the release month, e.g. `2027-01` for the release tagged `v2027.01.0`. Maintenance usually happens in the last days of the previous month, or the first days of this one.

## 1. Merge Renovate's PRs

Renovate opens PRs against `main` for container images, the apps' Go, Gradle and Cargo dependencies, Terraform providers and GitHub Actions. The NixOS flake inputs aren't among them: the maintenance branch updates those. Its [Dependency Dashboard](https://github.com/allan-lewis/allans-home-lab/issues/155) lists everything pending.

- **Merge only what CI passed.** A PR whose checks fail stays open, with a comment on why.
  - Leptos 0.8.20+ breaks operator's build. Lock-file maintenance PRs that pull it in fail CI, and wait for a fix upstream.
- **Read the release notes of anything major.** Majors are separate PRs. Upgrades that change more than an image tag need care:
  - immich and authentik: their version also selects the upstream compose file fetched at service start;
  - Terraform providers: dry-run one host with `just infra all-terraform <host> apply 0` after merging.
- **Merge them into `main` one at a time,** each with its CI green. Squash or merge commit, as the PR is.
- **Merging deploys nothing.** The image or version in `infra/` changes on `main`, and the host-by-host switches below deploy it.
- **Our own apps** (herald, watchman, operator) arrive as Renovate PRs after their releases (see [releasing](../releasing.md)). Deploy watchman before an operator that depends on it.

Merge them before creating the maintenance branch, so the branch starts from everything the month deploys.

## 2. Create the maintenance branch

```bash
git switch main && git pull
git switch -c maintenance/<month>
git push -u origin maintenance/<month>
```

Everything the month changes is committed here: the flake bumps, any fix a host needs during operations, and the month's record. Hosts are switched from this branch, and it merges into `main` at the end. Until then:

- **Don't merge other `infra/` PRs into `main`** mid-month. If one must go in, rebase the branch onto `main`, and re-switch the hosts already done.
- **App PRs** (`apps/…`) can merge any time, because they deploy only through a release and a Renovate bump.

## 3. Prepare (fleet-wide)

In this order, before touching any host:

1. **Runway checks:** `just infra all-runway` validates that VMs can be managed.
2. **Fleet flake:** `just infra nixos-flake-update` refreshes `infra/nixos/flake.lock`.
3. **Template flake:** `just infra nixos-template-flake-update` refreshes `infra/nixos/template/flake.lock`. Its nixpkgs should equal the fleet's, so rebuilt VMs start where the fleet is.
4. **Check every NixOS host builds:** `just infra nixos-check <host>` for each.
5. **VM artifacts:** the Arch ISO, the NixOS, Arch, Ubuntu and TrueNAS templates, and the TrueNAS boot disk. Then remove what they replace.

Commit the two lock files to the branch.

## 4. Host by host

The order is in `checklist.yaml`, in three parts:

1. **The storage window: sirius, then polaris.** polaris (the NAS, a VM on sirius) serves NFS to antares (`/data/immich`, `/data/media-library`) and regulus (`/data/media-library`), so their downtime affects the rest of the lab. If either will be rebooted or stopped this month:
   1. shut down antares and regulus;
   2. do sirius. Rebooting the hypervisor restarts every VM, polaris included;
   3. do polaris. Coming after sirius, it only reboots once;
   4. confirm polaris's pools are imported and its NFS exports are up;
   5. start antares and regulus again, and check their mounts.

   If neither will be rebooted or stopped, skip the shut-down and start-up. Scheduled backups to polaris that run during the window may fail once. They recover on their next run, and each host's backups step comes later.
2. **The rest of the lab:**
   - deneb first, as the sandbox that proves the month's flake;
   - then the other sandboxes, the media and app hosts;
   - castor last of the NixOS servers, since it runs Traefik, Authentik and Prometheus;
   - then the appliances and the workstations.
3. **bellatrix last.** It hosts the session guiding the month. Its backups, switch and versions happen in-session, but its **reboot and cleaning wait until after the release**, and are recorded as `deferred`.

A host's steps depend on its platform. Before a NixOS host is switched, its backups on polaris are confirmed fresh: `~/.scripts/recent-files.sh`, run in `backups-automated/<host>` on polaris (as `allan@polaris.ip.allanshomelab.com`), lists the newest files, which should be from the last hourly managed-state run. If they aren't, a backup is started on the host and the check repeated. A switch can restore managed state, so a fresh copy has to exist first. Then it's switched, rebooted if needed, its versions recorded, and it's cleaned. Some hosts have extra steps, such as polaris's replication or gan's Time Machine and Quicken.

- **Switches and reboots need your go-ahead,** except on bellatrix and deneb ([development](../development.md#deploying)).
- **Hosts switch from the maintenance branch** (`just infra nixos-switch <host>` on the branch). A NixOS host's versions are recorded once its `/run/current-system` equals what the branch evaluates to.
- **If a host needs a fix,** commit it to the branch, re-check, and re-switch any host it affects.
- **Backups that are checked automatically.** These read from polaris, as `allan@polaris.ip.allanshomelab.com`, with `sudo midclt` for TrueNAS's API:
  - **polaris's replication to rigel** (`remote-backups`): every replication task's last run is `FINISHED`, within its snapshot schedule plus 12h. pool1 runs daily, so 36h. pool0 runs weekly on Saturdays, so 7.5 days.
  - **polaris's rsync to canopus** (`local-backups`): every rsync task's last run is `SUCCESS`, within 36h (it runs daily).
  - **Time Machine for gan and tak:** the newest file in `/mnt/pool1/timemachine/allan/<host>.sparsebundle` is under 24h old.

  A stale or failed one shows its error, or asks for a backup to be run, then checks again.
- **Stopping part-way is fine.** The record shows what's done, and the skill picks up from there.

## 5. Finish and release

1. **Commit the month's record** (`records/<month>.yaml`) to the branch.
2. **Open the PR,** titled `Maintenance <month>`, with the flake bumps, any fixes and the record. Merge it once its checks pass.
3. **Tag `main` and publish the release:**
   ```bash
   git switch main && git pull
   git tag -a v<yyyy>.<mm>.0 -m "Monthly release <month>"
   git push origin v<yyyy>.<mm>.0
   gh release create v<yyyy>.<mm>.0 --generate-notes
   ```
4. **Then bellatrix's deferred steps:** reboot it if it needs one, and clean it. The next month's record notes when they were done.
   A second release in the same month is `.1`. These repo-wide tags never clash with the apps' own `<app>/vX.Y.Z` tags.

## Records

One YAML file per month, in `records/<month>.yaml`. It's the source for **what ran where, when**: a host's version history is that host's `versions` across the monthly files.

```yaml
month: 2027-01
branch: maintenance/2027-01
release: v2027.01.0
started: 2026-12-29
finished: 2027-01-02

prepare:
  runway: { date: 2026-12-29, result: pass }
  renovate: { date: 2026-12-29, merged: [812, 813] }
  flake-fleet: { date: 2026-12-29, nixpkgs_rev: a70507a }
  flake-template: { date: 2026-12-29, nixpkgs_rev: a70507a }

hosts:
  castor:
    steps:
      backups: { date: 2026-12-30, result: ok }
      switch: { date: 2026-12-30, result: ok }
      reboot: { date: 2026-12-30, result: not-needed }
      clean: { date: 2026-12-31, result: done }
    versions:
      os: NixOS 26.11.20261223.a70507a
      kernel: "7.4"
      packages:
        prometheus: 3.16.0
        grafana: 13.3.3
        traefik: 3.8.3
        vaultwarden: 1.38.0
        homelab-herald: 1.0.0
  gan:
    steps:
      os-upgrade: { date: 2027-01-01, from: "15.2", to: "15.3" }
      time-machine: { date: 2027-01-01, result: ok }
    versions:
      os: macOS 15.3

devices:
  "Allan's iPhone":
    versions: { os: iOS 20.2 }

finish:
  pr: 900
  release: v2027.01.0
```

- **Dates** are the day a step was done. `result` is `ok`, `pass`, `done`, `not-needed`, `skipped` (say why in `notes`), `deferred` (bellatrix's reboot and cleaning, done after the release) or `failed`.
- **`versions.packages`:**
  - **NixOS hosts:** every container, by name, at its image tag; the native services, such as Prometheus; and versioned compose apps (Authentik, immich). All of it is read from the switched configuration, so it needs no manual entry.
  - **Other platforms:** whatever their API or CLI reports, otherwise what you enter.
- **`notes`** can go at any level, for anything worth remembering next month.
