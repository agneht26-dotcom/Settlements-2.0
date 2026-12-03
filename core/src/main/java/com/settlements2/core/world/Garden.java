/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.Fast;
import com.settlements2.core.city.CityPlan;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A great building's garden (docs/ROOFS.md, the user's picks of 2026-10-15: G-1, G-2, G-4, G-5, G-6, G-7), laid out
 * from the plan alone in the yard round a landmark's footprint: a gravel path from the street to the great door with
 * flower beds and benches along it (G-5), a pair of trees framing the door (G-4), cherry trees in the yard with
 * flowering azaleas mixed in (G-1, G-2), a hedge round a big yard with a fountain in it (G-5); in cities fewer trees
 * (G-6); by the climate (G-7): spruce hedges in cold lands, no cherry in hot ones but palms, azaleas in the beds and a
 * pool for the fountain.
 */
final class Garden {
   /** The landmarks with a garden: a capital's (G-1) and a city's (G-6) great buildings. */
   // (Not the citadel's: its court holds the castle since 2026-10-18, `Castles`.)
   static final Set<String> GREAT = Set.of("cathedral", "town_hall", "guild_hall", "arena");
   /**
    * The rich landmarks with a formal garden round them, a parterre in place of the yard's trees (LIST-34 1f.4, "gardens
    * and hedges around mansion, and rich,fancy,noble strctures", pick "Formal parterre"), in towns, cities and capitals.
    */
   static final Set<String> FORMAL = Set.of("mansion", "bathhouse", "mage_tower", "wizard_tower", "librarian");
   /** Tree species: a cherry, an azalea (oak, azalea leaves, flowering ones among them), a palm (jungle, a crown of fronds). */
   static final int CHERRY = 0;
   static final int AZALEA = 1;
   static final int PALM = 2;
   /** The mansion's court trees in the cold and the desert (2026-11-03): a spruce, an acacia. */
   static final int SPRUCE = 3;
   static final int ACACIA = 4;
   /** What a yard block holds. */
   static final int YARD = 0;
   static final int PATH = 1;
   static final int BED = 2;
   static final int HEDGE = 3;
   static final int BASIN = 4;
   static final int RIM = 5;
   static final int SPOUT = 6;
   /** A cathedral's churchyard: a headstone, and the slab before it. */
   static final int GRAVE = 7;
   static final int GRAVE_SLAB = 8;
   /** And the name board on its face (the user's 0y.29, "the individual graves should also have a signpost with a name"). */
   static final int GRAVE_BOARD = 9;
   /** A lamp on a stone foot (a castle's forecourt, 1b.7: at the sides of its avenue's hedge's openings). */
   static final int LAMP = 10;
   /** A parterre's low box hedge (a block high) round and in the middle of its beds, and the clipped bush (two high) at their corners. */
   static final int BOX = 11;
   static final int TOPIARY = 12;
   /**
    * A parterre (LIST-34 1f.13 and 1f.4, the pick "Formal parterre: low box hedges in joined geometric beds, gravel walks,
    * flowers in the beds, clipped trees at the corners, a fountain or statue in the middle"): square beds on the world's
    * axes PARTERRE apart (so their hedges always join side to side), each a box hedge with clipped bushes at its corners,
    * round flowers with a low bush at their middle or, by turns, round lawn with a clipped bush at its middle; gravel walks
    * WALK wide between and round them.
    */
   static final int PARTERRE = 9;
   static final int WALK = 2;
   /**
    * A formal garden too narrow for its parterre's beds: a border round the building (its footprint a box on the world's
    * axes) instead, flowers against its walls and a box hedge a block out past them, open two blocks every BORDER_GAP
    * along each side (the side doors' way out) but never at its corners.
    */
   static final int BORDER_GAP = 7;
   /** The path's half width, and the beds' outer edge from its line. */
   static final double PATH_HALF = 1.5;
   static final double BED_OUT = 2.5;
   /** Trees stand this far apart in a capital's yard and in a city's. */
   static final double TREES_CAPITAL = 6.0;
   static final double TREES_CITY = 9.0;
   /** A yard of at least this many blocks is walled with a hedge and has a fountain. */
   static final int BIG_YARD = 120;
   /** The fountain's basin's radius (a hot land's pool, larger). */
   static final double BASIN_R = 1.8;
   static final double POOL_R = 2.6;

