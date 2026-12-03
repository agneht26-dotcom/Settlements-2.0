/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.city;

import com.settlements2.core.city.archetype.StageRandom;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.TerrainSource;
import com.settlements2.core.watabou.util.Rnd;
import java.util.ArrayList;
import java.util.List;

/**
 * The pieces planned straight in blocks (M8, docs/PILLAGERS.md; the user's picks of 2026-10-15): the pirates' cove's shore
 * (P-12: a beached hull, shacks on stilts, a stash buried inland; see cove). The pillagers' own sites are PillagerPlanner's
 * since the redesign (docs/PILLAGERS-REDESIGN.md); the old scout camp, outpost, war camp, fortress, citadel and hideout
 * laid out here were taken out, and the siege camps that used the old war camp (the user's 34th list, 1f.11: "if any old
 * version of pillager settlement still exist, remove them"; the siege camps by their "yes" of 2026-11-09). The shared
 * pieces (tent, faced, square, round, rect) serve PillagerPlanner too; the builder is
 * {@link com.settlements2.core.world.Camps}.
 */
public final class CampPlanner {
   /** A tent's footprint: so wide (across its ridge) and so long (its ridge from the open end back); 0y.30 (the user, 2026-11-01: "7 wide, steep"). */
   public static final int TENT_WIDE = 7;
   public static final int TENT_LONG = 7;
   /** A bandits' shack's footprint, the same way round (the old tents' size). */
   public static final int SHACK_WIDE = 5;
   public static final int SHACK_LONG = 5;
   /** The lookout's platform, square. */
   public static final int LOOKOUT = 3;
   /** The vanilla watchtower's template, square (minecraft:pillager_outpost/watchtower: 15 x 21 x 15). */
   public static final int TOWER = 15;

   private CampPlanner() {
   }

   /** The cove's shore (Tier.COVE) round x, z. */
   public static CityPlan plan(TerrainSource land, double x, double z, Tier tier, long seed) {
      Rnd rnd = StageRandom.of(seed, "camp");
      int cx = (int)Math.floor(x);
      int cz = (int)Math.floor(z);
      List<CityPlan.Plot> plots = new ArrayList<>();
      List<CityPlan.Wall> walls = new ArrayList<>();
      if (tier == Tier.COVE) {
         cove(land, cx, cz, rnd, plots);
      } else {
         throw new IllegalArgumentException("no camp of its own for " + tier + ": PillagerPlanner plans it");
      }

      return new CityPlan("settlements2:" + tier.id, tier.id, x, z, 2.75, walls, List.of(), List.of(), List.of(), List.of(), List.of(), plots, List.of(),
         List.of(), List.of());
   }

   /** A ger's radius (the chiefs' round tents, PillagerPlanner). */
   public static final int GER = 4;

   /** A round piece (a ger) of radius r round px, pz, a block of ground round it. */
   static void round(List<CityPlan.Plot> plots, String use, int px, int pz, int r) {
      List<double[]> fp = new ArrayList<>();
      for (int k = 0; k < 16; k++) {
         double a = k * Math.PI / 8.0;
         fp.add(new double[]{px + 0.5 + Math.cos(a) * (r + 0.5), pz + 0.5 + Math.sin(a) * (r + 0.5)});
      }

      plots.add(plot(use, rect(px - r - 1, pz - r - 1, px + r + 1, pz + r + 1), fp, null));
   }

   /** A buried stash (the cove's, PillagerPlanner's hideout's) lies so far out from its fire. */
   public static final int STASH_NEAR = 18;
   public static final int STASH_FAR = 30;

   /** A pirates' cove's (P-12) shore is looked for so far round its site; its beached hull's half length and half beam. */
   public static final int SHORE_LOOK = 60;
   public static final int HULL_HALF = 7;
   public static final int HULL_BEAM = 3;

