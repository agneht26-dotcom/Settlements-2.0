/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.List;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Castles v2, the plan builder on the bench (B3 on): each redrawn castle built from its plan alone and drawn into
 * `build/claude/renders/plan-<key>/`: from the front (south) and the back, cut 3 over the ground floor, and from above.
 * Run with `./gradlew :core:castleBench --tests "*PlanCastleBench"` (`-Ps2.bench=city` for one).
 */
@Tag("bench")
class PlanCastleBench {
   @Test
   void bench() throws IOException {
      File root = new File(System.getProperty("s2.renders", "build/claude/renders"));
      String only = System.getProperty("s2.bench", "");
      for (String name0 : List.of("city", "capital", "city-cold", "capital-cold", "city-hot", "capital-hot")) {
         // (The temperate castles unless a climate is asked for: -Ps2.bench=city-cold.)
         String key = name0.split("-")[0];
         Style.Climate climate = name0.endsWith("cold") ? Style.Climate.COLD : name0.endsWith("hot") ? Style.Climate.HOT : Style.Climate.TEMPERATE;
         boolean asked = only.isBlank() ? climate == Style.Climate.TEMPERATE
            : java.util.Arrays.stream(only.split(",")).anyMatch(w -> w.equals(name0) || w.equals(key) && climate == Style.Climate.TEMPERATE);
         if (!asked) {
            continue;
         }
         CastlePlan p = CastlePlan.load(key);
         PlanBuilder b = new PlanBuilder(p, 0).climate(climate).build();
         // (The bench's own markers for the entities, not built: an armour stand a post with a block of iron on it.)
         int built = b.blocks.size();
         for (ChunkWork.Thing t : b.things) {
            if (t.kind() == ChunkWork.Thing.STAND) {
               b.put(new ChunkWork.Block(t.x(), t.y(), t.z(), Material.TIMBER_POST));
               b.put(new ChunkWork.Block(t.x(), t.y() + 1, t.z(), Material.IRON_BLOCK));
            } else if (t.kind() == ChunkWork.Thing.PAINTING) {
               b.put(new ChunkWork.Block(t.x(), t.y(), t.z(), Material.WALL_BANNER, Material.Shape.FULL, 4 << 2 | t.facing()));
            }
         }
         File dir = new File(root, "plan-" + name0);
         dir.mkdirs();
         BenchPicture pic = b.picture(climate, 20, 80);
         int a = Math.max(2, (2400 / (pic.w + pic.d)) & ~1);
         String name = "plan-" + key + " (" + pic.w + " x " + pic.d + ", " + built + " blocks)";
         write(BenchPicture.captioned(pic.iso(1, 10000, a), name + "  from the front"), new File(dir, "front.png"));
         write(BenchPicture.captioned(pic.iso(3, 10000, a), name + "  from the back"), new File(dir, "back.png"));
         // (Each floor cut 3 over its level, and a sheet of them from above.)
         java.util.List<BufferedImage> plans = new java.util.ArrayList<>();
         java.util.List<String> captions = new java.util.ArrayList<>();
         for (int y : new int[]{-16, -8, 0, 8, 16, 20, 24, 28, 36, 44}) {
            if (!pic.any(y, y + 3)) {
               continue;
            }
            write(BenchPicture.captioned(pic.iso(1, y + 3, a), name + "  cut 3 over y" + y), new File(dir, "cut-" + (y < 0 ? "m" + -y : "" + y) + ".png"));
            plans.add(pic.plan(y + 3, y - 12, Math.max(1, 520 / Math.max(pic.w, pic.d))));
            captions.add("y" + y);
         }
         write(BenchPicture.sheet(plans, captions, 3, name + "  the levels from above (north up; walls cut 3 over each level dark)"), new File(dir, "plans.png"));
         // (The court's garden (0z.19): from above and from the front cut over the trees' crowns, and two quarters close up.)
         write(BenchPicture.captioned(BenchPicture.scaled(pic.plan(7, -1, Math.max(2, 1400 / Math.max(pic.w, pic.d))), 1400), name + "  the garden from above, cut at y7"), new File(dir, "garden-plan.png"));
         write(BenchPicture.captioned(pic.iso(1, 7, a), name + "  cut at y7 (over the garden's crowns)"), new File(dir, "garden-cut.png"));
         write(BenchPicture.captioned(pic.crop(-48, -1, -62, 48, 14, 48).isoFine(1, 7, 4), name + "  the garden's front west quarter, cut at y7"), new File(dir, "garden-q1.png"));
         write(BenchPicture.captioned(pic.crop(0, -1, 0, 48, 14, 44).isoFine(3, 7, 4), name + "  the garden's back east quarter, cut at y7"), new File(dir, "garden-q2.png"));
         // (The ground floor's garden yards (the capital's kitchen garden, the city's well), each with 6 round it.)
         PlanBuilder.Floor gf = b.grids.get("G");
         for (int r = 0; r < gf.rooms.size(); r++) {
            String id = gf.rooms.get(r).id();
            if (!id.equals("kgarden") && !id.equals("well")) {
               continue;
            }
            int[] yb = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
            for (int i = 0; i < gf.room.length; i++) {
               if (gf.room[i] == r + 1) {
                  yb[0] = Math.min(yb[0], b.x0 + i % b.w);
                  yb[1] = Math.min(yb[1], b.z0 + i / b.w);
                  yb[2] = Math.max(yb[2], b.x0 + i % b.w);
                  yb[3] = Math.max(yb[3], b.z0 + i / b.w);
               }
            }
            BenchPicture yc = pic.crop(yb[0] - 6, -2, yb[1] - 6, yb[2] - yb[0] + 13, 12, yb[3] - yb[1] + 13);
            write(BenchPicture.captioned(BenchPicture.scaled(yc.plan(8, -2, 16), 700), name + "  the yard " + id + " from above, cut at y8"),
               new File(dir, "garden-yard-" + id + "-plan.png"));
            write(BenchPicture.captioned(yc.isoFine(3, 8, 8), name + "  the yard " + id + ", from the court, cut at y8"),
               new File(dir, "garden-yard-" + id + ".png"));
         }
         // (Some stairs close up, from two corners: cut under the upper floor (the flight), then over it (its opening).)
         for (PlanStairs.Laid l : b.stairs.laid) {
            if (!List.of("c2-G", "c2-F1", "servery", "cellar", "stables", "vault", "stairhall", "kst-B1", "kst-F1", "crypt", "dguard").contains(l.lower().id())) {
               continue;
            }
            double[] lb = l.lower().bounds();
            double[] ub = l.upper().bounds();
            int cx0 = (int)Math.floor(Math.min(lb[0], ub[0])) - 2;
            int cz0 = (int)Math.floor(Math.min(lb[1], ub[1])) - 2;
            int cw = (int)Math.ceil(Math.max(lb[2], ub[2])) + 2 - cx0;
            int cd = (int)Math.ceil(Math.max(lb[3], ub[3])) + 2 - cz0;
            int yl = l.entry()[1] - 1;
            int yu = l.arrival()[1] - 1;
            BenchPicture c = pic.crop(cx0, yl - 1, cz0, cw, yu - yl + 5, cd);
            String id = l.lower().id() + " to " + l.upper().id();
            for (int view : new int[]{0, 2}) {
               write(BenchPicture.captioned(c.isoFine(view, yu - 1, 3), key + " " + l.form() + " " + id + ", under the upper floor, view " + view),
                  new File(dir, "stair-" + l.lower().id() + "-v" + view + ".png"));
            }
            write(BenchPicture.captioned(c.isoFine(0, yu + 2, 3), key + " " + l.form() + " " + id + ", the upper floor"), new File(dir, "stair-" + l.lower().id() + "-top.png"));
            if (System.getProperty("s2.dump", "").contains(l.lower().id())) {
               StringBuilder sb = new StringBuilder("DUMP " + id + " entry " + java.util.Arrays.toString(l.entry()) + " arrival " + java.util.Arrays.toString(l.arrival()) + "\n");
               for (int y = yl; y <= yu + 2; y++) {
                  sb.append("layer ").append(y - yl).append('\n');
                  for (int z = cz0; z < cz0 + cd; z++) {
                     for (int x = cx0; x < cx0 + cw; x++) {
                        ChunkWork.Block k = b.blocks.get(PlanBuilder.key(x, y, z));
                        char ch = k == null || k.material() == Material.AIR ? '.' : switch (k.material()) {
                           case STAIR -> k.shape() == Material.Shape.STAIRS_TOP ? 'u' : "^>v<".charAt(Math.max(0, k.facing()));
                           case WALL -> '#';
                           case LADDER -> 'H';
                           case DOOR_LOWER, DOOR_UPPER -> 'D';
                           default -> '_';
                        };
                        sb.append(ch);
                     }
                     sb.append('\n');
                  }
               }
               System.out.println(sb);
            }
         }
         // (The windows close up (B5): the palace block from two corners, and one quarter of the ranges round the court.)
         for (CastlePlan.Shape sh : p.shapes) {
            if (sh.floor().equals("G") && sh.kind().equals("wall") && sh.top() > 0) {
               double[][] q = sh.polys().get(0);
               int bx0 = (int)Math.floor(java.util.Arrays.stream(q).mapToDouble(v -> v[0]).min().orElse(0)) - 3;
               int bz0 = (int)Math.floor(java.util.Arrays.stream(q).mapToDouble(v -> v[1]).min().orElse(0)) - 3;
               int bx1 = (int)Math.ceil(java.util.Arrays.stream(q).mapToDouble(v -> v[0]).max().orElse(0)) + 3;
               int bz1 = (int)Math.ceil(java.util.Arrays.stream(q).mapToDouble(v -> v[1]).max().orElse(0)) + 3;
               BenchPicture c = pic.crop(bx0, -1, bz0, bx1 - bx0, 30, bz1 - bz0);
               for (int view : new int[]{1, 3}) {
                  write(BenchPicture.captioned(c.isoFine(view, 10000, 3), key + " palace block, view " + view), new File(dir, "win-block-v" + view + ".png"));
               }
               // (The vaults (B5): cut through the ground floor's and the cellars' top layers, the ceilings' undersides left.)
               write(BenchPicture.captioned(c.isoFine(1, 7, 3), key + " palace block, cut at y7 (the vaults' layer)"), new File(dir, "vault-block.png"));
               int rr = (int)Math.ceil(p.rings.get(0).r());
               write(BenchPicture.captioned(pic.crop(-rr, -9, -rr, 2 * rr, 9, 2 * rr).isoFine(1, -1, 2), key + " cellars, cut at y-1"), new File(dir, "vault-b1.png"));
               int r = (int)Math.ceil(p.rings.get(p.rings.size() - 1).r());
               BenchPicture qd = pic.crop(0, -1, 0, r, 30, r);
               write(BenchPicture.captioned(qd.isoFine(3, 10000, 2), key + " ranges, the court's north-east quarter, from the court"), new File(dir, "win-ranges.png"));
               // (Each bridge where it crosses the terraces: from above over the upper terrace, and cut through the gallery.)
               for (CastlePlan.Room br : p.rooms) {
                  if (!br.id().endsWith("bridge") || br.poly() == null) {
                     continue;
                  }
                  double[] bb = br.bounds();
                  BenchPicture bc = pic.crop((int)Math.floor(bb[0]) - 6, 6, (int)Math.floor(bb[1]) - 6, (int)Math.ceil(bb[2] - bb[0]) + 12, 14, (int)Math.ceil(bb[3] - bb[1]) + 12);
                  write(BenchPicture.captioned(bc.isoFine(0, 10000, 3), key + " " + br.id() + " from above"), new File(dir, "bridge-" + br.id() + ".png"));
                  write(BenchPicture.captioned(bc.isoFine(0, 12, 3), key + " " + br.id() + " cut at y12 (the gallery)"), new File(dir, "bridge-" + br.id() + "-cut.png"));
               }
               // (The upper terrace from above, each quarter of the court, cut over its parapets: the royal rails.)
               for (int qn = 0; qn < 4; qn++) {
                  BenchPicture tq = pic.crop(qn % 2 == 0 ? 0 : -r, 15, qn < 2 ? 0 : -r, r, 4, r);
                  write(BenchPicture.captioned(tq.isoFine(0, 10000, 3), key + " the upper terrace, quarter " + qn), new File(dir, "terrace2-q" + qn + ".png"));
               }
               // (The arcade's two tiers (picks "upper arcade"): a stretch round the middle of the court front's first side.)
               double[][] fr = p.shapes.stream().filter(t -> t.floor().equals("G") && t.kind().equals("arcade") && t.polys().size() > 1)
                  .map(t -> t.polys().get(1)).findFirst().orElse(null);
               if (fr != null) {
                  // (Centred 8 out from the court's edge, so the crop holds the arcade and the range, not the block.)
                  double cx = (fr[0][0] + fr[1][0]) / 2;
                  double cz = (fr[0][1] + fr[1][1]) / 2;
                  double ln = Math.max(1.0, Math.hypot(cx, cz));
                  int mx = (int)Math.floor(cx + 8 * cx / ln);
                  int mz = (int)Math.floor(cz + 8 * cz / ln);
                  BenchPicture ac = pic.crop(mx - 10, -1, mz - 10, 20, 22, 20);
                  for (int view = 0; view < 4; view++) {
                     write(BenchPicture.captioned(ac.isoFine(view, 10000, 5), key + " the arcade's two tiers, view " + view), new File(dir, "arcade-v" + view + ".png"));
                  }
               }
            }
         }
         // (Furnished rooms close up (B6): each cut 4 over its floor, under the vaults' slabs, from two corners.)
         for (String id : List.of("bed", "guest1", "barracks", "maids", "sguest", "gr-w", "solar", "hall", "study", "throne", "shall", "chapel", "bath", "lgallery", "closet", "roofS", "kitchen", "bakehouse", "larder", "treas-g", "vault", "jewels", "library", "stores", "granary", "beer", "wine", "smithy", "armoury", "stables", "hayloft", "qdress", "kdress", "kcloset")) {
            CastlePlan.Room r = p.by.get(id);
            if (r == null || r.poly() == null) {
               continue;
            }
            double[] rb = r.bounds();
            BenchPicture rc = pic.crop((int)Math.floor(rb[0]) - 1, r.y0() - 1, (int)Math.floor(rb[1]) - 1, (int)Math.ceil(rb[2] - rb[0]) + 3, 7,
               (int)Math.ceil(rb[3] - rb[1]) + 3);
            for (int view : new int[]{0, 2}) {
               write(BenchPicture.captioned(rc.isoFine(view, r.y0() + 4, 4), key + " " + id + " furnished, cut 4 over its floor, view " + view),
                  new File(dir, "room-" + id + "-v" + view + ".png"));
            }
            write(BenchPicture.captioned(BenchPicture.scaled(rc.plan(r.y0() + 4, r.y0(), 8), 900), key + " " + id + " from above, cut 4 over its floor"),
               new File(dir, "room-" + id + "-plan.png"));
            // (Rooms with a hood or a canopy: cut 2 over the floor as well, from all four sides, to see under it.)
            if (List.of("kitchen", "bakehouse").contains(id)) {
               for (int view = 0; view < 4; view++) {
                  write(BenchPicture.captioned(rc.isoFine(view, r.y0() + 2, 4), key + " " + id + ", cut 2 over its floor, view " + view),
                     new File(dir, "room-" + id + "-low-v" + view + ".png"));
               }
            }
         }
         // (The set pieces close up: from the wall behind one 6 into the room, 6 either side of it, from all four sides.)
         for (java.util.Map.Entry<String, int[]> m : b.furnish.marks.entrySet()) {
            int[] c = m.getValue();
            int[] in = PlanFurnish.WAYS[c[3]];
            int bx0 = Math.min(c[0] - in[0], c[0] + in[0] * 6) - (in[0] == 0 ? 6 : 0);
            int bz0 = Math.min(c[2] - in[1], c[2] + in[1] * 6) - (in[1] == 0 ? 6 : 0);
            BenchPicture mc = pic.crop(bx0, c[1] - 1, bz0, in[0] == 0 ? 13 : 8, 9, in[1] == 0 ? 13 : 8);
            for (int view = 0; view < 4; view++) {
               write(BenchPicture.captioned(mc.isoFine(view, c[1] + 5, 8), key + " " + m.getKey() + ", cut 5 over the floor, view " + view), new File(dir, "set-" + m.getKey() + "-v" + view + ".png"));
            }
         }
         // (The towers' tops close up (B8): the first lookout (the thickest towers) and the first cone, from the front and the side.)
         double thick = b.rims.keySet().stream().mapToDouble(sh -> sh.circle()[2]).max().orElse(0);
         for (boolean look : new boolean[]{true, false}) {
            java.util.Map.Entry<CastlePlan.Shape, Integer> e = b.rims.entrySet().stream().filter(t -> t.getKey().circle()[2] >= thick - 0.01 == look).findFirst().orElse(null);
            if (e != null) {
               double[] c = e.getKey().circle();
               int r = (int)Math.ceil(c[2]) + 3;
               BenchPicture tc = pic.crop((int)Math.floor(c[0]) - r, e.getValue() - 8, (int)Math.floor(c[1]) - r, 2 * r + 1, 40, 2 * r + 1);
               for (int view : new int[]{0, 1}) {
                  write(BenchPicture.captioned(tc.isoFine(view, e.getValue() + 40, 8), key + (look ? " lookout" : " cone") + " tower, view " + view),
                     new File(dir, "tower-" + (look ? "lookout" : "cone") + "-v" + view + ".png"));
               }
            }
         }
         // (The keep's stair-head room close up (0z.18): from all four sides, and cut 2 over the lookout to see in.)
         if (b.stairs.stairHead != null) {
            int[] sh = b.stairs.stairHead;
            BenchPicture hc = pic.crop(sh[0] - 4, sh[3] - b.base - 6, sh[1] - 4, sh[2] + 8, 26, sh[2] + 8);
            for (int view = 0; view < 4; view++) {
               write(BenchPicture.captioned(hc.isoFine(view, 10000, 8), key + " keep's stair-head room, view " + view), new File(dir, "stairhead-v" + view + ".png"));
               write(BenchPicture.captioned(hc.isoFine(view, sh[3] - b.base + 2, 8), key + " keep's stair-head room, cut 2 over the lookout, view " + view),
                  new File(dir, "stairhead-cut-v" + view + ".png"));
            }
         }
         // (A drum's ways in close up, the 28th list's 0z.23-24: its door at the foot, ladder and floors, the doors from the
         // walks, cut over the ground and over the walk; and the first flight up a walk.)
         CastlePlan.Shape wd = b.towers.walkDoors.entrySet().stream().filter(t -> t.getValue().size() >= 2).map(java.util.Map.Entry::getKey)
            .max(java.util.Comparator.comparingDouble(sh -> sh.circle()[2])).orElse(null);
         if (wd != null) {
            double[] c = wd.circle();
            int r = (int)Math.ceil(c[2]) + 5;
            int rim = b.rims.get(wd);
            BenchPicture wc = pic.crop((int)Math.floor(c[0]) - r, -1, (int)Math.floor(c[1]) - r, 2 * r + 1, rim + 8, 2 * r + 1);
            for (int cut : new int[]{3, 11, b.towers.walkDoors.get(wd).get(0)[1] + 3, 10000}) {
               for (int view : new int[]{0, 2}) {
                  write(BenchPicture.captioned(wc.isoFine(view, cut, 6), key + " drum " + Math.round(c[0]) + "," + Math.round(c[1]) + " ways in, cut " + cut + ", view " + view),
                     new File(dir, "ways-" + (cut == 10000 ? "all" : "cut" + cut) + "-v" + view + ".png"));
               }
            }
         }
         // (The drums' stairs round the wall (0z.23, pick Q13): the biggest and the smallest with one, each cut in half down its
         // middle to look in, and a stair-head room on an open top (pick Q15) from above.)
         java.util.List<CastlePlan.Shape> st = new java.util.ArrayList<>(b.towers.stairs.keySet());
         st.sort(java.util.Comparator.comparingDouble(sh -> sh.circle()[2]));
         java.util.Set<CastlePlan.Shape> shown = new java.util.LinkedHashSet<>();
         if (!st.isEmpty()) {
            shown.add(st.get(st.size() - 1));
            shown.add(st.get(0));
         }
         b.towers.heads.stream().findFirst().ifPresent(shown::add);
         for (CastlePlan.Shape sh : shown) {
            double[] c = sh.circle();
            int r = (int)Math.ceil(c[2]) + 2;
            int rim = b.rims.get(sh);
            String id = Math.round(c[0]) + "," + Math.round(c[1]);
            BenchPicture half = pic.crop((int)Math.floor(c[0]) - r, -1, (int)Math.floor(c[1]) - r, 2 * r + 1, rim + 14, r + 1);
            for (int view : new int[]{0, 2}) {
               write(BenchPicture.captioned(half.isoFine(view, 10000, 6), key + " drum " + id + " stair, cut in half, view " + view),
                  new File(dir, "drum-stair-" + id.replace(',', '_') + "-v" + view + ".png"));
            }
            BenchPicture top = pic.crop((int)Math.floor(c[0]) - r, rim - 6, (int)Math.floor(c[1]) - r, 2 * r + 1, 20, 2 * r + 1);
            for (int view = 0; view < 4; view++) {
               write(BenchPicture.captioned(top.isoFine(view, 10000, 10), key + " drum " + id + " top, view " + view), new File(dir, "drum-top-" + id.replace(',', '_') + "-v" + view + ".png"));
            }
            write(BenchPicture.captioned(top.isoFine(1, rim + 3, 10), key + " drum " + id + " top, cut 3 over it"), new File(dir, "drum-top-" + id.replace(',', '_') + "-cut.png"));
         }
         if (!b.towers.flights.isEmpty()) {
            for (int fi = 0; fi < b.towers.flights.size(); fi++) {
            java.util.List<int[]> fl = b.towers.flights.get(fi);
            int fx0 = Math.min(fl.get(0)[0], fl.get(fl.size() - 1)[0]) - 6;
            int fz0 = Math.min(fl.get(0)[2], fl.get(fl.size() - 1)[2]) - 6;
            int fw = Math.abs(fl.get(0)[0] - fl.get(fl.size() - 1)[0]) + 13;
            int fd = Math.abs(fl.get(0)[2] - fl.get(fl.size() - 1)[2]) + 13;
            BenchPicture fc = pic.crop(fx0, -1, fz0, fw, fl.get(fl.size() - 1)[1] + 6, fd);
            for (int view = 0; view < 4; view++) {
               write(BenchPicture.captioned(fc.isoFine(view, 10000, 6), key + " flight " + fi + " up the walk, view " + view), new File(dir, "flight" + (fi == 0 ? "" : "" + fi) + "-v" + view + ".png"));
            }
            }
         }
         System.out.println("PlanCastleBench " + name0 + " tower ways: " + b.towers.feet.size() + " doors at the foot, " + b.towers.walkDoors.values().stream().mapToInt(java.util.List::size).sum()
            + " from the walks, " + b.towers.ladders.size() + " ladders, " + b.towers.flights.size() + " flights; " + b.towers.notes);
         // (A dormer close up, B8d.)
         System.out.println("PlanCastleBench " + name0 + " dormers: " + b.roofs.dormers.size());
         if (!b.roofs.dormers.isEmpty()) {
            int[] dm = b.roofs.dormers.get(b.roofs.dormers.size() / 2);
            BenchPicture dc = pic.crop(dm[0] - 10, dm[2] - 6, dm[1] - 10, 21, 18, 21);
            for (int view = 0; view < 4; view++) {
               write(BenchPicture.captioned(dc.isoFine(view, 10000, 8), key + " dormer, view " + view), new File(dir, "dormer-v" + view + ".png"));
            }
            // (And cut through its window both ways, to see it open into the attic, 0z.17.)
            BenchPicture cx = pic.crop(dm[0], dm[2] - 6, dm[1] - 10, 11, 18, 21);
            BenchPicture cz = pic.crop(dm[0] - 10, dm[2] - 6, dm[1], 21, 18, 11);
            for (int view = 0; view < 4; view++) {
               write(BenchPicture.captioned(cx.isoFine(view, 10000, 8), key + " dormer cut across x, view " + view), new File(dir, "dormer-cx-v" + view + ".png"));
               write(BenchPicture.captioned(cz.isoFine(view, 10000, 8), key + " dormer cut across z, view " + view), new File(dir, "dormer-cz-v" + view + ".png"));
            }
         }
         // (The vaults' profiles: a slice 3 blocks thick across the middle of some ways and cellars, from its side.)
         for (String id : List.of("dcorr-w", "corr1", "servery", "cellar", "crypt", "kitchen", "pbridge", "dcorr-n", "hall", "throne")) {
            CastlePlan.Room r = p.by.get(id);
            if (r == null || r.poly() == null) {
               continue;
            }
            double[] rb = r.bounds();
            boolean acrossZ = rb[2] - rb[0] >= rb[3] - rb[1];
            int mx = (int)Math.floor((rb[0] + rb[2]) / 2);
            int mz = (int)Math.floor((rb[1] + rb[3]) / 2);
            int y0 = r.y0() - 1;
            // (The halls with their open timber roofs over them, B8.)
            int sh = r.id().equals("hall") || r.id().equals("throne") ? r.h() + 12 : r.h() + 3;
            BenchPicture sl = acrossZ ? pic.crop(mx - 1, y0, (int)Math.floor(rb[1]) - 3, 3, sh, (int)Math.ceil(rb[3] - rb[1]) + 6)
               : pic.crop((int)Math.floor(rb[0]) - 3, y0, mz - 1, (int)Math.ceil(rb[2] - rb[0]) + 6, sh, 3);
            write(BenchPicture.captioned(sl.isoFine(acrossZ ? 1 : 0, 10000, 6), key + " " + id + ", a slice across it"), new File(dir, "slice-" + id + ".png"));
         }
         if (!System.getProperty("s2.dump", "").isBlank()) {
            // (Each named room's free cells, as a map: its floor, the box they fill, x across, z down.)
            for (String id : System.getProperty("s2.dump").split(",")) {
               CastlePlan.Room r = p.by.get(id);
               if (r == null) {
                  continue;
               }
               PlanBuilder.Floor f = b.grids.get(r.floor());
               int idx = f.rooms.indexOf(r) + 1;
               double[] rb = r.bounds();
               StringBuilder sb = new StringBuilder("ROOM " + id + " " + r.floor() + " y0 " + r.y0() + " h " + r.h() + " x " + (int)Math.floor(rb[0] - 2) + ".., z " + (int)Math.floor(rb[1] - 2) + "..\n");
               for (int z = (int)Math.floor(rb[1]) - 2; z <= (int)Math.ceil(rb[3]) + 1; z++) {
                  for (int x = (int)Math.floor(rb[0]) - 2; x <= (int)Math.ceil(rb[2]) + 1; x++) {
                     int i = b.index(x, z);
                     sb.append(i < 0 ? ' ' : f.room[i] == idx ? f.wall[i] ? '#' : '.' : f.room[i] != 0 ? f.wall[i] ? '+' : ',' : f.ground[i] == PlanBuilder.SOLID ? 'S' : '_');
                  }
                  sb.append('\n');
               }
               System.out.println(sb);
            }
         }
         // (Columns asked for, -Ps2.column=x,z;x,z: each block up from the ground floor's level, its material and shape.)
         for (String col : System.getProperty("s2.column", "").split(";")) {
            if (col.isBlank()) {
               continue;
            }
            int cx = Integer.parseInt(col.split(",")[0].trim());
            int cz = Integer.parseInt(col.split(",")[1].trim());
            StringBuilder sb = new StringBuilder("COLUMN " + cx + "," + cz + " (y over the base " + b.base + ", height " + (b.height(cx, cz) - b.base) + "):");
            for (int y = b.base; y <= b.base + 60; y++) {
               ChunkWork.Block k = b.blocks.get(PlanBuilder.key(cx, y, cz));
               if (k != null && k.material() != Material.AIR) {
                  sb.append(' ').append(y - b.base).append('=').append(k.material()).append(k.shape() == Material.Shape.FULL ? "" : "/" + k.shape());
               }
            }
            System.out.println(sb);
         }
         // (A height map asked for, -Ps2.heights=x0,z0,x1,z1: each column's top over the base, base 36, 0-9 then a-z; x across, z down.)
         if (!System.getProperty("s2.heights", "").isBlank()) {
            int[] hb = java.util.Arrays.stream(System.getProperty("s2.heights").split(",")).mapToInt(v -> Integer.parseInt(v.trim())).toArray();
            StringBuilder sb = new StringBuilder("HEIGHTS x " + hb[0] + ".." + hb[2] + ", z " + hb[1] + ".." + hb[3] + "\n");
            for (int z = hb[1]; z <= hb[3]; z++) {
               sb.append(String.format("%5d ", z));
               for (int x = hb[0]; x <= hb[2]; x++) {
                  sb.append(Character.forDigit(Math.max(0, Math.min(35, b.height(x, z) - b.base)), 36));
               }
               sb.append('\n');
            }
            System.out.println(sb);
         }
         System.out.println("PlanCastleBench " + name0 + " stands: " + b.furnish.stands + "; paintings: "
            + b.things.stream().filter(t -> t.kind() == ChunkWork.Thing.PAINTING).count());
         System.out.println("PlanCastleBench " + name0 + ": " + built + " blocks; faults: " + b.faults + "; not yet: " + b.stairs.pending + "; unreached " + b.unreached.size() + ": " + b.unreached);
         assertTrue(b.faults.isEmpty(), key + ": " + b.faults);
      }
   }

   private static void write(BufferedImage img, File f) throws IOException {
      ImageIO.write(img, "png", f);
   }
}
