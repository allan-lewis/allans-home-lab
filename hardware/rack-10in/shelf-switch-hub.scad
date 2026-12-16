// 1U shelf for a TP-Link TL-SG105 switch and a Lutron Caseta Smart Hub, with
// their ports and power facing the rear and all cabling inside the rack.
//
// The switch sits at the left and the hub at the right, held by the
// retention in lib/switch-hub.scad (fit-tested with
// shelf-switch-hub-mockup.scad). The faceplate has a framed honeycomb vent
// field at the height of the ZimaBoard shelves' vents, running on across
// where they have the name and keystones.
//
// The floor follows shelf-zimaboard-2.scad: solid behind the faceplate, at
// the rear and in strips along each rail, with a lattice of large diamonds
// between them. Every edge is at 45 degrees, so it prints face down without
// bridging, and every strut runs between the strips, so no tall, thin column
// stands free in the print.
//
// Print: front face down, no supports.
// Material: PETG.

floor_thickness = 6;                 // set before the include, which uses it
include <switch-hub.scad>
include <keystone.scad>
use <vents.scad>

u = 1;

floor_band = 12;                     // solid floor behind the faceplate and at the rear
window_margin = 4;                   // solid floor beside each rail
floor_diamond = 25;                  // diamond width and height, point to point
floor_web = 4;                       // strut width
min_cut = 6;                         // cut diamonds narrower than this inside their field are left solid

// Vents as on shelf-zimaboard-2.scad: from the left edge of keystone port 1's
// opening to the right edge of port 12's, as tall as the "2" in its name.
// Hexagons match panel-vanity.scad.
vent_y = 16.465;
vent_h = 14.34;
vent_d = 6.44;
vent_web = 1.5;

function port_x(n) = PANEL_WIDTH / 2 + (n - 1 - (12 - 1) / 2) * 18;
vent_x0 = port_x(1) - KEYSTONE_OPENING[0] / 2;
vent_x1 = port_x(12) + KEYSTONE_OPENING[0] / 2;

// The floor's diamonds lie on one grid, centered across the shelf and from
// the front band to the rear one, so their rows and columns line up across
// it. Fields between the rails' strips, as [left, right, solid left, solid
// right] seen from the front: under the switch, between the devices and
// under the hub.
window_z0 = PANEL_THICKNESS + floor_band;
window_z1 = floor_end - floor_band;
window_fields = [
  [switch_pocket[0] + window_margin, pocket_right(switch_pocket) - window_margin, true, false],
  [pocket_right(switch_pocket) + rail_wall + window_margin, hub_pocket[0] - rail_wall - window_margin, false, false],
  [hub_pocket[0] + window_margin, pocket_right(hub_pocket) - window_margin, false, true],
];

// Diamonds are left out where they come within window_margin of a front stop
keepouts = [
  for (s = concat(stop_rects(switch_pocket), stop_rects(hub_pocket)))
    [s[0] - window_margin, s[1] + window_margin, s[2] - window_margin, s[3] + window_margin]
];

lattice_pitch = floor_diamond + floor_web * sqrt(2);  // along a row; rows are half this apart
lattice_rows = floor((window_z1 - window_z0 - floor_diamond) / (lattice_pitch / 2)) + 1;
lattice_z = window_z0 + (window_z1 - window_z0 - (lattice_rows - 1) * lattice_pitch / 2) / 2;
lattice_cols = ceil(PANEL_REAR_WIDTH / lattice_pitch / 2) + 1;
lattice_centers = [
  for (j = [0 : lattice_rows - 1], i = [-lattice_cols : lattice_cols])
    [PANEL_WIDTH / 2 + (i + (j % 2) / 2) * lattice_pitch, lattice_z + j * lattice_pitch / 2]
];

// Whether a diamond centered at c reaches into rectangle k = [x0, x1, z0, z1]
function diamond_hits(c, k) =
  max(k[0] - c[0], 0, c[0] - k[1]) + max(k[2] - c[1], 0, c[1] - k[3]) < floor_diamond / 2;

// Windows in field w: whole diamonds, cut to triangles at the field's sides
// unless that side is solid, where cut diamonds are left out. Cut diamonds
// reaching less than min_cut into the field, and slivers narrower than 2 mm,
// are left solid.
module floor_windows(w) {
  r = floor_diamond / 2;
  offset(delta = 1) offset(delta = -1)
    intersection() {
      translate([w[0], window_z0]) square([w[1] - w[0], window_z1 - window_z0]);
      for (c = lattice_centers)
        if (min(c[0] + r, w[1]) - max(c[0] - r, w[0]) >= min_cut
            && !(w[2] && c[0] - r < w[0]) && !(w[3] && c[0] + r > w[1])
            && len([for (k = keepouts) if (diamond_hits(c, k)) k]) == 0)
          translate(c) rotate(45) square(floor_diamond / sqrt(2), center = true);
    }
}

union() {
  rack_panel(u)
    translate([vent_x0, vent_y])
      hex_vents([vent_x1 - vent_x0, vent_h], vent_d, vent_web);

  rack_front() {
    // Floor: drawn in X/Z, extruded up from Y=0
    translate([0, floor_thickness, 0])
      rotate([90, 0, 0])
        linear_extrude(floor_thickness)
          difference() {
            translate([rack_ear_width(), PANEL_THICKNESS])
              square([PANEL_REAR_WIDTH, floor_end - PANEL_THICKNESS]);
            for (w = window_fields) floor_windows(w);
          }
    switch_retention();
    hub_retention();
  }
}
