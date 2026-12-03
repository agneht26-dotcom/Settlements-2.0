/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.Fast;
import com.settlements2.core.city.CityPlan;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A garden lot's garden (the user's 29th list, 1a.8: "settlements should get more decorations like, flowers, hedges, trees
 * etc on the empty spaces between the structures and paths, this goes for any structure that is inside any walls"; their
 * pick of 2026-11-10, docs/picks/list29-1a8-gardens.json, "By ward"): the lots the planner leaves as gardens (a parcel
 * with no room for its house, a patrician's court) were bare grass. Laid out once from the plan, from the gate on the
 * lot's street side (or the middle of its longest side) toward its middle:
 * <ul>
 * <li>a rich ward's (Houses.RICH) a pleasure garden: a hedge round it, open at its gate; a gravel walk in from the gate and
 * one across it at the middle, flower beds along both, benches at the crossing; box-edged parterre beds in the quarters
 * where they fit (Garden.parterre), flowers along the hedge, a few trees;</li>
 * <li>a poor ward's (Houses.POOR) a little orchard and meadow: trees, long grass and clumps of flowers, open;</li>
 * <li>any other a kitchen garden: a fence round it with a gate, a dirt walk in, rows of roots on farmland across it with a
 * walk every third row, a water butt by the gate, fruit trees along the fence.</li>
 * </ul>
 * The trees are real Minecraft trees, the biome's own (ChunkLayout.plant), their trunks only where a tree can stand wholly
 * in its chunk (ChunkWork.treeRoom).
 */
final class LotGarden {
   /** The garden's kinds. */
   static final int PLEASURE = 0;
   static final int KITCHEN = 1;
   static final int ORCHARD = 2;
   /**
    * The spare ground of a lot with a building on it (1a.8 step 2, the user's picks: "Real trees, spaced", "Bushes and flower
    * clumps", "Benches by trees"): a workshop's, a shop's, a warehouse's, a barracks', a landmark's, a courtyard's or a
    * vacant lot's grass, kept SPARE_CLEAR from its buildings (a workshop's only along its edges, its yard left to work in):
    * flower clumps round a bush, now and then long grass, trees where they fit, a bench under one tree in three.
    */
   static final int SPARE = 3;
   /**
    * 1m.77 (the user's pick of 2026-11-23, B, docs/picks/castle-fields-2026-11-23.json): the castle ward's bare ground, its
    * demesne (CastleSpare's lots off its streets, ward DEMESNE), as open strips running north-south, keyed on the world's
    * x so fields side by side line up: STRIP_PERIOD blocks a strip, its last a dirt path, its third a water row (two in from
    * the field's edge or more), one crop a strip (wheat four in seven, as the open fields' strips); a grass rim round each.
    */
   static final int FIELDS = 4;
   /** CastleSpare's ward for the castle's field lots. */
   static final String DEMESNE = "demesne";
   static final int STRIP_PERIOD = 7;
   /** The lots whose spare ground is dressed (in a walled settlement). */
   static final java.util.Set<String> SPARE_USES = java.util.Set.of("workshop", "shop", "warehouse", "barracks", "landmark", "courtyard", "vacant");
   /** The landmarks whose ground is left as it is (their own grounds, sails or courts). */
   static final java.util.Set<String> SPARE_NOT = java.util.Set.of("citadel", "windmill", "arena", "market", "square", "village_green");
   /** Spare ground keeps this far from a building or shed (blocks), a tree's trunk TREE_CLEAR. */
   static final double SPARE_CLEAR = 2.5;
   static final double TREE_CLEAR = 4.0;
   /** A workshop's spare ground is its edge only, this deep. */
   static final double WORK_EDGE = 3.0;

   /** What a block holds beyond Garden's YARD, PATH, BED, HEDGE, BOX and TOPIARY. */
   static final int FENCE = 20;
   static final int GATE = 21;
   static final int VEG_A = 22;
   static final int VEG_B = 23;
   static final int VEG_C = 24;
   static final int BUTT = 25;
   static final int MEADOW = 26;
   static final int FLOWERS = 27;
   /** A walk between the kitchen garden's rows. */
   static final int ROW_PATH = 28;
   /** A leaf bush, a block high, at a flower clump's heart. */
   static final int BUSHY = 29;
   /** A field's grain (FIELDS) and its water row. */
   static final int GRAIN = 30;
   static final int DITCH = 31;

   /** The walks' half width (blocks from their line): two blocks wide. */
   static final double WALK_HALF = 1.0;
   /** Trees stand at least this far apart, and this far from a walk. */
   static final double TREE_APART = 7.0;
   static final double TREE_OFF_WALK = 3.5;
   /** The smallest garden laid out (blocks across its narrower side); smaller ones stay grass. */
   static final double SMALLEST = 5.0;
   /**
    * How far in (blocks) a lot's middle must be from its edge for the whole garden (hedge or fence, walks, beds): a strip
    * or a sliver left between buildings is a meadow instead, flowers in clumps (and long grass outside the rich wards)
    * and a tree where one fits.
    */
   static final double FULL_IN = 4.5;

   final CityPlan.Plot plot;
   final int kind;
   final boolean hot;
   final boolean cold;
   final List<int[]> trees = new ArrayList<>();
   /** Benches {x, z, facing}. */
   final List<int[]> benches = new ArrayList<>();
   private final double gx;
   private final double gz;
   private final double cx;
   private final double cz;
   /** The way in from the gate (a unit vector) and across it. */
   private final double ax;
   private final double az;
   private final int gateFacing;
   private final int buttX;
   private final int buttZ;
   private final int pox;
   private final int poz;
   private final Map<Long, Boolean> beds = new ConcurrentHashMap<>();
   private final boolean laid;
   final boolean full;

   private LotGarden(CityPlan.Plot plot, int kind, Style.Climate climate) {
      this.plot = plot;
      this.kind = kind;
      this.hot = climate == Style.Climate.HOT;
      this.cold = climate == Style.Climate.COLD;
      List<double[]> o = plot.outline();
      double[] c = Shapes.centre(o);
      this.cx = c[0];
      this.cz = c[1];
      double[] gate = gate(plot);
      double dx = c[0] - gate[0];
      double dz = c[1] - gate[1];
      double len = Fast.hypot(dx, dz);
      if (len < 1e-6) {
         dx = 1.0;
         dz = 0.0;
         len = 1.0;
      }

      // (The way in along the world's nearer axis: walks and rows on the block grid.)
      if (Math.abs(dx) >= Math.abs(dz)) {
         this.ax = Math.signum(dx);
         this.az = 0.0;
      } else {
         this.ax = 0.0;
         this.az = Math.signum(dz);
      }

      // (The gate's line through the middle, so the walk runs into the garden's heart.)
      this.gx = this.ax != 0.0 ? gate[0] : c[0];
      this.gz = this.az != 0.0 ? gate[1] : c[1];
      this.gateFacing = this.az != 0.0 ? 0 : 1;
      this.pox = (int)Math.floor(c[0]) - Garden.PARTERRE / 2;
      this.poz = (int)Math.floor(c[1]) - Garden.PARTERRE / 2;
      double[] box = Shapes.box(o);
      this.laid = Math.min(box[2] - box[0], box[3] - box[1]) >= SMALLEST;
      double in = 0.0;
      for (int x = (int)Math.floor(box[0]); x <= box[2] && this.laid; x++) {
         for (int z = (int)Math.floor(box[1]); z <= box[3]; z++) {
            if (Shapes.inside(o, x + 0.5, z + 0.5)) {
               in = Math.max(in, Shapes.edge(x + 0.5, z + 0.5, o));
            }
         }
      }

      this.full = kind != SPARE && in >= FULL_IN;
      // (The kitchen garden's water butt: a step in past the gate, beside the walk.)
      this.buttX = (int)Math.floor(this.gx + this.ax * 2.0 + this.az * 2.0);
      this.buttZ = (int)Math.floor(this.gz + this.az * 2.0 + this.ax * 2.0);
      if (!this.laid) {
         return;
      }

      // The trees, on a grid set in each chunk where a tree fits wholly in it (ChunkWork.treeRoom: trunks 3..12):
      // blocks 4 and 11 of the chunk, an orchard's 3, 7 and 11 (a grid aligned to the world lost most of its points).
      int[] at = kind == ORCHARD ? new int[]{3, 7, 11} : new int[]{4, 11};
      int x0 = Math.floorDiv((int)Math.floor(box[0]), 16) * 16;
      int z0 = Math.floorDiv((int)Math.floor(box[1]), 16) * 16;
      for (int cx = x0; cx <= box[2]; cx += 16) {
         for (int ax : at) {
            for (int cz = z0; cz <= box[3]; cz += 16) {
               for (int az : at) {
                  if (this.treeHere(cx + ax, cz + az)) {
                     this.trees.add(new int[]{cx + ax, cz + az});
                  }
               }
            }
         }
      }

      if (kind == SPARE) {
         // A bench under one tree in three, its back to the trunk, two blocks out on spare ground.
         for (int[] t : this.trees) {
            if (Math.floorMod(t[0] * 31 + t[1] * 17, 3) != 0) {
               continue;
            }

            for (int[] d : new int[][]{{2, 0, 3}, {-2, 0, 1}, {0, 2, 0}, {0, -2, 2}}) {
               int x = t[0] + d[0];
               int z = t[1] + d[1];
               if (this.spareRole(x, z) == Garden.YARD && this.spareOpen(x, z)) {
                  this.benches.add(new int[]{x, z, d[2]});
                  break;
               }
            }
         }
      }

      if (kind == PLEASURE && this.full) {
         // Benches at the crossing's corners, their backs away from the walks.
         for (int s = -1; s <= 1; s += 2) {
            double bx = this.cx + this.ax * 2.5 * s + this.az * 2.5;
            double bz = this.cz + this.az * 2.5 * s + this.ax * 2.5;
            int x = (int)Math.floor(bx);
            int z = (int)Math.floor(bz);
            if (Shapes.inside(o, x + 0.5, z + 0.5) && Shapes.edge(x + 0.5, z + 0.5, o) >= 2.0) {
               this.benches.add(new int[]{x, z, this.az != 0.0 ? (this.ax == 0.0 ? 1 : 0) : 2});
            }
         }
      }
   }

   /** Whether a plot gets a garden: a garden lot (no building) outside the castle's land. */
   static boolean wanted(CityPlan.Plot plot) {
      return "garden".equals(plot.use()) && plot.footprint() == null && plot.landmark() == null && !"castle".equals(plot.ward())
         && !"camp".equals(plot.ward());
   }

   /** Whether a plot's spare ground is dressed (1a.8 step 2): in a walled settlement, a lot of SPARE_USES off the castle's land. */
   static boolean spareWanted(CityPlan.Plot plot, boolean walled) {
      return walled && SPARE_USES.contains(plot.use()) && !"castle".equals(plot.ward()) && !"camp".equals(plot.ward())
         && (plot.landmark() == null || !SPARE_NOT.contains(plot.landmark()));
   }

   /** A lot's spare ground (SPARE). */
   static LotGarden spare(CityPlan.Plot plot, Style.Climate climate) {
      return new LotGarden(plot, SPARE, climate);
   }

   /** How far a point is from the lot's building and sheds (negative inside one; far: a large number). */
   private double fromBuilding(double px, double pz) {
      double d = 1000.0;
      if (this.plot.footprint() != null) {
         d = Shapes.inside(this.plot.footprint(), px, pz) ? -1.0 : Shapes.edge(px, pz, this.plot.footprint());
      }

      if (this.plot.sheds() != null) {
         for (List<double[]> s : this.plot.sheds()) {
            d = Math.min(d, Shapes.inside(s, px, pz) ? -1.0 : Shapes.edge(px, pz, s));
         }
      }

      return d;
   }

   /** Whether block x, z is spare ground (YARD where it is not: by a building, on the lot's edge, in a workshop's yard). */
   private boolean spareOpen(int x, int z) {
      double px = x + 0.5;
      double pz = z + 0.5;
      List<double[]> o = this.plot.outline();
      if (!Shapes.inside(o, px, pz)) {
         return false;
      }

      double e = Shapes.edge(px, pz, o);
      return e >= 1.0 && this.fromBuilding(px, pz) >= SPARE_CLEAR && (!"workshop".equals(this.plot.use()) || e < WORK_EDGE);
   }

   /** A spare block's role apart from the trees and benches: flowers round a bush, long grass, or grass. */
   private int spareRole(int x, int z) {
      return this.spareOpen(x, z) ? this.meadow(x, z, Shapes.edge(x + 0.5, z + 0.5, this.plot.outline()), 1) : Garden.YARD;
   }

   /**
    * A meadow's block (e: from the lot's edge): flower clumps round points on a coarse grid with a bush at the heart,
    * long grass scattered between (`grass` in five blocks; none in a rich ward's lawn).
    */
   private int meadow(int x, int z, double e, int grass) {
      int qx = Math.floorDiv(x, 5) * 5 + Math.floorMod(Math.floorDiv(x, 5) * 7 + Math.floorDiv(z, 5) * 3, 5);
      int qz = Math.floorDiv(z, 5) * 5 + Math.floorMod(Math.floorDiv(x, 5) * 3 + Math.floorDiv(z, 5) * 11, 5);
      boolean clump = Math.floorMod(Math.floorDiv(x, 5) * 31 + Math.floorDiv(z, 5) * 17, 3) == 0;
      if (clump && x == qx && z == qz && e >= 1.5) {
         return BUSHY;
      }

      if (clump && Math.abs(x - qx) + Math.abs(z - qz) <= 1) {
         return FLOWERS;
      }

      return !Houses.RICH.contains(this.plot.ward()) && Math.floorMod(x * 73 + z * 151, 5) < grass ? MEADOW : Garden.YARD;
   }

   /** The garden of a plot, by its ward. */
   static LotGarden of(CityPlan.Plot plot, Style.Climate climate) {
      String ward = plot.ward();
      int kind = DEMESNE.equals(ward) ? FIELDS : Houses.RICH.contains(ward) ? PLEASURE : Houses.POOR.contains(ward) ? ORCHARD : KITCHEN;
      return new LotGarden(plot, kind, climate);
   }

   /** The gate: the middle of the lot's street side, or of its longest side. */
   private static double[] gate(CityPlan.Plot plot) {
      List<double[]> f = plot.front();
      if (f != null && f.size() >= 2) {
         double[] a = f.get(0);
         double[] b = f.get(f.size() - 1);
         return new double[]{(a[0] + b[0]) / 2.0, (a[1] + b[1]) / 2.0};
      }

      List<double[]> o = plot.outline();
      double best = -1.0;
      double[] got = o.get(0);
      for (int k = 0; k < o.size(); k++) {
         double[] a = o.get(k);
         double[] b = o.get((k + 1) % o.size());
         double l = Fast.hypot(b[0] - a[0], b[1] - a[1]);
         if (l > best) {
            best = l;
            got = new double[]{(a[0] + b[0]) / 2.0, (a[1] + b[1]) / 2.0};
         }
      }

      return got;
   }

   /** How far a point is from the walk in from the gate (past the gate's line only). */
   private double mainWalk(double px, double pz) {
      double along = (px - this.gx) * this.ax + (pz - this.gz) * this.az;
      double across = Math.abs((px - this.gx) * this.az - (pz - this.gz) * this.ax);
      return along < -1.0 ? Double.MAX_VALUE : across;
   }

   /** How far a point is from the pleasure garden's cross walk. */
   private double crossWalk(double px, double pz) {
      return this.kind == PLEASURE ? Math.abs((px - this.cx) * this.ax + (pz - this.cz) * this.az) : Double.MAX_VALUE;
   }

   private double walks(double px, double pz) {
      if (!this.full || this.kind == ORCHARD) {
         return Double.MAX_VALUE;
      }

      return Math.min(this.mainWalk(px, pz), this.crossWalk(px, pz));
   }

   /** Whether a tree's trunk may stand at x, z. */
   private boolean treeHere(int x, int z) {
      if (this.kind == FIELDS) {
         return false;
      }

      double px = x + 0.5;
      double pz = z + 0.5;
      List<double[]> o = this.plot.outline();
      if (!ChunkWork.treeRoom(x, z) || !Shapes.inside(o, px, pz)) {
         return false;
      }

      double e = Shapes.edge(px, pz, o);
      if (this.kind == SPARE) {
         return e >= 2.0 && this.fromBuilding(px, pz) >= TREE_CLEAR && (!"workshop".equals(this.plot.use()) || e < WORK_EDGE + 0.5);
      }

      if (!this.full) {
         return e >= 2.0;
      }

      if (this.walks(px, pz) < TREE_OFF_WALK) {
         return false;
      }

      return switch (this.kind) {
         // (The kitchen garden's fruit trees along its fence, its beds left clear.)
         case KITCHEN -> e >= 1.5 && e < 3.0;
         case ORCHARD -> e >= 2.5;
         default -> e >= 3.0 && this.parterreAt(x, z) < 0;
      };
   }

   /** What block (x, z) holds: Garden.YARD (grass) and the rest; laid only once its lot is big enough. */
   int role(int x, int z) {
      if (!this.laid) {
         return Garden.YARD;
      }

      double px = x + 0.5;
      double pz = z + 0.5;
      List<double[]> o = this.plot.outline();
      double e = Shapes.edge(px, pz, o);
      if (this.kind == FIELDS) {
         return strip(x, e);
      }

      boolean gate = Fast.hypot(px - this.gx, pz - this.gz) < 1.6;
      double walk = this.walks(px, pz);
      for (int[] t : this.trees) {
         if (t[0] == x && t[1] == z) {
            return Garden.YARD;
         }
      }

      if (this.kind == SPARE) {
         for (int[] b : this.benches) {
            if (b[0] == x && b[1] == z) {
               return Garden.YARD;
            }
         }

         return this.spareRole(x, z);
      }

      switch (this.full ? this.kind : ORCHARD) {
         case PLEASURE -> {
            if (e < 1.0) {
               return gate || this.mainWalk(px, pz) <= WALK_HALF ? Garden.PATH : Garden.HEDGE;
            }

            if (walk <= WALK_HALF) {
               return Garden.PATH;
            }

            for (int[] b : this.benches) {
               if (b[0] == x && b[1] == z) {
                  return Garden.YARD;
               }
            }

            if (walk <= WALK_HALF + 1.0 && e >= 2.0) {
               return Garden.BED;
            }

            if (e < 2.0) {
               return Garden.BED;
            }

            int pr = this.parterreAt(x, z);
            return pr >= 0 ? pr : Garden.YARD;
         }
         case KITCHEN -> {
            if (e < 1.0) {
               return gate ? GATE : FENCE;
            }

            if (this.mainWalk(px, pz) <= WALK_HALF) {
               return Garden.PATH;
            }

            if (x == this.buttX && z == this.buttZ) {
               return BUTT;
            }

            if (e < 3.0 || this.mainWalk(px, pz) < WALK_HALF + 1.0) {
               return Garden.YARD;
            }

            // Rows across the way in: two of roots, then a walk.
            int row = (int)Math.floor((px - this.gx) * this.ax + (pz - this.gz) * this.az);
            int r = Math.floorMod(row, 3);
            if (r == 2) {
               return ROW_PATH;
            }

            int crop = Math.floorMod(Math.floorDiv(row, 3), 3);
            return crop == 0 ? VEG_A : crop == 1 ? VEG_B : VEG_C;
         }
         default -> {
            if (e < 1.0) {
               return Garden.YARD;
            }

            return this.meadow(x, z, e, 2);
         }
      }
   }

   /** The parterre's role at x, z in a pleasure garden (-1 none): beds that fit wholly clear of the walks and the hedge. */
   private int parterreAt(int x, int z) {
      if (this.kind != PLEASURE || !this.full) {
         return -1;
      }

      return Garden.parterre(x, z, this.pox, this.poz, this::bedFits);
   }

   private boolean bedFits(int i, int j) {
      return this.beds.computeIfAbsent(((long)i << 32) ^ (j & 0xffffffffL), k -> Garden.bedOn(i, j, this.pox, this.poz, (x, z) -> {
         double px = x + 0.5;
         double pz = z + 0.5;
         return Shapes.inside(this.plot.outline(), px, pz) && Shapes.edge(px, pz, this.plot.outline()) >= 3.0 && this.walks(px, pz) >= WALK_HALF + 2.0;
      }));
   }

   /** A field's block (FIELDS) at world x, `e` in from its edge: the rim's grass, a strip's path, water row or crop. */
   static int strip(int x, double e) {
      if (e < 1.0) {
         return Garden.YARD;
      }

      int k = Math.floorMod(x, STRIP_PERIOD);
      if (k == STRIP_PERIOD - 1) {
         return ROW_PATH;
      }

      if (k == 2 && e >= 2.0) {
         return DITCH;
      }

      // (One crop a strip, by its number: Waystations.CROPS' wheat, carrots, wheat, potatoes, wheat, beetroots, wheat.)
      int s = Math.floorMod(Math.floorDiv(x, STRIP_PERIOD) * 3 + 1, 7);
      return s == 1 ? VEG_A : s == 3 ? VEG_B : s == 5 ? VEG_C : GRAIN;
   }

   /** The facing of the kitchen garden's gate (0 across z, 1 across x, as Yard's). */
   int gateFacing() {
      return this.gateFacing;
   }
}
