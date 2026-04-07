package com.claude.codegen.provider;

import com.claude.codegen.tools.ToolSchema;
import com.claude.codegen.types.*;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.*;
import java.util.*;
import java.util.function.Consumer;

/**
 * Azure OpenAI Provider实现
 * 支持Azure部署的OpenAI模型
 * 文档: https://learn.microsoft.com/azure/ai-services/openai/
 */
public class AzureOpenAIProvider implements Provider {
    
    private static final java.util.logging.Logger log = 
        java.util.logging.Logger.getLogger(AzureOpenAIProvider.class.getName());
    
    private final String apiKey;
    private final String endpoint;
    private final String deploymentName;
    private final String apiVersion;
    private final int maxTokens;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final HttpClient httpClient = HttpClient.newHttpClient();
    
    public AzureOpenAIProvider(Config config) {
        this.apiKey = config.getApiKey();
        this.endpoint = config.getEndpoint();
        this.deploymentName = config.getDeploymentName();
        this.apiVersion = config.getApiVersion() != null ? config.getApiVersion() : "2024-02-01";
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
            List<Map<String, Object>> messages = toOpenAIMessages(conversation);
            
            String url = String.format("%s/openai/deployments/%s/chat/completions?api-version=%s",
                endpoint, deploymentName, apiVersion);
            
            Map<String, Object> requestBody = new HashMap<>();
            requestBody.put("messages", messages);
            requestBody.put("stream", true);
            
            if (maxTokens > 0) {
                requestBody.put("max_tokens", maxTokens);
            }
            
            if (tools != null && !tools.isEmpty()) {
                requestBody.put("tools", toOpenAITools(tools));
            }
            
            String jsonBody = objectMapper.writeValueAsString(requestBody);
            
            HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .header("Content-Type", "application/json")
                .header("api-key", apiKey)
                .POST(HttpRequest.BodyPublishers.ofString(jsonBody))
                .build();
            
            HttpResponse<java.io.InputStream> response = httpClient.send(request,
                HttpResponse.BodyHandlers.ofInputStream());
            
            if (response.statusCode() != 200) {
                String errorBody = new String(response.body().readAllBytes());
                eventConsumer.accept(new ProviderEvent.ErrorEvent("Azure OpenAI error: " + response.statusCode() + " - " + errorBody));
                return;
            }
            
            processStream(response.body(), eventConsumer);
            
        } catch (Exception e) {
            log.info("Error in Azure OpenAI complete: " + e.getMessage());
            eventConsumer.accept(new ProviderEvent.ErrorEvent(e.getMessage()));
        }
    }
    
    private void processStream(java.io.InputStream inputStream, Consumer<ProviderEvent> eventConsumer) {
        // 与OpenAI相同的流式处理
        try (java.util.Scanner scanner = new java.util.Scanner(inputStream).useDelimiter("\\r?\\n")) {
            String line;
            int contentIndex = 0;
            
            eventConsumer.accept(new ProviderEvent.StartMessage("assistant"));
            
            while (scanner.hasNext()) {
                line = scanner.next();
                
                if (line.startsWith("data: ")) {
                    String dataLine = line.substring(6);
                    
                    if (dataLine.equals("[DONE]")) {
                        break;
                    }
                    
                    try {
                        @SuppressWarnings("unchecked")
                        Map<String, Object> chunk = objectMapper.readValue(dataLine, Map.class);
                        
                        @SuppressWarnings("unchecked")
                        List<Map<String, Object>> choices = (List<Map<String, Object>>) chunk.get("choices");
                        if (choices == null || choices.isEmpty()) continue;
                        
                        @SuppressWarnings("unchecked")
                        Map<String, Object> delta = (Map<String, Object>) choices.get(0).get("delta");
                        if (delta == null) continue;
                        
                        String content = (String) delta.get("content");
                        if (content != null && !content.isEmpty()) {
                            eventConsumer.accept(new ProviderEvent.AddContentBlock(contentIndex, 
                                new TextContent(contentIndex, "")));
                            eventConsumer.accept(new ProviderEvent.UpdateContentBlock(contentIndex, content, null));
                        }
                        
                    } catch (Exception e) {
                        log.info("Failed to parse Azure chunk: " + e.getMessage());
                    }
                }
            }
            
            eventConsumer.accept(new ProviderEvent.EndMessage());
            
        } catch (Exception e) {
            log.info("Error processing Azure stream: " + e.getMessage());
        }
    }
    
    private List<Map<String, Object>> toOpenAIMessages(List<ConversationItem> conversation) {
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
                message.put("tool_call_id", tr.getToolId());
                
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
    
    private List<Map<String, Object>> toOpenAITools(List<ToolSchema<?>> tools) {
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
    
    @Override
    public List<String> getSupportedModels() {
        // Azure支持任意部署的模型
        return List.of(
            "gpt-4",
            "gpt-4-turbo",
            "gpt-4o",
            "gpt-4o-mini",
            "gpt-35-turbo"
        );
    }
    
    // 配置类
    public static class Config implements ProviderFactory.ProviderConfig {
        private String apiKey;
        private String endpoint;          // 如: https://xxx.openai.azure.com
        private String deploymentName;    // 部署名称
        private String apiVersion = "2024-02-01";
        private int maxTokens = 4096;
        
        public Config() {}
        
        public String getApiKey() { return apiKey; }
        public void setApiKey(String apiKey) { this.apiKey = apiKey; }
        public String getEndpoint() { return endpoint; }
        public void setEndpoint(String endpoint) { this.endpoint = endpoint; }
        public String getDeploymentName() { return deploymentName; }
        public void setDeploymentName(String deploymentName) { this.deploymentName = deploymentName; }
        public String getApiVersion() { return apiVersion; }
        public void setApiVersion(String apiVersion) { this.apiVersion = apiVersion; }
        public int getMaxTokens() { return maxTokens; }
        public void setMaxTokens(int maxTokens) { this.maxTokens = maxTokens; }
        
        public static ConfigBuilder builder() { return new ConfigBuilder(); }
        
        public static class ConfigBuilder {
            private String apiKey;
            private String endpoint;
            private String deploymentName;
            private String apiVersion = "2024-02-01";
            private int maxTokens = 4096;
            
            public ConfigBuilder apiKey(String apiKey) { this.apiKey = apiKey; return this; }
            public ConfigBuilder endpoint(String endpoint) { this.endpoint = endpoint; return this; }
            public ConfigBuilder deploymentName(String deploymentName) { this.deploymentName = deploymentName; return this; }
            public ConfigBuilder apiVersion(String apiVersion) { this.apiVersion = apiVersion; return this; }
            public ConfigBuilder maxTokens(int maxTokens) { this.maxTokens = maxTokens; return this; }
            public Config build() {
                Config c = new Config();
                c.apiKey = apiKey;
                c.endpoint = endpoint;
                c.deploymentName = deploymentName;
                c.apiVersion = apiVersion;
                c.maxTokens = maxTokens;
                return c;
            }
        }
    }
}