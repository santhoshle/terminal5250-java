package dev.santhoshle.term5250.core.keyboard;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Thread-safe holder for whether the keyboard is currently locked. The keyboard is locked
 * while waiting for a host response after an AID key is sent, and unlocked again once the
 * host indicates it is ready for more input.
 */
public final class KeyboardLock {

    private final AtomicBoolean locked = new AtomicBoolean(false);

    public void lock() {
        locked.set(true);
    }

    public void unlock() {
        locked.set(false);
    }

    public boolean isLocked() {
        return locked.get();
    }
}
