/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.client;

import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

/** The mod's client side: its screen from the mods list (only loaded on a client). */
public final class S2Client {
   private S2Client() {
   }

   public static void init(ModContainer container) {
      container.registerExtensionPoint(IConfigScreenFactory.class, (IConfigScreenFactory)(mod, parent) -> new S2Screen(mod, parent));
   }
}
