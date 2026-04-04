package com.claude.codegen.provider;

import com.claude.codegen.tools.ToolSchema;
import com.claude.codegen.types.*;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.*;
import java.util.*;
import java.util.function.Consumer;

/**
 * Anthropic Claude Provider实现 - 使用原生HTTP
 */
public class AnthropicProvider implements Provider {
    
    private static final java.util.logging.Logger log = 
        java.util.logging.Logger.getLogger(AnthropicProvider.class.getName());
    
    private final String apiKey;
    private final String defaultModel;
    private final int maxTokens;
    private final Integer reasoningBudget;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final HttpClient httpClient = HttpClient.newHttpClient();
    
    private static final String ANTHROPIC_API_URL = "https://api.anthropic.com/v1/messages";
    
    public AnthropicProvider(Config config) {
        this.apiKey = config.getApiKey();
        this.defaultModel = config.getDefaultModel();
        this.maxTokens = config.getMaxTokens();
        this.reasoningBudget = config.getReasoningBudget();
    }
    
    @Override
    public void complete(
        List<ConversationItem> conversation,
        String model,
        List<ToolSchema<?>> tools,
        Consumer<ProviderEvent> eventConsumer
    ) {
        try {
            List<Map<String, Object>> messages = toAnthropicMessages(conversation);
            String system = extractSystemPrompt(conversation);
            
            Map<String, Object> requestBody = new HashMap<>();
            requestBody.put("model", model != null ? model : defaultModel);
            requestBody.put("max_tokens", maxTokens);
            requestBody.put("messages", messages);
            
            if (system != null && !system.isEmpty()) {
                requestBody.put("system", system);
            }
            
            if (tools != null && !tools.isEmpty()) {
                requestBody.put("tools", toAnthropicTools(tools));
            }
            
            if (reasoningBudget != null) {
                Map<String, Object> thinking = new HashMap<>();
                thinking.put("type", "enabled");
                thinking.put("budget_tokens", reasoningBudget);
                requestBody.put("thinking", thinking);
            }
            
            requestBody.put("stream", true);
            
            String jsonBody = objectMapper.writeValueAsString(requestBody);
            
            HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(ANTHROPIC_API_URL))
                .header("Content-Type", "application/json")
                .header("x-api-key", apiKey)
                .header("anthropic-version", "2023-06-01")
                .POST(HttpRequest.BodyPublishers.ofString(jsonBody))
                .build();
            
            HttpResponse<java.io.InputStream> response = httpClient.send(request,
                HttpResponse.BodyHandlers.ofInputStream());
            
            if (response.statusCode() != 200) {
                eventConsumer.accept(new ProviderEvent.ErrorEvent("API returned status: " + response.statusCode()));
                return;
            }
            
            processStream(response.body(), eventConsumer);
            
        } catch (Exception e) {
            log.info("Error in complete: " + e.getMessage());
            eventConsumer.accept(new ProviderEvent.ErrorEvent(e.getMessage()));
        }
    }
    
    private void processStream(java.io.InputStream inputStream, Consumer<ProviderEvent> eventConsumer) {
        try (java.util.Scanner scanner = new java.util.Scanner(inputStream).useDelimiter("\\r?\\n")) {
            String line;
            String dataLine = null;
            
            eventConsumer.accept(new ProviderEvent.StartMessage("assistant"));
            
            int contentIndex = 0;
            
            while (scanner.hasNext()) {
                line = scanner.next();
                
                if (line.startsWith("data: ")) {
                    dataLine = line.substring(6);
                    
                    if (dataLine.equals("[DONE]")) {
                        break;
                    }
                    
                    try {
                        @SuppressWarnings("unchecked")
                        Map<String, Object> event = objectMapper.readValue(dataLine, Map.class);
                        String type = (String) event.get("type");
                        
                        if ("content_block_start".equals(type)) {
                            Map<String, Object> block = (Map<String, Object>) event.get("content_block");
                            String blockType = (String) block.get("type");
                            
                            if ("text".equals(blockType)) {
                                contentIndex = (Integer) event.get("index");
                                eventConsumer.accept(new ProviderEvent.AddContentBlock(contentIndex, new TextContent(contentIndex, "")));
                            } else if ("tool_use".equals(blockType)) {
                                contentIndex = (Integer) event.get("index");
                                String toolName = (String) block.get("name");
                                String toolId = (String) block.get("id");
                                eventConsumer.accept(new ProviderEvent.AddContentBlock(contentIndex, 
                                    new ToolCallContent(contentIndex, toolId, toolName, "")));
                            }
                        }
                        else if ("content_block_delta".equals(type)) {
                            Map<String, Object> delta = (Map<String, Object>) event.get("delta");
                            String deltaType = (String) delta.get("type");
                            
                            if ("text_delta".equals(deltaType)) {
                                String text = (String) delta.get("text");
                                eventConsumer.accept(new ProviderEvent.UpdateContentBlock(contentIndex, text, null));
                            } else if ("input_json_delta".equals(deltaType)) {
                                String partialJson = (String) delta.get("partial_json");
                                if (partialJson != null) {
                                    eventConsumer.accept(new ProviderEvent.UpdateContentBlock(contentIndex, partialJson, null));
                                }
                            }
                        }
                        else if ("content_block_stop".equals(type)) {
                            eventConsumer.accept(new ProviderEvent.UpdateContentBlock(contentIndex, null, true));
                        }
                        else if ("message_stop".equals(type)) {
                            eventConsumer.accept(new ProviderEvent.EndMessage());
                        }
                        
                    } catch (Exception e) {
                        log.info("Failed to parse event: " + e.getMessage());
                    }
                }
            }
        } catch (Exception e) {
            log.info("Error processing stream: " + e.getMessage());
        }
    }
    
    private List<Map<String, Object>> toAnthropicMessages(List<ConversationItem> conversation) {
        List<Map<String, Object>> result = new ArrayList<>();
        
        for (ConversationItem item : conversation) {
            if (item instanceof Message msg) {
                if (msg.getRole() == Message.Role.user || msg.getRole() == Message.Role.assistant) {
                    result.add(toMessageMap(msg));
                }
            } else if (item instanceof ToolResult tr) {
                result.add(toToolResultMap(tr));
            }
        }
        
        return result;
    }
    
    private Map<String, Object> toMessageMap(Message msg) {
        List<Map<String, Object>> content = new ArrayList<>();
        
        for (ContentBlock block : msg.getContent()) {
            if (block instanceof TextContent tc) {
                content.add(Map.of("type", "text", "text", tc.getText()));
            } else if (block instanceof ToolCallContent tcc) {
                Map<String, Object> toolUse = new HashMap<>();
                toolUse.put("type", "tool_use");
                toolUse.put("id", tcc.getToolId());
                toolUse.put("name", tcc.getName());
                toolUse.put("input", tcc.getArgs() instanceof Map m ? m : new HashMap<>());
                content.add(toolUse);
            }
        }
        
        Map<String, Object> message = new HashMap<>();
        message.put("role", msg.getRole() == Message.Role.user ? "user" : "assistant");
        message.put("content", content);
        
        return message;
    }
    
    private Map<String, Object> toToolResultMap(ToolResult tr) {
        String outputText = tr.getOutput().stream()
            .filter(b -> b instanceof TextContent)
            .map(b -> ((TextContent) b).getText())
            .reduce("", String::concat);
        
        Map<String, Object> result = new HashMap<>();
        result.put("role", "user");
        result.put("content", List.of(
            Map.of(
                "type", "tool_result",
                "tool_use_id", tr.getToolId(),
                "content", outputText
            )
        ));
        
        return result;
    }
    
    private String extractSystemPrompt(List<ConversationItem> conversation) {
        StringBuilder system = new StringBuilder();
        
        for (ConversationItem item : conversation) {
            if (item instanceof Message msg && msg.getRole() == Message.Role.system) {
                for (ContentBlock block : msg.getContent()) {
                    if (block instanceof TextContent tc) {
                        system.append(tc.getText()).append("\n");
                    }
                }
            }
        }
        
        return system.length() > 0 ? system.toString().trim() : null;
    }
    
    private List<Map<String, Object>> toAnthropicTools(List<ToolSchema<?>> tools) {
        return tools.stream()
            .map(t -> {
                Map<String, Object> tool = new HashMap<>();
                tool.put("name", t.getName());
                tool.put("description", t.getDescription());
                tool.put("input_schema", t.getInputSchema());
                return tool;
            })
            .toList();
    }
    
    public static class Config {
        private String apiKey;
        private String defaultModel = "claude-sonnet-4-20250514";
        private int maxTokens = 4096;
        private Integer reasoningBudget;
        
        public Config() {}
        public Config(String apiKey, String defaultModel, int maxTokens, Integer reasoningBudget) {
            this.apiKey = apiKey; this.defaultModel = defaultModel; this.maxTokens = maxTokens; this.reasoningBudget = reasoningBudget;
        }
        
        public String getApiKey() { return apiKey; }
        public void setApiKey(String apiKey) { this.apiKey = apiKey; }
        public String getDefaultModel() { return defaultModel; }
        public void setDefaultModel(String defaultModel) { this.defaultModel = defaultModel; }
        public int getMaxTokens() { return maxTokens; }
        public void setMaxTokens(int maxTokens) { this.maxTokens = maxTokens; }
        public Integer getReasoningBudget() { return reasoningBudget; }
        public void setReasoningBudget(Integer reasoningBudget) { this.reasoningBudget = reasoningBudget; }
        
        public static ConfigBuilder builder() { return new ConfigBuilder(); }
        
        public static class ConfigBuilder {
            private String apiKey;
            private String defaultModel = "claude-sonnet-4-20250514";
            private int maxTokens = 4096;
            private Integer reasoningBudget;
            
            public ConfigBuilder apiKey(String apiKey) { this.apiKey = apiKey; return this; }
            public ConfigBuilder defaultModel(String defaultModel) { this.defaultModel = defaultModel; return this; }
            public ConfigBuilder maxTokens(int maxTokens) { this.maxTokens = maxTokens; return this; }
            public ConfigBuilder reasoningBudget(Integer reasoningBudget) { this.reasoningBudget = reasoningBudget; return this; }
            public Config build() { return new Config(apiKey, defaultModel, maxTokens, reasoningBudget); }
        }
    }
}