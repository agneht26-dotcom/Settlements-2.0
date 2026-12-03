/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.city.village;

import com.settlements2.core.city.Site;
import com.settlements2.core.city.fabric.Fabric;
import com.settlements2.core.city.fabric.Lot;
import com.settlements2.core.watabou.geom.Point;
import com.settlements2.core.watabou.geom.Polygon;
import java.util.ArrayList;
import java.util.List;

/**
 * A planned village or hamlet (tiers V2 and V1, PLAN §4.1 and §6.1): its roads, its green or crossing square, its
 * lots (houses, farmsteads, the church, tavern, smithy, mill) and fields, and a palisade round some villages. Model
 * units round the site's centre, as cities are.
 */
public final class VillagePlan {
   public enum Form {
      /** Houses round a village green, roads leaving it. */
      GREEN,
      /** Houses both sides of one road through. */
      STREET,
      /** Houses along three or four roads meeting at a small square. */
      CROSSROADS,
      /** Hamlet: one to three farmsteads on a track. */
      FARMSTEADS,
      /** Hamlet: a row of houses along a road. */
      ROADSIDE_ROW,
      /** Hamlet: a chapel and a few houses where roads cross. */
      CHAPEL_HAMLET
   }

   public final Form form;
   public final boolean hamlet;
   public final Site site;
   public final long seed;
   /** Each road from the middle outwards. */
   public final List<List<Point>> roads = new ArrayList<>();
   /** The green or the square where roads meet, or null. */
   public Polygon green;
   /** The palisade round the houses, or null; and where roads pass through it. */
   public Polygon palisade;
   public final List<Point> palisadeGates = new ArrayList<>();
   public final Fabric fabric = Fabric.empty();

   VillagePlan(Form form, boolean hamlet, Site site, long seed) {
      this.form = form;
      this.hamlet = hamlet;
      this.site = site;
      this.seed = seed;
   }

   /**
    * The buildings the net shop and smokehouse (and the farmsteads, since 2026-10-31) took the place of
    * (VillagePlanner.smallWorks): still counted, so a village is not laid out again as too small for them (as a town's works outside the walls, Fabric.outsideWorks).
    */
   int waterTaken;

   /** Buildings: houses, farmsteads' barns and the landmarks. */
   public int buildings() {
      int n = this.waterTaken;
      for (Lot lot : this.fabric.lots) {
         n += (lot.footprint != null ? 1 : 0) + lot.sheds.size();
      }

      return n;
   }

   /** Lots with a dwelling or a landmark on them. */
   public int houses() {
      int n = 0;
      for (Lot lot : this.fabric.lots) {
         n += lot.footprint != null ? 1 : 0;
      }

      return n;
   }
}
