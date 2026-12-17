package dev.santhoshle.term5250.core.screen;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.locks.ReadWriteLock;
import java.util.concurrent.locks.ReentrantReadWriteLock;

import dev.santhoshle.term5250.core.api.ScreenField;

/**
 * The live, mutable character/attribute buffer for one terminal screen. Thread-safe via a
 * {@link ReentrantReadWriteLock}: all mutating methods take the write lock, all reads take
 * the read lock. {@link #snapshot(List)} returns an immutable, independently-copied view
 * suitable for handing to listeners outside the lock.
 */
public final class ScreenBuffer {

    private final int rows;
    private final int cols;
    private final ScreenCell[] cells;
    private final ReadWriteLock lock = new ReentrantReadWriteLock();
    private CursorPosition cursor;

    public ScreenBuffer(int rows, int cols) {
        this.rows = rows;
        this.cols = cols;
        this.cells = new ScreenCell[rows * cols];
        Arrays.fill(cells, new ScreenCell(' ', CellAttribute.NORMAL));
        this.cursor = new CursorPosition(0, 0);
    }

    public int getRows() {
        return rows;
    }

    public int getCols() {
        return cols;
    }

    public int address(int row, int col) {
        return row * cols + col;
    }

    private int normalize(int address) {
        int size = rows * cols;
        int a = address % size;
        return a < 0 ? a + size : a;
    }

    public void setCell(int address, char ch, CellAttribute attribute) {
        lock.writeLock().lock();
        try {
            cells[normalize(address)] = new ScreenCell(ch, attribute);
        } finally {
            lock.writeLock().unlock();
        }
    }

    public void setCell(int row, int col, char ch, CellAttribute attribute) {
        setCell(address(row, col), ch, attribute);
    }

    public ScreenCell getCell(int row, int col) {
        lock.readLock().lock();
        try {
            return cells[normalize(address(row, col))];
        } finally {
            lock.readLock().unlock();
        }
    }

    public void setCursor(int address) {
        lock.writeLock().lock();
        try {
            int a = normalize(address);
            this.cursor = new CursorPosition(a / cols, a % cols);
        } finally {
            lock.writeLock().unlock();
        }
    }

    public void setCursor(int row, int col) {
        lock.writeLock().lock();
        try {
            this.cursor = new CursorPosition(row, col);
        } finally {
            lock.writeLock().unlock();
        }
    }

    public CursorPosition getCursor() {
        lock.readLock().lock();
        try {
            return cursor;
        } finally {
            lock.readLock().unlock();
        }
    }

    public void clear() {
        lock.writeLock().lock();
        try {
            Arrays.fill(cells, new ScreenCell(' ', CellAttribute.NORMAL));
            cursor = new CursorPosition(0, 0);
        } finally {
            lock.writeLock().unlock();
        }
    }

    /** Returns a raw copy of the cell array (used to save a screen). */
    public ScreenCell[] copyCells() {
        lock.readLock().lock();
        try {
            return Arrays.copyOf(cells, cells.length);
        } finally {
            lock.readLock().unlock();
        }
    }

    /** Restores cells and cursor previously captured with {@link #copyCells()}. */
    public void restore(ScreenCell[] saved, CursorPosition savedCursor) {
        lock.writeLock().lock();
        try {
            System.arraycopy(saved, 0, cells, 0, Math.min(saved.length, cells.length));
            this.cursor = savedCursor;
        } finally {
            lock.writeLock().unlock();
        }
    }

    /** Returns an immutable, defensively-copied snapshot combining current cells and fields. */
    public DefaultTerminalScreen snapshot(List<ScreenField> fields) {
        lock.readLock().lock();
        try {
            ScreenCell[] copy = Arrays.copyOf(cells, cells.length);
            return new DefaultTerminalScreen(rows, cols, copy, cursor, fields);
        } finally {
            lock.readLock().unlock();
        }
    }
}
