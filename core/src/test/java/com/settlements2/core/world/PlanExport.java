/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The hand-planned castles' templates (B9): a city's and a capital's castle in each climate, built by `PlanBuilder`
 * from `castle-plans/` and made into templates as the old ones (`CastleExport`): `capital-plan-temperate` and so on.
 * Their line is the outer curtain's outer face, their gate to the south (front 2); ground columns at the yard's level
 * over every kept column (grass or paving as the builder laid it), the cellars dug out. `./gradlew :core:castleExport
 * -Ps2.export=plan` (`-Ps2.save=true` also writes them into the core's resources).
 */
@Tag("export")
class PlanExport {
   /** The yard's level they are made at (any: the template keeps heights over it). */
   static final int BASE = 64;
   /** Their gate's side: south (plan y is north, the gate at the plan's bottom). */
   static final int FRONT = 2;

   @Test
   void export() throws Exception {
      File root = new File(System.getProperty("s2.templates", "build/claude/templates"));
      root.mkdirs();
      String filter = System.getProperty("s2.export", "");
      List<String> lines = new ArrayList<>();
      for (String key : new String[]{"city", "capital"}) {
         for (Style.Climate climate : Style.Climate.values()) {
            String name = key + "-plan-" + climate.name().toLowerCase();
            if (!filter.isBlank() && java.util.Arrays.stream(filter.split(",")).noneMatch(f -> List.of(name.split("-")).containsAll(List.of(f.trim().split("-"))))) {
               continue;
            }

            lines.add(this.one(key, climate, name, root));
         }
      }

      if (lines.isEmpty()) {
         return;
      }

      Files.write(root.toPath().resolve("export-plan.txt"), lines);
      System.out.println("PlanExport: " + lines.size() + " templates into " + root);
      lines.forEach(l -> System.out.println("  " + l));
      for (String l : lines) {
         assertTrue(!l.contains("DIFFERS") && !l.contains("FAULTS"), l);
      }
   }

   private String one(String key, Style.Climate climate, String name, File root) throws Exception {
      CastlePlan p = CastlePlan.load(key);
      PlanBuilder b = new PlanBuilder(p, BASE).climate(climate).build();
      List<ChunkWork> works = works(b);
      List<double[]> line = line(p);
      // (Its ring: the old ones', or as far as its corner towers' eaves reach out of the line.)
      double reach = 0;
      for (ChunkWork w : works) {
         for (ChunkWork.Block k : w.blocks) {
            if (k.material() != Material.AIR && !Shapes.inside(line, k.x() + 0.5, k.z() + 0.5)) {
               reach = Math.max(reach, Shapes.edge(k.x() + 0.5, k.z() + 0.5, line));
            }
         }
      }
      int ring = Math.max(CastleTemplateTest.RING, (int)Math.ceil(reach));
      String mended = TemplateMend.mend(works, line, ring, BASE);
      CastleTemplate t = CastleTemplate.of(name, key, "polygon", climate, line, FRONT, BASE, works, ring);
      File file = new File(root, name + ".s2castle");
      try (OutputStream out = new FileOutputStream(file)) {
         t.write(out);
      }

      CastleTemplate back;
      try (InputStream in = new FileInputStream(file)) {
         back = CastleTemplate.read(in);
      }

      // (Its corner as `CastleTemplate.of` takes it: the line's box less the ring.)
      double[] box = Shapes.box(line);
      int x0 = (int)Math.floor(box[0]) - ring;
      int z0 = (int)Math.floor(box[1]) - ring;
      // (Its rooms cell by cell for ChatGPT's room guides, -Ps2.rooms=true: RoomDump.)
      if (Boolean.getBoolean("s2.rooms")) {
         Files.writeString(new File(root, name + ".rooms.json").toPath(), RoomDump.plan(name, b, x0, z0));
      }
      StringBuilder diff = new StringBuilder(CastleTemplateTest.differences(back, works, x0, z0));
      int lost = 0;
      for (ChunkWork w : works) {
         for (ChunkWork.Block k : w.blocks) {
            int lx = k.x() - x0;
            int lz = k.z() - z0;
            boolean kept = lx >= 0 && lz >= 0 && lx < back.w && lz < back.d && back.blocks[lx * back.d + lz].length > 0;
            if (!kept && k.material() != Material.AIR) {
               lost++;
               if (lost <= 6) {
                  diff.append(" [").append(k.x()).append(' ').append(k.y() - BASE).append(' ').append(k.z()).append(' ').append(k.material())
                     .append(String.format(" %.1f out]", Shapes.edge(k.x() + 0.5, k.z() + 0.5, line)));
               }
            }
         }
      }
      if (lost > 0) {
         diff.append(" ").append(lost).append(" blocks outside its ring");
      }
      Map<String, Integer> straight = CastleTemplateTest.turned(back, 0);
      for (int turn = 1; turn < 4; turn++) {
         if (!straight.equals(CastleTemplateTest.turned(back, turn))) {
            diff.append(" turn ").append(turn).append(" stands otherwise");
         }
      }

      // (Every thing kept; the stairs all laid, every room reached (the builder's faults hold the unreached); the same
      // castle again gives the same bytes.)
      if (back.things.size() != b.things.size()) {
         diff.append(" ").append(back.things.size()).append(" things kept of ").append(b.things.size());
      }
      if (back.boards.size() != b.boards.size()) {
         diff.append(" ").append(back.boards.size()).append(" boards kept of ").append(b.boards.size());
      }
      if (back.lord() != Castles.EXPORT_LORD) {
         diff.append(" its lord colour ").append(back.lord()).append(", not the export's ").append(Castles.EXPORT_LORD);
      }
      if (!b.stairs.pending.isEmpty()) {
         diff.append(" stairs not laid: ").append(b.stairs.pending);
      }
      if (!b.unreached.isEmpty() && b.faults.stream().noneMatch(f -> f.startsWith("unreached"))) {
         diff.append(" unreached: ").append(b.unreached);
      }
      String way = gateWay(b, GATES.get(key), p);
      if (!way.isEmpty()) {
         diff.append(" ").append(way);
      }
      // (The check's own control: the same walk 12 blocks along the front wall meets its masonry.)
      if (gateWay(b, new double[]{GATES.get(key)[0] + 12.0, GATES.get(key)[1]}, p).isEmpty()) {
         diff.append(" the gate-way check finds no wall 12 blocks along the front");
      }
      PlanBuilder again = new PlanBuilder(p, BASE).climate(climate).build();
      java.io.ByteArrayOutputStream twice = new java.io.ByteArrayOutputStream();
      List<ChunkWork> worksAgain = works(again);
      TemplateMend.mend(worksAgain, line, ring, BASE);
      CastleTemplate.of(name, key, "polygon", climate, line, FRONT, BASE, worksAgain, ring).write(twice);
      if (!java.util.Arrays.equals(twice.toByteArray(), Files.readAllBytes(file.toPath()))) {
         diff.append(" a second export is not the same");
      }

      int blocks = 0;
      for (int[] c : back.blocks) {
         blocks += c.length / 2;
      }
      this.draw(back, climate, root, name);
      String faults = String.join(" | ", b.faults);
      // (Saved into the core's resources only when asked, and only when it passed every check.)
      String save = System.getProperty("s2.save", "");
      if (!save.isBlank() && diff.length() == 0 && faults.isEmpty()) {
         new File(save).mkdirs();
         Files.copy(file.toPath(), new File(save, file.getName()).toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
      }
      return name + ": " + back.w + " x " + back.d + " (ring " + ring + "), " + blocks + " blocks, " + back.kinds.size() + " kinds, " + back.things.size() + " things, " + back.boards.size() + " boards, "
         + file.length() / 1024 + " KB" + (mended.isEmpty() ? "" : "; " + mended) + (diff.length() == 0 ? "" : "; DIFFERS:" + diff) + (faults.isEmpty() ? "" : "; FAULTS: " + faults);
   }

   /**
    * The castle's line: its outer curtain's outer face (the ring with the largest radius) read as a castle wall, drawn as
    * the town draws a castle's wall there (`CastleWalls.draw`: its corners, points along each side, the gate), so a
    * placed template's line is the one the town reads back; every corner of the face on it.
    */
   /** The gate of each castle's drawn line, as `line` found it: where the town's street and its way up meet the castle. */
   static final Map<String, double[]> GATES = new java.util.concurrent.ConcurrentHashMap<>();

   static List<double[]> line(CastlePlan p) {
      CastlePlan.Ring outer = p.rings.stream().max(Comparator.comparingDouble(CastlePlan.Ring::r)).orElseThrow();
      List<double[]> face = new ArrayList<>();
      for (double[] q : outer.outer()) {
         face.add(new double[]{q[0], q[1]});
      }
      double[] c = Shapes.centre(face);
      double[] wall = PolygonCastle.ofWall(face, new double[]{c[0], c[1] + 10.0});
      if (wall == null || (int)wall[4] != FRONT || wall[5] != 0.0) {
         throw new IllegalStateException(p.key + ": its outer face is no castle wall with its gate south: " + java.util.Arrays.toString(wall));
      }
      double[] place = {wall[1], wall[2], wall[3], FRONT, wall[3], wall[0], 0.0};
      List<double[]> land = List.of(new double[]{c[0] - 400.0, c[1] - 400.0}, new double[]{c[0] + 400.0, c[1] - 400.0},
         new double[]{c[0] + 400.0, c[1] + 400.0}, new double[]{c[0] - 400.0, c[1] + 400.0});
      CityPlan.Wall old = new CityPlan.Wall("castle", land, List.of(true, true, true, true), List.of(), List.of());
      CityPlan.Wall drawn = CastleWalls.draw(List.of(old), List.of(), old, null, place).walls().get(0);
      List<double[]> line = drawn.line();
      GATES.put(p.key, drawn.gates().get(0));
      for (double[] q : face) {
         double near = Double.MAX_VALUE;
         for (double[] r : line) {
            near = Math.min(near, Math.hypot(r[0] - q[0], r[1] - q[1]));
         }
         if (near > 0.01) {
            throw new IllegalStateException(p.key + ": the drawn line misses the face's corner " + q[0] + ", " + q[1] + " by " + near);
         }
      }
      return line;
   }

   /**
    * The builder's blocks and things by chunk, with ground: a column at the yard's level over every column of its grid
    * (the grass or paving it laid there its top, else grass under what stands on it), the fill it laid under open
    * ground left to the column; its cellars' rooms dug out (the column fills the land below the yard).
    */
   static List<ChunkWork> works(PlanBuilder b) {
      Map<Long, ChunkWork> by = new LinkedHashMap<>();
      java.util.function.BiFunction<Integer, Integer, ChunkWork> at = (x, z) -> by.computeIfAbsent(
         (long)Math.floorDiv(x, 16) << 32 ^ Math.floorDiv(z, 16) & 0xffffffffL, k -> new ChunkWork(Math.floorDiv(x, 16), Math.floorDiv(z, 16)));
      Map<Long, ChunkWork.Block> blocks = new LinkedHashMap<>(b.blocks);
      for (int i = 0; i < b.w * b.d; i++) {
         int x = b.x0 + i % b.w;
         int z = b.z0 + i / b.w;
         ChunkWork.Block top = blocks.get(PlanBuilder.key(x, b.base, z));
         Material ground = Material.GRASS;
         if (top != null && (top.material() == Material.GRASS || top.material() == Material.PAVING)) {
            ground = top.material();
            blocks.remove(PlanBuilder.key(x, b.base, z));
            ChunkWork.Block under = blocks.get(PlanBuilder.key(x, b.base - 1, z));
            if (under != null && under.material() == Material.FILL) {
               blocks.remove(PlanBuilder.key(x, b.base - 1, z));
            }
         }
         at.apply(x, z).columns.add(new ChunkWork.Column(x, z, b.base, ground, false));
      }

      for (String key : new String[]{"B1", "B2"}) {
         PlanBuilder.Floor f = b.grids.get(key);
         for (int i = 0; i < f.room.length; i++) {
            if (f.room[i] == 0 || f.wall[i]) {
               continue;
            }
            CastlePlan.Room r = f.rooms.get(f.room[i] - 1);
            int x = b.x0 + i % b.w;
            int z = b.z0 + i / b.w;
            for (int y = b.base + r.y0() + 1; y < Math.min(b.base, b.base + r.y0() + r.h()); y++) {
               blocks.putIfAbsent(PlanBuilder.key(x, y, z), new ChunkWork.Block(x, y, z, Material.AIR));
            }
         }
      }

      for (ChunkWork.Block k : blocks.values()) {
         at.apply(k.x(), k.z()).blocks.add(k);
      }
      for (ChunkWork.Thing t : b.things) {
         at.apply(t.x(), t.z()).things.add(t);
      }
      for (ChunkWork.Board k : b.boards) {
         at.apply(k.x(), k.z()).boards.add(k);
      }
      return new ArrayList<>(by.values());
   }

   /**
    * Whether one walks in at the drawn line's gate (where the town's street and its way up arrive): from 3 blocks out
    * before it, north through the outer curtain to 3 blocks past its inner face, the gate's column clear two high over the
    * yard (open, a door). "" when it is; else the first block in the way, and how the columns either side stand.
    */
   static String gateWay(PlanBuilder b, double[] gate, CastlePlan p) {
      CastlePlan.Ring outer = p.rings.stream().max(Comparator.comparingDouble(CastlePlan.Ring::r)).orElseThrow();
      int x = (int)Math.floor(gate[0]);
      int from = (int)Math.floor(gate[1]) + 3;
      int to = (int)Math.floor(gate[1] - outer.wall()) - 3;
      for (int z = from; z >= to; z--) {
         for (int h = 1; h <= 2; h++) {
            Material m = b.at(x, b.base + h, z);
            if (!(m == null || m == Material.AIR || m == Material.DOOR_LOWER || m == Material.DOOR_UPPER || m == Material.CARPET)) {
               StringBuilder side = new StringBuilder();
               for (int dx = -3; dx <= 3; dx++) {
                  Material o = b.at(x + dx, b.base + h, z);
                  side.append(o == null ? "." : o.name().charAt(0));
               }
               return String.format("the gate's way blocked at %d %d %d by %s (gate %.1f, %.1f; that row %d..%d: %s)", x, h, z, m, gate[0], gate[1], x - 3, x + 3, side);
            }
         }
      }
      return "";
   }

   /** Drawn from the placed template, from the front. */
   private void draw(CastleTemplate t, Style.Climate climate, File root, String name) throws java.io.IOException {
      List<ChunkWork> placed = new ArrayList<>();
      int low = Integer.MAX_VALUE;
      int high = Integer.MIN_VALUE;
      for (int cx = 0; cx <= (t.w - 1) / 16; cx++) {
         for (int cz = 0; cz <= (t.d - 1) / 16; cz++) {
            ChunkWork w = new ChunkWork(cx, cz);
            t.place(0, t.base, 0, 0, w);
            placed.add(w);
            for (ChunkWork.Block k : w.blocks) {
               low = Math.min(low, k.y());
               high = Math.max(high, k.y());
            }
         }
      }

      int y0 = Math.max(low, t.base - 24);
      BenchPicture pic = new BenchPicture(0, y0, 0, t.w, high - y0 + 2, t.d, climate);
      for (int x = 0; x < t.w; x++) {
         for (int z = 0; z < t.d; z++) {
            pic.ground(x, z, t.base, Material.GRASS);
         }
      }
      // (-Ps2.roof=ROOF_DARK: a temperate castle drawn in another castle's roofing, as `ChunkLayout.roofed` gives it in the
      // world: the patterned slate a black course every third.)
      String roof = System.getProperty("s2.roof", "");
      Material made = t.roofing();
      for (ChunkWork w : placed) {
         if (!roof.isBlank() && climate == Style.Climate.TEMPERATE) {
            Material to = Material.valueOf(roof);
            w.blocks.replaceAll(k -> k.material() != made ? k : new ChunkWork.Block(k.x(), k.y(), k.z(),
               to == Material.ROOF_DARK && Math.floorMod(k.y() - t.base, 3) == 2 ? Material.ROOF_BLACKSTONE : to, k.shape(), k.facing()));
         }
         pic.lay(w);
      }
      int a = Math.max(2, (2400 / (pic.w + pic.d)) & ~1);
      int[] frontView = {3, 0, 1, 2};
      BufferedImage seen = pic.iso(frontView[t.front(0)], Integer.MAX_VALUE, a);
      ImageIO.write(BenchPicture.captioned(seen, name + "  (template " + t.w + " x " + t.d + ")  from the front"), "png", new File(root, name + (roof.isBlank() ? "" : "-" + roof.toLowerCase()) + ".png"));
   }
}
