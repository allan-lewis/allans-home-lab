# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with the OpenSCAD rack parts in `hardware/`. Paths below are relative to `hardware/`. Run recipes with `just hardware <recipe>` from the repository root, or `just <recipe>` here.

## Tooling and conventions

- **Tooling:** use the OpenSCAD development snapshot (`brew install --cask openscad@snapshot`) with `--backend=manifold`. `scripts/render.sh` puts `lib/` on `OPENSCADPATH`. Every `.scad` outside `lib/`, `reference/` and `build/` is a printable model, and the render output mirrors its path under the gitignored `build/`.
- **Shared library:** `lib/rack10.scad` holds the rack geometry. `rack_panel(u) { 2D cutouts }` builds a panel from cutouts drawn as seen from the front. `rack_front() { ... }` mirrors 3D geometry so it can also be modelled as seen from the front. Panels are modelled front face down at Z=0, with the rear toward +Z and Y up the panel. Fit-critical constants live in `lib/`, so a fix there reaches every part; validate changes to `rack10.scad` by printing `rack-10in/panel-skeleton.scad`. `lib/vents.scad` has the hex and diamond vent patterns, `lib/keystone.scad` the keystone openings and housings, and `lib/rail-mount.scad` the slide-on base and carrier for rear-rail accessories.
- **Device libraries:** a device library such as `lib/zimaboard2.scad` is shared by a fit-test mock-up and the final part, so fit changes made on the mock-up carry over. It reads `floor_thickness`, so the including file must set that variable *before* the `include` line, because OpenSCAD evaluates top-level variables in order.
- **Part conventions:**
  - Units are mm.
  - Every part has a header comment recording print orientation, supports and material.
  - Tunable values are top-level variables.
  - Files are named `<kind>-<variant>.scad`.
  - Cut text uses the stencil font in `fonts/`, with bridges at least ~1.2 mm wide.
