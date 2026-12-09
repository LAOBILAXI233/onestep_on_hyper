package com.hyper.onestep.hook;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class WorkspacePlatformMethodsTest {
    @Test
    public void explicitNativePlacementKeepsOriginalLaunchOptions() {
        assertTrue(WorkspacePlatformMethods.hasNativeLaunchPlacement(5, 0, false, -1f));
        assertTrue(WorkspacePlatformMethods.hasNativeLaunchPlacement(0, -1, false, 0.7f));
        assertTrue(WorkspacePlatformMethods.hasNativeLaunchPlacement(0, 0, true, -1f));
        assertTrue(WorkspacePlatformMethods.hasNativeLaunchPlacement(0, 19, false, -1f));
        assertFalse(WorkspacePlatformMethods.hasNativeLaunchPlacement(0, -1, false, -1f));
        assertFalse(WorkspacePlatformMethods.hasNativeLaunchPlacement(1, 0, false, -1f));
    }

    @Test
    public void suppressesOnlyTheLaunchPreviewOfTheActivityStagedByVan() {
        Object application = new Object();
        Object systemPrompt = new Object();
        assertTrue(WorkspacePlatformMethods.isWorkspaceLaunchPreview(application, application));
        assertFalse(WorkspacePlatformMethods.isWorkspaceLaunchPreview(systemPrompt, application));
        assertFalse(WorkspacePlatformMethods.isWorkspaceLaunchPreview(application, null));
        assertFalse(WorkspacePlatformMethods.isWorkspaceLaunchPreview(null, null));
    }

    @Test
    public void usesTaskFragmentOnlyWhenItOwnsTheTask() {
        assertEquals(TaskFragment.class, WorkspacePlatformMethods.taskFragmentOrTask(FragmentTask.class));
        assertEquals(StandaloneTask.class, WorkspacePlatformMethods.taskFragmentOrTask(StandaloneTask.class));
    }

    @Test
    public void resolvesTaskSurfacePreparationDeclaredOnTaskOrInheritedFromFragment() throws Exception {
        assertEquals(LegacySurfaceTask.class,
                WorkspacePlatformMethods.taskSurfacePreparation(LegacySurfaceTask.class).getDeclaringClass());
        assertEquals(SurfaceTaskFragment.class,
                WorkspacePlatformMethods.taskSurfacePreparation(InheritedSurfaceTask.class).getDeclaringClass());
        assertThrows(NoSuchMethodException.class,
                () -> WorkspacePlatformMethods.taskSurfacePreparation(StaticSurfaceTask.class));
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

    private static class SurfaceTaskFragment {
        void prepareSurfaces() {}
    }

    private static final class LegacySurfaceTask extends SurfaceTaskFragment {
        @Override void prepareSurfaces() {}
    }

    private static final class InheritedSurfaceTask extends SurfaceTaskFragment {}

    private static final class StaticSurfaceTask {
        static void prepareSurfaces() {}
    }
}

class TaskFragment {}
