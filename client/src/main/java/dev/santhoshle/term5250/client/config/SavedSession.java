package dev.santhoshle.term5250.client.config;

import dev.santhoshle.term5250.core.config.CodePage;

/**
 * A named, persisted connection profile shown in the Session &gt; Saved Sessions menu.
 */
public record SavedSession(String name, String host, int port, String deviceName,
                            CodePage codePage, boolean useTls) {
}
