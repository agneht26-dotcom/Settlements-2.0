/* Settlements 2 - licensed under the GNU General Public License v3.0. */
package com.settlements2.world;

import com.settlements2.core.world.Material;
import com.settlements2.core.world.Style;
import com.settlements2.core.world.LandmarkMaterials;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.AnvilBlock;
import net.minecraft.world.level.block.state.BlockState;

/** Landmark roles resolve through the supplied mod's Palette; no independent biome block lists. */
public final class SacredPalette {
   private SacredPalette(){}

   /** Append-only identities retain their role, but use the mod's native material and shape rules. */
   public static Material nativeMaterial(Material material,int facing) {
      return switch(material) {
         case SACRED_ASHLAR -> Material.HOUSE_WALL_RICH;
         case SACRED_RUBBLE -> Material.HOUSE_WALL;
         case SACRED_PATCH -> Material.HOUSE_WALL_POOR;
         case SACRED_DRESSED -> Material.PAVING;
         case SACRED_QUOIN -> Material.WALL_DARK;
         case SACRED_CARVED -> Material.MARKER_LANDMARK;
         case SACRED_YARD_WALL -> Material.BRIDGE_RAIL;
         case SACRED_ROOF_PATCH -> Material.ROOF_DARK;
         case SACRED_INLAY -> facing==0?Material.PAVING:Material.WALKWAY;
         case SACRED_GLASS -> Material.WINDOW;
         case SACRED_CHAIN -> Material.TIMBER_RAIL;
         case SACRED_CANDLE -> Material.LANTERN;
         case SACRED_WATER -> Material.WATER;
         case SACRED_STATION -> Material.WORKSTATION;
         default -> material;
      };
   }

   /** The old tile flag no longer chooses bricks; legal ROOF facing stays in its low two bits. */
   public static int nativeFacing(Material material,int facing) {
      return LandmarkMaterials.trim(material,facing)!=0 || material==Material.ROOF && facing>=0?facing&3:facing;
   }

   public static Material nativeMaterial(Material material,int facing,Style.Climate climate) {
      return nativeMaterial(material,Material.Shape.FULL,facing,climate);
   }

   public static Material nativeMaterial(Material material,Material.Shape shape,int facing,Style.Climate climate) {
      int trim=LandmarkMaterials.trim(material,facing);
      if(trim!=0) return trim==LandmarkMaterials.TRIM_STONE?Material.PAVING:trim==LandmarkMaterials.TRIM_SPRUCE?Material.STAIR_WOOD:Material.ROOF_DARK;
      return switch(material) {
         case SACRED_ROOF_PATCH -> LandmarkMaterials.roof(climate);
         case SACRED_ASHLAR -> shape==Material.Shape.FULL?
            (climate==Style.Climate.COLD?Material.HOUSE_WALL:Material.HOUSE_WALL_RICH):
            (climate==Style.Climate.HOT?Material.ROOF:climate==Style.Climate.COLD?Material.CHIMNEY:Material.PAVING);
         case SACRED_QUOIN,SACRED_DRESSED -> climate==Style.Climate.HOT?Material.ROOF:Material.PAVING;
         case SACRED_CARVED -> climate==Style.Climate.HOT?Material.ROOF:Material.MARKER_LANDMARK;
         default -> nativeMaterial(material,facing);
      };
   }

   /** Legacy FULL-only hook. Shape-aware integration must call the overload below. */
   public static BlockState special(Palette palette,Material material,int facing) {
      if(LandmarkMaterials.trim(material,facing)!=0) return trimState(material,Material.Shape.FULL,facing,0,0,0);
      if(anvil(material,facing)) return anvilState(facing);
      Material nativeRole=nativeMaterial(material,facing);
      return nativeRole==material?null:palette.block(nativeRole,Material.Shape.FULL,nativeFacing(material,facing),0,0,0);
   }

   public static BlockState special(Palette palette,Style.Climate climate,Material material,Material.Shape shape,int facing,int x,int y,int z) {
      if(LandmarkMaterials.trim(material,facing)!=0) return trimState(material,shape,facing,x,y,z);
      if(anvil(material,facing)) return anvilState(facing);
      // Barrel front is an explicit orientation contract; its block still comes from native Palette.
      if(material==Material.BARREL && facing>=0 && (facing&Material.BARREL_FRONT)!=0) {
         Direction direction=switch(facing&3){case 1->Direction.EAST;case 2->Direction.SOUTH;case 3->Direction.WEST;default->Direction.NORTH;};
         return palette.block(material,shape,0,x,y,z).setValue(BarrelBlock.FACING,direction);
      }
      Material nativeRole=nativeMaterial(material,shape,facing,climate);int nativeWay=nativeFacing(material,facing);
      if(material==Material.SACRED_YARD_WALL)
         return Palette.of(LandmarkMaterials.style(new Style(climate,0))).block(nativeRole,shape,nativeWay,x,y,z);
      return nativeRole==material && nativeWay==facing?null:palette.block(nativeRole,shape,nativeWay,x,y,z);
   }

   public static BlockState block(Palette palette,Style.Climate climate,Material material,Material.Shape shape,int facing,int x,int y,int z) {
      BlockState state=special(palette,climate,material,shape,facing,x,y,z);
      return state!=null?state:palette.block(material,shape,facing,x,y,z);
   }

   private static BlockState trimState(Material material,Material.Shape shape,int facing,int x,int y,int z) {
      // This explicit smithy trim exception still delegates block/shape rules to unmodified Palette.
      var style=new Style(Style.Climate.TEMPERATE,0);
      return Palette.of(style).block(nativeMaterial(material,shape,facing,style.climate()),shape,facing&3,x,y,z);
   }

   /** Reserved code on an existing appended role; vanilla WORKSTATION indices remain untouched. */
   public static boolean anvil(Material material,int facing) {
      return material==Material.SACRED_STATION && facing>=16 && facing%16==13;
   }

   private static BlockState anvilState(int facing) {
      Direction way=switch(facing/16-1){case 1->Direction.EAST;case 2->Direction.SOUTH;case 3->Direction.WEST;default->Direction.NORTH;};
      return Blocks.ANVIL.defaultBlockState().setValue(AnvilBlock.FACING,way);
   }
}
