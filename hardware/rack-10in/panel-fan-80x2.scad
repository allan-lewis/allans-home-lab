// 2U rear fan panel: two 80 mm fans (Noctua NF-A8) exhausting out of the back
// of the rack, one centered in each half of the width behind the plate, with
// the guarded cutouts from lib/fan80.scad. Fit-tested with
// panel-fan-80x2-mockup.scad. Only the outermost mounting holes are used, as
// on panel-blank.scad.
//
// The fans screw on behind the plate, between the ribs. The screw heads sit
// in counterbores in the front face, leaving the mock-up's 2 mm of plate
// under each head, so the fan screws reach as far into the fan frames as they
// did on the mock-up. The counterbore ceilings are short bridges across the
// screw holes.
//
// Print: front face down, no supports.
// Material: PETG.

include <rack10.scad>
include <fan80.scad>

u = 2;
screw_seat = 2;                      // plate left under each screw head, as on the mock-up
screw_head_d = 9;                    // counterbore diameter, clear of the fan screw heads

h = rack_panel_height(u);
fan_xs = [for (s = [-1, 1]) PANEL_WIDTH / 2 + s * PANEL_REAR_WIDTH / 4];
hole_ys = rack_hole_ys(u);

difference() {
  rack_panel(u, hole_ys = [min(hole_ys), max(hole_ys)])
    for (x = fan_xs) translate([x, h / 2]) fan80_cutout();
  translate([0, 0, -1])
    linear_extrude(PANEL_THICKNESS - screw_seat + 1)
      rack_front()
        for (x = fan_xs) translate([x, h / 2]) fan80_screw_holes(d = screw_head_d);
}
