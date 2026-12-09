// Quick fit-test mock-up of a 2U rear fan panel: a thin plate, the panel's
// full height but trimmed to a margin around the fans, with two 80 mm fan
// cutouts from lib/fan80.scad, one centered in each half of the width behind
// the plate. Checks the screw pattern and the guard's noise before the full
// panel is printed. The panel outline and mounting holes are already proven,
// so the ears are left off; the fan frames end 14 inside the rails.
//
// The fans screw on behind the plate (the +Z side as printed), so the face
// that prints down faces out of the back of the rack.
//
// Print: face down, no supports.
// Material: PLA is fine; it's a test print.

include <rack10.scad>
include <fan80.scad>

u = 2;
plate_thickness = 2;
margin = 6;                          // plate beyond the outer fan frames

h = rack_panel_height(u);
fan_xs = [for (s = [-1, 1]) PANEL_WIDTH / 2 + s * PANEL_REAR_WIDTH / 4];
x0 = min(fan_xs) - FAN_SIZE / 2 - margin;
x1 = max(fan_xs) + FAN_SIZE / 2 + margin;

linear_extrude(plate_thickness)
  difference() {
    translate([x0, 0]) offset(r = PANEL_CORNER_R) offset(delta = -PANEL_CORNER_R)
      square([x1 - x0, h]);
    for (x = fan_xs) translate([x, h / 2]) fan80_cutout();
  }
