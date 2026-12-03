/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import com.settlements2.core.world.BuildPlan;
import com.settlements2.core.world.GroundPlan;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The 36th list's 1h.37 ("Big road to the gate"): a city's gate road that a royal road joins is paved as that road to
 * the gate (GateStretch), one a lane joins is left to the town; the stretch starts where the royal road ends, runs a
 * block a point to WALL_GAP short of the wall, and in the chunks (RoadChunk) never paves a lot or water, only re-tops the
 * town's streets and settled ground, and is built as any road on the open land. Saved and read back as a gate stretch.
 * Drawn top down into core/build/claude/renders/roads/gate-stretch.png.
 */
class GateStretchTest {
   @Test
   void royalRoadPavedToTheGate() throws Exception {
      SyntheticTerrain land = new SyntheticTerrain(SyntheticTerrain.Kind.HILLS, 5, 1400.0);
      var settlement = SettlementPlanner.builtIn().plan(land, 0, 0, Tier.CITY, 5);
      CityPlan plan = settlement.blocks();
      GroundPlan ground = BuildPlan.of(plan, settlement.land()).ground;
      FutureGround future = new FutureGround(land, List.of(ground));
      List<double[]> gates = new ArrayList<>();
      List<List<double[]>> walls = new ArrayList<>();
      for (CityPlan.Wall w : plan.walls()) {
         if ("outer".equals(w.kind()) && w.line().size() >= 3) {
            gates.addAll(w.gates());
            walls.add(w.line());
         }
      }

      assertTrue(!walls.isEmpty(), "a walled city");
      List<List<double[]>> gateRoads = new ArrayList<>();
      for (List<double[]> r : plan.roads()) {
         for (double[] g : gates) {
            if (r.size() >= 2 && Math.hypot(r.get(0)[0] - g[0], r.get(0)[1] - g[1]) <= GateStretch.AT_GATE && !gateRoads.contains(r)) {
               gateRoads.add(r);
            }
         }
      }

      assertTrue(gateRoads.size() >= 2, "two gate roads at least, " + gateRoads.size());
      RoadLine royal = trunk(gateRoads.get(0), RoadClass.ROYAL, future);
      RoadLine lane = trunk(gateRoads.get(1), RoadClass.LANE, future);
      List<RoadLine> stretches = GateStretch.of(plan, List.of(royal, lane), future);
      assertEquals(1, stretches.size(), "only the royal road's gate road paved");
      RoadLine s = stretches.get(0);
      assertTrue(s.gate, "a gate stretch");
      assertEquals(RoadClass.ROYAL, s.cls, "the joining road's class");
      int last = royal.size() - 1;
      assertEquals(royal.x[last], s.x[0], 1e-9, "starts where the royal road ends");
      assertEquals(royal.z[last], s.z[0], 1e-9, "starts where the royal road ends");
      double toGate = Double.MAX_VALUE;
      for (double[] g : gates) {
         toGate = Math.min(toGate, Math.hypot(s.x[s.size() - 1] - g[0], s.z[s.size() - 1] - g[1]));
      }

      assertTrue(toGate <= GateStretch.AT_GATE + GateStretch.WALL_GAP + 2.0, "reaches the gate: " + toGate);
      for (int i = 0; i < s.size(); i++) {
         assertTrue(GateStretch.clear(walls, s.x[i], s.z[i]), "clear of the wall at " + i);
         if (i > 0) {
            double step = Math.hypot(s.x[i] - s.x[i - 1], s.z[i] - s.z[i - 1]);
            assertTrue(step <= 1.0001, "a block a point: " + step + " at " + i);
         }
      }

      // (Saved and read back a gate stretch, its class kept.)
      List<RoadLine> all = RoadStore.saved(List.of(royal, s));
      RoadStore.Stored stored = RoadStore.read(RoadStore.encode(new RoadPlan.Trunk[0], all, 7L), 7L);
      assertNotNull(stored, "read back");
      assertTrue(!stored.lines().get(0).gate && stored.lines().get(1).gate, "the gate flag kept");
      assertEquals(RoadClass.ROYAL, stored.lines().get(1).cls, "its class kept");

      // In the chunks: never a lot or water; on the town's ground only re-topped paving; out on the land a road.
      RoadChunk.Land lands = new RoadChunk.Land() {
         @Override
         public int ground(int x, int z) {
            return (int)Math.round(future.height(x + 0.5, z + 0.5));
         }

         @Override
         public boolean water(int x, int z) {
            return future.water(x + 0.5, z + 0.5);
         }
      };
      RoadChunk.Town town = (x, z) -> town(ground, x, z);
      RoadChunk.Owner owner = (x, z) -> town(ground, x, z) >= RoadChunk.STREET;
      List<RoadLine> lines = List.of(royal, s);
      Map<Long, RoadChunk.Column> cols = new HashMap<>();
      int minX = Integer.MAX_VALUE;
      int minZ = Integer.MAX_VALUE;
      int maxX = Integer.MIN_VALUE;
      int maxZ = Integer.MIN_VALUE;
      for (int i = 0; i < s.size(); i++) {
         minX = Math.min(minX, (int)Math.floor(s.x[i]) - 16);
         minZ = Math.min(minZ, (int)Math.floor(s.z[i]) - 16);
         maxX = Math.max(maxX, (int)Math.floor(s.x[i]) + 16);
         maxZ = Math.max(maxZ, (int)Math.floor(s.z[i]) + 16);
      }

      int kept = 0;
      int retopped = 0;
      int free = 0;
      int streetBuilt = 0;
      for (int cx = Math.floorDiv(minX, 16); cx <= Math.floorDiv(maxX, 16); cx++) {
         for (int cz = Math.floorDiv(minZ, 16); cz <= Math.floorDiv(maxZ, 16); cz++) {
            for (RoadChunk.Column c : RoadChunk.chunk(lines, cx, cz, lands, owner, town, null, future)) {
               cols.put((long)c.x() << 32 | c.z() & 0xFFFFFFFFL, c);
               int t = town(ground, c.x(), c.z());
               kept += t == RoadChunk.KEPT ? 1 : 0;
               if (c.retop()) {
                  retopped++;
                  // (The gate stretch re-tops its paving; the band (1h.32) a trunk's paving or verge.)
                  assertTrue(c.kind() == RoadChunk.PAVED || c.kind() == RoadChunk.VERGE, "re-topped only as paving or verge");
                  assertTrue(t == RoadChunk.STREET || t == RoadChunk.SETTLED, "re-topped only on the town's ground");
               } else if (t == RoadChunk.FREE) {
                  free++;
               }

               if (t == RoadChunk.STREET && !c.retop()) {
                  streetBuilt++;
               }
            }
         }
      }

      System.out.println("gate stretch: " + s.size() + " points, " + Math.round(s.length()) + " blocks, to the gate " + Math.round(toGate) + "; columns: "
         + retopped + " re-topped on the town's ground, " + free + " on the open land, " + kept + " on a lot or water");
      assertEquals(0, kept, "no lot or water paved");
      assertEquals(0, streetBuilt, "a street claimed only by re-topping");
      assertTrue(retopped > 100, "the town's stretch re-topped: " + retopped);
      draw(ground, s, royal, cols, minX, minZ, maxX, maxZ);
   }

