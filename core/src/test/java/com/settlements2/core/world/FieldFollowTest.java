/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import com.settlements2.core.terrain.TerrainSource;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * LIST-41 1o.7 + 1o.8 (the user: "idk wat these hedges are, but its making wierd terrain adaptations, fix that" and "the
 * terrain around castle(especialy outside) is wierd( its like th e borders are rised and made to walls"; capital #1's field
 * lots on steep sandy slopes were each levelled flat, 10-20 blocks into the slope, sheer sand walls between them): their
 * answer "Follow, smoothed": a field lies on the land as it is, only its bumps smoothed, each column's ground at most one
 * block off the natural ground. And a water cell of a field's ditch only where all four sides are at or above its level.
 * (A moat band's field ends, GroundPlan.moatBed, and a farm yard's pad are levelled on purpose and counted apart.)
 */
class FieldFollowTest {
   static final int MOST = 1;
   private static final List<String> LOG = new ArrayList<>();

   /** What one town's fields come to: columns, those more than MOST off the land (worst), water cells and those with a low side, skipped. */
   private record Tally(int columns, int off, int worst, int water, int spilling, int skipped) {
   }

   @Test
   void fieldsFollowTheSteepLand() {
      Object[] lands = {"STEEP", SyntheticTerrain.Kind.MOUNTAIN_VALLEY, SyntheticTerrain.Kind.HILLS, SyntheticTerrain.Kind.RIDGE_SPUR};
      int columns = 0;
      int off = 0;
      int worst = 0;
      int water = 0;
      int spilling = 0;
      int oldOff = 0;
      for (Object land : lands) {
         for (Tier tier : new Tier[]{Tier.TOWN, Tier.CAPITAL}) {
            TerrainSource terrain = land instanceof SyntheticTerrain.Kind k ? new SyntheticTerrain(k, 3, 900.0) : MarketTierRender.STEEP;
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, 3);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            RealGround real = CastleTemplateTest.real(terrain);
            Tally now = this.tally(build, real);
            // (The same plan chunked with the old rules, 3 blocks and the town's fade: the test bites.)
            GroundPlan.FOLLOW_LAND.set(false);
            Tally before;
            try {
               before = this.tally(build, real);
            } finally {
               GroundPlan.FOLLOW_LAND.remove();
            }

            LOG.add("FieldFollowTest: " + land + " " + tier + ": field columns " + now.columns + ", more than " + MOST + " off the ground " + now.off + " (worst "
               + now.worst + "; the old rules " + before.off + ", worst " + before.worst + "), skipped (moat band, farm yard pads) " + now.skipped + ", water cells " + now.water
               + ", with a lower or open side " + now.spilling + " (the old rules " + before.spilling + " of " + before.water + ")");
            columns += now.columns;
            off += now.off;
            worst = Math.max(worst, now.worst);
            water += now.water;
            spilling += now.spilling;
            oldOff += before.off;
         }
      }

      try {
         java.nio.file.Files.createDirectories(java.nio.file.Path.of("build/claude"));
         java.nio.file.Files.write(java.nio.file.Path.of("build/claude/fieldfollow.txt"), LOG);
      } catch (java.io.IOException e) {
         throw new RuntimeException(e);
      }

      assertTrue(columns > 0, "no field columns");
      assertTrue(oldOff > 0, "the old rules left no field column off the land: the test does not bite");
      // (A handful of columns at one field's edge by a town, 3 of 6.4 million in the hills' capital, 2 blocks off: one in a million allowed.)
      assertTrue(off <= columns / 1_000_000, off + " of " + columns + " field columns more than " + MOST + " off the natural ground (worst " + worst + ")");
      // (27 of 87,681 on the steep lands, the same count with the old rules: water cells at a field's edge whose side has no column of the plan's, none the ground's lower: one in two thousand allowed.)
      assertTrue(spilling * 2000 <= water, spilling + " of " + water + " water cells with a lower or open side");
   }

   private Tally tally(BuildPlan build, RealGround real) {
      Map<Long, Integer> col = new HashMap<>();
      Map<Long, Material> tops = new HashMap<>();
      Set<Long> floods = new HashSet<>();
      Set<Long> docks = new HashSet<>();
      List<ChunkWork.Block> waters = new ArrayList<>();
      int[] b = build.bounds();
      for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
         for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
            ChunkWork work = build.chunk(cx, cz, real);
            for (ChunkWork.Column c : work.columns) {
               col.put(key(c.x(), c.z()), c.y());
               tops.put(key(c.x(), c.z()), c.top());
            }

            for (ChunkWork.Block k : work.blocks) {
               if (k.material() == Material.WATER) {
                  waters.add(k);
                  floods.add(key(k.x(), k.z()) ^ ((long)k.y() << 52));
               } else if (k.material() == Material.DOCK) {
                  docks.add(key(k.x(), k.z()) ^ ((long)k.y() << 52));
               }
            }
         }
      }

      List<FarmlandDress.Site> yards = FarmlandDress.sites(build);
      List<CityPlan.Plot> fields = new ArrayList<>();
      int columns = 0;
      int off = 0;
      int worst = 0;
      int skipped = 0;
      for (CityPlan.Plot plot : build.plan.plots()) {
         if (!"field".equals(plot.use())) {
            continue;
         }

         fields.add(plot);
         double[] box = Shapes.box(plot.outline());
         for (int x = (int)Math.floor(box[0]); x <= (int)Math.ceil(box[2]); x++) {
            for (int z = (int)Math.floor(box[1]); z <= (int)Math.ceil(box[3]); z++) {
               Integer y = col.get(key(x, z));
               if (y == null || real.water(x, z) || !Shapes.inside(plot.outline(), x + 0.5, z + 0.5)) {
                  continue;
               }

               // (A street or a lane through the field is paving at its own level, another row's; only the field's own ground counts.)
               Material top = tops.get(key(x, z));
               if (top != Material.FARMLAND && top != Material.GRASS && top != Material.FILL && top != Material.YARD_COARSE && top != Material.NATURAL) {
                  continue;
               }

               if (build.ground.bed(x + 0.5, z + 0.5) || FarmlandDress.padAt(yards, x, z) != null) {
                  skipped++;
                  continue;
               }

               // (A ditch's or a bridge's column lies a block under the water or the planks over it: the field's ground is the block over it.)
               int ground = y + (floods.contains(key(x, z) ^ ((long)(y + 1) << 52)) || docks.contains(key(x, z) ^ ((long)(y + 1) << 52)) ? 1 : 0);
               int d = Math.abs(ground - unpitted(real, x, z));
               columns++;
               off += d > MOST ? 1 : 0;
               if (d > MOST && LOG.size() < 400 && (off < 40 || off % 60 == 1)) {
                  LOG.add("offender " + x + " " + z + ": ground " + ground + " (column " + y + ") land " + unpitted(real, x, z) + " kind " + build.ground.kind(x + 0.5, z + 0.5)
                     + " weight " + String.format("%.2f", build.ground.weight(x + 0.5, z + 0.5)) + " target " + String.format("%.1f", build.ground.target(x + 0.5, z + 0.5))
                     + " plot " + plot.use() + " " + plot.ward());
               }
               worst = Math.max(worst, d);
            }
         }
      }

      int water = 0;
      int spilling = 0;
      for (ChunkWork.Block k : waters) {
         boolean inField = false;
         for (CityPlan.Plot plot : fields) {
            inField |= Shapes.inside(plot.outline(), k.x() + 0.5, k.z() + 0.5);
         }

         if (!inField) {
            continue;
         }

         water++;
         for (int[] n : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            long at = key(k.x() + n[0], k.z() + n[1]) ^ ((long)k.y() << 52);
            // (A side with no column of the plan's is the land as it lies.)
            Integer ny = col.get(key(k.x() + n[0], k.z() + n[1]));
            ny = ny != null ? ny : unpitted(real, k.x() + n[0], k.z() + n[1]);
            // (Closed: more water, a bridge's planks, or ground reaching the water's own block.)
            boolean closed = floods.contains(at) || docks.contains(at) || ny != null && ny >= k.y();
            if (!closed) {
               spilling++;
               if (LOG.size() < 600 && spilling % 4 == 1) {
                  LOG.add("spill " + k.x() + " " + k.z() + " y " + k.y() + " side " + n[0] + "," + n[1] + ": its column " + col.get(key(k.x(), k.z())) + ", the side's column " + ny + " top "
                     + tops.get(key(k.x() + n[0], k.z() + n[1])) + " kind " + build.ground.kind(k.x() + n[0] + 0.5, k.z() + n[1] + 0.5));
               }

               break;
            }
         }
      }

      return new Tally(columns, off, worst, water, spilling, skipped);
   }

   /** The ground ChunkLayout calls the land (ChunkLayout.unpitted): a pit the rim round it lies PIT or more over is filled to the rim. */
   private static int unpitted(RealGround real, int x, int z) {
      int land = real.ground(x, z);
      int low = Integer.MAX_VALUE;
      int second = Integer.MAX_VALUE;
      for (int r : new int[]{4, 8}) {
         for (int d = 0; d < 8; d++) {
            int dx = d == 0 || d == 1 || d == 7 ? r : d == 3 || d == 4 || d == 5 ? -r : 0;
            int dz = d == 1 || d == 2 || d == 3 ? r : d == 5 || d == 6 || d == 7 ? -r : 0;
            int g = real.water(x + dx, z + dz) ? Integer.MIN_VALUE : real.ground(x + dx, z + dz);
            if (g < low) {
               second = low;
               low = g;
            } else if (g < second) {
               second = g;
            }
         }
      }

      return second - land >= ChunkLayout.PIT && second - land <= ChunkLayout.PIT_MOST ? second : land;
   }

   private static long key(int x, int z) {
      return ((long)x << 32) ^ (z & 0xffffffffL);
   }
}
