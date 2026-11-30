package com.hyper.onestep.feature.tasks;

import java.util.Objects;

/** Commits the resting bounds of two enrolled tasks after the visual transition. */
public final class WorkspaceTaskSwap<Token> {
    public record Bounds(int left, int top, int right, int bottom) {
        public Bounds {
            if (right <= left || bottom <= top) {
                throw new IllegalArgumentException("Task bounds must be nonempty");
            }
        }
    }

    public interface Transaction<Token> {
        /** Applies both placements as one window transaction. */
        void apply(Token first, Bounds firstBounds, Token second, Bounds secondBounds)
                throws ReflectiveOperationException;
    }

    private final WorkspaceTaskBindings bindings;
    private final Object[] tokens;
    private final Transaction<Token> transaction;
    private Change pending;

    public WorkspaceTaskSwap(int slotCount, Transaction<Token> transaction) {
        bindings = new WorkspaceTaskBindings(slotCount);
        tokens = new Object[slotCount];
        this.transaction = Objects.requireNonNull(transaction);
    }

    public synchronized WorkspaceTaskBindings.Binding enroll(
            int slot, int taskId, int userId, Token token) {
        Objects.requireNonNull(token);
        WorkspaceTaskBindings.Binding existing = bindings.get(slot);
        if (existing != null && existing.taskId == taskId && existing.userId == userId
                && !token.equals(tokens[slot])) {
            bindings.remove(existing);
        }
        WorkspaceTaskBindings.Binding binding = bindings.bind(slot, taskId, userId);
        tokens[slot] = token;
        return binding;
    }

    public synchronized boolean relinquish(WorkspaceTaskBindings.Binding expected) {
        if (!bindings.remove(expected)) {
            return false;
        }
        tokens[expected.slot] = null;
        return true;
    }

    /** Replaces any pending swap. The returned handle may be settled once. */
    public synchronized Change prepare(WorkspaceTaskBindings.Binding first, Bounds firstBounds,
                                       WorkspaceTaskBindings.Binding second, Bounds secondBounds) {
        if (first.slot == second.slot || !isCurrent(first) || !isCurrent(second)
                || token(first.slot).equals(token(second.slot))) {
            return null;
        }
        pending = new Change(first, Objects.requireNonNull(firstBounds),
                second, Objects.requireNonNull(secondBounds));
        return pending;
    }

    public synchronized void cancel(Change expected) {
        if (pending == expected) {
            pending = null;
        }
    }

    /** Fails if the swap was superseded or either task stopped owning its slot. */
    public synchronized boolean commit(Change expected) throws ReflectiveOperationException {
        if (expected == null || pending != expected) {
            return false;
        }
        pending = null;
        if (!isCurrent(expected.first) || !isCurrent(expected.second)) {
            return false;
        }
        transaction.apply(token(expected.first.slot), expected.firstBounds,
                token(expected.second.slot), expected.secondBounds);
        return true;
    }

    public static final class Change {
        private final WorkspaceTaskBindings.Binding first;
        private final Bounds firstBounds;
        private final WorkspaceTaskBindings.Binding second;
        private final Bounds secondBounds;

        private Change(WorkspaceTaskBindings.Binding first, Bounds firstBounds,
                       WorkspaceTaskBindings.Binding second, Bounds secondBounds) {
            this.first = first;
            this.firstBounds = firstBounds;
            this.second = second;
            this.secondBounds = secondBounds;
        }
    }

    private boolean isCurrent(WorkspaceTaskBindings.Binding expected) {
        return bindings.find(expected.taskId, expected.userId) == expected;
    }

    @SuppressWarnings("unchecked")
    private Token token(int slot) {
        return (Token) tokens[slot];
    }
}
