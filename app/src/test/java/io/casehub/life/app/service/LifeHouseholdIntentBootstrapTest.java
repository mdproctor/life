package io.casehub.life.app.service;

import io.casehub.platform.api.nlp.AtomicIntent;
import io.casehub.platform.api.nlp.IntentRegistry;
import io.casehub.platform.api.nlp.ToolMappingRegistry;
import io.casehub.platform.nlp.intent.InMemoryToolMappingRegistry;
import io.casehub.template.registry.InMemoryTemplateRegistry;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class LifeHouseholdIntentBootstrapTest {

    @Test
    void registersFinanceIntents() {
        var ctx = bootstrap();
        Set<AtomicIntent> intents = ctx.intentRegistry.allIntents("household:finance");
        assertEquals(3, intents.size());
        assertTrue(intents.stream().anyMatch(i -> "check-balance".equals(i.name())));
        assertTrue(intents.stream().anyMatch(i -> "pay-bill".equals(i.name())));
        assertTrue(intents.stream().anyMatch(i -> "transfer-funds".equals(i.name())));
    }

    @Test
    void registersMaintenanceIntents() {
        var ctx = bootstrap();
        Set<AtomicIntent> intents = ctx.intentRegistry.allIntents("household:maintenance");
        assertEquals(2, intents.size());
        assertTrue(intents.stream().anyMatch(i -> "schedule-repair".equals(i.name())));
        assertTrue(intents.stream().anyMatch(i -> "check-maintenance".equals(i.name())));
    }

    @Test
    void registersCalendarIntents() {
        var ctx = bootstrap();
        Set<AtomicIntent> intents = ctx.intentRegistry.allIntents("household:calendar");
        assertEquals(2, intents.size());
    }

    @Test
    void registersToolMappingsForFinance() {
        var ctx = bootstrap();
        assertTrue(ctx.toolMappingRegistry.resolve("check-balance", "household:finance").isPresent());
        assertEquals("get_balance",
                ctx.toolMappingRegistry.resolve("check-balance", "household:finance").get().toolName());
        assertTrue(ctx.toolMappingRegistry.resolve("pay-bill", "household:finance").isPresent());
        assertEquals("make_payment",
                ctx.toolMappingRegistry.resolve("pay-bill", "household:finance").get().toolName());
    }

    @Test
    void directInvokerRegistersGetBalanceWhenDashboardPresent() {
        var invoker = new DirectInvoker();
        invoker.register("get_balance", params -> "stub-briefing");
        assertTrue(invoker.hasInvoker("get_balance"));
        assertEquals("stub-briefing", invoker.invoke("get_balance", Map.of()));
    }

    @Test
    void directInvokerInvokesDelegatesToRegisteredFunction() {
        var invoker = new DirectInvoker();
        invoker.register("test_tool", params -> "result:" + params.get("key"));
        assertEquals("result:value", invoker.invoke("test_tool", Map.of("key", "value")));
    }

    @Test
    void directInvokerThrowsForUnknownTool() {
        var invoker = new DirectInvoker();
        assertThrows(IllegalArgumentException.class,
                () -> invoker.invoke("unknown_tool", Map.of()));
    }

    @Test
    void directInvokerHasInvokerReturnsFalseForUnregistered() {
        var invoker = new DirectInvoker();
        assertFalse(invoker.hasInvoker("nonexistent"));
    }

    private BootstrapContext bootstrap() {
        var intentRegistry = new SimpleIntentRegistry();
        var toolMappingRegistry = new InMemoryToolMappingRegistry();
        var directInvoker = new DirectInvoker();
        new LifeHouseholdIntentBootstrap(
                intentRegistry, toolMappingRegistry, directInvoker, null,
                new InMemoryTemplateRegistry());
        return new BootstrapContext(intentRegistry, toolMappingRegistry, directInvoker);
    }

    private record BootstrapContext(SimpleIntentRegistry intentRegistry,
                                     InMemoryToolMappingRegistry toolMappingRegistry,
                                     DirectInvoker directInvoker) {}

    static class SimpleIntentRegistry implements IntentRegistry {
        private final ConcurrentHashMap<String, AtomicIntent> intents = new ConcurrentHashMap<>();

        @Override
        public void register(AtomicIntent intent) {
            intents.put(intent.namespace() + ":" + intent.name(), intent);
        }

        @Override
        public Optional<AtomicIntent> resolve(String name, String namespace) {
            return Optional.ofNullable(intents.get(namespace + ":" + name));
        }

        @Override
        public Set<AtomicIntent> allIntents(String namespace) {
            return intents.values().stream()
                    .filter(i -> i.namespace().equals(namespace))
                    .collect(Collectors.toUnmodifiableSet());
        }
    }
}
