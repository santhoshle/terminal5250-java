package dev.santhoshle.term5250.core.session;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import dev.santhoshle.term5250.core.MockAs400Server;
import dev.santhoshle.term5250.core.api.SessionListener;
import dev.santhoshle.term5250.core.api.TerminalScreen;
import dev.santhoshle.term5250.core.config.CodePage;
import dev.santhoshle.term5250.core.config.SessionConfig;
import dev.santhoshle.term5250.core.event.KeyboardLockEvent;
import dev.santhoshle.term5250.core.event.ScreenUpdateEvent;
import dev.santhoshle.term5250.core.event.SessionStateEvent;
import dev.santhoshle.term5250.core.protocol.AidKey;
import dev.santhoshle.term5250.core.screen.CursorPosition;

@Tag("integration")
class DefaultTerminalSessionIT {

    @Test
    void connectsReceivesScreenSendsKeyAndDisconnectsCleanly() throws Exception {
        try (MockAs400Server server = new MockAs400Server()) {
            server.queueScreen(MockAs400Server.buildHelloScreen());

            DefaultTerminalSession session = new DefaultTerminalSession();
            CountDownLatch screenUpdated = new CountDownLatch(1);
            session.addListener(new SessionListener() {
                @Override
                public void onScreenUpdate(ScreenUpdateEvent event) {
                    screenUpdated.countDown();
                }

                @Override
                public void onStateChange(SessionStateEvent event) {
                }

                @Override
                public void onKeyboardLock(KeyboardLockEvent event) {
                }

                @Override
                public void onError(Throwable error) {
                }
            });

            SessionConfig config = new SessionConfig("127.0.0.1", server.getPort(), false, "",
                CodePage.EBCDIC_037, 24, 80, 5_000, 0);

            session.connect(config);
            try {
                assertTrue(screenUpdated.await(5, TimeUnit.SECONDS), "expected a screen update event");

                TerminalScreen screen = session.getScreen();
                assertEquals("Hello 5250 World", screen.getText(5, 10, 16));
                assertEquals(new CursorPosition(5, 10), screen.getCursor());
                assertEquals(1, screen.getFields().size());

                session.sendKey(AidKey.ENTER);

                await().atMost(Duration.ofSeconds(5)).until(() -> server.getLastAidSent() != null);
                byte[] aidRecord = server.getLastAidSent();
                assertNotNull(aidRecord);
                assertEquals((byte) AidKey.ENTER.code, aidRecord[12]); // 10-byte GDS header, cursor row, cursor col, AID
            } finally {
                session.disconnect();
            }

            assertEquals(SessionState.DISCONNECTED, session.getState());
        }
    }
}
