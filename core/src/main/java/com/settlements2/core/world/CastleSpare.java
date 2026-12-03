/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.city.CityPlan;
import java.util.ArrayList;
import java.util.List;

/**
 * The castle ward's spare ground given back to the town (the 2026-11-19 list's 1m.30, the user: "empty space in town,
 * dont know, why, tell me"; their pick "Town lots"): a town's castle gets its whole ward as its lot, but its wall is drawn
 * round the castle's own building (CastleWalls.draw), so the rest of the ward stood as a bare levelled lawn, 12,000 to
 * 97,000 square blocks with a castle of 500 to 1,600 on it. That ground is tiled square to the world in LOT_W x LOT_D
 * lots: a house where a street (or the ward's edge, which runs along one) is along a side within FRONT_REACH, its door to it,
 * else a garden. A lot keeps OFF_CASTLE
 * off the castle's wall, OFF_WALL off the town's walls, OFF_STREET off every street's line, off water and every other plot.
 * <p>
 * 1m.77 (the user's screenshot of 2026-11-20, "the terrain around castles getting house structure is working, but not good
 * looking, so add farm fileds as well"; their picks of 2026-11-23, docs/picks/castle-fields-2026-11-23.json, B and "Bigger
 * houses + fields"): the houses are town houses, HOUSE_W x HOUSE_D and two or three storeys (were 7 x 8, one or two: huts);
 * every other lot is the castle's home farm, its demesne (LotGarden.FIELDS: open strips north-south), the lots of a column
 * joined into one field, and without level()'s check (on the citadel's terrace its ground is flat: CastleSpareProbe, 113
 * such lots all built within a block).
 */
public final class CastleSpare {
   static final int LOT_W = 14;
   static final int LOT_D = 15;
   static final double OFF_CASTLE = 8.0;
   static final double OFF_STREET = 3.0;
   static final double OFF_WALL = 6.0;
   static final double FRONT_REACH = 4.5;
   /**
    * A lot's land rising more than this across its rim is left out (the batch of 2026-11-20: on hills neighbouring spare
    * lots, each at its own level, stood more than 6 apart, RoughLandTest, and their doors opened onto a slope,
    * DoorLandingTest).
    */
   static final double LAND_SPAN = 4.0;
   /**
    * A lot's land more than this off the castle's (its walls' area, the ward's level) is left out (the same batch: on hills a
    * spare lot stood at 85 by its citadel's ground at 78).
    */
   static final double OFF_LEVEL = 5.0;
   /**
    * Lots keep this far off the castle's way (main's first stretch): the forecourt's avenue, its hedges, trees and fountains
    * with their gravel rings (Forecourt, 1b.7) lie there (the same batch: ForecourtTest's capital lost its fountains' rings
    * under spare lots).
    */
   static final double AVENUE_CLEAR = CastleWay.EDGE + Forecourt.FOUNTAIN_OUT + Garden.POOL_R + Forecourt.RING + 1.0;
   /** A house's footprint inside its lot: so wide along the street, so deep, set back so far from the lot's front. */
   static final int HOUSE_W = 9;
   static final int HOUSE_D = 10;
   /** The house front this far in from the lot's street side: its door's 3 landing blocks (ChunkLayout.landingAt) on the lot (was 2: DoorLandingTest, 2026-11-20). */
   static final int SET_BACK = 3;
   /** Per-thread switch for tests (on in the world). */
   static final ThreadLocal<Boolean> ON = ThreadLocal.withInitial(() -> true);
   /** For tests, null in the world: each tile's x0, z0 and what became of it ("house", "garden" or why none). */
   static final ThreadLocal<List<Object[]>> TALLY = new ThreadLocal<>();

   private CastleSpare() {
   }

