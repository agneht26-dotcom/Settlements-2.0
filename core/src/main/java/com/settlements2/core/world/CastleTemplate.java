/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * A prebuilt castle (Castles v2 P10, `docs/CASTLES-PREBUILT-PLAN.md`): a castle's chunk work (its columns' ground, its
 * blocks with their material, shape and facing, its things and name boards) inside its wall and a ring round it, kept by
 * column, heights over its yard. Written once on the workbench from the authoring code (`:core:castleExport`), read and
 * placed a chunk at a time: a chunk looks up only its own columns. Placed through the same chunk builder and castle
 * palette as before, so the world gets what the renders and the castle tests saw.
 */
final class CastleTemplate {
   private static final int MAGIC = 0x53324354;
   private static final int VERSION = 1;

   /** One kind of block: its material, shape and facing (the facing's loot bits too). */
   record Kind(Material material, Material.Shape shape, int facing) {
   }

   final String name;
   final String tier;
   final String shape;
   final Style.Climate climate;
   /** Its columns across (x) and deep (z), from its corner; heights over `base`, the yard's level it was made at. */
   final int w;
   final int d;
   final int base;
   /** The way its gate faces (0 north to 3 west), and the castle wall's line (local, from its corner). */
   final int front;
   final List<double[]> line;
   /** By column (x * d + z): its ground (MIN_VALUE: none; its top kind and fill), its blocks (y over base, kind, in order). */
   final int[] groundY;
   final int[] groundTop;
   final boolean[] groundFill;
   final int[][] blocks;
   final List<Kind> kinds;
   final List<ChunkWork.Thing> things;
   final List<ChunkWork.Board> boards;

   private CastleTemplate(String name, String tier, String shape, Style.Climate climate, int w, int d, int base, int front, List<double[]> line,
      int[] groundY, int[] groundTop, boolean[] groundFill, int[][] blocks, List<Kind> kinds, List<ChunkWork.Thing> things, List<ChunkWork.Board> boards) {
      this.name = name;
      this.tier = tier;
      this.shape = shape;
      this.climate = climate;
      this.w = w;
      this.d = d;
      this.base = base;
      this.front = front;
      this.line = line;
      this.groundY = groundY;
      this.groundTop = groundTop;
      this.groundFill = groundFill;
      this.blocks = blocks;
      this.kinds = kinds;
      this.things = things;
      this.boards = boards;
   }

   /**
    * The template of a castle from its chunks' work: every column inside its wall's line or within `ring` of it (the moat,
    * the gatehouse's way out), each chunk's own columns from its own work; its corner the box's, heights over its yard.
    */
   static CastleTemplate of(String name, String tier, String shape, Style.Climate climate, Castles castle, List<ChunkWork> works, int ring) {
      return of(name, tier, shape, climate, castle.line, castle.shell.c.front, castle.shell.c.base, works, ring);
   }

