// 80 mm case fan: frame, screw pattern and a finger guard cut through a
// panel. Shared by panel-fan-80x2-mockup.scad and the final fan panel, so
// fit changes made on the mock-up carry over.
//
// The guard is a hub disc over the fan's motor hub, held by spokes and one
// ring, all in the plane of the panel so it prints face down without
// bridging. It's kept sparse because a dense grille right at the blade tips
// is the main source of fan noise.

FAN_SIZE = 80;                       // frame width and height
FAN_DEPTH = 25;                      // frame thickness, behind the panel
FAN_HOLE_SPACING = 71.5;             // screw hole centers, square pattern
FAN_HOLE_D = 5;                      // clearance for standard self-tapping fan screws
FAN_HOLE_SLOT = 1.5;                 // extra horizontal length, so the holes take up spacing error

fan_bore = 76;                       // opening in front of the blades
fan_hub_d = 30;                      // solid disc in front of the motor hub
fan_spokes = 4;                      // spokes from the hub to the rim, starting at 45 degrees
fan_spoke_width = 2.4;
fan_ring_d = 53;                     // guard ring between the hub and the rim, centerline
fan_ring_width = 2;

// 2D screw holes for one fan, centered on the origin, slotted horizontally.
// d widens them, e.g. for a counterbore.
module fan80_screw_holes(d = FAN_HOLE_D, slot = FAN_HOLE_SLOT) {
  for (x = [-1, 1], y = [-1, 1])
    translate([x, y] * FAN_HOLE_SPACING / 2)
      hull()
        for (dx = [-slot / 2, slot / 2])
          translate([dx, 0]) circle(d = d, $fn = 32);
}

// 2D cutouts for one fan, centered on the origin: the guarded opening and
// the four screw holes
module fan80_cutout() {
  difference() {
    circle(d = fan_bore, $fn = 96);
    circle(d = fan_hub_d, $fn = 64);
    for (i = [0 : fan_spokes - 1])
      rotate(45 + i * 360 / fan_spokes)
        translate([0, -fan_spoke_width / 2]) square([fan_bore, fan_spoke_width]);
    difference() {
      circle(d = fan_ring_d + fan_ring_width, $fn = 96);
      circle(d = fan_ring_d - fan_ring_width, $fn = 96);
    }
  }
  fan80_screw_holes();
}