   /** A tree: its trunk's block, species and trunk height. */
   record Tree(int x, int z, int species, int height) {
      /** How far its crown reaches from the trunk. */
      int reach() {
         return this.species == PALM ? 3 : 2;
      }
   }

   /**
    * A garden tree's kind as Minecraft's own tree (the user's screenshot "replace these trees with minecraft version of
    * trees", 2026-11-14, and their picks of 2026-11-19 "Every garden", "Keep each garden's kind"), its vanilla feature's
    * name; null for a palm (Minecraft has none: it stays built of blocks).
    */
   static String vanilla(int species) {
      return switch (species) {
         case CHERRY -> "cherry";
         case AZALEA -> "azalea_tree";
         case SPRUCE -> "spruce";
         case ACACIA -> "acacia";
         default -> null;
      };
   }

   /**
    * A spot for a tree of `species` kept in from its chunk's sides (ChunkWork.TREE_MARGIN), so Minecraft's tree, grown
    * whole in its chunk, has room for its crown: x, z where they are in, else the nearest spot in; a palm's as it is.
    */
   static int[] inChunk(int x, int z, int species) {
      return vanilla(species) == null ? new int[]{x, z} : new int[]{ChunkWork.treeIn(x), ChunkWork.treeIn(z)};
   }

   final CityPlan.Plot plot;
   final boolean hot;
   final boolean cold;
   /** The gate on the street (the lot's front's middle) and the great door (the footprint's nearest point to it), or null. */
   final double[] gate;
   final double[] door;
   final List<Tree> trees = new ArrayList<>();
   /** The benches: {x, z, facing}, the seat looking at the path. */
   final List<int[]> benches = new ArrayList<>();
   final boolean walled;
   /** Whether a hedge runs round the lot's edge: a walled yard's, not an arena's (the 36th list's 1h.14). */
   final boolean hedged;
   /** The fountain's (or pool's) middle, or null. */
   final double[] fountain;
   /** The walls' gates (the way in from one kept clear: a castle's gate opens into its citadel's yard). */
   private final List<double[]> gates;
   /** Nothing of a garden but its path within this many blocks of a wall's gate (the way in from it, CastleTest: twelve). */
   static final double GATE_CLEAR = 14.0;
   /** A lot without a street front takes the nearest wall's gate within this many blocks as its garden's gate. */
   static final double GATE_REACH = 40.0;

   /** A castle's forecourt (1b.7), whose roles, trees and benches these are; null for a great building's garden. */
   private final Forecourt court;
   /** A rich landmark's formal garden (FORMAL): a parterre on its yard, laid from (pox, poz) (by the door). */
   final boolean formal;
   private final int pox;
   private final int poz;
   private final Map<Long, Boolean> beds = new ConcurrentHashMap<>();
   /** The building's box where its footprint is one on the world's axes (a template's), for the border; else null. */
   private final double[] square;

   /** A castle's forecourt's garden: its blocks laid as a garden's. */
   private Garden(Forecourt court, boolean cold) {
      this.plot = null;
      this.hot = court.hot;
      this.cold = cold;
      this.gate = null;
      this.door = null;
      this.walled = false;
      this.hedged = false;
      this.fountain = null;
      this.gates = List.of();
      this.court = court;
      this.formal = false;
      this.pox = 0;
      this.poz = 0;
      this.square = null;
      this.trees.addAll(court.trees);
      this.benches.addAll(court.benches);
   }

   static Garden court(Forecourt court, Style.Climate climate) {
      return new Garden(court, climate == Style.Climate.COLD);
   }