   /** The same from a wall's line, its front side and its yard's height (B9: the hand-planned castles, built without a
    * `Castles`). */
   static CastleTemplate of(String name, String tier, String shape, Style.Climate climate, List<double[]> wall, int front, int base,
      List<ChunkWork> works, int ring) {
      double[] box = Shapes.box(wall);
      int x0 = (int)Math.floor(box[0]) - ring;
      int z0 = (int)Math.floor(box[1]) - ring;
      int w = (int)Math.ceil(box[2]) + ring - x0 + 1;
      int d = (int)Math.ceil(box[3]) + ring - z0 + 1;
      boolean[] in = new boolean[w * d];
      for (int x = 0; x < w; x++) {
         for (int z = 0; z < d; z++) {
            double px = x0 + x + 0.5;
            double pz = z0 + z + 0.5;
            in[x * d + z] = Shapes.inside(wall, px, pz) || Shapes.edge(px, pz, wall) <= ring;
         }
      }

      int[] groundY = new int[w * d];
      int[] groundTop = new int[w * d];
      boolean[] groundFill = new boolean[w * d];
      java.util.Arrays.fill(groundY, Integer.MIN_VALUE);
      List<List<int[]>> cols = new ArrayList<>();
      for (int i = 0; i < w * d; i++) {
         cols.add(new ArrayList<>());
      }

      List<Kind> kinds = new ArrayList<>();
      Map<Kind, Integer> index = new HashMap<>();
      List<ChunkWork.Thing> things = new ArrayList<>();
      List<ChunkWork.Board> boards = new ArrayList<>();
      for (ChunkWork work : works) {
         for (ChunkWork.Column c : work.columns) {
            int i = own(work, c.x(), c.z(), x0, z0, w, d, in);
            if (i >= 0) {
               groundY[i] = c.y() - base;
               groundTop[i] = c.top().ordinal();
               groundFill[i] = c.fill();
            }
         }

         for (ChunkWork.Block b : work.blocks) {
            int i = own(work, b.x(), b.z(), x0, z0, w, d, in);
            if (i >= 0) {
               int k = index.computeIfAbsent(new Kind(b.material(), b.shape(), b.facing()), q -> {
                  kinds.add(q);
                  return kinds.size() - 1;
               });
               cols.get(i).add(new int[]{b.y() - base, k});
            }
         }

         for (ChunkWork.Thing t : work.things) {
            if (own(work, t.x(), t.z(), x0, z0, w, d, in) >= 0) {
               things.add(new ChunkWork.Thing(t.kind(), t.x() - x0, t.y() - base, t.z() - z0, t.facing(), t.item()));
            }
         }

         for (ChunkWork.Board b : work.boards) {
            if (own(work, b.x(), b.z(), x0, z0, w, d, in) >= 0) {
               boards.add(new ChunkWork.Board(b.x() - x0, b.y() - base, b.z() - z0, b.facing(), b.hanging(), b.lines()));
            }
         }
      }

      int[][] blocks = new int[w * d][];
      for (int i = 0; i < w * d; i++) {
         List<int[]> c = cols.get(i);
         blocks[i] = new int[c.size() * 2];
         for (int j = 0; j < c.size(); j++) {
            blocks[i][2 * j] = c.get(j)[0];
            blocks[i][2 * j + 1] = c.get(j)[1];
         }
      }

      List<double[]> line = new ArrayList<>();
      for (double[] p : wall) {
         line.add(new double[]{p[0] - x0, p[1] - z0});
      }

      return new CastleTemplate(name, tier, shape, climate, w, d, base, front, line, groundY, groundTop, groundFill, blocks, kinds, things,
         boards);
   }

   /** A column's index in the template where it is kept and the work's own (in its chunk), else -1. */
   private static int own(ChunkWork work, int x, int z, int x0, int z0, int w, int d, boolean[] in) {
      if (Math.floorDiv(x, 16) != work.chunkX || Math.floorDiv(z, 16) != work.chunkZ) {
         return -1;
      }

      int lx = x - x0;
      int lz = z - z0;
      return lx < 0 || lz < 0 || lx >= w || lz >= d || !in[lx * d + lz] ? -1 : lx * d + lz;
   }

   /** Whether it owns a column of its turned box (tx, tz from the turned corner): its blocks stand there (P10c4; inside its
    * wall's line the castle owns every column too, `Castles.owns`). */
   boolean builds(int tx, int tz, int turn) {
      if (tx < 0 || tz < 0 || tx >= this.w(turn) || tz >= this.d(turn)) {
         return false;
      }

      int[] l = this.unturned(tx, tz, turn);
      return this.blocks[l[0] * this.d + l[1]].length > 0;
   }

   /** Its lowest block's height over its base in a column of its turned box; Integer.MAX_VALUE with none there. */
   int lowest(int tx, int tz, int turn) {
      if (tx < 0 || tz < 0 || tx >= this.w(turn) || tz >= this.d(turn)) {
         return Integer.MAX_VALUE;
      }

      int[] l = this.unturned(tx, tz, turn);
      int[] b = this.blocks[l[0] * this.d + l[1]];
      int low = Integer.MAX_VALUE;
      for (int j = 0; j < b.length; j += 2) {
         low = Math.min(low, b[j]);
      }

      return low;
   }

   private volatile Material roof;

