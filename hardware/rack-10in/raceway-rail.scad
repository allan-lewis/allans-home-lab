// Cable raceway module for one of the rack's rear rails. Cables run up and
// down the rail through a few of these, spaced out along it.
//
// A base screws to the rail through one U's top and bottom holes. Lay the
// cables over it, then slide the three-sided cover down onto it from above.
// The foot of each cover wall runs in a closed slot in the base:
// - a floor along the rail face, under the foot;
// - the screw-hole stem inside it, with a flange that overhangs a hook on
//   the foot's inner side;
// - a post along the base's outer edge, outside the foot.
// Each foot is boxed in on every side but the slot's ends, so the walls can't
// be prised apart and the cover can't be pulled or twisted off; it only
// slides. The flange's underside slopes back toward the rail at its outer
// edge, like a barb, so pulling the cover rearward draws the hooks in onto the
// stem.
//
// At the bottom of the base the slots are filled in, and the feet's 45
// degree lower ends land on that stop; gravity holds the cover down. Slide it
// up and off to open it. An arrow on the base's rear face points up.
//
// Just above the stop, slits free a length of each post from the rest of the
// base, leaving a finger that springs outward. A bump on its inner face snaps
// into a notch in the foot as the cover seats, so cable drag won't lift the
// cover. The bump's lower face is steeper than its upper face, so the cover
// goes on with a push and needs a firmer pull to come off. The rest of each
// post stays rigid, so the feet are still boxed in.
//
// The base and the cover's walls are both as wide as the rail, so nothing
// reaches past it into the rack. The screw heads sit inside the channel,
// under the cables. The holes are round: an 18 mm part has nothing to align
// across the rail.
//
// Both parts are in one file, laid out for printing together.
// Print: base rear face down (the floor bridges the slots); cover standing on
// its bottom end, so every layer is a whole U with its feet. No supports.
// Material: PETG.

include <rack10.scad>

depth = 22;                          // overall, from the rail face to the cover's roof
roof = 2;
floor_t = 1.2;                       // the base's floor along the rail face, under the slots
base_h = 5;                          // the base's thickness; its rear face is the channel's floor
stem_w = 9.6;                        // the base's screw-hole stem, between the slots
flange_w = 12.2;                     // the base's flange, overhanging the hooks
post_w = 1.2;                        // the base's outer posts, outside the cover's feet
pocket_root = 3.2;                   // slot height (rearward from the rail) beside the stem
pocket_tip = 2.8;                    // slot height under the flange's edge; lower than the root, for the barb
stop = 3;                            // length of filled-in slot at the base's bottom end
clearance = 0.2;                     // around the cover's feet
finger_len = 8;                      // the springy length of each post; shorter is stiffer
slit = 0.6;                          // the gaps that free the fingers
detent = 0.6;                        // how far each bump stands off its finger; it engages detent - clearance
detent_in = 1.5;                     // length of the bump's upper (engaging) ramp
detent_out = 0.6;                    // length of the bump's lower (releasing) ramp; shorter is harder to lift
edge_chamfer = 0.4;                  // on the slot edges that print against the bed, against elephant's foot
arrow = 6;                           // size of the "up" arrow on the base's rear face
arrow_depth = 0.6;

width = rack_ear_width();            // across the rail
length = rack_panel_height(1);
hole_ys = rack_hole_ys(1);
hole_r = PANEL_HOLE_D / 2;
sx = stem_w / 2;
fx = flange_w / 2;
px = width / 2 - post_w;             // the posts' inner faces
neck_in = fx + clearance;            // the cover walls' inner faces, where they pass the flange
neck_out = px - clearance;           // the feet's outer faces
foot_top = base_h + clearance;       // the cover walls' outer parts sit just behind the posts
finger_y = stop + foot_top + 1;      // the fingers' roots, clear of the stop
detent_y = finger_y + finger_len - detent_in - 0.3; // the bumps' peaks, near the fingers' free ends

