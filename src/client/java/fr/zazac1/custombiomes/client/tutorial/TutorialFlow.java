package fr.zazac1.custombiomes.client.tutorial;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * One client-thread session. The host supplies confirmed actions and owns persistence.
 * No global registration, game state, input handlers or automatic advancement.
 */
public final class TutorialFlow<A> {
    public record Step<A>(String id, String anchor, Predicate<? super A> accepts) {
        public Step {
            if (id == null || id.isBlank() || anchor == null || anchor.isBlank()) {
                throw new IllegalArgumentException("A step needs an id and an anchor");
            }
            Objects.requireNonNull(accepts);
        }
    }

    /** Stable identifiers only. A finished checkpoint refers to the last validated step. */
    public record Checkpoint(String flowId, int revision, String stepId, boolean finished) {}

    private final String id;
    private final int revision;
    private final List<Step<A>> steps;
    private int completed;

    public TutorialFlow(String id, int revision, List<Step<A>> steps) {
        if (id == null || id.isBlank() || revision < 1 || steps.isEmpty()) {
            throw new IllegalArgumentException("Expected a named, versioned, nonempty flow");
        }
        this.id = id;
        this.revision = revision;
        this.steps = List.copyOf(steps);
        var ids = new HashSet<String>();
        for (Step<A> step : this.steps) {
            if (!ids.add(step.id())) throw new IllegalArgumentException("Duplicate step: " + step.id());
        }
    }

    public int completed() { return completed; }
    public int total() { return steps.size(); }
    public boolean finished() { return completed == total(); }
    public Optional<Step<A>> current() {
        return finished() ? Optional.empty() : Optional.of(steps.get(completed));
    }

    /** Capture stepId at dispatch time, before any asynchronous work. */
    public boolean confirm(String stepId, A action) {
        if (finished() || action == null) return false;
        Step<A> step = steps.get(completed);
        if (!step.id().equals(stepId) || !step.accepts().test(action)) return false;
        completed++;
        return true;
    }

    public void restart() { completed = 0; }

    public Checkpoint checkpoint() {
        return new Checkpoint(id, revision, steps.get(Math.min(completed, total() - 1)).id(), finished());
    }

    /** Reject unknown or incompatible snapshots without changing the current session. */
    public boolean restore(Checkpoint saved) {
        if (saved == null || !id.equals(saved.flowId()) || revision != saved.revision()) return false;
        for (int i = 0; i < total(); i++) {
            if (!steps.get(i).id().equals(saved.stepId())) continue;
            if (saved.finished() && i != total() - 1) return false;
            completed = saved.finished() ? total() : i;
            return true;
        }
        return false;
    }
}
