/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The nobles' mansion (0w.25) on the bench: built by `PlanBuilder` from `castle-plans/mansion.json` (the approved plan,
 * `tools/claude/mansion_plans.py`) in each climate and drawn into `build/claude/renders/mansion-<climate>/`: from the
 * street and the back, cut over each floor, and from above. Checks the builder's faults and the user's rule for the
 * stables (2026-11-03, "stable opening should be atleast 3x3 so horses can move through freely"): a way 3 wide and 3
 * high from behind the house through the back gate, the stables, the court arch, the court and the gate passage to the
 * street. `./gradlew :core:castleBench --tests "*MansionBench"` (`-Ps2.bench=hot` for one climate).
 */
@Tag("bench")
class MansionBench {
   /** Behind the back gate and before the front gate, outside the fortified wall's lines (x 23 z -11, x 21 z 48). */
   static final int[] BEHIND = {23, -11};
   static final int[] STREET = {21, 48};
   /** The rooms drawn close up, cut at head height: id, what it is. */
   static final String[][] CLOSE = {{"hall", "the great hall"}, {"kitchen", "the kitchen"}, {"throne", "the great chamber"},
      {"library", "the library"}, {"bed", "the lord's bedchamber"}, {"armoury", "the armoury, west keep"}, {"lookout-e", "the east keep's lookout"}};
   /** The four corners it is seen from (BenchPicture.iso's views; the street is south). */
   static final String[] VIEWS = {"from the street, east corner", "from the street, west corner", "from the back, west corner", "from the back, east corner"};

