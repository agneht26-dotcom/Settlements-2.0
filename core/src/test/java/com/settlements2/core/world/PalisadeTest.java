/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.terrain.TerrainSource;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

/**
 * The village palisade as 1.0 built it (the user, 2026-10-13: palisades redone in the sixth round): sharpened stakes
 * of uneven height, a fighting platform along the inside with ladders up to it, log watchtowers with a platform and a
 * rail.
 */
class PalisadeTest {
   private static final TerrainSource FLAT = new TerrainSource() {
      @Override
      public double height(double x, double z) {
         return 70.0;
      }

      @Override
      public int seaLevel() {
         return 63;
      }

      @Override
      public double waterSurface(double x, double z) {
         return Double.NaN;
      }
   };

   private static final RealGround REAL = new RealGround() {
      @Override
      public int ground(int x, int z) {
         return 70;
      }

      @Override
      public boolean water(int x, int z) {
         return false;
      }
   };

   private static long key(int x, int y, int z) {
      return ((long)x << 40) ^ ((long)(y & 0xFFFFF) << 20) ^ (z & 0xFFFFF);
   }

   @Test
   void stakesAPlatformAndWatchtowers() {
      List<double[]> square = List.of(new double[]{0, 0}, new double[]{96, 0}, new double[]{96, 96}, new double[]{0, 96});
      CityPlan.Wall wall = new CityPlan.Wall("palisade", square, new ArrayList<>(Collections.nCopies(4, true)), List.of(), List.of(new double[]{48, 0}));
      CityPlan plan = new CityPlan("test", "village", 0, 0, 2.75, List.of(wall), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(),
         List.of(), List.of());
      BuildPlan build = BuildPlan.of(plan, FLAT);
      Map<Long, ChunkWork.Block> at = new HashMap<>();
      for (int cx = -1; cx <= 7; cx++) {
         for (int cz = -1; cz <= 7; cz++) {
            for (ChunkWork.Block k : build.chunk(cx, cz, REAL).blocks) {
               at.put(key(k.x(), k.y(), k.z()), k);
            }
         }
      }

      // The stakes: logs only (no fence tips), their tops uneven along the west side.
      TreeSet<Integer> tops = new TreeSet<>();
      for (int z = 10; z < 86; z++) {
         for (int x = -1; x <= 0; x++) {
            int top = 70;
            while (at.get(key(x, top + 1, z)) != null && at.get(key(x, top + 1, z)).material() == Material.PALISADE) {
               top++;
            }

            if (top > 70) {
               tops.add(top);
            }
         }
      }

      assertTrue(tops.size() >= 2 && tops.first() >= 75, "the stakes' tops: " + tops);
      int walk = 0;
      int ladders = 0;
      for (ChunkWork.Block k : at.values()) {
         assertTrue(k.material() != Material.PALISADE_TIP, "a fence on a stake at " + k.x() + " " + k.y() + " " + k.z());
         walk += k.material() == Material.TIMBER && k.y() == 74 ? 1 : 0;
         // A ladder up to the platform: from the ground to the walk's height, a stake behind it.
         if (k.material() == Material.LADDER && k.y() == 74 && at.get(key(k.x(), 75, k.z())) == null) {
            ladders++;
            for (int y = 71; y <= 74; y++) {
               ChunkWork.Block rung = at.get(key(k.x(), y, k.z()));
               assertTrue(rung != null && rung.material() == Material.LADDER, "the ladder at " + k.x() + " " + k.z() + " at " + y);
            }
         }
      }

      // Two blocks wide along most of the 384 blocks of palisade (not across the gateway).
      assertTrue(walk >= 500, walk + " planks of fighting platform");
      assertTrue(ladders >= 4, ladders + " ladders up to the platform");

      // The watchtowers: a platform three above the stakes with a rail, on four posts, a ladder up to it.
      int towers = 0;
      for (WallLayout.Tower t : build.walls.towers) {
         assertEquals(WallLayout.Kind.PALISADE, t.kind());
         towers++;
         int mx = (int)Math.floor(t.x());
         int mz = (int)Math.floor(t.z());
         int floor = 0;
         int rail = 0;
         int rungs = 0;
         int posts = 0;
         for (int x = mx - 3; x <= mx + 3; x++) {
            for (int z = mz - 3; z <= mz + 3; z++) {
               ChunkWork.Block post = at.get(key(x, t.top() + 1, z));
               posts += post != null && post.material() == Material.PALISADE ? 1 : 0;
               ChunkWork.Block k = at.get(key(x, t.top(), z));
               floor += k != null && k.material() == Material.TIMBER ? 1 : 0;
               ChunkWork.Block r = at.get(key(x, t.top() + 1, z));
               rail += r != null && r.material() == Material.TIMBER_RAIL ? 1 : 0;
               boolean ladder = true;
               for (int y = 71; y <= t.top(); y++) {
                  ChunkWork.Block l = at.get(key(x, y, z));
                  ladder &= l != null && l.material() == Material.LADDER;
               }

               rungs += ladder ? 1 : 0;
            }
         }

         assertEquals(78, t.top(), "three above the stakes");
         assertTrue(floor >= 20, "the watchtower at " + mx + " " + mz + ": " + floor + " planks of platform");
         assertTrue(rail >= 10, "the watchtower at " + mx + " " + mz + ": " + rail + " rails");
         assertEquals(1, rungs, "the watchtower at " + mx + " " + mz + ": a ladder from the ground to its platform");
         assertEquals(4, posts, "the watchtower at " + mx + " " + mz + ": its corner posts, up through the rail");
      }

      assertTrue(towers >= 2, towers + " watchtowers");
   }