   /**
    * Its roofing (the most of its roof blocks, not the edges or finials): the town's wall towers by it are roofed to match
    * (P3, "the wall towers match"); ROOF_DARK with none.
    */
   Material roofing() {
      Material r = this.roof;
      if (r == null) {
         int[] count = new int[this.kinds.size()];
         for (int[] col : this.blocks) {
            for (int j = 1; j < col.length; j += 2) {
               count[col[j]]++;
            }
         }

         java.util.Map<Material, Integer> by = new java.util.EnumMap<>(Material.class);
         for (int k = 0; k < count.length; k++) {
            Material m = this.kinds.get(k).material();
            if (m.name().startsWith("ROOF") && m != Material.ROOF_TRIM && m != Material.ROOF_EDGE && m != Material.ROOF_FINIAL) {
               by.merge(m, count[k], Integer::sum);
            }
         }

         r = by.isEmpty() ? Material.ROOF_DARK : java.util.Collections.max(by.entrySet(), java.util.Map.Entry.comparingByValue()).getKey();
         this.roof = r;
      }

      return r;
   }

   /** The lord's colour it was made with (its flags' cloth), or -1 with none. */
   int lord() {
      for (Kind k : this.kinds) {
         if (k.material() == Material.FLAG_CLOTH) {
            return k.facing();
         }
      }

      return -1;
   }

   /** Its width (x) and depth (z) turned by `turn` quarter turns. */
   int w(int turn) {
      return (turn & 1) == 0 ? this.w : this.d;
   }

   int d(int turn) {
      return (turn & 1) == 0 ? this.d : this.w;
   }

   /** The way its gate faces turned. */
   int front(int turn) {
      return (this.front + turn) & 3;
   }

   /**
    * A column of the template turned `turn` quarter turns clockwise (seen from above; north to east), {x, z} from the
    * turned corner.
    */
   int[] turned(int lx, int lz, int turn) {
      return switch (turn & 3) {
         case 1 -> new int[]{this.d - 1 - lz, lx};
         case 2 -> new int[]{this.w - 1 - lx, this.d - 1 - lz};
         case 3 -> new int[]{lz, this.w - 1 - lx};
         default -> new int[]{lx, lz};
      };
   }

   /** The template's column at a turned column (`turned`'s inverse). */
   private int[] unturned(int tx, int tz, int turn) {
      return switch (turn & 3) {
         case 1 -> new int[]{tz, this.d - 1 - tx};
         case 2 -> new int[]{this.w - 1 - tx, this.d - 1 - tz};
         case 3 -> new int[]{this.w - 1 - tz, tx};
         default -> new int[]{tx, tz};
      };
   }

   /** Facings that are a way (0 north to 3 west) in their low two bits, whatever the bits over them carry (loot, hinge, iron). */
   private static final java.util.EnumSet<Material> WAYS = java.util.EnumSet.of(Material.LADDER, Material.TRAPDOOR, Material.BED_HEAD, Material.BED_FOOT,
      Material.CHEST, Material.SUPPLY_CHEST, Material.LOOT_CHEST, Material.ANVIL, Material.WALL_HEAD, Material.BELL, Material.FURNACE,
      Material.BALCONY_GATE, Material.WINDOW_SHUTTER, Material.BOX_FRONT, Material.SHUTTER, Material.CANOPY, Material.WALL_BANNER, Material.BUTTON,
      Material.VINE, Material.DOOR_LOWER, Material.DOOR_UPPER, Material.BARREL);
   /** Facings that are a kind, a colour or a count (never turned). */
   private static final java.util.EnumSet<Material> DATA = java.util.EnumSet.of(Material.CROP, Material.CARPET, Material.CANDLE, Material.TENT_CLOTH,
      Material.FLAG_CLOTH, Material.GARDEN_LOG, Material.GARDEN_LEAVES, Material.BOX_FLOWER, Material.WOOL_BOLT);

   /**
    * A block's facing turned `turn` quarter turns clockwise, by what its facing means (`Palette.block`): a way in its low
    * two bits (stairs of any material too, their corner bits kept); a log's or a beam's axis (its low bit); a sheet's
    * east or south; a workstation's way over its kind; a standing banner's sixteenth turns; a kind, colour or count kept;
    * kept too where the palette reads no facing (its plain block). ChatGPT's landmark materials read theirs their own way
    * (`SacredPalette`): one of them throws (sort it here before a template with it is exported).
    */
   static int turnFacing(Material m, Material.Shape shape, int facing, int turn) {
      int t = turn & 3;
      if (t == 0 || facing < 0) {
         return facing;
      }

      if (shape == Material.Shape.STAIRS || shape == Material.Shape.STAIRS_TOP || WAYS.contains(m)) {
         return (facing & ~3) | ((facing + t) & 3);
      }

      if (shape == Material.Shape.SLAB || shape == Material.Shape.SLAB_TOP || DATA.contains(m)) {
         return facing;
      }

      return switch (m) {
         case LOG_STACK, BEAM -> (t & 1) == 1 ? facing ^ 1 : facing;
         case SHEET -> (t & 1) == 1 ? facing == 1 ? 2 : 1 : facing;
         case WORKSTATION -> facing < 16 ? facing : facing % 16 + 16 * ((facing / 16 - 1 + t) % 4 + 1);
         case BANNER -> (facing & ~15) | ((facing + 4 * t) & 15);
         default -> {
            if (m.ordinal() >= Material.SACRED_GLASS.ordinal() && m.ordinal() <= Material.SACRED_YARD_WALL.ordinal()) {
               throw new IllegalStateException("a castle template cannot turn " + m + " (" + shape + ") facing " + facing);
            }

            yield facing;
         }
      };
   }

