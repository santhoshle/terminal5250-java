package dev.santhoshle.term5250.client.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.santhoshle.term5250.core.config.CodePage;

class ClientPreferencesTest {

    @TempDir
    Path dir;

    private static SavedSession session(String name, String host) {
        return new SavedSession(name, host, 23, "", CodePage.EBCDIC_037, false);
    }

    private List<String> names() {
        return List.copyOf(ClientPreferences.load(dir).getSavedSessions().keySet());
    }

    @Test
    void savedSessionsSurviveARestartEvenWithACommaInTheName() {
        ClientPreferences prefs = ClientPreferences.load(dir);
        prefs.addSavedSession(session("prod, east", "a.example.com"));
        prefs.addSavedSession(session("dev", "b.example.com"));

        assertEquals(List.of("prod, east", "dev"), names());
        assertEquals("a.example.com", ClientPreferences.load(dir).getSavedSessions().get("prod, east").host());
    }

    @Test
    void replacingKeepsThePositionAndHandlesARename() {
        ClientPreferences prefs = ClientPreferences.load(dir);
        prefs.addSavedSession(session("a", "h1"));
        prefs.addSavedSession(session("b", "h2"));
        prefs.addSavedSession(session("c", "h3"));

        prefs.replaceSavedSession("b", session("b2", "h2new"));
        assertEquals(List.of("a", "b2", "c"), names());
        assertEquals("h2new", ClientPreferences.load(dir).getSavedSessions().get("b2").host());

        prefs.replaceSavedSession("a", session("c", "h1new")); // takes over the name "c"
        assertEquals(List.of("c", "b2"), names());
    }

    @Test
    void deletedSessionsStayDeleted() {
        ClientPreferences prefs = ClientPreferences.load(dir);
        prefs.addSavedSession(session("a", "h1"));
        prefs.addSavedSession(session("b", "h2"));

        prefs.removeSavedSession("a");

        assertEquals(List.of("b"), names());
        assertFalse(ClientPreferences.load(dir).getSavedSessions().containsKey("a"));
    }
}
