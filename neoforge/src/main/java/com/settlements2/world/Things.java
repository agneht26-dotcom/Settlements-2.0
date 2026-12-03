/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.world;

import com.settlements2.core.world.ChunkWork;
import com.settlements2.core.world.Showcase;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.PaintingVariantTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.decoration.Painting;
import net.minecraft.world.entity.decoration.PaintingVariant;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.armortrim.ArmorTrim;
import net.minecraft.world.item.armortrim.TrimMaterial;
import net.minecraft.world.item.armortrim.TrimMaterials;
import net.minecraft.world.item.armortrim.TrimPattern;
import net.minecraft.world.item.armortrim.TrimPatterns;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.phys.AABB;

/**
 * The entities of a chunk's decorations (M5, D-1 to D-3, the user's picks of 2026-10-15), set once its blocks stand:
 * paintings and item frames on the walls, armour stands on the floors. Each is checked against the blocks round it as
 * built (the wall behind solid, its own room clear), and left out where it does not fit.
 */
public final class Things {
   /** Set so far (the smoke run logs them): paintings, frames, stands. */
   public static final AtomicInteger PAINTINGS = new AtomicInteger();
   public static final AtomicInteger FRAMES = new AtomicInteger();
   public static final AtomicInteger STANDS = new AtomicInteger();

   private Things() {
   }

   /**
    * The height a boat at thing t is set at: down the column from a little over the plan's height to the first water
    * (its surface) or ice (its top); where the water is open to the sky and cold enough to freeze, the ice's top (the
    * freezing may come after this chunk's decoration). Anything else solid met first: the plan's height.
    */
   static double boatY(WorldGenLevel level, ChunkWork.Thing t) {
      for (int y = t.y() + 3; y >= t.y() - 16; y--) {
         BlockPos p = new BlockPos(t.x(), y, t.z());
         net.minecraft.world.level.block.state.BlockState state = level.getBlockState(p);
         if (state.is(net.minecraft.tags.BlockTags.ICE)) {
            return y + 1.0;
         }

         if (state.getFluidState().is(net.minecraft.tags.FluidTags.WATER) && state.getFluidState().isSource()) {
            if (level.getBlockState(p.above()).isAir() && level.getBiome(p).value().shouldFreeze(level, p)) {
               return y + 1.0;
            }

            return y + state.getFluidState().getHeight(level, p);
         }

         if (!state.isAir()) {
            break;
         }
      }

      return t.y();
   }