   @Test
   void bench() throws IOException {
      File root = new File(System.getProperty("s2.renders", "build/claude/renders"));
      String only = System.getProperty("s2.bench", "");
      List<String> fails = new ArrayList<>();
      for (Style.Climate climate : Style.Climate.values()) {
         for (boolean fort : new boolean[]{false, true}) {
            String name0 = climate.name().toLowerCase() + (fort ? "-fortified" : "");
            // (-Ps2.bench: a climate's name, and "fortified" or "plain" for one version.)
            boolean anyClimate = !only.contains("hot") && !only.contains("cold") && !only.contains("temperate");
            if (!anyClimate && !only.contains(climate.name().toLowerCase()) || only.contains("fortified") && !fort || only.contains("plain") && fort) {
               continue;
            }
            CastlePlan p = CastlePlan.load("mansion");
            PlanBuilder b = new PlanBuilder(p, 0).climate(climate).fortified(fort).build();
            String way = way(b);
            String yard = fort ? yard(b) : "";
            System.out.println("mansion " + name0 + ": " + b.blocks.size() + " blocks, " + b.things.size() + " things, " + b.boards.size() + " boards; faults: "
               + (b.faults.isEmpty() ? "none" : String.join(" | ", b.faults)) + "; horses' way: " + (way.isEmpty() ? "clear" : way) + (fort ? "; " + yard : ""));
            if (!b.faults.isEmpty() || !way.isEmpty() || yard.contains("too near")) {
               fails.add(name0);
            }
            File dir = new File(root, "mansion-" + name0);
            dir.mkdirs();
            dump(b, climate, fort, new File(root.getParentFile(), "mansion-nbt"));
            // (Up to its highest block: the keeps' finials stand over 60.)
            int high = b.blocks.values().stream().mapToInt(k -> k.y() - b.base).max().orElse(60);
            BenchPicture pic = b.picture(climate, 10, high + 2);
            int a = Math.max(2, (2400 / (pic.w + pic.d)) & ~1);
            String name = "mansion " + name0 + " (" + pic.w + " x " + pic.d + ", " + b.blocks.size() + " blocks)";
            for (int v = 0; v < 4; v++) {
               write(BenchPicture.captioned(pic.iso(v, 10000, a), name + "  " + VIEWS[v]), new File(dir, "view-" + v + ".png"));
            }
            List<BufferedImage> plans = new ArrayList<>();
            List<String> captions = new ArrayList<>();
            for (String f : p.floors()) {
               int y = p.levels.get(f);
               write(BenchPicture.captioned(pic.iso(1, y + 3, a), name + "  " + f + ", cut 3 over y" + y), new File(dir, "cut-" + f + ".png"));
               plans.add(pic.plan(y + 3, y - 6, Math.max(1, 520 / Math.max(pic.w, pic.d))));
               captions.add(f + " y" + y);
            }
            write(BenchPicture.sheet(plans, captions, 4, name + "  the floors from above (street down; walls cut 3 over each floor dark)"), new File(dir, "plans.png"));
            // (The stables close up, cut at the ground floor's head height, from the court and from behind.)
            BenchPicture st = pic.crop(10, -1, -4, 26, 9, 22);
            write(BenchPicture.captioned(st.isoFine(1, 5, 6), "mansion " + name0 + "  the stables, cut at y5, from the court"), new File(dir, "stables-court.png"));
            write(BenchPicture.captioned(st.isoFine(3, 5, 6), "mansion " + name0 + "  the stables, cut at y5, from behind"), new File(dir, "stables-back.png"));
            // (The court close up: its garden, the arcade and the gallery over it; the street side's arcade from the fountain.)
            BenchPicture ct = pic.crop(8, -1, 10, 27, 10, 21);
            write(BenchPicture.captioned(ct.isoFine(0, 10000, 6), "mansion " + name0 + "  the court: garden, arcade, gallery"), new File(dir, "court.png"));
            BenchPicture cs = pic.crop(8, -1, 19, 27, 10, 12);
            write(BenchPicture.captioned(cs.isoFine(2, 10000, 6), "mansion " + name0 + "  the court's street side, from the fountain"), new File(dir, "court-arcade.png"));
            // (Rooms close up, cut at head height.)
            for (String[] c : CLOSE) {
               CastlePlan.Room r = p.by.get(c[0]);
               if (r == null || r.poly() == null) {
                  continue;
               }
               double[] rb = r.bounds();
               int y0 = b.base + r.y0();
               BenchPicture rc = pic.crop((int)Math.floor(rb[0]) - 1, y0 - 1, (int)Math.floor(rb[1]) - 1, (int)Math.ceil(rb[2] - rb[0]) + 2, r.h() + 2,
                  (int)Math.ceil(rb[3] - rb[1]) + 2);
               int cut = y0 + Math.min(r.h() - 1, 4);
               write(BenchPicture.captioned(rc.isoFine(1, cut, 8), "mansion " + name0 + "  " + c[1] + ", cut at y" + cut), new File(dir, "room-" + c[0] + ".png"));
            }
            // (A keep's top close up from outside: the lookout on its corbels, its roof and the finial.)
            CastlePlan.Room lk = p.by.get("lookout-e");
            if (lk != null && lk.poly() != null) {
               double[] kb = lk.bounds();
               int ky = b.base + lk.y0();
               BenchPicture kt = pic.crop((int)Math.floor(kb[0]) - 3, ky - 4, (int)Math.floor(kb[1]) - 3, (int)Math.ceil(kb[2] - kb[0]) + 6,
                  high - lk.y0() + 6, (int)Math.ceil(kb[3] - kb[1]) + 6);
               write(BenchPicture.captioned(kt.isoFine(0, 10000, 6), "mansion " + name0 + "  the east keep's top"), new File(dir, "keep-top.png"));
               // (Its balcony over the side range's roof, from the street.)
               BenchPicture kb2 = pic.crop((int)Math.floor(kb[0]) - 3, b.base + 16, (int)Math.ceil(kb[3]) - 6, (int)Math.ceil(kb[2] - kb[0]) + 6, 18, 14);
               write(BenchPicture.captioned(kb2.isoFine(0, 10000, 8), "mansion " + name0 + "  the east keep's balcony"), new File(dir, "keep-balcony.png"));
            }
            if (fort) {
               // (The wall close up: the front gate and its towers from the street, a corner tower and the walk.)
               BenchPicture gate = pic.crop(10, -1, 36, 24, 26, 16);
               write(BenchPicture.captioned(gate.isoFine(0, 10000, 6), "mansion " + name0 + "  the front gate and its towers"), new File(dir, "wall-gate.png"));
               BenchPicture corner = pic.crop(-11, -1, -11, 9, 20, 40);
               write(BenchPicture.captioned(corner.isoFine(0, 10000, 6), "mansion " + name0 + "  the north-west tower, the west wall walk and its flight"), new File(dir, "wall-corner.png"));
            }
         }
      }
      assertTrue(fails.isEmpty(), "mansion faults, no way for horses or the yard too narrow in " + fails);
   }