   /**
    * 1o.12: the yard's height over the template's base, the most common height of its laid ground columns (0 with none): the
    * level the castle gives the columns inside its wall that the template lays no ground for.
    */
   int yard() {
      java.util.Map<Integer, Integer> count = new java.util.HashMap<>();
      int best = 0;
      int most = 0;
      for (int y : this.groundY) {
         if (y != Integer.MIN_VALUE) {
            int n = count.merge(y, 1, Integer::sum);
            if (n > most) {
               most = n;
               best = y;
            }
         }
      }

      return best;
   }

   /**
    * Its part in a chunk, into `into`: turned `turn` quarter turns clockwise (seen from above), its turned corner at
    * (ox, oz), its yard at oy.
    */
   void place(int ox, int oy, int oz, int turn, ChunkWork into) {
      Material[] materials = Material.values();
      int tw = this.w(turn);
      int td = this.d(turn);
      for (int wx = into.chunkX * 16; wx < into.chunkX * 16 + 16; wx++) {
         for (int wz = into.chunkZ * 16; wz < into.chunkZ * 16 + 16; wz++) {
            int tx = wx - ox;
            int tz = wz - oz;
            if (tx < 0 || tz < 0 || tx >= tw || tz >= td) {
               continue;
            }

            int[] l = this.unturned(tx, tz, turn);
            int i = l[0] * this.d + l[1];
            if (this.groundY[i] != Integer.MIN_VALUE) {
               into.columns.add(new ChunkWork.Column(wx, wz, this.groundY[i] + oy, materials[this.groundTop[i]], this.groundFill[i]));
            }

            int[] b = this.blocks[i];
            for (int j = 0; j < b.length; j += 2) {
               Kind k = this.kinds.get(b[j + 1]);
               into.blocks.add(new ChunkWork.Block(wx, b[j] + oy, wz, k.material(), k.shape(), turnFacing(k.material(), k.shape(), k.facing(), turn)));
            }
         }
      }

      // (Things and boards face a way, 0 north to 3 west.)
      for (ChunkWork.Thing t : this.things) {
         int[] p = this.turned(t.x(), t.z(), turn);
         int wx = p[0] + ox;
         int wz = p[1] + oz;
         if (Math.floorDiv(wx, 16) == into.chunkX && Math.floorDiv(wz, 16) == into.chunkZ) {
            into.things.add(new ChunkWork.Thing(t.kind(), wx, t.y() + oy, wz, t.facing() < 0 ? t.facing() : (t.facing() & ~3) | ((t.facing() + turn) & 3), t.item()));
         }
      }

      for (ChunkWork.Board b : this.boards) {
         int[] p = this.turned(b.x(), b.z(), turn);
         int wx = p[0] + ox;
         int wz = p[1] + oz;
         if (Math.floorDiv(wx, 16) == into.chunkX && Math.floorDiv(wz, 16) == into.chunkZ) {
            into.boards.add(new ChunkWork.Board(wx, b.y() + oy, wz, b.facing() < 0 ? b.facing() : (b.facing() & ~3) | ((b.facing() + turn) & 3), b.hanging(), b.lines()));
         }
      }
   }

