/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.city.archetype.Tier;
import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Every market town's and town's castle's towers, as the templates are planned (the user's 30th list, 1b.1-1b.3 and
 * 1b.12: towers sized by ring, the front door's towers smaller, the small castles' towers lower): each tower's role,
 * radius, height over the yard and lookout. `./gradlew :core:castleProbe --tests "*TowerSizes*"`, into
 * build/claude/tower-sizes.txt.
 */
@Tag("probe")
class TowerSizes {
   @Test
   void list() throws Exception {
      List<String> lines = Collections.synchronizedList(new ArrayList<>());
      List<Thread> jobs = new ArrayList<>();
      for (Tier tier : new Tier[]{Tier.MARKET_TOWN, Tier.TOWN}) {
         for (String shape : new String[]{"square", "oblong", "polygon"}) {
            for (Object[] size : CastleExport.sizes(tier)) {
               for (Style.Climate climate : Style.Climate.values()) {
                  String name = tier.id + "-" + shape + size[0] + "-" + climate.name().toLowerCase();
                  Integer widest = (Integer)size[1];
                  Thread th = new Thread(() -> lines.add(one(name, tier, shape, climate, widest)));
                  th.start();
                  jobs.add(th);
               }
            }
         }
      }

      for (Thread th : jobs) {
         th.join();
      }

      Collections.sort(lines);
      File out = new File(System.getProperty("s2.renders", "build/claude/renders")).getParentFile();
      Files.write(new File(out, "tower-sizes.txt").toPath(), lines);
      lines.forEach(System.out::println);
   }

   private static String one(String name, Tier tier, String shape, Style.Climate climate, Integer widest) {
      BuildPlan build = CastleTemplateTest.planned(tier, shape, 1, climate, true, widest);
      if (build.castles().isEmpty() || build.castles().get(0).shell == null) {
         return name + ": no castle";
      }

      PolygonCastle c = build.castles().get(0).shell.c;
      int storeys = c.wings.get(0).storeys();
      int eaves = c.floor - c.base + storeys * PolygonCastle.STOREY;
      int outerEaves = c.floor - c.base + c.outerStoreys * PolygonCastle.STOREY;
      StringBuilder s = new StringBuilder(String.format("%-36s n%d %s r%.0f band%.0f floor+%d inner %d floors eaves+%d ridge+%d, outer %d floors eaves+%d ridge+%d; clear+%d top+%d",
         name, c.n, c.solid ? "solid" : "court", c.radius, c.bandRadius, c.floor - c.base, storeys, eaves, eaves + c.rise(), c.outerStoreys, outerEaves,
         outerEaves + c.outerRise(), c.clear - c.base, c.top - c.base));
      for (PolygonCastle.Tower t : c.towers) {
         int shaft = t.top() - c.roofHeight(t);
         s.append(String.format("%n   %-6s r%.1f top+%d shaft+%d (%d floors, clears +%d)%s at %.0f,%.0f", PolygonCastle.TOWER_NAMES[t.role()], t.r(), t.top() - c.base,
            shaft - c.base, (shaft - c.floor) / PolygonCastle.STOREY, c.clearance(t) - c.base, t.lookout() ? " lookout" : "", t.x() - c.cx, t.z() - c.cz));
      }

      // (The user's rule A, 1b.1-1b.3: the inner ring's peaks under every corner's, the front door's pair the lowest, the
      // keep over all; every shaft clear of the roofs round it.)
      int corner = Integer.MAX_VALUE;
      int inner = Integer.MIN_VALUE;
      int gate = Integer.MIN_VALUE;
      int other = Integer.MIN_VALUE;
      for (PolygonCastle.Tower t : c.towers) {
         corner = t.role() == PolygonCastle.CORNER || t.role() == PolygonCastle.FLANK ? Math.min(corner, t.top()) : corner;
         inner = t.role() == PolygonCastle.INNER ? Math.max(inner, t.top()) : inner;
         gate = t.role() == PolygonCastle.GATE ? Math.max(gate, t.top()) : gate;
         other = t.role() != PolygonCastle.KEEP ? Math.max(other, t.top()) : other;
         if (t.role() != PolygonCastle.KEEP && t.top() - c.roofHeight(t) < c.clearance(t)) {
            s.append("\n   FAULT: a ").append(PolygonCastle.TOWER_NAMES[t.role()]).append(" tower's shaft under the roofs round it");
         }
      }

      if (inner >= corner || gate > Math.max(inner, Integer.MIN_VALUE + 1) && inner > Integer.MIN_VALUE || other + 4 > c.top) {
         s.append("\n   FAULT: rings out of order (corner ").append(corner - c.base).append(", inner ").append(inner - c.base).append(", gate ")
            .append(gate - c.base).append(", keep ").append(c.top - c.base).append(")");
      }

      return s.toString();
   }
}