   private Garden(CityPlan.Plot plot, boolean capital, boolean hot, boolean cold, List<double[]> gates) {
      this.court = null;
      this.plot = plot;
      this.hot = hot;
      this.cold = cold;
      this.gates = gates;
      List<double[]> fp = plot.footprint();
      double[] box = Shapes.box(plot.outline());
      // The gate: the middle of the lot's street front; the door: the footprint's nearest point to it.
      double[] g = null;
      if (plot.front() != null && plot.front().size() >= 2) {
         double[] a = plot.front().get(0);
         double[] b = plot.front().get(plot.front().size() - 1);
         g = new double[]{(a[0] + b[0]) / 2.0, (a[1] + b[1]) / 2.0};
      } else {
         // (A citadel's or a cathedral's lot fills its block: the way in is the nearest wall's gate, as a castle's.)
         double near = GATE_REACH;
         for (double[] q : gates) {
            double d = Shapes.edge(q[0], q[1], plot.outline());
            if (d < near) {
               near = d;
               g = q;
            }
         }
      }

      double[] d = g == null ? null : nearest(fp, g[0], g[1]);
      this.gate = d == null ? null : g;
      this.door = d;
      this.formal = plot.landmark() != null && FORMAL.contains(plot.landmark());
      this.square = this.formal ? axisBox(fp) : null;
      this.pox = d == null ? (int)Math.floor(box[0]) : (int)Math.floor(d[0]) - PARTERRE / 2;
      this.poz = d == null ? (int)Math.floor(box[1]) : (int)Math.floor(d[1]) - PARTERRE / 2;
      int yard = 0;
      for (int x = (int)Math.floor(box[0]); x <= (int)Math.ceil(box[2]); x++) {
         for (int z = (int)Math.floor(box[1]); z <= (int)Math.ceil(box[3]); z++) {
            yard += this.inYard(x + 0.5, z + 0.5) ? 1 : 0;
         }
      }

      this.walled = yard >= BIG_YARD;
      // (No hedge round an arena: the user's 36th list, 1h.14, "remove the hedges around arena on village settlements";
      // its trees, path and fountain stay.)
      this.hedged = this.walled && !"arena".equals(plot.landmark());
      // The pair framing the great door (G-4): three blocks out from it, two and a half either side of the path.
      int main = hot ? PALM : CHERRY;
      if (this.door != null) {
         double len = Fast.hypot(this.gate[0] - this.door[0], this.gate[1] - this.door[1]);
         if (len >= 6.0) {
            double ux = (this.gate[0] - this.door[0]) / len;
            double uz = (this.gate[1] - this.door[1]) / len;
            for (int s = -1; s <= 1; s += 2) {
               double tx = this.door[0] + ux * 3.5 - uz * 3.0 * s;
               double tz = this.door[1] + uz * 3.5 + ux * 3.0 * s;
               this.tryTree((int)Math.floor(tx), (int)Math.floor(tz), main, 1.5);
            }
         }
      }

      // The yard's trees on a jittered grid (G-1; fewer in cities, G-6), every third an azalea (G-2) where not hot; none
      // in a formal garden (its parterre).
      double every = capital ? TREES_CAPITAL : TREES_CITY;
      int n = 0;
      for (double x = box[0] + every / 2.0; !this.formal && x < box[2]; x += every) {
         for (double z = box[1] + every / 2.0; z < box[3]; z += every) {
            int h = hash((int)Math.floor(x), (int)Math.floor(z));
            int tx = (int)Math.floor(x + (h % 3) - 1);
            int tz = (int)Math.floor(z + (h / 3 % 3) - 1);
            int species = hot ? PALM : n % 3 == 2 ? AZALEA : CHERRY;
            if (this.tryTree(tx, tz, species, 3.0)) {
               n++;
            }
         }
      }

      // The fountain (a pool in hot lands) in a walled yard: where it is farthest from the building, the lot's edge, the
      // path and the trees, at least four blocks from each.
      double[] best = null;
      double far = 4.0;
      double r = hot ? POOL_R : BASIN_R;
      if (this.walled) {
         for (int x = (int)Math.floor(box[0]); x <= (int)Math.ceil(box[2]); x++) {
            for (int z = (int)Math.floor(box[1]); z <= (int)Math.ceil(box[3]); z++) {
               double px = x + 0.5;
               double pz = z + 0.5;
               if (!this.inYard(px, pz)) {
                  continue;
               }

               if (this.byGate(px, pz, r)) {
                  continue;
               }

               double m = Math.min(Shapes.edge(px, pz, plot.outline()), fp == null ? 99.0 : Shapes.edge(px, pz, fp)) - r;
               m = Math.min(m, this.path(px, pz) - r - 1.0);
               for (Tree t : this.trees) {
                  m = Math.min(m, Fast.hypot(px - t.x() - 0.5, pz - t.z() - 0.5) - r - t.reach());
               }

               if (m >= far - r) {
                  far = m + r;
                  best = new double[]{px, pz};
               }
            }
         }
      }

      this.fountain = best;
      // The benches (G-5): along the path, every six blocks, sides in turn, a block out past the path's edge.
      if (this.door != null) {
         double len = Fast.hypot(this.gate[0] - this.door[0], this.gate[1] - this.door[1]);
         double ux = (this.gate[0] - this.door[0]) / len;
         double uz = (this.gate[1] - this.door[1]) / len;
         int side = 1;
         for (double t = 4.0; t <= len - 3.0; t += 6.0) {
            double bx = this.door[0] + ux * t - uz * 2.0 * side;
            double bz = this.door[1] + uz * t + ux * 2.0 * side;
            // (Its back away from the path: the side's own way out.)
            double ox = -uz * side;
            double oz = ux * side;
            int facing = Math.abs(ox) >= Math.abs(oz) ? (ox > 0 ? 1 : 3) : (oz > 0 ? 2 : 0);
            int x = (int)Math.floor(bx);
            int z = (int)Math.floor(bz);
            if (this.inYard(x + 0.5, z + 0.5) && this.path(x + 0.5, z + 0.5) > PATH_HALF && this.trunk(x, z) == null && !this.byGate(x + 0.5, z + 0.5, 0.0)) {
               this.benches.add(new int[]{x, z, facing});
            }

            side = -side;
         }
      }
   }