   /** Written (gzipped): materials and shapes by name, so a template outlives a reordering of either. */
   void write(OutputStream out) throws IOException {
      try (DataOutputStream o = new DataOutputStream(new GZIPOutputStream(out))) {
         o.writeInt(MAGIC);
         o.writeInt(VERSION);
         o.writeUTF(this.name);
         o.writeUTF(this.tier);
         o.writeUTF(this.shape);
         o.writeUTF(this.climate.name());
         o.writeInt(this.w);
         o.writeInt(this.d);
         o.writeInt(this.base);
         o.writeInt(this.front);
         o.writeInt(this.line.size());
         for (double[] p : this.line) {
            o.writeDouble(p[0]);
            o.writeDouble(p[1]);
         }

         o.writeInt(this.kinds.size());
         for (Kind k : this.kinds) {
            o.writeUTF(k.material().name());
            o.writeUTF(k.shape() == null ? "" : k.shape().name());
            o.writeInt(k.facing());
         }

         Material[] materials = Material.values();
         for (int i = 0; i < this.w * this.d; i++) {
            o.writeInt(this.groundY[i]);
            if (this.groundY[i] != Integer.MIN_VALUE) {
               o.writeUTF(materials[this.groundTop[i]].name());
               o.writeBoolean(this.groundFill[i]);
            }

            o.writeInt(this.blocks[i].length / 2);
            for (int v : this.blocks[i]) {
               o.writeInt(v);
            }
         }

         o.writeInt(this.things.size());
         for (ChunkWork.Thing t : this.things) {
            o.writeInt(t.kind());
            o.writeInt(t.x());
            o.writeInt(t.y());
            o.writeInt(t.z());
            o.writeInt(t.facing());
            o.writeInt(t.item());
         }

         o.writeInt(this.boards.size());
         for (ChunkWork.Board b : this.boards) {
            o.writeInt(b.x());
            o.writeInt(b.y());
            o.writeInt(b.z());
            o.writeInt(b.facing());
            o.writeBoolean(b.hanging());
            o.writeInt(b.lines().size());
            for (String s : b.lines()) {
               o.writeUTF(s);
            }
         }
      }
   }

   /** Where the templates live in the core's resources (the export writes them there with `-Ps2.save=true`). */
   static final String HOME = "/data/settlements2/castles/";
   private static final java.util.concurrent.ConcurrentHashMap<String, CastleTemplate> LOADED = new java.util.concurrent.ConcurrentHashMap<>();

   /**
    * The template of that name (`market_town-oblong-hot`, `city-v2-cold`), read once from the resources and kept (worldgen
    * threads share it; it is never changed once read); null when there is none.
    */
   static CastleTemplate load(String name) {
      CastleTemplate t = LOADED.get(name);
      if (t != null) {
         return t;
      }

      try (InputStream in = CastleTemplate.class.getResourceAsStream(HOME + name + ".s2castle")) {
         if (in == null) {
            return null;
         }

         t = read(in);
      } catch (IOException e) {
         throw new java.io.UncheckedIOException("castle template " + name, e);
      }

      CastleTemplate had = LOADED.putIfAbsent(name, t);
      return had != null ? had : t;
   }

   /** A template's head: its size, its front and its castle wall's line (local), enough to place its wall without its blocks. */
   record Head(String name, int w, int d, int front, List<double[]> line) {
      /** Its castle wall read back from its line (`PolygonCastle.ofWall`): {n, x, z, the wall's circumradius, front, stretch}. */
      double[] wall() {
         double[] c = Shapes.centre(this.line);
         int[][] ways = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
         return PolygonCastle.ofWall(this.line, new double[]{c[0] + ways[this.front][0] * 10.0, c[1] + ways[this.front][1] * 10.0});
      }
   }

   private static final java.util.concurrent.ConcurrentHashMap<String, Head> HEADS = new java.util.concurrent.ConcurrentHashMap<>();

   /** The head of a variant (`town-square-small`, `city-v2`: a name without its climate; the temperate one's, all climates' alike). */
   static Head head(String variant) {
      return HEADS.computeIfAbsent(variant, v -> headOf(v + "-temperate", v));
   }

