// Retention for a TP-Link TL-SG105 switch and a Lutron Caseta Smart Hub
// (L-BDG2) side by side on a 1U shelf, shared by
// rack-10in/shelf-switch-hub.scad and its fit-test mock-up, so fit changes
// made on the mock-up carry over.
//
// The switch sits at the left and the hub at the right, seen from the front,
// each in a pocket between low rails that hold it snugly side to side, with
// its ports and power toward the rear and its LEDs toward the faceplate.
// Stops at the front corners hold each device off the faceplate, leaving the
// faceplate vents in front of its LEDs clear. The switch's power jack is on
// its front, so it sits further back, leaving room for the plug; its stops and
// rails start there on 45 degree ramps, so the cord can cross in front of it
// to the gap between the devices. The hub sits back as well, with its rear in
// line with the switch's at the shelf's rear. A low lip at the rear holds
// it front to back; the lip stays below the ports.
//
// Dimensions are the manufacturers' published figures, not measurements of
// the real devices, so check them on the mock-up.
//
// The including file sets floor_thickness before including this one.
// Positions are as seen from the front, in the panel's X/Y space with Z from
// the front face; place the modules with rack_front().

include <rack10.scad>

// Width (across the port face), height, depth
switch_size = [100, 25, 98];         // TL-SG105, TP-Link spec
hub_size = [69.9, 30.23, 69.9];      // L-BDG2, Lutron spec

// Per side, around the published size
switch_clearance = 0.3;
hub_clearance = -0.2;                // pocket 1 mm smaller than at 0.3, in width and depth
rail_height = 6;                     // above the floor
rail_wall = 2;
front_stop = 4;                      // depth of the stops between the faceplate and each device
corner_stop = 8;                     // width of each front corner stop, in from the device's side
lip_height = 2;                      // rear lip; must stay below the ports
switch_plug_gap = 38.1;              // faceplate to the switch's front, for the power plug (1.5")

// Pocket = device plus clearance, as [x, z, width, length]: the switch
// against the left rail, the hub against the right. gap is the space between
// the faceplate and the device's front.
function pocket(size, c, x, gap = front_stop) = [x, PANEL_THICKNESS + gap, size[0] + 2 * c, size[2] + 2 * c];
function pocket_right(p) = p[0] + p[2];
function lip_z(p) = p[1] + p[3];
function pocket_end(p) = lip_z(p) + 0.6 + lip_height;
// Where pocket p's stops and rails start: at the faceplate, or on a ramp if
// the device sits further back
function stop_z(p) = p[1] - front_stop > PANEL_THICKNESS ? p[1] - front_stop - rail_height : PANEL_THICKNESS;
// Front corner stop footprints, as [x0, x1, z0, z1]
function stop_rects(p) = [
  [p[0] - rail_wall, p[0] + corner_stop, stop_z(p), p[1]],
  [pocket_right(p) - corner_stop, pocket_right(p) + rail_wall, stop_z(p), p[1]],
];

switch_pocket = pocket(switch_size, switch_clearance, rack_ear_width() + rail_wall, switch_plug_gap);
// The hub's rear lines up with the switch's, at the shelf's rear
hub_pocket = pocket(hub_size, hub_clearance,
                    rack_ear_width() + PANEL_REAR_WIDTH - rail_wall - hub_size[0] - 2 * hub_clearance,
                    lip_z(switch_pocket) - PANEL_THICKNESS - hub_size[2] - 2 * hub_clearance);


floor_end = pocket_end(switch_pocket);

assert(switch_size[2] >= hub_size[2], "floor_end assumes the switch is the deeper device");
assert(pocket_right(switch_pocket) + 2 * rail_wall <= hub_pocket[0], "switch and hub pockets overlap");
assert(floor_thickness + max(switch_size[1], hub_size[1]) + 1 <= rack_panel_height(1) + PANEL_GAP / 2,
       "a device would reach into the next U");

// Wall along Z on the floor, from z0 to z1 and height above the floor. A wall
// that starts away from the faceplate rises at 45 degrees, so it prints face
// down without supports.
module rail(x, z0, z1, height = rail_height, ramp = false, width = rail_wall) {
  top = floor_thickness + height;
  translate([x, 0, 0])
    rotate([90, 0, 90])
      linear_extrude(width)
        polygon([
          [floor_thickness - 0.01, z0],
          [top, ramp ? z0 + height : z0],
          [top, z1],
          [floor_thickness - 0.01, z1],
        ]);
}

// Rails, front corner stops and rear lip around pocket p
module device_retention(p) {
  x = p[0];
  right = pocket_right(p);
  ramp = p[1] - front_stop > PANEL_THICKNESS;
  z0 = stop_z(p);

  // Front corner stops, joined to the rails
  for (sx = [x - rail_wall, right - corner_stop])
    rail(sx, z0, p[1], ramp = ramp, width = corner_stop + rail_wall);

  rail(x - rail_wall, z0, lip_z(p), ramp = ramp);
  rail(right, z0, lip_z(p), ramp = ramp);

  // Rear lip: a square face toward the device, sloping away to the rear
  translate([x - rail_wall, 0, 0])
    rotate([90, 0, 90])
      linear_extrude(p[2] + 2 * rail_wall)
        polygon([
          [floor_thickness - 0.01, lip_z(p)],
          [floor_thickness + lip_height, lip_z(p)],
          [floor_thickness + lip_height, lip_z(p) + 0.6],
          [floor_thickness - 0.01, pocket_end(p)],
        ]);
}

module switch_retention() { device_retention(switch_pocket); }
module hub_retention() { device_retention(hub_pocket); }
