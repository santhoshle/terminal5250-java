# AGENTS.md — Sub-Agent Role Contracts

This file defines the scope, constraints, and handoff contracts for each
sub-agent spawned by the Orchestrator. Each agent must read its own spec
file before writing a single line of code.

---

## Spawning Protocol

The Orchestrator uses the **Task tool** to spawn each agent. Template:

```
Task: <AGENT_HANDLE>
Read agents/<AGENT_HANDLE_LOWERCASE>.md completely.
Then implement all files listed in your Generation Order.
When done, output GATE_COMPLETE: <AGENT_HANDLE> followed by
a checklist of every file you created.
```

---

## Agent: CORE_AGENT

**Owns:**         `core/` directory entirely  
**Depends on:**   Nothing (no other module)  
**Produces:**     A compiled JAR that the other two agents depend on  
**Spec file:**    `agents/CORE_AGENT.md`  
**Gate signal:**  `GATE_COMPLETE: CORE_AGENT`  

**What Core Agent must NOT do:**
- Import anything from `dev.santhoshle.term5250.client.*` or `dev.santhoshle.term5250.web.*`
- Add Spring, JavaFX, or servlet dependencies to `core/pom.xml`
- Open any UI dialogs or print to stdout

---

## Agent: CLIENT_AGENT

**Owns:**         `client/` directory entirely  
**Depends on:**   Core gate must be complete (`GATE_COMPLETE: CORE_AGENT` received)  
**Produces:**     A fat JAR executable on JDK 17 with JavaFX bundled  
**Spec file:**    `agents/CLIENT_AGENT.md`  
**Gate signal:**  `GATE_COMPLETE: CLIENT_AGENT`  

**What Client Agent must NOT do:**
- Copy-paste protocol logic from core; always call `core` interfaces
- Add Spring dependencies
- Access `application.properties` (use `~/.tn5250/preferences.properties` instead)

---

## Agent: WEB_AGENT

**Owns:**         `web/` directory entirely  
**Depends on:**   Core gate must be complete (`GATE_COMPLETE: CORE_AGENT` received)  
**Produces:**     A standalone Spring Boot fat JAR  
**Spec file:**    `agents/WEB_AGENT.md`  
**Gate signal:**  `GATE_COMPLETE: WEB_AGENT`  

**What Web Agent must NOT do:**
- Allow users to specify arbitrary AS/400 hostnames — only from `application.properties`
- Add JavaFX dependencies
- Implement any 5250 protocol logic — delegate 100% to core

---

## Handoff Contracts

### Core → Client handoff

Core exposes via `SessionManager`:
```java
TerminalSession sessionManager.createSession();
```
Client calls `session.connect(config)` and registers a `SessionListener`.
Client marshals all `SessionListener` callbacks to the JavaFX thread via
`Platform.runLater(...)` inside `FxSessionBridge`.

### Core → Web handoff

Same `SessionManager.createSession()` call.
Web registers `WebSessionBridge` as the `SessionListener`.
`WebSessionBridge` serializes `ScreenUpdateEvent` to JSON and sends via
the live `WebSocketSession`.

---

## Conflict Resolution

If an agent discovers an ambiguity not covered by its spec file:
1. Default to the most conservative/simplest interpretation.
2. Log the decision as a `// DECISION:` comment in the relevant class.
3. Continue — do not block waiting for orchestrator input on minor decisions.

If an agent discovers a true blocker (missing interface, wrong dependency):
1. Stop.
2. Output `BLOCKER: <AGENT_HANDLE>: <description>` and wait.