   static Garden of(CityPlan.Plot plot, String tier, Style.Climate climate, List<double[]> gates) {
      return new Garden(plot, "capital".equals(tier), climate == Style.Climate.HOT, climate == Style.Climate.COLD, gates);
   }

   /** Whether a plot gets a garden in a settlement of this tier. */
   static boolean wanted(CityPlan.Plot plot, String tier) {
      if (plot.landmark() == null || plot.footprint() == null) {
         return false;
      }

      boolean big = "capital".equals(tier) || "city".equals(tier);
      return GREAT.contains(plot.landmark()) && big || FORMAL.contains(plot.landmark()) && (big || "town".equals(tier));
   }

   /**
    * What block (x, z) of a parterre laid from (ox, oz) holds (BED, BOX, TOPIARY or PATH), or -1 where it has none: a bed's
    * where that bed fits (`beds`), a walk's where a bed beside it does.
    */
   static int parterre(int x, int z, int ox, int oz, Beds beds) {
      int u = Math.floorMod(x - ox, PARTERRE);
      int v = Math.floorMod(z - oz, PARTERRE);
      int cx = Math.floorDiv(x - ox, PARTERRE);
      int cz = Math.floorDiv(z - oz, PARTERRE);
      if (u >= WALK && v >= WALK) {
         if (!beds.fits(cx, cz)) {
            return -1;
         }

         int a = u - WALK;
         int b = v - WALK;
         int last = PARTERRE - WALK - 1;
         boolean ea = a == 0 || a == last;
         boolean eb = b == 0 || b == last;
         if (ea && eb) {
            return TOPIARY;
         }

         // (Flower beds and lawn beds by turns, the lawn's with a clipped bush at its middle.)
         boolean lawn = Math.floorMod(cx + cz, 2) == 1;
         boolean middle = a == last / 2 && b == last / 2;
         return ea || eb ? BOX : middle ? (lawn ? TOPIARY : BOX) : lawn ? YARD : BED;
      }

      for (int i = u < WALK ? cx - 1 : cx; i <= cx; i++) {
         for (int j = v < WALK ? cz - 1 : cz; j <= cz; j++) {
            if (beds.fits(i, j)) {
               return PATH;
            }
         }
      }

      return -1;
   }

