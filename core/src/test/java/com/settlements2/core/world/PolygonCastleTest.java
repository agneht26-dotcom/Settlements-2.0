/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The polygon castle's plan (the user, 2026-10-19 ~19:45 and ~19:55; `docs/CASTLES.md` §0 "The polygon castle", "The
 * court and the towns"): a hexagon for a capital, a pentagon for a city, a town or a market town; its wall a bailey out
 * and inside the castle's land; a court about a third of its width (or one solid block) with the keep in its middle; the
 * keep's top 2.5 to 6 times today's castle (unless the build height caps it), over every other tower and wing.
 * Writes a plan of each to `core/build/castle-plans/poly-*.png`.
 */
class PolygonCastleTest {
   /** P9's oblong: its wall drawn and read back gives the same middle, depth, stretch and front, every way it faces. */
   @Test
   void anOblongWallReadsBack() {
      for (int front = 0; front < 4; front++) {
         double[][] wc = PolygonCastle.corners(4, 12.0, -30.0, 40.0, front, 14.0);
         List<double[]> line = new ArrayList<>(Arrays.asList(wc));
         double[] gate = PolygonCastle.mid(wc[3], wc[0]);
         line.add(gate);
         double[] got = PolygonCastle.ofWall(line, gate);
         assertTrue(got != null && got[0] == 4.0 && Math.abs(got[1] - 12.0) < 0.5 && Math.abs(got[2] + 30.0) < 0.5 && Math.abs(got[3] - 40.0) < 0.5
            && (int)got[4] == front && Math.abs(got[5] - 14.0) < 0.5, "front " + front + ": " + Arrays.toString(got));
      }
   }