assert(fx - sx - clearance >= 1, "hooks overlap the flange by too little");
assert(neck_out - neck_in >= 1.2, "cover walls too thin where they pass between flange and post");
assert(hole_r <= sx - 1.2, "screw holes too close to the slots");
assert(base_h - pocket_root >= 1.6, "flange too thin beside the stem");
assert(pocket_tip - floor_t - 2 * clearance >= 1, "hooks too thin");
assert(pocket_tip < pocket_root, "flange underside must slope back toward the rail at its edge");
assert(detent > clearance, "detent bumps don't reach the feet");
assert(detent + clearance < neck_out - (sx + clearance) - 1, "detent notches cut too deep into the feet");
assert(finger_y + finger_len + slit < length - 5, "fingers run too close to the base's top end");

// Extrudes a 2D shape drawn on the rail face (X across, Y along) from z0 to z1
module through_z(z0, z1) {
  translate([0, 0, z0]) linear_extrude(z1 - z0) children();
}

// Extrudes a 2D profile, X across the rail and Y rearward from it, into
// installed space (Z rearward) between y0 and y1 along the rail
module along_rail(y0, y1) {
  translate([0, y1, 0]) rotate([90, 0, 0]) linear_extrude(y1 - y0) children();
}

// The base's cross-section: floor, stem, flange and posts around two slots
module base_2d() {
  for (s = [-1, 1])
    scale([s, 1])
      polygon([
        [0, 0],
        [width / 2, 0],
        [width / 2, base_h],
        [px + edge_chamfer, base_h],
        [px, base_h - edge_chamfer],
        [px, floor_t],
        [sx, floor_t],
        [sx, pocket_root],
        [fx, pocket_tip],
        [fx, base_h - edge_chamfer],
        [fx - edge_chamfer, base_h],
        [0, base_h],
      ]);
}

// The cover's cross-section: roof, walls and feet
module cover_2d() {
  difference() {
    translate([-width / 2, 0]) square([width, depth]);
    offset(delta = clearance) base_2d();
    translate([-neck_in, base_h]) square([2 * neck_in, depth - roof - base_h]);
    for (s = [-1, 1])
      scale([s, 1]) translate([neck_out, -1]) square([width, foot_top + 1]);
  }
}

// Below the stop's 45 degree faces: cut from the cover's feet, filled in on
// the base. The faces slope rearward and inward, so the feet print on their
// end with nothing overhanging.
module below_stop() {
  for (s = [-1, 1])
    scale([s, 1, 1]) {
      hull()
        for (x = [0, neck_in], z = [-1, foot_top])
          for (y = [-1, stop + (foot_top - z) + (neck_in - x)])
            translate([x, y, z]) cube(0.01);
      hull()
        for (x = [neck_in, width / 2 + 1], z = [-1, foot_top])
          for (y = [-1, stop + (foot_top - z)])
            translate([x, y, z]) cube(0.01);
    }
}

// The detent bumps on the fingers' inner faces, drawn on the rail face
module bump_2d() {
  for (s = [-1, 1])
    scale([s, 1])
      polygon([[px + 0.5, detent_y - detent_out], [px - detent, detent_y], [px + 0.5, detent_y + detent_in]]);
}

module base() {
  difference() {
    union() {
      along_rail(0, length) base_2d();
      intersection() {
        below_stop();
        translate([-width / 2, 0, 0]) cube([width, length, base_h]);
      }
      through_z(floor_t, pocket_tip) bump_2d();
    }
    // Free the fingers: a slit through the floor along each one's inner
    // edge, and a slit across the post at its free end
    for (s = [-1, 1])
      scale([s, 1, 1]) {
        translate([px - slit, finger_y, -1]) cube([slit, finger_len + slit, floor_t + 1]);
        translate([px - slit, finger_y + finger_len, -1]) cube([post_w + slit + 1, slit, base_h + 2]);
      }
    for (y = hole_ys)
      translate([0, y, -1]) cylinder(r = hole_r, h = base_h + 2, $fn = 48);
    translate([0, (hole_ys[0] + hole_ys[1]) / 2, base_h - arrow_depth])
      linear_extrude(arrow_depth + 1)
        polygon([[-arrow / 2, -arrow / 4], [0, arrow / 4 * 3], [arrow / 2, -arrow / 4]]);
  }
}

module cover() {
  difference() {
    along_rail(0, length) cover_2d();
    below_stop();
    through_z(-1, pocket_tip + clearance) offset(delta = clearance) bump_2d();
  }
}

translate([0, 0, base_h]) rotate([0, 180, 0]) base();
translate([width + 8, depth, 0]) rotate([90, 0, 0]) cover();