   /**
    * `plots` with the castle ward's spare ground laid as house and garden lots (none without a citadel plot or a castle
    * wall), off the castle's way and main street `main` (CastleWalls.mainStreet's, null: none; CastleWalls.onMain: the
    * batch of 2026-11-20, CastleMainStreetTest, had lots on the way).
    */
   public static List<CityPlan.Plot> lots(List<CityPlan.Plot> plots, List<CityPlan.Wall> walls, List<List<double[]>> streets, List<double[]> main,
      com.settlements2.core.terrain.TerrainSource land) {
      java.util.function.BiPredicate<Double, Double> water = land == null ? null : land::water;
      CityPlan.Plot citadel = null;
      for (CityPlan.Plot p : plots) {
         if ("citadel".equals(p.landmark()) && p.outline() != null && p.outline().size() >= 3) {
            citadel = p;
         }
      }

      List<List<double[]>> castles = new ArrayList<>();
      List<List<double[]>> others = new ArrayList<>();
      for (CityPlan.Wall w : walls) {
         if ("castle".equals(w.kind()) && w.line().size() >= 3) {
            castles.add(w.line());
         } else if (w.line().size() >= 2) {
            others.add(w.line());
         }
      }

      if (!ON.get() || citadel == null || castles.isEmpty()) {
         return plots;
      }

      List<CityPlan.Plot> out = new ArrayList<>(plots);
      double level = castleLevel(land, castles);
      double[] box = Shapes.box(citadel.outline());
      if (TALLY.get() != null) {
         TALLY.get().clear();
      }

      // (The field lots by column, x0 -> their z0s and whether inside the town's outer wall: joined after, never across the
      // wall, so a moat outside it, which leaves the lots in its way bare (ChunkLayout, BuildPlan.moatPlots), takes only
      // the fields outside: CastleFieldsTest's city on hills had a column of them joined over its moat.)
      java.util.TreeMap<Integer, java.util.TreeMap<Integer, Boolean>> fields = new java.util.TreeMap<>();
      List<List<double[]>> outer = new ArrayList<>();
      for (CityPlan.Wall w : walls) {
         if ("outer".equals(w.kind()) && w.line().size() >= 3) {
            outer.add(w.line());
         }
      }

      for (int x0 = (int)Math.floor(box[0]); x0 + LOT_W <= box[2]; x0 += LOT_W) {
         for (int z0 = (int)Math.floor(box[1]); z0 + LOT_D <= box[3]; z0 += LOT_D) {
            int x1 = x0 + LOT_W;
            int z1 = z0 + LOT_D;
            String why = blocked(citadel.outline(), castles, others, streets, main, plots, citadel, water, x0, z0, x1, z1);
            if (TALLY.get() != null) {
               TALLY.get().add(new Object[]{x0, z0, why});
            }

            if (why != null) {
               continue;
            }

            List<double[]> outline = List.of(new double[]{x0, z0}, new double[]{x1, z0}, new double[]{x1, z1}, new double[]{x0, z1});
            // (The side a street runs along within FRONT_REACH: 0 north (z0), 1 south (z1), 2 west (x0), 3 east (x1).)
            int side = -1;
            double best = FRONT_REACH;
            double[][] mids = {{(x0 + x1) / 2.0, z0}, {(x0 + x1) / 2.0, z1}, {x0, (z0 + z1) / 2.0}, {x1, (z0 + z1) / 2.0}};
            for (int k = 0; k < 4; k++) {
               for (List<double[]> st : streets) {
                  if (st.size() >= 2) {
                     double d = Shapes.polyline(mids[k][0], mids[k][1], st);
                     if (d < best) {
                        best = d;
                        side = k;
                     }
                  }
               }
            }

            // (Else the ward's own edge, which runs along the town's streets: OFF_STREET + FRONT_REACH off it at most.)
            for (int k = 0; side < 0 && k < 4; k++) {
               if (Shapes.edge(mids[k][0], mids[k][1], citadel.outline()) < OFF_STREET + FRONT_REACH) {
                  side = k;
               }
            }

            if (side < 0) {
               boolean in = false;
               for (List<double[]> o : outer) {
                  in |= Shapes.inside(o, (x0 + x1) / 2.0, (z0 + z1) / 2.0);
               }

               if (in) {
                  // 1o.19 (the user: "the area around castle that is within the wall shouldnt get the new farm fields, instead give
                  // them the old gardens and hedges, etc"): inside the town's walls the ward's bare lots are the gardens they were
                  // before 1m.77 (a kitchen garden with its hedges, ward "craftsmen", and the level check), not demesne fields.
                  if (!level(land, level, x0, z0, x1, z1)) {
                     if (TALLY.get() != null) {
                        TALLY.get().get(TALLY.get().size() - 1)[2] = "level";
                     }

                     continue;
                  }

                  out.add(new CityPlan.Plot("garden", null, null, 1, "craftsmen", outline, null, "none", null, List.of()));
                  if (TALLY.get() != null) {
                     TALLY.get().get(TALLY.get().size() - 1)[2] = "garden";
                  }

                  continue;
               }

               fields.computeIfAbsent(x0, k -> new java.util.TreeMap<>()).put(z0, false);
               if (TALLY.get() != null) {
                  TALLY.get().get(TALLY.get().size() - 1)[2] = "field";
               }

               continue;
            }

            if (!level(land, level, x0, z0, x1, z1)) {
               if (TALLY.get() != null) {
                  TALLY.get().get(TALLY.get().size() - 1)[2] = "level";
               }

               continue;
            }

            if (TALLY.get() != null) {
               TALLY.get().get(TALLY.get().size() - 1)[2] = "house";
            }

            // The house's footprint, its front SET_BACK in from the lot's street side, in the middle along it.
            boolean alongX = side <= 1;
            int w = alongX ? HOUSE_W : HOUSE_D;
            int d = alongX ? HOUSE_D : HOUSE_W;
            int fx0 = side == 2 ? x0 + SET_BACK : side == 3 ? x1 - SET_BACK - w : x0 + (LOT_W - w) / 2;
            int fz0 = side == 0 ? z0 + SET_BACK : side == 1 ? z1 - SET_BACK - d : z0 + (LOT_D - d) / 2;
            List<double[]> foot = List.of(new double[]{fx0, fz0}, new double[]{fx0 + w, fz0}, new double[]{fx0 + w, fz0 + d}, new double[]{fx0, fz0 + d});
            List<double[]> front = side == 0 ? List.of(new double[]{x0, z0}, new double[]{x1, z0})
               : side == 1 ? List.of(new double[]{x0, z1}, new double[]{x1, z1})
               : side == 2 ? List.of(new double[]{x0, z0}, new double[]{x0, z1}) : List.of(new double[]{x1, z0}, new double[]{x1, z1});
            int storeys = 2 + (Math.floorMod(x0 * 31 + z0 * 17, 3) == 0 ? 1 : 0);
            out.add(new CityPlan.Plot("house", null, null, storeys, "craftsmen", outline, front, "street", foot, List.of()));
         }
      }

      // The demesne: each column's field lots one above the next joined into one field.
      for (var col : fields.entrySet()) {
         int x0 = col.getKey();
         Integer start = null;
         int end = 0;
         boolean was = false;
         for (var e : col.getValue().entrySet()) {
            int z0 = e.getKey();
            if (start != null && (z0 != end || e.getValue() != was)) {
               out.add(field(x0, start, end));
               start = null;
            }

            if (start == null) {
               start = z0;
               was = e.getValue();
            }

            end = z0 + LOT_D;
         }

         if (start != null) {
            out.add(field(x0, start, end));
         }
      }

      return out;
   }