   /** A template's head read from the resources (its name in the head given), null where there is none. */
   static Head headOf(String file, String name) {
      try (InputStream in = CastleTemplate.class.getResourceAsStream(HOME + file + ".s2castle")) {
         if (in == null) {
            return null;
         }

         try (DataInputStream i = new DataInputStream(new GZIPInputStream(in))) {
            if (i.readInt() != MAGIC || i.readInt() != VERSION) {
               throw new IOException("not a castle template of version " + VERSION);
            }

            i.readUTF();
            i.readUTF();
            i.readUTF();
            i.readUTF();
            int w = i.readInt();
            int d = i.readInt();
            i.readInt();
            int front = i.readInt();
            List<double[]> line = new ArrayList<>();
            for (int k = i.readInt(); k > 0; k--) {
               line.add(new double[]{i.readDouble(), i.readDouble()});
            }

            return new Head(name, w, d, front, line);
         }
      } catch (IOException e) {
         throw new java.io.UncheckedIOException("castle template " + file, e);
      }
   }

   private static final java.util.concurrent.ConcurrentHashMap<String, java.util.BitSet> FOOTPRINTS = new java.util.concurrent.ConcurrentHashMap<>();

   /**
    * The columns a variant's blocks stand on in any climate (x * d + z, from its corner): what the town clears before it
    * knows the castle's climate (P10c7). Read once from its three files; the templates themselves are not kept for it.
    */
   static java.util.BitSet footprint(String variant) {
      return FOOTPRINTS.computeIfAbsent(variant, v -> {
         java.util.BitSet all = new java.util.BitSet();
         for (Style.Climate climate : Style.Climate.values()) {
            String name = v + "-" + climate.name().toLowerCase();
            CastleTemplate t = LOADED.get(name);
            if (t == null) {
               try (InputStream in = CastleTemplate.class.getResourceAsStream(HOME + name + ".s2castle")) {
                  t = in == null ? null : read(in);
               } catch (IOException e) {
                  throw new java.io.UncheckedIOException("castle template " + name, e);
               }
            }

            for (int i = 0; t != null && i < t.blocks.length; i++) {
               if (t.blocks[i].length > 0) {
                  all.set(i);
               }
            }
         }

         return all;
      });
   }

   /** Whether a placed variant's blocks stand on column (x, z) in any climate (`footprint`). */
   static boolean covers(Placing p, int x, int z) {
      Head h = head(p.variant());
      int tx = x - p.ox();
      int tz = z - p.oz();
      int turn = p.turn();
      int tw = (turn & 1) == 0 ? h.w() : h.d();
      int td = (turn & 1) == 0 ? h.d() : h.w();
      if (tx < 0 || tz < 0 || tx >= tw || tz >= td) {
         return false;
      }

      int[] l = switch (turn & 3) {
         case 1 -> new int[]{tz, h.d() - 1 - tx};
         case 2 -> new int[]{h.w() - 1 - tx, h.d() - 1 - tz};
         case 3 -> new int[]{h.w() - 1 - tz, tx};
         default -> new int[]{tx, tz};
      };
      return footprint(p.variant()).get(l[0] * h.d() + l[1]);
   }

   /** A tier's variants (names without the climate), as the export makes them (`CastleExport`; a city's and a capital's
    * its hand-planned castle alone, `PlanExport`, B9). */
   /** The least wall circumradius of the tier's templates of n sides (for a trace), NaN where it has none. */
   static double leastWall(String tier, int n) {
      double least = Double.NaN;
      for (String v : variants(tier)) {
         Head h = head(v);
         double[] wall = h == null ? null : h.wall();
         if (wall != null && (int)wall[0] == n && !(wall[3] >= least)) {
            least = wall[3];
         }
      }

      return least;
   }

   /**
    * Core's castles only (the user's pick of 2026-11-11, `docs/picks/castle-count-2026-11-11.json`: "keep a backup of all,
    * use only the small version of the town variant for square castle in settlement 2.0 core, we will put the others wen
    * we do extra"): the capital's and the city's own, and town-square-small for every market town and town, planned
    * square (`PolygonCastle.sides`). All 42 templates stay in the resources (tests, the export and the tools read them);
    * Extra turns this off to bring the other eleven designs back.
    */
   public static final boolean CORE = true;

   static List<String> variants(String tier) {
      if ("city".equals(tier) || "capital".equals(tier)) {
         return List.of(tier + "-plan");
      }

      if (CORE && ("market_town".equals(tier) || "town".equals(tier))) {
         return List.of("town-square-small");
      }

      return allVariants(tier);
   }

