package com.hyper.onestep.feature.tasks;

/**
 * Thread-safe registry for a fixed, positive number of zero-based workspace slots.
 * Task IDs and user IDs must be non-negative. Invalid slot counts, slot indices,
 * and IDs throw {@link IllegalArgumentException}.
 */
public final class WorkspaceTaskBindings {
    private final Binding[] slots;

    public WorkspaceTaskBindings(int slotCount) {
        if (slotCount <= 0) {
            throw new IllegalArgumentException("slotCount must be positive");
        }
        slots = new Binding[slotCount];
    }

    /**
     * Binds a task to a slot. An identical current binding returns the same object.
     * Each replacement creates a fresh object, including when a previous task returns.
     *
     * @throws IllegalStateException if the task is already bound to a different slot
     */
    public synchronized Binding bind(int slot, int taskId, int userId) {
        checkSlot(slot);
        Binding existing = find(taskId, userId);
        if (existing != null) {
            if (existing.slot != slot) {
                throw new IllegalStateException("Task is already bound to slot " + existing.slot);
            }
            return existing;
        }
        Binding binding = new Binding(slot, taskId, userId);
        slots[slot] = binding;
        return binding;
    }

    /** Returns the current binding, or null if the slot is empty. */
    public synchronized Binding get(int slot) {
        checkSlot(slot);
        return slots[slot];
    }

    /** Returns the current binding for a task and user, or null if it is absent. */
    public synchronized Binding find(int taskId, int userId) {
        if (taskId < 0 || userId < 0) {
            throw new IllegalArgumentException("taskId and userId must be non-negative");
        }
        for (Binding binding : slots) {
            if (binding != null && binding.taskId == taskId && binding.userId == userId) {
                return binding;
            }
        }
        return null;
    }

    /** Returns true only if the exact supplied object was current and removed. */
    public synchronized boolean remove(Binding expected) {
        if (expected == null || expected.slot >= slots.length || slots[expected.slot] != expected) {
            return false;
        }
        slots[expected.slot] = null;
        return true;
    }

    private void checkSlot(int slot) {
        if (slot < 0 || slot >= slots.length) {
            throw new IllegalArgumentException("Invalid workspace slot: " + slot);
        }
    }

    public static final class Binding {
        public final int slot;
        public final int taskId;
        public final int userId;

        private Binding(int slot, int taskId, int userId) {
            this.slot = slot;
            this.taskId = taskId;
            this.userId = userId;
        }
    }
}
