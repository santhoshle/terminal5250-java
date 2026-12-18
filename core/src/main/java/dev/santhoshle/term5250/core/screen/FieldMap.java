package dev.santhoshle.term5250.core.screen;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.locks.ReadWriteLock;
import java.util.concurrent.locks.ReentrantReadWriteLock;

import dev.santhoshle.term5250.core.api.ScreenField;

/**
 * Tracks the input/output fields discovered while walking a Write-To-Display order stream.
 * Fields are recorded by the buffer address of their Start Field attribute byte as the
 * stream is parsed; {@link #finalize(ScreenBuffer)} then computes each field's data start
 * address, length and current text once the full field layout for the screen is known.
 *
 * <p>Thread-safe: mutated from the parser thread while a screen is being parsed, and read
 * (and occasionally updated via {@link #markModified}) from whatever thread calls
 * {@code sendKeys}/{@code setFieldValue} on the owning session.
 */
public final class FieldMap {

    /** Transient editing state of a field, reset whenever its modified-data tag is. */
    public enum Pending {
        /** Typed into and not yet right-adjusted. */
        ADJUST,
        /** Field Exit required and not yet pressed. */
        EXIT,
        /** A Field Exit required field whose last position has been filled. */
        FULL
    }

    private final ReadWriteLock lock = new ReentrantReadWriteLock();
    private final TreeMap<Integer, MutableField> fieldsByAttrAddress = new TreeMap<>();
    private int bufferSize;
    private int cols = 1;

    public void clear() {
        lock.writeLock().lock();
        try {
            fieldsByAttrAddress.clear();
            bufferSize = 0;
        } finally {
            lock.writeLock().unlock();
        }
    }

    /** Records a field whose length runs up to the next field's attribute byte. */
    public void startField(int address, CellAttribute attribute) {
        startField(address, attribute, -1);
    }

    /**
     * Records a field whose attribute byte sits at {@code address} with an explicit data
     * length, as carried by the 5250 Start Field order. A field already defined at the same
     * address is replaced.
     */
    public void startField(int address, CellAttribute attribute, int length) {
        startField(address, attribute, length, FieldFormat.NONE);
    }

    /** As above, for an input field carrying a Field Format Word. */
    public void startField(int address, CellAttribute attribute, int length, FieldFormat format) {
        lock.writeLock().lock();
        try {
            fieldsByAttrAddress.put(address, new MutableField(address, attribute, length, format));
        } finally {
            lock.writeLock().unlock();
        }
    }

    /** Clears the modified-data tag of every field (WTD control-character MDT reset). */
    public void resetModifiedFlags() {
        lock.writeLock().lock();
        try {
            for (MutableField field : fieldsByAttrAddress.values()) {
                field.modified = false;
                field.pending.clear();
            }
        } finally {
            lock.writeLock().unlock();
        }
    }

    /** Returns the data-start address of the first unprotected field, or -1 if there is none. */
    public int firstUnprotectedAddress() {
        lock.readLock().lock();
        try {
            for (MutableField field : fieldsByAttrAddress.values()) {
                if (!field.attribute.protectedField() && field.length > 0) {
                    return field.dataStart;
                }
            }
            return -1;
        } finally {
            lock.readLock().unlock();
        }
    }

    /** Returns an independent copy of this field map (used to save a screen). */
    public FieldMap copy() {
        FieldMap result = new FieldMap();
        lock.readLock().lock();
        try {
            result.bufferSize = bufferSize;
            result.cols = cols;
            for (var entry : fieldsByAttrAddress.entrySet()) {
                result.fieldsByAttrAddress.put(entry.getKey(), entry.getValue().copy());
            }
        } finally {
            lock.readLock().unlock();
        }
        return result;
    }

    /** Replaces this field map's contents with a copy of {@code source} (used to restore a screen). */
    public void restoreFrom(FieldMap source) {
        FieldMap snapshot = source.copy();
        lock.writeLock().lock();
        try {
            fieldsByAttrAddress.clear();
            fieldsByAttrAddress.putAll(snapshot.fieldsByAttrAddress);
            bufferSize = snapshot.bufferSize;
            cols = snapshot.cols;
        } finally {
            lock.writeLock().unlock();
        }
    }

