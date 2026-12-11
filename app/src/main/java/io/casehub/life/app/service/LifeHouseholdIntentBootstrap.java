package io.casehub.life.app.service;

import io.casehub.platform.api.nlp.AtomicIntent;
import io.casehub.platform.api.nlp.IntentRegistry;
import io.casehub.platform.api.nlp.ToolMapping;
import io.casehub.platform.api.nlp.ToolMappingRegistry;
import io.quarkus.runtime.Startup;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.util.Map;
import java.util.Set;

@ApplicationScoped
@Startup
public class LifeHouseholdIntentBootstrap {

    static final String NS_FINANCE = "household:finance";
    static final String NS_MAINTENANCE = "household:maintenance";
    static final String NS_CALENDAR = "household:calendar";

    @Inject
    public LifeHouseholdIntentBootstrap(IntentRegistry intentRegistry,
                                         ToolMappingRegistry toolMappingRegistry,
                                         DirectInvoker directInvoker,
                                         DashboardService dashboardService) {
        registerFinanceIntents(intentRegistry, toolMappingRegistry, directInvoker, dashboardService);
        registerMaintenanceIntents(intentRegistry, toolMappingRegistry);
        registerCalendarIntents(intentRegistry, toolMappingRegistry);
    }

    private void registerFinanceIntents(IntentRegistry intentRegistry,
                                         ToolMappingRegistry toolMappingRegistry,
                                         DirectInvoker directInvoker,
                                         DashboardService dashboardService) {
        intentRegistry.register(new AtomicIntent("check-balance", NS_FINANCE, Set.of()));
        toolMappingRegistry.register(new ToolMapping("check-balance", NS_FINANCE,
                "get_balance", Map.of()));
        if (dashboardService != null) {
            directInvoker.register("get_balance", params -> dashboardService.buildBriefing());
        }

        intentRegistry.register(new AtomicIntent("pay-bill", NS_FINANCE,
                Set.of("billType", "amount")));
        toolMappingRegistry.register(new ToolMapping("pay-bill", NS_FINANCE,
                "make_payment", Map.of("billType", "type")));

        intentRegistry.register(new AtomicIntent("transfer-funds", NS_FINANCE,
                Set.of("fromAccount", "toAccount", "amount")));
        toolMappingRegistry.register(new ToolMapping("transfer-funds", NS_FINANCE,
                "transfer_money", Map.of()));
    }

    private void registerMaintenanceIntents(IntentRegistry intentRegistry,
                                             ToolMappingRegistry toolMappingRegistry) {
        intentRegistry.register(new AtomicIntent("schedule-repair", NS_MAINTENANCE,
                Set.of("description")));
        toolMappingRegistry.register(new ToolMapping("schedule-repair", NS_MAINTENANCE,
                "create_repair_task", Map.of()));

        intentRegistry.register(new AtomicIntent("check-maintenance", NS_MAINTENANCE, Set.of()));
        toolMappingRegistry.register(new ToolMapping("check-maintenance", NS_MAINTENANCE,
                "list_maintenance_tasks", Map.of()));
    }

    private void registerCalendarIntents(IntentRegistry intentRegistry,
                                          ToolMappingRegistry toolMappingRegistry) {
        intentRegistry.register(new AtomicIntent("check-schedule", NS_CALENDAR, Set.of()));
        toolMappingRegistry.register(new ToolMapping("check-schedule", NS_CALENDAR,
                "get_schedule", Map.of()));

        intentRegistry.register(new AtomicIntent("add-event", NS_CALENDAR,
                Set.of("title", "date")));
        toolMappingRegistry.register(new ToolMapping("add-event", NS_CALENDAR,
                "create_calendar_event", Map.of()));
    }
}
