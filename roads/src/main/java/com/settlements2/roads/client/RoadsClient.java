/*
 * Settlements 2.0: Roads - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.roads.client;

import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

/** The Roads mod's client side (only loaded on a client): its settings on the mods list's Config button (1h.10). */
public final class RoadsClient {
   private RoadsClient() {
   }

   public static void init(ModContainer container) {
      container.registerExtensionPoint(IConfigScreenFactory.class, (IConfigScreenFactory)(mod, parent) -> new ConfigurationScreen(mod, parent));
   }
}
