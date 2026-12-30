package com.wizardg.modmodifications.core;

import java.util.List;

// One script-declared change. `at` picks one match in the method, counted from 1, and 0 means all of them
public record Hook(Kind kind, String method, Object detail, Object replacement, String id, String source, int at) {
    // For ENUM_VALUE, `method` is the new value's name and `detail` the list of values for its constructor
    // `detail` is the called method for CALL and AFTER_CALL, the field's name for READ_FIELD and WRITE_FIELD,
    // and the original value for CONSTANT and REPLACE
    public enum Kind { BEFORE, AFTER, CALL, AFTER_CALL, READ_FIELD, WRITE_FIELD, CONSTANT, REPLACE, ENUM_VALUE }

    Hook withAt(int newAt) {
        return new Hook(kind, method, detail, replacement, id, source, newAt);
    }

    static boolean matches(String wanted, String name, String desc) {
        return wanted.indexOf('(') < 0 ? wanted.equals(name) : wanted.equals(name + desc);
    }

    @Override
    public String toString() {
        String what = switch (kind) {
            case BEFORE, AFTER -> kind.name().toLowerCase() + " '" + id + "'";
            case CALL -> "call " + detail + " '" + id + "'";
            case AFTER_CALL -> "afterCall " + detail + " '" + id + "'";
            case READ_FIELD -> "readField " + detail + " '" + id + "'";
            case WRITE_FIELD -> "writeField " + detail + " '" + id + "'";
            case CONSTANT -> "constant " + detail + " '" + id + "'";
            case REPLACE -> "replace " + detail + " with " + replacement;
            case ENUM_VALUE -> "new enum value" + (((List<?>) detail).isEmpty() ? "" : " " + detail);
        };
        return what + (at > 0 ? " at " + at : "") + " (" + source + ")";
    }
}