   /**
    * The house as a landmark file (`LandmarkNbt`'s `.s2lm`: `gradlew :neoforge:runSmoke
    * -Ps2.landmarkNbt=core/build/claude/mansion-nbt` makes each a vanilla structure with its signs and furniture): its
    * blocks, the air in its rooms (so it clears what it is placed into), the ground only round it (the plain house 2
    * blocks out, the fortified one to its wall's foot), no fill under the ground.
    */
   static void dump(PlanBuilder b, Style.Climate climate, boolean fort, File dir) throws IOException {
      dir.mkdirs();
      int[] box = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
      for (ChunkWork.Block k : b.blocks.values()) {
         if (k.y() > b.base && k.material() != Material.AIR) {
            box[0] = Math.min(box[0], k.x());
            box[1] = Math.min(box[1], k.z());
            box[2] = Math.max(box[2], k.x());
            box[3] = Math.max(box[3], k.z());
         }
      }
      int pad = fort ? 1 : 2;
      List<String> out = new ArrayList<>();
      String clim = climate.name().toLowerCase();
      out.add("L " + (fort ? "mansion_fortified" : "mansion") + " " + clim + " " + (box[2] - box[0] + 1 + 2 * pad) + " " + (box[3] - box[1] + 1 + 2 * pad) + " " + b.base);
      int top = b.base;
      for (ChunkWork.Block k : b.blocks.values()) {
         boolean in = k.x() >= box[0] - pad && k.x() <= box[2] + pad && k.z() >= box[1] - pad && k.z() <= box[3] + pad;
         if (k.material() == Material.FILL || k.material() == Material.NATURAL || !in || k.y() < b.base && !b.cellar(k.x(), k.y(), k.z())) {
            continue;
         }
         out.add("B " + k.x() + " " + k.y() + " " + k.z() + " " + k.material().name() + " " + k.shape().name() + " " + k.facing());
         top = Math.max(top, k.y());
      }
      // (The rooms' air.)
      for (int x = box[0]; x <= box[2]; x++) {
         for (int z = box[1]; z <= box[3]; z++) {
            for (int y = b.base - 12; y <= top; y++) {
               if (b.blocks.get(PlanBuilder.key(x, y, z)) == null && b.roomAir(x, y, z)) {
                  out.add("B " + x + " " + y + " " + z + " AIR FULL -1");
               }
            }
         }
      }
      for (ChunkWork.Board k : b.boards) {
         out.add("S " + k.x() + " " + k.y() + " " + k.z() + " " + k.facing() + " " + k.hanging() + " " + String.join("|", k.lines()));
      }
      for (ChunkWork.Thing t : b.things) {
         out.add("T " + t.kind() + " " + t.x() + " " + t.y() + " " + t.z() + " " + t.facing() + " " + t.item());
      }
      java.nio.file.Files.write(new File(dir, "mansion-" + clim + (fort ? "-fortified" : "") + ".s2lm").toPath(), out);
   }

   /** The clear yard's height: the floor beams and their brackets stand out over it (the pick "Floor beams + brackets"). */
   static final int HEAD = 3;