   /**
    * The pillagers' palisade (1.0's, the user's pick citadel_4): on an outpost's plan the same line gives dark stakes
    * (PILLAGER_STAKE, no village logs or fence tips), a fence and a bar on each outer stake, and ominous banners outside
    * it facing out; a village's keeps its own (the test above).
    */
   @Test
   void slantedPlatformTwoWide() {
      // (On a wall at 45 degrees the platform's two rows fell on one block: 1f.8. A diamond, its sides about 68 long.)
      List<double[]> diamond = List.of(new double[]{48, 0}, new double[]{96, 48}, new double[]{48, 96}, new double[]{0, 48});
      CityPlan.Wall wall = new CityPlan.Wall("palisade", diamond, new ArrayList<>(Collections.nCopies(4, true)), List.of(), List.of(new double[]{24, 24}));
      CityPlan plan = new CityPlan("test", "outpost", 0, 0, 2.75, List.of(wall), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(),
         List.of(), List.of());
      BuildPlan build = BuildPlan.of(plan, FLAT);
      int walk = 0;
      for (int cx = -1; cx <= 7; cx++) {
         for (int cz = -1; cz <= 7; cz++) {
            for (ChunkWork.Block k : build.chunk(cx, cz, REAL).blocks) {
               walk += k.material() == Material.TIMBER && k.y() == 76 ? 1 : 0;
            }
         }
      }

      double sides = 4 * Math.hypot(48, 48);
      System.out.println("PalisadeTest: slanted platform " + walk + " planks along " + (int)sides + " blocks of wall");
      // (Two blocks across a wall at 45 degrees take about 2 x 1.41 blocks of the grid per block along it; less the gates and towers.)
      assertTrue(walk >= sides * 2.0, walk + " platform planks along " + (int)sides + " blocks of slanted wall");
   }

