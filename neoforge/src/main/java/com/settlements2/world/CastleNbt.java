/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.world;

import com.settlements2.Settlements2;
import com.settlements2.core.world.CastleBlocks;
import com.settlements2.core.world.ChunkWork;
import com.settlements2.core.world.Material;
import com.settlements2.core.world.Style;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.AABB;

/**
 * The prebuilt castles made vanilla structure templates (the user's pick of 2026-11-05, "Castles become NBT like mansions",
 * docs/picks/core-2026-11-05-castle-return.json: ChatGPT redoes their interiors in NBT, which then replaces them directly).
 * Each `.s2castle` is built in the smoke world far from spawn as the world builds it (the castle palette of its climate,
 * neighbours' shapes joined, its name boards and decorations), its box first filled with structure void so only its own
 * blocks are taken, its air too: what it clears and, over its ground, all under its highest block in each column (its
 * rooms', so the rooms' air is the castle's to furnish; the open sky over the yard stays void, the world's). Saved with
 * its entities as `<out>/<name>.nbt`, its catalogue line (Prebuilt's
 * columns) in `<out>/castles.tsv`. Its corner is the template's (NBT x, z = the template's), its yard at NBT y `ground`.
 *
 * <p>Not baked in, the town's own at placement: its ground (the template's columns stay in the `.s2castle`), its loot (each
 * chest and barrel carries a marker loot table, `LOOT` + its kind), the lord's colour (its flags, banners and runners
 * in the export's cyan, `Castles.EXPORT_LORD`) and the roofing chosen for the town (its roof in the template's own).
 *
 * <p>Then a round trip on a few of them: each template laid turned 0 to 3 the old way and its NBT placed turned the way
 * the prebuilt landmarks are (ChunkBuilder.template), block for block, block entities and entities compared.
 * (`gradlew :neoforge:runSmoke -Ps2.castleNbt=ALL` or names, into `run/castle-nbt/`.)
 */
public final class CastleNbt {
   /** Where the castles are built (blocks), far from the smoke world's spawn; the round trip's NBT a site east of it. */
   private static final int AT = 8192;
   private static final int AT_NBT = AT + 1024;
   /** The yard's height there. */
   private static final int YARD = 120;
   private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
   /** The containers' marker loot tables: this and treasury, records, crypt, camp_N, food or supplies. */
   public static final String LOOT = "settlements2:castle/";
   private static final String TRIPS = "market_town-square-temperate,market_town-oblong-cold,town-polygon-hot,city-plan-temperate";

   private CastleNbt() {
   }

   /** The castles named (ALL: every one) made templates in `out`; the count written. */
   public static int run(ServerLevel level, String names, Path out) throws IOException {
      Files.createDirectories(out);
      List<String> all = "ALL".equalsIgnoreCase(names.trim()) ? CastleBlocks.NAMES : List.of(names.split(","));
      List<String> rows = new ArrayList<>();
      rows.add("# id\tkind\tclimate\tsx\tsy\tsz\tground_offset_y\tfront");
      Map<String, CompoundTag> made = new HashMap<>();
      for (String name : all) {
         try {
            CompoundTag tag = new CompoundTag();
            rows.add(one(level, name.trim(), out, tag));
            made.put(name.trim(), tag);
         } catch (RuntimeException e) {
            Settlements2.LOGGER.error("Settlements 2 smoke: castle {} not made a template", name, e);
         }
      }

      Files.write(out.resolve("castles.tsv"), rows, StandardCharsets.UTF_8);
      List<String> trips = new ArrayList<>();
      for (String name : System.getProperty("settlements2.castleTrips", TRIPS).split(",")) {
         CompoundTag tag = made.get(name.trim());
         for (int turn = 0; tag != null && turn < 4; turn++) {
            trips.add(trip(level, name.trim(), tag, turn));
         }
      }

      Files.write(out.resolve("round-trip.txt"), trips, StandardCharsets.UTF_8);
      return made.size();
   }

