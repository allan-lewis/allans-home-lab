// Quick fit-test mock-up of the switch and hub shelf (shelf-switch-hub.scad):
// the same retention, from lib/switch-hub.scad, on a thin open floor with no
// faceplate. The floor's front edge is where the faceplate's rear face would
// be, so the switch's power plug can be checked in the gap ahead of it.
// "REAR" is engraved in the floor strip at the rear of each pocket, reading
// the right way up with the front toward you.
//
// Print: floor down, no supports.
// Material: PLA is fine; it's a test print.

floor_thickness = 2;                 // set before the include, which uses it
include <switch-hub.scad>
use <../fonts/BigShouldersStencil-Variable.ttf>

frame = 8;                           // floor strip width around each opening
mark_size = 5;                       // "REAR" letter height
mark_depth = 1;                      // engraved into the floor's top
font = "Big Shoulders Stencil:style=Bold";

// Open frame under pocket p, from the faceplate back, seen from the front, in
// X/Z. The front stops stand on its side strips.
module pocket_frame(p) {
  difference() {
    translate([p[0] - rail_wall, PANEL_THICKNESS])
      square([p[2] + 2 * rail_wall, pocket_end(p) - PANEL_THICKNESS]);
    translate([p[0] + frame, PANEL_THICKNESS + frame])
      square([p[2] - 2 * frame, lip_z(p) - frame - PANEL_THICKNESS - frame]);
  }
}

// Modeled in panel space, then laid on its floor
rotate([90, 0, 0])
  rack_front() {
    // Floor: the frames, drawn in X/Z, extruded up from Y=0, joined by a
    // strip along the front
    difference() {
      translate([0, floor_thickness, 0])
        rotate([90, 0, 0])
          linear_extrude(floor_thickness) {
            pocket_frame(switch_pocket);
            pocket_frame(hub_pocket);
            translate([pocket_right(switch_pocket), PANEL_THICKNESS])
              square([hub_pocket[0] - pocket_right(switch_pocket), frame]);
          }
      // Rear marks, centered on each pocket's rear strip
      for (p = [switch_pocket, hub_pocket])
        translate([0, floor_thickness + 0.01, 0])
          rotate([90, 0, 0])
            linear_extrude(mark_depth + 0.01)
              translate([p[0] + p[2] / 2, lip_z(p) - frame / 2])
                text("REAR", font = font, size = mark_size, halign = "center", valign = "center");
    }
    switch_retention();
    hub_retention();
  }
