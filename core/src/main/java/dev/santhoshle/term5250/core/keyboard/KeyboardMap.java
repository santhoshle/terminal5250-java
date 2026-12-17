package dev.santhoshle.term5250.core.keyboard;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import dev.santhoshle.term5250.core.protocol.AidKey;

/**
 * A name-based lookup of {@link AidKey} values, independent of any particular UI toolkit's
 * key-event representation. Front-end modules (JavaFX, web) translate their own key events
 * into a logical name (e.g. "F3", "ENTER", "PA1") and resolve it through this map.
 */
public final class KeyboardMap {

    private final Map<String, AidKey> byName = new HashMap<>();

    public KeyboardMap() {
        for (AidKey key : AidKey.values()) {
            byName.put(key.name(), key);
        }
    }

    public static KeyboardMap defaultMap() {
        return new KeyboardMap();
    }

    public Optional<AidKey> lookup(String name) {
        if (name == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(byName.get(name.trim().toUpperCase()));
    }
}
