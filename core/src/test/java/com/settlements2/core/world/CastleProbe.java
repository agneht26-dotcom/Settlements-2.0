/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The castle probe (Castles v2, step 2): settlements of every size with a castle on every test terrain and four seeds,
 * each planned as the game plans it, its castle wall looked at: whether a castle building stands inside (the 26th list's
 * 0x.11, "there are castles still not spawning in some settlements": a coastal town's wall with nothing in it), and
 * whether its gate looks toward the town and nothing walls it in (0x.42, "some castles entrance gate is blocked by a
 * wall"). Writes `build/claude/probe.txt`; run with `./gradlew :core:castleProbe`, kept out of the normal run (tag
 * "probe"). The faults it finds become plain tests.
 */
@Tag("probe")
class CastleProbe {
   private static final Tier[] TIERS = {Tier.MARKET_TOWN, Tier.TOWN, Tier.CITY, Tier.CAPITAL};
   private static final int[][] WAYS = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};

   @Test
   void probeCastles() throws Exception {
      // (-Ps2.prebuilt=true: the world's way, each castle a template; how many places no template fitted, P10c5.)
      boolean pre = Boolean.getBoolean("s2.prebuilt");
      CastleWalls.prebuiltHere(pre);
      CastleTemplate.TOO_BIG.set(0);
      List<String> lines = Collections.synchronizedList(new ArrayList<>());
      List<String> faults = Collections.synchronizedList(new ArrayList<>());
      ExecutorService pool = Executors.newFixedThreadPool(Math.min(14, Runtime.getRuntime().availableProcessors()));
      List<Future<?>> jobs = new ArrayList<>();
      for (Tier tier : TIERS) {
         for (SyntheticTerrain.Kind kind : SyntheticTerrain.Kind.values()) {
            for (int seed = 1; seed <= 4; seed++) {
               int s = seed;
               jobs.add(pool.submit(() -> {
                  // (The switch is the thread's own since the shared test JVM, 2026-11-09: set in each job, or the pool's
                  // threads planned procedural castles with -Ps2.prebuilt=true; found 2026-11-12.)
                  CastleWalls.prebuiltHere(pre);
                  try {
                     probe(tier, kind, s, lines, faults);
                  } finally {
                     CastleWalls.prebuiltHere(false);
                  }

                  return null;
               }));
            }
         }
      }

      for (Future<?> f : jobs) {
         f.get();
      }

      pool.shutdown();
      if (CastleWalls.prebuilt()) {
         lines.add("~ prebuilt: " + CastleTemplate.TOO_BIG.get() + " castle places smaller than every template of their shape (the smallest taken)");
      }

      CastleWalls.prebuiltHere(false);
      Collections.sort(lines);
      Collections.sort(faults);
      List<String> out = new ArrayList<>(faults);
      out.add(0, faults.size() + " faults in " + lines.size() + " settlements:");
      out.add("");
      out.addAll(lines);
      File f = new File(System.getProperty("s2.renders", "build/claude/renders")).getParentFile();
      f.mkdirs();
      Files.write(new File(f, "probe.txt").toPath(), out);
      out.subList(0, faults.size() + 1).forEach(l -> System.out.println("CastleProbe: " + l));
   }

   /**
    * P10c7, a template castle meeting its town: the town's plots that reach onto a column the castle owns (a house cut),
    * and the ground's steps over 3 blocks where an owned column meets one of the town's (water on neither side), from the
    * chunks round its wall.
    */
   private static String meeting(BuildPlan build, CityPlan plan, Castles c, SyntheticTerrain terrain, List<String> faults, String at) {
      RealGround real = CastleTemplateTest.real(terrain);
      double[] box = Shapes.box(c.line);
      int x0 = (int)Math.floor(box[0]) - 12;
      int z0 = (int)Math.floor(box[1]) - 12;
      int x1 = (int)Math.ceil(box[2]) + 12;
      int z1 = (int)Math.ceil(box[3]) + 12;
      java.util.Map<Long, ChunkWork.Column> cols = new java.util.HashMap<>();
      for (int cx = Math.floorDiv(x0, 16); cx <= Math.floorDiv(x1, 16); cx++) {
         for (int cz = Math.floorDiv(z0, 16); cz <= Math.floorDiv(z1, 16); cz++) {
            boolean near = false;
            for (int x = cx * 16; x < cx * 16 + 16 && !near; x += 3) {
               for (int z = cz * 16; z < cz * 16 + 16 && !near; z += 3) {
                  near = Shapes.edge(x + 0.5, z + 0.5, c.line) < 14.0;
               }
            }

            if (!near) {
               continue;
            }

            for (ChunkWork.Column col : build.chunk(cx, cz, real).columns) {
               cols.put(((long)col.x() << 32) ^ (col.z() & 0xffffffffL), col);
            }
         }
      }

      int steps = 0;
      int most = 0;
      String where = "";
      int[][] ways = {{1, 0}, {0, 1}};
      for (int x = x0; x < x1; x++) {
         for (int z = z0; z < z1; z++) {
            for (int[] w : ways) {
               int nx = x + w[0];
               int nz = z + w[1];
               boolean a = c.owns(x, z);
               if (a == c.owns(nx, nz) || Shapes.edge(x + 0.5, z + 0.5, c.line) > 13.0) {
                  continue;
               }

               ChunkWork.Column p = cols.get(((long)x << 32) ^ (z & 0xffffffffL));
               ChunkWork.Column q = cols.get(((long)nx << 32) ^ (nz & 0xffffffffL));
               if (p == null || q == null || p.top() == Material.WATER || q.top() == Material.WATER || real.water(x, z) || real.water(nx, nz)) {
                  continue;
               }

               int d = Math.abs(p.y() - q.y());
               if (d > 3) {
                  steps++;
                  if (d > most) {
                     most = d;
                     where = x + " " + z + (a ? " castle " : " town ") + p.top() + " y" + p.y() + " / " + q.top() + " y" + q.y();
                  }
               }
            }
         }
      }

      int cut = 0;
      for (CityPlan.Plot plot : plan.plots()) {
         if ("citadel".equals(plot.landmark()) || plot.outline().size() < 3) {
            continue;
         }

         double[] pb = Shapes.box(plot.outline());
         boolean inside = true;
         boolean on = false;
         for (int x = (int)Math.floor(pb[0]); x <= pb[2] && !(on && !inside); x++) {
            for (int z = (int)Math.floor(pb[1]); z <= pb[3]; z++) {
               if (Shapes.inside(plot.outline(), x + 0.5, z + 0.5)) {
                  boolean o = c.owns(x, z);
                  on |= o;
                  inside &= Shapes.inside(c.line, x + 0.5, z + 0.5);
               }
            }
         }

         cut += on && !inside ? 1 : 0;
      }

      if (cut > 0) {
         faults.add(at + ": " + cut + " town plot(s) reach onto the castle template's columns (P10c7)");
      }

      return String.format(", meeting: %d steps over 3 (most %d at %s), %d plots cut", steps, most, where, cut);
   }

   static void probe(Tier tier, SyntheticTerrain.Kind kind, int seed, List<String> lines, List<String> faults) {
      String at = tier.id + " " + kind + " " + seed;
      SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 1000.0);
      CastleTemplate.SHORT.remove();
      var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
      CityPlan plan = settled.blocks();
      BuildPlan build = BuildPlan.of(plan, settled.land());
      int walls = 0;
      for (CityPlan.Wall w : plan.walls()) {
         walls += "castle".equals(w.kind()) && w.line().size() >= 3 ? 1 : 0;
      }

      List<Castles> castles = build.castles();
      StringBuilder line = new StringBuilder(at + ": " + walls + " castle wall(s), " + castles.size() + " castle(s)");
      if (walls > castles.size()) {
         faults.add(at + ": a castle wall with no castle in it (" + walls + " walls, " + castles.size() + " castles)");
      }

      for (Castles c : castles) {
         if (c.shell == null) {
            faults.add(at + ": a castle wall with no castle building (0x.11)");
            line.append(", one without a building");
            continue;
         }

         if (c.placing != null) {
            line.append(", template " + c.placing.variant() + " turn " + c.placing.turn());
            line.append(meeting(build, plan, c, terrain, faults, at));
            Double shortBy = CastleTemplate.SHORT.get();
            if (shortBy != null) {
               line.append(String.format(", NO TEMPLATE FITS (its wall %.1f over the place's)", shortBy));
            }
         }

         PolygonCastle p = c.shell.c;
         // The gate's way out against the way to the town's middle.
         double dx = plan.centreX() - p.cx;
         double dz = plan.centreZ() - p.cz;
         double len = Math.hypot(dx, dz);
         int[] out = WAYS[p.front];
         double cos = len < 1.0 ? 1.0 : (out[0] * dx + out[1] * dz) / len;
         line.append(String.format(", %s %.0f across (extent %.0f), gate cos %.2f", p.stretch > 0.0 ? "oblong" : p.n + "-gon", 2 * p.radius, p.extent(), cos));
         if (cos < 0.0) {
            faults.add(at + String.format(": the castle gate looks away from the town (cos %.2f, 0x.42)", cos));
         }

         // Another wall's built stretch across the way out of the castle gate (24 blocks), away from that wall's gates.
         double[] g = c.gate;
         if (g != null) {
            double[] far = {g[0] + out[0] * 24.0, g[1] + out[1] * 24.0};
            double[] near = {g[0] + out[0] * 3.0, g[1] + out[1] * 3.0};
            for (CityPlan.Wall w : plan.walls()) {
               if ("castle".equals(w.kind())) {
                  continue;
               }

               List<double[]> l = w.line();
               for (int i = 0; i + 1 < l.size(); i++) {
                  if (i < w.sections().size() && !w.sections().get(i)) {
                     continue;
                  }

                  double[] hit = cross(near, far, l.get(i), l.get(i + 1));
                  if (hit == null) {
                     continue;
                  }

                  boolean gap = false;
                  for (double[] wg : w.gates()) {
                     gap |= Math.hypot(wg[0] - hit[0], wg[1] - hit[1]) < 5.0;
                  }

                  if (!gap) {
                     faults.add(at + String.format(": a %s wall across the castle gate's way at %.0f, %.0f (0x.42)", w.kind(), hit[0], hit[1]));
                  }
               }
            }
         }
      }

      lines.add(line.toString());
   }

   /** Where segments a-b and c-d cross, or null. */
   static double[] cross(double[] a, double[] b, double[] c, double[] d) {
      double rx = b[0] - a[0];
      double rz = b[1] - a[1];
      double sx = d[0] - c[0];
      double sz = d[1] - c[1];
      double den = rx * sz - rz * sx;
      if (Math.abs(den) < 1e-9) {
         return null;
      }

      double t = ((c[0] - a[0]) * sz - (c[1] - a[1]) * sx) / den;
      double u = ((c[0] - a[0]) * rz - (c[1] - a[1]) * rx) / den;
      return t < 0.0 || t > 1.0 || u < 0.0 || u > 1.0 ? null : new double[]{a[0] + rx * t, a[1] + rz * t};
   }
}