   /** A field of the demesne, x0 .. x0 + LOT_W by z0 .. z1: a garden lot of LotGarden.DEMESNE, laid as LotGarden.FIELDS. */
   private static CityPlan.Plot field(int x0, int z0, int z1) {
      int x1 = x0 + LOT_W;
      List<double[]> outline = List.of(new double[]{x0, z0}, new double[]{x1, z0}, new double[]{x1, z1}, new double[]{x0, z1});
      return new CityPlan.Plot("garden", null, null, 0, LotGarden.DEMESNE, outline, null, "none", null, List.of());
   }

   /** The mean height of the land inside the castle's walls (every 4 blocks), NaN with no land given. */
   private static double castleLevel(com.settlements2.core.terrain.TerrainSource land, List<List<double[]>> castles) {
      if (land == null) {
         return Double.NaN;
      }

      double sum = 0.0;
      int n = 0;
      for (List<double[]> c : castles) {
         double[] b = Shapes.box(c);
         for (double x = b[0]; x <= b[2]; x += 4.0) {
            for (double z = b[1]; z <= b[3]; z += 4.0) {
               if (Shapes.inside(c, x, z)) {
                  sum += land.height(x, z);
                  n++;
               }
            }
         }
      }

      return n == 0 ? Double.NaN : sum / n;
   }

