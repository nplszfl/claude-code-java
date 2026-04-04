package com.claude.codegen.tools;

import java.util.Map;
import java.util.function.Function;

/**
 * 工具Schema定义
 */
public class ToolSchema<T> {
    private String name;
    private String description;
    private Map<String, Object> inputSchema;
    private Function<T, java.util.List<com.claude.codegen.types.ContentBlock>> executor;
    
    public ToolSchema() {}
    
    public ToolSchema(String name, String description, Map<String, Object> inputSchema,
                      Function<T, java.util.List<com.claude.codegen.types.ContentBlock>> executor) {
        this.name = name;
        this.description = description;
        this.inputSchema = inputSchema;
        this.executor = executor;
    }
    
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public Map<String, Object> getInputSchema() { return inputSchema; }
    public void setInputSchema(Map<String, Object> inputSchema) { this.inputSchema = inputSchema; }
    public Function<T, java.util.List<com.claude.codegen.types.ContentBlock>> getExecutor() { return executor; }
    public void setExecutor(Function<T, java.util.List<com.claude.codegen.types.ContentBlock>> executor) { this.executor = executor; }
    
    @SuppressWarnings("unchecked")
    public java.util.List<com.claude.codegen.types.ContentBlock> execute(Object args) {
        return executor.apply((T) args);
    }
    
    public static <T> ToolSchemaBuilder<T> builder() { return new ToolSchemaBuilder<>(); }
    
    public static class ToolSchemaBuilder<T> {
        private String name;
        private String description;
        private Map<String, Object> inputSchema;
        private Function<T, java.util.List<com.claude.codegen.types.ContentBlock>> executor;
        
        public ToolSchemaBuilder<T> name(String name) { this.name = name; return this; }
        public ToolSchemaBuilder<T> description(String description) { this.description = description; return this; }
        public ToolSchemaBuilder<T> inputSchema(Map<String, Object> inputSchema) { this.inputSchema = inputSchema; return this; }
        public ToolSchemaBuilder<T> executor(Function<T, java.util.List<com.claude.codegen.types.ContentBlock>> executor) { this.executor = executor; return this; }
        public ToolSchema<T> build() { return new ToolSchema<>(name, description, inputSchema, executor); }
    }
}