   /** Whether every block of the bed of parterre cell (cx, cz) laid from (ox, oz) is on `ground`. */
   static boolean bedOn(int cx, int cz, int ox, int oz, Ground ground) {
      int x0 = ox + cx * PARTERRE + WALK;
      int z0 = oz + cz * PARTERRE + WALK;
      for (int x = x0; x < x0 + PARTERRE - WALK; x++) {
         for (int z = z0; z < z0 + PARTERRE - WALK; z++) {
            if (!ground.at(x, z)) {
               return false;
            }
         }
      }

      return true;
   }

   /** A footprint's box where it is one on the world's axes (its corners on whole blocks), else null. */
   static double[] axisBox(List<double[]> fp) {
      if (fp == null || fp.size() != 4) {
         return null;
      }

      double[] b = Shapes.box(fp);
      for (double[] q : fp) {
         boolean onX = Math.abs(q[0] - b[0]) < 0.01 || Math.abs(q[0] - b[2]) < 0.01;
         boolean onZ = Math.abs(q[1] - b[1]) < 0.01 || Math.abs(q[1] - b[3]) < 0.01;
         if (!onX || !onZ) {
            return null;
         }
      }

      return b;
   }

   /** Whether a parterre's bed fits at a cell. */
   interface Beds {
      boolean fits(int cx, int cz);
   }

   /** Whether a block can hold a parterre. */
   interface Ground {
      boolean at(int x, int z);
   }

   /** Whether this formal garden's parterre bed of cell (cx, cz) fits (cached: chunks ask again and again). */
   private boolean bedFits(int cx, int cz) {
      return this.beds.computeIfAbsent(((long)cx << 32) ^ (cz & 0xffffffffL), k -> bedOn(cx, cz, this.pox, this.poz, this::parterreGround));
   }

   /**
    * Whether yard block (x, z) can hold this formal garden's parterre: in the yard, clear of its edges, the building, the
    * path, the gate, the fountain and the trees.
    */
   private boolean parterreGround(int x, int z) {
      double px = x + 0.5;
      double pz = z + 0.5;
      if (!this.inYard(px, pz) || Shapes.edge(px, pz, this.plot.outline()) < 2.0 || this.plot.footprint() != null && Shapes.edge(px, pz, this.plot.footprint()) < 4.0
         || this.path(px, pz) <= BED_OUT + 1.0 || this.byGate(px, pz, 1.0)) {
         return false;
      }

      for (List<double[]> shed : this.plot.sheds()) {
         if (Shapes.edge(px, pz, shed) < 1.5) {
            return false;
         }
      }

      if (this.fountain != null && Fast.hypot(px - this.fountain[0], pz - this.fountain[1]) <= (this.hot ? POOL_R : BASIN_R) + 2.0) {
         return false;
      }

      for (Tree t : this.trees) {
         if (Math.abs(t.x() - x) <= t.reach() + 1 && Math.abs(t.z() - z) <= t.reach() + 1) {
            return false;
         }
      }

      return true;
   }

   /** A yard's point: in the lot, off the building and its sheds. */
   boolean inYard(double px, double pz) {
      if (!Shapes.inside(this.plot.outline(), px, pz) || this.plot.footprint() != null && Shapes.inside(this.plot.footprint(), px, pz)) {
         return false;
      }

      for (List<double[]> shed : this.plot.sheds()) {
         if (Shapes.inside(shed, px, pz)) {
            return false;
         }
      }

      return true;
   }

   /** The distance from the path's line (from the gate to the door), or a long way where there is none. */
   double path(double px, double pz) {
      return this.door == null ? 99.0 : Shapes.polyline(px, pz, List.of(this.gate, this.door));
   }

   /** What a street block off every lot holds: a castle forecourt's avenue on a square or the street ground (1e.5), else YARD. */
   int streetRole(int x, int z) {
      return this.court == null ? YARD : this.court.squareRole(x, z);
   }

