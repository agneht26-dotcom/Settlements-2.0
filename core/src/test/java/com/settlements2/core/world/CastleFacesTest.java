/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The castle wall's outer face (0z.25, the user's pick of 2026-11-05: "full galleys on sides that doesnt have settlement
 * walls, stone machicolations on sides that are connected to settlement walls", castle walls only; and 1a.49, "outer wall
 * of the castle walls should get rims, buttresses, arrow slits"): on a castle's wall a side facing into the town carries a
 * roofed timber gallery between its towers, a side that is the town's own outer wall a stone parapet on corbels; the
 * town's walls carry no timber hoardings (WB-3 gone); arrow slits in the castle wall's outer face.
 */
class CastleFacesTest {
   @Test
   void galleriesAndMachicolations() {
      int galleries = 0;
      int machicolated = 0;
      int checked = 0;
      int passed = 0;
      int slits = 0;
      int townHoardings = 0;
      List<Object[]> cases = new ArrayList<>();
      for (Object[] cs : new Object[][]{{Tier.MARKET_TOWN, 1}, {Tier.TOWN, 1}, {Tier.TOWN, 2}, {Tier.CITY, 3}}) {
         Tier tier = (Tier)cs[0];
         int seed = (Integer)cs[1];
         SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, 1000.0);
         var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
         cases.add(new Object[]{tier.id + "-s" + seed, BuildPlan.of(settled.blocks(), settled.land()), new RealGround() {
            public int ground(int x, int z) { return (int)Math.floor(terrain.height(x + 0.5, z + 0.5)); }
            public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
         }});
      }

      // (The castles as their templates are made, CastleExport: in a town of their own with no outer wall. The game places
      // these, so each must carry both faces.)
      for (Object[] ex : new Object[][]{{Tier.MARKET_TOWN, "square"}, {Tier.TOWN, "polygon"}, {Tier.TOWN, "oblong"}}) {
         cases.add(new Object[]{"export " + ((Tier)ex[0]).id + "-" + ex[1], CastleTemplateTest.planned((Tier)ex[0], (String)ex[1], 1, Style.Climate.TEMPERATE, true),
            CastleTemplateTest.real(CastleTemplateTest.FLAT)});
      }

