package com.carmatch.seed;

import com.carmatch.enums.*;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/** Checks the seed catalog, which is the single source for the V2 migration. */
class CarsCatalogTest {

    private static final String HEADER = "slug,brand,model,year,price,fuelType,transmission,"
            + "carType,seatingCapacity,usageType,mileage,description";
    // Eleven plain columns, then a quoted description with no quotes inside it.
    private static final Pattern ROW = Pattern.compile("([^,\"]*,){11}\"[^\"]+\"");

    private record Row(String slug, String brand, String model, int year, double price,
                       FuelType fuel, TransmissionType transmission, CarType type,
                       int seats, UsageType usage, Double mileage, String description) {}

    private static final List<Row> ROWS = new ArrayList<>();

    @BeforeAll
    static void load() throws Exception {
        try (InputStream in = CarsCatalogTest.class.getResourceAsStream("/db/seed/cars-catalog.csv")) {
            assertNotNull(in, "catalog file is missing");
            List<String> lines = new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().toList();
            assertEquals(HEADER, lines.get(0));
            for (String line : lines.subList(1, lines.size())) {
                Matcher m = ROW.matcher(line);
                assertTrue(m.matches(), "badly formed row: " + line);
                String[] c = line.split(",", 12);
                // valueOf throws on any value that is not a real enum constant
                ROWS.add(new Row(c[0], c[1], c[2], Integer.parseInt(c[3]), Double.parseDouble(c[4]),
                        FuelType.valueOf(c[5]), TransmissionType.valueOf(c[6]), CarType.valueOf(c[7]),
                        Integer.parseInt(c[8]), UsageType.valueOf(c[9]),
                        c[10].isEmpty() ? null : Double.valueOf(c[10]),
                        c[11].substring(1, c[11].length() - 1)));
            }
        }
    }

    @Test
    void hasFiftyUniqueCars() {
        assertEquals(50, ROWS.size());
        assertEquals(50, ROWS.stream().map(Row::slug).distinct().count());
        assertEquals(50, ROWS.stream().map(r -> r.brand() + "|" + r.model()).distinct().count());
    }

    @Test
    void everyRowIsUsable() {
        for (Row r : ROWS) {
            assertTrue(r.slug().matches("[a-z0-9]+(-[a-z0-9]+)*"), r.slug());
            assertFalse(r.brand().isBlank() || r.model().isBlank(), r.slug());
            assertTrue(r.year() >= 1900 && r.year() <= 2030, r.slug());
            assertTrue(r.price() > 0, r.slug());
            assertTrue(r.seats() >= 1 && r.seats() <= 10, r.slug());
            assertNotEquals(FuelType.NO_PREFERENCE, r.fuel(), r.slug());
            assertNotEquals(TransmissionType.NO_PREFERENCE, r.transmission(), r.slug());
            assertNotEquals(CarType.NO_PREFERENCE, r.type(), r.slug());
            assertTrue(r.mileage() == null || (r.mileage() > 0 && r.mileage() < 40), r.slug());
            assertTrue(r.description().contains(" - "), r.slug() + " has no variant");
            if (r.fuel() == FuelType.ELECTRIC) {
                assertNull(r.mileage(), r.slug() + " is electric, so km/l does not apply");
            }
        }
    }

    @Test
    void everyQuestionnaireAnswerHasAtLeastThreeCars() {
        Map<String, Predicate<Row>> answers = new LinkedHashMap<>();
        answers.put("UNDER_500K", r -> r.price() < 500_000);
        answers.put("500K_TO_1M", r -> r.price() >= 500_000 && r.price() < 1_000_000);
        answers.put("1M_TO_2M", r -> r.price() >= 1_000_000 && r.price() < 2_000_000);
        answers.put("ABOVE_2M", r -> r.price() >= 2_000_000);
        for (FuelType f : FuelType.values())
            if (f != FuelType.NO_PREFERENCE) answers.put(f.name(), r -> r.fuel() == f);
        for (CarType t : CarType.values())
            if (t != CarType.NO_PREFERENCE) answers.put(t.name(), r -> r.type() == t);
        for (TransmissionType t : TransmissionType.values())
            if (t != TransmissionType.NO_PREFERENCE) answers.put(t.name(), r -> r.transmission() == t);
        for (UsageType u : UsageType.values()) answers.put(u.name(), r -> r.usage() == u);
        for (int seats : new int[]{2, 4, 5, 7}) answers.put(seats + " seats", r -> r.seats() >= seats);

        answers.forEach((answer, matches) -> {
            long count = ROWS.stream().filter(matches).count();
            assertTrue(count >= 3, answer + " has only " + count + " matching cars");
        });
    }
}
