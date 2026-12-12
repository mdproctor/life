package io.casehub.life.app.service;

import io.casehub.platform.api.nlp.IntentNormaliser;
import io.casehub.platform.api.nlp.IntentResolution;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

@QuarkusTest
class LifeHouseholdTemplateCdiTest {

    @Inject
    IntentNormaliser normaliser;

    @Test
    void checkBalanceResolvesViaCdi() {
        IntentResolution result = normaliser.resolve("check my balance", "household:finance");
        assertInstanceOf(IntentResolution.Resolved.class, result);
        var resolved = (IntentResolution.Resolved) result;
        assertEquals("check-balance", resolved.intent().name());
        assertEquals("household:finance", resolved.intent().namespace());
    }

    @Test
    void payBillExtractsFieldsViaCdi() {
        IntentResolution result = normaliser.resolve("pay the electricity bill", "household:finance");
        assertInstanceOf(IntentResolution.Resolved.class, result);
        var resolved = (IntentResolution.Resolved) result;
        assertEquals("pay-bill", resolved.intent().name());
        assertEquals("electricity", resolved.extractedFields().get("billType"));
    }

    @Test
    void scheduleRepairResolvesViaCdi() {
        IntentResolution result = normaliser.resolve(
                "schedule a repair for leaky faucet", "household:maintenance");
        assertInstanceOf(IntentResolution.Resolved.class, result);
        var resolved = (IntentResolution.Resolved) result;
        assertEquals("schedule-repair", resolved.intent().name());
    }

    @Test
    void checkScheduleResolvesViaCdi() {
        IntentResolution result = normaliser.resolve("check my schedule", "household:calendar");
        assertInstanceOf(IntentResolution.Resolved.class, result);
        assertEquals("check-schedule", ((IntentResolution.Resolved) result).intent().name());
    }

    @Test
    void unknownTextIsOutOfScope() {
        IntentResolution result = normaliser.resolve("tell me a joke", "household:finance");
        assertInstanceOf(IntentResolution.OutOfScope.class, result);
    }
}
