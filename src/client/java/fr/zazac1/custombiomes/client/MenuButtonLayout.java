package fr.zazac1.custombiomes.client;

import java.util.List;
import java.util.function.Predicate;

/** Custom family order from bottom to top, matching the native Recipe/Loot entry buttons. */
public final class MenuButtonLayout {
    public static final int BUTTON_SIZE = 20;
    public static final int ICON_INSET = 2;
    public static final int ICON_SIZE = 16;
    private static final List<String> ORDER = List.of("customrecipe", "customloottables", "custombiomes", "customdimensions");

    public static int y(String modId, int screenHeight, boolean titleScreen, Predicate<String> installed) {
        int rank = ORDER.indexOf(modId);
        if (rank < 0) throw new IllegalArgumentException("Unknown Custom menu owner: " + modId);
        int occupied = 0;
        for (int i = 0; i < rank; i++) if (installed.test(ORDER.get(i))) occupied++;
        return screenHeight - (titleScreen ? 40 : 28) - 24 * occupied;
    }
    private MenuButtonLayout() {}
}
