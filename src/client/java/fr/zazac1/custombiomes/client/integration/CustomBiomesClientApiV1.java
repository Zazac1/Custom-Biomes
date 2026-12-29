package fr.zazac1.custombiomes.client.integration;

import fr.zazac1.custombiomes.client.EditorTarget;
import fr.zazac1.custombiomes.client.HomeScreen;
import java.nio.file.Path;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/** Optional client contract with Custom Dimensions; only JDK and Minecraft types cross the boundary. */
public final class CustomBiomesClientApiV1 {
    public static int protocolVersion() { return 1; }

    /** Constructs an editor without changing the displayed screen or persisting target preferences. */
    public static Screen createHome(Screen parent, Map<String, String> context) {
        if (!Minecraft.getInstance().isSameThread()) throw new IllegalStateException("Client thread required");
        context = Map.copyOf(context);
        if (!"1".equals(context.get("version"))) throw new IllegalArgumentException("Unsupported context version");
        String kind = context.get("target_kind"), path = context.get("save_path"), name = context.get("display_name");
        String lock = context.get("target_locked");
        if (!("true".equals(lock) || "false".equals(lock))) throw new IllegalArgumentException("Invalid lock flag");
        EditorTarget target;
        if ("global".equals(kind) && "".equals(path) && "".equals(name)) target = EditorTarget.GLOBAL;
        else if ("world".equals(kind) && path != null && !path.isBlank() && name != null) {
            Path save = Path.of(path);
            if (!save.isAbsolute()) throw new IllegalArgumentException("Save path must be absolute");
            target = EditorTarget.world(save, name);
        } else throw new IllegalArgumentException("Invalid target context");
        return HomeScreen.fromPartner(parent, target, Boolean.parseBoolean(lock));
    }
    private CustomBiomesClientApiV1() {}
}