   /** One castle built and saved; its catalogue line. `tag` gets the saved template. */
   private static String one(ServerLevel level, String name, Path out, CompoundTag tag) throws IOException {
      CastleBlocks.Laid l = CastleBlocks.laid(name, 0);
      name = new java.io.File(name).getName().replace(".s2castle", "");
      if (l == null) {
         throw new IllegalArgumentException("no castle template " + name);
      }

      int[] ys = heights(l);
      BlockPos min = new BlockPos(AT, YARD + ys[0], AT);
      Vec3i size = new Vec3i(l.w(), ys[1] - ys[0] + 1, l.d());
      int[] counts = build(level, l, min, size);
      StructureTemplate template = new StructureTemplate();
      template.fillFromWorld(level, min, size, true, Blocks.STRUCTURE_VOID);
      tag.merge(template.save(new CompoundTag()));
      NbtIo.writeCompressed(tag, out.resolve(name + ".nbt"));
      // (Its own check: the air it owns, its signs and its things, as built and as saved.)
      int air = 0;
      int signs = 0;
      ListTag palette = tag.getList("palette", 10);
      ListTag blocks = tag.getList("blocks", 10);
      for (int i = 0; i < blocks.size(); i++) {
         CompoundTag b = blocks.getCompound(i);
         String id = palette.getCompound(b.getInt("state")).getString("Name");
         air += id.equals("minecraft:air") ? 1 : 0;
         signs += b.contains("nbt") && b.getCompound("nbt").getString("id").endsWith("sign") ? 1 : 0;
      }

      int entities = tag.getList("entities", 10).size();
      boolean same = air == counts[0] && signs == counts[1] && entities == counts[2] && counts[2] == counts[4];
      Settlements2.LOGGER.info("Settlements 2 smoke: castle {} written ({} x {} x {}, {} blocks, air {} of {}, signs {} of {}, entities {} of {} ({} set), {} containers marked): {}",
         name, size.getX(), size.getY(), size.getZ(), blocks.size(), air, counts[0], signs, counts[1], entities, counts[2], counts[4], counts[3],
         same ? "PASSED" : "FAILED");
      String climate = l.climate() == Style.Climate.TEMPERATE ? "normal" : l.climate().name().toLowerCase();
      return "settlements2_prebuilt:castle/" + name + "\tcastle\t" + climate + "\t" + size.getX() + "\t" + size.getY() + "\t" + size.getZ() + "\t" + -ys[0]
         + "\t" + l.front();
   }

   /** Its lowest and highest block over its yard, things and boards included. */
   private static int[] heights(CastleBlocks.Laid l) {
      int lo = Integer.MAX_VALUE;
      int hi = Integer.MIN_VALUE;
      for (ChunkWork.Block b : l.blocks()) {
         lo = Math.min(lo, b.y());
         hi = Math.max(hi, b.y());
      }

      for (ChunkWork.Thing t : l.things()) {
         lo = Math.min(lo, t.y());
         hi = Math.max(hi, t.y());
      }

      for (ChunkWork.Board b : l.boards()) {
         lo = Math.min(lo, b.y());
         hi = Math.max(hi, b.y());
      }

      return new int[]{lo, hi};
   }