   /**
    * The clear yard inside the wall (the user: "5 blocks out"): the blocks between the wall's inside face and the house's
    * nearest block up to head height (shutters and sills included), each side; "too near" where fewer than 5.
    */
   static String yard(PlanBuilder b) {
      PlanFort f = b.fort;
      int[] h = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
      String what = "";
      for (ChunkWork.Block k : b.blocks.values()) {
         int x = k.x();
         int z = k.z();
         boolean inside = x >= f.wx0 + PlanFort.THICK && x <= f.wx1 - PlanFort.THICK && z >= f.wz0 + PlanFort.THICK && z <= f.wz1 - PlanFort.THICK;
         if (k.y() <= b.base || k.y() > b.base + HEAD || k.material() == Material.AIR || !inside || own(f, x, z)) {
            continue;
         }
         if (x < h[0]) {
            what = k.material() + " at " + x + " " + k.y() + " " + z;
         }
         h[0] = Math.min(h[0], x);
         h[1] = Math.min(h[1], z);
         h[2] = Math.max(h[2], x);
         h[3] = Math.max(h[3], z);
      }
      int[] gap = {h[0] - (f.wx0 + PlanFort.THICK), h[1] - (f.wz0 + PlanFort.THICK), f.wx1 - PlanFort.THICK - h[2], f.wz1 - PlanFort.THICK - h[3]};
      int least = Math.min(Math.min(gap[0], gap[1]), Math.min(gap[2], gap[3]));
      return "clear yard west " + gap[0] + ", back " + gap[1] + ", east " + gap[2] + ", front " + gap[3] + (least < PlanFort.GAP ? " (too near: west " + what + ")" : "");
   }

   /** Whether (x, z) is the wall's own: a tower or a flight up to the walk. */
   private static boolean own(PlanFort f, int x, int z) {
      for (int[] t : f.towers) {
         if (x >= t[0] && x < t[0] + PlanFort.TOWER && z >= t[1] && z < t[1] + PlanFort.TOWER) {
            return true;
         }
      }
      return f.flights.contains(PlanBuilder.key(x, 0, z)) || f.garden.contains(PlanBuilder.key(x, 0, z));
   }

   /**
    * The horses' way: "" when a 3 x 3 stand (3 wide, 3 high over its floor) walks from behind the back gate to the street
    * on the ground floor with the gates' leaves counted open (the openings as wide as the rule), and a horse led on foot
    * (2 wide, 2 high) walks it through their doors (the user's pick "Shut gate + 2-wide door": riders get down); else where
    * it stops (the farthest stand reached).
    */
   static String way(PlanBuilder b) {
      String wide = way(b, -1, true);
      String led = way(b, 0, false);
      return wide.isEmpty() && led.isEmpty() ? "" : (wide.isEmpty() ? "" : "3 x 3 " + wide + " ") + (led.isEmpty() ? "" : "led " + led);
   }

   /** The way for a stand from `lo` to 1 each way of its middle, as high as wide; the leaves counted open or not. */
   private static String way(PlanBuilder b, int lo, boolean leaves) {
      int y = b.base;
      Set<Long> seen = new HashSet<>();
      ArrayDeque<int[]> q = new ArrayDeque<>();
      q.add(BEHIND);
      seen.add(PlanBuilder.key(BEHIND[0], 0, BEHIND[1]));
      int[] far = BEHIND;
      while (!q.isEmpty()) {
         int[] c = q.poll();
         if (c[0] == STREET[0] && c[1] == STREET[1]) {
            return "";
         }
         if (c[1] > far[1]) {
            far = c;
         }
         for (int[] s : PlanBuilder.SIDES) {
            int x = c[0] + s[0];
            int z = c[1] + s[1];
            if (b.index(x, z) >= 0 && stand(b, x, y, z, lo, leaves) && seen.add(PlanBuilder.key(x, 0, z))) {
               q.add(new int[]{x, z});
            }
         }
      }
      return "stops at " + far[0] + " " + far[1];
   }

   /**
    * Whether a horse stands at (x, z): the blocks from `lo` to 1 each way of it clear as high as they are wide over the
    * floor at y (doors open; gate leaves too when `leaves`).
    */
   private static boolean stand(PlanBuilder b, int x, int y, int z, int lo, boolean leaves) {
      for (int dx = lo; dx <= 1; dx++) {
         for (int dz = lo; dz <= 1; dz++) {
            Material under = b.at(x + dx, y, z + dz);
            if (under == null || under == Material.AIR) {
               return false;
            }
            for (int k = 1; k <= 2 - lo; k++) {
               Material m = b.at(x + dx, y + k, z + dz);
               boolean open = m == Material.DOOR_LOWER || m == Material.DOOR_UPPER || leaves && m == Material.GATE_LEAF;
               if (m != null && m != Material.AIR && !open) {
                  return false;
               }
            }
         }
      }
      return true;
   }

   private static void write(BufferedImage img, File f) throws IOException {
      ImageIO.write(img, "png", f);
   }
}
