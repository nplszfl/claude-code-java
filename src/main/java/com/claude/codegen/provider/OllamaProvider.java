package com.claude.codegen.provider;

import com.claude.codegen.tools.ToolSchema;
import com.claude.codegen.types.*;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.*;
import java.util.*;
import java.util.function.Consumer;

/**
 * Ollama 本地大模型 Provider实现
 * 支持运行在本地的LLM（Llama, Mistral, Qwen等）
 * 文档: https://github.com/ollama/ollama
 */
public class OllamaProvider implements Provider {
    
    private static final java.util.logging.Logger log = 
        java.util.logging.Logger.getLogger(OllamaProvider.class.getName());
    
    private final String baseUrl;
    private final String defaultModel;
    private final int maxTokens;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final HttpClient httpClient = HttpClient.newHttpClient();
    
    private static final String OLLAMA_API_URL = "http://localhost:11434/api/chat";
    
    public OllamaProvider(Config config) {
        this.baseUrl = config.getBaseUrl() != null ? config.getBaseUrl() : OLLAMA_API_URL;
        this.defaultModel = config.getDefaultModel();
        this.maxTokens = config.getMaxTokens();
    }
    
    @Override
    public void complete(
        List<ConversationItem> conversation,
        String model,
        List<ToolSchema<?>> tools,
        Consumer<ProviderEvent> eventConsumer
    ) {
        try {
            List<Map<String, Object>> messages = toOllamaMessages(conversation);
            
            Map<String, Object> requestBody = new HashMap<>();
            requestBody.put("model", model != null ? model : defaultModel);
            requestBody.put("messages", messages);
            requestBody.put("stream", true);
            
            if (maxTokens > 0) {
                requestBody.put("options", Map.of("num_predict", maxTokens));
            }
            
            // Ollama支持工具（通过JSON Schema）
            if (tools != null && !tools.isEmpty()) {
                requestBody.put("tools", toOllamaTools(tools));
            }
            
            String jsonBody = objectMapper.writeValueAsString(requestBody);
            
            HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(jsonBody))
                .build();
            
            HttpResponse<java.io.InputStream> response = httpClient.send(request,
                HttpResponse.BodyHandlers.ofInputStream());
            
            if (response.statusCode() != 200) {
                String errorBody = new String(response.body().readAllBytes());
                eventConsumer.accept(new ProviderEvent.ErrorEvent("Ollama error: " + response.statusCode() + " - " + errorBody));
                return;
            }
            
            processStream(response.body(), eventConsumer);
            
        } catch (Exception e) {
            log.info("Error in Ollama complete: " + e.getMessage());
            eventConsumer.accept(new ProviderEvent.ErrorEvent(e.getMessage()));
        }
    }
    
    private void processStream(java.io.InputStream inputStream, Consumer<ProviderEvent> eventConsumer) {
        try (java.util.Scanner scanner = new java.util.Scanner(inputStream).useDelimiter("\\r?\\n")) {
            String line;
            int contentIndex = 0;
            String currentToolName = null;
            StringBuilder currentToolArgs = new StringBuilder();
            
            eventConsumer.accept(new ProviderEvent.StartMessage("assistant"));
            
            while (scanner.hasNext()) {
                line = scanner.next();
                
                try {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> chunk = objectMapper.readValue(line, Map.class);
                    
                    @SuppressWarnings("unchecked")
                    Map<String, Object> message = (Map<String, Object>) chunk.get("message");
                    if (message == null) continue;
                    
                    String content = (String) message.get("content");
                    if (content != null && !content.isEmpty()) {
                        eventConsumer.accept(new ProviderEvent.AddContentBlock(contentIndex,
                            new TextContent(contentIndex, "")));
                        eventConsumer.accept(new ProviderEvent.UpdateContentBlock(contentIndex, content, null));
                    }
                    
                    // 处理工具调用
                    @SuppressWarnings("unchecked")
                    Map<String, Object> toolCall = (Map<String, Object>) message.get("tool_calls");
                    if (toolCall != null) {
                        currentToolName = (String) toolCall.get("function");
                        @SuppressWarnings("unchecked")
                        Map<String, Object> args = (Map<String, Object>) toolCall.get("arguments");
                        if (args != null) {
                            currentToolArgs.append(objectMapper.writeValueAsString(args));
                        }
                        if (currentToolName != null) {
                            eventConsumer.accept(new ProviderEvent.AddContentBlock(contentIndex,
                                new ToolCallContent(contentIndex, "call_" + contentIndex, currentToolName, args)));
                        }
                    }
                    
                    Boolean done = (Boolean) chunk.get("done");
                    if (done != null && done) {
                        break;
                    }
                    
                } catch (Exception e) {
                    log.info("Failed to parse Ollama chunk: " + e.getMessage());
                }
            }
            
            eventConsumer.accept(new ProviderEvent.EndMessage());
            
        } catch (Exception e) {
            log.info("Error processing Ollama stream: " + e.getMessage());
        }
    }
    
    private List<Map<String, Object>> toOllamaMessages(List<ConversationItem> conversation) {
        List<Map<String, Object>> result = new ArrayList<>();
        
        for (ConversationItem item : conversation) {
            if (item instanceof Message msg) {
                Map<String, Object> message = new HashMap<>();
                message.put("role", msg.getRole() == Message.Role.system ? "system" : 
                    (msg.getRole() == Message.Role.user ? "user" : "assistant"));
                
                String content = msg.getContent().stream()
                    .filter(b -> b instanceof TextContent)
                    .map(b -> ((TextContent) b).getText())
                    .reduce("", String::concat);
                
                message.put("content", content);
                result.add(message);
                
            } else if (item instanceof ToolResult tr) {
                Map<String, Object> message = new HashMap<>();
                message.put("role", "tool");
                
                String outputText = tr.getOutput().stream()
                    .filter(b -> b instanceof TextContent)
                    .map(b -> ((TextContent) b).getText())
                    .reduce("", String::concat);
                
                message.put("content", outputText);
                result.add(message);
            }
        }
        
        return result;
    }
    
    private List<Map<String, Object>> toOllamaTools(List<ToolSchema<?>> tools) {
        return tools.stream()
            .map(t -> {
                Map<String, Object> tool = new HashMap<>();
                tool.put("type", "function");
                Map<String, Object> function = new HashMap<>();
                function.put("name", t.getName());
                function.put("description", t.getDescription());
                function.put("parameters", t.getInputSchema());
                tool.put("function", function);
                return tool;
            })
            .toList();
    }
    
    /**
     * 获取本地Ollama支持的模型列表
     */
    public List<String> listLocalModels() {
        try {
            HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:11434/api/tags"))
                .GET()
                .build();
            
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            
            if (response.statusCode() == 200) {
                @SuppressWarnings("unchecked")
                Map<String, Object> result = objectMapper.readValue(response.body(), Map.class);
                @SuppressWarnings("unchecked")
                List<Map<String, Object>> models = (List<Map<String, Object>>) result.get("models");
                return models.stream()
                    .map(m -> (String) m.get("name"))
                    .toList();
            }
        } catch (Exception e) {
            log.info("Failed to list Ollama models: " + e.getMessage());
        }
        return List.of();
    }
    
    @Override
    public List<String> getSupportedModels() {
        return List.of(
            "llama3",              // Llama 3
            "llama3:70b",          // Llama 3 70B
            "llama3.1",            // Llama 3.1
            "mistral",             // Mistral
            "mixtral",             // Mixtral
            "qwen2",               // Qwen2
            "qwen2.5",             // Qwen2.5
            "phi3",                // Phi-3
            "gemma",               // Gemma
            "command-r"            // Command R
        );
    }
    
    // 配置类
    public static class Config implements ProviderFactory.ProviderConfig {
        private String baseUrl;
        private String defaultModel = "llama3";
        private int maxTokens = 4096;
        
        public Config() {}
        
        public String getBaseUrl() { return baseUrl; }
        public void setBaseUrl(String baseUrl) { this.baseUrl = baseUrl; }
        public String getDefaultModel() { return defaultModel; }
        public void setDefaultModel(String defaultModel) { this.defaultModel = defaultModel; }
        public int getMaxTokens() { return maxTokens; }
        public void setMaxTokens(int maxTokens) { this.maxTokens = maxTokens; }
        
        public static ConfigBuilder builder() { return new ConfigBuilder(); }
        
        public static class ConfigBuilder {
            private String baseUrl;
            private String defaultModel = "llama3";
            private int maxTokens = 4096;
            
            public ConfigBuilder baseUrl(String baseUrl) { this.baseUrl = baseUrl; return this; }
            public ConfigBuilder defaultModel(String defaultModel) { this.defaultModel = defaultModel; return this; }
            public ConfigBuilder maxTokens(int maxTokens) { this.maxTokens = maxTokens; return this; }
            public Config build() {
                Config c = new Config();
                c.baseUrl = baseUrl;
                c.defaultModel = defaultModel;
                c.maxTokens = maxTokens;
                return c;
            }
        }
    }
}