package fr.zazac1.custombiomes.client.tutorial;

import com.google.gson.Gson;
import fr.zazac1.custombiomes.client.tutorial.TutorialFlow.Checkpoint;
import fr.zazac1.custombiomes.client.tutorial.TutorialFlow.Step;
import fr.zazac1.custombiomes.client.tutorial.TutorialOverlay.Box;
import java.util.ArrayList;
import java.util.List;

public final class TutorialToolChecks {
    private record Signal(String source, boolean succeeded) {}

    public static void main(String[] args) {
        var a = new Step<Signal>("one", "left", s -> s.succeeded && s.source.equals("A"));
        var b = new Step<Signal>("two", "right", s -> s.succeeded && s.source.equals("B"));
        var definition = new ArrayList<>(List.of(a, b));
        var flow = new TutorialFlow<>("fixture", 1, definition);
        definition.clear();
        require(flow.total() == 2 && flow.completed() == 0, "Mutable definition leaked");
        invalid(() -> new TutorialFlow<>("empty", 1, List.of()));
        invalid(() -> new TutorialFlow<>("duplicate", 1, List.of(a, a)));
        invalid(() -> new Step<Signal>("x", " ", s -> true));

        Signal okA = new Signal("A", true), okB = new Signal("B", true);
        require(!flow.confirm("one", okB) && !flow.confirm("one", new Signal("A", false))
                && !flow.confirm("two", okB) && !flow.confirm("one", null), "Unexpected advancement");
        require(flow.confirm("one", okA) && flow.completed() == 1, "First action lost");
        require(!flow.confirm("one", okB), "Late event advanced next step");
        var json = new Gson();
        var saved = json.fromJson(json.toJson(flow.checkpoint()), Checkpoint.class);
        var resumed = new TutorialFlow<>("fixture", 1, List.of(a, b));
        require(resumed.restore(saved) && resumed.current().orElseThrow().anchor().equals("right"), "Resume failed");
        for (var bad : List.of(new Checkpoint("other", 1, "one", false),
                new Checkpoint("fixture", 2, "one", false), new Checkpoint("fixture", 1, "missing", false),
                new Checkpoint("fixture", 1, "one", true))) {
            require(!resumed.restore(bad) && resumed.checkpoint().equals(saved), "Incompatible progress accepted");
        }
        require(resumed.confirm("two", okB) && resumed.finished() && !resumed.confirm("two", okB), "Completion failed");
        require(flow.restore(resumed.checkpoint()) && flow.current().isEmpty(), "Completion lost on restore");
        flow.restart();
        require(flow.current().orElseThrow().equals(a), "Restart failed");

        Box viewport = new Box(0, 0, 320, 240);
        require(new Box(-10, -5, 20, 20).intersect(viewport).orElseThrow().equals(new Box(0, 0, 10, 15)),
                "Partial target not clipped");
        require(new Box(320, 20, 10, 10).intersect(viewport).isEmpty(), "Invisible target");
        require(TutorialOverlay.place(viewport, 320, 240, 200, 36).isEmpty(), "No room for hint");
        int cases = 0;
        for (int w : new int[]{320, 640, 960}) for (int h : new int[]{240, 360, 540}) {
            for (int x : new int[]{0, w / 2, w - 20}) for (int y : new int[]{0, h / 2, h - 20}) {
                Box target = new Box(x, y, 20, 20);
                var hint = TutorialOverlay.place(target, w, h, 300, 58).orElseThrow();
                require(hint.intersect(target).isEmpty()
                        && hint.intersect(new Box(0, 0, w, h)).orElseThrow().equals(hint), "Hint overlaps or escapes");
                cases++;
            }
        }
        System.out.println("PASS: synthetic actions, checkpoints, replay, clipping and " + cases + " placements");
    }

    private static void invalid(Runnable task) {
        try { task.run(); } catch (IllegalArgumentException expected) { return; }
        throw new AssertionError("Invalid definition accepted");
    }

    private static void require(boolean valid, String message) { if (!valid) throw new AssertionError(message); }
    private TutorialToolChecks() {}
}