   static void place(WorldGenLevel level, ChunkWork.Thing t) {
      ServerLevel server = level.getLevel();
      BlockPos pos = new BlockPos(t.x(), t.y(), t.z());
      Direction face = switch (t.facing() & 3) {
         case 1 -> Direction.EAST;
         case 2 -> Direction.SOUTH;
         case 3 -> Direction.WEST;
         default -> Direction.NORTH;
      };
      switch (t.kind()) {
         case ChunkWork.Thing.PAINTING -> {
            // Any vanilla painting that fits the wall here (the user: "Any that fits the wall"), one by the plan's pick.
            List<Holder<PaintingVariant>> fits = new ArrayList<>();
            for (Holder<PaintingVariant> v : level.registryAccess().registryOrThrow(Registries.PAINTING_VARIANT).getTagOrEmpty(PaintingVariantTags.PLACEABLE)) {
               if (hangs(level, new Painting(server, pos, face, v))) {
                  fits.add(v);
               }
            }

            if (!fits.isEmpty()) {
               level.addFreshEntity(new Painting(server, pos, face, fits.get(Math.floorMod(t.item(), fits.size()))));
               PAINTINGS.incrementAndGet();
            }
         }
         case ChunkWork.Thing.FRAME -> {
            ItemFrame frame = new ItemFrame(server, pos, face);
            if (hangs(level, frame)) {
               // (Silent: no sound sent from the world's generation.)
               frame.setSilent(true);
               frame.setItem(goods(t.item()), false);
               frame.setSilent(false);
               level.addFreshEntity(frame);
               FRAMES.incrementAndGet();
            }
         }
         case ChunkWork.Thing.STAND -> {
            if (!level.getBlockState(pos).isAir() || !level.getBlockState(pos.above()).isAir()) {
               return;
            }

            ArmorStand stand = new ArmorStand(server, t.x() + 0.5, t.y(), t.z() + 0.5);
            float yaw = face.toYRot();
            stand.setYRot(yaw);
            stand.setYBodyRot(yaw);
            stand.setYHeadRot(yaw);
            stand.setSilent(true);
            int tier = Showcase.tier(t.item());
            stand.setItemSlot(EquipmentSlot.HEAD, new ItemStack(armour(Showcase.HELMET, tier)));
            stand.setItemSlot(EquipmentSlot.CHEST, new ItemStack(armour(Showcase.CHESTPLATE, tier)));
            stand.setItemSlot(EquipmentSlot.LEGS, new ItemStack(armour(Showcase.LEGGINGS, tier)));
            stand.setItemSlot(EquipmentSlot.FEET, new ItemStack(armour(Showcase.BOOTS, tier)));
            if (Showcase.kind(t.item()) == Showcase.ARMOUR_ARMED) {
               stand.setShowArms(true);
               stand.setItemSlot(EquipmentSlot.MAINHAND, goods(Showcase.item(Showcase.SWORD, tier)));
            }
            if (Showcase.trim(t.item()) > 0) {
               trim(level, stand, t.item());
            }

            stand.setSilent(false);
            level.addFreshEntity(stand);
            STANDS.incrementAndGet();
         }
         case ChunkWork.Thing.BOAT -> {
            // A rowing boat moored by a pier (PC-3): set over the water, it settles on it.
            // (The user's 1j.19, 2026-11-14: "the dock boats are floating ... if there is ice then the boat should spawn on
            // top of the ice": on the water's own surface here, never up on a deck, on top of the ice where it is frozen.)
            net.minecraft.world.entity.vehicle.Boat boat = new net.minecraft.world.entity.vehicle.Boat(server, t.x() + 0.5, boatY(level, t), t.z() + 0.5);
            boat.setVariant(net.minecraft.world.entity.vehicle.Boat.Type.SPRUCE);
            boat.setYRot(face.toYRot());
            level.addFreshEntity(boat);
         }
         case ChunkWork.Thing.ANIMAL -> {
            // A sheep or a cow on the common (OC-3), kept (it does not despawn), a sheep's wool by its number.
            // (A castle stable's horse, step F3: its coat by its place.)
            net.minecraft.world.entity.animal.Animal beast = t.item() == ChunkWork.Thing.COW ? net.minecraft.world.entity.EntityType.COW.create(server)
               : t.item() == ChunkWork.Thing.CHICKEN ? net.minecraft.world.entity.EntityType.CHICKEN.create(server)
               : ChunkWork.Thing.horse(t.item()) ? net.minecraft.world.entity.EntityType.HORSE.create(server)
               : t.item() == ChunkWork.Thing.CAT ? net.minecraft.world.entity.EntityType.CAT.create(server)
               : t.item() == ChunkWork.Thing.PIG ? net.minecraft.world.entity.EntityType.PIG.create(server)
               : net.minecraft.world.entity.EntityType.SHEEP.create(server);
            if (beast instanceof net.minecraft.world.entity.animal.horse.Horse horse) {
               if (t.item() == ChunkWork.Thing.HORSE) {
                  horse.setVariant(net.minecraft.world.entity.animal.horse.Variant.byId(Math.floorMod(t.x() * 7 + t.z() * 13, 7)));
               } else {
                  // (A prebuilt castle's stable horse, 0x.35: a knight's black in iron armour, the king's and the queen's
                  // white in gold, each saddled, tame (ready to ride) and named.)
                  boolean royal = t.item() != ChunkWork.Thing.HORSE_KNIGHT;
                  horse.setVariant(royal ? net.minecraft.world.entity.animal.horse.Variant.WHITE : net.minecraft.world.entity.animal.horse.Variant.BLACK);
                  horse.setTamed(true);
                  horse.equipSaddle(new ItemStack(Items.SADDLE), null);
                  horse.setBodyArmorItem(new ItemStack(royal ? Items.GOLDEN_HORSE_ARMOR : Items.IRON_HORSE_ARMOR));
                  horse.setCustomName(net.minecraft.network.chat.Component.literal(com.settlements2.core.world.StableHorses.name(t.item(), t.x(), t.z())));
               }
            }

            if (beast != null) {
               beast.moveTo(t.x() + 0.5, t.y(), t.z() + 0.5, face.toYRot(), 0.0F);
               if (ChunkWork.Thing.horse(t.item())) {
                  // (A horse is wider than a block: in a stall two wide it goes half a block over, clear of the partition.)
                  clearOf(level, beast);
               }
               if (beast instanceof net.minecraft.world.entity.animal.Sheep sheep) {
                  sheep.setColor(net.minecraft.world.item.DyeColor.byId(t.item() & 15));
               }

               beast.setPersistenceRequired();
               level.addFreshEntity(beast);
            }
         }
         default -> {
         }
      }
   }

