/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.city.fabric;

import com.settlements2.core.watabou.building.Patch;
import com.settlements2.core.watabou.geom.Point;
import com.settlements2.core.watabou.geom.Polygon;
import com.settlements2.core.watabou.wards.WardType;
import java.util.ArrayList;
import java.util.List;

/**
 * A plot of land (PLAN §7.9): its outline, the street side it opens onto, what it is used for, and the main
 * building standing on it (with any sheds behind). Open lots (courtyards, gardens, yards) have no footprint.
 */
public final class Lot {
   public enum Use {
      HOUSE,
      SHOP,
      WORKSHOP,
      WAREHOUSE,
      BARRACKS,
      /** A reserved public building: see landmark. */
      LANDMARK,
      /** Shared space inside a block. */
      COURTYARD,
      GARDEN,
      YARD,
      /** A plot with nothing on it yet. */
      VACANT,
      /** A churchyard. */
      CEMETERY,
      /** Ploughland (see crop). */
      FIELD,
      ORCHARD,
      PASTURE,
      VINEYARD,
      /** Woodland kept among the fields (the user's tenth list, item 2: trees sectioned off). */
      WOODLOT
   }

   public Polygon shape;
   /** The main building, or null. */
   public Polygon footprint;
   /** Back-houses, sheds and stalls. */
   public final List<Polygon> sheds = new ArrayList<>();
   /** The street side (null for lots inside a block). */
   public final Point frontA;
   public final Point frontB;
   public final Frontage front;
   public Use use;
   /** For LANDMARK lots: what stands there ("tavern", "church", ...). */
   public String landmark;
   public int storeys;
   /**
    * A house of a hamlet outside the walls (Countryside.hamlets, 1a.9): not one of the wards' buildings (Fabric.syncGeometry),
    * so the town is sized as before.
    */
   public boolean hamlet;
   /** For fields: what grows there. */
   public String crop;
   public final Patch patch;
   public final WardType ward;
   /** The block side it was walked along (null inside a block) and its place along that side (0, 1, 2...). */
   public Block.Side side;
   public int order;
   public Block block;

   public Lot(Polygon shape, Point frontA, Point frontB, Frontage front, Use use, Patch patch, WardType ward) {
      this.shape = shape;
      this.frontA = frontA;
      this.frontB = frontB;
      this.front = front;
      this.use = use;
      this.patch = patch;
      this.ward = ward;
   }

   public boolean open() {
      return this.footprint == null;
   }

   public double frontage() {
      return this.frontA == null ? 0.0 : Point.distance(this.frontA, this.frontB);
   }
}