   /**
    * A pirates' cove (P-12, docs/PILLAGERS.md: "a bay on a coast: a ruined dock, a beached ship hull, shacks on stilts,
    * buried treasure marked by a map"; placed on sea coasts by the atlas): the sea's way from the site (of sixteen, the
    * one whose sea water comes nearest), the hull beached at the shore with its bow inland (the captain's cabin holds the
    * chief's chest and the map), two or three shacks on stilts along the shore either side of it, their fronts to the
    * sea, a fire inland, and the stash buried farther inland, off the water.
    */
   private static void cove(TerrainSource land, int cx, int cz, Rnd rnd, List<CityPlan.Plot> plots) {
      int sea = land.seaLevel();
      double near = Double.MAX_VALUE;
      double way = 0.0;
      // (Along the four axes first, so the hull, laid along one, meets the water with its stern; else the diagonals.)
      for (int k = 0; k < 20 && (k < 4 || near == Double.MAX_VALUE); k++) {
         double a = k < 4 ? k * Math.PI / 2.0 : (k - 4) * Math.PI / 8.0;
         for (int d = 4; d <= SHORE_LOOK; d += 2) {
            double x = cx + 0.5 + Math.cos(a) * d;
            double z = cz + 0.5 + Math.sin(a) * d;
            if (land.water(x, z)) {
               if (Math.abs(land.waterSurface(x, z) - sea) < 1.5 && d < near) {
                  near = d;
                  way = a;
               }

               break;
            }
         }
      }

      boolean shore = near < Double.MAX_VALUE;
      double d = shore ? near : 20.0;
      double ox = Math.cos(way);
      double oz = Math.sin(way);
      // The cove redone (the user, 2026-10-16: "pirate coves are so bad, get referances"; their picks of 2026-10-17, PC-1
      // to PC-11: docs/COVES.md), its pieces along and up from the shore, each where it stands on dry ground and takes
      // no other's place.
      List<int[]> taken = new ArrayList<>();
      boolean cave = false;
      if (shore) {
         int seaX = cx + (int)Math.round(ox * (d + 20.0));
         int seaZ = cz + (int)Math.round(oz * (d + 20.0));
         // PC-1: the ship careened on the beach, lying along the shore, her seaward side about six in from the water.
         coveSearch(land, plots, taken, "careen", 17, 15, cx, cz, ox, oz, d, new double[]{0.0, -6.0, 6.0, -12.0, 12.0, -18.0, 18.0}, new double[]{13.0, 15.0}, seaX, seaZ);
         // PC-4: the rum tavern on stilts by the water; PC-6: the battery on the shore, its guns to the sea; PC-9: the
         // gallows on the far point; PC-10: shacks on stilts along the shore either side.
         coveSearch(land, plots, taken, "rumtavern", 7, 7, cx, cz, ox, oz, d, new double[]{-15.0, -20.0, -10.0}, new double[]{7.0, 10.0}, seaX, seaZ);
         coveSearch(land, plots, taken, "battery", 9, 5, cx, cz, ox, oz, d, new double[]{17.0, 22.0, 12.0}, new double[]{6.0, 9.0}, seaX, seaZ);
         coveSearch(land, plots, taken, "gallows", 5, 3, cx, cz, ox, oz, d, new double[]{-27.0, -32.0, 30.0}, new double[]{5.0, 8.0}, seaX, seaZ);
         int shacks = rnd.nextInt(3, 6);
         for (int s = 0; s < shacks; s++) {
            double side = s % 2 == 0 ? 1.0 : -1.0;
            double along = side * (27.0 + (s / 2) * 8.0);
            coveSearch(land, plots, taken, "stilts", TENT_WIDE, TENT_LONG, cx, cz, ox, oz, d, new double[]{along, along + side * 6.0, along + side * 12.0},
               new double[]{4.0, 7.0}, seaX, seaZ);
         }

         // Up the slope: PC-5 the plunder store, PC-7 the captain's house at the top, PC-6 the lookout with its bell.
         coveSearch(land, plots, taken, "store", 7, 7, cx, cz, ox, oz, d, new double[]{12.0, 18.0, -22.0}, new double[]{24.0, 28.0}, seaX, seaZ);
         coveTaken(land, plots, taken, "captain", 7, 9, cx, cz, ox, oz, d, 0.0, 32.0, seaX, seaZ);
         coveTaken(land, plots, taken, "crowsnest", 5, 5, cx, cz, ox, oz, d, -14.0, 26.0, seaX, seaZ);

         // Stage B (PC-2, PC-3, PC-8, PC-10): the pier and the boardwalk at the water's deck height, the wreck in the
         // shallows, the cave in the slope behind the beach (where it finds one, the treasure lies in it).
         int deck = (int)Math.round(land.waterSurface(cx + ox * (d + 3.0), cz + oz * (d + 3.0))) + 1;
         double pierAlong = Double.NaN;
         for (double along : new double[]{6.0, 12.0, -4.0, 18.0}) {
            if (coveWater(land, plots, "pier", 4, PIER_LONG, cx, cz, ox, oz, d, along, PIER_LONG / 2.0 - 1.0, deck, seaX, seaZ)) {
               pierAlong = along;
               break;
            }
         }

         coveWater(land, plots, "walk", 36, 3, cx, cz, ox, oz, d, -6.0, 0.0, deck, seaX, seaZ);
         // (The wreck off the pier's line, WRECK_ASIDE between them across: 1m.15, the user, 2026-11-19, "none of the
         // bridges ... are spawning correctly, they look cuttoff"; a wreck straight past the pier's end read as its broken end.)
         for (double along : new double[]{-9.0, 9.0, -20.0, 20.0, -28.0, 28.0}) {
            if (!Double.isNaN(pierAlong) && Math.abs(along - pierAlong) < 2.0 + 7.5 + WRECK_ASIDE) {
               continue;
            }

            if (coveWater(land, plots, "wreck", 15, 9, cx, cz, ox, oz, d, along, 14.0, deck, seaX, seaZ)) {
               break;
            }
         }

         cave = coveCave(land, plots, taken, cx, cz, ox, oz, d);
      }

      // The fire inland of the shore, the stash farther in.
      int fx = cx + (int)Math.round(ox * (d - 14.0) + oz * 6.0);
      int fz = cz + (int)Math.round(oz * (d - 14.0) - ox * 6.0);
      plots.add(plot("campfire", rect(fx - 3, fz - 3, fx + 3, fz + 3), rect(fx, fz, fx, fz), null));
      // (Where the cove has its cave, the treasure is in it: no chest buried; the draws are made all the same, so the
      // rest of the cove does not change with it.)
      for (int k = 0; k < 8; k++) {
         double a = way + Math.PI + (rnd.nextFloat() - 0.5) * Math.PI * 0.6;
         int r = rnd.nextInt(STASH_NEAR, STASH_FAR + 1);
         int px = fx + (int)Math.round(Math.cos(a) * r);
         int pz = fz + (int)Math.round(Math.sin(a) * r);
         if (!land.unfit(px + 0.5, pz + 0.5)) {
            if (!cave) {
               plots.add(plot("stash", rect(px - 1, pz - 1, px + 1, pz + 1), rect(px, pz, px, pz), null));
            }

            break;
         }
      }
   }

