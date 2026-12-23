// Cable raceway module for one of the rack's rear rails. Cables run up and
// down the rail through a few of these, spaced out along it.
//
// The base screws to the rail; lay the cables over it, then slide the
// three-sided cover down onto it from above. The cover is a carrier for the
// slide-on rail mount in lib/rail-mount.scad, which describes how the two
// lock together. Slide the cover up and off to open it.
//
// The cover is as wide as the rail, so nothing reaches past it into the rack.
// The screw heads sit inside the channel, under the cables.
//
// Both parts are in one file, laid out for printing together.
// Print: base rear face down; cover standing on its bottom end, so every
// layer is a whole U with its feet. No supports.
// Material: PETG.

include <rail-mount.scad>

depth = 22;                          // overall, from the rail face to the cover's roof
roof = 2;

rail_base_print();
translate([width + 8, depth, 0]) rotate([90, 0, 0]) rail_carrier(depth, roof);
