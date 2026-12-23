// Finger guard for the intake side of one 80 mm fan on panel-fan-80x2.scad,
// the side facing into the rack. A flat plate the size of the fan frame with
// the panel's guarded opening from lib/fan80.scad, screwed into the fan's
// intake-side corner holes with four more fan screws. It's as thick as
// panel-fan-80x2-mockup.scad, whose 2 mm under the screw heads is proven to
// leave the fan screws enough thread in the fan.
//
// Print: face down, no supports.
// Material: PETG.

include <fan80.scad>

thickness = 2;
corner_r = 4;

linear_extrude(thickness)
  difference() {
    offset(r = corner_r) offset(delta = -corner_r) square(FAN_SIZE, center = true);
    fan80_cutout();
  }