   /**
    * Whether the land round the lot's rim rises at most LAND_SPAN and its mean is within OFF_LEVEL of the castle's `level`
    * (true with no land given).
    */
   private static boolean level(com.settlements2.core.terrain.TerrainSource land, double level, int x0, int z0, int x1, int z1) {
      if (land == null) {
         return true;
      }

      double lo = Double.MAX_VALUE;
      double hi = -Double.MAX_VALUE;
      double sum = 0.0;
      int n = 0;
      for (double x = x0 + 0.5; x < x1; x += 1.0) {
         for (double z = z0 + 0.5; z < z1; z += 1.0) {
            if (x < x0 + 1 || x > x1 - 1 || z < z0 + 1 || z > z1 - 1) {
               double h = land.height(x, z);
               lo = Math.min(lo, h);
               hi = Math.max(hi, h);
               sum += h;
               n++;
            }
         }
      }

      return hi - lo <= LAND_SPAN && (Double.isNaN(level) || n == 0 || Math.abs(sum / n - level) <= OFF_LEVEL);
   }

   /**
    * Why the lot x0..x1, z0..z1 is no lot, null if none: it must lie in the citadel's lot ("citadel"), off the water ("water"),
    * off the castle's way ("way"), OFF_WALL off the town's walls ("wall"), OFF_CASTLE off the castle's ("castle"), OFF_STREET
    * off the streets ("street"), on no other plot ("plot").
    */
   private static String blocked(List<double[]> citadel, List<List<double[]>> castles, List<List<double[]>> walls, List<List<double[]>> streets,
      List<double[]> main, List<CityPlan.Plot> plots, CityPlan.Plot self, java.util.function.BiPredicate<Double, Double> water, int x0, int z0, int x1,
      int z1) {
      for (double x = x0 + 0.5; x < x1; x += 1.0) {
         for (double z = z0 + 0.5; z < z1; z += 1.0) {
            boolean rim = x < x0 + 1 || x > x1 - 1 || z < z0 + 1 || z > z1 - 1;
            boolean mid = Math.abs(x - (x0 + x1) / 2.0) < 1.0 && Math.abs(z - (z0 + z1) / 2.0) < 1.0;
            if (!rim && !mid) {
               continue;
            }

            if (!Shapes.inside(citadel, x, z)) {
               return "citadel";
            }

            if (water != null && water.test(x, z)) {
               return "water";
            }

            if (main != null && main.size() >= 2 && (CastleWalls.onMain(main, x, z) || Shapes.segment(x, z, main.get(0), main.get(1)) < AVENUE_CLEAR)) {
               return "way";
            }

            // (Off the town's walls, OFF_WALL from their line: their towers and the walk's stairs stand there. A wall's line
            // is a closed ring, WallLayout.add: 1m.77 found a ward house's field under the stretch from its last corner to
            // its first, which an open polyline left out.)
            for (List<double[]> w : walls) {
               if (Shapes.edge(x, z, w) < OFF_WALL) {
                  return "wall";
               }
            }

            for (List<double[]> c : castles) {
               if (Shapes.inside(c, x, z) || Shapes.edge(x, z, c) < OFF_CASTLE) {
                  return "castle";
               }
            }

            for (List<double[]> st : streets) {
               if (st.size() >= 2 && Shapes.polyline(x, z, st) < OFF_STREET) {
                  return "street";
               }
            }

            for (CityPlan.Plot p : plots) {
               if (p != self && p.outline() != null && p.outline().size() >= 3 && Shapes.inside(p.outline(), x, z)) {
                  return "plot:" + (p.landmark() != null ? p.landmark() : p.use() + "/" + p.ward());
               }
            }
         }
      }

      return null;
   }
}