   /**
    * Every template of a tier, Core's or not (the checks of the saved templates walk them all: the other eleven designs
    * come back in Extra).
    */
   static List<String> allVariants(String tier) {
      if ("city".equals(tier) || "capital".equals(tier)) {
         return List.of(tier + "-plan");
      }

      List<String> all = new ArrayList<>();
      if (!"market_town".equals(tier) && !"town".equals(tier)) {
         return all;
      }

      for (String v : new String[]{"square", "oblong", "polygon"}) {
         for (String s : new String[]{"", "-small"}) {
            all.add(tier + "-" + v + s);
         }
      }

      return all;
   }

   /**
    * A template placed in the world (P10c3): its variant (no climate), its quarter turns, its turned corner, and its castle
    * wall where it stands, as `CastleWalls` takes a place: {x, z, the wall's circumradius, the front's way, the wall's, n,
    * stretch}.
    */
   record Placing(String variant, int turn, int ox, int oz, double[] place) {
   }

   /**
    * The template for a castle place of the planner's (`CastleWalls.footprints`'s {x, z, r, front, wall, n, stretch}): of
    * its tier and shape, the biggest whose wall is no bigger (nor an oblong's stretch longer), one of those within a block
    * of it by the land's `hash` (a city's or capital's three seeds of one size); none so small, the smallest. Turned so its
    * gate faces the place's front, moved by whole blocks to stand nearest the place's middle. Null where the tier has no
    * template of that shape.
    */
   /** How many places got a template bigger than they are (none fitted: the smallest taken), for the probe (P10c5). */
   static final java.util.concurrent.atomic.AtomicInteger TOO_BIG = new java.util.concurrent.atomic.AtomicInteger();
   /** On this thread, how far the last castle's template overhangs its place (`CastleWalls`: none fitted; blocks of circumradius). */
   static final ThreadLocal<Double> SHORT = new ThreadLocal<>();

   static Placing placing(String tier, double[] place, int hash) {
      int n = (int)place[5];
      boolean oblong = place[6] > 0.0;
      List<Head> fits = new ArrayList<>();
      double most = -1.0;
      Head least = null;
      double leastWall = Double.MAX_VALUE;
      for (String v : variants(tier)) {
         Head h = head(v);
         double[] wall = h == null ? null : h.wall();
         if (wall == null || (int)wall[0] != n || (wall[5] > 0.0) != oblong) {
            continue;
         }

         if (wall[3] <= place[4] + 1e-6 && wall[5] <= place[6] + 1e-6) {
            fits.add(h);
            most = Math.max(most, wall[3]);
         }

         if (wall[3] < leastWall) {
            least = h;
            leastWall = wall[3];
         }
      }

      final double top = most;
      fits.removeIf(h -> h.wall()[3] < top - 1.0);
      if (fits.isEmpty() && least != null) {
         TOO_BIG.incrementAndGet();
      }

      Head best = fits.isEmpty() ? least : fits.get(Math.floorMod(hash / 3, fits.size()));
      if (best == null) {
         return null;
      }

      double[] wall = best.wall();
      Placing p = placed(best, place[0], place[1], (int)place[3]);
      return placingOf(tier, p.place()[0], p.place()[1], (int)place[3], wall[3], n, wall[5]);
   }

   /**
    * The placing a castle wall drawn from a template is read back to (`Castles`, from the plan's line: `PolygonCastle.ofWall`'s
    * centre, front, circumradius, sides and stretch): of the tier's templates with that wall, the one its turned corner's
    * hash takes (templates whose walls are alike stand on the same corner); null where none has it. `placing` ends here too,
    * so the variant it gives is the one read back.
    */
   static Placing placingOf(String tier, double x, double z, int front, double wall, int n, double stretch) {
      // (Those with the wall that, placed there, stand on that very middle: their lines are one.)
      List<Placing> same = new ArrayList<>();
      for (String v : variants(tier)) {
         Head h = head(v);
         double[] hw = h == null ? null : h.wall();
         if (hw != null && (int)hw[0] == n && Math.abs(hw[3] - wall) < 1e-4 && Math.abs(hw[5] - stretch) < 1e-4) {
            Placing p = placed(h, x, z, front);
            if (Math.abs(p.place()[0] - x) < 1e-4 && Math.abs(p.place()[1] - z) < 1e-4) {
               same.add(p);
            }
         }
      }

      if (same.isEmpty()) {
         // (A city's or capital's castle drawn as a town's or a market town's where its own could not stand (CastleWalls.draw,
         // the user's pick of 2026-11-05, "A town's castle there"): its wall is one of theirs.)
         if ("city".equals(tier) || "capital".equals(tier)) {
            Placing p = placingOf("town", x, z, front, wall, n, stretch);
            return p != null ? p : placingOf("market_town", x, z, front, wall, n, stretch);
         }

         return null;
      }

      // (By the middle's block, its edges off the whole and half blocks a middle often falls on, so a hair of rounding in
      // the read-back never moves it.)
      int[] corner = {(int)Math.floor(x + 0.3183), (int)Math.floor(z + 0.3183)};
      return same.get(Math.floorMod(corner[0] * 73 + corner[1] * 151, same.size()));
   }

