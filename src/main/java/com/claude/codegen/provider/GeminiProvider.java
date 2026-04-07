package com.claude.codegen.provider;

import com.claude.codegen.tools.ToolSchema;
import com.claude.codegen.types.*;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Consumer;

/**
 * Google Gemini Provider实现
 * 支持 Gemini Pro, Gemini Ultra, Gemini Flash等模型
 * 文档: https://ai.google.dev/docs
 */
public class GeminiProvider implements Provider {
    
    private static final java.util.logging.Logger log = 
        java.util.logging.Logger.getLogger(GeminiProvider.class.getName());
    
    private final String apiKey;
    private final String defaultModel;
    private final int maxTokens;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final HttpClient httpClient = HttpClient.newHttpClient();
    
    private static final String GEMINI_API_URL = "https://generativelanguage.googleapis.com/v1beta/models/%s:streamGenerateContent?alt=sse&key=";
    
    public GeminiProvider(Config config) {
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
            // Gemini使用不同的消息格式
            List<Map<String, Object>> contents = toGeminiContents(conversation);
            
            Map<String, Object> requestBody = new HashMap<>();
            requestBody.put("contents", contents);
            requestBody.put("generationConfig", Map.of(
                "temperature", 0.9,
                "maxOutputTokens", maxTokens,
                "topP", 0.95,
                "topK", 40
            ));
            
            // 添加工具定义（Gemini使用function declarations）
            if (tools != null && !tools.isEmpty()) {
                requestBody.put("tools", toGeminiTools(tools));
            }
            
            String modelName = model != null ? model : defaultModel;
            String url = String.format(GEMINI_API_URL, modelName) + apiKey;
            
            String jsonBody = objectMapper.writeValueAsString(requestBody);
            
            HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(jsonBody))
                .build();
            
            HttpResponse<java.io.InputStream> response = httpClient.send(request,
                HttpResponse.BodyHandlers.ofInputStream());
            
            if (response.statusCode() != 200) {
                String errorBody = new String(response.body().readAllBytes());
                eventConsumer.accept(new ProviderEvent.ErrorEvent("Gemini API error: " + response.statusCode() + " - " + errorBody));
                return;
            }
            