   /** The box from min cleared to structure void (one block round it too) and its entities gone. */
   private static void clear(ServerLevel level, BlockPos min, Vec3i size) {
      for (int cx = (min.getX() >> 4) - 1; cx <= (min.getX() + size.getX()) >> 4; cx++) {
         for (int cz = (min.getZ() >> 4) - 1; cz <= (min.getZ() + size.getZ()) >> 4; cz++) {
            level.getChunk(cx, cz);
         }
      }

      // (Chunks loaded inside this one call: their entities are not seen, by the world nor by the template, until the chunk
      // map's waiting tasks have run.)
      for (int i = 0; i < 100_000 && level.getChunkSource().pollTask(); i++) {
      }

      level.getEntities((Entity)null, new AABB(min.getX() - 2, min.getY() - 2, min.getZ() - 2, min.getX() + size.getX() + 2, min.getY() + size.getY() + 2,
         min.getZ() + size.getZ() + 2), e -> !(e instanceof net.minecraft.world.entity.player.Player)).forEach(Entity::discard);
      BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
      BlockState voids = Blocks.STRUCTURE_VOID.defaultBlockState();
      for (int x = min.getX() - 1; x <= min.getX() + size.getX(); x++) {
         for (int y = min.getY() - 1; y <= min.getY() + size.getY(); y++) {
            for (int z = min.getZ() - 1; z <= min.getZ() + size.getZ(); z++) {
               level.setBlock(pos.set(x, y, z), voids, FLAGS);
            }
         }
      }
   }

   /**
    * A laid castle built with its box's corner at min (its yard at YARD): its blocks in the castle palette of its climate,
    * shapes joined, its containers marked, its boards and things. The air it ends with, its boards, things and marked
    * containers counted.
    */
   private static int[] build(ServerLevel level, CastleBlocks.Laid l, BlockPos min, Vec3i size) {
      clear(level, min, size);
      Palette palette = Palette.castle(new Style(l.climate(), 0));
      Map<Long, ChunkWork.Block> last = new HashMap<>();
      BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
      for (ChunkWork.Block b : l.blocks()) {
         BlockState state = b.material() == Material.AIR ? Blocks.AIR.defaultBlockState()
            : palette.block(b.material(), b.shape(), b.facing(), b.x(), b.y(), b.z());
         if (state == null) {
            continue;
         }

         pos.set(min.getX() + b.x(), YARD + b.y(), min.getZ() + b.z());
         level.setBlock(pos, state, FLAGS);
         last.put(pos.asLong(), b);
      }

      // The air over its ground under its highest block in each column (the rooms'), where it lays nothing.
      Map<Long, Integer> highest = new HashMap<>();
      for (ChunkWork.Block b : l.blocks()) {
         highest.merge(BlockPos.asLong(b.x(), 0, b.z()), b.y(), Math::max);
      }

      List<Long> inside = new ArrayList<>();
      for (ChunkWork.Column c : l.columns()) {
         Integer high = highest.get(BlockPos.asLong(c.x(), 0, c.z()));
         for (int y = Math.max(c.top() == Material.AIR ? c.y() : c.y() + 1, min.getY() - YARD); high != null && y < high; y++) {
            long key = pos.set(min.getX() + c.x(), YARD + y, min.getZ() + c.z()).asLong();
            if (!last.containsKey(key)) {
               level.setBlock(pos, Blocks.AIR.defaultBlockState(), FLAGS);
               inside.add(key);
            }
         }
      }

      // Fences, walls, bars and stairs joined to their neighbours (no updates are sent while placing), again until none
      // changes (a wall's height reads the wall over it, joined or not yet). A block that would drop for want of what holds
      // it outside the box (the ground, the town's wall: structure void here) is kept as laid, as the world keeps it.
      Map<String, Integer> kept = new TreeMap<>();
      for (int pass = 0; pass < 8; pass++) {
         boolean changed = false;
         for (Long key : last.keySet()) {
            BlockPos p = BlockPos.of(key);
            BlockState s = level.getBlockState(p);
            BlockState joined = Block.updateFromNeighbourShapes(s, level, p);
            if (joined.isAir() && !s.isAir()) {
               kept.merge(pass == 0 ? BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath() : "(again)", 1, Integer::sum);
            } else if (joined != s) {
               level.setBlock(p, joined, FLAGS);
               changed = true;
            }
         }

         if (!changed) {
            break;
         }
      }

      if (!kept.isEmpty()) {
         Settlements2.LOGGER.info("Settlements 2 smoke: castle blocks held from outside its box, kept as laid: {}", kept);
      }

      int marked = 0;
      for (Map.Entry<Long, ChunkWork.Block> e : last.entrySet()) {
         BlockPos p = BlockPos.of(e.getKey());
         String kind = loot(e.getValue());
         if (kind != null && level.getBlockEntity(p) instanceof RandomizableContainerBlockEntity box) {
            box.setLootTable(ResourceKey.create(Registries.LOOT_TABLE, ResourceLocation.parse(LOOT + kind)), 0L);
            marked++;
         }
      }

      int boards = 0;
      for (ChunkWork.Board b : l.boards()) {
         Signs.board(level, new ChunkWork.Board(min.getX() + b.x(), YARD + b.y(), min.getZ() + b.z(), b.facing(), b.hanging(), b.lines()));
         boards += level.getBlockEntity(pos.set(min.getX() + b.x(), YARD + b.y(), min.getZ() + b.z()))
            instanceof net.minecraft.world.level.block.entity.SignBlockEntity ? 1 : 0;
      }

      if (boards != l.boards().size()) {
         Settlements2.LOGGER.info("Settlements 2 smoke: castle boards {} of {} stand (the rest on a place not free, left out by the world too)", boards,
            l.boards().size());
      }

      int things = 0;
      int before = Things.PAINTINGS.get() + Things.FRAMES.get() + Things.STANDS.get();
      for (ChunkWork.Thing t : l.things()) {
         try {
            Things.place(level, new ChunkWork.Thing(t.kind(), min.getX() + t.x(), YARD + t.y(), min.getZ() + t.z(), t.facing(), t.item()));
            things += t.kind() == ChunkWork.Thing.BOAT || t.kind() == ChunkWork.Thing.ANIMAL ? 1 : 0;
         } catch (RuntimeException e) {
            Settlements2.LOGGER.warn("Settlements 2 smoke: a castle decoration not set at {} {} {}", t.x(), t.y(), t.z(), e);
         }
      }

      things += Things.PAINTINGS.get() + Things.FRAMES.get() + Things.STANDS.get() - before;
      // (Its air counted last: a name board takes a block of it.)
      int air = 0;
      for (long key : last.keySet()) {
         air += level.getBlockState(pos.set(key)).isAir() ? 1 : 0;
      }

      for (long key : inside) {
         air += level.getBlockState(pos.set(key)).isAir() ? 1 : 0;
      }

      int entities = level.getEntities((Entity)null, box(min, size), e -> !(e instanceof net.minecraft.world.entity.player.Player)).size();
      if (entities != things) {
         Settlements2.LOGGER.warn("Settlements 2 smoke: castle things {} set of {}, {} entities stand", things, l.things().size(), entities);
      }

      return new int[]{air, boards, entities, marked, things};
   }