   /** Open water across between a cove's pier and its wreck at the least (blocks), so the wreck never reads as the pier's end. */
   static final double WRECK_ASIDE = 8.0;

   /** The cove's pier reaches this far out from the waterline (blocks). */
   public static final int PIER_LONG = 14;

   /**
    * A cove's water piece `use` (a pier, a boardwalk, a wreck), `across` blocks along the shore and `deep` toward the sea,
    * its middle `along` the shore and `out` past the waterline; its storeys the water's deck height (a block over the
    * surface), its front toward the sea. A pier needs water at its middle and its far end, a wreck water two deep at its
    * middle; the boardwalk takes the shore as it is. Whether it was laid.
    */
   private static boolean coveWater(TerrainSource land, List<CityPlan.Plot> plots, String use, int across, int deep, int cx, int cz, double ox, double oz,
      double d, double along, double out, int deck, int seaX, int seaZ) {
      double mx = cx + ox * (d + out) - oz * along;
      double mz = cz + oz * (d + out) + ox * along;
      if ("pier".equals(use) && (!land.water(mx, mz) || !land.water(mx + ox * deep / 2.0, mz + oz * deep / 2.0))) {
         return false;
      }

      if ("wreck".equals(use) && (!land.water(mx, mz) || land.height(mx, mz) > deck - 3)) {
         return false;
      }

      int px = (int)Math.round(mx);
      int pz = (int)Math.round(mz);
      boolean alongX = Math.abs(seaX - px) >= Math.abs(seaZ - pz);
      int w = alongX ? deep : across;
      int l = alongX ? across : deep;
      int x0 = px - w / 2;
      int z0 = pz - l / 2;
      int x1 = x0 + w - 1;
      int z1 = z0 + l - 1;
      List<double[]> front;
      if (alongX) {
         double fx = seaX > px ? x1 + 1 : x0;
         front = List.of(new double[]{fx, z0}, new double[]{fx, z1 + 1});
      } else {
         double fz = seaZ > pz ? z1 + 1 : z0;
         front = List.of(new double[]{x0, fz}, new double[]{x1 + 1, fz});
      }

      plots.add(new CityPlan.Plot(use, null, null, deck, "camp", rect(x0, z0, x1, z1), front, "camp", rect(x0, z0, x1, z1), List.of()));
      return true;
   }