   /** A road of `cls` coming 200 blocks straight in to a gate road's far end, the way the gate road runs out. */
   static RoadLine trunk(List<double[]> road, RoadClass cls, FutureGround future) {
      double[] e = road.get(road.size() - 1);
      double[] p = road.get(road.size() - 2);
      double dx = e[0] - p[0];
      double dz = e[1] - p[1];
      double d = Math.hypot(dx, dz);
      int n = 201;
      double[] x = new double[n];
      double[] z = new double[n];
      double[] y = new double[n];
      for (int i = 0; i < n; i++) {
         x[i] = e[0] + dx / d * (n - 1 - i);
         z[i] = e[1] + dz / d * (n - 1 - i);
         y[i] = Math.round(future.height(x[i], z[i]) * 2.0) / 2.0;
      }

      return new RoadLine(cls, x, z, y, y.clone(), new byte[n]);
   }

   /** As the Roads mod's RoadBuilder.town: KEPT on a lot or water, STREET, SETTLED on eased ground and fields, else FREE. */
   static int town(GroundPlan g, int x, int z) {
      double px = x + 0.5;
      double pz = z + 0.5;
      if (!g.covers(px, pz)) {
         return RoadChunk.FREE;
      }

      byte k = g.kind(px, pz);
      return k == GroundPlan.LOT || k == GroundPlan.WATER ? RoadChunk.KEPT : k == GroundPlan.STREET ? RoadChunk.STREET
         : k != GroundPlan.NATURAL || g.weight(px, pz) > 0.01 ? RoadChunk.SETTLED : RoadChunk.FREE;
   }

   /** Top down, 3 px a block: the town's ground (lots red, streets grey, settled green), the paving and the lines. */
   static void draw(GroundPlan g, RoadLine s, RoadLine royal, Map<Long, RoadChunk.Column> cols, int minX, int minZ, int maxX, int maxZ) throws Exception {
      int px = 3;
      int w = (maxX - minX + 1) * px;
      int h = (maxZ - minZ + 1) * px;
      BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
      for (int x = minX; x <= maxX; x++) {
         for (int z = minZ; z <= maxZ; z++) {
            int t = town(g, x, z);
            Color c = t == RoadChunk.KEPT ? new Color(150, 60, 50) : t == RoadChunk.STREET ? new Color(120, 120, 110) : t == RoadChunk.SETTLED
               ? new Color(110, 150, 80) : new Color(80, 120, 60);
            RoadChunk.Column col = cols.get((long)x << 32 | z & 0xFFFFFFFFL);
            if (col != null) {
               c = col.kind() == RoadChunk.PAVED ? col.retop() ? new Color(200, 200, 200) : new Color(170, 170, 160)
                  : col.kind() == RoadChunk.VERGE ? new Color(150, 130, 90) : new Color(100, 90, 70);
            }

            for (int a = 0; a < px; a++) {
               for (int b = 0; b < px; b++) {
                  img.setRGB((x - minX) * px + a, (z - minZ) * px + b, c.getRGB());
               }
            }
         }
      }

      for (RoadLine l : List.of(royal, s)) {
         for (int i = 0; i < l.size(); i++) {
            int ix = (int)((l.x[i] - minX) * px);
            int iz = (int)((l.z[i] - minZ) * px);
            if (ix >= 0 && iz >= 0 && ix < w && iz < h) {
               img.setRGB(ix, iz, l == s ? 0xFF2040FF : 0xFFFF8000);
            }
         }
      }

      File out = new File("build/claude/renders/roads/gate-stretch.png");
      out.getParentFile().mkdirs();
      javax.imageio.ImageIO.write(img, "png", out);
   }
}
