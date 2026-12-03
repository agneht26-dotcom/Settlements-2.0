/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.Fast;
import com.settlements2.core.city.CityPlan;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * The dressing of the open fields (2026-11-16, the user's Gemini pictures of medieval farmland, docs/gemini-prompts/exterior-farmland.md):
 * a strip of the plan is laid as a patchwork, not one crop edge to edge. Each strip (a field plot, nine blocks wide) is, by
 * its own number, a plain strip of one crop, two crops with a grass balk between, a strip with an irrigation ditch
 * down its middle (planks across it now and then), or fallow (grass, meadow and flowers). The one-block edge shared with the
 * next strip is a balk too, not a dirt path; the parcel's outer edge stays a path with its hedge, wall or fence
 * (ChunkLayout). And a few little farm yards (a field barn with its hay stack and scarecrow, prebuilt templates made by
 * tools/claude/farm_templates.py) stand at the edges of the fields, never on a crop or a path: a nine by nine pad at a furlong's
 * corner, the ground of it level, found from the plan alone so every chunk agrees.
 */
public final class FarmlandDress {
   private FarmlandDress() {
   }

   /** What one block of a strip is. */
   enum Cell {
      CROP_A, CROP_B, BALK, FALLOW, DITCH, BRIDGE
   }

   /**
    * A strip's frame: its long way (dx, dz), the offset of its side across (t0) and of its end along (s0), its width and a
    * number that is the same for every piece of it (a strip cut in two segments is one strip).
    */
   record Frame(double dx, double dz, double t0, double s0, double width, int hash) {
   }

   /** Strips narrower than this are one crop edge to edge. */
   static final double SPLIT_MIN = 6.0;
   /** The planks over a ditch every this many blocks. */
   static final int BRIDGE_EVERY = 11;

   /** The frame of a strip's outline. */
   static Frame frame(List<double[]> o) {
      int n = o.size();
      // The long way: the direction most of the outline's length runs in (the strip's two long sides; a segment's cut is short).
      double bestLen = -1.0;
      double bx = 1.0;
      double bz = 0.0;
      for (int i = 0; i < n; i++) {
         double[] a = o.get(i);
         double[] b = o.get((i + 1) % n);
         double ax = b[0] - a[0];
         double az = b[1] - a[1];
         double al = Fast.hypot(ax, az);
         if (al < 1e-6) {
            continue;
         }

         double total = 0.0;
         for (int j = 0; j < n; j++) {
            double[] c = o.get(j);
            double[] d = o.get((j + 1) % n);
            double cx = d[0] - c[0];
            double cz = d[1] - c[1];
            double cl = Fast.hypot(cx, cz);
            if (cl > 1e-6 && Math.abs(ax * cz - az * cx) / (al * cl) < 0.14) {
               total += cl;
            }
         }

         if (total > bestLen) {
            bestLen = total;
            bx = ax / al;
            bz = az / al;
         }
      }

      // (Keep the direction's sign fixed, so the two pieces of a strip agree.)
      if (bx < 0.0 || bx == 0.0 && bz < 0.0) {
         bx = -bx;
         bz = -bz;
      }

      double nx = -bz;
      double nz = bx;
      double tMin = Double.MAX_VALUE;
      double tMax = -Double.MAX_VALUE;
      double sMin = Double.MAX_VALUE;
      for (double[] v : o) {
         double t = nx * v[0] + nz * v[1];
         tMin = Math.min(tMin, t);
         tMax = Math.max(tMax, t);
         sMin = Math.min(sMin, bx * v[0] + bz * v[1]);
      }

      int h = ChunkLayout.hash((int)Math.round(tMin * 2.0), (int)Math.round(Math.atan2(bz, bx) * 20.0), 11);
      return new Frame(bx, bz, tMin, sMin, tMax - tMin, h);
   }

   /** What the block at px, pz (its middle) of a strip is. */
   static Cell cell(Frame f, double px, double pz) {
      double t = -f.dz() * px + f.dx() * pz - f.t0();
      double s = f.dx() * px + f.dz() * pz - f.s0();
      int inner = Math.max(1, (int)Math.round(f.width()) - 2);
      int col = Math.max(0, Math.min(inner - 1, (int)Math.floor(t - 1.0)));
      int h = f.hash();
      if (h < 9) {
         return Cell.FALLOW;
      }

      if (inner < SPLIT_MIN - 1.0) {
         return Cell.CROP_A;
      }

      int mid = inner / 2;
      if (h < 24) {
         return col != mid ? Cell.CROP_A : Math.floorMod((int)Math.floor(s), BRIDGE_EVERY) == BRIDGE_EVERY / 2 ? Cell.BRIDGE : Cell.DITCH;
      }

      if (h < 72) {
         return col == mid ? Cell.BALK : col < mid ? Cell.CROP_A : Cell.CROP_B;
      }

      return Cell.CROP_A;
   }

   /** The second crop of a strip: another of the climate's, by the strip's number. */
   static int otherCrop(Style.Climate climate, int crop, int h) {
      int[] list = switch (climate) {
         case TEMPERATE -> new int[]{Material.CROP_GRAIN, Material.CROP_ROOTS_A, Material.CROP_ROOTS_B, Material.CROP_ROOTS_C};
         case HOT -> new int[]{Material.CROP_GRAIN, Material.CROP_VINE};
         case COLD -> new int[]{Material.CROP_ROOTS_A, Material.CROP_ROOTS_B, Material.CROP_ROOTS_C, Material.CROP_BUSH};
      };
      for (int i = 0; i < list.length; i++) {
         int pick = list[(h + i) % list.length];
         if (pick != crop) {
            return pick;
         }
      }

      return crop;
   }

   // ------------------------------------------------------------------ the farm yards

   /** The pad of a farm yard: this many blocks each way. */
   static final int PAD = 9;
   /** Yards stand at least this far apart (blocks). */
   static final double APART = 48.0;

   /** A farm yard's pad: its corner (the north-west block), the ground's level and which way it faces (0 north .. 3 west). */
   record Site(int x, int z, int base, int facing) {
      boolean contains(int bx, int bz) {
         return bx >= this.x && bx < this.x + PAD && bz >= this.z && bz < this.z + PAD;
      }
   }

   /** A template of a yard: its id, box corner, level, quarter turns and box after turning. */
   record Piece(String id, int x, int y, int z, int turns, int w, int d) {
   }

   private static final Map<BuildPlan, List<Site>> SITES = Collections.synchronizedMap(new WeakHashMap<>());

   /** The farm yards of a plan (the same from every chunk). */
   static List<Site> sites(BuildPlan b) {
      synchronized (SITES) {
         return SITES.computeIfAbsent(b, FarmlandDress::find);
      }
   }

   /** The farm yard whose pad holds a block, or null. */
   static Site padAt(List<Site> sites, int x, int z) {
      for (Site s : sites) {
         if (s.contains(x, z)) {
            return s;
         }
      }

      return null;
   }

   /** How many yards a plan gets. */
   static int most(int fields) {
      return Math.min(4, 1 + fields / 30);
   }

   private static List<Site> find(BuildPlan b) {
      List<CityPlan.Plot> fields = new ArrayList<>();
      for (CityPlan.Plot p : b.plan.plots()) {
         if ("field".equals(p.use()) && p.outline() != null && p.outline().size() >= 3) {
            fields.add(p);
         }
      }

      List<Site> found = new ArrayList<>();
      if (fields.isEmpty()) {
         return found;
      }

      Index index = new Index(fields);
      List<CityPlan.Plot> hosts = new ArrayList<>(fields);
      hosts.sort(Comparator.comparingInt((CityPlan.Plot p) -> {
         double[] c = Shapes.centre(p.outline());
         return ChunkLayout.hash((int)Math.floor(c[0]), 17, (int)Math.floor(c[1]));
      }));
      int most = most(fields.size());
      int tries = 0;
      for (CityPlan.Plot host : hosts) {
         if (found.size() >= most || tries++ > 90) {
            break;
         }

         Site s = padNear(b, index, host, found);
         if (s != null) {
            found.add(s);
         }
      }

      return found;
   }

   /** A pad in the fields near a strip, at the edge of the furlong, or null. */
   private static Site padNear(BuildPlan b, Index index, CityPlan.Plot host, List<Site> have) {
      double[] box = Shapes.box(host.outline());
      int best = Integer.MAX_VALUE;
      Site pick = null;
      int[][] dirs = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
      for (int cx = (int)Math.floor(box[0]) - 6; cx <= (int)Math.ceil(box[2]) + 6; cx += 2) {
         for (int cz = (int)Math.floor(box[1]) - 6; cz <= (int)Math.ceil(box[3]) + 6; cz += 2) {
            if (!index.inside(cx + 0.5, cz + 0.5)) {
               continue;
            }

            // The way out: the nearest of the four sides where the fields end.
            int exit = -1;
            int reach = Integer.MAX_VALUE;
            for (int d = 0; d < 4; d++) {
               int r = 1;
               while (r < 16 && index.inside(cx + 0.5 + dirs[d][0] * r, cz + 0.5 + dirs[d][1] * r)) {
                  r++;
               }

               if (r < reach) {
                  reach = r;
                  exit = d;
               }
            }

            if (reach < 7 || reach > 11 || reach >= best) {
               continue;
            }

            Site s = new Site(cx - PAD / 2, cz - PAD / 2, 0, exit);
            if (!clear(b, index, s, have)) {
               continue;
            }

            int base = level(b, s);
            if (base == Integer.MIN_VALUE) {
               continue;
            }

            best = reach;
            pick = new Site(s.x(), s.z(), base, exit);
         }
      }

      return pick;
   }

   /** Whether the pad and a margin round it lie wholly in strips, away from roads and other yards. */
   private static boolean clear(BuildPlan b, Index index, Site s, List<Site> have) {
      double mx = s.x() + PAD / 2.0;
      double mz = s.z() + PAD / 2.0;
      for (Site o : have) {
         if (Fast.hypot(o.x() - s.x(), o.z() - s.z()) < APART) {
            return false;
         }
      }

      for (double x = s.x() - 3.0; x <= s.x() + PAD + 3.0; x += 0.5) {
         for (double z = s.z() - 3.0; z <= s.z() + PAD + 3.0; z += 0.5) {
            if (!index.inside(x, z)) {
               return false;
            }
         }
      }

      for (List<List<double[]>> set : List.of(b.plan.roads(), b.plan.lanes(), b.plan.streets())) {
         for (List<double[]> line : set) {
            if (Shapes.polyline(mx, mz, line) < PAD / 2.0 + 4.0) {
               return false;
            }
         }
      }

      return true;
   }

   /** The pad's level (the farmland's, rounded), or MIN_VALUE where it is not level farmland. */
   private static int level(BuildPlan b, Site s) {
      int lo = Integer.MAX_VALUE;
      int hi = Integer.MIN_VALUE;
      for (int x = s.x() - 1; x <= s.x() + PAD; x += 2) {
         for (int z = s.z() - 1; z <= s.z() + PAD; z += 2) {
            double px = x + 0.5;
            double pz = z + 0.5;
            if (!b.ground.covers(px, pz) || b.ground.kind(px, pz) != GroundPlan.FARM) {
               return Integer.MIN_VALUE;
            }

            double l = b.ground.farmLevel(px, pz);
            if (Double.isNaN(l)) {
               return Integer.MIN_VALUE;
            }

            lo = Math.min(lo, (int)Math.round(l));
            hi = Math.max(hi, (int)Math.round(l));
         }
      }

      return hi - lo <= 1 ? hi : Integer.MIN_VALUE;
   }

   /**
    * The templates of a yard: the field barn (7 x 9 with its roof's overhang, 1m.5; its open side toward the way out), a
    * hay stack at its side under its eave and a scarecrow beside it, the three set in the pad turned together.
    */
   static List<Piece> pieces(Site s, Style.Climate climate) {
      List<Piece> out = new ArrayList<>();
      int r = Math.floorMod(s.facing() - 2, 4);
      // (kind, its corner in the unturned pad: u, v)
      String[] kinds = {"field_barn", "field_hay", "field_scarecrow"};
      int[][] at = {{0, 0}, {6, 0}, {7, 5}};
      for (int k = 0; k < kinds.length; k++) {
         List<Prebuilt.Entry> es = Prebuilt.of(kinds[k], climate);
         if (es.isEmpty()) {
            continue;
         }

         Prebuilt.Entry e = es.get(0);
         int u = at[k][0];
         int v = at[k][1];
         int w = e.sx();
         int d = e.sz();
         int x = switch (r) {
            case 0 -> u;
            case 1 -> PAD - (v + d);
            case 2 -> PAD - (u + w);
            default -> v;
         };
         int z = switch (r) {
            case 0 -> v;
            case 1 -> u;
            case 2 -> PAD - (v + d);
            default -> PAD - (u + w);
         };
         out.add(new Piece(e.id(), s.x() + x, s.base() - e.ground(), s.z() + z, r, r % 2 == 1 ? d : w, r % 2 == 1 ? w : d));
      }

      return out;
   }

   /** The field plots of a plan by their boxes, for asking whether a point lies in a field. */
   private static final class Index {
      private final List<CityPlan.Plot> plots;
      private final double[][] boxes;
      /** The plots touching each 16 by 16 cell. */
      private final Map<Long, List<Integer>> cells = new java.util.HashMap<>();

      Index(List<CityPlan.Plot> plots) {
         this.plots = plots;
         this.boxes = new double[plots.size()][];
         for (int i = 0; i < plots.size(); i++) {
            double[] b = Shapes.box(plots.get(i).outline());
            this.boxes[i] = b;
            for (int cx = Math.floorDiv((int)Math.floor(b[0]), 16); cx <= Math.floorDiv((int)Math.floor(b[2]), 16); cx++) {
               for (int cz = Math.floorDiv((int)Math.floor(b[1]), 16); cz <= Math.floorDiv((int)Math.floor(b[3]), 16); cz++) {
                  this.cells.computeIfAbsent(((long)cx << 32) ^ (cz & 0xffffffffL), k -> new ArrayList<>()).add(i);
               }
            }
         }
      }

      boolean inside(double x, double z) {
         List<Integer> near = this.cells.get(((long)Math.floorDiv((int)Math.floor(x), 16) << 32) ^ (Math.floorDiv((int)Math.floor(z), 16) & 0xffffffffL));
         if (near == null) {
            return false;
         }

         for (int i : near) {
            double[] b = this.boxes[i];
            if (x >= b[0] && x <= b[2] && z >= b[1] && z <= b[3] && Shapes.inside(this.plots.get(i).outline(), x, z)) {
               return true;
            }
         }

         return false;
      }
   }
}
