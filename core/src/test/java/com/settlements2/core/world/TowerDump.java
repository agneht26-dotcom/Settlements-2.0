/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.city.archetype.Tier;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * A tower's top in layers, for mending a template's castle (P11): `./gradlew :core:castleProbe --tests "*TowerDump*"
 * -Ds2.dump=town,oblong,temperate,-45,172` (tier, shape, climate, the tower's x and z). Each layer from the shaft's top
 * down: # solid, S stairs, s slab, L ladder, D door, . air, o stood on by the walk; the tower's ring marked by its letters.
 */
@Tag("probe")
class TowerDump {
   @Test
   void at() {
      String[] a = System.getProperty("s2.dump", "").split(",");
      if (!a[0].equals("at")) {
         return;
      }

      BuildPlan build = CastleTemplateTest.planned(Tier.valueOf(a[1].toUpperCase()), a[2].equals("null") ? null : a[2], 1, Style.Climate.valueOf(a[3].toUpperCase()), true,
         a[4].equals("null") ? null : Integer.valueOf(a[4]));
      CastleShell s = build.castles().get(0).shell;
      int px = Integer.parseInt(a[5]);
      int py = Integer.parseInt(a[6]);
      int pz = Integer.parseInt(a[7]);
      StringBuilder out = new StringBuilder("AtDump floor " + s.c.floor + " front " + s.c.front + "\n");
      Map<Long, ChunkWork.Block> got = new HashMap<>();
      for (ChunkWork.Block k : s.blocks(px - 4, pz - 4, px + 4, pz + 4)) {
         got.put(CastleShellTest.key(k.x(), k.y(), k.z()), k);
      }

      // (A wider map at the height: # solid, . air, L ladder, C chest, * the point; and beside it the wing digit, T a
      // tower's inside, R its ring.)
      int span = 14;
      Map<Long, ChunkWork.Block> wide = new HashMap<>();
      for (ChunkWork.Block k : s.blocks(px - span, pz - span, px + span, pz + span)) {
         wide.put(CastleShellTest.key(k.x(), k.y(), k.z()), k);
      }

      for (int z = pz - span; z <= pz + span; z++) {
         StringBuilder m = new StringBuilder();
         StringBuilder w = new StringBuilder();
         for (int x = px - span; x <= px + span; x++) {
            ChunkWork.Block k = wide.get(CastleShellTest.key(x, py, z));
            ChunkWork.Block k2 = wide.get(CastleShellTest.key(x, py + 1, z));
            char ch = x == px && z == pz ? '*' : k == null ? (k2 == null ? '.' : '^') : k.material() == Material.LADDER ? 'L' : k.material() == Material.LOOT_CHEST ? 'C'
               : k.material() == Material.COBWEB ? 'w' : '#';
            m.append(ch);
            PolygonCastle.Tower t = s.c.towerAt(x + 0.5, z + 0.5);
            w.append(t != null ? (CastleShell.ring(t, x, z) ? 'R' : 'T') : s.wing(x, z) < 0 ? ' ' : s.wing(x, z) == 2 && s.cell(x, z) == 2 ? (char)('a' + (int)s.rooms.place(2, x + 0.5, z + 0.5)[2]) : (char)('0' + s.wing(x, z)));
         }

         out.append(m).append("   ").append(w).append("\n");
      }

      PolygonCastle.Tower here = s.c.towerAt(px + 0.5, pz + 0.5);
      if (here != null) {
         for (int[] d : s.doorways(here)) {
            out.append("doorway ").append(java.util.Arrays.toString(d)).append("\n");
         }

         out.append("shut wing 2 floor 1: ");
         for (int r = 0; r < s.rooms.rooms(2, 1); r++) {
            out.append(r).append('=').append(s.rooms.shut(2, 1, r)).append(' ');
         }

         out.append(" sealed at -292,374: ").append(s.rooms.sealed(2, 1, -293, 375)).append(" place ").append(java.util.Arrays.toString(s.rooms.place(2, -292.5, 375.5))).append("\n");
      }

      for (int y = py + 2; y >= py - 2; y--) {
         out.append("y ").append(y).append("\n");
         for (int z = pz - 3; z <= pz + 3; z++) {
            for (int x = px - 3; x <= px + 3; x++) {
               ChunkWork.Block k = got.get(CastleShellTest.key(x, y, z));
               String m = k == null ? "." : k.material().name();
               out.append(String.format("%-14s", (x == px && z == pz ? "*" : "") + m.substring(0, Math.min(13, m.length()))));
            }

            out.append("\n");
         }
      }

      for (int z = pz - 3; z <= pz + 3; z++) {
         for (int x = px - 3; x <= px + 3; x++) {
            PolygonCastle.Tower t = s.c.towerAt(x + 0.5, z + 0.5);
            out.append(String.format("%-14s", "w" + s.wing(x, z) + "c" + s.cell(x, z) + (t == null ? "" : PolygonCastle.TOWER_NAMES[t.role()].substring(0, 3) + (CastleShell.ring(t, x, z) ? "R" : "i"))));
         }

         out.append("\n");
      }

      System.out.println(out);
   }

   @Test
   void room() throws Exception {
      // (A room's furnishing seen cell by cell, P11: room,tier,shape|null,climate,widest|null,kind,floor. K kept clear, P
      // the bath's pool, s its rim, . the rest; its depth in from the outer side and its along beside the map's rows.)
      String[] a = System.getProperty("s2.dump", "").split(",");
      if (!a[0].equals("room")) {
         return;
      }

      BuildPlan build = CastleTemplateTest.planned(Tier.valueOf(a[1].toUpperCase()), a[2].equals("null") ? null : a[2], 1, Style.Climate.valueOf(a[3].toUpperCase()), true,
         a[4].equals("null") ? null : Integer.valueOf(a[4]));
      CastleShell s = build.castles().get(0).shell;
      CastleRooms rooms = s.rooms;
      int want = Integer.parseInt(a[5]);
      int k = Integer.parseInt(a[6]);
      java.lang.reflect.Method keep = CastleRooms.class.getDeclaredMethod("keep", int.class, int.class, int.class, int.class, double[].class);
      java.lang.reflect.Method middle = CastleRooms.class.getDeclaredMethod("middle", int.class, int.class, double[].class);
      java.lang.reflect.Method lanes = CastleRooms.class.getDeclaredMethod("lanes");
      keep.setAccessible(true);
      middle.setAccessible(true);
      lanes.setAccessible(true);
      java.lang.reflect.Field depth = CastleRooms.class.getDeclaredField("depth");
      depth.setAccessible(true);
      double[] ln = (double[])lanes.invoke(rooms);
      StringBuilder out = new StringBuilder("RoomDump depth " + depth.get(rooms) + " lanes " + java.util.Arrays.toString(ln) + "\n");
      double[] r = s.c.reach();
      for (int i = 0; i < s.c.wings.size(); i++) {
         for (int z = (int)Math.floor(r[1]); z <= (int)Math.ceil(r[3]); z++) {
            StringBuilder m = new StringBuilder();
            boolean any = false;
            for (int x = (int)Math.floor(r[0]); x <= (int)Math.ceil(r[2]); x++) {
               char ch = ' ';
               if (s.wing(x, z) == i && s.cell(x, z) == 2 && s.c.towerAt(x + 0.5, z + 0.5) == null) {
                  double[] p = rooms.place(i, x + 0.5, z + 0.5);
                  if (rooms.kind(i, k, (int)p[2]) == want) {
                     any = true;
                     double along = p[0] - (double)middle.invoke(rooms, i, k, p);
                     double far = Math.min(ln[0] - 2.5, 11.0);
                     boolean kept = (boolean)keep.invoke(rooms, i, k, x, z, p);
                     ch = kept ? 'K' : Math.abs(along) < 4.0 && p[1] > 3.0 && p[1] < far ? 'P' : Math.abs(along) < 5.0 && p[1] > 2.0 && p[1] < far + 1.0 ? 's'
                        : (char)('0' + Math.min(9, (int)(p[1] / 3)));
                  }
               }

               m.append(ch);
            }

            if (any) {
               out.append("w").append(i).append(" z ").append(z).append(" ").append(m.toString().replaceAll("\s+$", "")).append("\n");
            }
         }
      }

      // (The whole floor: each inner block's room kind as a letter (a = 0), its wing's digit where its cell is not 2, # a tower.)
      for (int z = (int)Math.floor(r[1]); z <= (int)Math.ceil(r[3]); z++) {
         StringBuilder m = new StringBuilder();
         for (int x = (int)Math.floor(r[0]); x <= (int)Math.ceil(r[2]); x++) {
            int i = s.wing(x, z);
            m.append(s.c.towerAt(x + 0.5, z + 0.5) != null ? '#' : i < 0 ? ' ' : s.cell(x, z) != 2 ? (char)('0' + s.cell(x, z))
               : (char)('a' + rooms.kind(i, k, (int)rooms.place(i, x + 0.5, z + 0.5)[2])));
         }

         out.append(m).append("\n");
      }

      System.out.println(out);
   }

   @Test
   void walls() {
      // (Each city's and capital's template wall, {n, x, z, circumradius, front, stretch}, B9: -Ps2.dump=walls.)
      if (!System.getProperty("s2.dump", "").equals("walls")) {
         return;
      }

      StringBuilder out = new StringBuilder("WallsDump" + "\n");
      for (String tier : new String[]{"city", "capital"}) {
         for (String v : CastleTemplate.variants(tier)) {
            CastleTemplate.Head h = CastleTemplate.head(v);
            out.append(v).append(": ").append(h == null ? "none" : java.util.Arrays.toString(h.wall()) + " " + h.w() + " x " + h.d() + " front " + h.front()).append("\n");
         }
      }

      System.out.println(out);
   }

   @Test
   void townMap() throws Exception {
      // (A planned town from above, in the world's way (each castle a template's): its walls (built thick, left unbuilt
      // thin grey), the castle's line red with its gate, the approach before it (CastleWalls.approachClear's box) and the
      // probe's 24 blocks out, the streets; -Ps2.dump=townmap,capital,COAST,1 into renders/townmap-capital-COAST-1.png.)
      String[] a = System.getProperty("s2.dump", "").split(",");
      if (!a[0].equals("townmap")) {
         return;
      }

      Tier tier = java.util.Arrays.stream(Tier.values()).filter(t -> t.id.equals(a[1])).findFirst().orElseThrow();
      com.settlements2.core.terrain.SyntheticTerrain.Kind kind = com.settlements2.core.terrain.SyntheticTerrain.Kind.valueOf(a[2]);
      int seed = Integer.parseInt(a[3]);
      CastleWalls.prebuiltHere(true);
      try {
         com.settlements2.core.terrain.SyntheticTerrain terrain = new com.settlements2.core.terrain.SyntheticTerrain(kind, seed, 1000.0);
         var settled = com.settlements2.core.city.SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
         com.settlements2.core.city.CityPlan plan = settled.blocks();
         double[] box = {Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
         for (com.settlements2.core.city.CityPlan.Wall w : plan.walls()) {
            for (double[] q : w.line()) {
               box[0] = Math.min(box[0], q[0]);
               box[1] = Math.min(box[1], q[1]);
               box[2] = Math.max(box[2], q[0]);
               box[3] = Math.max(box[3], q[1]);
            }
         }
         double scale = 2.0;
         int pad = 40;
         int w = (int)((box[2] - box[0]) * scale) + 2 * pad;
         int h = (int)((box[3] - box[1]) * scale) + 2 * pad;
         java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_RGB);
         java.awt.Graphics2D g = img.createGraphics();
         g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
         g.setColor(new java.awt.Color(0xEDE8DC));
         g.fillRect(0, 0, w, h);
         java.util.function.DoubleUnaryOperator px = x -> (x - box[0]) * scale + pad;
         java.util.function.DoubleUnaryOperator pz = z -> (z - box[1]) * scale + pad;
         // The land's water.
         g.setColor(new java.awt.Color(0x9CC3DD));
         for (double x = box[0] - 20; x <= box[2] + 20; x += 2) {
            for (double z = box[1] - 20; z <= box[3] + 20; z += 2) {
               if (!Double.isNaN(terrain.waterSurface(x, z))) {
                  g.fillRect((int)px.applyAsDouble(x), (int)pz.applyAsDouble(z), (int)Math.ceil(2 * scale), (int)Math.ceil(2 * scale));
               }
            }
         }
         g.setColor(new java.awt.Color(0xB8AE98));
         g.setStroke(new java.awt.BasicStroke(1.5f));
         for (java.util.List<double[]> st : plan.streets()) {
            for (int i = 0; i + 1 < st.size(); i++) {
               g.draw(new java.awt.geom.Line2D.Double(px.applyAsDouble(st.get(i)[0]), pz.applyAsDouble(st.get(i)[1]), px.applyAsDouble(st.get(i + 1)[0]), pz.applyAsDouble(st.get(i + 1)[1])));
            }
         }
         StringBuilder out = new StringBuilder("TownMap " + String.join(",", a) + "\n");
         for (com.settlements2.core.city.CityPlan.Wall wall : plan.walls()) {
            java.util.List<double[]> l = wall.line();
            boolean castle = "castle".equals(wall.kind());
            out.append("  ").append(wall.kind()).append(": ").append(l.size()).append(" points, gates ");
            wall.gates().forEach(q -> out.append(String.format("(%.0f, %.0f) ", q[0], q[1])));
            out.append("\n");
            for (int i = 0; i < l.size(); i++) {
               double[] p = l.get(i);
               double[] q = l.get((i + 1) % l.size());
               if (!castle && i + 1 >= l.size() && !"ring".equals(wall.kind()) && !"outer".equals(wall.kind())) {
                  break;
               }
               boolean built = i < wall.sections().size() && wall.sections().get(i);
               g.setColor(castle ? new java.awt.Color(0xC0392B) : built ? new java.awt.Color(0x333333) : new java.awt.Color(0xBBBBBB));
               g.setStroke(new java.awt.BasicStroke(built || castle ? 4f : 1.5f));
               g.draw(new java.awt.geom.Line2D.Double(px.applyAsDouble(p[0]), pz.applyAsDouble(p[1]), px.applyAsDouble(q[0]), pz.applyAsDouble(q[1])));
            }
            g.setColor(castle ? new java.awt.Color(0xC0392B) : new java.awt.Color(0x2E7D32));
            for (double[] q : wall.gates()) {
               g.fillOval((int)px.applyAsDouble(q[0]) - 6, (int)pz.applyAsDouble(q[1]) - 6, 12, 12);
            }
            if (castle && !wall.gates().isEmpty()) {
               double[] gt = wall.gates().get(0);
               double[] c = Shapes.centre(l);
               double len = Math.hypot(gt[0] - c[0], gt[1] - c[1]);
               double ox = (gt[0] - c[0]) / len;
               double oz = (gt[1] - c[1]) / len;
               g.setColor(new java.awt.Color(0x1565C0));
               g.setStroke(new java.awt.BasicStroke(1.5f));
               double sw = CastleWalls.APPROACH_WIDE;
               double lo = CastleWalls.APPROACH_LONG;
               double[][] corners = {{gt[0] - oz * sw, gt[1] + ox * sw}, {gt[0] + oz * sw, gt[1] - ox * sw},
                  {gt[0] + oz * sw + ox * lo, gt[1] - ox * sw + oz * lo}, {gt[0] - oz * sw + ox * lo, gt[1] + ox * sw + oz * lo}};
               for (int k = 0; k < 4; k++) {
                  double[] p = corners[k];
                  double[] q = corners[(k + 1) % 4];
                  g.draw(new java.awt.geom.Line2D.Double(px.applyAsDouble(p[0]), pz.applyAsDouble(p[1]), px.applyAsDouble(q[0]), pz.applyAsDouble(q[1])));
               }
            }
         }
         g.setColor(java.awt.Color.BLACK);
         g.drawString(String.join(" ", a) + "  (north up; red castle, black built walls, grey unbuilt, blue the approach box)", 8, 16);
         java.io.File dir = new java.io.File(System.getProperty("s2.renders", "build/claude/renders"));
         dir.mkdirs();
         javax.imageio.ImageIO.write(img, "png", new java.io.File(dir, "townmap-" + a[1] + "-" + a[2] + "-" + a[3] + ".png"));
         System.out.println(out);
      } finally {
         CastleWalls.prebuiltHere(false);
      }
   }

   @Test
   void near() {
      // (A saved template's blocks within 3 of a spot, turn 0 at its corner, heights over its base:
      // -Ps2.dump=near,town-oblong-temperate,81,16,35.)
      String[] a = System.getProperty("s2.dump", "").split(",");
      if (!a[0].equals("near")) {
         return;
      }

      CastleTemplate t = CastleTemplate.load(a[1]);
      int px = Integer.parseInt(a[2]);
      int py = Integer.parseInt(a[3]);
      int pz = Integer.parseInt(a[4]);
      java.util.TreeMap<String, String> got = new java.util.TreeMap<>();
      for (int cx = 0; cx <= (t.w - 1) / 16; cx++) {
         for (int cz = 0; cz <= (t.d - 1) / 16; cz++) {
            ChunkWork w = new ChunkWork(cx, cz);
            t.place(0, 0, 0, 0, w);
            for (ChunkWork.Block b : w.blocks) {
               if (Math.abs(b.x() - px) <= 3 && Math.abs(b.y() - py) <= 3 && Math.abs(b.z() - pz) <= 3) {
                  got.put(String.format("y%03d x%03d z%03d", b.y(), b.x(), b.z()), b.material() + "/" + b.shape() + "/" + b.facing());
               }
            }
         }
      }
      StringBuilder out = new StringBuilder("NearDump " + String.join(",", a) + " (w " + t.w + " d " + t.d + ")" + "\n");
      got.forEach((k, v) -> out.append("  ").append(k).append(' ').append(v).append("\n"));
      System.out.println(out);
   }

   @Test
   void ground() {
      // (A template's ground columns by {y over its base, top, fill}, and how many columns have blocks but no ground, B9:
      // -Ps2.dump=ground,city-v1-temperate.)
      String[] a = System.getProperty("s2.dump", "").split(",");
      if (!a[0].equals("ground")) {
         return;
      }

      CastleTemplate t = CastleTemplate.load(a[1]);
      java.util.Map<String, Integer> n = new java.util.TreeMap<>();
      int bare = 0;
      for (int i = 0; i < t.w * t.d; i++) {
         if (t.groundY[i] != Integer.MIN_VALUE) {
            n.merge(t.groundY[i] + " " + Material.values()[t.groundTop[i]] + " " + t.groundFill[i], 1, Integer::sum);
         } else if (t.blocks[i].length > 0) {
            bare++;
         }
      }

      System.out.println("GroundDump " + a[1] + " base " + t.base + " " + t.w + " x " + t.d + ": " + n + "; blocks without ground " + bare);
   }

   @Test
   void cellar() {
      String[] a = System.getProperty("s2.dump", "").split(",");
      if (!a[0].equals("cellar")) {
         return;
      }

      BuildPlan build = CastleTemplateTest.planned(Tier.valueOf(a[1].toUpperCase()), a[2], 1, Style.Climate.valueOf(a[3].toUpperCase()), true,
         a.length > 4 ? Integer.valueOf(a[4]) : null);
      System.out.println("CellarDump " + build.castles().get(0).shell.cellar.plan());
   }

   @Test
   void dump() {
      if (System.getProperty("s2.dump", "").startsWith("cellar") || System.getProperty("s2.dump", "").startsWith("room,") || System.getProperty("s2.dump", "").equals("walls") || System.getProperty("s2.dump", "").startsWith("ground,") || System.getProperty("s2.dump", "").startsWith("townmap,") || System.getProperty("s2.dump", "").startsWith("near,") || System.getProperty("s2.dump", "").startsWith("at,")) {
         return;
      }

      String[] a = System.getProperty("s2.dump", "town,oblong,temperate,-45,172").split(",");
      Tier tier = Tier.valueOf(a[0].toUpperCase());
      String shape = a[1].equals("null") ? null : a[1];
      Style.Climate climate = Style.Climate.valueOf(a[2].toUpperCase());
      int tx = Integer.parseInt(a[3]);
      int tz = Integer.parseInt(a[4]);
      Integer widest = a.length > 5 && !a[5].equals("null") ? Integer.valueOf(a[5]) : null;
      int seed = a.length > 6 ? Integer.parseInt(a[6]) : 1;
      BuildPlan build = CastleTemplateTest.planned(tier, shape, seed, climate, true, widest);
      Castles castle = build.castles().get(0);
      CastleShell s = castle.shell;
      PolygonCastle c = s.c;
      PolygonCastle.Tower tower = null;
      for (PolygonCastle.Tower t : c.towers) {
         if (Math.round(t.x()) == tx && Math.round(t.z()) == tz) {
            tower = t;
         }
      }

      double[] r = c.reach();
      Map<Long, Material> blocks = new HashMap<>();
      Map<Long, Material.Shape> shapes = new HashMap<>();
      for (ChunkWork.Block k : s.blocks((int)Math.floor(r[0]) - 10, (int)Math.floor(r[1]) - 10, (int)Math.ceil(r[2]) + 10, (int)Math.ceil(r[3]) + 10)) {
         blocks.put(CastleShellTest.key(k.x(), k.y(), k.z()), k.material());
         shapes.put(CastleShellTest.key(k.x(), k.y(), k.z()), k.shape());
      }

      Set<Long> stood = new HashSet<>();
      CastleShellTest.walk(s, blocks, new HashMap<>(), stood);
      int top = s.shaftTop(tower);
      int rr = (int)Math.ceil(tower.r()) + 3;
      StringBuilder out = new StringBuilder("TowerDump " + a[0] + " " + a[1] + " " + a[2] + " tower " + PolygonCastle.TOWER_NAMES[tower.role()] + " r " + tower.r()
         + " lookout " + tower.lookout() + " shaft top " + top + " floor " + c.floor + "\n");
      // (Per height: places stood well inside the tower, stairs and doors there.)
      for (int y = c.floor; y <= top + 4; y++) {
         int in = 0;
         int st = 0;
         int dr = 0;
         for (int x = tx - rr; x <= tx + rr; x++) {
            for (int z = tz - rr; z <= tz + rr; z++) {
               if (Math.hypot(x + 0.5 - tower.x(), z + 0.5 - tower.z()) < tower.r() - 1.5) {
                  long k = CastleShellTest.key(x, y, z);
                  in += stood.contains(k) ? 1 : 0;
                  st += shapes.get(k) == Material.Shape.STAIRS ? 1 : 0;
               }

               dr += tower.contains(x + 0.5, z + 0.5) && blocks.get(CastleShellTest.key(x, y, z)) != null && blocks.get(CastleShellTest.key(x, y, z)).name().startsWith("DOOR") ? 1 : 0;
            }
         }

         out.append("  y ").append(y).append(": stood ").append(in).append(", stairs ").append(st).append(", doors ").append(dr).append("\n");
      }

      for (int y = a.length > 8 ? Integer.parseInt(a[8]) : top + 4; y >= (a.length > 7 ? Integer.parseInt(a[7]) : top - 10); y--) {
         out.append("y ").append(y).append('\n');
         for (int z = tz - rr; z <= tz + rr; z++) {
            for (int x = tx - rr; x <= tx + rr; x++) {
               long k = CastleShellTest.key(x, y, z);
               Material m = blocks.get(k);
               Material.Shape sh = shapes.get(k);
               char ch = stood.contains(k) ? 'o' : m == null ? '.' : m == Material.LADDER ? 'L' : m.name().startsWith("DOOR") ? 'D'
                  : sh == Material.Shape.STAIRS ? 'S' : sh == Material.Shape.SLAB ? 's' : '#';
               out.append(ch);
            }

            out.append("   ");
            for (int x = tx - rr; x <= tx + rr; x++) {
               out.append(tower.contains(x + 0.5, z + 0.5) ? 'T' : s.wing(x, z) >= 0 ? 'w' : ' ');
            }

            out.append('\n');
         }
      }

      // (The wall stair's steps from the floor up: each step, what stands over it, whether the walk stood on it.)
      int[][] path = s.wallPath(tower);
      out.append("wall path ").append(path.length).append(" blocks\n");
      for (int j = 0; j < path.length; j++) {
         for (int y = c.floor + 1 + j; y <= top + 1; y += path.length) {
            int x = path[j][0];
            int z = path[j][1];
            StringBuilder col = new StringBuilder();
            for (int h = y - 1; h <= y + 3; h++) {
               Material m = blocks.get(CastleShellTest.key(x, h, z));
               col.append(h).append(':').append(m == null ? "air" : m.name() + (shapes.get(CastleShellTest.key(x, h, z)) == Material.Shape.STAIRS ? "/st" : ""))
                  .append(stood.contains(CastleShellTest.key(x, h, z)) ? "*" : "").append(' ');
            }

            out.append("step j ").append(j).append(" at ").append(x).append(',').append(z).append(" y ").append(y).append(": ").append(col).append("\n");
         }
      }

      for (int[] q : new int[][]{{-32, -178}, {-31, -177}, {-33, -178}}) {
         for (PolygonCastle.Tower t : c.towers) {
            if (t.contains(q[0] + 0.5, q[1] + 0.5)) {
               out.append("block ").append(q[0]).append(',').append(q[1]).append(" in tower ").append(PolygonCastle.TOWER_NAMES[t.role()]).append(" at ")
                  .append(Math.round(t.x())).append(',').append(Math.round(t.z())).append(" r ").append(t.r()).append(" ring ").append(CastleShell.ring(t, q[0], q[1]))
                  .append(" wing ").append(s.wing(q[0], q[1])).append("\n");
            }
         }
      }

      System.out.println(out);
   }
}
