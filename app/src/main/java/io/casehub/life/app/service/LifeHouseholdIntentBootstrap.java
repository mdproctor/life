package io.casehub.life.app.service;

import io.casehub.platform.api.nlp.AtomicIntent;
import io.casehub.platform.api.nlp.IntentRegistry;
import io.casehub.platform.api.nlp.ToolMapping;
import io.casehub.platform.api.nlp.ToolMappingRegistry;
import io.casehub.template.registry.TemplateDefinition;
import io.casehub.template.registry.TemplateNamespace;
import io.casehub.template.registry.UnifiedTemplateRegistry;
import io.casehub.yaml.core.resolver.VariableConstraint;
import io.quarkus.runtime.Startup;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.util.LinkedHashMap;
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
                                         DashboardService dashboardService,
                                         UnifiedTemplateRegistry templateRegistry) {
        registerFinanceIntents(intentRegistry, toolMappingRegistry, directInvoker, dashboardService);
        registerMaintenanceIntents(intentRegistry, toolMappingRegistry);
        registerCalendarIntents(intentRegistry, toolMappingRegistry);
        registerFinanceTemplates(templateRegistry);
        registerMaintenanceTemplates(templateRegistry);
        registerCalendarTemplates(templateRegistry);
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

    private void registerFinanceTemplates(UnifiedTemplateRegistry registry) {
        var templates = new LinkedHashMap<String, TemplateDefinition>();
        templates.put("check-balance", TemplateDefinition.builder("check-balance")
                .pattern("check my balance")
                .pattern("what is my balance")
                .pattern("show my balance")
                .build());
        templates.put("pay-bill", TemplateDefinition.builder("pay-bill")
                .pattern("pay the ${billType} bill")
                .pattern("pay my ${billType} bill")
                .variable("billType", VariableConstraint.string())
                .build());
        templates.put("transfer-funds", TemplateDefinition.builder("transfer-funds")
                .pattern("transfer ${amount} from ${fromAccount} to ${toAccount}")
                .pattern("move ${amount} from ${fromAccount} to ${toAccount}")
                .pattern("send ${amount} from ${fromAccount} to ${toAccount}")
                .variable("amount", VariableConstraint.string())
                .variable("fromAccount", VariableConstraint.string())
                .variable("toAccount", VariableConstraint.string())
                .build());
        registry.register(new TemplateNamespace(NS_FINANCE, templates));
    }

    private void registerMaintenanceTemplates(UnifiedTemplateRegistry registry) {
        var templates = new LinkedHashMap<String, TemplateDefinition>();
        templates.put("schedule-repair", TemplateDefinition.builder("schedule-repair")
                .pattern("schedule a repair for ${description}")
                .pattern("book a repair for ${description}")
                .variable("description", VariableConstraint.string())
                .build());
        templates.put("check-maintenance", TemplateDefinition.builder("check-maintenance")
                .pattern("check maintenance")
                .pattern("show maintenance tasks")
                .pattern("what maintenance is pending")
                .build());
        registry.register(new TemplateNamespace(NS_MAINTENANCE, templates));
    }

    private void registerCalendarTemplates(UnifiedTemplateRegistry registry) {
        var templates = new LinkedHashMap<String, TemplateDefinition>();
        templates.put("check-schedule", TemplateDefinition.builder("check-schedule")
                .pattern("check my schedule")
                .pattern("what is on my calendar")
                .pattern("show my schedule")
                .build());
        templates.put("add-event", TemplateDefinition.builder("add-event")
                .pattern("add ${title} on ${date}")
                .pattern("schedule ${title} on ${date}")
                .variable("title", VariableConstraint.string())
                .variable("date", VariableConstraint.string())
                .build());
        registry.register(new TemplateNamespace(NS_CALENDAR, templates));
    }
}