    /**
     * Computes each field's data-start address, length and current text from the buffer.
     * A field's data begins immediately after its attribute byte. Its length is the
     * explicit length given when the field was started; failing that, it runs up to (but
     * not including) the next field's attribute byte, wrapping circularly through the
     * buffer, so the last field defined wraps around to the first.
     */
    public void finalize(ScreenBuffer buffer) {
        lock.writeLock().lock();
        try {
            int size = buffer.getRows() * buffer.getCols();
            this.bufferSize = size;
            this.cols = buffer.getCols();
            if (fieldsByAttrAddress.isEmpty() || size == 0) {
                return;
            }
            List<Integer> addresses = new ArrayList<>(fieldsByAttrAddress.keySet());
            for (int i = 0; i < addresses.size(); i++) {
                int attrAddress = addresses.get(i);
                int nextAttrAddress = addresses.get((i + 1) % addresses.size());
                MutableField field = fieldsByAttrAddress.get(attrAddress);
                int dataStart = (attrAddress + 1) % size;
                int length;
                if (field.explicitLength > 0) {
                    length = Math.min(field.explicitLength, size);
                } else {
                    length = ((nextAttrAddress - dataStart) % size + size) % size;
                    if (length == 0) {
                        length = size;
                    }
                }
                field.dataStart = dataStart;
                field.length = length;
                field.value = readValue(buffer, dataStart, length, size);
            }
        } finally {
            lock.writeLock().unlock();
        }
    }

    private static String readValue(ScreenBuffer buffer, int dataStart, int length, int size) {
        int cols = buffer.getCols();
        StringBuilder sb = new StringBuilder(length);
        int address = dataStart;
        for (int i = 0; i < length; i++) {
            sb.append(buffer.getCell(address / cols, address % cols).character());
            address = (address + 1) % size;
        }
        return sb.toString();
    }

    public List<ScreenField> getFields() {
        lock.readLock().lock();
        try {
            List<ScreenField> result = new ArrayList<>(fieldsByAttrAddress.size());
            for (MutableField field : fieldsByAttrAddress.values()) {
                result.add(field.toView(cols));
            }
            return result;
        } finally {
            lock.readLock().unlock();
        }
    }

    public Optional<ScreenField> fieldAt(int address) {
        lock.readLock().lock();
        try {
            if (bufferSize == 0) {
                return Optional.empty();
            }
            for (MutableField field : fieldsByAttrAddress.values()) {
                if (field.length > 0 && contains(field, address)) {
                    return Optional.of(field.toView(cols));
                }
            }
            return Optional.empty();
        } finally {
            lock.readLock().unlock();
        }
    }

    private boolean contains(MutableField field, int address) {
        int offset = ((address - field.dataStart) % bufferSize + bufferSize) % bufferSize;
        return offset < field.length;
    }

    public int nextUnprotectedFrom(int address) {
        lock.readLock().lock();
        try {
            if (bufferSize == 0) {
                return address;
            }
            Integer best = null;
            int bestOffset = Integer.MAX_VALUE;
            for (MutableField field : fieldsByAttrAddress.values()) {
                if (field.attribute.protectedField() || field.length <= 0) {
                    continue;
                }
                int offset = ((field.dataStart - address - 1) % bufferSize + bufferSize) % bufferSize;
                if (offset < bestOffset) {
                    bestOffset = offset;
                    best = field.dataStart;
                }
            }
            return best != null ? best : address;
        } finally {
            lock.readLock().unlock();
        }
    }

    /** Returns the data-start address of the nearest input field starting before {@code address}. */
    public int previousUnprotectedFrom(int address) {
        lock.readLock().lock();
        try {
            int best = address;
            int bestOffset = Integer.MAX_VALUE;
            for (MutableField field : fieldsByAttrAddress.values()) {
                if (field.attribute.protectedField() || field.length <= 0) {
                    continue;
                }
                int offset = Math.floorMod(address - field.dataStart - 1, bufferSize);
                if (offset < bestOffset) {
                    bestOffset = offset;
                    best = field.dataStart;
                }
            }
            return best;
        } finally {
            lock.readLock().unlock();
        }
    }

