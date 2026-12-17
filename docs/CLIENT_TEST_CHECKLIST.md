# Desktop Client — Manual Test Checklist

Run via `mvn org.openjfx:javafx-maven-plugin:0.0.8:run` from `client/`, or
`java -jar client/target/tn5250-client-*.jar`.

- [ ] Launch the app; the main window opens with an empty tab area.
- [ ] `Session ▸ New Connection...` (or `Ctrl+T`) opens the Connect dialog.
- [ ] Connect to a known AS/400 (or a local mock/telnet listener); verify the signon screen
      renders correctly (text, field boundaries, cursor position).
- [ ] Type a username/password, press Enter; verify the response screen (e.g. main menu)
      appears.
- [ ] Tab / Shift+Tab between fields; verify the cursor moves between unprotected fields.
- [ ] Press F3; verify the expected "return to previous screen" behavior.
- [ ] Open a second tab (`Ctrl+T`) and connect to another system (or the same one again);
      verify the two sessions are independent (typing in one does not affect the other).
- [ ] Close a tab; verify its session disconnects cleanly (no lingering socket/thread; check
      `~/.tn5250/logs/client.log` for a clean disconnect, no stack traces).
- [ ] `View ▸ Color Scheme` — switch between Green/White/Amber; verify the terminal repaints.
- [ ] `View ▸ Font Size` — change size; verify cell geometry recalculates without clipping.
- [ ] `View ▸ Preferences...` — toggle cursor blink; verify it persists across a restart
      (`~/.tn5250/preferences.properties`).
- [ ] Save a connection from the Connect dialog; verify it appears under
      `Session ▸ Saved Sessions` on next launch.
- [ ] `Session ▸ Disconnect` (`Ctrl+D`) is disabled when the active tab isn't connected.
- [ ] Resize the window; verify the terminal canvas rescales without distorting cell aspect
      ratio.
- [ ] `Help ▸ Key Mappings...` and `Help ▸ About...` open and display correctly.
- [ ] `Session ▸ Exit` (`Ctrl+Q`) closes all sessions and exits cleanly.
