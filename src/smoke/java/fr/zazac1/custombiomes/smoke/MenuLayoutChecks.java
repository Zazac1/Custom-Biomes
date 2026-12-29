package fr.zazac1.custombiomes.smoke;

import fr.zazac1.custombiomes.client.MenuButtonLayout;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

/** Exhaustive layout contract checks, without launching Minecraft or faking installed mods. */
public final class MenuLayoutChecks {
    public static void main(String[] args) {
        List<String> expectedOrder = List.of("customrecipe", "customloottables", "custombiomes", "customdimensions");
        int cases = 0;
        for (int mask = 0; mask < 16; mask++) {
            var present = new HashSet<String>();
            for (int i = 0; i < expectedOrder.size(); i++) if ((mask & (1 << i)) != 0) present.add(expectedOrder.get(i));
            for (int height : new int[]{240, 270, 360, 480, 720}) for (boolean title : new boolean[]{true, false}) {
                List<Integer> positions = new ArrayList<>();
                for (String id : expectedOrder) if (present.contains(id)) {
                    int y = MenuButtonLayout.y(id, height, title, present::contains);
                    require(y >= 0 && y + 20 <= height, "Button outside native screen");
                    positions.add(y);
                }
                if (!positions.isEmpty()) require(positions.getFirst() == height - (title ? 40 : 28), "Lowest present mod left an empty slot");
                for (int i = 1; i < positions.size(); i++) require(positions.get(i - 1) - positions.get(i) == 24, "Wrong order, gap or overlap");
                cases++;
            }
        }
        require(MenuButtonLayout.BUTTON_SIZE == 20 && MenuButtonLayout.ICON_INSET == 2 && MenuButtonLayout.ICON_SIZE == 16, "Reference geometry changed");
        System.out.println("PASS menu layout: " + cases + " cases, 16 presence masks, title/pause, five logical heights; no native launch claimed");
    }
    private static void require(boolean valid, String message) { if (!valid) throw new AssertionError(message); }
}
