package fr.zazac1.custombiomes.client.tutorial;

import com.mojang.blaze3d.platform.InputConstants;
import fr.zazac1.custombiomes.client.tutorial.TutorialFlow.Step;
import fr.zazac1.custombiomes.client.tutorial.TutorialOverlay.Box;
import fr.zazac1.custombiomes.client.tutorial.TutorialOverlay.Result;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

/** Synthetic scene in the smoke mod only. No project, world, settings or filesystem access. */
public final class TutorialFixture extends Screen {
    private final TutorialFlow<String> flow = new TutorialFlow<>("test", 1, List.of(
            new Step<>("first", "a", "A"::equals), new Step<>("second", "b", "B"::equals)));
    private Result rendered;
    private Button a;
    private Button b;

    public TutorialFixture() { super(Component.literal("A / B")); }

    @Override protected void init() {
        a = fixtureButton("A", 8, 8);
        b = fixtureButton("B", width - 68, height - 28);
        addRenderableOnly((g, mx, my, delta) -> rendered = TutorialOverlay.draw(g, font, width, height, flow,
                anchor -> Optional.of(Box.of(anchor.equals("a") ? a : b)),
                id -> Component.literal(id.equals("first") ? "1 / 2   A" : "2 / 2   B")));
    }

    private Button fixtureButton(String value, int x, int y) {
        return addRenderableWidget(Button.builder(Component.literal(value),
                button -> flow.current().ifPresent(step -> flow.confirm(step.id(), value)))
                .bounds(x, y, 60, 20).build());
    }

    public void checkFirst() {
        if (rendered != Result.SHOWN || flow.completed() != 0) throw new AssertionError("Missing initial overlay");
    }

    public Screen advance() {
        b.onPress(new KeyEvent(InputConstants.KEY_RETURN, 0, 0));
        checkFirst();
        a.onPress(new KeyEvent(InputConstants.KEY_RETURN, 0, 0));
        rendered = null;
        return this;
    }

    public void checkSecond() {
        if (rendered != Result.SHOWN || flow.completed() != 1) throw new AssertionError("Overlay did not advance");
    }

    public Screen complete() {
        b.onPress(new KeyEvent(InputConstants.KEY_RETURN, 0, 0));
        return this;
    }

    public void checkDone() {
        if (rendered != Result.INACTIVE || !flow.finished()) throw new AssertionError("Overlay still active");
    }
}
