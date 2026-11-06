package com.example.demo.service;

import com.example.demo.model.Trip;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

/** Ledger currency is derived predictably even before the first expense is entered. */
class ExpenseCurrencyBoundaryMatrixTest {
    @Test void emptyLedgerMapsSupportedBudgetSymbolsToCurrencyCodes() {
        Map<String,String> examples = new LinkedHashMap<>();
        examples.put("A$10", "AUD"); examples.put("NZ$10", "NZD"); examples.put("C$10", "CAD");
        examples.put("S$10", "SGD"); examples.put("$10", "USD"); examples.put("€10", "EUR");
        examples.put("£10", "GBP"); examples.put("¥10", "JPY"); examples.put("฿10", "THB");
        examples.put("Rp10", "IDR"); examples.put("Unspecified", "AUD");
        for (var e : examples.entrySet()) {
            String currency = ReflectionTestUtils.invokeMethod(null, ExpenseService.class, "ledgerCurrency",
                    List.of(), Trip.builder().budget(e.getKey()).build());
            assertEquals(e.getValue(), currency);
        }
        assertEquals("AUD", ReflectionTestUtils.invokeMethod(null, ExpenseService.class,
                "ledgerCurrency", List.of(), Trip.builder().build()));
    }

    @Test void settlementClassificationAndCurrencyNormalizationHandleInvalidValues() {
        assertEquals(true, ReflectionTestUtils.invokeMethod(null, ExpenseService.class, "isSettlement", " settlement "));
        assertEquals(false, ReflectionTestUtils.invokeMethod(null, ExpenseService.class, "isSettlement", "FOOD"));
        assertEquals(false, ReflectionTestUtils.invokeMethod(null, ExpenseService.class, "isSettlement", (Object)null));
        assertEquals("AUD", ReflectionTestUtils.invokeMethod(null, ExpenseService.class, "normalizeCurrency", " aud "));
        assertThrows(IllegalArgumentException.class, () -> ReflectionTestUtils.invokeMethod(null,
                ExpenseService.class, "normalizeCurrency", "not-a-currency"));
    }
}
