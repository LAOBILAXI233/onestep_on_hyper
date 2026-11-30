package com.hyper.onestep.feature.tasks;

import com.hyper.onestep.feature.tasks.WorkspaceTaskBindings.Binding;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class WorkspaceTaskBindingsTest {
    @Test
    public void identicalBindReturnsCurrentBinding() {
        WorkspaceTaskBindings bindings = new WorkspaceTaskBindings(2);
        assertNull(bindings.get(1));
        assertNull(bindings.find(0, 0));

        Binding binding = bindings.bind(1, 0, 0);

        assertEquals(1, binding.slot);
        assertEquals(0, binding.taskId);
        assertEquals(0, binding.userId);
        assertSame(binding, bindings.bind(1, 0, 0));
        assertSame(binding, bindings.get(1));
        assertSame(binding, bindings.find(0, 0));
    }

    @Test
    public void taskIdCanBeBoundSeparatelyForEachUser() {
        WorkspaceTaskBindings bindings = new WorkspaceTaskBindings(2);
        Binding owner = bindings.bind(0, 42, 0);
        Binding profile = bindings.bind(1, 42, 10);

        assertSame(owner, bindings.find(42, 0));
        assertSame(profile, bindings.find(42, 10));
        assertNull(bindings.find(42, 11));
    }

    @Test
    public void duplicateTaskInAnotherSlotLeavesBothBindingsIntact() {
        WorkspaceTaskBindings bindings = new WorkspaceTaskBindings(2);
        Binding first = bindings.bind(0, 42, 0);
        Binding second = bindings.bind(1, 43, 0);

        assertThrows(IllegalStateException.class, () -> bindings.bind(1, 42, 0));

        assertSame(first, bindings.get(0));
        assertSame(second, bindings.get(1));
        assertSame(first, bindings.find(42, 0));
        assertSame(second, bindings.find(43, 0));
    }

    @Test
    public void replacedBindingCannotRemoveTaskEvenAfterItReturnsToTheSameSlot() {
        WorkspaceTaskBindings bindings = new WorkspaceTaskBindings(1);
        Binding first = bindings.bind(0, 42, 0);
        Binding second = bindings.bind(0, 43, 0);
        assertNull(bindings.find(42, 0));
        assertSame(second, bindings.find(43, 0));
        assertFalse(bindings.remove(first));
        assertSame(second, bindings.get(0));

        Binding returned = bindings.bind(0, 42, 0);

        assertNotSame(first, returned);
        assertFalse(bindings.remove(first));
        assertFalse(bindings.remove(second));
        assertSame(returned, bindings.find(42, 0));
        assertNull(bindings.find(43, 0));
    }

    @Test
    public void removalClearsBothLookupsAndAllowsRebinding() {
        WorkspaceTaskBindings bindings = new WorkspaceTaskBindings(2);
        Binding original = bindings.bind(0, 42, 0);

        assertTrue(bindings.remove(original));
        assertFalse(bindings.remove(original));
        assertNull(bindings.get(0));
        assertNull(bindings.find(42, 0));

        Binding rebound = bindings.bind(0, 42, 0);
        assertNotSame(original, rebound);
        assertFalse(bindings.remove(original));
        assertTrue(bindings.remove(rebound));
        assertSame(bindings.bind(1, 42, 0), bindings.find(42, 0));
    }

    @Test
    public void nullAndForeignBindingsDoNotRemoveCurrentBinding() {
        WorkspaceTaskBindings bindings = new WorkspaceTaskBindings(1);
        WorkspaceTaskBindings other = new WorkspaceTaskBindings(2);
        Binding local = bindings.bind(0, 42, 0);
        Binding foreign = other.bind(0, 42, 0);
        Binding foreignOutsideRange = other.bind(1, 43, 0);

        assertFalse(bindings.remove(null));
        assertFalse(bindings.remove(foreign));
        assertFalse(bindings.remove(foreignOutsideRange));
        assertSame(local, bindings.get(0));
    }

    @Test
    public void rejectsInvalidCountsSlotsAndIds() {
        assertThrows(IllegalArgumentException.class, () -> new WorkspaceTaskBindings(0));
        assertThrows(IllegalArgumentException.class, () -> new WorkspaceTaskBindings(-1));
        WorkspaceTaskBindings bindings = new WorkspaceTaskBindings(1);
        Binding binding = bindings.bind(0, 42, 0);

        assertThrows(IllegalArgumentException.class, () -> bindings.get(-1));
        assertThrows(IllegalArgumentException.class, () -> bindings.get(1));
        assertThrows(IllegalArgumentException.class, () -> bindings.bind(-1, 42, 0));
        assertThrows(IllegalArgumentException.class, () -> bindings.bind(1, 42, 0));
        assertThrows(IllegalArgumentException.class, () -> bindings.bind(0, -1, 0));
        assertThrows(IllegalArgumentException.class, () -> bindings.bind(0, 42, -1));
        assertThrows(IllegalArgumentException.class, () -> bindings.find(-1, 0));
        assertThrows(IllegalArgumentException.class, () -> bindings.find(42, -1));
        assertSame(binding, bindings.get(0));
    }
}
