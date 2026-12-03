/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 * Follows its groundAt and banks from TongDaWay (hello_luckyhuang, GPL-3.0, https://github.com/Hello-LuckyHuang/TongDaWayMod), modified for Settlements 2 in 2026.
 */
package com.settlements2.core.road;

import com.settlements2.core.Fast;
import com.settlements2.core.world.Style;
import java.util.ArrayList;
import java.util.List;

/**
 * Roads step 5 (docs/ROADS.md §6, §11.4): what the roads build in one chunk, worked out from the lines and the chunk's
 * own columns only (never a neighbour's): for each column a road, its verge or its bank touches, the new ground and its
 * top. Everything is a pure function of the world position (the surface mix, the edge, the wear), so two chunks meet
 * with no seam whichever is made first, and nothing is built outside the chunk.
 *
 * Per column, after the class's paved width (§4's table, RoadClass.width): the paving, by class (R8: royal stone bricks,
 * trade gravel and cobble, lanes dirt, tracks two ruts) and the column's climate, worn toward moss and dirt far from the
 * towns; a verge at the road's level; then a bank sloping 1 in 1 back to the land (in place of TongDaWay's upright
 * curtains), and where the land falls or rises more than KERB_STEP beside the road a low retaining wall in the road's
 * stone (the user's RD-1 pick: "stone kerbs and low retaining walls where the road runs along a slope"). Half steps are
 * slabs of the paving's stone; earth roads round them down. Bridges (Profile.bridged) are BridgeChunk's (step 6c).
 */
public final class RoadChunk {
   /** A column's top (the Roads mod sets the vanilla block of the same name; LAND keeps the land's own top). */
   public enum Top {
      STONE_BRICKS(true),
      MOSSY_STONE_BRICKS(true),
      CRACKED_STONE_BRICKS(false),
      COBBLESTONE(true),
      MOSSY_COBBLESTONE(true),
      ANDESITE(true),
      GRAVEL(false),
      COARSE_DIRT(false),
      DIRT_PATH(false),
      PACKED_MUD(false),
      SANDSTONE(true),
      SMOOTH_SANDSTONE(true),
      CUT_SANDSTONE(true),
      /** A hot land's royal and trade roads' sides (1m.65). */
      BIRCH_PLANKS(true),
      GRASS_BLOCK(false),
      /** The land's own top (grass, sand, snowy grass...), on the land's own soil. */
      LAND(false);

      /** Whether it has a slab of its own for a half step. */
      public final boolean slabbed;

      Top(boolean slabbed) {
         this.slabbed = slabbed;
      }
   }

   /** What a column is to the road. */
   public static final int PAVED = 0;
   public static final int VERGE = 1;
   public static final int BANK = 2;
   public static final int KERB = 3;
   /** A step this high or more between the road's edge and the land beside it gets a retaining wall, not a bank. */
   static final int KERB_STEP = 4;
   /** A road is worn (more moss, more dirt) from this many blocks along it from either end (the towns, the junctions). */
   static final int WEAR_BLOCKS = 600;

   /**
    * A column's new ground: its top block at y, of `top` (a slab of it at y + 1 when `slab`); the blocks from `from` up to
    * y - 1 of `fill` (none when from >= y); air from above the top (or its slab) up to `clear` (none when clear is not
    * above them). `kind` PAVED, VERGE, BANK or KERB; `cls` its road's.
    */
   public record Column(int x, int z, int y, Top top, boolean slab, Top fill, int from, int clear, int kind, RoadClass cls, boolean retop) {
      public Column(int x, int z, int y, Top top, boolean slab, Top fill, int from, int clear, int kind, RoadClass cls) {
         this(x, z, y, top, slab, fill, from, clear, kind, cls, false);
      }

      /**
       * Whether the world's snow is kept off this column (the 39th list's 1k.11, the user, 2026-11-14: "there shouldnt be
       * any snow layer on top of roads and settlements paths"): a road's own paved width, not its verges or banks, and
       * not where its top is the land's own (a track's grass between the ruts).
       */
      public boolean snowFree() {
         return this.kind == PAVED && this.top != Top.LAND;
      }
   }

   /**
    * What a settlement's ground is at a column (for a gate stretch, GateStretch, 1h.37): FREE (none, or left as it lies),
    * SETTLED (its eased ground and fields), STREET (its streets and the free ground round its lots) or KEPT (its lots and
    * water). A gate stretch only re-tops SETTLED and STREET columns (`retop`: its paving set on the town's own top where
    * that is earth, sand or grass, nothing filled, cut or cleared but plants and snow), and leaves KEPT ones.
    */
   public interface Town {
      int at(int x, int z);
   }

   public static final int FREE = 0;
   public static final int SETTLED = 1;
   public static final int STREET = 2;
   public static final int KEPT = 3;

   /** The chunk's own land: its top solid block and whether water stands over it (the chunk's own columns only). */
   public interface Land {
      int ground(int x, int z);

      boolean water(int x, int z);
   }

   /** Where the roads give way: a settlement's streets, lots, walls and water (its fields and its blended land they cross). */
   public interface Owner {
      boolean owns(int x, int z);
   }

   /** Each column's climate (the three of Style.Climate, by the biome there). */
   public interface Climates {
      Style.Climate at(int x, int z);
   }

   private RoadChunk() {
   }

   /** The verge each side, by class. */
   static int verge(RoadClass cls) {
      // (A lane's and a track's 5 are all its width, coarse dirt at the sides: no verge, 1k.18.)
      return cls == RoadClass.ROYAL ? 2 : cls == RoadClass.TRADE ? 1 : 0;
   }

   /** Half the paved width (the world's setting, 1h.10). */
   static double half(RoadClass cls) {
      return RoadOptions.world().width(cls) / 2.0;
   }

   /** How high above the road the land is cleared (trees' branches, overhangs). */
   static int headroom(RoadClass cls) {
      return cls == RoadClass.ROYAL ? 6 : 4;
   }

   /** How far from a road's centre line anything of it reaches: its paving, verge and the widest bank (a causeway's). */
   public static double reach(RoadClass cls) {
      return half(cls) + verge(cls) + Math.max(cls.maxCutFill, CAUSEWAY) + 1.0;
   }

   /**
    * A causeway's banks reach this far past the verge (a road raised over land falling away on both sides: 1m.8, the user,
    * 2026-11-19, "wierd transittion between 2 roads"; a royal road down from a town on a hill stood on 14 blocks of fill
    * between sheer stone faces). Other banks stop at the class's cut and fill, as before.
    */
   static final int CAUSEWAY = 16;

   /**
    * How far from a road's centre line the world's trees are kept off (the paving, the verge and a block): a royal road's
    * ROYAL_CLEAR and a trade road's TRADE_CLEAR clear of trees past their verges, leaves and all (a tree's trunk CANOPY
    * further; the 39th list's 1k.1, the user, 2026-11-14: "clear trees 2 blocks around for trade and 4 blocks around for
    * royal roads").
    */
   public static double treeless(RoadClass cls) {
      double clear = cls == RoadClass.ROYAL ? ROYAL_CLEAR + CANOPY : cls == RoadClass.TRADE ? TRADE_CLEAR + CANOPY : 2.0;
      return half(cls) + verge(cls) + clear;
   }

   /** Blocks clear of trees past a royal road's verges, and a trade road's (1k.1). */
   static final double ROYAL_CLEAR = 4.0;
   static final double TRADE_CLEAR = 2.0;
   /** How far a common tree's leaves reach out from its trunk's middle (an oak's, a birch's, a spruce's: 2 and a half). */
   static final double CANOPY = 2.5;

   /** The lines that come within reach of a box (a chunk, or a feature's place). */
   public static List<RoadLine> near(List<RoadLine> lines, double minX, double minZ, double maxX, double maxZ) {
      List<RoadLine> out = new ArrayList<>();
      for (RoadLine l : lines) {
         if (!l.segments(minX, minZ, maxX, maxZ, reach(l.cls)).isEmpty() || l.size() == 1) {
            out.add(l);
         }
      }

      return out;
   }

   /**
    * Whether a feature placed at x, z is kept off the roads: a tree within treeless() of a line; a plant, lake, rock or
    * spring on the paving or the verge (a block's margin). By a bridge only the trees (step 6c: the land under its arches
    * is left as it is).
    */
   public static boolean keeps(List<RoadLine> lines, double x, double z, boolean tree) {
      for (RoadLine l : lines) {
         double[] n = l.nearest(x, z, tree ? treeless(l.cls) : half(l.cls) + verge(l.cls) + 1.0);
         if (n != null && (tree || !Profile.bridged(l.flag[(int)n[1]]))) {
            return true;
         }
      }

      return false;
   }

   /** The chunk's columns the roads touch. */
   public static List<Column> chunk(List<RoadLine> lines, int cx, int cz, Land land, Owner owner, Climates climates,
      com.settlements2.core.terrain.TerrainSource terrain) {
      return chunk(lines, cx, cz, land, owner, null, climates, terrain);
   }

   /** As above, the gate stretches re-topping the towns' ground by `town` (null: no town's ground known, none re-topped). */
   public static List<Column> chunk(List<RoadLine> lines, int cx, int cz, Land land, Owner owner, Town town, Climates climates,
      com.settlements2.core.terrain.TerrainSource terrain) {
      return chunk(lines, cx, cz, land, owner, town, owner, climates, terrain);
   }

   /**
    * As above, `anywhere` the settlements' ground anywhere in the world (not only round the chunk): the worn funnels
    * find where a road runs into a settlement by walking its line from its end (null: none).
    */
   public static List<Column> chunk(List<RoadLine> lines, int cx, int cz, Land land, Owner owner, Town town, Owner anywhere, Climates climates,
      com.settlements2.core.terrain.TerrainSource terrain) {
      return chunk(lines, cx, cz, land, owner, town, anywhere, List.of(), climates, terrain);
   }

   /** As above, `ways` the settlements' own ways round the chunk (streets, lanes, roads): a worn fan where one meets a road. */
   public static List<Column> chunk(List<RoadLine> lines, int cx, int cz, Land land, Owner owner, Town town, Owner anywhere,
      List<List<double[]>> ways, Climates climates, com.settlements2.core.terrain.TerrainSource terrain) {
      List<Column> out = new ArrayList<>();
      int x0 = cx * 16;
      int z0 = cz * 16;
      List<RoadLine> here = near(lines, x0, z0, x0 + 15, z0 + 15);
      if (here.isEmpty()) {
         return out;
      }

      List<RoadLine> gates = new ArrayList<>(0);
      List<RoadLine> trunks = new ArrayList<>(here.size());
      for (RoadLine l : here) {
         (l.gate ? gates : trunks).add(l);
      }

      // (Which columns the settlements keep, the chunk's and BAND_REACH round it: the band reads across the chunk's edge.)
      int span = 16 + 2 * BAND_REACH;
      boolean[] own = new boolean[span * span];
      if (owner != null) {
         for (int i = 0; i < span; i++) {
            for (int j = 0; j < span; j++) {
               own[i * span + j] = owner.owns(x0 - BAND_REACH + i, z0 - BAND_REACH + j);
            }
         }
      }

      List<Funnel> funnels = anywhere == null || town == null ? List.of() : funnels(lines, x0, z0, anywhere);
      List<Funnel> fans = town == null ? List.of() : fans(lines, ways, x0, z0);
      for (int x = x0; x < x0 + 16; x++) {
         for (int z = z0; z < z0 + 16; z++) {
            int t = town == null ? FREE : town.at(x, z);
            int at = (x - x0 + BAND_REACH) * span + z - z0 + BAND_REACH;
            Funnel f = funnels.isEmpty() || t == KEPT ? null : funnel(funnels, x, z);
            f = f == null && !fans.isEmpty() && t != KEPT ? fan(fans, x, z) : f;
            if (own[at]) {
               // (A town's street: a worn funnel's ground, else only a gate stretch, re-topping it; its lots and water never.)
               Column c = null;
               if (t == STREET && !fans.isEmpty()) {
                  // (LIST-38 1j.21: a side way's last cells step to the road's height, a block at a time.)
                  Funnel m = fan(fans, x, z, true);
                  c = m == null ? null : mouth(m, x, z, land, null);
               }

               c = c == null && t == STREET && f != null ? worn(f, x, z, land, null) : c;

               c = c == null && t == STREET && !gates.isEmpty() ? column(gates, x, z, land, climates, terrain, true) : c;
               if (c == null && t == STREET && !trunks.isEmpty()) {
                  c = townBand(trunks, x, z, land, climates, terrain, seam(own, span, x - x0 + BAND_REACH, z - z0 + BAND_REACH, false));
               }

               if (c != null) {
                  out.add(c);
               }

               continue;
            }

            Column c = column(here, x, z, land, climates, terrain, t != FREE);
            if (c != null && (c.kind() == KERB || c.kind() == BANK) && !fans.isEmpty() && t != KEPT) {
               // (LIST-38 1j.21, the user: "road side inns are not connecting to the road very well": no retaining wall or bank
               // across a side way's mouth, the ground there at the road's height.)
               Funnel m = fan(fans, x, z, true);
               Column flush = m == null ? null : mouth(m, x, z, land, c);
               c = flush != null ? flush : c;
               f = null;
            }

            if (f != null && (c == null || !c.retop())) {
               // (In a worn funnel: the road's own column worn on top, or the land past the road's end re-topped.)
               c = worn(f, x, z, land, c);
            } else if (c != null && owner != null) {
               c = roadBand(c, seam(own, span, x - x0 + BAND_REACH, z - z0 + BAND_REACH, true));
            }

            if (c != null) {
               out.add(c);
            }
         }
      }

      return out;
   }

   /**
    * The worn apron where a road runs into a settlement's ground (1h.32's apron, the mock-ups' row 1): at the seam, the
    * point (sx, sz) of its line where it enters that ground, (ux, uz) the way in; its class and its height there (`back`
    * FUNNEL_OUT; a side way's fan, its length back up the way).
    */
   record Funnel(double sx, double sz, double ux, double uz, RoadClass cls, double y, double back, boolean side) {
   }

   /**
    * A funnel runs from FUNNEL_OUT before the seam to FUNNEL_IN into the settlement, the road's full width (paving and
    * verge) narrowing to the settlement's path's (PATH_HALF either side); its middle the settlement's own path from
    * PATH_KEEP in; worn gravel, coarse dirt and path, WORN in a hundred of its columns.
    */
   static final double FUNNEL_OUT = 2.0;
   static final double FUNNEL_IN = 9.0;
   static final double PATH_HALF = 2.0;
   static final double PATH_KEEP = 3.0;
   static final int WORN = 85;
   /** A road's line is walked this many points in from its end, looking for where it leaves the settlement's ground. */
   static final int FUNNEL_WALK = 48;

   /**
    * The funnels that may reach the chunk at (x0, z0): at each end of a road (not a gate stretch, nor a road's end going
    * on as one) on a settlement's ground, where its line leaves that ground walking out from the end.
    */
   static List<Funnel> funnels(List<RoadLine> lines, int x0, int z0, Owner anywhere) {
      List<Funnel> out = new ArrayList<>(0);
      double far = FUNNEL_WALK + FUNNEL_IN + 8.0;
      for (RoadLine l : lines) {
         int n = l.size();
         if (l.gate || n < 2) {
            continue;
         }

         for (int e : new int[]{0, n - 1}) {
            double ex = l.x[e];
            double ez = l.z[e];
            if (ex < x0 - far || ex > x0 + 16 + far || ez < z0 - far || ez > z0 + 16 + far || joinsGate(lines, ex, ez)
               || !anywhere.owns((int)Math.floor(ex), (int)Math.floor(ez))) {
               continue;
            }

            int step = e == 0 ? 1 : -1;
            int k = e;
            int walked = 0;
            while (k + step >= 0 && k + step < n && walked < FUNNEL_WALK && anywhere.owns((int)Math.floor(l.x[k + step]), (int)Math.floor(l.z[k + step]))) {
               k += step;
               walked++;
            }

            if (k + step < 0 || k + step >= n || walked >= FUNNEL_WALK) {
               continue; // (wholly on the settlement's ground, or deep in it)
            }

            int o = k + step;
            double ux = l.x[k] - l.x[o];
            double uz = l.z[k] - l.z[o];
            double d = Fast.hypot(ux, uz);
            if (d < 1e-9) {
               continue;
            }

            double sx = (l.x[k] + l.x[o]) / 2.0;
            double sz = (l.z[k] + l.z[o]) / 2.0;
            double r = FUNNEL_IN + half(l.cls) + verge(l.cls) + 2.0;
            if (sx >= x0 - r && sx <= x0 + 16 + r && sz >= z0 - r && sz <= z0 + 16 + r) {
               out.add(new Funnel(sx, sz, ux / d, uz / d, l.cls, l.y[o], FUNNEL_OUT, false));
            }
         }
      }

      return out;
   }

   /**
    * The worn fan where a settlement's own way meets a road from the side (1h.32's apron, the mock-ups' row 2): at A,
    * the paving's edge where the way (on along its last way, (ux, uz), where it ends short of the road) meets it; it
    * runs back up the way to FAN_BACK past its last point off the paving, PATH_HALF / 2 either side, widening by
    * FAN_WIDEN a block over the last FAN_BACK to A. A Funnel (sx, sz = A, back its length) for worn(); its y the
    * road's height by the way's end.
    */
   static final double FAN_BACK = 3.0;
   static final double FAN_WIDEN = 0.5;
   /** A side way's mouth: this many blocks either side of its line, where the road's kerb and bank give way to it (1j.21). */
   static final double MOUTH_HALF = 3.0;
   /** A way's end this far from a road's paving (beyond its verge) joins it. */
   static final double FAN_NEAR = 3.0;

   /**
    * The fans that may reach the chunk at (x0, z0): each end of a way within FAN_NEAR past a road's verge of that road's
    * middle (a road's own end is its funnel's, a gate stretch's whole length is middle): back along the way from its
    * end, the first point off the paving.
    */
   static List<Funnel> fans(List<RoadLine> lines, List<List<double[]>> ways, int x0, int z0) {
      List<Funnel> out = new ArrayList<>(0);
      double far = 24.0;
      for (List<double[]> way : ways) {
         if (way.size() < 2) {
            continue;
         }

         for (int e : new int[]{0, way.size() - 1}) {
            double[] end = way.get(e);
            if (end[0] < x0 - far || end[0] > x0 + 16 + far || end[1] < z0 - far || end[1] > z0 + 16 + far) {
               continue;
            }

            RoadLine road = null;
            double[] near = null;
            for (RoadLine l : lines) {
               double[] n = l.nearest(end[0], end[1], half(l.cls) + verge(l.cls) + FAN_NEAR);
               int k = n == null ? -1 : (int)n[1];
               if (n != null && (l.gate || k > 2 && k < l.size() - 3) && (near == null || n[0] < near[0])) {
                  road = l;
                  near = n;
               }
            }

            if (road == null) {
               continue;
            }

            // Back along the way from its end, half a block a step, to its first point off the paving.
            int step = e == 0 ? 1 : -1;
            double[] a = null;
            double[] toward = null;
            double walked = 0.0;
            for (int i = e; i + step >= 0 && i + step < way.size() && a == null && walked < 24.0; i += step) {
               double[] p = way.get(i);
               double[] q = way.get(i + step);
               double len = Fast.hypot(q[0] - p[0], q[1] - p[1]);
               for (double t = 0.0; t < len && a == null; t += 0.5) {
                  double px = p[0] + (q[0] - p[0]) * t / Math.max(len, 1e-9);
                  double pz = p[1] + (q[1] - p[1]) * t / Math.max(len, 1e-9);
                  if (road.nearest(px, pz, half(road.cls)) == null) {
                     a = new double[]{px, pz};
                     toward = new double[]{(p[0] - q[0]) / Math.max(len, 1e-9), (p[1] - q[1]) / Math.max(len, 1e-9)};
                  }
               }

               walked += len;
            }

            if (a == null || Fast.hypot(toward[0], toward[1]) < 0.5) {
               continue;
            }

            // (On from there to the paving's edge: a way ending short of the road is joined to it.)
            double gap = 0.0;
            while (gap < verge(road.cls) + FAN_NEAR + 1.0 && road.nearest(a[0] + toward[0] * (gap + 0.5), a[1] + toward[1] * (gap + 0.5), half(road.cls)) == null) {
               gap += 0.5;
            }

            out.add(new Funnel(a[0] + toward[0] * gap, a[1] + toward[1] * gap, toward[0], toward[1], road.cls, near[2], FAN_BACK + gap, true));
         }
      }

      return out;
   }

   /** The fan a column lies in (worn there), or null. */
   static Funnel fan(List<Funnel> fans, int x, int z) {
      return fan(fans, x, z, false);
   }

   /**
    * The fan's mouth a column lies in (LIST-38 1j.21): as fan, but MOUTH_HALF either side (a lane's width) and not only the
    * worn columns of it, `all`.
    */
   static Funnel fan(List<Funnel> fans, int x, int z, boolean all) {
      for (Funnel f : fans) {
         double px = x + 0.5 - f.sx();
         double pz = z + 0.5 - f.sz();
         double t = px * f.ux() + pz * f.uz();
         if (t < -f.back() || t > 0.5) {
            continue;
         }

         // (The path's width up the way, widening over the last FAN_BACK to the road.)
         double a = Math.abs(px * f.uz() - pz * f.ux());
         if (all ? a <= MOUTH_HALF : a <= PATH_HALF / 2.0 + Math.max(0.0, t + FAN_BACK) * FAN_WIDEN && hash(x, z, 13) % 100 < WORN) {
            return f;
         }
      }

      return null;
   }

   /** Whether a gate stretch starts at a road's end (the road goes on as it, GateStretch: no funnel there). */
   private static boolean joinsGate(List<RoadLine> lines, double x, double z) {
      for (RoadLine g : lines) {
         if (g.gate && Fast.hypot(g.x[0] - x, g.z[0] - z) < 1.0) {
            return true;
         }
      }

      return false;
   }

   /** The funnel a column lies in (worn there), or null. */
   static Funnel funnel(List<Funnel> funnels, int x, int z) {
      for (Funnel f : funnels) {
         double px = x + 0.5 - f.sx();
         double pz = z + 0.5 - f.sz();
         double t = px * f.ux() + pz * f.uz();
         if (t < -FUNNEL_OUT || t >= FUNNEL_IN) {
            continue;
         }

         double a = Math.abs(px * f.uz() - pz * f.ux());
         double edge = half(f.cls()) + verge(f.cls());
         double reach = PATH_HALF + (edge - PATH_HALF) * (1.0 - Math.max(t, 0.0) / FUNNEL_IN);
         if (a > reach || a <= PATH_HALF && t >= PATH_KEEP) {
            continue;
         }

         if (hash(x, z, 13) % 100 < WORN) {
            return f;
         }
      }

      return null;
   }

   /** Worn ground: gravel, coarse dirt and path (the mock-ups' apron). */
   static Top worn(int x, int z) {
      int r = hash(x, z, 9) % 100;
      // (LIST-38 1j.5, the user, 2026-11-14: "dont use gravel in roads": coarse dirt and path only.)
      return r < 50 ? Top.COARSE_DIRT : Top.DIRT_PATH;
   }

   /**
    * Worn ground where a way meets a road of `cls`: on a royal or a trade road dirt path only (the 39th list's 1k.12, the
    * user, 2026-11-14: "there shouldnt be any coarse dirt for royal and trade roads"), else worn(x, z).
    */
   static Top worn(RoadClass cls, int x, int z) {
      return cls == RoadClass.ROYAL || cls == RoadClass.TRADE ? Top.DIRT_PATH : worn(x, z);
   }

   /**
    * A funnel's column: the road's own column (`road`, not null) with a worn top, its height kept; else the ground's own
    * top re-topped worn where it is within a block of the road's height at the seam (null where not).
    */
   static Column worn(Funnel f, int x, int z, Land land, Column road) {
      Top top = worn(f.cls(), x, z);
      if (road != null) {
         if (road.kind() != PAVED && road.kind() != VERGE) {
            return road; // (a bank or a retaining wall keeps its own)
         }

         return new Column(x, z, road.y(), top, false, road.fill(), road.from(), road.clear(), road.kind(), road.cls(), false);
      }

      int ground = land.ground(x, z);
      return Math.abs(ground - Math.round(f.y())) <= 1 ? new Column(x, z, ground, top, false, Top.LAND, ground, ground, PAVED, f.cls(), true) : null;
   }

   /**
    * A side way's mouth column (LIST-38 1j.21): the ground at the road's height by the road's edge, and further up the way
    * (past the verge, 2 blocks per step) up to a block more each 2 blocks away, toward the land's own height (`ground`); a
    * worn top, fill under and clearing over it. A road's kerb or bank (`road`) there is always replaced, flush with the road;
    * a column of the way's own ground (`road` null) only where it would change, null where it already is at that height.
    */
   static Column mouth(Funnel f, int x, int z, Land land, Column road) {
      double px = x + 0.5 - f.sx();
      double pz = z + 0.5 - f.sz();
      double t = px * f.ux() + pz * f.uz();
      int ty = (int)Math.floor(Math.round(f.y() * 2.0) / 2.0);
      int allow = (int)Math.max(0.0, Math.floor((-t - 1.0) / 2.0));
      int ground = land.ground(x, z);
      int y = ty + Math.max(-allow, Math.min(allow, ground - ty));
      if (road == null && y == ground) {
         return null;
      }

      return new Column(x, z, y, worn(f.cls(), x, z), false, Top.LAND, Math.min(ground, y), Math.max(ground, y + headroom(f.cls())), PAVED, f.cls());
   }

   /**
    * The 36th list's 1h.32/1h.33/1h.38 (the user's pick "band + worn apron, but band 3 blocks of mixing",
    * docs/picks/list36-screenshots-2026-11-12.json, mock-ups docs/previews/road-blend/): where a road meets a
    * settlement's ground (RoadChunk.Owner) the hard line becomes a dithered band three columns wide, two into the road
    * (the land's own top coming in) and one into the town's street (the road's paving going on). A column's chance of
    * being the settlement's: (d + BAND_ROAD) / (BAND_ROAD + BAND_TOWN + 1), d its distance from the seam (columns'
    * middles, less half a block; into the town's ground positive).
    */
   static final double BAND_ROAD = 2.0;
   static final double BAND_TOWN = 1.0;
   /** How far round a column the seam is looked for (BAND_ROAD and a half, in whole blocks). */
   static final int BAND_REACH = 3;

   /** A column's chance of being the settlement's, by its distance from the seam (1 deep in its ground, 0 far out on the road). */
   static double settled(double d) {
      return Math.max(0.0, Math.min(1.0, (d + BAND_ROAD) / (BAND_ROAD + BAND_TOWN + 1.0)));
   }

   /**
    * The distance from column (i, j) of the grid `own` (span a side) to the nearest column on the other side of the seam
    * (owned: `fromRoad` true), less half a block; MAX_VALUE with none within BAND_REACH.
    */
   static double seam(boolean[] own, int span, int i, int j, boolean fromRoad) {
      double best = Double.MAX_VALUE;
      for (int a = Math.max(0, i - BAND_REACH); a <= Math.min(span - 1, i + BAND_REACH); a++) {
         for (int b = Math.max(0, j - BAND_REACH); b <= Math.min(span - 1, j + BAND_REACH); b++) {
            if (own[a * span + b] == fromRoad) {
               best = Math.min(best, Fast.hypot(a - i, b - j));
            }
         }
      }

      return best == Double.MAX_VALUE ? best : best - 0.5;
   }

   /** A road's column on the road's side of the band (d the distance to the seam): now and then the land's own top. */
   static Column roadBand(Column c, double d) {
      if (c.retop() || d >= BAND_ROAD || c.kind() != PAVED && c.kind() != VERGE || c.top() == Top.LAND) {
         return c;
      }

      if (hash(c.x(), c.z(), 17) % 1000 >= settled(-d) * 1000.0) {
         return c;
      }

      return new Column(c.x(), c.z(), c.y(), Top.LAND, false, c.fill(), c.from(), c.clear(), c.kind(), c.cls(), false);
   }

   /**
    * A town's street column on the town's side of the band (d the distance to the seam): now and then the road's paving
    * or verge re-topped onto it, where the road would pave it and the town's top is within a block of the road's level
    * (a terrace beside a step keeps its edge).
    */
   static Column townBand(List<RoadLine> trunks, int x, int z, Land land, Climates climates, com.settlements2.core.terrain.TerrainSource terrain, double d) {
      if (d >= BAND_TOWN || hash(x, z, 17) % 1000 < settled(d) * 1000.0) {
         return null;
      }

      Column r = column(trunks, x, z, land, climates, terrain, false);
      int ground = land.ground(x, z);
      if (r == null || r.kind() != PAVED && r.kind() != VERGE || r.top() == Top.LAND || Math.abs(ground - r.y()) > 1) {
         return null;
      }

      return new Column(x, z, ground, r.top(), false, Top.LAND, ground, ground, r.kind(), r.cls(), true);
   }

   static Column column(List<RoadLine> lines, int x, int z, Land land, Climates climates, com.settlements2.core.terrain.TerrainSource terrain) {
      return column(lines, x, z, land, climates, terrain, false);
   }

   /**
    * One column: the road's claim on it that ranks first (paving before verge before bank; the greater class; the nearer).
    * `settled`: on a town's ground, where a gate stretch only re-tops its paving (no verge or bank there).
    */
   static Column column(List<RoadLine> lines, int x, int z, Land land, Climates climates, com.settlements2.core.terrain.TerrainSource terrain,
      boolean settled) {
      double px = x + 0.5;
      double pz = z + 0.5;
      RoadLine best = null;
      double[] at = null;
      int rank = Integer.MAX_VALUE;
      for (RoadLine l : lines) {
         double[] n = l.nearest(px, pz, reach(l.cls));
         if (n == null || Profile.bridged(l.flag[(int)n[1]])) {
            continue;
         }

         double hw = half(l.cls) + edge(x, z);
         int kind = n[0] <= hw ? PAVED : n[0] <= hw + verge(l.cls) ? VERGE : BANK;
         // (Rank: kind first, then the greater class, then the nearer.)
         int r = kind * 1_000_000 + l.cls.ordinal() * 100_000 + (int)Math.min(99_999.0, n[0] * 100.0);
         if (r < rank) {
            rank = r;
            best = l;
            at = n;
         }
      }

      if (best == null) {
         return null;
      }

      RoadClass cls = best.cls;
      double d = at[0];
      // (The road's height there, to the half block: the line's heights are halves, between two points a quarter rounds.)
      double y = Math.round(at[2] * 2.0) / 2.0;
      int base = (int)Math.floor(y);
      int ground = land.ground(x, z);
      boolean wet = land.water(x, z);
      int kind = rank / 1_000_000;
      Style.Climate climate = climates == null ? Style.Climate.TEMPERATE : blended(climates, x, z);
      int index = (int)at[1];
      // (A gate stretch is a town's end of the road: unworn.)
      double wear = best.gate ? 0.0 : wear(best, index);
      if (best.gate && settled) {
         // (On the town's ground: its paving on the town's own top, at the town's height; no verge or bank.)
         if (kind != PAVED) {
            return null;
         }

         Top top = paving(cls, climate, wear, x, z, band(cls, d));
         return new Column(x, z, ground, top, false, Top.LAND, ground, ground, PAVED, cls, true);
      }

      if (kind == PAVED) {
         Top top = cls == RoadClass.PILLAGER ? rough(x, z, climate)
            : paving(cls, climate, wear, x, z, band(cls, d));
         // (LIST-38 1j.17, the user, 2026-11-14: "the road seams to have alot of slabs that are not necessory": a slab only
         // on the lower block of a one-block step, none on a flat stretch, whatever its half height.)
         boolean slab = top.slabbed && stepsUp(best, index, base);
         int from = Math.min(ground, base);
         return new Column(x, z, base, top, slab, fillOf(top), from, Math.max(ground, base + headroom(cls)), PAVED, cls);
      }

      if (kind == VERGE) {
         Top top = verge(climate, x, z);
         return new Column(x, z, base, top, false, Top.LAND, Math.min(ground, base), Math.max(ground, base + headroom(cls)), VERGE, cls);
      }

      // A bank: back to the land at 1 in 1 from the verge's edge; or, where the planned land at the road's edge on this
      // side steps KERB_STEP or more, a retaining wall in the road's stone on the first column and the land left as it is
      // behind it. (Judged from the planned land at one point for every column on that side, so every chunk agrees.)
      double e = Math.max(0.01, d - half(cls) - verge(cls));
      int slope = Math.max(1, (int)Math.ceil(e));
      int step = ground - base;
      int wall = edgeStep(terrain, cls, at, px, pz, base);
      // (A causeway, the land falling KERB_STEP or more on both sides: banks, no walls; a road along a slope keeps its low
      // retaining wall, the RD-1 pick.)
      boolean causeway = wall <= -KERB_STEP && at.length >= 5 && edgeStep(terrain, cls, at, 2.0 * at[3] - px, 2.0 * at[4] - pz, base) <= -KERB_STEP;
      if ((!causeway || wet) && e > cls.maxCutFill + 1.0) {
         return null; // (past a bank's reach but a causeway's on dry land: never a wider fill into water)
      }

      if (Math.abs(wall) >= KERB_STEP && !causeway) {
         if (slope > 1) {
            return null; // (behind the wall)
         }

         Top stone = kerb(cls, climate, x, z);
         if (wall < 0) {
            // (The land falls away: a wall from the land up to a kerb a block over the road.)
            return ground <= base ? new Column(x, z, base + 1, stone, false, stone, Math.min(ground + 1, base), base + 1, KERB, cls) : null;
         }

         // (The land rises: a face of stone from the road's level up to the land's top.)
         return ground > base + 1 ? new Column(x, z, ground, Top.LAND, false, stone, base + 1, ground, KERB, cls) : null;
      }

      if (Math.abs(step) <= slope && !wet) {
         return null; // (the land is within the slope already)
      }

      int target = step < 0 ? base - slope : base + slope;
      if (wet) {
         // (A bank into water: filled up to the slope, never left under water beside the road.)
         return step < 0 || ground < base ? new Column(x, z, Math.max(target, ground), Top.LAND, false, Top.LAND, ground, Math.max(target, ground), BANK, cls) : null;
      }

      if (step < 0) {
         return target > ground ? new Column(x, z, target, Top.LAND, false, Top.LAND, ground + 1, target, BANK, cls) : null;
      }

      return target < ground ? new Column(x, z, target, Top.LAND, false, Top.LAND, target, ground, BANK, cls) : null;
   }

   /**
    * How far the planned land at the road's edge beside a point (the verge's outer edge, on the point's side of the line)
    * lies above the road's level (below: less than 0); 0 with no planned land.
    */
   static int edgeStep(com.settlements2.core.terrain.TerrainSource terrain, RoadClass cls, double[] at, double px, double pz, int base) {
      double d = at[0];
      if (terrain == null || d < 1e-6 || at.length < 5) {
         return 0;
      }

      double r = half(cls) + verge(cls) + 0.5;
      double wx = at[3] + (px - at[3]) / d * r;
      double wz = at[4] + (pz - at[4]) / d * r;
      return (int)Math.round(terrain.height(wx, wz)) - base;
   }

   /**
    * Whether the road's surface steps up by one block beside point i of the line, whose own block level is `base`: the point
    * before or after it (a block along) is at the next level up (the heights are halves, a half block rounding down).
    */
   static boolean stepsUp(RoadLine l, int i, int base) {
      for (int j = i - 1; j <= i + 1; j += 2) {
         if (j >= 0 && j < l.size() && !Profile.bridged(l.flag[j]) && (int)Math.floor(Math.round(l.y[j] * 2.0) / 2.0) == base + 1) {
            return true;
         }
      }

      return false;
   }

   /** A position's own number, the same whichever chunk asks. */
   /**
    * 1m.78 (the user's screenshot of 2026-11-20, "there should be blending or dithering when the road biome changes"; their
    * pick of 2026-11-23, C, docs/picks/road-blend-2026-11-23.json): a road block's climate is read at a point up to BLEND
    * blocks off it each way, by its own hash, so where the biome changes the two pavings mix block by block over about 24
    * blocks, not in a line across the road (RoadClimateBlendTest).
    */
   static final int BLEND = 12;

   static Style.Climate blended(Climates climates, int x, int z) {
      int h = hash(x, z, 23);
      int span = 2 * BLEND + 1;
      return climates.at(x + h % span - BLEND, z + (h / span) % span - BLEND);
   }

   static int hash(int x, int z, int salt) {
      long h = x * 341873128712L ^ z * 132897987541L ^ salt * 0x9E3779B97F4A7C15L;
      h ^= h >>> 29;
      h *= 0xBF58476D1CE4E5B9L;
      h ^= h >>> 32;
      return (int)(h & 0x7FFFFFFF);
   }

   /** The paved edge's wobble, a block in or out at one column in five (§6's edge noise). */
   static double edge(int x, int z) {
      int r = hash(x, z, 11) % 10;
      return r == 0 ? -0.5 : r == 1 ? 0.5 : 0.0;
   }

   /** How worn a road is at a point: 0 at its ends (the towns, junctions), 1 from WEAR_BLOCKS in. */
   static double wear(RoadLine l, int i) {
      return Math.min(1.0, Math.min(i, l.size() - 1 - i) / (double)WEAR_BLOCKS);
   }

   /** The bands across a paved road (1k.13): the outer row, the mossy edge rows, the centre. */
   public static final int BAND_OUTER = 0;
   public static final int BAND_EDGE = 1;
   public static final int BAND_CENTRE = 2;

   /**
    * Which band of its paved width a column is in, by its distance `d` from the road's centre line (1k.13, the user: "normal
    * and cracked variant in the center, mossy on the edges and cobble stone and its variants on the outer part"). One outer
    * row each side when the road is 5 wide or more, the centre 3 wide (or what is left of it when narrower), the mossy
    * rows the rest: a royal road 9 wide is 1 outer + 2 mossy + 3 centre + 2 mossy + 1 outer, a trade road 7 wide 1 + 1 + 3 +
    * 1 + 1, one 5 wide 1 + 3 + 1, one 6 wide 1 + 0.5 + 3 + 0.5 + 1.
    */
   static int band(RoadClass cls, double d) {
      double w = RoadOptions.world().width(cls);
      double outer = w >= 5 ? 1.0 : 0.0;
      double inner = w - 2.0 * outer;
      double centre = Math.min(3.0, Math.max(1.0, inner));
      double mossy = Math.max(0.0, (inner - centre) / 2.0);
      return d > w / 2.0 - outer ? BAND_OUTER : mossy > 0.0 && d > centre / 2.0 ? BAND_EDGE : BAND_CENTRE;
   }

   /** As the paving of a band, for the callers that only know the rim (the outer row) or not. */
   static Top paving(RoadClass cls, Style.Climate climate, double wear, int x, int z, boolean rim) {
      return paving(cls, climate, wear, x, z, rim ? BAND_OUTER : BAND_CENTRE);
   }

   /**
    * The paving of a royal, trade or lane road at a column: by class, climate, wear and `band` (BAND_OUTER, BAND_EDGE or
    * BAND_CENTRE). 1k.13 (the user: "there shouldnt be any cobblestone on the middle part of the road for royal and trade
    * roads, u could use the cracked and mossy variants of the stone bricks tho"): in a temperate or cold climate royal and
    * trade roads are centre stone bricks with about 1 in 5 cracked, edge mossy stone bricks with about 15% plain or
    * cracked, outer cobblestone 65%, mossy cobblestone 30%, andesite 5%; chosen by the position's own hash only. In a hot
    * land (1m.65, the user, 2026-11-20: "sandstone in the middle, then birch planks and then sand on borders", plain bands,
    * their pick A; then smooth sandstone borders, as sand ones vanished into the desert) royal and trade roads are a
    * sandstone centre, birch plank sides and smooth sandstone borders.
    */
   static Top paving(RoadClass cls, Style.Climate climate, double wear, int x, int z, int band) {
      int r = hash(x, z, 3) % 100;
      boolean rim = band == BAND_OUTER;
      if (climate == Style.Climate.HOT) {
         return switch (cls) {
            case ROYAL, TRADE -> band == BAND_OUTER ? Top.SMOOTH_SANDSTONE : band == BAND_EDGE ? Top.BIRCH_PLANKS : Top.SANDSTONE;
            // (A village's and a hamlet's road: three of dirt path down the middle, coarse dirt each side, 1k.18.)
            default -> rim ? Top.COARSE_DIRT : Top.DIRT_PATH;
         };
      }

      if (cls == RoadClass.ROYAL || cls == RoadClass.TRADE) {
         if (band == BAND_OUTER) {
            return r < 65 ? Top.COBBLESTONE : r < 95 ? Top.MOSSY_COBBLESTONE : Top.ANDESITE;
         }

         if (band == BAND_EDGE) {
            return r < 85 ? Top.MOSSY_STONE_BRICKS : r < 92 ? Top.STONE_BRICKS : Top.CRACKED_STONE_BRICKS;
         }

         return r < 80 ? Top.STONE_BRICKS : Top.CRACKED_STONE_BRICKS;
      }

      return rim ? Top.COARSE_DIRT : Top.DIRT_PATH;
   }

   /** A track's two ruts (a block wide each, a block in from either edge), grass between them. */
   static Top rut(double d, int x, int z, Style.Climate climate, double wear) {
      if (d < 0.5) {
         return Top.LAND;
      }

      int r = hash(x, z, 5) % 100;
      if (climate == Style.Climate.HOT) {
         return r < 70 ? Top.COARSE_DIRT : Top.DIRT_PATH;
      }

      return r < 55 + (int)(wear * 20.0) ? Top.DIRT_PATH : Top.COARSE_DIRT;
   }

   /**
    * A pillagers' rough track (R12): trodden earth and loose stone, broken by the land's own top where it is overgrown;
    * no ruts (no carts go there).
    */
   static Top rough(int x, int z, Style.Climate climate) {
      int r = hash(x, z, 13) % 100;
      if (climate == Style.Climate.HOT) {
         return r < 70 ? Top.COARSE_DIRT : r < 85 ? Top.LAND : Top.SANDSTONE;
      }

      return r < 40 ? Top.COARSE_DIRT : r < 58 ? Top.DIRT_PATH : r < 72 ? Top.LAND : r < 84 ? Top.DIRT_PATH : r < 93 ? Top.COBBLESTONE : Top.MOSSY_COBBLESTONE;
   }

   /**
    * A verge: the land's own top mostly, some path where feet and wheels strayed; in a cold or a hot land only the land's
    * own (1m.65, the user's pick of 2026-11-20: the path's brown spots showed in the snow and on the sand).
    */
   static Top verge(Style.Climate climate, int x, int z) {
      if (climate == Style.Climate.COLD || climate == Style.Climate.HOT) {
         return Top.LAND;
      }

      int r = hash(x, z, 7) % 100;
      // (Only royal and trade roads have verges: no coarse dirt there, 1k.12; the land's own top and some path.)
      return r < 80 ? Top.LAND : Top.DIRT_PATH;
   }

   /** A road's retaining walls and kerbs: its own stone (an earth road's dry-stone). */
   static Top kerb(RoadClass cls, Style.Climate climate, int x, int z) {
      if (climate == Style.Climate.HOT) {
         return Top.SANDSTONE;
      }

      if (cls == RoadClass.LANE || cls == RoadClass.TRACK || cls == RoadClass.PILLAGER) {
         // (The 36th list's 1h.41, "Earthy walls on earth roads": an earth road's wall is dry-stone, mossy cobble with a
         // stone or two of plain cobble, not a mason's cobblestone.)
         return hash(x, z, 19) % 100 < 70 ? Top.MOSSY_COBBLESTONE : Top.COBBLESTONE;
      }

      return cls == RoadClass.ROYAL ? Top.STONE_BRICKS : Top.COBBLESTONE;
   }

   /** What goes under a top: stone under stone, the land's soil under earth. */
   static Top fillOf(Top top) {
      return switch (top) {
         case STONE_BRICKS, MOSSY_STONE_BRICKS, CRACKED_STONE_BRICKS, COBBLESTONE, MOSSY_COBBLESTONE, ANDESITE -> Top.COBBLESTONE;
         case SANDSTONE, SMOOTH_SANDSTONE, CUT_SANDSTONE, BIRCH_PLANKS -> Top.SANDSTONE;
         default -> Top.LAND;
      };
   }
}
