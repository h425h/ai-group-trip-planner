package com.example.demo.service;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

/** Exhaustive boundaries for the AI preview schema, including non-finite and out-of-range values. */
class DayQuickActionParsingMatrixTest {
    private static <T> T call(String method, Map<String,Object> row, Object... args) {
        Object[] invocation = new Object[args.length + 1];
        invocation[0] = row;
        System.arraycopy(args, 0, invocation, 1, args.length);
        return ReflectionTestUtils.invokeMethod(null, DayQuickActionService.class, method, invocation);
    }
    @Test void requiredNamesTrimButRejectBlankNonStringAndOversizedFields() {
        Map<String,Object> row = new HashMap<>();
        row.put("name", "  Museum  ");
        assertEquals("Museum", call("requiredText", row, "name", 80));
        row.put("name", " ");
        assertThrows(IllegalArgumentException.class, () -> call("requiredText", row, "name", 80));
        row.put("name", "x".repeat(81));
        assertThrows(IllegalArgumentException.class, () -> call("requiredText", row, "name", 80));
        row.put("name", 500);
        assertThrows(IllegalArgumentException.class, () -> call("requiredText", row, "name", 80));
        row.remove("name");
        assertThrows(IllegalArgumentException.class, () -> call("requiredText", row, "name", 80));
        row.put("note", "   ");
        assertEquals("", call("requiredText", row, "note", 500));
        row.put("note", "a".repeat(501));
        assertThrows(IllegalArgumentException.class, () -> call("requiredText", row, "note", 500));
    }

    @Test void requiredIntegerMustBeIntegralAndWithinBounds() {
        Map<String,Object> row = new HashMap<>();
        row.put("duration", 1);
        assertEquals(1, (int)call("requiredInt", row, "duration", 1, 1440));
        row.put("duration", 1440);
        assertEquals(1440, (int)call("requiredInt", row, "duration", 1, 1440));
        for (Object invalid : Arrays.asList(null,"one", 0, 1441, 1.2, -3, Double.NaN, Double.POSITIVE_INFINITY)) {
            if (invalid == null) row.remove("duration"); else row.put("duration", invalid);
            assertThrows(IllegalArgumentException.class, () -> call("requiredInt", row, "duration", 1, 1440));
        }
    }

    @Test void pricesRejectNegativeHugeNonNumericAndNonFiniteAmounts() {
        Map<String,Object> row = new HashMap<>();
        row.put("cost", 0.0);assertEquals(0.0, (double)call("requiredDouble", row, "cost", 0.0, 1_000_000.0));
        row.put("cost", 1_000_000.0);assertEquals(1_000_000.0, (double)call("requiredDouble", row, "cost", 0.0, 1_000_000.0));
        for (Object invalid : Arrays.asList(null,"free", -1.0, 1_000_000.01, Double.NaN, Double.POSITIVE_INFINITY,
                Double.NEGATIVE_INFINITY)) {
            if (invalid == null) row.remove("cost"); else row.put("cost", invalid);
            assertThrows(IllegalArgumentException.class, () -> call("requiredDouble", row, "cost", 0.0, 1_000_000.0));
        }
    }

    @Test void optionalCoordinatesAllowMissingDataButEnforceGeographicalBounds() {
        Map<String,Object> row = new HashMap<>();
        assertNull(call("optionalCoordinate", row, "latitude", -90.0, 90.0));
        for (Object valid : List.of(-90.0, 0.0, 90.0)) {
            row.put("latitude", valid);
            assertEquals(valid, call("optionalCoordinate", row, "latitude", -90.0, 90.0));
        }
        for (Object invalid : List.of(-90.001, 90.001, "south", Double.NaN, Double.POSITIVE_INFINITY)) {
            row.put("latitude", invalid);
            assertThrows(IllegalArgumentException.class, () -> call("optionalCoordinate", row, "latitude", -90.0, 90.0));
        }
        row.put("longitude", 180.0);
        assertEquals(180.0, (double)call("optionalCoordinate", row, "longitude", -180.0, 180.0));
        row.put("longitude", -181.0);
        assertThrows(IllegalArgumentException.class, () -> call("optionalCoordinate", row, "longitude", -180.0, 180.0));
    }
}
