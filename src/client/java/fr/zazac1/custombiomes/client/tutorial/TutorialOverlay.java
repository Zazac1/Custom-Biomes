package fr.zazac1.custombiomes.client.tutorial;

import java.util.Optional;
import java.util.function.Function;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.Component;

/** Passive overlay. Resolve the visible anchor again on every frame, after layout and scrolling. */
public final class TutorialOverlay {
    private static final int GAP = 4;
    private static final int PADDING = 6;
    private static final int GOLD = 0xFFFFCF61;

    public record Box(int x, int y, int width, int height) {
        public static Box of(AbstractWidget widget) {
            return new Box(widget.getX(), widget.getY(), widget.getWidth(), widget.getHeight());
        }

        public Optional<Box> intersect(Box clip) {
            int left = Math.max(x, clip.x), top = Math.max(y, clip.y);
            int right = Math.min(x + width, clip.x + clip.width);
            int bottom = Math.min(y + height, clip.y + clip.height);
            return right <= left || bottom <= top ? Optional.empty()
                    : Optional.of(new Box(left, top, right - left, bottom - top));
        }
    }

    public enum Result { INACTIVE, MISSING_TARGET, OUTLINE_ONLY, SHOWN }

    /** The host provides localized text, also usable for narration and the compact fallback. */
    public static Result draw(GuiGraphicsExtractor graphics, Font font, int width, int height,
                              TutorialFlow<?> flow, Function<String, Optional<Box>> anchors,
                              Function<String, Component> hints) {
        var current = flow.current();
        if (current.isEmpty()) return Result.INACTIVE;
        var step = current.get();
        var visible = anchors.apply(step.anchor()).flatMap(box -> box.intersect(new Box(0, 0, width, height)));
        if (visible.isEmpty()) return Result.MISSING_TARGET;
        Box target = visible.get();
        graphics.nextStratum();
        graphics.outline(target.x, target.y, target.width, target.height, GOLD);

        int panelWidth = Math.min(300, width - GAP * 2);
        int textWidth = panelWidth - PADDING * 2;
        if (textWidth < 32) return Result.OUTLINE_ONLY;
        var lines = font.split(hints.apply(step.id()), textWidth);
        if (lines.isEmpty()) return Result.OUTLINE_ONLY;
        int lineHeight = font.lineHeight + 2;
        int panelHeight = PADDING * 2 + lines.size() * lineHeight;
        var placement = place(target, width, height, panelWidth, panelHeight);
        if (placement.isEmpty()) return Result.OUTLINE_ONLY;
        Box panel = placement.get();
        graphics.fill(panel.x, panel.y, panel.x + panel.width, panel.y + panel.height, 0xF010161F);
        graphics.outline(panel.x, panel.y, panel.width, panel.height, 0xFF778BA4);
        int y = panel.y + PADDING;
        for (var line : lines) {
            graphics.text(font, line, panel.x + PADDING, y, 0xFFFFFFFF, false);
            y += lineHeight;
        }
        return Result.SHOWN;
    }

    static Optional<Box> place(Box target, int width, int height, int w, int h) {
        if (w <= 0 || h <= 0 || w > width - 2 * GAP || h > height - 2 * GAP) return Optional.empty();
        int x = Math.clamp(target.x + (target.width - w) / 2, GAP, width - GAP - w);
        int y = target.y + target.height + GAP;
        if (y + h > height - GAP) y = target.y - GAP - h;
        return y < GAP ? Optional.empty() : Optional.of(new Box(x, y, w, h));
    }

    private TutorialOverlay() {}
}
