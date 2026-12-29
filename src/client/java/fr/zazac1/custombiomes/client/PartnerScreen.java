package fr.zazac1.custombiomes.client;

import java.net.URI;
import java.util.Optional;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Always reachable companion information; no guessed project URL or required companion installation. */
public final class PartnerScreen extends Screen {
    // Set only when Custom Dimensions has an official, verified Modrinth project page.
    private static final String MODRINTH_URL = "";
    private final Screen parent;
    private final boolean installed;

    public PartnerScreen(Screen parent, boolean installed) {
        super(Component.translatable("custombiomes.partner.title"));
        this.parent = parent; this.installed = installed;
    }
    static Optional<URI> modrinthUrl() {
        if (MODRINTH_URL.isBlank()) return Optional.empty();
        try {
            URI uri = URI.create(MODRINTH_URL);
            return "https".equals(uri.getScheme()) && "modrinth.com".equals(uri.getHost())
                    && uri.getUserInfo() == null && (uri.getPath().startsWith("/mod/") || uri.getPath().startsWith("/project/"))
                    ? Optional.of(uri) : Optional.empty();
        } catch (IllegalArgumentException error) { return Optional.empty(); }
    }
    @Override protected void init() {
        int panelWidth = Math.min(440, width - 24), x = (width - panelWidth) / 2;
        addRenderableOnly((graphics, mouseX, mouseY, delta) -> {
            graphics.centeredText(font, title, width / 2, 12, ScreenStyle.TEXT);
            ScreenStyle.panel(graphics, x, 34, panelWidth, height - 100);
        });
        var form = addRenderableWidget(new EditorFormList(minecraft, x + 3, 40, panelWidth - 6, height - 112));
        form.note(Component.translatable("custombiomes.partner.compatible"));
        form.note(Component.translatable("custombiomes.partner.recommended"));
        form.note(Component.translatable("custombiomes.partner.roles"));
        form.note(Component.translatable(installed ? "custombiomes.partner.unavailable" : "custombiomes.partner.absent"));
        form.note(Component.translatable("custombiomes.partner.independent"));
        var uri = modrinthUrl();
        Button download = addRenderableWidget(Button.builder(Component.translatable(uri.isPresent()
                        ? "custombiomes.partner.modrinth" : "custombiomes.partner.modrinth_pending"), button ->
                        uri.ifPresent(link -> ConfirmLinkScreen.confirmLinkNow(this, link)))
                .bounds(width / 2 - Math.min(140, (width - 24) / 2), height - 58, Math.min(280, width - 24), 20).build());
        download.active = uri.isPresent();
        if (uri.isEmpty()) download.setTooltip(Tooltip.create(Component.translatable("custombiomes.partner.url_pending")));
        addRenderableWidget(Button.builder(Component.translatable("custombiomes.button.back"), button -> onClose())
                .bounds(width / 2 - 55, height - 28, 110, 20).build());
    }
    @Override public void onClose() { minecraft.gui.setScreen(parent); }
}
