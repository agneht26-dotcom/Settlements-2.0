/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.PillagerKinds;
import com.settlements2.core.city.archetype.Tier;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Gemini's merged templates against what the pillagers' sites ask for (merged 2026-11-04): a building with no template,
 * or one bigger than the lot PillagerKinds cuts for it, would leave its lot empty without a word.
 */
class PillagerTemplatesTest {
   private static List<PillagerKinds.Want> asked() {
      List<PillagerKinds.Want> all = new ArrayList<>();
      for (Tier tier : Tier.values()) {
         all.addAll(PillagerKinds.wants(tier));
         if (PillagerKinds.centre(tier) != null) {
            all.add(PillagerKinds.centre(tier));
         }
      }

      all.addAll(PillagerKinds.CITADEL_FORT_INSIDE);
      // (The citadel fort's keep.)
      all.add(new PillagerKinds.Want(PillagerKinds.WARLORDS_FORT, true, 1));
      return all;
   }

   @Test
   void everyAskedBuildingHasATemplateThatFitsItsLot() {
      for (PillagerKinds.Want w : asked()) {
         String kind = PillagerKinds.landmark(w);
         for (Style.Climate climate : Style.Climate.values()) {
            List<Prebuilt.Entry> forms = Prebuilt.ALL.stream().filter(e -> e.kind().equals(kind) && e.climate() == climate).toList();
            assertFalse(forms.isEmpty(), kind + " has no " + climate + " template");
            for (Prebuilt.Entry e : forms) {
               // (All face north as merged: across is x, deep is z.)
               assertTrue(e.front() == 0, e.id() + " faces north");
               assertTrue(e.sx() <= w.kind().front(w.large()) && e.sz() <= w.kind().depth(w.large()),
                  e.id() + " is " + e.sx() + " x " + e.sz() + ", its lot " + w.kind().front(w.large()) + " x " + w.kind().depth(w.large()));
            }
         }
      }
   }

   @Test
   void geminisTemplatesKeepToTheirOwnKinds() {
      // (Gemini's manifests name some kinds as ours, "tavern", "barracks": a pirate tavern must never stand in for a town's.)
      for (Prebuilt.Entry e : Prebuilt.ALL) {
         String id = e.id().substring(e.id().indexOf(':') + 1);
         if (id.startsWith("pirate_")) {
            assertTrue(e.kind().startsWith("pirate_"), e.id() + " is of kind " + e.kind());
         }

         if (id.startsWith("pillager_")) {
            assertTrue(e.kind().startsWith("pillager_"), e.id() + " is of kind " + e.kind());
         }
      }
   }
}
