package com.claude.codegen.provider;

import com.claude.codegen.tools.ToolSchema;
import com.claude.codegen.types.*;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.*;
import java.util.*;
import java.util.function.Consumer;

/**
 * 智谱AI (GLM) Provider实现
 * 支持 GLM-4, GLM-3-Turbo 等模型
 * 文档: https://open.bigmodel.cn/dev/api
 */
public class ZhipuProvider implements Provider {
    
    private static final java.util.logging.Logger log = 
        java.util.logging.Logger.getLogger(ZhipuProvider.class.getName());
    
    private final String apiKey;
    private final String defaultModel;
    private final int maxTokens;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final HttpClient httpClient = HttpClient.newHttpClient();
    
    private static final String ZHIPU_API_URL = "https://open.bigmodel.cn/api/paas/v4/chat/completions";
    
    public ZhipuProvider(Config config) {
        this.apiKey = config.getApiKey();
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
            List<Map<String, Object>> messages = toOpenAIMessages(conversation);
            
            Map<String, Object> requestBody = new HashMap<>();
            requestBody.put("model", model != null ? model : defaultModel);
            requestBody.put("messages", messages);
            requestBody.put("stream", true);
            
            if (maxTokens > 0) {
                requestBody.put("max_tokens", maxTokens);
            }
            
            // 智谱支持工具调用
            if (tools != null && !tools.isEmpty()) {
                requestBody.put("tools", toOpenAITools(tools));
            }
            
            String jsonBody = objectMapper.writeValueAsString(requestBody);
            
            HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(ZHIPU_API_URL))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + apiKey)
                .POST(HttpRequest.BodyPublishers.ofString(jsonBody))
                .build();
            
            HttpResponse<java.io.InputStream> response = httpClient.send(request,
                HttpResponse.BodyHandlers.ofInputStream());
            
            if (response.statusCode() != 200) {
                String errorBody = new String(response.body().readAllBytes());
                eventConsumer.accept(new ProviderEvent.ErrorEvent("Zhipu API error: " + response.statusCode() + " - " + errorBody));
                return;
            }
            
            processStream(response.body(), eventConsumer);
            
        } catch (Exception e) {
            log.info("Error in Zhipu complete: " + e.getMessage());
            eventConsumer.accept(new ProviderEvent.ErrorEvent(e.getMessage()));
        }
    }
    
    private void processStream(java.io.InputStream inputStream, Consumer<ProviderEvent> eventConsumer) {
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
                        log.info("Failed to parse Zhipu chunk: " + e.getMessage());
                    }
                }
            }
            
            eventConsumer.accept(new ProviderEvent.EndMessage());
            
        } catch (Exception e) {
            log.info("Error processing Zhipu stream: " + e.getMessage());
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
        return List.of(
            "glm-4",                  // GLM-4
            "glm-4-flash",            // GLM-4 Flash (免费)
            "glm-4-plus",             // GLM-4 Plus
            "glm-4-long",             // GLM-4 长上下文
            "glm-3-turbo",            // GLM-3 Turbo
            "glm-4v",                 // GLM-4V 视觉
            "glm-4v-plus"             // GLM-4V Plus
        );
    }
    
    // 配置类
    public static class Config implements ProviderFactory.ProviderConfig {
        private String apiKey;
        private String defaultModel = "glm-4-flash";
        private int maxTokens = 4096;
        
        public Config() {}
        
        public String getApiKey() { return apiKey; }
        public void setApiKey(String apiKey) { this.apiKey = apiKey; }
        public String getDefaultModel() { return defaultModel; }
        public void setDefaultModel(String defaultModel) { this.defaultModel = defaultModel; }
        public int getMaxTokens() { return maxTokens; }
        public void setMaxTokens(int maxTokens) { this.maxTokens = maxTokens; }
        
        public static ConfigBuilder builder() { return new ConfigBuilder(); }
        
        public static class ConfigBuilder {
            private String apiKey;
            private String defaultModel = "glm-4-flash";
            private int maxTokens = 4096;
            
            public ConfigBuilder apiKey(String apiKey) { this.apiKey = apiKey; return this; }
            public ConfigBuilder defaultModel(String defaultModel) { this.defaultModel = defaultModel; return this; }
            public ConfigBuilder maxTokens(int maxTokens) { this.maxTokens = maxTokens; return this; }
            public Config build() {
                Config c = new Config();
                c.apiKey = apiKey;
                c.defaultModel = defaultModel;
                c.maxTokens = maxTokens;
                return c;
            }
        }
    }
}