   private static AABB box(BlockPos min, Vec3i size) {
      return new AABB(min.getX(), min.getY(), min.getZ(), min.getX() + size.getX(), min.getY() + size.getY(), min.getZ() + size.getZ());
   }

   /**
    * A container's marker loot (the world fills it by the town's place, ChunkBuilder's rules): a castle treasury's chests
    * and barrels "treasury", its records room "records", a crypt's "crypt", a camp's chest "camp_N", every other barrel
    * "food", a supply chest "supplies"; null for anything else.
    */
   static String loot(ChunkWork.Block b) {
      int tier = b.facing() >> 2 & 15;
      return switch (b.material()) {
         case LOOT_CHEST -> b.facing() < 0 ? "camp_0" : tier == Material.LOOT_TREASURY ? "treasury" : tier == Material.LOOT_RECORDS ? "records"
            : tier == Material.LOOT_CRYPT ? "crypt" : "camp_" + tier;
         case BARREL -> b.facing() >= 0 && tier == Material.LOOT_TREASURY ? "treasury" : "food";
         case SUPPLY_CHEST -> "supplies";
         default -> null;
      };
   }

   /**
    * The template laid turned `turn` the old way at AT and its NBT placed turned at AT_NBT the way ChunkBuilder places a
    * prebuilt landmark (turned about its corner, set from where that corner lands, no neighbour updates as in the world's
    * generation): the blocks that differ, by kind, and the block entities and entities on each side. A stone that is only
    * another of its mix (the palette's cracked and mossy ones fall by the block's place, so a turned castle rolls them
    * anew) is counted apart, not a difference.
    */
   private static String trip(ServerLevel level, String name, CompoundTag tag, int turn) {
      CastleBlocks.Laid l = CastleBlocks.laid(name, turn);
      int[] ys = heights(l);
      Vec3i size = new Vec3i(l.w(), ys[1] - ys[0] + 1, l.d());
      BlockPos old = new BlockPos(AT, YARD + ys[0], AT);
      build(level, l, old, size);
      BlockPos made = new BlockPos(AT_NBT, YARD + ys[0], AT);
      clear(level, made, size);
      StructureTemplate t = level.getStructureManager().readStructure(tag);
      Vec3i s = t.getSize();
      int ax = made.getX() + (turn == 1 ? s.getZ() - 1 : turn == 2 ? s.getX() - 1 : 0);
      int az = made.getZ() + (turn == 2 ? s.getZ() - 1 : turn == 3 ? s.getX() - 1 : 0);
      StructurePlaceSettings settings = new StructurePlaceSettings().setRotation(Rotation.values()[turn]).setRotationPivot(BlockPos.ZERO)
         .setIgnoreEntities(false).setKnownShape(true).addProcessor(FrameAnchors.INSTANCE);
      BlockPos at = new BlockPos(ax, made.getY(), az);
      t.placeInWorld(level, at, at, settings, net.minecraft.util.RandomSource.create(0L), FLAGS);
      Map<Long, ChunkWork.Block> laid = new HashMap<>();
      for (ChunkWork.Block lb : l.blocks()) {
         laid.put(BlockPos.asLong(lb.x(), lb.y() - ys[0], lb.z()), lb);
      }

      Palette palette = Palette.castle(new Style(l.climate(), 0));
      Map<String, Set<Object>> mixes = new HashMap<>();
      Map<String, Integer> differ = new TreeMap<>();
      int n = 0;
      int mixed = 0;
      int unturned = 0;
      Rotation rotation = Rotation.values()[turn];
      int[] tiles = new int[2];
      BlockPos.MutableBlockPos a = new BlockPos.MutableBlockPos();
      BlockPos.MutableBlockPos b = new BlockPos.MutableBlockPos();
      for (int x = 0; x < size.getX(); x++) {
         for (int y = 0; y < size.getY(); y++) {
            for (int z = 0; z < size.getZ(); z++) {
               BlockState sa = level.getBlockState(a.set(old.getX() + x, old.getY() + y, old.getZ() + z));
               BlockState sb = level.getBlockState(b.set(made.getX() + x, made.getY() + y, made.getZ() + z));
               BlockEntity ea = level.getBlockEntity(a);
               BlockEntity eb = level.getBlockEntity(b);
               tiles[0] += ea != null ? 1 : 0;
               tiles[1] += eb != null ? 1 : 0;
               if (!sa.equals(sb)) {
                  if (mix(palette, mixes, laid.get(BlockPos.asLong(x, y, z)), sa, sb)) {
                     mixed++;
                  } else if (turn > 0 && sa.rotate(rotation).equals(sb)) {
                     // (The old way left its facing as made: the NBT's, turned, is right.)
                     unturned++;
                     differ.merge("(old way unturned) " + sa.getBlock().getName().getString(), 1, Integer::sum);
                  } else {
                     n++;
                     differ.merge(sa + " -> " + sb, 1, Integer::sum);
                  }
               }
            }
         }
      }

      Map<String, Integer> ea = new TreeMap<>();
      Map<String, Integer> eb = new TreeMap<>();
      level.getEntities((Entity)null, box(old, size), e -> !(e instanceof net.minecraft.world.entity.player.Player))
         .forEach(e -> ea.merge(e.getType().toShortString() + " " + e.getDirection() + " " + anchor(e).subtract(old).toShortString(), 1, Integer::sum));
      level.getEntities((Entity)null, box(made, size), e -> !(e instanceof net.minecraft.world.entity.player.Player))
         .forEach(e -> eb.merge(e.getType().toShortString() + " " + e.getDirection() + " " + anchor(e).subtract(made).toShortString(), 1, Integer::sum));
      Map<String, Integer> onlyA = new TreeMap<>(ea);
      eb.forEach((k, v) -> onlyA.merge(k, -v, Integer::sum));
      onlyA.values().removeIf(v -> v == 0);
      StringBuilder top = new StringBuilder();
      differ.entrySet().stream().sorted(java.util.Comparator.<Map.Entry<String, Integer>, Boolean>comparing(e -> e.getKey().startsWith("(old"))
         .thenComparing(Map.Entry.<String, Integer>comparingByValue().reversed())).limit(16)
         .forEach(e -> top.append("\n      ").append(e.getValue()).append(" x ").append(e.getKey()));
      boolean same = n == 0 && tiles[0] == tiles[1] && ea.equals(eb);
      String line = name + " turn " + turn + ": " + n + " blocks differ (" + mixed + " more only another stone of the mix, " + unturned
         + " the old way left unturned), block entities " + tiles[0]
         + " / " + tiles[1] + ", entities " + (ea.equals(eb) ? "alike " + ea.values().stream().mapToInt(Integer::intValue).sum()
         : ea.values().stream().mapToInt(Integer::intValue).sum() + " / " + eb.values().stream().mapToInt(Integer::intValue).sum() + ", unmatched (+old -NBT) "
         + onlyA) + (same ? ": PASSED" : ": FAILED") + top;
      Settlements2.LOGGER.info("Settlements 2 smoke: castle round trip {}", line);
      return line;
   }

