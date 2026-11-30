package com.hyper.onestep.hook;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import org.junit.Test;

public class WorkspacePlatformMethodsTest {
    @Test
    public void usesTaskFragmentOnlyWhenItOwnsTheTask() {
        assertEquals(TaskFragment.class, WorkspacePlatformMethods.taskFragmentOrTask(FragmentTask.class));
        assertEquals(StandaloneTask.class, WorkspacePlatformMethods.taskFragmentOrTask(StandaloneTask.class));
    }

    @Test
    public void prefersTheInnerSelectorWhenBothVariantsArePresent() throws Exception {
        var method = WorkspacePlatformMethods.first(WrappedPolicy.class,
                new String[]{"innerSelector", "selector"},
                new Class<?>[]{Object.class, boolean.class},
                new Class<?>[]{Object.class, boolean.class, int[].class});

        assertEquals("innerSelector", method.getName());
        assertEquals(WrappedPolicy.class, method.getDeclaringClass());
    }

    @Test
    public void findsKnownSignatureOnParentAndRejectsUnknownSignature() throws Exception {
        var method = WorkspacePlatformMethods.first(VendorPolicy.class,
                new String[]{"innerSelector", "selector"},
                new Class<?>[]{Object.class, boolean.class},
                new Class<?>[]{Object.class, boolean.class, int[].class});

        assertEquals(FrameworkPolicy.class, method.getDeclaringClass());
        assertEquals(3, method.getParameterCount());
        assertEquals(FrameworkPolicy.class,
                WorkspacePlatformMethods.field(VendorPolicy.class, "focusedWindow").getDeclaringClass());
        assertThrows(NoSuchMethodException.class, () -> WorkspacePlatformMethods.first(VendorPolicy.class,
                new String[]{"selector"}, new Class<?>[]{Object.class, int.class}));
    }

    private static class FrameworkPolicy {
        private Object focusedWindow;

        private Object selector(Object window, boolean fake, int[] requestedVisibility) {
            return focusedWindow;
        }
    }

    private static final class WrappedPolicy extends FrameworkPolicy {
        private Object innerSelector(Object window, boolean fake) {
            return window;
        }
    }

    private static final class VendorPolicy extends FrameworkPolicy {}

    private static final class FragmentTask extends TaskFragment {}

    private static final class StandaloneTask {}
}

class TaskFragment {}
