// Hook for a coiled loop of network cable, on one of the rack's rear rails.
//
// The base screws to the rail, and the hook slides down onto it from above,
// using the slide-on rail mount in lib/rail-mount.scad, the same base as the
// cable raceway. Seen from the side the hook is a square U one U tall: the
// carrier on the base is the near leg, a bar runs rearward along the bottom
// under the coil, and a far leg rises behind it. Drop the coil in from above.
// Slide the hook up and off the base to remove it.
//
// The carrier's back plate stands off the base far enough to clear the screw
// heads, which sit in the channel behind it.
//
// Both parts are in one file, laid out for printing together.
// Print: base rear face down; hook standing on its bottom bar. No supports.
// Material: PETG.

include <rail-mount.scad>

coil_width = 38.1;                   // inside the U, front to back (1.5")
head_room = 4.5;                     // behind the base, for the screw heads
back = 4;                            // the carrier's back plate
bar = 4;                             // the bottom bar and far leg

carrier_depth = base_h + head_room + back;
hook_depth = carrier_depth + coil_width + bar;

module hook() {
  rail_carrier(carrier_depth, back);
  translate([-width / 2, 0, carrier_depth]) cube([width, bar, coil_width + bar]);
  translate([-width / 2, 0, carrier_depth + coil_width]) cube([width, length, bar]);
}

rail_base_print();
translate([width + 8, hook_depth, 0]) rotate([90, 0, 0]) hook();
