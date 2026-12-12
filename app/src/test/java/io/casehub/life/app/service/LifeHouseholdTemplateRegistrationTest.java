package io.casehub.life.app.service;

import io.casehub.platform.api.nlp.CalibrationState;
import io.casehub.platform.api.nlp.CalibrationStore;
import io.casehub.platform.api.nlp.ConfidenceScore;
import io.casehub.platform.api.nlp.IntentResolution;
import io.casehub.platform.nlp.intent.InMemoryToolMappingRegistry;
import io.casehub.platform.nlp.intent.TemplateBackedIntentNormaliser;
import io.casehub.template.registry.InMemoryTemplateRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class LifeHouseholdTemplateRegistrationTest {

    private InMemoryTemplateRegistry templateRegistry;
    private TemplateBackedIntentNormaliser normaliser;

    @BeforeEach
    void setUp() {
        templateRegistry = new InMemoryTemplateRegistry();
        var intentRegistry = new LifeHouseholdIntentBootstrapTest.SimpleIntentRegistry();
        var toolMappingRegistry = new InMemoryToolMappingRegistry();
        var directInvoker = new DirectInvoker();
        CalibrationStore calibrationStore = new CalibrationStore() {
            @Override public void recordOutcome(String ns, ConfidenceScore.ConfidenceBand band, boolean correct) {}
            @Override public CalibrationState current(String ns) { return CalibrationState.defaults(); }
        };

        new LifeHouseholdIntentBootstrap(intentRegistry, toolMappingRegistry,
                directInvoker, null, templateRegistry);

        normaliser = new TemplateBackedIntentNormaliser(templateRegistry, calibrationStore);
    }

    @Test
    void registersFinanceNamespace() {
        assertTrue(templateRegistry.namespaces().contains("household:finance"));
    }

    @Test
    void registersMaintenanceNamespace() {
        assertTrue(templateRegistry.namespaces().contains("household:maintenance"));
    }

    @Test
    void registersCalendarNamespace() {
        assertTrue(templateRegistry.namespaces().contains("household:calendar"));
    }

    @Test
    void resolvesCheckBalance() {
        IntentResolution result = normaliser.resolve("check my balance", "household:finance");
        assertInstanceOf(IntentResolution.Resolved.class, result);
        var resolved = (IntentResolution.Resolved) result;
        assertEquals("check-balance", resolved.intent().name());
    }

    @Test
    void resolvesPayBillWithExtractedFields() {
        IntentResolution result = normaliser.resolve("pay the electricity bill", "household:finance");
        assertInstanceOf(IntentResolution.Resolved.class, result);
        var resolved = (IntentResolution.Resolved) result;
        assertEquals("pay-bill", resolved.intent().name());
        assertEquals("electricity", resolved.extractedFields().get("billType"));
    }

    @Test
    void resolvesTransferFunds() {
        IntentResolution result = normaliser.resolve(
                "transfer 500 from savings to checking", "household:finance");
        assertInstanceOf(IntentResolution.Resolved.class, result);
        var resolved = (IntentResolution.Resolved) result;
        assertEquals("transfer-funds", resolved.intent().name());
        assertEquals("500", resolved.extractedFields().get("amount"));
        assertEquals("savings", resolved.extractedFields().get("fromAccount"));
        assertEquals("checking", resolved.extractedFields().get("toAccount"));
    }

    @Test
    void resolvesScheduleRepair() {
        IntentResolution result = normaliser.resolve(
                "schedule a repair for leaky faucet", "household:maintenance");
        assertInstanceOf(IntentResolution.Resolved.class, result);
        var resolved = (IntentResolution.Resolved) result;
        assertEquals("schedule-repair", resolved.intent().name());
        assertEquals("leaky faucet", resolved.extractedFields().get("description"));
    }

    @Test
    void resolvesCheckMaintenance() {
        IntentResolution result = normaliser.resolve(
                "check maintenance", "household:maintenance");
        assertInstanceOf(IntentResolution.Resolved.class, result);
        var resolved = (IntentResolution.Resolved) result;
        assertEquals("check-maintenance", resolved.intent().name());
    }

    @Test
    void resolvesCheckSchedule() {
        IntentResolution result = normaliser.resolve(
                "check my schedule", "household:calendar");
        assertInstanceOf(IntentResolution.Resolved.class, result);
        var resolved = (IntentResolution.Resolved) result;
        assertEquals("check-schedule", resolved.intent().name());
    }

    @Test
    void resolvesAddEvent() {
        IntentResolution result = normaliser.resolve(
                "add dentist appointment on friday", "household:calendar");
        assertInstanceOf(IntentResolution.Resolved.class, result);
        var resolved = (IntentResolution.Resolved) result;
        assertEquals("add-event", resolved.intent().name());
        assertEquals("dentist appointment", resolved.extractedFields().get("title"));
        assertEquals("friday", resolved.extractedFields().get("date"));
    }

    @Test
    void unresolvedForUnknownText() {
        IntentResolution result = normaliser.resolve(
                "tell me a joke", "household:finance");
        assertInstanceOf(IntentResolution.OutOfScope.class, result);
    }

    @Test
    void alternativePhrasingsMatch() {
        assertInstanceOf(IntentResolution.Resolved.class,
                normaliser.resolve("what is my balance", "household:finance"));
        assertInstanceOf(IntentResolution.Resolved.class,
                normaliser.resolve("show my balance", "household:finance"));
        assertInstanceOf(IntentResolution.Resolved.class,
                normaliser.resolve("pay my electricity bill", "household:finance"));
        assertInstanceOf(IntentResolution.Resolved.class,
                normaliser.resolve("book a repair for broken window", "household:maintenance"));
        assertInstanceOf(IntentResolution.Resolved.class,
                normaliser.resolve("show my schedule", "household:calendar"));
        assertInstanceOf(IntentResolution.Resolved.class,
                normaliser.resolve("schedule meeting on monday", "household:calendar"));
    }
}
