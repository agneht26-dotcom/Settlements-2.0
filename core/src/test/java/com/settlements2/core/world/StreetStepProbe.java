/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/**
 * Probe (street terrace flights, the user's "Build them now" of 2026-11-19): every pair of side-by-side way columns (or a
 * way into higher open ground) two or more apart in three sample towns, with what the plan holds on both sides, grouped.
 * Run with S2_STEP_PROBE=1.
 */
class StreetStepProbe {
   private static final Set<Material> WAYS = Set.of(Material.DIRT_PATH, Material.GRAVEL, Material.COBBLE, Material.PAVING);
   /** Spots the probe found (way columns three or more apart, side by side), dumped as windows. */
   private static final Map<String, int[][]> SPOTS = Map.of("town-river-2", new int[][]{{55, 70, -54}, {59, 70, -51}}, "city-river-1", new int[][]{{-302, 66, -60}, {-72, 64, 63}});
   private static final Set<Material> BUILT = Set.of(Material.FOUNDATION, Material.FOUNDATION_LANDMARK, Material.MARKER, Material.MARKER_LANDMARK,
      Material.MARKER_SHED, Material.WALL, Material.WALL_DARK, Material.WALL_MOSSY);

   @Test
   @org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable(named = "S2_STEP_PROBE", matches = "1")
   void probe() {
      Map<String, Integer> groups = new TreeMap<>();
      Map<String, String> example = new TreeMap<>();
      CastleWalls.prebuiltHere(true);
      try {
         Object[][] towns = {{Tier.TOWN, SyntheticTerrain.Kind.RIVER, 2}, {Tier.CITY, SyntheticTerrain.Kind.RIVER, 1}, {Tier.CITY, SyntheticTerrain.Kind.HILLS, 2}};
         for (Object[] t : towns) {
            Tier tier = (Tier)t[0];
            SyntheticTerrain land = new SyntheticTerrain((SyntheticTerrain.Kind)t[1], (Integer)t[2], 1200.0);
            var settled = SettlementPlanner.builtIn().plan(land, 0, 0, tier, (Integer)t[2]);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            RealGround real = new RealGround() {
               public int ground(int x, int z) { return (int)Math.round(land.height(x + 0.5, z + 0.5)); }
               public boolean water(int x, int z) { return land.water(x + 0.5, z + 0.5); }
            };
            Map<Long, ChunkWork.Column> cols = new HashMap<>();
            java.util.Set<Long> nearWall = new java.util.HashSet<>();
            int[] b = build.bounds();
            for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
               for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
                  ChunkWork work = build.chunk(cx, cz, real);
                  for (ChunkWork.Column c : work.columns) {
                     cols.put(key(c.x(), c.z()), c);
                  }

                  for (ChunkWork.Block k : work.blocks) {
                     String m = k.material().name();
                     if (m.startsWith("WALL") || m.startsWith("GATE") || m.equals("PORTCULLIS") || m.equals("WALKWAY") || m.equals("PALISADE")) {
                        for (int dx = -8; dx <= 8; dx++) {
                           for (int dz = -8; dz <= 8; dz++) {
                              nearWall.add(key(k.x() + dx, k.z() + dz));
                           }
                        }
                     }
                  }
               }
            }

            String town = tier.id + "-" + ((SyntheticTerrain.Kind)t[1]).name().toLowerCase() + "-" + t[2];
            // (Windows round chosen spots, for tools/claude/terrace_sample.py: the user's visual reference.)
            for (int[] spot : SPOTS.getOrDefault(town, new int[0][])) {
               StringBuilder d = new StringBuilder("# sample " + spot[0] + " " + spot[1] + " " + spot[2] + "\n");
               for (ChunkWork.Column c : cols.values()) {
                  if (Math.abs(c.x() - spot[0]) <= 16 && Math.abs(c.z() - spot[2]) <= 16) {
                     d.append("C ").append(c.x()).append(' ').append(c.y()).append(' ').append(c.z()).append(' ').append(c.top()).append('\n');
                  }
               }
               for (int cx = Math.floorDiv(spot[0] - 16, 16); cx <= Math.floorDiv(spot[0] + 16, 16); cx++) {
                  for (int cz = Math.floorDiv(spot[2] - 16, 16); cz <= Math.floorDiv(spot[2] + 16, 16); cz++) {
                     for (ChunkWork.Block k : build.chunk(cx, cz, real).blocks) {
                        if (Math.abs(k.x() - spot[0]) <= 16 && Math.abs(k.z() - spot[2]) <= 16) {
                           d.append("B ").append(k.x()).append(' ').append(k.y()).append(' ').append(k.z()).append(' ').append(k.material()).append(' ')
                              .append(k.shape()).append(' ').append(k.facing()).append('\n');
                        }
                     }
                  }
               }
               try {
                  java.nio.file.Files.createDirectories(java.nio.file.Path.of("build", "terrace-samples"));
                  java.nio.file.Files.writeString(java.nio.file.Path.of("build", "terrace-samples", "levels-" + town + "_" + spot[0] + "_" + spot[2] + ".txt"), d.toString());
               } catch (java.io.IOException ex) {
                  throw new RuntimeException(ex);
               }
            }

            // (Each template's way out: its column against the lowest way column within 3 blocks of it, off its lot.)
            for (var e : build.prebuilt.entrySet()) {
               if (e.getValue().isEmpty() || e.getValue().get().out() == null) {
                  continue;
               }

               int[] out = e.getValue().get().out();
               ChunkWork.Column o = cols.get(key(out[0], out[1]));
               CityPlan.Plot plot = build.plan.plots().get(e.getKey());
               if (o == null) {
                  continue;
               }

               int low = Integer.MAX_VALUE;
               for (int dx = -3; dx <= 3; dx++) {
                  for (int dz = -3; dz <= 3; dz++) {
                     ChunkWork.Column c = cols.get(key(out[0] + dx, out[1] + dz));
                     if (c != null && WAYS.contains(c.top()) && !Shapes.inside(plot.outline(), c.x() + 0.5, c.z() + 0.5)) {
                        low = Math.min(low, c.y());
                     }
                  }
               }

               String g = "template out: " + (low == Integer.MAX_VALUE ? "no way within 3" : "over the way by " + Math.max(-1, Math.min(4, o.y() - low)));
               groups.merge(g, 1, Integer::sum);
               if (low != Integer.MAX_VALUE && o.y() - low >= 2) {
                  example.merge(g, town + " " + plot.landmark() + " " + out[0] + " " + o.y() + " " + out[1], (a, c) -> a.length() > 300 ? a : a + "; " + c);
               } else {
                  example.putIfAbsent(g, town + " " + plot.landmark());
               }
            }
            for (ChunkWork.Column w : cols.values()) {
               if (!WAYS.contains(w.top()) || w.y() < land.seaLevel() || nearWall.contains(key(w.x(), w.z()))) {
                  continue;
               }

               for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                  ChunkWork.Column n = cols.get(key(w.x() + d[0], w.z() + d[1]));
                  if (n == null || n.y() - w.y() < 2 || BUILT.contains(n.top())) {
                     continue;
                  }

                  String g = (WAYS.contains(n.top()) ? "way-way " : "way-open ") + (n.y() - w.y() >= 3 ? "3+" : "2") + ": low " + what(build, w.x(), w.z(), w.y())
                     + " | high " + what(build, n.x(), n.z(), n.y());
                  groups.merge(g, 1, Integer::sum);
                  example.putIfAbsent(g, town + " " + w.x() + " " + w.y() + " " + w.z() + " -> " + n.x() + " " + n.y() + " " + n.z());
               }
            }
         }
      } finally {
         CastleWalls.prebuiltHere(false);
      }

      StringBuilder s = new StringBuilder("StreetStepProbe:");
      groups.entrySet().stream().sorted((a, c) -> c.getValue() - a.getValue()).forEach(e -> s.append(String.format("%n  %4d  %s   e.g. %s", e.getValue(), e.getKey(), example.get(e.getKey()))));
      System.out.println(s);
   }

   /** The plan at a column: its kind, whether the built height is the plan's target there, and the lot it is on. */
   private static String what(BuildPlan build, int x, int z, int y) {
      double px = x + 0.5;
      double pz = z + 0.5;
      String[] kinds = {"natural", "street", "lot", "farm", "water"};
      int k = build.ground.kind(px, pz);
      long t = Math.round(build.ground.target(px, pz));
      StringBuilder s = new StringBuilder(k >= 0 && k < kinds.length ? kinds[k] : "kind" + k);
      s.append(t == y ? " =target" : t > y ? " under target" : " over target");
      s.append(build.ground.ramp(px, pz) ? " ramp" : "");
      for (CityPlan.Plot p : build.plan.plots()) {
         if (Shapes.inside(p.outline(), px, pz)) {
            s.append(" on ").append(p.use()).append(p.footprint() != null && Shapes.inside(p.footprint(), px, pz) ? " footprint" : "");
            break;
         }
      }

      return s.toString();
   }

   private static long key(int x, int z) {
      return ((long)x << 32) ^ (z & 0xffffffffL);
   }
}
