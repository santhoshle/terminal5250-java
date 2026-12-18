package dev.santhoshle.term5250.core.api;

import dev.santhoshle.term5250.core.screen.CellAttribute;
import dev.santhoshle.term5250.core.screen.FieldFormat;

/**
 * A single input/output field parsed from the 5250 data stream.
 */
public interface ScreenField {

    int getStartRow();

    int getStartCol();

    int getLength();

    CellAttribute getAttribute();

    FieldFormat getFormat();

    String getValue();

    boolean isProtected();

    boolean isNumeric();

    boolean isModified();
}