   /** A template turned to face `front` and moved by whole blocks to stand nearest (x, z). */
   static Placing placed(Head h, double x, double z, int front) {
      double[] wall = h.wall();
      int turn = (front - h.front) & 3;
      double[] c = turnedPoint(h.w, h.d, wall[1], wall[2], turn);
      int ox = (int)Math.round(x - c[0]);
      int oz = (int)Math.round(z - c[1]);
      return new Placing(h.name, turn, ox, oz, new double[]{ox + c[0], oz + c[1], wall[3], front, wall[3], (int)wall[0], wall[5]});
   }

   /** A point of a template w by d (from its corner) turned `turn` quarter turns, as its columns (`turned`). */
   static double[] turnedPoint(int w, int d, double x, double z, int turn) {
      return switch (turn & 3) {
         case 1 -> new double[]{d - z, x};
         case 2 -> new double[]{w - x, d - z};
         case 3 -> new double[]{z, w - x};
         default -> new double[]{x, z};
      };
   }

   static CastleTemplate read(InputStream in) throws IOException {
      try (DataInputStream i = new DataInputStream(new GZIPInputStream(in))) {
         if (i.readInt() != MAGIC || i.readInt() != VERSION) {
            throw new IOException("not a castle template of version " + VERSION);
         }

         String name = i.readUTF();
         String tier = i.readUTF();
         String shape = i.readUTF();
         Style.Climate climate = Style.Climate.valueOf(i.readUTF());
         int w = i.readInt();
         int d = i.readInt();
         int base = i.readInt();
         int front = i.readInt();
         List<double[]> line = new ArrayList<>();
         for (int k = i.readInt(); k > 0; k--) {
            line.add(new double[]{i.readDouble(), i.readDouble()});
         }

         List<Kind> kinds = new ArrayList<>();
         for (int k = i.readInt(); k > 0; k--) {
            Material m = Material.valueOf(i.readUTF());
            String s = i.readUTF();
            kinds.add(new Kind(m, s.isEmpty() ? null : Material.Shape.valueOf(s), i.readInt()));
         }

         int[] groundY = new int[w * d];
         int[] groundTop = new int[w * d];
         boolean[] groundFill = new boolean[w * d];
         int[][] blocks = new int[w * d][];
         for (int c = 0; c < w * d; c++) {
            groundY[c] = i.readInt();
            if (groundY[c] != Integer.MIN_VALUE) {
               groundTop[c] = Material.valueOf(i.readUTF()).ordinal();
               groundFill[c] = i.readBoolean();
            }

            blocks[c] = new int[i.readInt() * 2];
            for (int j = 0; j < blocks[c].length; j++) {
               blocks[c][j] = i.readInt();
            }
         }

         List<ChunkWork.Thing> things = new ArrayList<>();
         for (int k = i.readInt(); k > 0; k--) {
            things.add(new ChunkWork.Thing(i.readInt(), i.readInt(), i.readInt(), i.readInt(), i.readInt(), i.readInt()));
         }

         List<ChunkWork.Board> boards = new ArrayList<>();
         for (int k = i.readInt(); k > 0; k--) {
            int x = i.readInt();
            int y = i.readInt();
            int z = i.readInt();
            int facing = i.readInt();
            boolean hanging = i.readBoolean();
            List<String> lines = new ArrayList<>();
            for (int n = i.readInt(); n > 0; n--) {
               lines.add(i.readUTF());
            }

            boards.add(new ChunkWork.Board(x, y, z, facing, hanging, lines));
         }

         return new CastleTemplate(name, tier, shape, climate, w, d, base, front, line, groundY, groundTop, groundFill, blocks, kinds, things, boards);
      }
   }
}
