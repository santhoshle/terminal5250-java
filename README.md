# TN5250 Emulator

> **Version 0.1.0-alpha — work in progress.** Expect incomplete features and rough
> edges. Known gaps include no insert mode, no right-adjust on Field Exit for numeric
> fields, and a fixed 24x80 screen size.
> Not yet recommended for production use.

A modern IBM i (AS/400) 5250 terminal emulator, built from scratch in Java 17. The
protocol engine (Telnet negotiation, 5250 data stream parsing, EBCDIC conversion) is
completely independent of the UI, with two front ends on top of it: a JavaFX desktop
client and a Spring Boot browser client. Licensed under the Apache License, Version 2.0
— see [`LICENSE`](LICENSE).

![screenshot placeholder](docs/screenshots/PLACEHOLDER.md)

## Modules

| Module   | What it is                                                            |
|----------|------------------------------------------------------------------------|
| `core`   | Protocol/session engine — Telnet, 5250 data stream, EBCDIC codec, screen buffer. No UI, no Spring, no servlet dependencies. |
| `client` | JavaFX 21 desktop terminal, Canvas-rendered, multi-session (tabs).     |
| `web`    | Spring Boot 3 browser terminal over WebSocket, vanilla-JS canvas front end, multi-session. |

## Prerequisites

- Java 17+ (JDK, not just JRE) — check with `java -version`
- Maven 3.9+ — check with `mvn -version`

## Build

```
mvn clean package -DskipTests
```

Drop `-DskipTests` to also run the unit test suite (fast, no network required). The
`core` module additionally has one `@Tag("integration")` test that spins up an
in-process mock AS/400 over a real TCP socket; it's excluded from a plain `mvn test`
and only runs when explicitly requested:

```
mvn test -Dsurefire.excludedGroups=
```

## Run — Desktop client

```
java -jar client/target/tn5250-client-*.jar
```

Or, for development (avoids packaging the fat jar first):

```
cd client
mvn org.openjfx:javafx-maven-plugin:0.0.8:run
```

`Session ▸ New Connection...` (`Ctrl+T`) opens the Connect dialog. See
[`docs/CLIENT_TEST_CHECKLIST.md`](docs/CLIENT_TEST_CHECKLIST.md) for a manual smoke-test
walkthrough.

## Run — Web client

```
java -jar web/target/tn5250-web-*.jar
```

Then open `http://localhost:8085/` and pick a system. If only one system is configured,
that page is skipped and the terminal connects straight away. The web module only connects to
systems predefined in `application.properties` — the browser never supplies an
arbitrary host/port.

## `application.properties` reference (web module)

```properties
server.port=8085

tn5250.systems=prod,dev,training

tn5250.system.prod.name=Production AS/400
tn5250.system.prod.host=as400-prod.example.com
tn5250.system.prod.port=23
tn5250.system.prod.codepage=EBCDIC_037
tn5250.system.prod.tls=false
```

Add or remove systems by editing `tn5250.systems` and the corresponding
`tn5250.system.<id>.*` block. A system missing a required field fails application
startup with a clear error rather than silently misbehaving.

## Securing the web client

By default the web client listens on `127.0.0.1`, so only this computer can reach it. Without a login it also answers only to the names `localhost`, `127.x.x.x` and `::1` (a request for any other host name gets 403), which blocks DNS-rebinding attacks from web pages.

To let other people use it:

1. Set a login. The browser then asks for it, and the terminal WebSocket needs it too:
   ```
   TN5250_WEB_USERNAME=operator
   TN5250_WEB_PASSWORD=choose-a-long-password
   ```
   The password may also be stored encoded, as `{bcrypt}$2a$10$...`.
2. Set `server.address=0.0.0.0`. The app refuses to start on any address other than
   loopback unless a login is set.
3. Use HTTPS, or the password travels in clear text. Either let a reverse proxy end TLS
   (and set `server.forward-headers-strategy=framework` and, if the page's address differs,
   `tn5250.web.allowed-origins=https://your-host`), or give the app a certificate:
   ```
   keytool -genkeypair -alias tn5250 -keyalg RSA -keysize 2048 -validity 365 \
           -storetype PKCS12 -keystore tn5250.p12
   java -jar web/target/tn5250-web-*.jar --server.address=0.0.0.0 \
        --server.ssl.key-store=tn5250.p12 --server.ssl.key-store-password=...
   ```

The terminal WebSocket only accepts pages served by the same host, so another website
cannot drive a logged-in user's session. `tn5250.web.max-sessions` (default 20) limits
how many terminal sessions can be open at once. The 5250 host still asks for its own user
and password on its sign-on screen.

## Supported code pages

| `CodePage`   | Region              |
|--------------|---------------------|
| `EBCDIC_037` | US / Canada (default) |
| `EBCDIC_273` | Germany / Austria    |
| `EBCDIC_280` | Italy                |
| `EBCDIC_284` | Spain                |
| `EBCDIC_285` | United Kingdom       |
| `EBCDIC_297` | France               |
| `EBCDIC_500` | International        |

`EBCDIC_037` and `EBCDIC_500` are complete, independently-verified translation tables.
The other five are seeded from `EBCDIC_037` with their published deviating characters
overridden (bracket positions, etc.); less common accented characters on those code
pages are not independently verified — see the caveat comment on each `CodePage`
constant in `core/src/main/java/dev/santhoshle/term5250/core/config/CodePage.java`.

## Key mappings

Physical PC keyboards have no F13–F24, PA1–PA3, Help, Print, SysReq or Record-Backspace
keys, so both front ends reach the full 5250 AID set via modifier combinations:

| Key                  | AID           |
|-----------------------|---------------|
| Tab / Shift + Tab     | Next / previous input field (local) |
| Arrows, mouse click   | Move the cursor (local) |
| Mouse drag            | Select a block of the screen (desktop) |
| Ctrl + C / Ctrl + Insert | Copy the selection (desktop) |
| Ctrl + V / Shift + Insert | Paste at the cursor (desktop) |
| Home / End            | First field / end of field text (local) |
| Backspace / Delete    | Erase within the field (local) |
| Ctrl + Enter          | Field Exit (local) |
| Alt + Enter           | Full screen on / off (desktop) |
| Ctrl + keypad + / -   | Field Plus / Field Minus (local) |
| Alt + R               | Reset a stuck keyboard lock (local) |
| Alt + A               | Attention     |
| Enter                 | Enter         |
| Esc                   | Clear         |
| Page Up / Page Down   | Page Up / Page Down |
| F1 – F12               | F1 – F12       |
| Shift + F1 – F12        | F13 – F24      |
| Ctrl + F1              | Help          |
| Ctrl + F2 / F3 / F4     | PA1 / PA2 / PA3 |
| Ctrl + Backspace       | Record Backspace |
| Pause                 | SysReq        |
| Print Screen          | Print         |

(The web client supports the local editing keys above and the same Enter/Esc/F-key/Page
Up/Page Down/Print Screen mappings. Help, PA1-PA3, Record Backspace and SysReq are
desktop only.)

## License

Apache License, Version 2.0 — see [`LICENSE`](LICENSE). This project is a from-scratch
implementation; no code was copied from any existing TN5250 project.
