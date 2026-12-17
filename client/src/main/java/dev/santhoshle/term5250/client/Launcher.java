package dev.santhoshle.term5250.client;

/**
 * Standalone entry point for the shaded fat jar. JavaFX's {@code Application.launch()} refuses
 * to start when the calling class itself extends {@code Application} and is loaded from the
 * classpath rather than the module path (as is the case for a shaded jar run via
 * {@code java -jar}), failing with "JavaFX runtime components are missing" even when the
 * JavaFX classes and native libraries are present. Routing through this separate, non-Application
 * class avoids that check; {@code javafx-maven-plugin}'s {@code javafx:run} goal launches
 * {@link ClientApplication} directly instead, since it runs on a real module path.
 */
public final class Launcher {

    private Launcher() {
    }

    public static void main(String[] args) {
        ClientApplication.main(args);
    }
}