   /**
    * An animal set clear of the blocks round it: where its box meets a block's shape (a horse beside a stall's partition),
    * moved half a block along x or z, or both, to the first place clear; left where it was when none is.
    */
   private static void clearOf(WorldGenLevel level, net.minecraft.world.entity.Entity e) {
      if (!meets(level, e.getBoundingBox())) {
         return;
      }

      double[][] tries = {{0.5, 0}, {-0.5, 0}, {0, 0.5}, {0, -0.5}, {0.5, 0.5}, {0.5, -0.5}, {-0.5, 0.5}, {-0.5, -0.5}};
      for (double[] d : tries) {
         if (!meets(level, e.getBoundingBox().move(d[0], 0.0, d[1]))) {
            e.setPos(e.getX() + d[0], e.getY(), e.getZ() + d[1]);
            return;
         }
      }
   }

   /** Whether the box meets any block's collision shape (read from the world being made). */
   private static boolean meets(WorldGenLevel level, AABB box) {
      AABB in = box.deflate(1.0E-4);
      for (BlockPos p : BlockPos.betweenClosed(BlockPos.containing(in.minX, in.minY, in.minZ), BlockPos.containing(in.maxX, in.maxY, in.maxZ))) {
         net.minecraft.world.phys.shapes.VoxelShape s = level.getBlockState(p).getCollisionShape(level, p);
         if (!s.isEmpty() && s.move(p.getX(), p.getY(), p.getZ()).toAabbs().stream().anyMatch(in::intersects)) {
            return true;
         }
      }

      return false;
   }

   /**
    * Whether a painting or frame fits where it is: its own blocks air, the blocks it hangs on with a full face toward it
    * (stricter than vanilla's survives, so no painting covers a window's pane), read from the world being made.
    */
   private static boolean hangs(WorldGenLevel level, HangingEntity e) {
      AABB box = e.getBoundingBox().deflate(1.0E-7);
      for (BlockPos p : BlockPos.betweenClosed(BlockPos.containing(box.minX, box.minY, box.minZ), BlockPos.containing(box.maxX, box.maxY, box.maxZ))) {
         if (!level.getBlockState(p).isAir()) {
            return false;
         }
      }

      Direction d = e.getDirection();
      AABB support = e.getBoundingBox().move(d.getStepX() * -0.5, 0.0, d.getStepZ() * -0.5).deflate(1.0E-7);
      for (BlockPos p : BlockPos.betweenClosed(BlockPos.containing(support.minX, support.minY, support.minZ),
         BlockPos.containing(support.maxX, support.maxY, support.maxZ))) {
         if (!level.getBlockState(p).isFaceSturdy(level, p, d)) {
            return false;
         }
      }

      return true;
   }

   /** A frame's goods (see Showcase): tools and weapons by tier (wood, stone, iron, gold, diamond), armour by tier. */
   static ItemStack goods(int item) {
      int tier = Showcase.tier(item);
      Item it = switch (Showcase.kind(item)) {
         case Showcase.SWORD -> tool(tier, Items.WOODEN_SWORD, Items.STONE_SWORD, Items.IRON_SWORD, Items.GOLDEN_SWORD, Items.DIAMOND_SWORD);
         case Showcase.AXE -> tool(tier, Items.WOODEN_AXE, Items.STONE_AXE, Items.IRON_AXE, Items.GOLDEN_AXE, Items.DIAMOND_AXE);
         case Showcase.PICKAXE -> tool(tier, Items.WOODEN_PICKAXE, Items.STONE_PICKAXE, Items.IRON_PICKAXE, Items.GOLDEN_PICKAXE, Items.DIAMOND_PICKAXE);
         case Showcase.SHOVEL -> tool(tier, Items.WOODEN_SHOVEL, Items.STONE_SHOVEL, Items.IRON_SHOVEL, Items.GOLDEN_SHOVEL, Items.DIAMOND_SHOVEL);
         case Showcase.HOE -> tool(tier, Items.WOODEN_HOE, Items.STONE_HOE, Items.IRON_HOE, Items.GOLDEN_HOE, Items.DIAMOND_HOE);
         case Showcase.HELMET, Showcase.CHESTPLATE, Showcase.LEGGINGS, Showcase.BOOTS -> armour(Showcase.kind(item), tier);
         case Showcase.BOW -> Items.BOW;
         case Showcase.CROSSBOW -> Items.CROSSBOW;
         case Showcase.SHIELD -> Items.SHIELD;
         case Showcase.SHEARS -> Items.SHEARS;
         case Showcase.FISHING_ROD -> Items.FISHING_ROD;
         case Showcase.SADDLE -> Items.SADDLE;
         case Showcase.LEAD -> Items.LEAD;
         case Showcase.EMERALD -> Items.EMERALD;
         case Showcase.DIAMOND_GEM -> Items.DIAMOND;
         case Showcase.AMETHYST -> Items.AMETHYST_SHARD;
         case Showcase.MAP -> Items.MAP;
         case Showcase.BOOK -> Items.ENCHANTED_BOOK;
         default -> Items.AIR;
      };
      return new ItemStack(it);
   }

