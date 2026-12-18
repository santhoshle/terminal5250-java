package dev.santhoshle.term5250.client.config;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import dev.santhoshle.term5250.client.renderer.ColorScheme;
import dev.santhoshle.term5250.core.config.CodePage;

/**
 * Loads and persists client preferences at {@code ~/.tn5250/preferences.properties}.
 */
public final class ClientPreferences {

    private static final Logger LOG = LoggerFactory.getLogger(ClientPreferences.class);

    private static final String DEFAULT_FONT_NAME = "Courier New";
    private static final int DEFAULT_FONT_SIZE = 14;
    private static final ColorScheme DEFAULT_COLOR_SCHEME = ColorScheme.GREEN_SCREEN;
    private static final boolean DEFAULT_CURSOR_BLINK = true;

    private static final String SESSION_PREFIX = "session.";
    private static final String HOST_SUFFIX = ".host";

    private final Path directory;
    private final Path file;

    private String fontName = DEFAULT_FONT_NAME;
    private int fontSize = DEFAULT_FONT_SIZE;
    private ColorScheme colorScheme = DEFAULT_COLOR_SCHEME;
    private boolean cursorBlink = DEFAULT_CURSOR_BLINK;
    private final Map<String, SavedSession> savedSessions = new LinkedHashMap<>();

    private ClientPreferences(Path directory, Path file) {
        this.directory = directory;
        this.file = file;
    }

    public static ClientPreferences load() {
        return load(Path.of(System.getProperty("user.home")).resolve(".tn5250"));
    }

    /** Loads the preferences kept in {@code dir}, creating the file if it is missing. */
    public static ClientPreferences load(Path dir) {
        Path file = dir.resolve("preferences.properties");
        ClientPreferences prefs = new ClientPreferences(dir, file);
        try {
            Files.createDirectories(dir);
            if (Files.exists(file)) {
                prefs.readFrom(file);
            } else {
                prefs.save();
            }
        } catch (IOException e) {
            LOG.warn("Could not load preferences from {}, using defaults", file, e);
        }
        return prefs;
    }

    private void readFrom(Path source) throws IOException {
        Properties props = new Properties();
        try (InputStream in = Files.newInputStream(source)) {
            props.load(in);
        }
        fontName = props.getProperty("font.name", DEFAULT_FONT_NAME);
        fontSize = parseInt(props.getProperty("font.size"), DEFAULT_FONT_SIZE);
        colorScheme = parseColorScheme(props.getProperty("color.scheme"));
        cursorBlink = Boolean.parseBoolean(props.getProperty("cursor.blink", "true"));

        // Sessions are found by their host key, so a name may contain any character. Their
        // order comes from each session's index; files without one keep the saved.sessions order.
        Set<String> names = new LinkedHashSet<>();
        for (String name : props.getProperty("saved.sessions", "").split(",")) {
            names.add(name.trim());
        }
        for (String key : new TreeSet<>(props.stringPropertyNames())) {
            if (key.startsWith(SESSION_PREFIX) && key.endsWith(HOST_SUFFIX)
                && key.length() > SESSION_PREFIX.length() + HOST_SUFFIX.length()) {
                names.add(key.substring(SESSION_PREFIX.length(), key.length() - HOST_SUFFIX.length()));
            }
        }
        List<String> ordered = new ArrayList<>(names);
        ordered.sort(Comparator.comparingInt(name ->
            parseInt(props.getProperty(SESSION_PREFIX + name + ".index"), Integer.MAX_VALUE)));
        for (String trimmed : ordered) {
            if (!props.containsKey(SESSION_PREFIX + trimmed + HOST_SUFFIX)) {
                continue;
            }
            String prefix = SESSION_PREFIX + trimmed + ".";
            String host = props.getProperty(prefix + "host");
            if (host == null || host.isBlank()) {
                LOG.warn("Skipping saved session '{}': missing host", trimmed);
                continue;
            }
            int port = parseInt(props.getProperty(prefix + "port"), 23);
            String deviceName = props.getProperty(prefix + "devicename", "");
            CodePage codePage = parseCodePage(props.getProperty(prefix + "codepage"));
            boolean tls = Boolean.parseBoolean(props.getProperty(prefix + "tls", "false"));
            savedSessions.put(trimmed, new SavedSession(trimmed, host, port, deviceName, codePage, tls));
        }
    }