    /** Returns the data-start address of the field containing {@code address}, or -1 if none. */
    public int fieldStartAddress(int address) {
        lock.readLock().lock();
        try {
            for (MutableField field : fieldsByAttrAddress.values()) {
                if (field.length > 0 && contains(field, address)) {
                    return field.dataStart;
                }
            }
            return -1;
        } finally {
            lock.readLock().unlock();
        }
    }

    /** Marks the field containing {@code address} as modified and records its new text. */
    public void markModified(int address, String newValue) {
        lock.writeLock().lock();
        try {
            for (MutableField field : fieldsByAttrAddress.values()) {
                if (field.length > 0 && contains(field, address)) {
                    field.value = padOrTruncate(newValue, field.length);
                    field.modified = true;
                    return;
                }
            }
        } finally {
            lock.writeLock().unlock();
        }
    }

    /** Sets or clears editing state on the field starting at {@code dataStart}. */
    public void setPending(int dataStart, Pending state, boolean on) {
        lock.writeLock().lock();
        try {
            for (MutableField field : fieldsByAttrAddress.values()) {
                if (field.length > 0 && field.dataStart == dataStart) {
                    if (on) {
                        field.pending.add(state);
                    } else {
                        field.pending.remove(state);
                    }
                }
            }
        } finally {
            lock.writeLock().unlock();
        }
    }

    public boolean isPending(int dataStart, Pending state) {
        lock.readLock().lock();
        try {
            return fieldsByAttrAddress.values().stream()
                .anyMatch(f -> f.dataStart == dataStart && f.pending.contains(state));
        } finally {
            lock.readLock().unlock();
        }
    }

    private static String padOrTruncate(String value, int length) {
        if (value.length() == length) {
            return value;
        }
        if (value.length() > length) {
            return value.substring(0, length);
        }
        StringBuilder sb = new StringBuilder(length);
        sb.append(value);
        while (sb.length() < length) {
            sb.append(' ');
        }
        return sb.toString();
    }

    private static final class MutableField {
        final int attrAddress;
        final CellAttribute attribute;
        final int explicitLength;
        final FieldFormat format;
        final EnumSet<Pending> pending = EnumSet.noneOf(Pending.class);
        int dataStart;
        int length;
        String value = "";
        boolean modified;

        MutableField(int attrAddress, CellAttribute attribute, int explicitLength, FieldFormat format) {
            this.format = format;
            this.attrAddress = attrAddress;
            this.attribute = attribute;
            this.explicitLength = explicitLength;
            this.modified = attribute.modifiedDataTag();
        }

        MutableField copy() {
            MutableField copy = new MutableField(attrAddress, attribute, explicitLength, format);
            copy.pending.addAll(pending);
            copy.dataStart = dataStart;
            copy.length = length;
            copy.value = value;
            copy.modified = modified;
            return copy;
        }

        ScreenField toView(int cols) {
            int safeCols = Math.max(1, cols);
            return new FieldView(dataStart / safeCols, dataStart % safeCols, length, attribute, format, value, modified);
        }
    }

    private record FieldView(
        int startRow,
        int startCol,
        int length,
        CellAttribute attribute,
        FieldFormat format,
        String value,
        boolean modified
    ) implements ScreenField {

        @Override
        public int getStartRow() {
            return startRow;
        }

        @Override
        public int getStartCol() {
            return startCol;
        }

        @Override
        public int getLength() {
            return length;
        }

        @Override
        public CellAttribute getAttribute() {
            return attribute;
        }

        @Override
        public FieldFormat getFormat() {
            return format;
        }

        @Override
        public String getValue() {
            return value;
        }

        @Override
        public boolean isProtected() {
            return attribute.protectedField();
        }

        @Override
        public boolean isNumeric() {
            return attribute.numeric();
        }

        @Override
        public boolean isModified() {
            return modified;
        }
    }
}
