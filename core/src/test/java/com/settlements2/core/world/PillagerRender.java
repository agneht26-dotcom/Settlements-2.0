/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The pillagers' sites' workbench (the redesign, docs/PILLAGERS-REDESIGN.md): each site planned on plains and hills,
 * built, and drawn from above from its blocks, Gemini's buildings' lots outlined and named (their templates come with
 * the merge), the outpost's watchtower template a dark square. `./gradlew :core:castleBench --tests "*PillagerRender"
 * -Ps2.bench=outpost,war_camp,fortress` (the tiers' ids; the outpost when left out); into build/claude/renders/pillager-*.png,
 * with the buildings each site wants and those that found no lot printed ("PRENDER   tier").
 */
@Tag("bench")
class PillagerRender {
   @Test
   void render() throws Exception {
      String words = System.getProperty("s2.bench", "");
      for (String id : (words.isEmpty() ? "outpost" : words).split(",")) {
         this.render(Tier.byId(id.trim()));
      }
   }

   private void render(Tier tier) throws Exception {
      // (The sites: two each on plains and hills at 0, 0; a cove's the coast's atlas's first three, as CampTest's.)
      java.util.List<Object[]> sites = new java.util.ArrayList<>();
      if (tier == Tier.COVE) {
         SyntheticTerrain coast = new SyntheticTerrain(SyntheticTerrain.Kind.COAST, 5, 3200.0);
         Atlas.Options o = new Atlas.Options();
         o.half = 3000.0;
         for (Atlas.Site site : Atlas.plan(coast, 42L, o).sites) {
            if (site.tier() == Tier.COVE && sites.size() < 3) {
               sites.add(new Object[]{coast, SyntheticTerrain.Kind.COAST, sites.size() + 1, site.x(), site.z(), site.seed()});
            }
         }
      } else {
         for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.PLAINS, SyntheticTerrain.Kind.HILLS}) {
            // (-Ps2.seeds=n for more of each: the empty-lot check over many sites.)
            for (int seed = 1; seed <= Integer.parseInt(System.getProperty("s2.seeds", "2")); seed++) {
               sites.add(new Object[]{new SyntheticTerrain(kind, seed, 1000.0), kind, seed, 0.0, 0.0, (long)seed});
            }
         }
      }

      for (Object[] site : sites) {
         {
            SyntheticTerrain terrain = (SyntheticTerrain)site[0];
            SyntheticTerrain.Kind kind = (SyntheticTerrain.Kind)site[1];
            int seed = (Integer)site[2];
            var settled = SettlementPlanner.builtIn().plan(terrain, (Double)site[3], (Double)site[4], tier, (Long)site[5]);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            CityPlan plan = settled.blocks();
            RealGround real = new RealGround() {
               public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
               public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
            };
            int[] b = build.bounds();
            int w = b[2] - b[0] + 1;
            int h = b[3] - b[1] + 1;
            int[] top = new int[w * h];
            Material[] mat = new Material[w * h];
            java.util.Arrays.fill(top, Integer.MIN_VALUE);
            Map<Material, Integer> n = new TreeMap<>();
            int templates = 0;
            java.util.List<int[]> tpl = new java.util.ArrayList<>();
            for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
               for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
                  ChunkWork work = build.chunk(cx, cz, real);
                  templates += work.templates.size();
                  for (ChunkWork.Template t : work.templates) {
                     tpl.add(new int[]{t.x(), t.z(), t.w(), t.d()});
                  }
                  // (The ground's columns first: the paths and the pens' floors.)
                  for (ChunkWork.Column col : work.columns) {
                     int i = col.x() - b[0];
                     int j = col.z() - b[1];
                     if (i < 0 || j < 0 || i >= w || j >= h || col.top() == null || col.top() == Material.GRASS || col.top() == Material.NATURAL || col.top() == Material.FILL) {
                        continue;
                     }

                     if (col.y() >= top[i * h + j]) {
                        top[i * h + j] = col.y();
                        mat[i * h + j] = col.top();
                     }
                  }

                  for (ChunkWork.Block k : work.blocks) {
                     n.merge(k.material(), 1, Integer::sum);
                     int i = k.x() - b[0];
                     int j = k.z() - b[1];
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

            int s = 3;
            BufferedImage img = new BufferedImage(w * s, h * s + 20, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = img.createGraphics();
            g.setColor(new Color(0x7FA35B));
            g.fillRect(0, 0, w * s, h * s + 20);
            Map<Material, Color> colours = new HashMap<>();
            for (int i = 0; i < w; i++) {
               for (int j = 0; j < h; j++) {
                  Material m = mat[i * h + j];
                  if (m == null) {
                     if (terrain.water(b[0] + i + 0.5, b[1] + j + 0.5)) {
                        g.setColor(new Color(0x4A7FB5));
                        g.fillRect(i * s, j * s, s, s);
                     }
                     continue;
                  }

                  Color c = colours.computeIfAbsent(m, PillagerRender::colour);
                  int shade = Math.max(-40, Math.min(40, (top[i * h + j] - (int)Math.round(terrain.height(b[0] + i + 0.5, b[1] + j + 0.5))) * 4));
                  g.setColor(new Color(clamp(c.getRed() + shade), clamp(c.getGreen() + shade), clamp(c.getBlue() + shade)));
                  g.fillRect(i * s, j * s, s, s);
               }
            }

            g.setFont(g.getFont().deriveFont(11f));
            g.setColor(new Color(0x202020));
            for (int[] t : tpl) {
               g.fillRect((t[0] - b[0]) * s, (t[1] - b[1]) * s, t[2] * s, t[3] * s);
            }
            Map<String, Integer> lots = new TreeMap<>();
            for (CityPlan.Plot p : plan.plots()) {
               lots.merge(p.landmark() != null ? p.landmark() : p.use(), 1, Integer::sum);
               if (p.landmark() == null || p.footprint() == null) {
                  continue;
               }

               double[] box = Shapes.box(p.footprint());
               g.setColor(new Color(0xFFD400));
               g.drawRect((int)((box[0] - b[0]) * s), (int)((box[1] - b[1]) * s), (int)((box[2] - box[0]) * s), (int)((box[3] - box[1]) * s));
               g.setColor(Color.BLACK);
               g.drawString(p.landmark().replace("pillager_", ""), (int)((box[0] - b[0]) * s) + 2, (int)((box[1] - b[1]) * s) + 12);
            }

            // (What the site wants against what found a lot: PillagerKinds.)
            Map<String, Integer> wanted = new TreeMap<>();
            com.settlements2.core.city.PillagerKinds.Want centre = com.settlements2.core.city.PillagerKinds.centre(tier);
            if (centre != null) {
               wanted.merge(com.settlements2.core.city.PillagerKinds.landmark(centre), centre.count(), Integer::sum);
            }

            for (com.settlements2.core.city.PillagerKinds.Want want : com.settlements2.core.city.PillagerKinds.wants(tier)) {
               wanted.merge(com.settlements2.core.city.PillagerKinds.landmark(want), want.count(), Integer::sum);
            }

            // (The citadel's fort's keep and what stands round it.)
            if (tier == Tier.CITADEL) {
               wanted.merge(com.settlements2.core.city.PillagerKinds.landmark(new com.settlements2.core.city.PillagerKinds.Want(
                  com.settlements2.core.city.PillagerKinds.WARLORDS_FORT, true, 1)), 1, Integer::sum);
               for (com.settlements2.core.city.PillagerKinds.Want want : com.settlements2.core.city.PillagerKinds.CITADEL_FORT_INSIDE) {
                  wanted.merge(com.settlements2.core.city.PillagerKinds.landmark(want), want.count(), Integer::sum);
               }
            }

            StringBuilder missing = new StringBuilder();
            int placed = 0;
            for (Map.Entry<String, Integer> e : wanted.entrySet()) {
               int got = lots.getOrDefault(e.getKey(), 0);
               placed += Math.min(got, e.getValue());
               if (got < e.getValue()) {
                  missing.append(' ').append(e.getKey().replace("pillager_", "")).append(' ').append(got).append('/').append(e.getValue());
               }
            }

            System.out.println("PRENDER   tier " + plan.tier() + " placed " + placed + " of " + wanted.values().stream().mapToInt(Integer::intValue).sum()
               + " walls " + plan.walls().size() + " missing" + (missing.length() == 0 ? " none" : missing));
            StringBuilder walls = new StringBuilder();
            for (CityPlan.Wall wl : plan.walls()) {
               double[] wb = Shapes.box(wl.line());
               walls.append(' ').append(wl.kind()).append(' ').append((int)(wb[2] - wb[0])).append('x').append((int)(wb[3] - wb[1])).append(" gates ")
                  .append(wl.gates().size());
            }

            System.out.println("PRENDER   walls" + walls);

            g.setColor(Color.WHITE);
            g.drawString(tier + " " + kind + " " + seed + "  " + w + " x " + h + " blocks (yellow: Gemini's lots, not merged yet)", 4, h * s + 14);
            java.io.File dir = new java.io.File(System.getProperty("s2.renders", "build/claude/renders"));
            dir.mkdirs();
            javax.imageio.ImageIO.write(img, "png", new java.io.File(dir, "pillager-" + tier.id + "-" + kind + "-" + seed + ".png"));
            System.out.println("PRENDER " + tier + " " + kind + " " + seed + " " + w + "x" + h + " templates " + templates + " lots " + lots);
            System.out.println("PRENDER   blocks " + n);
            // (How far its pieces and ways reach from the site's point: the tier's reach x 0.65 the core.)
            double reach = 0.0;
            for (CityPlan.Plot q : plan.plots()) {
               for (double[] k : q.outline() == null ? java.util.List.<double[]>of() : q.outline()) {
                  reach = Math.max(reach, Math.hypot(k[0] - (Double)site[3], k[1] - (Double)site[4]));
               }
            }

            for (java.util.List<double[]> st : plan.streets()) {
               for (double[] k : st) {
                  reach = Math.max(reach, Math.hypot(k[0] - (Double)site[3], k[1] - (Double)site[4]));
               }
            }

            System.out.println("PRENDER   reach " + Math.round(reach) + " of " + Math.round(tier.reach * 0.65));
            Map<Material, Integer> ground = new TreeMap<>();
            for (Material m : mat) {
               if (m != null) {
                  ground.merge(m, 1, Integer::sum);
               }
            }

            System.out.println("PRENDER   tops " + ground);
         }
      }
   }

   private static int clamp(int v) {
      return Math.max(0, Math.min(255, v));
   }

   private static Color colour(Material m) {
      String s = m.name();
      if (s.contains("TENT")) return new Color(0xB03030);
      if (s.contains("PALISADE")) return new Color(0x5A3A1E);
      if (s.contains("PATH") || s.contains("ROAD") || s.contains("GRAVEL")) return new Color(0xB89B6A);
      if (s.contains("DIRT")) return new Color(0x7A5A3A);
      if (s.contains("LOG") || s.contains("PLANK") || s.contains("WOOD") || s.contains("FENCE")) return new Color(0x8A6A40);
      if (s.contains("LEAVES") || s.contains("GRASS") || s.contains("BUSH") || s.contains("HEDGE")) return new Color(0x3F6E2A);
      if (s.contains("WATER")) return new Color(0x4A7FB5);
      int hsh = s.hashCode();
      return new Color(0x80 + (hsh & 0x3F), 0x80 + ((hsh >> 6) & 0x3F), 0x80 + ((hsh >> 12) & 0x3F));
   }
}
