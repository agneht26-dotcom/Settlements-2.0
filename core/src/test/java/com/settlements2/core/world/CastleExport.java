/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.archetype.Tier;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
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
 * The castle templates' export (Castles v2 P10b, `docs/CASTLES-PREBUILT-PLAN.md`): each variant (a tier, its shape or
 * its number, a climate) planned on flat land, its castle written as a template into build/claude/templates, read back
 * and placed where it was made (it must give back what it was made from), and drawn from the placed template.
 * `./gradlew :core:castleExport` (`-Ps2.export=market-oblong-hot,capital`: any words of a variant's name; all when left
 * out; `-Ps2.save=true` also writes them into the core's resources, `data/settlements2/castles`, over what is there). Towns and market towns: square, oblong, polygon; cities and capitals: their polygon from three seeds (v1-v3).
 */
@Tag("export")
class CastleExport {
   private static final int WIDE = 2400;

   @Test
   void export() throws Exception {
      File root = new File(System.getProperty("s2.templates", "build/claude/templates"));
      root.mkdirs();
      String[] filter = System.getProperty("s2.export", "").isBlank() ? new String[0] : System.getProperty("s2.export").split(",");
      List<String> lines = Collections.synchronizedList(new ArrayList<>());
      ExecutorService pool = Executors.newFixedThreadPool(Math.min(14, Runtime.getRuntime().availableProcessors()));
      List<Future<?>> jobs = new ArrayList<>();
      // (Market towns and towns: a city's and a capital's castle is its hand-planned one since B10, `PlanExport`.)
      for (Tier tier : new Tier[]{Tier.MARKET_TOWN, Tier.TOWN}) {
         boolean small = tier == Tier.MARKET_TOWN || tier == Tier.TOWN;
         String[] variants = small ? new String[]{"square", "oblong", "polygon"} : new String[]{"v1", "v2", "v3"};
         for (int v = 0; v < 3; v++) {
            for (Object[] size : sizes(tier)) {
               for (Style.Climate climate : Style.Climate.values()) {
                  String name = tier.id + "-" + variants[v] + size[0] + "-" + climate.name().toLowerCase();
                  if (!wanted(filter, name)) {
                     continue;
                  }

                  String shape = small ? variants[v] : null;
                  int seed = small ? 1 : v + 1;
                  Integer widest = (Integer)size[1];
                  jobs.add(pool.submit(() -> {
                     lines.add(this.one(tier, shape, seed, widest, climate, name, root));
                     return null;
                  }));
               }
            }
         }
      }

      for (Future<?> f : jobs) {
         f.get();
      }

      pool.shutdown();
      Collections.sort(lines);
      Files.write(root.toPath().resolve("export.txt"), lines);
      System.out.println("CastleExport: " + lines.size() + " templates into " + root);
      lines.forEach(l -> System.out.println("  " + l));
      for (String l : lines) {
         assertTrue(!l.contains("DIFFERS") && !l.contains("no castle") && !l.contains("FAULTS"), l);
      }
   }

   /**
    * A tier's sizes, {name's part, the widest across (null: the tier's own; 0: a city's or capital's tight castle, 100
    * across in the least bailey)}: its full size and the smaller ones for small castle land (picks "P10 small land").
    */
   static Object[][] sizes(Tier tier) {
      return switch (tier) {
         case CAPITAL -> new Object[][]{{"", null}, {"-medium", 165}, {"-small", 0}};
         case CITY -> new Object[][]{{"", null}, {"-small", 0}};
         default -> new Object[][]{{"", null}, {"-small", 60}};
      };
   }

   private static boolean wanted(String[] filter, String name) {
      if (filter.length == 0) {
         return true;
      }

      List<String> words = List.of(name.replace("market_town", "market").split("-"));
      for (String item : filter) {
         boolean all = true;
         for (String w : item.trim().toLowerCase().split("-")) {
            all &= words.contains(w);
         }

         if (all) {
            return true;
         }
      }

      return false;
   }

   /** Each variant's place in the sample town when its template was saved (`castle-export-places.txt`). */
   private static final java.util.Map<String, double[]> PLACES = places();

   private static java.util.Map<String, double[]> places() {
      java.util.Map<String, double[]> got = new java.util.HashMap<>();
      try (InputStream in = CastleExport.class.getResourceAsStream("/castle-export-places.txt")) {
         if (in == null) {
            return got;
         }

         for (String l : new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).split("\n")) {
            String[] p = l.trim().split("\\s+");
            if (p.length == 8 && !l.startsWith("#")) {
               double[] place = new double[7];
               for (int k = 0; k < 7; k++) {
                  place[k] = Double.parseDouble(p[k + 1]);
               }

               got.put(p[0], place);
            }
         }
      } catch (IOException e) {
         throw new java.io.UncheckedIOException(e);
      }

      return got;
   }

   private String one(Tier tier, String shape, int seed, Integer widest, Style.Climate climate, String name, File root) throws IOException {
      // (Made in the export's lord colour, which nothing else in a castle has: the world gives it the settlement's.)
      // (Its castle fitted toward the old castle gate, as the saved templates were (0z.14 turned the world's toward the
      // town's middle; the template is placed by quarter turns, so its own fit stays as the user tested it).
      // (And on the very place it was saved from (castle-export-places.txt): the sample town has changed since, its castle
      // land with it. `-Ps2.newWalls=true` fits the castle to today's land instead.)
      Castles.EXPORT_COLOUR.set(Castles.EXPORT_LORD);
      CastleWalls.AIM_OLD_GATE.set(true);
      String variant = name.substring(0, name.lastIndexOf('-'));
      if (!Boolean.getBoolean("s2.newWalls") && PLACES.containsKey(variant)) {
         CastleWalls.KEEP_PLACE.set(PLACES.get(variant));
      }

      try {
         return this.made(tier, shape, seed, widest, climate, name, root);
      } finally {
         Castles.EXPORT_COLOUR.remove();
         CastleWalls.AIM_OLD_GATE.remove();
         CastleWalls.KEEP_PLACE.remove();
      }
   }

   private String made(Tier tier, String shape, int seed, Integer widest, Style.Climate climate, String name, File root) throws IOException {
      BuildPlan build = CastleTemplateTest.planned(tier, shape, seed, climate, false, widest);
      if (build.castles().isEmpty() || build.castles().get(0).shell == null) {
         return name + ": no castle";
      }

      Castles castle = build.castles().get(0);
      // (The town taken out of the ring round it: the same castle, its line, front and yard, else the export stops.)
      BuildPlan alone = CastleTemplateTest.planned(tier, shape, seed, climate, true, widest);
      Castles lone = alone.castles().isEmpty() ? null : alone.castles().get(0);
      if (lone == null || !java.util.Arrays.deepEquals(castle.line.toArray(), lone.line.toArray()) || lone.shell.c.front != castle.shell.c.front
         || lone.shell.c.base != castle.shell.c.base) {
         return name + ": DIFFERS: alone, another castle";
      }

      List<ChunkWork> works = CastleTemplateTest.works(build, alone, castle);
      // (How far its blocks reach out of its wall's line, and how many stand past the ring: cut off by the template.)
      double reach = 0.0;
      int past = 0;
      java.util.Map<String, Integer> pastKinds = new java.util.TreeMap<>();
      for (ChunkWork w : works) {
         for (ChunkWork.Block k : w.blocks) {
            if (k.material() != Material.AIR && Math.floorDiv(k.x(), 16) == w.chunkX && Math.floorDiv(k.z(), 16) == w.chunkZ
               && !Shapes.inside(castle.line, k.x() + 0.5, k.z() + 0.5)) {
               double e = Shapes.edge(k.x() + 0.5, k.z() + 0.5, castle.line);
               reach = Math.max(reach, e);
               past += e > CastleTemplateTest.RING ? 1 : 0;
               if (e > CastleTemplateTest.RING) {
                  pastKinds.merge(k.material().name(), 1, Integer::sum);
               }
            }
         }
      }
      String mended = TemplateMend.mend(works, castle.line, CastleTemplateTest.RING, castle.shell.c.base);
      // (A solid castle's kitchen garden in its yard by the great kitchen, 0z.19 pick Q16.)
      if (castle.shell.c.solid) {
         String garden = YardGarden.lay(works, castle.line, castle.gate, Shapes.centre(castle.line), CastleBench.room(castle.shell, "great_kitchen"), climate);
         mended += (mended.isEmpty() ? "" : "; ") + (garden.isEmpty() ? "NO KITCHEN GARDEN" : garden);
      }
      // (The towers' yard doors' dirt paths, 1b.14, after the garden: a path stops at its plots.)
      mended += (mended.isEmpty() ? "" : "; ") + YardPaths.lay(works, castle.line, castle.shell, climate);
      String reaches = String.format("; REACH %.1f, %d past the ring %s", reach, past, pastKinds);
      // (P12's kit counted: tables, the great bed's wool, the pool's water.)
      java.util.Map<Material, Integer> kit = new java.util.EnumMap<>(Material.class);
      for (ChunkWork w : works) {
         for (ChunkWork.Block bl : w.blocks) {
            if (bl.material() == Material.TABLE || bl.material() == Material.TENT_CLOTH || bl.material() == Material.WATER) {
               kit.merge(bl.material(), 1, Integer::sum);
            }
         }
      }
      reaches += "; KIT " + kit;
      CastleTemplate t = CastleTemplate.of(name, tier.id, shape == null ? "polygon" : shape, climate, castle, works, CastleTemplateTest.RING);
      File file = new File(root, name + ".s2castle");
      try (OutputStream out = new FileOutputStream(file)) {
         t.write(out);
      }

      CastleTemplate back;
      try (InputStream in = new FileInputStream(file)) {
         back = CastleTemplate.read(in);
      }

      // (Saved into the core's resources only when asked: hand-mended templates there are not overwritten by a plain run.)
      String save = System.getProperty("s2.save", "");
      if (!save.isBlank()) {
         new File(save).mkdirs();
         Files.copy(file.toPath(), new File(save, file.getName()).toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
      }

      // (The castle tests' checks on each template's own castle, P11: the walk to every floor and room, flags, cells; the
      // template is that castle block for block, the check above.)
      StringBuilder faults = new StringBuilder();
      CastleShellTest.check(castle, name, new java.util.HashMap<>(), faults);
      int[] c = CastleTemplateTest.corner(castle);
      // (Its rooms cell by cell for ChatGPT's room guides, -Ps2.rooms=true: RoomDump.)
      if (Boolean.getBoolean("s2.rooms")) {
         Files.writeString(new File(root, name + ".rooms.json").toPath(), RoomDump.castle(name, castle.shell, c[0], c[1]));
      }
      String diff = CastleTemplateTest.differences(back, works, c[0], c[1]);
      if (back.lord() != Castles.EXPORT_LORD) {
         diff += " its lord colour " + back.lord() + ", not the export's " + Castles.EXPORT_LORD;
      }
      // (Turned a quarter, a half and three quarters, it must stand as it was made.)
      java.util.Map<String, Integer> straight = CastleTemplateTest.turned(back, 0);
      for (int turn = 1; turn < 4; turn++) {
         java.util.Map<String, Integer> n = CastleTemplateTest.turned(back, turn);
         if (!straight.equals(n)) {
            diff += " turn " + turn + " stands otherwise: " + straight + " / " + n;
         }
      }
      // Drawn from the placed template, from the front (turned `-Ps2.turn=`, placed with its turned corner at 0, 0).
      int turn = Integer.getInteger("s2.turn", 0) & 3;
      int x0 = turn == 0 ? c[0] : 0;
      int z0 = turn == 0 ? c[1] : 0;
      List<ChunkWork> placed = new ArrayList<>();
      int lowY = Integer.MAX_VALUE;
      int highY = Integer.MIN_VALUE;
      int blocks = 0;
      List<ChunkWork> chunks = new ArrayList<>();
      for (int cx = Math.floorDiv(x0, 16); cx <= Math.floorDiv(x0 + back.w(turn) - 1, 16); cx++) {
         for (int cz = Math.floorDiv(z0, 16); cz <= Math.floorDiv(z0 + back.d(turn) - 1, 16); cz++) {
            chunks.add(new ChunkWork(cx, cz));
         }
      }

      for (ChunkWork p : chunks) {
         back.place(x0, back.base, z0, turn, p);
         placed.add(p);
         for (ChunkWork.Block b : p.blocks) {
            lowY = Math.min(lowY, b.y());
            highY = Math.max(highY, b.y());
         }

         blocks += p.blocks.size();
      }

      PolygonCastle pc = castle.shell.c;
      BenchPicture pic = new BenchPicture(x0, Math.max(lowY, back.base - 48), z0, back.w(turn), highY - Math.max(lowY, back.base - 48) + 2, back.d(turn), climate);
      for (int x = x0; x < x0 + back.w(turn); x++) {
         for (int z = z0; z < z0 + back.d(turn); z++) {
            pic.ground(x, z, back.base, Material.GRASS);
         }
      }

      for (ChunkWork p : placed) {
         pic.lay(p);
      }

      int[] frontView = {3, 0, 1, 2};
      int a = Math.max(2, (WIDE / (pic.w + pic.d)) & ~1);
      String caption = name + "  (template: " + back.w + " x " + back.d + ", " + blocks + " blocks, " + back.things.size() + " things, "
         + file.length() / 1024 + " KB)";
      BufferedImage seen = pic.iso(frontView[back.front(turn)], Integer.MAX_VALUE, a);
      ImageIO.write(BenchPicture.captioned(seen, caption + "  from the front" + (turn == 0 ? "" : ", turned " + turn)), "png",
         new File(root, name + (turn == 0 ? "" : "-turn" + turn) + ".png"));
      // (From above, cut 6 over the yard: the yard's kitchen garden, 0z.19.)
      ImageIO.write(BenchPicture.captioned(BenchPicture.scaled(pic.plan(back.base + 6, back.base - 2, 6), 900), name + "  from above, cut 6 over the yard"), "png",
         new File(root, name + (turn == 0 ? "" : "-turn" + turn) + "-yard.png"));
      // (Its corner in the sample town, castle-export-places.txt's.)
      double[] box = Shapes.box(castle.line);
      String corner = " at " + ((int)Math.floor(box[0]) - CastleTemplateTest.RING) + " " + ((int)Math.floor(box[1]) - CastleTemplateTest.RING);
      return name + ": " + back.w + " x " + back.d + corner + ", " + Math.round(pc.extent()) + " across, " + blocks + " blocks, " + back.kinds.size() + " kinds, "
         + back.things.size() + " things, " + back.boards.size() + " boards, " + file.length() / 1024 + " KB" + (diff.isEmpty() ? "" : "; DIFFERS:" + diff)
         + (faults.length() == 0 ? "" : "; FAULTS:" + faults.toString().replace("\n", " ")) + reaches + (mended.isEmpty() ? "" : "; " + mended) + "; ROOMS: " + furnished(castle);
   }

   /**
    * The major rooms' furniture, P11 (solid castles' bare rooms): per kind its floor blocks and the pieces standing in its
    * first three blocks over the floor (anything but walls, posts, glass and doors), "kind floor/pieces".
    */
   static String furnished(Castles castle) {
      CastleShell s = castle.shell;
      CastleRooms rooms = s.rooms;
      double[] r = s.c.reach();
      java.util.Map<Long, Material> got = new java.util.HashMap<>();
      for (ChunkWork.Block k : s.blocks((int)Math.floor(r[0]), (int)Math.floor(r[1]), (int)Math.ceil(r[2]), (int)Math.ceil(r[3]))) {
         got.put(CastleShellTest.key(k.x(), k.y(), k.z()), k.material());
      }

      java.util.Map<String, int[]> by = new java.util.TreeMap<>();
      for (int x = (int)Math.floor(r[0]); x <= (int)Math.ceil(r[2]); x++) {
         for (int z = (int)Math.floor(r[1]); z <= (int)Math.ceil(r[3]); z++) {
            int i = s.wing(x, z);
            if (i < 0 || s.cell(x, z) != 2 || s.c.towerAt(x + 0.5, z + 0.5) != null) {
               continue;
            }

            for (int k = 0; k < s.roomStoreys(i, x, z); k++) {
               int kind = rooms.kind(i, k, (int)rooms.place(i, x + 0.5, z + 0.5)[2]);
               if (!CastleRooms.major(kind)) {
                  continue;
               }

               int[] v = by.computeIfAbsent(CastleRooms.NAMES[kind], q -> new int[2]);
               v[0]++;
               int y = s.c.floor + k * CastleShell.STOREY + 1;
               for (int h = 0; h < 3; h++) {
                  Material m = got.get(CastleShellTest.key(x, y + h, z));
                  String nm = m == null ? "" : m.name();
                  v[1] += m == null || nm.startsWith("WALL") || nm.startsWith("HOUSE_") || nm.startsWith("DOOR") || m == Material.BEAM || m == Material.WINDOW
                     || m == Material.LADDER ? 0 : 1;
               }
            }
         }
      }

      StringBuilder sb = new StringBuilder();
      by.forEach((kind, v) -> sb.append(kind).append(' ').append(v[0]).append('/').append(v[1]).append(", "));
      // (The major rooms with no box, so no set piece of their own: "kind wing/floor rows".)
      sb.append("; HALL: ").append(rooms.hallMode()).append(s.c.solid ? " solid " : " court ").append(s.c.wings.get(rooms.main).storeys()).append(" storeys");
      sb.append("; NO BOX:");
      for (String l : rooms.boxNotes()) {
         if (l.contains("no box")) {
            sb.append(' ').append(l.replaceAll("^wing (\\d+) floor (\\d+) ([^,]+),.*no box \\((-?\\d+) rows fit\\).*$", "$3 $1/$2 $4r")).append(',');
         }
      }

      return sb.toString();
   }
}