   @Test
   void pillagersSpikedWithBanners() {
      List<double[]> square = List.of(new double[]{0, 0}, new double[]{96, 0}, new double[]{96, 96}, new double[]{0, 96});
      CityPlan.Wall wall = new CityPlan.Wall("palisade", square, new ArrayList<>(Collections.nCopies(4, true)), List.of(), List.of(new double[]{48, 0}));
      CityPlan plan = new CityPlan("test", "outpost", 0, 0, 2.75, List.of(wall), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(),
         List.of(), List.of());
      BuildPlan build = BuildPlan.of(plan, FLAT);
      int stakes = 0;
      int village = 0;
      int spikes = 0;
      int bars = 0;
      int banners = 0;
      int out = 0;
      int walkHigh = 0;
      int walkOld = 0;
      for (int cx = -1; cx <= 7; cx++) {
         for (int cz = -1; cz <= 7; cz++) {
            for (ChunkWork.Block k : build.chunk(cx, cz, REAL).blocks) {
               stakes += k.material() == Material.PILLAGER_STAKE ? 1 : 0;
               walkHigh += k.material() == Material.TIMBER && k.y() == 76 ? 1 : 0;
               walkOld += k.material() == Material.TIMBER && k.y() == 74 ? 1 : 0;
               village += k.material() == Material.PALISADE || k.material() == Material.PALISADE_TIP ? 1 : 0;
               spikes += k.material() == Material.PILLAGER_SPIKE ? 1 : 0;
               bars += k.material() == Material.PILLAGER_SPIKE_BAR ? 1 : 0;
               if (k.material() == Material.OMINOUS_BANNER) {
                  banners++;
                  // Outside the square, facing away from it (0 north, 1 east, 2 south, 3 west).
                  boolean ok = k.z() < 0 && k.facing() == 0 || k.x() > 96 && k.facing() == 1 || k.z() > 96 && k.facing() == 2 || k.x() < 0 && k.facing() == 3;
                  out += ok ? 1 : 0;
               }
            }
         }
      }

      System.out.println("PalisadeTest: pillagers' palisade " + stakes + " stakes, " + spikes + " spikes, " + bars + " bars, " + banners + " banners ("
         + out + " outside facing out), " + village + " village logs");
      assertTrue(stakes > 300 && village == 0, stakes + " pillager stakes, " + village + " village logs");
      assertTrue(spikes > 300 && spikes == bars, spikes + " spikes, " + bars + " bars");
      // (The fighting platform two wide and two above the old one, a block over the stakes' line top: the 34th list's 1f.8.)
      System.out.println("PalisadeTest: pillagers' platform " + walkHigh + " planks at 76, " + walkOld + " at 74");
      assertTrue(walkHigh >= 2 * 4 * 80 && walkOld == 0, walkHigh + " platform planks at 76, " + walkOld + " at 74");

      assertTrue(banners >= 16 && banners <= 30 && out == banners, banners + " banners, " + out + " outside facing out");
   }
   /**
    * 1.0's heavy palisade: two in five pillager outposts and war camps a palisade three logs thick (per site, the plan's
    * own hash), never a village's. On a heavy one the spikes, bars and banners stay on its outermost row and outside it,
    * and the gate still opens through all three rows.
    */
   @Test
   void heavyPalisadesThreeThick() {
      List<double[]> square = List.of(new double[]{0, 0}, new double[]{96, 0}, new double[]{96, 96}, new double[]{0, 96});
      CityPlan.Wall wall = new CityPlan.Wall("palisade", square, new ArrayList<>(Collections.nCopies(4, true)), List.of(), List.of(new double[]{48, 0}));
      int heavyOutposts = 0;
      int heavyWarCamps = 0;
      int heavyVillages = 0;
      CityPlan heavy = null;
      CityPlan thin = null;
      for (int i = 0; i < 200; i++) {
         CityPlan outpost = plan("outpost", i, wall);
         boolean h = WallLayout.heavy(outpost);
         heavyOutposts += h ? 1 : 0;
         heavyWarCamps += WallLayout.heavy(plan("war_camp", i, wall)) ? 1 : 0;
         heavyVillages += WallLayout.heavy(plan("village", i, wall)) ? 1 : 0;
         if (h && heavy == null) {
            heavy = outpost;
         } else if (!h && thin == null) {
            thin = outpost;
         }
      }

      System.out.println("PalisadeTest: heavy palisades " + heavyOutposts + " of 200 outposts, " + heavyWarCamps + " of 200 war camps, " + heavyVillages
         + " of 200 villages");
      assertTrue(heavyOutposts >= 60 && heavyOutposts <= 100 && heavyWarCamps >= 60 && heavyWarCamps <= 100, heavyOutposts + " / " + heavyWarCamps + " heavy");
      assertTrue(heavyVillages == 0, heavyVillages + " heavy village palisades");
      int[] h = count(heavy);
      int[] t = count(thin);
      System.out.println("PalisadeTest: heavy " + h[0] + " stakes, " + h[1] + " spikes (" + h[2] + " off the outer row), " + h[3] + " banners (" + h[4]
         + " outside facing out), " + h[5] + " in the gate; thin " + t[0] + " stakes, " + t[1] + " spikes");
      assertTrue(h[0] > t[0] * 1.7, h[0] + " heavy stakes against " + t[0]);
      assertTrue(h[1] > 300 && h[2] == 0 && Math.abs(h[1] - t[1]) < t[1] * 0.2, h[1] + " spikes, " + h[2] + " off the outer row (thin " + t[1] + ")");
      assertTrue(h[3] >= 16 && h[3] <= 30 && h[4] == h[3], h[3] + " banners, " + h[4] + " outside facing out");
      assertTrue(h[5] == 0 && t[5] == 0, h[5] + " / " + t[5] + " stakes in the gate");
   }

   private static CityPlan plan(String tier, int i, CityPlan.Wall wall) {
      return new CityPlan("test", tier, i * 7, 0, 2.75, List.of(wall), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(),
         List.of());
   }

   /** Stakes, spikes, spikes off the outermost row, banners, banners outside facing out, stakes in the gate's way. */
   private static int[] count(CityPlan plan) {
      BuildPlan build = BuildPlan.of(plan, FLAT);
      int[] r = new int[6];
      for (int cx = -1; cx <= 7; cx++) {
         for (int cz = -1; cz <= 7; cz++) {
            for (ChunkWork.Block k : build.chunk(cx, cz, REAL).blocks) {
               // (A heavy line's outermost row: 1.5 out from the line, the cell 97 on the east, -2 on the west.)
               boolean rim = k.x() >= 97 || k.x() <= -2 || k.z() >= 97 || k.z() <= -2;

               if (k.material() == Material.PILLAGER_STAKE) {
                  r[0]++;
                  // (In the way through, under the gate's lintel at 76.)
                  r[5] += Math.abs(k.x() + 0.5 - 48) <= 1.0 && k.z() >= -2 && k.z() <= 1 && k.y() <= 74 ? 1 : 0;
               }

               if (k.material() == Material.PILLAGER_SPIKE) {
                  r[1]++;
                  r[2] += WallLayout.heavy(plan) && !rim ? 1 : 0;
               }

               if (k.material() == Material.OMINOUS_BANNER) {
                  r[3]++;
                  boolean ok = k.z() < 0 && k.facing() == 0 || k.x() > 96 && k.facing() == 1 || k.z() > 96 && k.facing() == 2 || k.x() < 0 && k.facing() == 3;
                  r[4] += ok ? 1 : 0;
               }
            }
         }
      }

      return r;
   }
}
