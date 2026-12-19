package com.carmatch.util;

import com.carmatch.enums.CarType;
import com.carmatch.enums.FuelType;
import com.carmatch.enums.TransmissionType;
import com.carmatch.enums.UsageType;

/** How enum values are written in text for users. A new enum value does not compile until it has a label. */
public final class DisplayLabels {

    private static final String NO_PREFERENCE = "No preference";

    private DisplayLabels() {}

    public static String of(CarType type) {
        return switch (type) {
            case SEDAN -> "Sedan";
            case SUV -> "SUV";
            case HATCHBACK -> "Hatchback";
            case COUPE -> "Coupe";
            case TRUCK -> "Truck";
            case VAN -> "Van or MPV";
            case NO_PREFERENCE -> NO_PREFERENCE;
        };
    }

    public static String of(FuelType fuel) {
        return switch (fuel) {
            case PETROL -> "Petrol";
            case DIESEL -> "Diesel";
            case ELECTRIC -> "Electric";
            case HYBRID -> "Hybrid";
            case NO_PREFERENCE -> NO_PREFERENCE;
        };
    }

    public static String of(TransmissionType transmission) {
        return switch (transmission) {
            case MANUAL -> "Manual";
            case AUTOMATIC -> "Automatic";
            case NO_PREFERENCE -> NO_PREFERENCE;
        };
    }

    public static String of(UsageType usage) {
        return switch (usage) {
            case CITY -> "City";
            case HIGHWAY -> "Highway";
            case MIXED -> "Mixed";
        };
    }
}
