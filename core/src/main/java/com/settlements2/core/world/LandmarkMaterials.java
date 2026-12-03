/* Settlements 2 - licensed under the GNU General Public License v3.0. */
package com.settlements2.core.world;

/** Author's three landmark palettes, applied at emission after geometry/access repair. */
public final class LandmarkMaterials {
   private LandmarkMaterials() { }

   /** Explicit author-selected smithy trim, on an existing appended role only.
    * High bits select the trim; low two bits retain the legal stair orientation. */
   public static final int TRIM_STONE=0x100,TRIM_SPRUCE=0x200,TRIM_DEEPSLATE=0x300;
   public static int trim(Material material,int facing) {
      if(material!=Material.SACRED_DRESSED || facing<0) return 0;
      int code=facing&~3;
      return code==TRIM_STONE || code==TRIM_SPRUCE || code==TRIM_DEEPSLATE?code:0;
   }

   public static boolean canTrim(Material material) {
      return switch(material) {
         case ROOF,ROOF_DARK,SACRED_ROOF_PATCH,HOUSE_WALL,HOUSE_WALL_RICH,HOUSE_WALL_POOR,HOUSE_UPPER,HOUSE_UPPER_RICH,
              HOUSE_POST,HOUSE_POST_RICH,HOUSE_FLOOR,BEAM,PAVING,WALL_DARK,SACRED_ASHLAR,SACRED_RUBBLE,SACRED_PATCH,SACRED_DRESSED,SACRED_QUOIN -> true;
         default -> false;
      };
   }

   /** Old stone0/1/2 review names are compatibility aliases, not three landmark colour schemes. */
   public static Style style(Style supplied) {
      return new Style(supplied.climate(),supplied.climate()==Style.Climate.COLD?1:0);
   }

   public static Material roof(Style.Climate climate) {
      return switch(climate) {case TEMPERATE->Material.STAIR_WOOD;case COLD->Material.ROOF_DARK;case HOT->Material.ROOF;};
   }

   public static ChunkWork.Block block(ChunkWork.Block b,Style supplied,int ground) {
      var climate=supplied.climate();boolean cold=climate==Style.Climate.COLD,hot=climate==Style.Climate.HOT;
      Material material=switch(b.material()) {
         // Keep a roof semantic identity: using STAIR_WOOD here would label spruce
         // roof slopes as circulation flights to downstream consumers.
         case ROOF,ROOF_DARK,SACRED_ROOF_PATCH -> Material.SACRED_ROOF_PATCH;
         case HOUSE_WALL,HOUSE_WALL_RICH,HOUSE_WALL_POOR,SACRED_ASHLAR,SACRED_RUBBLE,SACRED_PATCH ->
            Material.SACRED_ASHLAR;
         case HOUSE_UPPER,HOUSE_UPPER_RICH -> cold?Material.SACRED_ASHLAR:Material.HOUSE_UPPER_RICH;
         case WALL_DARK -> Material.SACRED_QUOIN;
         case BRIDGE_RAIL -> Material.SACRED_YARD_WALL;
         // Ground paving and functional furniture keep their ordinary native roles.
         case PAVING,STEP -> hot && b.y()>ground?Material.SACRED_DRESSED:b.material();
         default -> b.material();
      };
      int facing=b.facing();
      if(b.material()==Material.ROOF && facing>=0) facing&=3;
      return new ChunkWork.Block(b.x(),b.y(),b.z(),material,b.shape(),facing);
   }
}