   private static Item tool(int tier, Item wood, Item stone, Item iron, Item gold, Item diamond) {
      return switch (tier) {
         case Showcase.LEATHER -> wood;
         case Showcase.CHAIN -> stone;
         case Showcase.GOLD -> gold;
         case Showcase.DIAMOND -> diamond;
         default -> iron;
      };
   }

   /** The trims a stand's set may carry (Castles v2, picks PN-15), by `Showcase.pattern` and `Showcase.material`. */
   private static final List<net.minecraft.resources.ResourceKey<TrimPattern>> PATTERNS = List.of(TrimPatterns.SENTRY, TrimPatterns.WARD,
      TrimPatterns.COAST, TrimPatterns.DUNE, TrimPatterns.WILD, TrimPatterns.RIB, TrimPatterns.SNOUT, TrimPatterns.SPIRE, TrimPatterns.EYE,
      TrimPatterns.TIDE, TrimPatterns.VEX, TrimPatterns.SILENCE, TrimPatterns.WAYFINDER, TrimPatterns.RAISER, TrimPatterns.SHAPER,
      TrimPatterns.HOST, TrimPatterns.FLOW, TrimPatterns.BOLT);
   private static final List<net.minecraft.resources.ResourceKey<TrimMaterial>> MATERIALS = List.of(TrimMaterials.GOLD, TrimMaterials.IRON,
      TrimMaterials.COPPER, TrimMaterials.NETHERITE, TrimMaterials.REDSTONE, TrimMaterials.LAPIS, TrimMaterials.EMERALD, TrimMaterials.DIAMOND,
      TrimMaterials.AMETHYST, TrimMaterials.QUARTZ);

   /** Every armour piece on the stand trimmed as the item says. */
   private static void trim(WorldGenLevel level, ArmorStand stand, int item) {
      java.util.Optional<Holder.Reference<TrimPattern>> pattern = level.registryAccess().registryOrThrow(Registries.TRIM_PATTERN)
         .getHolder(PATTERNS.get(Showcase.pattern(item) % PATTERNS.size()));
      java.util.Optional<Holder.Reference<TrimMaterial>> material = level.registryAccess().registryOrThrow(Registries.TRIM_MATERIAL)
         .getHolder(MATERIALS.get(Showcase.material(item) % MATERIALS.size()));
      if (pattern.isEmpty() || material.isEmpty()) {
         return;
      }
      ArmorTrim trim = new ArmorTrim(material.get(), pattern.get());
      for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
         ItemStack piece = stand.getItemBySlot(slot);
         if (!piece.isEmpty()) {
            piece.set(DataComponents.TRIM, trim);
         }
      }
   }

   private static Item armour(int kind, int tier) {
      return switch (kind) {
         case Showcase.HELMET -> tool(tier, Items.LEATHER_HELMET, Items.CHAINMAIL_HELMET, Items.IRON_HELMET, Items.GOLDEN_HELMET, Items.DIAMOND_HELMET);
         case Showcase.CHESTPLATE -> tool(tier, Items.LEATHER_CHESTPLATE, Items.CHAINMAIL_CHESTPLATE, Items.IRON_CHESTPLATE, Items.GOLDEN_CHESTPLATE,
            Items.DIAMOND_CHESTPLATE);
         case Showcase.LEGGINGS -> tool(tier, Items.LEATHER_LEGGINGS, Items.CHAINMAIL_LEGGINGS, Items.IRON_LEGGINGS, Items.GOLDEN_LEGGINGS, Items.DIAMOND_LEGGINGS);
         default -> tool(tier, Items.LEATHER_BOOTS, Items.CHAINMAIL_BOOTS, Items.IRON_BOOTS, Items.GOLDEN_BOOTS, Items.DIAMOND_BOOTS);
      };
   }
}