   @Test
   void pentagonsAndHexagonsTallerAndTheirCourtsSmaller() throws IOException {
      Map<String, Integer> n = new HashMap<>();
      List<String> sizes = new ArrayList<>();
      StringBuilder faults = new StringBuilder();
      SyntheticTerrain.Kind[] kinds = {SyntheticTerrain.Kind.PLAINS, SyntheticTerrain.Kind.HILLS, SyntheticTerrain.Kind.RIVER, SyntheticTerrain.Kind.COAST};
      // (Hilltops too, seeds 5 and 6: the acropolis towns, their castle in the middle grown into the town, the user's ~21:00.)
      // (Seed 5 of the towns and market towns on the plains, 2026-11-11: the towns re-sized by 1g.2, no stall counts, left no
      // oblong among seeds 1 to 4, the oblong being one four-sided castle in three by its land; town 5 on the plains has
      // one, as 11 more of 72 towns swept.)
      for (Tier tier : new Tier[]{Tier.MARKET_TOWN, Tier.TOWN, Tier.CITY, Tier.CAPITAL}) {
         boolean big = tier == Tier.CITY || tier == Tier.CAPITAL;
         for (int seed = 1; seed <= (big ? 6 : 5); seed++) {
            SyntheticTerrain.Kind kind = seed > 4 ? (big ? SyntheticTerrain.Kind.HILLTOP : SyntheticTerrain.Kind.PLAINS) : kinds[(seed - 1) % kinds.length];
            SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 1000.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
            CityPlan plan = settled.blocks();
            List<double[]> land = null;
            for (CityPlan.Plot p : plan.plots()) {
               land = "citadel".equals(p.landmark()) ? p.outline() : land;
            }

            CityPlan.Wall wall = plan.walls().stream().filter(w -> "castle".equals(w.kind())).findFirst().orElse(null);
            if (land == null || wall == null) {
               continue;
            }

            String at = " " + tier.id + seed + " (" + plan.archetype().replace("settlements2:", "") + "):";
            n.merge("castle lands", 1, Integer::sum);
            BuildPlan build = BuildPlan.of(plan, settled.land());
            PolygonCastle c = build.castles().isEmpty() ? null : build.castles().get(0).building;
            if (c == null) {
               n.merge("without a castle", 1, Integer::sum);
               sizes.add(tier.id + seed + ": none");
               continue;
            }

            n.merge("castles", 1, Integer::sum);
            n.merge(c.n + "-gons", 1, Integer::sum);
            n.merge(c.stretch > 0.0 ? "oblongs" : "not oblongs", 1, Integer::sum);
            n.merge(c.solid ? "solid" : "with a court", 1, Integer::sum);
            int high = c.top - c.base;
            sizes.add(tier.id + seed + " " + plan.archetype().replace("settlements2:", "") + ": " + c.n + "-gon " + Math.round(c.extent()) + " across, court " + Math.round(2.0 * c.courtRadius * Math.cos(Math.PI / c.n))
               + ", wings " + Math.round(c.depth) + " deep " + c.wings.get(0).storeys() + "-" + c.wings.stream().mapToInt(PolygonCastle.Wing::storeys).max().orElse(0)
               + " floors, keep " + high + " high");
            // (A town's or a market town's square or a pentagon: P9, the user's "rectangular, completely straight castles".)
            boolean small = tier == Tier.TOWN || tier == Tier.MARKET_TOWN;
            if (small ? c.n != 4 && c.n != 5 : c.n != (tier == Tier.CAPITAL ? 6 : 5)) {
               faults.append(at).append(" a ").append(c.n).append("-gon;");
            }

            // The wall the castle's own shape, the bailey out (its corners on the castle wall's line).
            double[][] wc = PolygonCastle.corners(c.n, c.cx, c.cz, PolygonCastle.ofWall(wall.line(), wall.gates().get(0))[3], c.front, c.stretch);
            for (double[] p : wc) {
               if (Shapes.edge(p[0], p[1], wall.line()) > 0.5) {
                  n.merge("wall corners off the castle wall", 1, Integer::sum);
               }
            }

            // A court a third of the width at least, grown round a thick keep (CR-64), or none; the keep in the middle.
            if (!c.solid && (c.courtRadius / c.radius < PolygonCastle.COURT_SHARE - 0.01 || c.courtRadius * Math.cos(Math.PI / c.n) < c.keep.r() + 10.9)) {
               faults.append(at).append(" court ").append(c.courtRadius / c.radius).append(" of the castle, the keep ").append(c.keep.r()).append(";");
            }

            if (Math.hypot(c.keep.x() - c.cx, c.keep.z() - c.cz) > 0.5) {
               faults.append(at).append(" the keep off the middle;");
            }

            // The heights (the 26th list, 0x.8, 0x.18, 0x.25; the user's CR-64): the keep no higher than half again the main
            // roofs' ridge over the yard, over every tower and every wing. Every other tower's shaft clear of the roofs round
            // it, its peak 4 under the keep's; by ring (the 30th list, 1b.1-1b.3, picked "A: corners a floor taller"): the
            // inner ring's peaks under every corner's, the front door's pair no higher than the inner ring.
            // (CR-64's cap raised PolygonCastle.CAP_RAISE for a market town's or town's sharp roofs: the user's "Raise the
            // cap", 2026-11-05, 1b.14.)
            if (high > 1.5 * (c.clear - 2 - c.base) + 1 + (c.capital || c.climate == Style.Climate.HOT ? 0 : PolygonCastle.CAP_RAISE)) {
               faults.append(at).append(" the keep ").append(high).append(" high over a ridge ").append(c.clear - 2 - c.base).append(" high;");
            }

            int keepShaft = c.keep.top() - 4;
            int lowestCorner = Integer.MAX_VALUE;
            int highestInner = Integer.MIN_VALUE;
            int highestGate = Integer.MIN_VALUE;
            for (PolygonCastle.Tower t : c.towers) {
               if (t != c.keep && (t.top() - c.roofHeight(t) < c.clearance(t) || t.top() > keepShaft)) {
                  faults.append(at).append(" a ").append(PolygonCastle.TOWER_NAMES[t.role()]).append(" tower's shaft at ").append(t.top() - c.roofHeight(t))
                     .append(" and peak at ").append(t.top()).append(" (its roofs' clearance ").append(c.clearance(t)).append(", the keep's shaft ").append(keepShaft).append(");");
               }
               lowestCorner = t.role() == PolygonCastle.CORNER || t.role() == PolygonCastle.FLANK ? Math.min(lowestCorner, t.top()) : lowestCorner;
               highestInner = t.role() == PolygonCastle.INNER ? Math.max(highestInner, t.top()) : highestInner;
               highestGate = t.role() == PolygonCastle.GATE ? Math.max(highestGate, t.top()) : highestGate;
            }

            if (highestInner >= lowestCorner || highestGate > (highestInner > Integer.MIN_VALUE ? highestInner : lowestCorner)) {
               faults.append(at).append(" the rings out of order: corners from ").append(lowestCorner).append(", inner to ").append(highestInner).append(", gate to ")
                  .append(highestGate).append(";");
            }

            // (The keep in the middle the thickest of all; each ring's towers one size, the inner ring's under the corners'
            // (1b.1, in place of PN-11's few bigger by a pattern); every outer tower a lookout (1b.2).)
            java.util.TreeMap<Double, Integer> inner = new java.util.TreeMap<>();
            java.util.TreeSet<Double> corners = new java.util.TreeSet<>();
            for (PolygonCastle.Tower t : c.towers) {
               if (t != c.keep && t.r() >= c.keep.r()) {
                  faults.append(at).append(" a ").append(PolygonCastle.TOWER_NAMES[t.role()]).append(" tower ").append(t.r()).append(" as thick as the keep;");
               }
               if (t.role() == PolygonCastle.INNER) {
                  inner.merge(t.r(), 1, Integer::sum);
               }
               if (t.role() == PolygonCastle.CORNER) {
                  corners.add(t.r());
               }
               if ((t.role() == PolygonCastle.CORNER || t.role() == PolygonCastle.FLANK) && !t.lookout()) {
                  faults.append(at).append(" an outer tower not a lookout;");
               }
            }
            sizes.add("inner " + inner);
            if (inner.size() > 1 || corners.size() > 1 || !inner.isEmpty() && !corners.isEmpty() && inner.lastKey() >= corners.first()) {
               faults.append(at).append(" ring sizes: corners ").append(corners).append(", inner ").append(inner.keySet()).append(";");
            }

            for (PolygonCastle.Tower t : c.towers) {
               n.merge(PolygonCastle.TOWER_NAMES[t.role()] + " towers", 1, Integer::sum);
               if (t != c.keep && t.top() >= c.top) {
                  faults.append(at).append(" a ").append(PolygonCastle.TOWER_NAMES[t.role()]).append(" tower as tall as the keep;");
               }
            }

            for (PolygonCastle.Wing w : c.wings) {
               int eaves = c.floor + w.storeys() * PolygonCastle.STOREY;
               if (eaves + 12 >= c.top) {
                  faults.append(at).append(" a wing's eaves ").append(eaves).append(" near the keep's top ").append(c.top).append(";");
               }
            }

            // (A city's or capital's 100 across at least: the user's word, ~21:00; the bailey narrows for it.)
            if ((tier == Tier.CITY || tier == Tier.CAPITAL) && c.extent() < 99.0) {
               faults.append(at).append(" only ").append(Math.round(c.extent())).append(" across;");
            }

            if (c.extent() > (tier == Tier.CAPITAL ? PolygonCastle.CAPITAL_MAX : tier == Tier.CITY ? PolygonCastle.CITY_MAX : PolygonCastle.TOWN_MAX) + 1) {
               faults.append(at).append(" ").append(Math.round(c.extent())).append(" across;");
            }

            picture(land, c, new File("build/castle-plans/poly-" + tier.id + "-" + seed + ".png"));
         }
      }

      System.out.println("PolygonCastleTest: " + n + "; " + sizes + faults);
      assertTrue(n.getOrDefault("castles", 0) >= 6, "polygon castles " + n + sizes);
      assertTrue(n.getOrDefault("wall corners off the castle wall", 0) == 0, "the castle walls not the castles' shape " + n);
      // (One square: market town 2's square would open its gate outside the town, which no join of the ring takes in, so
      // the pentagon, which does, stands there since 1b.6; it was a square only as the last resort with its gate outside.)
      assertTrue(n.getOrDefault("5-gons", 0) >= 6 && n.getOrDefault("6-gons", 0) >= 2 && n.getOrDefault("4-gons", 0) >= 1
         && n.getOrDefault("oblongs", 0) >= 1,
         "cities' pentagons, capitals' hexagons, towns' squares, oblongs and pentagons " + n);
      assertTrue(faults.length() == 0, faults.toString());
   }