   /** What a yard block holds (see YARD and on). */
   int role(int x, int z) {
      if (this.court != null) {
         return this.court.role(x, z);
      }

      double px = x + 0.5;
      double pz = z + 0.5;
      if (this.fountain != null) {
         double f = Fast.hypot(px - this.fountain[0], pz - this.fountain[1]);
         double r = this.hot ? POOL_R : BASIN_R;
         if (!this.hot && f < 0.6) {
            return SPOUT;
         }

         if (f <= r) {
            return BASIN;
         }

         if (f <= r + 1.0) {
            return RIM;
         }
      }

      double d = this.path(px, pz);
      if (d <= PATH_HALF) {
         return PATH;
      }

      if (this.byGate(px, pz, 0.0)) {
         return YARD;
      }

      if (this.hedged && Shapes.edge(px, pz, this.plot.outline()) < 1.0 && (this.gate == null || Fast.hypot(px - this.gate[0], pz - this.gate[1]) > 2.5)) {
         return HEDGE;
      }

      if (d > BED_OUT + 0.5) {
         int grave = this.grave(x, z, px, pz);
         if (grave != YARD) {
            return grave;
         }
      }

      if (this.formal && d > BED_OUT && this.parterreGround(x, z)) {
         int pr = parterre(x, z, this.pox, this.poz, this::bedFits);
         if (pr >= 0) {
            return pr;
         }
      }

      if (this.formal) {
         int border = this.border(x, z);
         if (border == BOX) {
            // (No hedge block standing alone where a gap, the path or the lot's edge cuts it beside it.)
            boolean joined = false;
            for (int[] o : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
               joined |= this.border(x + o[0], z + o[1]) == BOX;
            }

            border = joined ? BOX : YARD;
         }

         if (border != YARD) {
            return border;
         }
      }

      return d <= BED_OUT ? BED : YARD;
   }

   /** A formal garden's border round its building (BORDER_GAP): BED, BOX or YARD. */
   private int border(int x, int z) {
      double[] fb = this.square;
      double px = x + 0.5;
      double pz = z + 0.5;
      if (fb == null || !this.inYard(px, pz) || this.path(px, pz) <= PATH_HALF + 0.5 || this.trunk(x, z) != null || this.byGate(px, pz, 0.0)
         || Shapes.edge(px, pz, this.plot.outline()) < 1.0
         || this.fountain != null && Fast.hypot(px - this.fountain[0], pz - this.fountain[1]) <= (this.hot ? POOL_R : BASIN_R) + 1.5) {
         return YARD;
      }

      // (How far out past the building's box, square: so the hedge runs straight and turns its corners side to side.)
      int ox = x < fb[0] ? (int)Math.floor(fb[0]) - x : x >= fb[2] ? x - (int)Math.ceil(fb[2]) + 1 : 0;
      int oz = z < fb[1] ? (int)Math.floor(fb[1]) - z : z >= fb[3] ? z - (int)Math.ceil(fb[3]) + 1 : 0;
      int out = Math.max(ox, oz);
      if (out == 1 || out == 2) {
         return BED;
      }

      if (out != 3) {
         return YARD;
      }

      boolean corner = ox == 3 && oz == 3;
      int along = ox == 3 ? z - this.poz : x - this.pox;
      return !corner && Math.floorMod(along, BORDER_GAP) < 2 ? YARD : BOX;
   }

   /**
    * A cathedral's churchyard (the user's 0t.32, 2026-10-16: "graveyards near the church, chapel or cathedral"; a
    * cathedral's lot is its whole block, so its graves lie in its own grounds): headstones in rows (the churchyards'
    * spacing, Graveyard) on the side of the yard away from its gate, three blocks or more from its walls, clear of the
    * lot's edge, the paths, the beds and the trees.
    */
   private int grave(int x, int z, double px, double pz) {
      if (!"cathedral".equals(this.plot.landmark()) || this.plot.footprint() == null || Math.floorMod(x, Graveyard.ROW) != 0 || !this.graveGround(x, z)) {
         return YARD;
      }

      // (Its headstone, the name board on its face, then its slab, as in the churchyards: Graveyard.)
      int f = Math.floorMod(z, Graveyard.FILE);
      return f == 0 ? GRAVE : f == 1 && this.graveGround(x, z - 1) ? GRAVE_BOARD : f == 2 && this.graveGround(x, z - 1) && this.graveGround(x, z - 2) ? GRAVE_SLAB : YARD;
   }

