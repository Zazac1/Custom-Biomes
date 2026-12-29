package fr.zazac1.custombiomes.client.integration;

import fr.zazac1.custombiomes.CustomBiomesMod;
import fr.zazac1.custombiomes.client.HomeScreen;
import fr.zazac1.custombiomes.client.PartnerScreen;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/** Optional versioned bridge. The companion is never a mandatory class-loading dependency. */
public final class PartnerLink {
    private static Method cachedFactory;
    private static boolean inspected;
    public static boolean installed() { return FabricLoader.getInstance().isModLoaded("customdimensions"); }
    private static Method factory() throws ReflectiveOperationException {
        if (inspected) return cachedFactory;
        inspected = true;
        Class<?> api = Class.forName("fr.zazac1.customdimensions.client.integration.CustomDimensionsClientApiV1");
        Method version = api.getMethod("protocolVersion");
        if (!Modifier.isStatic(version.getModifiers()) || !Integer.valueOf(1).equals(version.invoke(null))) return null;
        Method factory = api.getMethod("createHome", Screen.class, Map.class);
        cachedFactory = Modifier.isStatic(factory.getModifiers()) && Screen.class.isAssignableFrom(factory.getReturnType()) ? factory : null;
        return cachedFactory;
    }
    public static boolean available() {
        if (!installed()) return false;
        try { return factory() != null; }
        catch (ReflectiveOperationException | LinkageError | RuntimeException error) { return false; }
    }
    public static boolean open(HomeScreen parent) {
        if (!installed()) return false;
        try {
            Method factory = factory();
            if (factory == null) return false;
            var target = parent.target().forLink(parent.targetLocked());
            Map<String, String> context = Map.of("version", "1", "target_kind", target.isGlobal() ? "global" : "world",
                    "save_path", target.savePath(), "display_name", target.name(), "target_locked", Boolean.toString(parent.targetLocked()));
            Screen next = (Screen) factory.invoke(null, parent, context);
            if (next == null) return false;
            Minecraft.getInstance().gui.setScreen(next);
            return true;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
            CustomBiomesMod.LOGGER.warn("Cannot open optional Custom Dimensions interface; keeping the caller and target", error);
            return false;
        }
    }
    public static void openOrExplain(HomeScreen parent) {
        if (available() && open(parent)) return;
        Minecraft.getInstance().gui.setScreen(new PartnerScreen(parent, installed()));
    }
    private PartnerLink() {}
}
