package com.claude.codegen.provider;

import com.claude.codegen.tools.ToolSchema;
import com.claude.codegen.types.*;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.*;
import java.util.*;
import java.util.function.Consumer;

/**
 * OpenAI Provider实现
 * 支持 GPT-4o, GPT-4, GPT-3.5, o1, o3-mini等模型
 */
public class OpenAIProvider implements Provider {
    
    private static final java.util.logging.Logger log = 
        java.util.logging.Logger.getLogger(OpenAIProvider.class.getName());
    
    private final String apiKey;
    private final String baseUrl;
    private final String defaultModel;
    private final int maxTokens;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final HttpClient httpClient = HttpClient.newHttpClient();
    
    private static final String DEFAULT_OPENAI_URL = "https://api.openai.com/v1/chat/completions";
    
    public OpenAIProvider(Config config) {
        this.apiKey = config.getApiKey();
        this.baseUrl = config.getBaseUrl() != null ? config.getBaseUrl() : DEFAULT_OPENAI_URL;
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
            
            // o1系列模型不支持tools
            String modelLower = (model != null ? model : defaultModel).toLowerCase();
            if (!modelLower.startsWith("o1") && tools != null && !tools.isEmpty()) {
                requestBody.put("tools", toOpenAITools(tools));
            }
            
            String jsonBody = objectMapper.writeValueAsString(requestBody);
            
            HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + apiKey)
                .POST(HttpRequest.BodyPublishers.ofString(jsonBody))
                .build();
            
            HttpResponse<java.io.InputStream> response = httpClient.send(request,
                HttpResponse.BodyHandlers.ofInputStream());
            
            if (response.statusCode() != 200) {
                String errorBody = new String(response.body().readAllBytes());
                eventConsumer.accept(new ProviderEvent.ErrorEvent("OpenAI API error: " + response.statusCode() + " - " + errorBody));
                return;
            }
            
