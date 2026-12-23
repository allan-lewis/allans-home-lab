// Rear cable management panel: a row of S-shaped slots open at the top edge.
// A cable drops in through the mouth and is worked down the S until the slot,
// which narrows steadily after the first bend, wedges it. Thick cables bind
// just past the first bend, thin ones further down, so every cable has at
// least one bend between it and the mouth and can't ride straight up and out.
// Gravity keeps it settled in the wedge.
//
// The plate is thickened between the ears to the depth of the ribs, for more
// grip along each cable and to stiffen the panel, whose top edge is cut into
// fingers by the slots.
//
// Print: front face down, no supports.
// Material: PETG.

include <rack10.scad>

u = 1;
slots = 9;
pitch = 22;              // slot centers, across the panel
slot_width = 8;          // at the mouth and through the first bend; thick Cat6 is about 7.5
slot_tip = 1.5;          // width at the closed end
swing = 6;               // sideways reach of each bend from the slot's centerline
flare = 2;               // widening of the mouth at the top edge, each side
s_top = 38;              // Y where the S starts, below a straight lead-in from the mouth
s_bottom = 9;            // Y of the tip's center; the panel is solid below it
depth = PANEL_RIB_DEPTH; // plate thickness between the ears

h = rack_panel_height(u);
xs = [for (i = [0 : slots - 1]) PANEL_WIDTH / 2 + (i - (slots - 1) / 2) * pitch];
steps = 48;

function s_point(t) = [swing * sin(360 * t), s_top - t * (s_top - s_bottom)];
// Full width through the first bend (t = 0.25), then a straight taper to the tip
function s_width(t) = t <= 0.25 ? slot_width
  : slot_width - (slot_width - slot_tip) * (t - 0.25) / 0.75;

assert(xs[0] - swing - slot_width / 2 - flare > rack_ear_width(), "slots reach the ears");
assert(s_bottom - slot_tip / 2 > PANEL_RIB_THICKNESS, "slots cut into the bottom rib");

// One slot, centered on X=0, as seen from the front
module slot_2d() {
  // Mouth, flared at 45 degrees, and the straight lead-in down to the S
  hull() {
    translate([-slot_width / 2 - flare, h - 0.01]) square([slot_width + 2 * flare, 1]);
    translate([0, h - flare]) circle(d = slot_width, $fn = 48);
  }
  hull()
    for (y = [h - flare, s_top]) translate([0, y]) circle(d = slot_width, $fn = 48);
  // The S
  for (i = [0 : steps - 1])
    hull()
      for (t = [i / steps, (i + 1) / steps])
        translate(s_point(t)) circle(d = s_width(t), $fn = 32);
}

difference() {
  union() {
    rack_panel(u);
    translate([rack_ear_width(), 0, 0]) cube([PANEL_REAR_WIDTH, h, depth]);
  }
  // Cut through the plate and the top rib together
  rack_front()
    translate([0, 0, -1])
      linear_extrude(depth + 2)
        for (x = xs) translate([x, 0]) slot_2d();
}