   /**
    * Whether two blocks are only two stones of one mix: both what the palette lays for this laid block somewhere, the
    * rest of their state alike.
    */
   static boolean mix(Palette palette, Map<String, Set<Object>> mixes, ChunkWork.Block b, BlockState sa, BlockState sb) {
      if (b == null || b.material() == Material.AIR) {
         return false;
      }

      Set<Object> kinds = mixes.computeIfAbsent(b.material() + " " + b.shape() + " " + b.facing(), k -> {
         Set<Object> made = new HashSet<>();
         for (int i = 0; i < 400; i++) {
            BlockState v = palette.block(b.material(), b.shape(), b.facing(), i * 17, i * 5 % 61, i * 3);
            if (v != null) {
               made.add(v.getBlock());
               made.add(v);
            }
         }

         return made;
      });
      if (sa.getBlock() == sb.getBlock()) {
         // (A crop's growth, rolled by its place.)
         return kinds.contains(sa) && kinds.contains(sb);
      }

      if (!kinds.contains(sa.getBlock()) || !kinds.contains(sb.getBlock())) {
         return false;
      }

      BlockState as = sb.getBlock().defaultBlockState();
      for (Property<?> p : sa.getProperties()) {
         if (as.hasProperty(p)) {
            as = copy(as, sa, p);
         }
      }

      return as.equals(sb);
   }

   /** Where an entity is: a painting's or frame's block it hangs in, any other's own. */
   private static BlockPos anchor(Entity e) {
      return e instanceof net.minecraft.world.entity.decoration.HangingEntity h ? h.getPos() : e.blockPosition();
   }

   private static <T extends Comparable<T>> BlockState copy(BlockState to, BlockState from, Property<T> p) {
      return to.setValue(p, from.getValue(p));
   }
}
