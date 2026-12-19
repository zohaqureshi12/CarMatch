package com.carmatch.util;

/** Rates with one decimal. Zero, not an error or NaN, when there is nothing to divide by. */
public final class Rates {

    private Rates() {}

    /** From 0 to 100. */
    public static double percent(long part, long whole) {
        return whole == 0 ? 0 : Math.round(part * 1000.0 / whole) / 10.0;
    }

    public static double average(long sum, long count) {
        return count == 0 ? 0 : Math.round(sum * 10.0 / count) / 10.0;
    }
}