            processStream(response.body(), eventConsumer);
            
        } catch (Exception e) {
            log.info("Error in OpenAI complete: " + e.getMessage());
            eventConsumer.accept(new ProviderEvent.ErrorEvent(e.getMessage()));
        }
    }
    
    private void processStream(java.io.InputStream inputStream, Consumer<ProviderEvent> eventConsumer) {
        try (java.util.Scanner scanner = new java.util.Scanner(inputStream).useDelimiter("\\r?\\n")) {
            String line;
            String currentToolName = null;
            StringBuilder currentToolArgs = new StringBuilder();
            int contentIndex = 0;
            boolean inToolCall = false;
            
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
                        
                        // 处理内容
                        String content = (String) delta.get("content");
                        if (content != null && !content.isEmpty()) {
                            eventConsumer.accept(new ProviderEvent.AddContentBlock(contentIndex, 
                                new TextContent(contentIndex, "")));
                            eventConsumer.accept(new ProviderEvent.UpdateContentBlock(contentIndex, content, null));
                        }
                        
                        // 处理工具调用
                        @SuppressWarnings("unchecked")
                        Map<String, Object> toolCall = (Map<String, Object>) delta.get("tool_call");
                        if (toolCall != null) {
                            if (!inToolCall) {
                                inToolCall = true;
                                currentToolArgs = new StringBuilder();
                            }
                            
                            String toolName = (String) toolCall.get("function");
                            if (toolName != null && currentToolName == null) {
                                currentToolName = toolName;
                            }
                            
                            String arguments = (String) toolCall.get("arguments");
                            if (arguments != null) {
                                currentToolArgs.append(arguments);
                            }
                            
                            // 检测工具调用结束
                            if (delta.get("tool_calls") == null && !currentToolArgs.toString().isEmpty()) {
                                try {
                                    // 尝试解析JSON
                                    String argsJson = currentToolArgs.toString();
                                    if (argsJson.startsWith("{")) {
                                        @SuppressWarnings("unchecked")
                                        Map<String, Object> args = objectMapper.readValue(argsJson, Map.class);
                                        eventConsumer.accept(new ProviderEvent.AddContentBlock(contentIndex,
                                            new ToolCallContent(contentIndex, "call_" + contentIndex, currentToolName, args)));
                                    }
                                } catch (Exception e) {
                                    // JSON不完整，继续累积
                                }
                            }
                        } else if (inToolCall && toolCall == null) {
                            // 工具调用结束
                            inToolCall = false;
                            currentToolName = null;
                            contentIndex++;
                        }
                        
                    } catch (Exception e) {
                        log.info("Failed to parse OpenAI chunk: " + e.getMessage());
                    }
                }
            }
            
            eventConsumer.accept(new ProviderEvent.EndMessage());
            
        } catch (Exception e) {
            log.info("Error processing OpenAI stream: " + e.getMessage());
        }
    }
    
    private List<Map<String, Object>> toOpenAIMessages(List<ConversationItem> conversation) {
        List<Map<String, Object>> result = new ArrayList<>();
        
        for (ConversationItem item : conversation) {
            if (item instanceof Message msg) {
                Map<String, Object> message = new HashMap<>();
                message.put("role", msg.getRole() == Message.Role.system ? "system" : 
                    (msg.getRole() == Message.Role.user ? "user" : "assistant"));
                
                List<Map<String, Object>> content = new ArrayList<>();
                for (ContentBlock block : msg.getContent()) {
                    if (block instanceof TextContent tc) {
                        content.add(Map.of("type", "text", "text", tc.getText()));
                    } else if (block instanceof ImageContent ic) {
                        Map<String, Object> imageBlock = new HashMap<>();
                        imageBlock.put("type", "image_url");
                        Map<String, Object> imageUrl = new HashMap<>();
                        if (ic.getSource().getUrl() != null) {
                            imageUrl.put("url", ic.getSource().getUrl());
                        } else if (ic.getSource().getData() != null) {
                            imageUrl.put("url", "data:" + ic.getSource().getMimeType() + ";base64," + ic.getSource().getData());
                        }
                        imageBlock.put("image_url", imageUrl);
                        content.add(imageBlock);
                    } else if (block instanceof ToolCallContent tcc) {
                        Map<String, Object> toolCall = new HashMap<>();
                        toolCall.put("id", tcc.getToolId());
                        toolCall.put("type", "function");
                        toolCall.put("function", Map.of(
                            "name", tcc.getName(),
                            "arguments", tcc.getArgs() instanceof String s ? s : objectMapper.writeValueAsString(tcc.getArgs())
                        ));
                        // OpenAI在消息中不直接包含tool_call，通过tool角色消息传递结果
                    }
                }
                
                message.put("content", content.isEmpty() ? " " : content);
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
            "o1",
            "o1-mini", 
            "o3-mini",
            "gpt-4o",
            "gpt-4o-2024-11-20",
            "gpt-4o-2024-08-06",
            "gpt-4o-mini",
            "gpt-4o-mini-2024-07-18",
            "gpt-4-turbo",
            "gpt-4-turbo-2024-04-09",
            "gpt-4",
            "gpt-4-0613",
            "gpt-3.5-turbo",
            "gpt-3.5-turbo-0125"
        );
    }
    
    // 配置类
    public static class Config implements ProviderFactory.ProviderConfig {
        private String apiKey;
        private String baseUrl;
        private String defaultModel = "gpt-4o";
        private int maxTokens = 4096;
        
        public Config() {}
        
        public String getApiKey() { return apiKey; }
        public void setApiKey(String apiKey) { this.apiKey = apiKey; }
        public String getBaseUrl() { return baseUrl; }
        public void setBaseUrl(String baseUrl) { this.baseUrl = baseUrl; }
        public String getDefaultModel() { return defaultModel; }
        public void setDefaultModel(String defaultModel) { this.defaultModel = defaultModel; }
        public int getMaxTokens() { return maxTokens; }
        public void setMaxTokens(int maxTokens) { this.maxTokens = maxTokens; }
        
        public static ConfigBuilder builder() { return new ConfigBuilder(); }
        
        public static class ConfigBuilder {
            private String apiKey;
            private String baseUrl;
            private String defaultModel = "gpt-4o";
            private int maxTokens = 4096;
            
            public ConfigBuilder apiKey(String apiKey) { this.apiKey = apiKey; return this; }
            public ConfigBuilder baseUrl(String baseUrl) { this.baseUrl = baseUrl; return this; }
            public ConfigBuilder defaultModel(String defaultModel) { this.defaultModel = defaultModel; return this; }
            public ConfigBuilder maxTokens(int maxTokens) { this.maxTokens = maxTokens; return this; }
            public Config build() {
                Config c = new Config();
                c.apiKey = apiKey;
                c.baseUrl = baseUrl;
                c.defaultModel = defaultModel;
                c.maxTokens = maxTokens;
                return c;
            }
        }
    }
}