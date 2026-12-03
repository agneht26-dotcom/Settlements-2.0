/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * 1o.12 (the user: "sand blocks inside castle, fix that"; town #32's castle, a natural sand dune left standing inside its
 * walls between its buildings, the castle on a sandy slope): inside a castle's walls the ground is the castle's own, its
 * yard level; no natural ground stands above it. Every column of the land inside the castle's wall line must be one the
 * castle lays (ChunkWork.columns, which the world shapes down to the yard), or the land there is no higher than its yard.
 */
class CastleYardGroundTest {
   private static long key(int x, int z) {
      return ((long)x << 32) ^ (z & 0xffffffffL);
   }

   @Test
   void noNaturalGroundAboveTheYardInsideTheWalls() {
      CastleWalls.prebuiltHere(true);
      try {
         check();
      } finally {
         CastleWalls.prebuiltHere(false);
      }
   }

   private void check() {
      StringBuilder faults = new StringBuilder();
      StringBuilder out = new StringBuilder("CastleYardGroundTest:" + System.lineSeparator());
      int castlesSeen = 0;
      Object[][] cases = {{Tier.TOWN, SyntheticTerrain.Kind.HILLS, 1}, {Tier.TOWN, SyntheticTerrain.Kind.HILLS, 3}, {Tier.CITY, SyntheticTerrain.Kind.HILLS, 2},
         {Tier.TOWN, SyntheticTerrain.Kind.PLAINS, 1}, {Tier.TOWN, SyntheticTerrain.Kind.COAST, 4}};
      for (Object[] cs : cases) {
         Tier tier = (Tier)cs[0];
         SyntheticTerrain.Kind kind = (SyntheticTerrain.Kind)cs[1];
         int seed = (Integer)cs[2];
         SyntheticTerrain land = new SyntheticTerrain(kind, seed, 1000.0);
         var settled = SettlementPlanner.builtIn().plan(land, 0, 0, tier, seed);
         CityPlan plan = settled.blocks();
         BuildPlan build = BuildPlan.of(plan, settled.land());
         RealGround real = new RealGround() {
            public int ground(int gx, int gz) {
               return (int)Math.round(land.height(gx + 0.5, gz + 0.5));
            }

            public boolean water(int gx, int gz) {
               return land.water(gx + 0.5, gz + 0.5);
            }
         };
         for (Castles castle : build.castles()) {
            if (castle.template == null) {
               continue;
            }

            castlesSeen++;
            double[] b = Shapes.box(castle.line);
            Map<Long, ChunkWork.Column> cols = new HashMap<>();
            for (int cx = Math.floorDiv((int)b[0], 16); cx <= Math.floorDiv((int)Math.ceil(b[2]), 16); cx++) {
               for (int cz = Math.floorDiv((int)b[1], 16); cz <= Math.floorDiv((int)Math.ceil(b[3]), 16); cz++) {
                  ChunkWork w = build.chunk(cx, cz, real);
                  for (ChunkWork.Column c : w.columns) {
                     cols.put(key(c.x(), c.z()), c);
                  }
               }
            }

            int inside = 0;
            int bare = 0;
            int above = 0;
            int worst = 0;
            int natTop = 0;
            for (int x = (int)Math.floor(b[0]); x < b[2]; x++) {
               for (int z = (int)Math.floor(b[1]); z < b[3]; z++) {
                  if (!Shapes.inside(castle.line, x + 0.5, z + 0.5) || real.water(x, z)) {
                     continue;
                  }

                  inside++;
                  ChunkWork.Column c = cols.get(key(x, z));
                  int natural = real.ground(x, z);
                  if (c != null && c.top() == Material.NATURAL) {
                     natTop++;
                  }

                  if (c == null) {
                     bare++;
                     if (natural > castle.base) {
                        above++;
                        worst = Math.max(worst, natural - castle.base);
                     }
                  }
               }
            }

            out.append(tier.id).append(" ").append(kind).append(" ").append(seed).append(": castle base ").append(castle.base).append(", ").append(inside)
               .append(" columns inside, ").append(bare).append(" without a laid ground, ").append(above).append(" of them with land above the yard (worst ")
               .append(worst).append("), ").append(natTop).append(" laid with a natural top").append(System.lineSeparator());
            if (natTop > 0) {
               faults.append(" ").append(tier.id).append(" ").append(kind).append(" ").append(seed).append(": ").append(natTop).append(" yard columns with the land's own top;");
            }

            if (above > 0) {
               faults.append(" ").append(tier.id).append(" ").append(kind).append(" ").append(seed).append(": ").append(above).append(" columns, up to ")
                  .append(worst).append(" above the yard;");
            }
         }
      }

      System.out.println(out);
      try {
         java.nio.file.Files.createDirectories(java.nio.file.Path.of("build/claude"));
         java.nio.file.Files.writeString(java.nio.file.Path.of("build/claude/castle-yard-ground.txt"), out.toString());
      } catch (java.io.IOException e) {
         throw new java.io.UncheckedIOException(e);
      }

      assertTrue(castlesSeen > 0, "no castle seen");
      assertTrue(faults.isEmpty(), faults.toString());
   }
}