    private static int parseInt(String value, int fallback) {
        if (value == null) {
            return fallback;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static ColorScheme parseColorScheme(String value) {
        if (value == null) {
            return DEFAULT_COLOR_SCHEME;
        }
        try {
            return ColorScheme.valueOf(value.trim());
        } catch (IllegalArgumentException e) {
            return DEFAULT_COLOR_SCHEME;
        }
    }

    private static CodePage parseCodePage(String value) {
        if (value == null) {
            return CodePage.EBCDIC_037;
        }
        try {
            return CodePage.valueOf(value.trim());
        } catch (IllegalArgumentException e) {
            return CodePage.EBCDIC_037;
        }
    }

    public synchronized void save() {
        Properties props = new Properties();
        props.setProperty("font.name", fontName);
        props.setProperty("font.size", String.valueOf(fontSize));
        props.setProperty("color.scheme", colorScheme.name());
        props.setProperty("cursor.blink", String.valueOf(cursorBlink));
        props.setProperty("saved.sessions", String.join(",", savedSessions.keySet()));

        int index = 0;
        for (SavedSession session : savedSessions.values()) {
            String prefix = "session." + session.name() + ".";
            props.setProperty(prefix + "index", String.valueOf(index++));
            props.setProperty(prefix + "host", session.host());
            props.setProperty(prefix + "port", String.valueOf(session.port()));
            props.setProperty(prefix + "devicename", session.deviceName() == null ? "" : session.deviceName());
            props.setProperty(prefix + "codepage", session.codePage().name());
            props.setProperty(prefix + "tls", String.valueOf(session.useTls()));
        }

        try {
            Files.createDirectories(directory);
            try (OutputStream out = Files.newOutputStream(file)) {
                props.store(out, "TN5250 client preferences");
            }
        } catch (IOException e) {
            LOG.warn("Could not save preferences to {}", file, e);
        }
    }

    public String getFontName() {
        return fontName;
    }

    public int getFontSize() {
        return fontSize;
    }

    public void setFontSize(int fontSize) {
        this.fontSize = fontSize;
        save();
    }

    public ColorScheme getColorScheme() {
        return colorScheme;
    }

    public void setColorScheme(ColorScheme colorScheme) {
        this.colorScheme = colorScheme;
        save();
    }

    public boolean isCursorBlink() {
        return cursorBlink;
    }

    public void setCursorBlink(boolean cursorBlink) {
        this.cursorBlink = cursorBlink;
        save();
    }

    public Map<String, SavedSession> getSavedSessions() {
        return savedSessions.values().stream()
            .collect(Collectors.toMap(SavedSession::name, s -> s, (a, b) -> a, LinkedHashMap::new));
    }

    public void addSavedSession(SavedSession session) {
        savedSessions.put(session.name(), session);
        save();
    }

    /**
     * Replaces the session called {@code oldName}, keeping its place in the list. A different
     * session already using the new name is dropped.
     */
    public void replaceSavedSession(String oldName, SavedSession updated) {
        Map<String, SavedSession> rebuilt = new LinkedHashMap<>();
        for (SavedSession session : savedSessions.values()) {
            if (session.name().equals(oldName)) {
                rebuilt.put(updated.name(), updated);
            } else if (!session.name().equals(updated.name())) {
                rebuilt.put(session.name(), session);
            }
        }
        rebuilt.putIfAbsent(updated.name(), updated);
        savedSessions.clear();
        savedSessions.putAll(rebuilt);
        save();
    }

    public void removeSavedSession(String name) {
        savedSessions.remove(name);
        save();
    }
}
