package com.wizardg.mmtest;

// The class SelfCheck modifies
public class Sample {
    public double power;
    public int capacity = 1000;
    public static final String LABEL = new String("old label");

    public static long total;
    public String tag = "a";

    public String fields(Sample other, int x) {
        total += x;
        other.capacity = capacity + x;
        other.tag = tag + x;

        return other.capacity + tag + other.tag + total;
    }

    public String describe(boolean on) {
        float rate = 0.1f;
        long big = 5_000_000_000L;
        String prefix = on ? "on" : "off";

        return prefix + rate + big;
    }

    public void addPower(double value) {
        power += value;
    }

    public int insert(int slot, String item, long amount, boolean simulate) {
        if (item.isEmpty()) return 0;

        for (int i = 0; i < 2; i++) {
            if (!simulate) addPower(amount);
        }

        return slot + (int) amount;
    }

    public long twice(int x) {
        long first = scale(x, 10);
        long second = scale(x, 10);

        return first * 1000 + second + 10;
    }

    private static long scale(int x, double by) {
        return (long) (x * by);
    }

    public static String join(String a, char b, float c) {
        return a + b + c;
    }

    public int pick(int a, int b) {
        int zero = 0;
        return a + b + zero;
    }

    public Integer boxed() {
        return 1;
    }

    public String name() {
        return "name";
    }

    public int bad() {
        return 5;
    }

    @Override
    public String toString() {
        return super.toString().isEmpty() ? "" : "sample";
    }
}
