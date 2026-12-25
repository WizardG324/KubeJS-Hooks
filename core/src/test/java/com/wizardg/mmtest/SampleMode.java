package com.wizardg.mmtest;

import java.util.HashMap;
import java.util.Map;

// The enum SelfCheck adds values to
public enum SampleMode {
    SLOW(10, 0.5f, false, 'a', "slow"), FAST(20, 1f, true, 'b', "fast");

    public static final Map<String, SampleMode> BY_NAME = new HashMap<>();

    static {
        for (SampleMode mode : values()) BY_NAME.put(mode.name(), mode);
    }

    private final long cost;
    private final float speed;
    private final boolean loud;
    private final char key;
    private final String label;

    SampleMode() {
        this(1, 1f, false, '-', "none");
    }

    SampleMode(long cost, float speed, boolean loud, char key, String label) {
        this.cost = cost;
        this.speed = speed;
        this.loud = loud;
        this.key = key;
        this.label = label;
    }

    public String describe() {
        return cost + " " + speed + " " + loud + " " + key + " " + label;
    }

    public enum Abstract {
        A {
            @Override
            void run() {
            }
        };

        abstract void run();
    }
}
