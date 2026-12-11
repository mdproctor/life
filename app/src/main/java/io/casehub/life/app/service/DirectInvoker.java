package io.casehub.life.app.service;

import jakarta.enterprise.context.ApplicationScoped;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

@ApplicationScoped
public class DirectInvoker {

    private final ConcurrentHashMap<String, Function<Map<String, String>, Object>> invokers =
            new ConcurrentHashMap<>();

    public void register(String toolName, Function<Map<String, String>, Object> invoker) {
        Objects.requireNonNull(toolName, "toolName");
        Objects.requireNonNull(invoker, "invoker");
        invokers.put(toolName, invoker);
    }

    public Object invoke(String toolName, Map<String, String> params) {
        var invoker = invokers.get(toolName);
        if (invoker == null) {
            throw new IllegalArgumentException("No direct invoker for tool: " + toolName);
        }
        return invoker.apply(params);
    }

    public boolean hasInvoker(String toolName) {
        return invokers.containsKey(toolName);
    }
}
