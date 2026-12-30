package com.wizardg.mmtest;

// A small machine whose fields the scripts hook
public final class Machine {
    private static int globalSpeed = 1;
    private int progress;

    int tick() {
        progress = progress + globalSpeed;
        return progress;
    }

    static int staticTick() {
        return globalSpeed;
    }
}
