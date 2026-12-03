/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.*;
import org.junit.jupiter.api.Test;

/**
 * 0y.28 (the user, 2026-10-29): "structures inside a closed wall without any gate to get in." Every wall's standing
 * sections are drawn on a block grid with a gap at each gate; a walk in from outside must reach every building plot.
 * (2026-10-31: 36 plans, plains and river, town to capital, seeds 1-6: none shut in; kept to two seeds a kind.)
 */
class ShutInTest {
   @Test
   void everyPlotCanBeWalkedTo() {
      StringBuilder bad = new StringBuilder();
      for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.PLAINS, SyntheticTerrain.Kind.RIVER}) {
         for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY, Tier.CAPITAL}) {
            for (int seed = 1; seed <= 2; seed++) {
               SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 900.0);
               CityPlan plan = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed).blocks();
               String r = shut(plan);
               System.out.println("ShutInTest " + kind + "/" + tier + "/" + seed + ": " + r);
               if (!r.startsWith("ok")) bad.append("\n").append(kind).append("/").append(tier).append("/").append(seed).append(": ").append(r);
            }
         }
      }
      System.out.println("ShutInTest summary:" + (bad.length() == 0 ? " none shut in" : bad));
      assertTrue(bad.length() == 0, "plots no walk from outside reaches:" + bad);
   }

   static String shut(CityPlan plan) {
      double minX = Double.MAX_VALUE, minZ = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;
      for (CityPlan.Wall w : plan.walls()) for (double[] p : w.line()) {
         minX = Math.min(minX, p[0]); maxX = Math.max(maxX, p[0]); minZ = Math.min(minZ, p[1]); maxZ = Math.max(maxZ, p[1]);
      }
      if (plan.walls().isEmpty()) return "ok (no walls)";
      int x0 = (int)Math.floor(minX) - 8, z0 = (int)Math.floor(minZ) - 8;
      int w = (int)Math.ceil(maxX) + 8 - x0, h = (int)Math.ceil(maxZ) + 8 - z0;
      boolean[] wall = new boolean[w * h];
      for (CityPlan.Wall wl : plan.walls()) {
         List<double[]> line = wl.line();
         int n = line.size();
         for (int i = 0; i < n; i++) {
            if (wl.sections() != null && i < wl.sections().size() && !wl.sections().get(i)) continue;
            double[] a = line.get(i), b = line.get((i + 1) % n);
            double len = Math.hypot(b[0] - a[0], b[1] - a[1]);
            for (double t = 0; t <= len; t += 0.25) {
               double x = a[0] + (b[0] - a[0]) * t / len, z = a[1] + (b[1] - a[1]) * t / len;
               for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                  int gx = (int)Math.floor(x) + dx - x0, gz = (int)Math.floor(z) + dz - z0;
                  if (gx >= 0 && gz >= 0 && gx < w && gz < h) wall[gz * w + gx] = true;
               }
            }
         }
      }
      for (CityPlan.Wall wl : plan.walls()) for (double[] g : wl.gates()) {
         for (int dx = -4; dx <= 4; dx++) for (int dz = -4; dz <= 4; dz++) {
            int gx = (int)Math.floor(g[0]) + dx - x0, gz = (int)Math.floor(g[1]) + dz - z0;
            if (gx >= 0 && gz >= 0 && gx < w && gz < h) wall[gz * w + gx] = false;
         }
      }
      boolean[] seen = new boolean[w * h];
      ArrayDeque<Integer> q = new ArrayDeque<>();
      q.add(0);
      seen[0] = true;
      while (!q.isEmpty()) {
         int c = q.poll(), cx = c % w, cz = c / w;
         int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
         for (int[] d : dirs) {
            int nx = cx + d[0], nz = cz + d[1];
            if (nx < 0 || nz < 0 || nx >= w || nz >= h) continue;
            int k = nz * w + nx;
            if (!seen[k] && !wall[k]) { seen[k] = true; q.add(k); }
         }
      }
      Map<String, Integer> shut = new TreeMap<>();
      StringBuilder where = new StringBuilder();
      int checked = 0;
      for (CityPlan.Plot p : plan.plots()) {
         List<double[]> o = p.footprint() != null && !p.footprint().isEmpty() ? p.footprint() : p.outline();
         if (o == null || o.isEmpty()) continue;
         double cx = 0, cz = 0;
         for (double[] v : o) { cx += v[0]; cz += v[1]; }
         cx /= o.size(); cz /= o.size();
         int gx = (int)Math.floor(cx) - x0, gz = (int)Math.floor(cz) - z0;
         if (gx < 0 || gz < 0 || gx >= w || gz >= h) continue;
         checked++;
         // A plot's middle may sit on a wall line (a wall-side lot): look round it.
         boolean reached = false;
         for (int r = 0; r <= 3 && !reached; r++) for (int dx = -r; dx <= r && !reached; dx++) for (int dz = -r; dz <= r; dz++) {
            int x = gx + dx, z = gz + dz;
            if (x >= 0 && z >= 0 && x < w && z < h && seen[z * w + x]) { reached = true; break; }
         }
         if (!reached) {
            String what = p.landmark() != null ? p.landmark() : p.use();
            shut.merge(what, 1, Integer::sum);
            if (where.length() < 400) where.append(" ").append(what).append("@").append((int)cx).append(",").append((int)cz).append(" ward ").append(p.ward());
         }
      }
      return (shut.isEmpty() ? "ok " : "SHUT ") + checked + " plots, walls " + plan.walls().size() + " " + shut + where;
   }
}
