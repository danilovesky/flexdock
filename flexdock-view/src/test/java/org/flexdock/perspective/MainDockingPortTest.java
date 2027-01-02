package org.flexdock.perspective;

import org.flexdock.docking.Dockable;
import org.flexdock.docking.DockingConstants;
import org.flexdock.docking.DockingManager;
import org.flexdock.docking.DockingPort;
import org.flexdock.docking.event.hierarchy.DockingPortTracker;
import org.flexdock.perspective.persist.PersistenceHandler;
import org.flexdock.perspective.persist.Persister;
import org.flexdock.perspective.persist.PerspectiveModel;
import org.flexdock.view.View;
import org.flexdock.view.Viewport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import javax.swing.JFrame;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.EventQueue;
import java.awt.GraphicsEnvironment;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

// Dockable A contains a docking port of its own, with C in it. Needs a window, so this is skipped without a display.
class MainDockingPortTest {

    // The main port was picked from a HashSet: a fixed hash code sets which port comes first
    private static class OrderedViewport extends Viewport {

        private final int order;

        OrderedViewport(int order) {
            this.order = order;
        }

        @Override
        public int hashCode() {
            return order;
        }

        @Override
        public boolean equals(Object obj) {
            return this == obj;
        }

    }

    private static class MemoryHandler implements PersistenceHandler {

        private PerspectiveModel model = null;

        @Override
        public boolean store(String persistenceKey, PerspectiveModel perspectiveModel) {
            model = perspectiveModel;
            return true;
        }

        @Override
        public PerspectiveModel load(String persistenceKey) {
            return model;
        }

        @Override
        public Persister createDefaultPersister() {
            return null;
        }

    }

    private final PersistenceHandler originalHandler = PerspectiveManager.getPersistenceHandler();
    private View a;
    private View b;
    private View c;
    private Viewport inner;
    private Viewport main;
    private JFrame frame;

    // FlexDock updates layouts in invokeLater
    private static void runOnEdt(Runnable body) throws Exception {
        EventQueue.invokeAndWait(body);
        EventQueue.invokeAndWait(() -> { });
    }

    private void createPorts(boolean innerFirst) throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless());
        PerspectiveManager.setPersistenceHandler(new MemoryHandler());
        runOnEdt(() -> {
            a = new View("main.A", "A");
            b = new View("main.B", "B");
            c = new View("main.C", "C");
            inner = new OrderedViewport(innerFirst ? 0 : 1);
            main = new OrderedViewport(innerFirst ? 1 : 0);
            frame = new JFrame();
            JPanel content = new JPanel(new BorderLayout());
            content.add(inner);
            a.setContentPane(content);
            inner.dock((Dockable) c);
        });
    }

    @AfterEach
    void disposeFrame() throws Exception {
        PerspectiveManager.setPersistenceHandler(originalHandler);
        if (frame != null) {
            runOnEdt(() -> {
                for (View view : Arrays.asList(a, b, c)) {
                    DockingManager.undock((Dockable) view);
                    DockingManager.unregisterDockable((Dockable) view);
                }
                // a closed window or a port left in it could be taken for the main one
                inner.getParent().remove(inner);
                frame.setContentPane(new JPanel());
                frame.dispose();
                DockingPortTracker.remove(frame);
            });
        }
    }

    // A with B to the east
    private void dockInMain() {
        main.dock((Dockable) a);
        DockingManager.dock((Dockable) b, (Dockable) a, DockingConstants.EAST_REGION);
    }

    private static void assertDockables(DockingPort port, View... views) {
        Set<Dockable> expected = new HashSet<>(Arrays.asList(views));
        assertEquals(expected, port.getDockables());
    }

    private void assertLayoutRestored() throws Exception {
        runOnEdt(() -> assertDoesNotThrow(() -> DockingManager.loadLayoutModel(true)));
        assertDockables(main, a, b);
        assertDockables(inner, c);
    }

    @Test
    void testLayoutOfPortFilledInWindow() throws Exception {
        createPorts(true);
        runOnEdt(() -> {
            frame.setContentPane(main);
            dockInMain();
        });

        assertTrue(DockingManager.storeLayoutModel());
        runOnEdt(() -> {
            DockingManager.close((Dockable) a);
            DockingManager.close((Dockable) b);
        });

        assertDockables(main);
        assertLayoutRestored();
    }

    @Test
    void testLayoutOfPortFilledBeforeAddingToWindow() throws Exception {
        createPorts(false);
        runOnEdt(() -> {
            dockInMain();
            frame.setContentPane(main);
        });

        assertTrue(DockingManager.storeLayoutModel());
        // nothing is closed first, as that would register the inner port again, after the main one
        assertLayoutRestored();
    }

    @Test
    void testDefaultMainPortOfWindow() throws Exception {
        createPorts(true);
        runOnEdt(() -> {
            dockInMain();
            frame.setContentPane(main);
        });

        assertSame(main, DockingManager.getMainDockingPort(frame));
    }

    // As for an unpinned dockable that is shown over the window
    @Test
    void testPortInDockableOutsideMainPort() throws Exception {
        createPorts(true);
        runOnEdt(() -> {
            JPanel content = new JPanel(new BorderLayout());
            content.add(a, BorderLayout.WEST);
            content.add(main);
            frame.setContentPane(content);
        });

        assertSame(main, DockingManager.getRootDockingPort(frame));
    }

}