   /**
    * The cove's cave (PC-8): where the land behind the beach starts to rise within ten blocks inland and stands three or
    * more over the tunnel and five over the room (its first four blocks an open cutting), a tunnel three wide eight in
    * and a room five square at its end, the treasure's chest at its back ("cavechest", its storeys the floor's height);
    * clear of the pieces' places at its mouth. Its direction the nearest of the four ways inland. Whether one was laid.
    */
   private static boolean coveCave(TerrainSource land, List<CityPlan.Plot> plots, List<int[]> taken, int cx, int cz, double ox, double oz, double d) {
      int ix = Math.abs(ox) >= Math.abs(oz) ? (ox > 0 ? -1 : 1) : 0;
      int iz = ix == 0 ? (oz > 0 ? -1 : 1) : 0;
      for (double inland : new double[]{16.0, 22.0, 28.0, 34.0, 40.0}) {
         for (double along : new double[]{-20.0, 20.0, -30.0, 30.0, -10.0, 10.0, 0.0, -40.0, 40.0}) {
            int sx = (int)Math.round(cx + ox * (d - inland) - oz * along);
            int sz = (int)Math.round(cz + oz * (d - inland) + ox * along);
            if (land.unfit(sx + 0.5, sz + 0.5)) {
               continue;
            }

            double h0 = land.height(sx + 0.5, sz + 0.5);
            for (int k = 2; k <= 10; k++) {
               if (land.height(sx + ix * k + 0.5, sz + iz * k + 0.5) - h0 < 1.0) {
                  continue;
               }

               // The mouth a block before the rise; cover over all the tunnel past its first blocks and the room.
               int ex = sx + ix * (k - 1);
               int ez = sz + iz * (k - 1);
               int floor = (int)Math.round(land.height(ex + 0.5, ez + 0.5));
               boolean covered = true;
               // (The first four blocks an open cutting into the slope; three of cover over the rest of the tunnel, five over
               // the room.)
               for (int t = 4; t <= 13 && covered; t++) {
                  for (int s = -2; s <= 2 && covered; s++) {
                     double qx = ex + ix * t - iz * s + 0.5;
                     double qz = ez + iz * t + ix * s + 0.5;
                     covered = !land.water(qx, qz) && land.height(qx, qz) >= floor + (t >= 9 ? 5 : 3);
                  }
               }

               boolean clear = true;
               for (int[] tk : taken) {
                  clear &= !(ex >= tk[0] - 2 && ex <= tk[2] + 2 && ez >= tk[1] - 2 && ez <= tk[3] + 2);
               }

               if (!covered || !clear) {
                  break;
               }

               // The footprint: from the mouth thirteen in, five across; its front at the inner end (the frame looks in).
               int ax = ex + ix * 13;
               int az = ez + iz * 13;
               int x0 = Math.min(ex, ax) - (ix == 0 ? 2 : 0);
               int x1 = Math.max(ex, ax) + (ix == 0 ? 2 : 0);
               int z0 = Math.min(ez, az) - (iz == 0 ? 2 : 0);
               int z1 = Math.max(ez, az) + (iz == 0 ? 2 : 0);
               List<double[]> front = ix != 0 ? List.of(new double[]{ix > 0 ? x1 + 1 : x0, z0}, new double[]{ix > 0 ? x1 + 1 : x0, z1 + 1})
                  : List.of(new double[]{x0, iz > 0 ? z1 + 1 : z0}, new double[]{x1 + 1, iz > 0 ? z1 + 1 : z0});
               plots.add(new CityPlan.Plot("cave", null, null, floor, "camp", rect(x0, z0, x1, z1), front, "camp", rect(x0, z0, x1, z1), List.of()));
               int chx = ex + ix * 12;
               int chz = ez + iz * 12;
               plots.add(new CityPlan.Plot("cavechest", null, null, floor, "camp", rect(chx, chz, chx, chz), null, null, rect(chx, chz, chx, chz), List.of()));
               return true;
            }
         }
      }

      return false;
   }

   /** A cove's piece at the first of the places along x inland that takes it (see coveTaken). */
   private static void coveSearch(TerrainSource land, List<CityPlan.Plot> plots, List<int[]> taken, String use, int across, int deep, int cx, int cz,
      double ox, double oz, double d, double[] alongs, double[] inlands, int seaX, int seaZ) {
      for (double inland : inlands) {
         for (double along : alongs) {
            if (coveTaken(land, plots, taken, use, across, deep, cx, cz, ox, oz, d, along, inland, seaX, seaZ)) {
               return;
            }
         }
      }
   }

