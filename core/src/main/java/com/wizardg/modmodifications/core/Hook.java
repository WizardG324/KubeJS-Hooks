package com.wizardg.modmodifications.core;

// One script-declared change. `at` picks one match in the method, counted from 1, and 0 means all of them
public record Hook(Kind kind, String method, Object detail, Object replacement, String id, String source, int at) {
    // `detail` is the called method for CALL and AFTER_CALL, and the original value for CONSTANT and REPLACE
    public enum Kind { BEFORE, AFTER, CALL, AFTER_CALL, CONSTANT, REPLACE }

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
            case CONSTANT -> "constant " + detail + " '" + id + "'";
            case REPLACE -> "replace " + detail + " with " + replacement;
        };
        return what + (at > 0 ? " at " + at : "") + " (" + source + ")";
    }
}