- **Printing:** the printer is a Bambu Lab P2S; the rack is a DeskPi RackMate T2 (10"). PETG is the default material for rack parts; PLA is for test prints only. 1U panels use only the top and bottom screw-hole pairs. Parts print without supports, usually face down, so keep overhangs at 45° or steeper; parts whose cross-section matters print standing on end (see Print lessons below). Avoid tall, thin columns that stand on their own in the print, because they wobble and fail.
- **Reference models:** third-party models in `reference/` are gitignored, because their licences usually forbid redistribution. Record each one's source and licence in `reference/README.md`. They're for measurement only; parts are rebuilt from scratch.

# Hardware reference

Quick reference for the rack parts. The `.scad` sources are authoritative; recheck them before relying on a number here.

## 10" rack and 1U panel

Verified on the DeskPi RackMate T2 by printing `rack-10in/panel-skeleton.scad` (2026-10-24).

- **1U panel:** 252 wide x 44.0 tall (44.45 less a 0.45 gap) x 4 thick, corner radius 4.
- **Rear width:** 216. Anything behind the plate must fit in it to clear the rails. Ears are 18 each, so the usable X range is 18 to 234.
- **Mounting:** 7 x 10 mm horizontal slots, centers 7.8 from each side, at Y 6.125 and 37.875.
- **Rear ribs:** along the top and bottom edges, 2 thick, reaching 6 from the front face.
- **Keystones:** `port_x(n) = 126 + (n - 6.5) * 18` for ports 1-12, openings 14.85 x 19.5, bottom edge at Y 13.8, housing depth 10. Parts define `port_x` themselves; it isn't in `lib/keystone.scad`. Housings cover about X 17.6-54.4 for ports 1-2 and from 197.6 for ports 11-12.

## Reusable modules

- `lib/rack10.scad`: `rack_panel(u)`, `rack_front()`, `rack_holes`, `rack_ribs`, `rack_panel_outline`, `rack_ear_width()`, `rack_hole_xs()`, `rack_hole_ys(u)`, `rack_panel_height(u)`.
- `lib/vents.scad`: `hex_vents(size, d, web, keepout, min_feature)` for faceplates, `diamond_lattice(size, d, web, solid, min_feature)` for shelf floors, `diamond_vents(size, d, web)`.
- `lib/keystone.scad`: `keystone_opening()`, `keystone_housing(xs, y, base_z)`.
- `lib/zimaboard.scad`: `rail(x, z0, z1, height, ramp, width)`, `board_retention()`, `drive_cage()`.
- `lib/zimaboard2.scad`: retention for the ZimaBoard 2 and its PCIe NVMe card.
- `lib/switch-hub.scad`: `device_retention(pocket)` (side rails, front corner stops, rear lip) for a TL-SG105 switch and a Caseta Smart Hub; `pocket(size, clearance, x, gap)` builds a pocket for any other box-shaped device, `gap` behind the faceplate.
- `lib/fan80.scad`: 80 mm fan constants (`FAN_SIZE`, `FAN_DEPTH`, `FAN_HOLE_SPACING`) and `fan80_cutout()`, a 2D guarded opening plus horizontally slotted screw holes centered on the origin; `fan80_screw_holes(d)` alone, e.g. for counterbores.
- `lib/rail-mount.scad`: slide-on mount for rear-rail accessories. `rail_base()` (and `rail_base_print()`) is an 18 x 44 x 5 base screwed through one U's holes; `rail_carrier(depth, roof)` is a U that slides down onto it, with its back plate ending `depth` from the rail and a channel behind the base for the screw heads. Exposes `width`, `length`, `base_h` and friends, so including files shouldn't reuse those names.

## Where to start a new part

- **Shelf:** `rack-10in/shelf-zimaboard.scad`. The faceplate has hex vents, a stencil name and keystones 11-12; the floor is 6 thick with diamond windows.
- **Faceplate text:** Big Shoulders Stencil Bold, scaled so "allanshomelab.com" would be 130 wide, inset 0.3 to widen the bridges, with vents as tall as the letters.
- **Plain panel:** `panel-keystone`, `panel-keystone-labeled` (9 ports, engraved labels), `panel-cable-comb` (rear, 9 S-shaped cable slots), `panel-vanity`, `panel-vent`, `panel-blank` (2U, 1U vent field across the middle) or `panel-solid` (1U, no cutouts).
- **Rail-mounted accessory with no panel:** build it on `lib/rail-mount.scad`, as `raceway-rail.scad` (a cable channel cover) and `hook-cable-loop.scad` (a square U for a cable coil) do. Each part file lays out its own base next to the accessory, and the accessory prints standing on its bottom end.

`just hardware hw-render rack-10in/<part>.scad [yes]` takes a path relative to this directory.

## Device dimensions

- **2.5" drive cage:** 69.85 wide + 0.25 per side; 7 thick + 0.4; grooves 2.5 deep; walls and ledges 2.
- **Original ZimaBoard:** 74.6 x 34.9 x 138.1, with no clearance added because the ruler measurements run long. IceWhale's GLB is distorted, so use it for connector locations only.
- **ZimaBoard 2:** 77 x 30.8 x 140, with 0.3 clearance per side.
- **TP-Link TL-SG105:** 100 x 25 x 98 (port face width, height, depth), from TP-Link's spec, with 0.3 clearance per side; confirmed on the mock-up. Its power jack is on the LED side, so it sits 38.1 (1.5") behind the faceplate for the plug.
- **Lutron Caseta Smart Hub (L-BDG2):** 69.9 x 30.23 x 69.9, from Lutron's spec; the pocket is 0.2 per side smaller than that (69.5 x 69.5), confirmed on the mock-up. It sits with its rear in line with the switch's.

## Print lessons

- **Shelf floors:** use the diamond lattice with 25 mm diamonds and 4 mm struts, solid out to the first whole diamond at the outer edges. It printed well on the ZimaBoard 2 shelf; hexes were slow and the earlier 60 degree windows printed badly. With several fields, put them on one grid so rows and columns line up across the shelf, as `shelf-switch-hub.scad` does, rather than centering a `diamond_lattice` in each.
- **Ramps:** features starting away from the faceplate need 45 degree ramps (`rail(..., ramp = true)`).
- **Corner rounding:** keep it under half the thinnest feature, or `offset` erases that feature.
- **Retention against pulling and twisting:** hooks or catches on thin walls come off, because a pull or a twist springs the wall outward and a part's length is a long lever against a 1-2 mm hook; 45 degree catches make it worse by forcing the wall out. What held on the raceway rail was boxing each wall's foot into a closed slot (floor, inner flange, outer post), so it can only slide. Any flex a detent needs goes into a slit-freed finger, leaving the rest rigid.
- **Profiles that must be strong or exact:** print standing on end, so each layer holds the whole cross-section; undercuts and hooks then need no overhangs and bend along the layers.
- **Two boards on one shelf:** two original ZimaBoards side by side collide with keystones 2 and 11.

## Parts status (as of 2026-12-09)

- **Confirmed in print:** ZimaBoard 2 shelf with the diamond floor; switch and hub pockets on `shelf-switch-hub-mockup.scad`; original ZimaBoard fit mock-up; SSD cage prototype; `raceway-rail.scad` and the slide-on `hook-cable-loop.scad` on `lib/rail-mount.scad`, with captured feet and detent fingers; `panel-fan-80x2.scad` with two NF-A8 fans, counterbored to leave 2 mm under the fan screw heads, and `guard-fan-80.scad` on the intake side. The panel's mock-up, `panel-fan-80x2-mockup.scad`, fit with round holes but bent the plate slightly, so the fan screw holes are slotted 1.5 mm horizontally.
- **No print result yet:** `shelf-zimaboard.scad`; `shelf-switch-hub.scad`; `panel-cable-comb.scad`.
- **Shelved:** the USW-Flex-2.5G-8-PoE mount is good enough as-is, so leave it and its clips alone unless asked. The rear bumps sit several mm behind the switch, and the drop-in clips (2-5 mm) didn't fit.
- **Cabling for the original ZimaBoard:** its power/SATA adapter is proprietary, so extend on the drive side with male-to-female SATA extenders, not female-to-female.