   /**
    * A cove's piece `use`, `across` blocks along the shore and `deep` toward the sea, its middle `along` the shore and
    * `inland` in from the waterline (the shore `d` out along ox, oz from cx, cz), its front toward the sea (seaX, seaZ):
    * laid where its middle and corners stand on dry land and it takes no piece's place (`taken`, a block apart). Whether
    * it was laid.
    */
   private static boolean coveTaken(TerrainSource land, List<CityPlan.Plot> plots, List<int[]> taken, String use, int across, int deep, int cx, int cz,
      double ox, double oz, double d, double along, double inland, int seaX, int seaZ) {
      int px = cx + (int)Math.round(ox * (d - inland) - oz * along);
      int pz = cz + (int)Math.round(oz * (d - inland) + ox * along);
      boolean alongX = Math.abs(seaX - px) >= Math.abs(seaZ - pz);
      int w = alongX ? deep : across;
      int l = alongX ? across : deep;
      int x0 = px - w / 2;
      int z0 = pz - l / 2;
      int x1 = x0 + w - 1;
      int z1 = z0 + l - 1;
      for (int[] c : new int[][]{{px, pz}, {x0, z0}, {x1, z0}, {x0, z1}, {x1, z1}}) {
         if (land.unfit(c[0] + 0.5, c[1] + 0.5)) {
            return false;
         }
      }

      for (int[] t : taken) {
         if (x0 <= t[2] + 1 && x1 >= t[0] - 1 && z0 <= t[3] + 1 && z1 >= t[1] - 1) {
            return false;
         }
      }

      taken.add(new int[]{x0, z0, x1, z1});
      List<double[]> front;
      if (alongX) {
         double fx = seaX > px ? x1 + 1 : x0;
         front = List.of(new double[]{fx, z0}, new double[]{fx, z1 + 1});
      } else {
         double fz = seaZ > pz ? z1 + 1 : z0;
         front = List.of(new double[]{x0, fz}, new double[]{x1 + 1, fz});
      }

      plots.add(plot(use, rect(x0 - 1, z0 - 1, x1 + 1, z1 + 1), rect(x0, z0, x1, z1), front));
      return true;
   }

   /** A tent at px, pz, its open end toward cx, cz. */
   private static void tent(List<CityPlan.Plot> plots, int cx, int cz, int px, int pz) {
      faced(plots, "tent", TENT_WIDE, TENT_LONG, cx, cz, px, pz);
   }

   /** A piece so wide x so long (a tent, a shack) at px, pz, its front toward cx, cz. */
   static void faced(List<CityPlan.Plot> plots, String use, int wide, int long_, int cx, int cz, int px, int pz) {
      // The open end toward the middle: the ridge along whichever axis points at it.
      double dx = cx - px;
      double dz = cz - pz;
      boolean alongX = Math.abs(dx) >= Math.abs(dz);
      int w = alongX ? long_ : wide;
      int l = alongX ? wide : long_;
      int x0 = px - w / 2;
      int z0 = pz - l / 2;
      List<double[]> fp = rect(x0, z0, x0 + w - 1, z0 + l - 1);
      // (The front: the open end's side, two points along it.)
      List<double[]> front;
      if (alongX) {
         double fx = dx > 0 ? x0 + w : x0;
         front = List.of(new double[]{fx, z0}, new double[]{fx, z0 + l});
      } else {
         double fz = dz > 0 ? z0 + l : z0;
         front = List.of(new double[]{x0, fz}, new double[]{x0 + w, fz});
      }

      plots.add(plot(use, rect(x0 - 1, z0 - 1, x0 + w, z0 + l), fp, front));
   }

   /** A square piece of `size` blocks round px, pz, a block of ground round it. */
   static void square(List<CityPlan.Plot> plots, String use, int px, int pz, int size) {
      int h = size / 2;
      plots.add(plot(use, rect(px - h - 1, pz - h - 1, px + h + 1, pz + h + 1), rect(px - h, pz - h, px + h, pz + h), null));
   }

   private static CityPlan.Plot plot(String use, List<double[]> outline, List<double[]> footprint, List<double[]> front) {
      return new CityPlan.Plot(use, null, null, 1, "camp", outline, front, front == null ? null : "camp", footprint, List.of());
   }

   /** The blocks x0..x1, z0..z1 as a closed outline (block corners). */
   static List<double[]> rect(int x0, int z0, int x1, int z1) {
      return List.of(new double[]{x0, z0}, new double[]{x1 + 1, z0}, new double[]{x1 + 1, z1 + 1}, new double[]{x0, z1 + 1});
   }
}
