/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Castles with their towns from above (the user's 30th list, 1b.6: "wierd wall generations around castles, the main
 * problem being theres no way to get into a castle"): each settlement with a castle planned as CastleProbe plans it,
 * drawn from its blocks (the castle template a dark box), its walls over it by kind (the town's grey, the castle's red;
 * unbuilt stretches thin), their gates yellow, the castle's gate a red dot with its way out; and a walk from the town's
 * middle to the castle gate through the walls' gates only (water and built wall stretches barred); and a walk on foot
 * from the street nearest the middle over the built blocks (a step of at most one block, houses, landmarks, water and
 * the town's outer gates barred), the ground it reaches tinted (-Ps2.dump=tint); with whether the gate opens inside the
 * town's wall, the castle land's ground and the street at the castle road's foot. `./gradlew :core:castleBench --tests "*CastleTownMap" -Ps2.bench=town,city` (all four castle tiers when left
 * out) -> `build/claude/renders/castle-town/<tier>-<terrain>-<seed>.png` and `castle-town.txt`.
 */
@Tag("bench")
class CastleTownMap {
   private static final int[][] WAYS = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
   /** The walk's ground striped (-Ps2.dump=tint). */
   private static final boolean TINT = System.getProperty("s2.dump", "").contains("tint");
   /** The town's outer gates open for the walk on foot (-Ps2.dump=open): what is still not reached has no way in at all. */
   private static final boolean OPEN = System.getProperty("s2.dump", "").contains("open");
   /** Each castle's place told in `<town>-trace.txt` (-Ps2.dump=trace; slower: the plan's times then count it). */
   private static final boolean TRACE = System.getProperty("s2.dump", "").contains("trace");
   /** How long each town took to plan (ms), for the castle's place's cost. */
   private static final List<Long> PLAN_MS = Collections.synchronizedList(new ArrayList<>());

   @Test
   void maps() throws Exception {
      CastleWalls.prebuiltHere(true);
      String words = System.getProperty("s2.bench", "");
      List<Tier> tiers = new ArrayList<>();
      // (`seeds=a-b` among the words: those seeds, 1-2 when left out.)
      int[] seeds = {1, 2};
      for (String w : (words.isBlank() ? "market_town,town,city,capital" : words).split(",")) {
         if (w.trim().startsWith("seeds=")) {
            String[] r = w.trim().substring(6).split("-");
            seeds = new int[]{Integer.parseInt(r[0]), Integer.parseInt(r[r.length - 1])};
            continue;
         }
         tiers.add(Tier.byId(w.trim()));
      }
      File dir = new File(new File(System.getProperty("s2.renders", "build/claude/renders")), "castle-town");
      dir.mkdirs();
      List<String> lines = Collections.synchronizedList(new ArrayList<>());
      ExecutorService pool = Executors.newFixedThreadPool(Math.min(14, Runtime.getRuntime().availableProcessors()));
      List<Future<?>> jobs = new ArrayList<>();
      for (Tier tier : tiers) {
         for (SyntheticTerrain.Kind kind : SyntheticTerrain.Kind.values()) {
            for (int seed = seeds[0]; seed <= seeds[1]; seed++) {
               int s = seed;
               jobs.add(pool.submit(() -> {
                  // (The switch set in each job: it is the thread's own, CastleProbe.)
                  CastleWalls.prebuiltHere(true);
                  try {
                     lines.add(map(tier, kind, s, dir));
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
      CastleWalls.prebuiltHere(false);
      Collections.sort(lines);
      List<Long> ms = new ArrayList<>(PLAN_MS);
      Collections.sort(ms);
      lines.add(String.format("~ planning: %d towns, %d ms in all, median %d ms, slowest %d ms", ms.size(), ms.stream().mapToLong(Long::longValue).sum(),
         ms.isEmpty() ? 0 : ms.get(ms.size() / 2), ms.isEmpty() ? 0 : ms.get(ms.size() - 1)));
      java.nio.file.Files.write(new File(dir, "castle-town.txt").toPath(), lines);
      lines.forEach(l -> System.out.println("CTMAP " + l));
   }

   private static String map(Tier tier, SyntheticTerrain.Kind kind, int seed, File dir) throws Exception {
      String at = tier.id + "-" + kind.name().toLowerCase() + "-" + seed;
      SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 1000.0);
      int[] probe = new int[3];
      CastleWalls.PROBE.set(probe);
      StringBuilder trace = new StringBuilder();
      if (TRACE) {
         CastleWalls.TRACE.set(trace);
      }

      long t0 = System.nanoTime();
      List<String> spurs = new ArrayList<>();
      WallLayout.SPURS.set(spurs);
      var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
      // (The plan is worked out when first asked for.)
      CityPlan plan = settled.blocks();
      BuildPlan build = BuildPlan.of(plan, settled.land());
      WallLayout.SPURS.remove();
      PLAN_MS.add((System.nanoTime() - t0) / 1_000_000L);
      CastleWalls.PROBE.remove();
      CastleWalls.TRACE.remove();
      if (TRACE) {
         java.nio.file.Files.writeString(new File(dir, at + "-trace.txt").toPath(), trace);
      }
      List<Castles> castles = build.castles();
      if (castles.isEmpty()) {
         List<String> alone = build.castleWallsAlone();
         return at + ": no castle" + (alone.isEmpty() ? "" : "; CASTLE WALL WITH NO CASTLE: " + String.join("; ", alone));
      }
      RealGround real = CastleTemplateTest.real(terrain);
      int[] b = build.bounds();
      int w = b[2] - b[0] + 1;
      int h = b[3] - b[1] + 1;
      int[] top = new int[w * h];
      Material[] mat = new Material[w * h];
      java.util.Arrays.fill(top, Integer.MIN_VALUE);
      // (For the walk on foot: each column's ground (its built top, else the land's), its top's material, whether it
      // was built (so no longer under water), and the blocks over it as bits from ground - 4: set, or dug out (air).)
      int[] ground = new int[w * h];
      java.util.Arrays.fill(ground, Integer.MIN_VALUE);
      Material[] colTop = new Material[w * h];
      boolean[] built = new boolean[w * h];
      int[] solid = new int[w * h];
      int[] dug = new int[w * h];
      List<int[]> tpl = new ArrayList<>();
      List<ChunkWork.Block> blocks = new ArrayList<>();
      for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
         for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
            ChunkWork work = build.chunk(cx, cz, real);
            for (ChunkWork.Template t : work.templates) {
               tpl.add(new int[]{t.x(), t.z(), t.w(), t.d()});
            }
            for (ChunkWork.Column col : work.columns) {
               int i = col.x() - b[0];
               int j = col.z() - b[1];
               if (i >= 0 && j >= 0 && i < w && j < h && (!built[i * h + j] || col.y() >= ground[i * h + j])) {
                  ground[i * h + j] = col.y();
                  colTop[i * h + j] = col.top();
                  built[i * h + j] = true;
               }
               if (i < 0 || j < 0 || i >= w || j >= h || col.top() == null || col.top() == Material.GRASS || col.top() == Material.NATURAL || col.top() == Material.FILL) {
                  continue;
               }
               if (col.y() >= top[i * h + j]) {
                  top[i * h + j] = col.y();
                  mat[i * h + j] = col.top();
               }
            }
            for (ChunkWork.Block k : work.blocks) {
               int i = k.x() - b[0];
               int j = k.z() - b[1];
               if (i >= 0 && j >= 0 && i < w && j < h) {
                  blocks.add(k);
               }
               if (i < 0 || j < 0 || i >= w || j >= h || k.material() == Material.AIR) {
                  continue;
               }
               if (k.y() >= top[i * h + j]) {
                  top[i * h + j] = k.y();
                  mat[i * h + j] = k.material();
               }
            }
         }
      }

      for (int i = 0; i < w; i++) {
         for (int j = 0; j < h; j++) {
            if (!built[i * h + j]) {
               ground[i * h + j] = real.ground(b[0] + i, b[1] + j);
            }
         }
      }
      for (ChunkWork.Block k : blocks) {
         int c = (k.x() - b[0]) * h + (k.z() - b[1]);
         int bit = k.y() - (ground[c] - 4);
         if (bit < 0 || bit >= 31) {
            continue;
         }
         if (k.material() == Material.AIR) {
            dug[c] |= 1 << bit;
            solid[c] &= ~(1 << bit);
         } else if (!PASS.contains(k.material())) {
            solid[c] |= 1 << bit;
            dug[c] &= ~(1 << bit);
         }
      }

      // (The walk: water and every built wall stretch (3 wide) barred, but within 3.5 of a gate; the castle's template
      // box barred too, but its gate.)
      boolean[] bar = new boolean[w * h];
      for (int i = 0; i < w; i++) {
         for (int j = 0; j < h; j++) {
            // (Water barred but where something is built over it: a bridge, a ford's paving.)
            bar[i * h + j] = terrain.water(b[0] + i + 0.5, b[1] + j + 0.5) && mat[i * h + j] == null;
         }
      }
      // (The town's own gates shut: the walk stays inside the town; inner rings' and the castle's open.)
      List<double[]> gates = new ArrayList<>();
      for (CityPlan.Wall wl : plan.walls()) {
         if (!"outer".equals(wl.kind())) {
            gates.addAll(wl.gates());
         }
      }
      for (Castles c : castles) {
         if (c.gate != null) {
            gates.add(c.gate);
         }
      }
      for (CityPlan.Wall wl : plan.walls()) {
         List<double[]> l = wl.line();
         for (int s = 0; s + 1 < l.size(); s++) {
            if (s < wl.sections().size() && !wl.sections().get(s)) {
               continue;
            }
            double[] p = l.get(s);
            double[] q = l.get(s + 1);
            double len = Math.hypot(q[0] - p[0], q[1] - p[1]);
            for (double t = 0; t <= len; t += 0.5) {
               double x = p[0] + (q[0] - p[0]) * t / Math.max(1e-9, len);
               double z = p[1] + (q[1] - p[1]) * t / Math.max(1e-9, len);
               boolean gap = false;
               for (double[] g : gates) {
                  gap |= Math.hypot(g[0] - x, g[1] - z) < 3.5;
               }
               if (gap) {
                  continue;
               }
               for (int dx = -1; dx <= 1; dx++) {
                  for (int dz = -1; dz <= 1; dz++) {
                     int i = (int)Math.floor(x) + dx - b[0];
                     int j = (int)Math.floor(z) + dz - b[1];
                     if (i >= 0 && j >= 0 && i < w && j < h) {
                        bar[i * h + j] = true;
                     }
                  }
               }
            }
         }
      }
      for (Castles c : castles) {
         for (int i = 0; i < w; i++) {
            for (int j = 0; j < h; j++) {
               if (Shapes.inside(c.line, b[0] + i + 0.5, b[1] + j + 0.5)) {
                  bar[i * h + j] = true;
               }
            }
         }
      }
      boolean[] seen = new boolean[w * h];
      ArrayDeque<int[]> q = new ArrayDeque<>();
      int si = (int)Math.floor(plan.centreX()) - b[0];
      int sj = (int)Math.floor(plan.centreZ()) - b[1];
      // (From the free cell nearest the middle.)
      outer:
      for (int r = 0; r < 40; r++) {
         for (int di = -r; di <= r; di++) {
            for (int dj = -r; dj <= r; dj++) {
               int i = si + di;
               int j = sj + dj;
               if (i >= 0 && j >= 0 && i < w && j < h && !bar[i * h + j]) {
                  si = i;
                  sj = j;
                  break outer;
               }
            }
         }
      }
      q.add(new int[]{si, sj});
      seen[si * h + sj] = true;
      while (!q.isEmpty()) {
         int[] c = q.poll();
         for (int[] d : WAYS) {
            int i = c[0] + d[0];
            int j = c[1] + d[1];
            if (i >= 0 && j >= 0 && i < w && j < h && !bar[i * h + j] && !seen[i * h + j]) {
               seen[i * h + j] = true;
               q.add(new int[]{i, j});
            }
         }
      }

      // (The walk on foot: each column's standing level (the lowest solid block with two free over it, from ground - 4; over
      // unbuilt water only something built over the bed), a step of at most one between neighbours; the castle's line
      // barred, the small templates' boxes (landmarks) barred, the town's outer gates shut.)
      int[] stand = new int[w * h];
      for (int i = 0; i < w; i++) {
         for (int j = 0; j < h; j++) {
            int k = i * h + j;
            boolean wet = !built[k] && terrain.water(b[0] + i + 0.5, b[1] + j + 0.5);
            stand[k] = Integer.MIN_VALUE;
            for (int bit = wet ? 5 : 0; bit < 29; bit++) {
               if (solidAt(solid[k], dug[k], bit) && !solidAt(solid[k], dug[k], bit + 1) && !solidAt(solid[k], dug[k], bit + 2)) {
                  stand[k] = ground[k] - 4 + bit;
                  break;
               }
            }
         }
      }
      boolean[] shut = new boolean[w * h];
      for (int[] t : tpl) {
         // (The town's gatehouses are templates too: open with the gates.)
         boolean gatehouse = false;
         for (CityPlan.Wall wl : plan.walls()) {
            for (double[] gt : "outer".equals(wl.kind()) ? wl.gates() : List.<double[]>of()) {
               gatehouse |= gt[0] > t[0] - 6 && gt[0] < t[0] + t[2] + 6 && gt[1] > t[1] - 6 && gt[1] < t[1] + t[3] + 6;
            }
         }
         if (t[2] <= 60 && t[3] <= 60 && !(OPEN && gatehouse)) {
            for (int i = Math.max(0, t[0] - b[0]); i < Math.min(w, t[0] + t[2] - b[0]); i++) {
               for (int j = Math.max(0, t[1] - b[1]); j < Math.min(h, t[1] + t[3] - b[1]); j++) {
                  shut[i * h + j] = true;
               }
            }
         }
      }
      for (CityPlan.Wall wl : plan.walls()) {
         if ("outer".equals(wl.kind()) && !OPEN) {
            for (double[] gt : wl.gates()) {
               for (int dx = -4; dx <= 4; dx++) {
                  for (int dz = -4; dz <= 4; dz++) {
                     int i = (int)Math.floor(gt[0]) + dx - b[0];
                     int j = (int)Math.floor(gt[1]) + dz - b[1];
                     if (i >= 0 && j >= 0 && i < w && j < h) {
                        shut[i * h + j] = true;
                     }
                  }
               }
            }
         }
      }
      for (Castles c : castles) {
         for (int i = 0; i < w; i++) {
            for (int j = 0; j < h; j++) {
               if (Shapes.inside(c.line, b[0] + i + 0.5, b[1] + j + 0.5)) {
                  shut[i * h + j] = true;
               }
            }
         }
      }
      int[] dist = new int[w * h];
      java.util.Arrays.fill(dist, -1);
      int fi = (int)Math.floor(plan.centreX()) - b[0];
      int fj = (int)Math.floor(plan.centreZ()) - b[1];
      // (From the street cell nearest the middle.)
      foot:
      for (int r = 0; r < 60; r++) {
         for (int di = -r; di <= r; di++) {
            for (int dj = -r; dj <= r; dj++) {
               int i = fi + di;
               int j = fj + dj;
               if (i >= 0 && j >= 0 && i < w && j < h && !shut[i * h + j] && stand[i * h + j] != Integer.MIN_VALUE && street(colTop[i * h + j])) {
                  fi = i;
                  fj = j;
                  break foot;
               }
            }
         }
      }
      ArrayDeque<int[]> fq = new ArrayDeque<>();
      fq.add(new int[]{fi, fj});
      dist[fi * h + fj] = 0;
      while (!fq.isEmpty()) {
         int[] c = fq.poll();
         int k0 = c[0] * h + c[1];
         for (int[] d : WAYS) {
            int i = c[0] + d[0];
            int j = c[1] + d[1];
            int k = i * h + j;
            if (i >= 0 && j >= 0 && i < w && j < h && dist[k] < 0 && !shut[k] && stand[k] != Integer.MIN_VALUE && Math.abs(stand[k] - stand[k0]) <= 1) {
               dist[k] = dist[k0] + 1;
               fq.add(new int[]{i, j});
            }
         }
      }

      // (-Ps2.walkAt=<town>:x,z: the walk round that spot told, 31 by 31: each column's standing level, r reached, - not,
      // S shut, ~ nowhere to stand; and the plan's bridges near it.)
      String walkAt = System.getProperty("s2.walkAt", "");
      if (walkAt.startsWith(at + ":")) {
         String[] xz = walkAt.substring(at.length() + 1).split(",");
         int wx = Integer.parseInt(xz[0].trim());
         int wz = Integer.parseInt(xz[1].trim());
         StringBuilder sb = new StringBuilder("walk round " + wx + " " + wz + " (rows z, columns x from " + (wx - 15) + ")\n");
         for (double[] br : plan.bridges()) {
            if (Math.hypot(br[0] - wx, br[1] - wz) < 60.0) {
               sb.append("bridge ").append(java.util.Arrays.toString(br)).append('\n');
            }
         }
         for (StreetLayout.Bridge br : build.streets.bridges) {
            double[] mid = br.line().get(br.line().size() / 2);
            if (Math.hypot(mid[0] - wx, mid[1] - wz) < 60.0) {
               sb.append(String.format("built bridge: deck %d, half %.1f, water %d to %d of %d points%n", br.deck(), br.half(), br.waterFrom(), br.waterTo(), br.line().size()));
               for (int pt = 0; pt < br.line().size(); pt++) {
                  if (pt < 4 || pt >= br.line().size() - 4 || pt == br.waterFrom() || pt == br.waterTo()) {
                     sb.append(String.format("  point %d at %.1f %.1f height %.2f%n", pt, br.line().get(pt)[0], br.line().get(pt)[1], br.heights()[pt]));
                  }
               }
            }
         }
         // (The spot's own columns, 5 by 5: the column's ground and top, and each block laid on it.)
         for (int z = wz - 2; z <= wz + 2; z++) {
            for (int x = wx - 2; x <= wx + 2; x++) {
               int k = (x - b[0]) * h + (z - b[1]);
               sb.append(String.format("column %d %d: ground %d %s, stand %d;", x, z, ground[k], colTop[k], stand[k]));
               for (ChunkWork.Block bl : blocks) {
                  if (bl.x() == x && bl.z() == z && bl.y() >= ground[k] - 2 && bl.y() <= ground[k] + 5) {
                     sb.append(String.format(" %d %s %s", bl.y(), bl.material(), bl.shape()));
                  }
               }
               sb.append('\n');
            }
         }

         for (int z = wz - 15; z <= wz + 15; z++) {
            sb.append(String.format("%5d ", z));
            for (int x = wx - 15; x <= wx + 15; x++) {
               int i = x - b[0];
               int j = z - b[1];
               int k = i * h + j;
               if (i < 0 || j < 0 || i >= w || j >= h) {
                  sb.append("  ?  ");
               } else if (shut[k]) {
                  sb.append("  S  ");
               } else if (stand[k] == Integer.MIN_VALUE) {
                  sb.append("  ~  ");
               } else {
                  sb.append(String.format("%3d%s ", stand[k], dist[k] >= 0 ? "r" : "-"));
               }
            }
            sb.append('\n');
         }
         java.nio.file.Files.writeString(new File(dir, at + "-walk.txt").toPath(), sb.toString());
      }

      int s = 3;
      BufferedImage img = new BufferedImage(w * s, h * s + 20, BufferedImage.TYPE_INT_RGB);
      Graphics2D g = img.createGraphics();
      g.setColor(new Color(0x7FA35B));
      g.fillRect(0, 0, w * s, h * s + 20);
      for (int i = 0; i < w; i++) {
         for (int j = 0; j < h; j++) {
            Material m = mat[i * h + j];
            Color c;
            if (m == null) {
               c = terrain.water(b[0] + i + 0.5, b[1] + j + 0.5) ? new Color(0x4A7FB5) : new Color(0x7FA35B);
            } else {
               c = colour(m);
               int shade = Math.max(-40, Math.min(40, (top[i * h + j] - (int)Math.round(terrain.height(b[0] + i + 0.5, b[1] + j + 0.5))) * 4));
               c = new Color(clamp(c.getRed() + shade), clamp(c.getGreen() + shade), clamp(c.getBlue() + shade));
            }
            if (TINT && dist[i * h + j] >= 0 && (i + j) % 4 == 0) {
               c = new Color(0xF0E040);
            }
            g.setColor(c);
            g.fillRect(i * s, j * s, s, s);
         }
      }
      g.setColor(new Color(0x202020));
      for (int[] t : tpl) {
         if (t[2] > 60) {
            g.drawRect((t[0] - b[0]) * s, (t[1] - b[1]) * s, t[2] * s, t[3] * s);
         }
      }
      for (CityPlan.Wall wl : plan.walls()) {
         boolean castle = "castle".equals(wl.kind());
         List<double[]> l = wl.line();
         for (int k = 0; k + 1 < l.size(); k++) {
            boolean on = k >= wl.sections().size() || wl.sections().get(k);
            g.setStroke(new BasicStroke(on ? 3f : 1f));
            g.setColor(castle ? new Color(0xC02020) : new Color(0x303030));
            g.drawLine((int)((l.get(k)[0] - b[0]) * s), (int)((l.get(k)[1] - b[1]) * s), (int)((l.get(k + 1)[0] - b[0]) * s), (int)((l.get(k + 1)[1] - b[1]) * s));
         }
         for (double[] gt : wl.gates()) {
            g.setColor(new Color(0xFFD400));
            g.fillOval((int)((gt[0] - b[0]) * s) - 6, (int)((gt[1] - b[1]) * s) - 6, 12, 12);
         }
      }
      StringBuilder out = new StringBuilder(at);
      for (Castles c : castles) {
         if (c.gate == null || c.shell == null) {
            out.append(": a castle with no gate or building");
            continue;
         }
         int[] o = WAYS[c.shell.c.front];
         double ox = c.gate[0] + o[0] * 5.0;
         double oz = c.gate[1] + o[1] * 5.0;
         int i = (int)Math.floor(ox) - b[0];
         int j = (int)Math.floor(oz) - b[1];
         boolean reached = false;
         for (int di = -2; di <= 2; di++) {
            for (int dj = -2; dj <= 2; dj++) {
               int ii = i + di;
               int jj = j + dj;
               reached |= ii >= 0 && jj >= 0 && ii < w && jj < h && seen[ii * h + jj];
            }
         }
         g.setColor(new Color(0xE02020));
         g.fillOval((int)((c.gate[0] - b[0]) * s) - 8, (int)((c.gate[1] - b[1]) * s) - 8, 16, 16);
         g.setStroke(new BasicStroke(3f));
         g.drawLine((int)((c.gate[0] - b[0]) * s), (int)((c.gate[1] - b[1]) * s), (int)((ox + o[0] * 10 - b[0]) * s), (int)((oz + o[1] * 10 - b[1]) * s));
         // (How far the gate is from the middle as the crow flies, and whether it opens inside the town's outer wall.)
         int best = -1;
         for (int di = -3; di <= 3; di++) {
            for (int dj = -3; dj <= 3; dj++) {
               int ii = i + di;
               int jj = j + dj;
               if (ii >= 0 && jj >= 0 && ii < w && jj < h && dist[ii * h + jj] >= 0 && (best < 0 || dist[ii * h + jj] < best)) {
                  best = dist[ii * h + jj];
               }
            }
         }
         double crow = Math.hypot(c.gate[0] - plan.centreX(), c.gate[1] - plan.centreZ());
         // (The castle land's ground: the tops of the columns it owns outside its line.)
         java.util.Map<String, Integer> land = new java.util.HashMap<>();
         int landN = 0;
         double[] lb = Shapes.box(c.line);
         for (int x = (int)lb[0] - 80; x <= lb[2] + 80; x++) {
            for (int z = (int)lb[1] - 80; z <= lb[3] + 80; z++) {
               int ii = x - b[0];
               int jj = z - b[1];
               if (ii >= 0 && jj >= 0 && ii < w && jj < h && c.owns(x, z) && !Shapes.inside(c.line, x + 0.5, z + 0.5)) {
                  land.merge(String.valueOf(colTop[ii * h + jj]), 1, Integer::sum);
                  landN++;
               }
            }
         }
         StringBuilder lt = new StringBuilder();
         final int ln = Math.max(1, landN);
         land.entrySet().stream().sorted((p1, p2) -> p2.getValue() - p1.getValue()).limit(3)
            .forEach(e -> lt.append(' ').append(e.getKey()).append(' ').append(100 * e.getValue() / ln).append('%'));
         // (Where the castle road's foot is: the street nearest the way's end, gate + front x 16.)
         double fx = c.gate[0] + o[0] * 16.0;
         double fz = c.gate[1] + o[1] * 16.0;
         double near = 99;
         for (int di = -12; di <= 12; di++) {
            for (int dj = -12; dj <= 12; dj++) {
               int ii = (int)Math.floor(fx) + di - b[0];
               int jj = (int)Math.floor(fz) + dj - b[1];
               if (ii >= 0 && jj >= 0 && ii < w && jj < h && street(colTop[ii * h + jj]) && !c.owns(b[0] + ii, b[1] + jj)) {
                  near = Math.min(near, Math.hypot(di, dj));
               }
            }
         }
         boolean inTown = false;
         for (CityPlan.Wall wl : plan.walls()) {
            inTown |= "outer".equals(wl.kind()) && wl.line().size() >= 3 && Shapes.inside(wl.line(), ox, oz);
         }
         out.append(inTown ? "; gate opens INSIDE the town wall" : "; gate opens OUTSIDE the town wall");
         // (Where the castle stands, its line's middle: to see which castles a change moved.)
         double[] mid = Shapes.centre(c.line);
         out.append(String.format(" (castle at %.0f %.0f)", mid[0], mid[1]));
         // (Which of the castle's sides the town's wall takes (both corners on it), and which holds the gate.)
         List<double[]> cl = c.line;
         int gs = -1;
         double gd = Double.MAX_VALUE;
         StringBuilder joined = new StringBuilder();
         for (int k = 0; k < cl.size(); k++) {
            double[] p1 = cl.get(k);
            double[] p2 = cl.get((k + 1) % cl.size());
            double d = Shapes.segment(c.gate[0], c.gate[1], p1, p2);
            if (d < gd) {
               gd = d;
               gs = k;
            }
            for (CityPlan.Wall wl : plan.walls()) {
               if ("outer".equals(wl.kind()) && near(wl.line(), p1) && near(wl.line(), p2)) {
                  joined.append(k).append(' ');
               }
            }
         }
         out.append(String.format(" (sides %d, gate side %d, town wall on sides %s)", cl.size(), gs, joined.toString().trim()));
         // (How the town wall meets the castle, by where the castle's points it takes lie along the front's way: "ring" its
         // back taken and the front free, "front" a point by the gate side taken, "side" only the sides', "none"; and the
         // arms' length, the town wall's stretches with one end on the castle's line.)
         double[] cc = Shapes.centre(cl);
         double rr = 1.0;
         for (double[] q0 : cl) {
            rr = Math.max(rr, Math.hypot(q0[0] - cc[0], q0[1] - cc[1]));
         }
         double tMin = 9.0;
         double tMax = -9.0;
         double arms = 0.0;
         for (CityPlan.Wall wl : plan.walls()) {
            if (!"outer".equals(wl.kind())) {
               continue;
            }
            for (double[] q0 : cl) {
               if (near(wl.line(), q0)) {
                  double t = ((q0[0] - cc[0]) * o[0] + (q0[1] - cc[1]) * o[1]) / rr;
                  tMin = Math.min(tMin, t);
                  tMax = Math.max(tMax, t);
               }
            }
            List<double[]> ol = wl.line();
            for (int k = 0; k + 1 < ol.size(); k++) {
               boolean e1 = Shapes.edge(ol.get(k)[0], ol.get(k)[1], cl) < 1.5;
               boolean e2 = Shapes.edge(ol.get(k + 1)[0], ol.get(k + 1)[1], cl) < 1.5;
               if (e1 != e2) {
                  arms += Math.hypot(ol.get(k + 1)[0] - ol.get(k)[0], ol.get(k + 1)[1] - ol.get(k)[1]);
               }
            }
         }
         String join = tMax < -8.0 ? "none" : tMax > 0.5 ? "front" : tMin < -0.5 ? "ring" : "side";
         out.append(String.format("; join %s, arms %.0f; fit grown %d%s, plots cleared %d", join, arms, probe[0], probe[1] > 0 ? " OVERHANG" : "", probe[2]));
         out.append(String.format(": castle gate by walls %s; on foot %s; road foot %s; land %d:%s; %s", reached ? "REACHED" : "NOT REACHED",
            best < 0 ? "NOT REACHED" : String.format("REACHED in %d steps (%.1f x the %.0f straight)", best, best / Math.max(1.0, crow), crow),
            near > 98 ? "no street within 12" : String.format("a street %.0f away", near), landN, lt, c.placing != null ? "template" : "NOT A TEMPLATE"));
      }
      g.setColor(Color.WHITE);
      g.setFont(g.getFont().deriveFont(12f));
      g.drawString(at + out.substring(at.length()) + "  (tinted: reached from the middle inside the town)", 4, h * s + 14);
      g.dispose();
      ImageIO.write(img, "png", new File(dir, at + ".png"));
      // (Close up: the castle and 70 round it.)
      double[] cb = Shapes.box(castles.get(0).line);
      int x0 = Math.max(0, ((int)cb[0] - 70 - b[0]) * s);
      int z0 = Math.max(0, ((int)cb[1] - 70 - b[1]) * s);
      int x1 = Math.min(w * s, ((int)cb[2] + 70 - b[0]) * s);
      int z1 = Math.min(h * s, ((int)cb[3] + 70 - b[1]) * s);
      ImageIO.write(img.getSubimage(x0, z0, x1 - x0, z1 - z0), "png", new File(dir, at + "-castle.png"));
      out.append(String.format(", walls %d", plan.walls().size()));
      // (The castle's land outside its wall (1b.7): stone paving left there, by the lot it is on; and its garden's things.)
      java.util.Map<String, Integer> grey = new java.util.TreeMap<>();
      java.util.Map<String, Integer> garden = new java.util.TreeMap<>();
      for (int i = 0; i < w; i++) {
         for (int j = 0; j < h; j++) {
            double px = b[0] + i + 0.5;
            double pz = b[1] + j + 0.5;
            if (colTop[i * h + j] != Material.YARD_PAVING && colTop[i * h + j] != Material.WATER && colTop[i * h + j] != Material.GRAVEL) {
               continue;
            }
            boolean in = false;
            for (Castles c : castles) {
               in |= Shapes.inside(c.line, px, pz);
            }
            if (in) {
               continue;
            }
            String on = "street";
            for (CityPlan.Plot p : plan.plots()) {
               if (p.outline().size() >= 3 && Shapes.inside(p.outline(), px, pz)) {
                  on = p.landmark() != null ? p.landmark() : p.ward();
                  break;
               }
            }
            if (colTop[i * h + j] == Material.YARD_PAVING) {
               grey.merge(on, 1, Integer::sum);
            } else if ("citadel".equals(on) || "castle".equals(on)) {
               garden.merge(colTop[i * h + j] == Material.WATER ? "water" : "gravel", 1, Integer::sum);
            }
         }
      }
      List<CityPlan.Plot> wardLots = plan.plots().stream().filter(p -> "castle".equals(p.ward()) && p.outline().size() >= 3).toList();
      for (ChunkWork.Block k : blocks) {
         String key = k.material() == Material.BUSH ? "hedge" : k.material() == Material.LAMP_FOOT ? "lamps" : k.material() == Material.GARDEN_LOG ? "trunk"
            : k.material() == Material.STAIR_WOOD ? "benches" : k.material() == Material.CROP ? "flowers" : null;
         if (key == null || castles.stream().anyMatch(c -> Shapes.inside(c.line, k.x() + 0.5, k.z() + 0.5))) {
            continue;
         }
         // (Off the castle's lots: the avenue on a square or street before its gate, 1e.5, within 40 of a gate.)
         if (wardLots.stream().noneMatch(p -> Shapes.inside(p.outline(), k.x() + 0.5, k.z() + 0.5))) {
            if (castles.stream().anyMatch(c -> c.gate != null && Math.hypot(k.x() + 0.5 - c.gate[0], k.z() + 0.5 - c.gate[1]) < 40.0)
               && !"trunk".equals(key) && !"benches".equals(key)) {
               garden.merge("street " + key, 1, Integer::sum);
            }
            continue;
         }
         garden.merge(key, 1, Integer::sum);
      }
      out.append("; grey outside the castle " + grey + "; garden " + garden);
      // (A castle wall standing with no building in it, Q-E's "missing castle": its line not read back as a castle's
      // wall, or no template with that wall.)
      for (Castles c : castles) {
         if (c.template == null) {
            out.append("; CASTLE WITHOUT ITS BUILDING (").append(c.building == null ? "its line reads back as no castle wall" : "no template has its wall")
               .append(", ").append(c.line.size()).append(" corners)");
         }
      }
      // (A built wall stretch with an end joined to nothing: the user's 33rd list, 1e.1, a gatehouse and its wall up to the
      // castle standing alone, "not connected and not needed walls extending from the castle".)
      String free = freeEnds(build, castles);
      if (!free.isEmpty()) {
         out.append("; FREE WALL ENDS").append(free);
      }
      // (A lone gate's spur up to the castle left out, 1e.1: WallLayout.spurs.)
      if (!spurs.isEmpty()) {
         out.append("; ONE-SIDED GATES").append(String.join("", spurs));
      }
      return out.toString();
   }

   /**
    * The built wall pieces' ends joined to nothing: no other piece's end or line by it (across a gate, its width and a
    * little), not on a castle's line. " at x z (piece length, a gate by it)" each; empty where none.
    */
   static String freeEnds(BuildPlan build, List<Castles> castles) {
      StringBuilder out = new StringBuilder();
      List<WallLayout.Piece> pieces = build.walls.pieces;
      for (WallLayout.Piece p : pieces) {
         double len = Math.hypot(p.bx() - p.ax(), p.bz() - p.az());
         for (double[] e : new double[][]{{p.ax(), p.az()}, {p.bx(), p.bz()}}) {
            boolean joined = false;
            WallLayout.Gate by = null;
            for (WallLayout.Gate g : build.walls.gates) {
               if (Math.hypot(e[0] - g.x(), e[1] - g.z()) <= g.half() + 2.5) {
                  by = g;
               }
            }
            double reach = by != null ? 2.0 * by.half() + 4.0 : 1.5;
            for (WallLayout.Piece q : pieces) {
               if (q == p) {
                  continue;
               }
               double end = Math.min(Math.hypot(e[0] - q.ax(), e[1] - q.az()), Math.hypot(e[0] - q.bx(), e[1] - q.bz()));
               if (end <= reach || Shapes.segment(e[0], e[1], new double[]{q.ax(), q.az()}, new double[]{q.bx(), q.bz()}) <= q.half() + 1.0) {
                  joined = true;
                  break;
               }
            }
            for (Castles c : castles) {
               joined |= Shapes.edge(e[0], e[1], c.line) <= c.half + 4.0;
            }
            if (!joined) {
               out.append(String.format(" at %.0f %.0f (%s piece %.0f long%s)", e[0], e[1], p.kind(), len, by != null ? ", a gate by it" : ""));
            }
         }
      }
      // (A gate with a wall on one side only, the 33rd list's 1e.1: a lone gatehouse at a wall's end.)
      for (WallLayout.Gate g : build.walls.gates) {
         boolean[] side = new boolean[2];
         for (int s = 0; s < 2; s++) {
            double sx = g.x() + (s == 0 ? 1 : -1) * g.dx() * (g.half() + 2.0);
            double sz = g.z() + (s == 0 ? 1 : -1) * g.dz() * (g.half() + 2.0);
            for (WallLayout.Piece q : pieces) {
               side[s] |= Shapes.segment(sx, sz, new double[]{q.ax(), q.az()}, new double[]{q.bx(), q.bz()}) <= q.half() + 3.0;
            }
            for (Castles c : castles) {
               side[s] |= Shapes.edge(sx, sz, c.line) <= c.half + 4.0;
            }
         }
         if (side[0] != side[1]) {
            out.append(String.format(" LONE GATE at %.0f %.0f (%s)", g.x(), g.z(), g.kind()));
         }
      }
      return out.toString();
   }

   /** Whether a column's bit (from ground - 4) is solid: a block set there, or the ground (bits up to 4) not dug out. */
   private static boolean solidAt(int solid, int dug, int bit) {
      return (dug & 1 << bit) == 0 && ((solid & 1 << bit) != 0 || bit <= 4);
   }

   /** A street's top. */
   private static boolean street(Material m) {
      return m == Material.PAVING || m == Material.COBBLE || m == Material.GRAVEL || m == Material.DIRT_PATH;
   }

   /** What one walks through. */
   private static final java.util.Set<Material> PASS = java.util.EnumSet.of(Material.DOOR_LOWER, Material.DOOR_UPPER, Material.GATE_LEAF,
      Material.PORTCULLIS, Material.CARPET, Material.TORCH, Material.WALL_TORCH, Material.LANTERN, Material.LANTERN_HANGING, Material.BANNER,
      Material.WALL_BANNER, Material.FLAG_CLOTH, Material.OMINOUS_BANNER, Material.CANDLE, Material.SACRED_CANDLE, Material.VINE, Material.BUTTON,
      Material.COBWEB, Material.LILY_PAD, Material.CROP, Material.GARDEN_PLANT, Material.MARKER, Material.MARKER_LANDMARK, Material.MARKER_SHED,
      Material.LADDER, Material.CHAIN, Material.SACRED_CHAIN, Material.TRAPDOOR);

   /** Whether a point is on a line (within 1.5 of a stretch). */
   private static boolean near(List<double[]> line, double[] p) {
      for (int k = 0; k + 1 < line.size(); k++) {
         if (Shapes.segment(p[0], p[1], line.get(k), line.get(k + 1)) < 1.5) {
            return true;
         }
      }
      return false;
   }

   private static int clamp(int v) {
      return Math.max(0, Math.min(255, v));
   }

   private static Color colour(Material m) {
      String n = m.name();
      if (n.contains("PATH") || n.contains("ROAD") || n.contains("GRAVEL") || n.contains("STREET") || n.contains("COBBLE")) return new Color(0xB89B6A);
      if (n.contains("PAVING") || n.contains("YARD")) return new Color(0xA8A8A0);
      if (n.contains("ROOF")) return new Color(0x8A4A3A);
      if (n.contains("WALL") || n.contains("PARAPET") || n.contains("TOWER")) return new Color(0x6A6A6A);
      if (n.contains("LEAVES") || n.contains("GRASS") || n.contains("BUSH") || n.contains("HEDGE")) return new Color(0x3F6E2A);
      if (n.contains("WATER")) return new Color(0x4A7FB5);
      if (n.contains("CROP") || n.contains("FARM") || n.contains("FIELD")) return new Color(0xC8B048);
      int hsh = n.hashCode();
      return new Color(0x80 + (hsh & 0x3F), 0x80 + ((hsh >> 6) & 0x3F), 0x80 + ((hsh >> 12) & 0x3F));
   }
}