            processStream(response.body(), eventConsumer);
            
        } catch (Exception e) {
            log.info("Error in Gemini complete: " + e.getMessage());
            eventConsumer.accept(new ProviderEvent.ErrorEvent(e.getMessage()));
        }
    }
    
    private void processStream(java.io.InputStream inputStream, Consumer<ProviderEvent> eventConsumer) {
        try (java.util.Scanner scanner = new java.util.Scanner(inputStream).useDelimiter("\\r?\\n")) {
            String line;
            int contentIndex = 0;
            
            eventConsumer.accept(new ProviderEvent.StartMessage("model"));
            
            while (scanner.hasNext()) {
                line = scanner.next();
                
                if (line.startsWith("data: ")) {
                    String dataLine = line.substring(6);
                    
                    try {
                        @SuppressWarnings("unchecked")
                        Map<String, Object> chunk = objectMapper.readValue(dataLine, Map.class);
                        
                        @SuppressWarnings("unchecked")
                        Map<String, Object> candidate = ((List<Map<String, Object>>)chunk.get("candidates")).get(0);
                        if (candidate == null) continue;
                        
                        @SuppressWarnings("unchecked")
                        Map<String, Object> content = (Map<String, Object>) candidate.get("content");
                        if (content == null) continue;
                        
                        @SuppressWarnings("unchecked")
                        List<Map<String, Object>> parts = (List<Map<String, Object>>) content.get("parts");
                        if (parts == null) continue;
                        
                        for (Map<String, Object> part : parts) {
                            // 文本内容
                            String text = (String) part.get("text");
                            if (text != null && !text.isEmpty()) {
                                eventConsumer.accept(new ProviderEvent.AddContentBlock(contentIndex,
                                    new TextContent(contentIndex, "")));
                                eventConsumer.accept(new ProviderEvent.UpdateContentBlock(contentIndex, text, null));
                            }
                            
                            // 函数调用
                            @SuppressWarnings("unchecked")
                            Map<String, Object> functionCall = (Map<String, Object>) part.get("functionCall");
                            if (functionCall != null) {
                                String name = (String) functionCall.get("name");
                                String argsJson = objectMapper.writeValueAsString(functionCall.get("args"));
                                @SuppressWarnings("unchecked")
                                Map<String, Object> args = objectMapper.readValue(argsJson, Map.class);
                                
                                eventConsumer.accept(new ProviderEvent.AddContentBlock(contentIndex,
                                    new ToolCallContent(contentIndex, "call_" + contentIndex, name, args)));
                            }
                        }
                        
                    } catch (Exception e) {
                        log.info("Failed to parse Gemini chunk: " + e.getMessage());
                    }
                }
            }
            
            eventConsumer.accept(new ProviderEvent.EndMessage());
            
        } catch (Exception e) {
            log.info("Error processing Gemini stream: " + e.getMessage());
        }
    }
    
    private List<Map<String, Object>> toGeminiContents(List<ConversationItem> conversation) {
        List<Map<String, Object>> result = new ArrayList<>();
        
        for (ConversationItem item : conversation) {
            if (item instanceof Message msg) {
                String role = msg.getRole() == Message.Role.system ? "system" : 
                    (msg.getRole() == Message.Role.user ? "user" : "model");
                
                List<Map<String, Object>> parts = new ArrayList<>();
                for (ContentBlock block : msg.getContent()) {
                    if (block instanceof TextContent tc) {
                        parts.add(Map.of("text", tc.getText()));
                    } else if (block instanceof ImageContent ic) {
                        // Gemini的图片格式
                        Map<String, Object> inlineData = new HashMap<>();
                        inlineData.put("mimeType", ic.getSource().getMimeType() != null ? 
                            ic.getSource().getMimeType() : "image/jpeg");
                        if (ic.getSource().getData() != null) {
                            inlineData.put("data", ic.getSource().getData());
                        }
                        parts.add(Map.of("inlineData", inlineData));
                    }
                }
                
                Map<String, Object> content = new HashMap<>();
                content.put("role", role);
                content.put("parts", parts);
                result.add(content);
                
            } else if (item instanceof ToolResult tr) {
                // Gemini通过function response实现
                Map<String, Object> content = new HashMap<>();
                content.put("role", "user");
                
                String outputText = tr.getOutput().stream()
                    .filter(b -> b instanceof TextContent)
                    .map(b -> ((TextContent) b).getText())
                    .reduce("", String::concat);
                
                List<Map<String, Object>> parts = new ArrayList<>();
                Map<String, Object> functionResponse = new HashMap<>();
                functionResponse.put("name", tr.getName());
                functionResponse.put("response", Map.of("result", outputText));
                parts.add(functionResponse);
                
                content.put("parts", parts);
                result.add(content);
            }
        }
        
        return result;
    }
    
    private List<Map<String, Object>> toGeminiTools(List<ToolSchema<?>> tools) {
        List<Map<String, Object>> result = new ArrayList<>();
        
        for (ToolSchema<?> t : tools) {
            Map<String, Object> functionDecl = new HashMap<>();
            functionDecl.put("name", t.getName());
            functionDecl.put("description", t.getDescription());
            functionDecl.put("parameters", t.getInputSchema());
            
            Map<String, Object> function = new HashMap<>();
            function.put("functionDeclaration", functionDecl);
            
            result.add(Map.of("functionDeclarations", function));
        }
        
        return result;
    }
    
    @Override
    public List<String> getSupportedModels() {
        return List.of(
            "gemini-2.0-flash-exp",        // 最新实验版
            "gemini-1.5-flash",            // 快速响应
            "gemini-1.5-flash-8b",         // 轻量版
            "gemini-1.5-pro",              // 高性能
            "gemini-1.5-pro-002",          // 优化版
            "gemini-1.0-pro",              // 经典版
            "gemini-pro-vision"            // 视觉理解
        );
    }
    
    // 配置类
    public static class Config implements ProviderFactory.ProviderConfig {
        private String apiKey;
        private String defaultModel = "gemini-1.5-flash";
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
            private String defaultModel = "gemini-1.5-flash";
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