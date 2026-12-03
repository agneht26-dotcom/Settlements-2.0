/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The kingdoms (the 36th list's 1h.3; the user's picks of 2026-11-25, docs/picks/kingdoms-2026-11-25.json): a capital
 * about every 12 km, the plan radius 12000 (a square 24 km across, about four kingdoms), capitals, cities and towns a
 * quarter as many for the area as before and the smaller settlements half. The capitals all placed first, aimed at a 2 x 2
 * grid ("2x2, none at spawn", as the mock-up B), none nearer another than Atlas.capitalApart. Writes the sites to
 * build/kingdoms/ for the map pictures (tools/claude/kingdom_atlas.py).
 */
class KingdomsTest {
   static final double HALF = 12000.0;

   static Atlas plan(Atlas.Options o) {
      o.half = HALF;
      return Atlas.plan(new SyntheticTerrain(SyntheticTerrain.Kind.HILLS, 3, HALF + 200.0), 42L, o);
   }

   @Test
   void capitalsSpreadApart() throws IOException {
      long t0 = System.nanoTime();
      Atlas.Options o = new Atlas.Options();
      Atlas atlas = plan(o);
      long ms = (System.nanoTime() - t0) / 1_000_000L;
      List<Atlas.Site> caps = new ArrayList<>();
      Map<Tier, Integer> count = new EnumMap<>(Tier.class);
      for (Atlas.Site s : atlas.sites) {
         count.merge(s.tier(), 1, Integer::sum);
         if (s.tier() == Tier.CAPITAL) {
            caps.add(s);
         }
      }

      double nearest = Double.MAX_VALUE;
      double fromCentre = Double.MAX_VALUE;
      int quarters = 0;
      StringBuilder at = new StringBuilder();
      for (int a = 0; a < caps.size(); a++) {
         Atlas.Site s = caps.get(a);
         at.append(String.format(" %.0f,%.0f", s.x(), s.z()));
         fromCentre = Math.min(fromCentre, Math.hypot(s.x(), s.z()));
         quarters |= 1 << ((s.x() > 0.0 ? 1 : 0) + (s.z() > 0.0 ? 2 : 0));
         for (int b = a + 1; b < caps.size(); b++) {
            nearest = Math.min(nearest, Math.hypot(s.x() - caps.get(b).x(), s.z() - caps.get(b).z()));
         }
      }

      System.out.println("KingdomsTest: planned in " + ms + " ms, " + atlas.sites.size() + " sites " + count + "; capitals at" + at
         + String.format(", the nearest two %.0f apart (at least %.0f), the nearest the centre %.0f from it", nearest, Atlas.capitalApart(o), fromCentre));
      write(atlas, "hills-42.csv");
      assertEquals(4, caps.size(), "capitals");
      assertTrue(nearest >= Atlas.capitalApart(o) - 1.0, "capitals " + nearest + " apart");
      assertEquals(15, quarters, "a capital in each quarter");
      assertTrue(fromCentre > 4000.0, "none at spawn: " + fromCentre + " from the centre");
   }

   /**
    * The user's pick "B: denser near the capital" (Atlas.near): the villagers' settlements but the capitals nearer a
    * capital on the average than placed by their land alone, and the land far from every capital not left empty.
    */
   @Test
   void denserNearTheCapitals() throws IOException {
      Atlas near = plan(new Atlas.Options());
      Atlas.Options off = new Atlas.Options();
      off.nearCapital = false;
      Atlas even = plan(off);
      write(near, "hills-42.csv");
      write(even, "hills-42-even.csv");
      double[] a = spread(near);
      double[] b = spread(even);
      System.out.println(String.format("KingdomsTest: the villagers' settlements %.0f blocks from a capital on the average, %d of %d"
         + " over 6000 (by their land alone %.0f, %d of %d); within 3000 %d (alone %d)", a[0], (int)a[1], (int)a[2], b[0], (int)b[1],
         (int)b[2], (int)a[3], (int)b[3]));
      // (Measured 2026-11-25 with the capitals 2 x 2: 4236 against 4606, 152 within 3000 against 128, 87 over 6000 against
      // 140; the map mock-ups the user picked from, docs/previews/kingdoms/: B 4300, about 140 and 85, C (even) 4550, 120, 120.)
      assertTrue(a[0] < 0.95 * b[0], "nearer the capitals: " + a[0] + " against " + b[0]);
      assertTrue(a[3] > 1.1 * b[3], "more within 3000 of a capital: " + a[3] + " against " + b[3]);
      assertTrue(a[1] < 0.8 * b[1], "fewer far from every capital: " + a[1] + " against " + b[1]);
      assertTrue(a[1] >= 0.25 * b[1], "the far land not empty: " + a[1] + " against " + b[1]);
   }

   /** The villagers' settlements but the capitals: {mean distance from the nearest capital, how many over 6000, how many, how many within 3000}. */
   private static double[] spread(Atlas atlas) {
      List<Atlas.Site> caps = new ArrayList<>();
      for (Atlas.Site s : atlas.sites) {
         if (s.tier() == Tier.CAPITAL) {
            caps.add(s);
         }
      }

      double sum = 0.0;
      int far = 0;
      int close = 0;
      int n = 0;
      for (Atlas.Site s : atlas.sites) {
         if (s.tier().pillager || s.tier() == Tier.CAPITAL) {
            continue;
         }

         double d = Double.MAX_VALUE;
         for (Atlas.Site c : caps) {
            d = Math.min(d, Math.hypot(c.x() - s.x(), c.z() - s.z()));
         }

         sum += d;
         far += d > 6000.0 ? 1 : 0;
         close += d < 3000.0 ? 1 : 0;
         n++;
      }

      return new double[]{sum / Math.max(1, n), far, n, close};
   }

   static void write(Atlas atlas, String name) throws IOException {
      Path dir = Path.of("build", "kingdoms");
      Files.createDirectories(dir);
      StringBuilder out = new StringBuilder("tier,x,z,reach\n");
      out.append("half,").append(atlas.half).append(",").append(atlas.centreX).append(",").append(atlas.centreZ).append("\n");
      for (Atlas.Site s : atlas.sites) {
         out.append(s.tier().id).append(",").append(Math.round(s.x())).append(",").append(Math.round(s.z())).append(",").append(Math.round(s.reach())).append("\n");
      }

      Files.writeString(dir.resolve(name), out.toString());
   }
}