   /** The castle's land pale, its wall dark, its wings blue (darker the more floors), the court green, its towers, the keep red. */
   static void picture(List<double[]> land, PolygonCastle c, File out) throws IOException {
      double[] box = Shapes.box(land);
      int px = 2;
      int x0 = (int)Math.floor(box[0]) - 4;
      int z0 = (int)Math.floor(box[1]) - 4;
      int w = (int)Math.ceil(box[2]) + 4 - x0;
      int h = (int)Math.ceil(box[3]) + 4 - z0;
      List<double[]> wall = Arrays.asList(c.wallCorners(CastleWalls.bailey(c.capital ? "capital" : "city")));
      BufferedImage img = new BufferedImage(w * px, h * px, BufferedImage.TYPE_INT_RGB);
      for (int i = 0; i < w; i++) {
         for (int j = 0; j < h; j++) {
            double x = x0 + i + 0.5;
            double z = z0 + j + 0.5;
            int rgb = Shapes.inside(land, x, z) ? 0xE8DCC0 : 0xB8C8A0;
            if (Shapes.edge(x, z, wall) < 2.5) {
               rgb = 0x5A5A5A;
            }

            PolygonCastle.Wing wing = c.wingAt(x, z);
            if (wing != null) {
               int shade = Math.max(0, 0xC0 - wing.storeys() * 14);
               rgb = shade << 16 | (shade + 24) << 8 | Math.min(255, shade + 90);
            }

            if (c.inCourt(x, z)) {
               rgb = 0x7FB069;
            }

            PolygonCastle.Tower t = c.towerAt(x, z);
            if (t != null) {
               rgb = t.role() == PolygonCastle.KEEP ? 0xA02020 : t.role() == PolygonCastle.STAIR ? 0x8B5A2B : t.role() == PolygonCastle.GATE ? 0x6A3D9A : 0x404048;
            }

            for (int a = 0; a < px; a++) {
               for (int b = 0; b < px; b++) {
                  img.setRGB(i * px + a, j * px + b, rgb);
               }
            }
         }
      }

      out.getParentFile().mkdirs();
      javax.imageio.ImageIO.write(img, "png", out);
   }
}