      List<String> failures = new ArrayList<>();
      for (Object[] cs : cases) {
         String name = (String)cs[0];
         BuildPlan build = (BuildPlan)cs[1];
         RealGround real = (RealGround)cs[2];
         List<Castles> castles = build.castles();
         int[] kinds = new int[3];
         Map<Long, ChunkWork.Block> at = new HashMap<>();
         int[] b = build.bounds();
         for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
            for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
               for (ChunkWork.Block k : build.chunk(cx, cz, real).blocks) {
                  at.put(GateStepTest.key(k.x(), k.y(), k.z()), k);
               }
            }
         }

         for (WallLayout.Piece p : build.walls.pieces) {
            int side = ChunkLayout.castleSide(p, castles);
            double len = Math.hypot(p.bx() - p.ax(), p.bz() - p.az());
            double mx = (p.ax() + p.bx()) / 2.0;
            double mz = (p.az() + p.bz()) / 2.0;
            if (side == 0) {
               // No timber hoarding off a town wall: no plank a block out past its face at the walk's height or over it.
               if (p.kind() == WallLayout.Kind.STONE && p.timber() == 0) {
                  for (int k = p.top(); k <= p.top() + 3; k++) {
                     ChunkWork.Block o = at.get(GateStepTest.key((int)Math.floor(mx + p.ox() * (p.half() + 0.75)), k, (int)Math.floor(mz + p.oz() * (p.half() + 0.75))));
                     townHoardings += o != null && o.material() == Material.TIMBER ? 1 : 0;
                  }
               }

               continue;
            }

            kinds[side]++;
            galleries += side == ChunkLayout.GALLERY ? 1 : 0;
            machicolated += side == ChunkLayout.MACHICOLATED ? 1 : 0;
            System.out.printf("CastleFacesTest %s: castle piece mid (%.0f, %.0f) out (%.2f, %.2f) %.0f long top %d -> %s%n", name, mx, mz, p.ox(), p.oz(), len,
               p.top(), side == ChunkLayout.GALLERY ? "gallery" : "machicolations");
            // The arrow slits in its outer face: a stone slab for a sill in a recess.
            double dx = (p.bx() - p.ax()) / Math.max(len, 1e-6);
            double dz = (p.bz() - p.az()) / Math.max(len, 1e-6);
            for (int a = 0; a < (int)len; a++) {
               int x = (int)Math.floor(p.ax() + dx * (a + 0.5) + p.ox() * (p.half() - 0.5));
               int z = (int)Math.floor(p.az() + dz * (a + 0.5) + p.oz() * (p.half() - 0.5));
               for (int k = p.top() - 6; k < p.top(); k++) {
                  ChunkWork.Block o = at.get(GateStepTest.key(x, k, z));
                  slits += o != null && o.material() == Material.WALL_DARK && o.shape() == Material.Shape.SLAB ? 1 : 0;
               }
            }

            // At the piece's middle, clear of towers and gates: the gallery's roof over its floor a block out, or the
            // corbelled parapet a block out.
            boolean clear = len >= 14.0;
            for (WallLayout.Tower t : build.walls.towers) {
               clear &= Math.hypot(mx - t.x(), mz - t.z()) > t.radius() + 4.0;
            }

            for (WallLayout.Gate g : build.walls.gates) {
               clear &= Math.hypot(mx - g.x(), mz - g.z()) > g.half() + 6.0;
            }

            // (Not where the town's wall runs into it: the battlements go on there.)
            for (WallLayout.Piece q : build.walls.pieces) {
               clear &= q == p || ChunkLayout.castleSide(q, castles) != 0 || segment(mx, mz, q) > p.half() + q.half() + 3.0;
            }

            if (!clear) {
               continue;
            }

            checked++;
            boolean ok = false;
            for (int ox = -1; ox <= 1 && !ok; ox++) {
               for (int oz = -1; oz <= 1 && !ok; oz++) {
                  int x = (int)Math.floor(mx + p.ox() * (p.half() + 0.75)) + ox;
                  int z = (int)Math.floor(mz + p.oz() * (p.half() + 0.75)) + oz;
                  if (side == ChunkLayout.GALLERY) {
                     ChunkWork.Block roof = at.get(GateStepTest.key(x, p.top() + 5, z));
                     ok = roof != null && roof.material() == Material.BEAM && roof.shape() == Material.Shape.STAIRS;
                  } else {
                     ChunkWork.Block parapet = at.get(GateStepTest.key(x, p.top() + 1, z));
                     ChunkWork.Block corbel = at.get(GateStepTest.key(x, p.top() - 1, z));
                     ok = parapet != null && parapet.material() == Material.WALL_DARK && corbel != null && corbel.shape() == Material.Shape.STAIRS_TOP;
                  }
               }
            }

            passed += ok ? 1 : 0;
            if (!ok) {
               StringBuilder seen = new StringBuilder();
               int x = (int)Math.floor(mx + p.ox() * (p.half() + 0.75));
               int z = (int)Math.floor(mz + p.oz() * (p.half() + 0.75));
               int wx = (int)Math.floor(mx + p.ox() * (p.half() - 0.5));
               int wz = (int)Math.floor(mz + p.oz() * (p.half() - 0.5));
               for (int k = p.top() - 3; k <= p.top() + 6; k++) {
                  ChunkWork.Block o = at.get(GateStepTest.key(x, k, z));
                  ChunkWork.Block w = at.get(GateStepTest.key(wx, k, wz));
                  seen.append(' ').append(k).append(':').append(o == null ? "-" : o.material() + "/" + o.shape()).append('|').append(w == null ? "-" : w.material());
               }

               failures.add(name + String.format(" (%.0f, %.0f) water %s", mx, mz, real.water(x, z)) + (side == ChunkLayout.GALLERY ? " gallery" : " machicolations") + seen);
            }
         }

         if (name.startsWith("export") && (kinds[ChunkLayout.GALLERY] == 0 || kinds[ChunkLayout.MACHICOLATED] == 0)) {
            failures.add(name + ": " + kinds[ChunkLayout.GALLERY] + " gallery and " + kinds[ChunkLayout.MACHICOLATED] + " machicolated pieces");
         }
      }

      System.out.println("CastleFacesTest: " + galleries + " gallery pieces, " + machicolated + " machicolated, " + passed + " of " + checked
         + " checked middles built, " + slits + " arrow slits, " + townHoardings + " town-wall hoarding blocks; failed: " + failures);
      assertTrue(galleries > 0, "no castle side facing the town");
      assertTrue(machicolated > 0, "no castle side on the town's ring");
      assertEquals(checked, passed, "castle sides without their gallery or parapet: " + failures);
      assertTrue(failures.isEmpty(), "failed: " + failures);
      assertTrue(slits > 0, "no arrow slits");
      assertEquals(0, townHoardings, "timber hoardings left on the town walls");
   }

   /**
    * A probe (printed only): how far a rule the template can carry, from the castle's own gate, agrees with the town's own
    * (castleSide: the ring by the town's outer wall), and whether the export's town (alone, CastleTemplateTest) has an
    * outer wall at all.
    */
   @Test
   void faceRuleProbe() {
      Object[][] cases = {{Tier.MARKET_TOWN, 1}, {Tier.MARKET_TOWN, 2}, {Tier.TOWN, 1}, {Tier.TOWN, 2}, {Tier.TOWN, 3}, {Tier.CITY, 1}, {Tier.CITY, 2}, {Tier.CITY, 3}};
      int agree = 0;
      int all = 0;
      for (Object[] cs : cases) {
         Tier tier = (Tier)cs[0];
         int seed = (Integer)cs[1];
         SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, 1000.0);
         var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
         BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
         List<double[]> outer = null;
         for (CityPlan.Wall w : build.plan.walls()) {
            if ("outer".equals(w.kind())) {
               outer = w.line();
            }
         }

         StringBuilder row = new StringBuilder();
         for (WallLayout.Piece p : build.walls.pieces) {
            int side = ChunkLayout.castleSide(p, build.castles());
            if (side == 0) {
               continue;
            }

            // (The town's own ring: the ground a few blocks out from the face outside its outer wall.)
            double mx = (p.ax() + p.bx()) / 2.0;
            double mz = (p.az() + p.bz()) / 2.0;
            boolean town = outer == null || Shapes.inside(outer, mx + p.ox() * (p.half() + 3.0), mz + p.oz() * (p.half() + 3.0))
               && Shapes.inside(outer, mx + p.ox() * (p.half() + 8.0), mz + p.oz() * (p.half() + 8.0));
            all++;
            agree += town == (side == ChunkLayout.GALLERY) ? 1 : 0;
            row.append(side == ChunkLayout.GALLERY ? 'G' : 'M').append(town ? 'g' : 'm').append(' ');
         }

         System.out.println("faceRuleProbe " + tier.id + "-s" + seed + " (rule, town's ring): " + row);
      }

      System.out.println("faceRuleProbe: " + all + " castle pieces, the gate-side rule agrees with the town's ring on " + agree);
      for (Tier tier : new Tier[]{Tier.MARKET_TOWN, Tier.TOWN, Tier.CITY}) {
         BuildPlan export = CastleTemplateTest.planned(tier, tier == Tier.CITY ? null : "polygon", 1, com.settlements2.core.world.Style.Climate.TEMPERATE, true);
         boolean hasOuter = export.plan.walls().stream().anyMatch(w -> "outer".equals(w.kind()));
         System.out.println("faceRuleProbe export " + tier.id + ": outer wall " + hasOuter);
      }
   }

   /**
   * No balconies on the castles' towers (the user, LIST-31 1c.11, "i dont like this balcony looking platform on these
   * towers, remove those as well", withdrawing 1b.14's "Outer towers, out"): the export's castles, every shape and climate,
   * have no balcony doorway, and no tower door opens onto thin air (the outside before it with nothing under it).
   */
   @Test
   void noTowerBalconies() {
      List<String> bad = new ArrayList<>();
      for (Object[] ex : new Object[][]{{Tier.MARKET_TOWN, "square"}, {Tier.MARKET_TOWN, "polygon"}, {Tier.TOWN, "polygon"}, {Tier.TOWN, "oblong"}, {Tier.TOWN, "square"}}) {
         for (Style.Climate climate : Style.Climate.values()) {
            BuildPlan build = CastleTemplateTest.planned((Tier)ex[0], (String)ex[1], 1, climate, true);
            CastleShell shell = build.castles().get(0).shell;
            Map<Long, ChunkWork.Block> at = new HashMap<>();
            int[] bb = build.bounds();
            RealGround real = CastleTemplateTest.real(CastleTemplateTest.FLAT);
            for (int cx = Math.floorDiv(bb[0], 16); cx <= Math.floorDiv(bb[2], 16); cx++) {
               for (int cz = Math.floorDiv(bb[1], 16); cz <= Math.floorDiv(bb[3], 16); cz++) {
                  for (ChunkWork.Block k : build.chunk(cx, cz, real).blocks) {
                     at.put(GateStepTest.key(k.x(), k.y(), k.z()), k);
                  }
               }
            }

            String name = ((Tier)ex[0]).id + "-" + ex[1] + "-" + climate;
            int doors = 0;
            for (PolygonCastle.Tower t : shell.c.towers) {
               for (int[] d : shell.doorways(t)) {
                  if (d.length >= 6 && d[5] == 1) {
                     bad.add(name + " balcony doorway at " + d[0] + " " + d[2] + " " + d[1]);
                  }
               }
            }

            for (ChunkWork.Block k : at.values()) {
               if (k.material() != Material.DOOR_LOWER) {
                  continue;
               }

               for (PolygonCastle.Tower t : shell.c.towers) {
                  double r = Math.hypot(k.x() + 0.5 - t.x(), k.z() + 0.5 - t.z());
                  if (r < t.r() - 1.5 || r > t.r() + 0.5) {
                     continue;
                  }

                  doors++;
                  // (Its front and back only: beside it along the curve is the drum's own outside.)
                  for (int[] w : new int[][]{WAYS[Math.floorMod(k.facing(), 4)], WAYS[Math.floorMod(k.facing() + 2, 4)]}) {
                     int ox = k.x() + w[0];
                     int oz = k.z() + w[1];
                     if (Math.hypot(ox + 0.5 - t.x(), oz + 0.5 - t.z()) > r && mat(at, ox, k.y(), oz) == null && mat(at, ox, k.y() - 1, oz) == null
                        && mat(at, ox, k.y() - 2, oz) == null) {
                        bad.add(name + " tower door onto the air at " + k.x() + " " + k.y() + " " + k.z());
                     }
                  }
               }
            }

            System.out.println("CastleFacesTest towers " + name + ": " + doors + " tower doors");
         }
      }

      assertTrue(bad.isEmpty(), "tower balconies: " + bad);
   }

   /**
    * In the world (`CastleWalls.PREBUILT`): the castle's own template owns its wall, so no gallery or corbel of the
    * world-built faces may stand outside the template's columns, beside its wall (a city's or capital's plan castle
    * included, whose curtain is its own).
    */
   @Test
   void noFacesOutsideTheTemplates() {
      CastleWalls.prebuiltHere(true);
      try {
         Map<String, Integer> stray = new java.util.TreeMap<>();
         List<String> seen = new ArrayList<>();
         for (Tier tier : new Tier[]{Tier.MARKET_TOWN, Tier.TOWN, Tier.CITY, Tier.CAPITAL}) {
            for (int seed = 1; seed <= 2; seed++) {
               BuildPlan build = CastleTemplateTest.planned(tier, null, seed, Style.Climate.TEMPERATE);
               for (Castles castle : build.castles()) {
                  if (castle.template == null) {
                     continue;
                  }

                  int n = 0;
                  for (ChunkWork work : CastleTemplateTest.works(build, castle)) {
                     for (ChunkWork.Block k : work.blocks) {
                        if (castle.owns(k.x(), k.z()) || Shapes.edge(k.x() + 0.5, k.z() + 0.5, castle.line) > 4.5 || k.y() < castle.base + 4) {
                           continue;
                        }

                        Material m = k.material();
                        if (townTowerRing(build, k) || townWall(build, k)) {
                           continue;
                        }

                        if (m == Material.BEAM || m == Material.SHUTTER || m == Material.TIMBER_POST || m == Material.LANTERN_HANGING || m == Material.TIMBER_RAIL
                           || m == Material.WALL_DARK && k.shape() == Material.Shape.STAIRS_TOP) {
                           n++;
                           if (seen.size() < 12) {
                              seen.add(tier.id + "-s" + seed + " " + k);
                           }
                        }
                     }
                  }

                  stray.merge(tier.id + "-s" + seed, n, Integer::sum);
               }
            }
         }

         System.out.println("CastleFacesTest face blocks outside the templates: " + stray + " e.g. " + seen);
         assertTrue(stray.values().stream().allMatch(n -> n == 0), "face blocks outside the castles' templates: " + stray + " e.g. " + seen);
      } finally {
         CastleWalls.prebuiltHere(false);
      }
   }

   /**
    * Whether a block is the ring of a town wall's own tower (not one of the castle's) at its top: a town tower standing
    * beside the castle's wall keeps its parapet (city seed 2 since the 1a.34 trim moved its castle against its town wall).
    */
   private static boolean townTowerRing(BuildPlan build, ChunkWork.Block k) {
      for (WallLayout.Tower t : build.walls.towers) {
         double d = Math.hypot(k.x() + 0.5 - t.x(), k.z() + 0.5 - t.z());
         if (d < t.radius() || d > t.radius() + 1.0 || k.y() < t.top() - 1 || k.y() > t.top() + 2) {
            continue;
         }

         boolean castle = false;
         for (CityPlan.Wall w : build.plan.walls()) {
            if (WallLayout.castleKind(w.kind())) {
               for (double[] p : w.towers()) {
                  castle |= Math.hypot(p[0] - t.x(), p[1] - t.z()) <= 1.5;
               }
            }
         }

         if (!castle) {
            return true;
         }
      }

      return false;
   }

   /**
    * Whether k is the town's own wall where it meets the castle: on a piece of wall that is not a castle's side
    * (`ChunkLayout.castleSide`), within its half and a half and no higher than its rail. (2026-11-11: a market town's
    * half-timber wall, its walk's rail a block over its top, ran up to the castle's corner tower 3 to 4 from its line.)
    */
   private static boolean townWall(BuildPlan build, ChunkWork.Block k) {
      for (WallLayout.Piece w : build.walls.pieces) {
         if (ChunkLayout.castleSide(w, build.castles()) == 0 && k.y() <= w.top() + 1 && segment(k.x() + 0.5, k.z() + 0.5, w) <= w.half() + 0.5) {
            return true;
         }
      }

      return false;
   }

   private static final int[][] WAYS = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};

   /** The material built at (x, y, z), null for air. */
   private static Material mat(Map<Long, ChunkWork.Block> at, int x, int y, int z) {
      ChunkWork.Block k = at.get(GateStepTest.key(x, y, z));
      return k == null || k.material() == Material.AIR ? null : k.material();
   }

   /** The distance from (x, z) to piece q's middle line. */
   private static double segment(double x, double z, WallLayout.Piece q) {
      double dx = q.bx() - q.ax();
      double dz = q.bz() - q.az();
      double len2 = dx * dx + dz * dz;
      double t = len2 == 0.0 ? 0.0 : Math.max(0.0, Math.min(1.0, ((x - q.ax()) * dx + (z - q.az()) * dz) / len2));
      return Math.hypot(x - q.ax() - dx * t, z - q.az() - dz * t);
   }
}
