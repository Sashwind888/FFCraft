package sashwind.mc.mod.ffcraft.client;

import sashwind.mc.mod.ffcraft.client.player.Player;
import sashwind.mc.mod.ffcraft.compat.gui.GuiCanvas;

public class HudRender {
    public static void extract(GuiCanvas graphics) {
        Player.HUDrender(graphics);
    }
}