   /** Whether block x, z is churchyard ground: behind the cathedral, clear of it, the lot's edge, the path, the beds and the trees. */
   private boolean graveGround(int x, int z) {
      double px = x + 0.5;
      double pz = z + 0.5;
      double[] c = Shapes.centre(this.plot.footprint());
      boolean back = this.gate != null ? (px - c[0]) * (this.gate[0] - c[0]) + (pz - c[1]) * (this.gate[1] - c[1]) < 0 : pz > c[1];
      return back && Shapes.edge(px, pz, this.plot.footprint()) >= 3.0 && Shapes.edge(px, pz, this.plot.outline()) >= 2.0 && this.trunk(x, z) == null
         && this.path(px, pz) > BED_OUT + 0.5 && this.inYard(px, pz) && !this.byGate(px, pz, 0.0);
   }

   /** Whether a point is within GATE_CLEAR (and `more`) of a wall's gate. */
   private boolean byGate(double px, double pz, double more) {
      for (double[] q : this.gates) {
         if (Fast.hypot(px - q[0], pz - q[1]) <= GATE_CLEAR + more) {
            return true;
         }
      }

      return false;
   }

   /** The tree whose trunk stands on block x, z, or null. */
   Tree trunk(int x, int z) {
      for (Tree t : this.trees) {
         if (t.x() == x && t.z() == z) {
            return t;
         }
      }

      return null;
   }

   /**
    * A tree where it has room: in the yard, its crown clear of the building, the lot's edge, the path and the others (at
    * the nearest spot kept in from its chunk's sides, `inChunk`).
    */
   private boolean tryTree(int x0, int z0, int species, double gap) {
      int[] at = inChunk(x0, z0, species);
      int x = at[0];
      int z = at[1];
      double px = x + 0.5;
      double pz = z + 0.5;
      int reach = species == PALM ? 3 : 2;
      if (!this.inYard(px, pz) || Shapes.edge(px, pz, this.plot.outline()) < reach + 1.0
         || this.plot.footprint() != null && Shapes.edge(px, pz, this.plot.footprint()) < reach + 1.5 || this.path(px, pz) < reach + 1.0
         || this.byGate(px, pz, reach)) {
         return false;
      }

      for (List<double[]> shed : this.plot.sheds()) {
         if (Shapes.edge(px, pz, shed) < reach + 1.0) {
            return false;
         }
      }

      for (Tree t : this.trees) {
         if (Fast.hypot(t.x() - x, t.z() - z) < reach + t.reach() + gap) {
            return false;
         }
      }

      int h = hash(x, z);
      this.trees.add(new Tree(x, z, species, species == PALM ? 5 + h % 2 : 4 + h % 2));
      return true;
   }

   /** The footprint's nearest point to x, z (on its edges), or null without one. */
   private static double[] nearest(List<double[]> fp, double x, double z) {
      if (fp == null || fp.size() < 2) {
         return null;
      }

      double[] best = null;
      double near = Double.MAX_VALUE;
      for (int i = 0; i < fp.size(); i++) {
         double[] a = fp.get(i);
         double[] b = fp.get((i + 1) % fp.size());
         double vx = b[0] - a[0];
         double vz = b[1] - a[1];
         double len2 = vx * vx + vz * vz;
         double t = len2 == 0.0 ? 0.0 : Math.max(0.0, Math.min(1.0, ((x - a[0]) * vx + (z - a[1]) * vz) / len2));
         double qx = a[0] + vx * t;
         double qz = a[1] + vz * t;
         double dd = Fast.hypot(x - qx, z - qz);
         if (dd < near) {
            near = dd;
            best = new double[]{qx, qz};
         }
      }

      return best;
   }

   static int hash(int x, int z) {
      return Math.floorMod((int)((x * 734287L ^ z * 912367L) >>> 3), 1 << 20);
   }
}
