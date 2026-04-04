package com.claude.codegen;

import com.claude.codegen.core.AgentCore;
import com.claude.codegen.provider.AnthropicProvider;
import com.claude.codegen.tools.DefaultTools;
import com.claude.codegen.types.*;
import java.util.*;

/**
 * Claude Code Java - 主入口
 */
public class ClaudeCode {
    
    private static final java.util.logging.Logger log = 
        java.util.logging.Logger.getLogger(ClaudeCode.class.getName());
    
    private final AgentCore agentCore;
    private final AnthropicProvider provider;
    private final List<ConversationItem> conversation;
    
    private ClaudeCode(Config config) {
        this.provider = new AnthropicProvider(AnthropicProvider.Config.builder()
            .apiKey(config.getApiKey())
            .defaultModel(config.getModel())
            .maxTokens(config.getMaxTokens())
            .reasoningBudget(config.getReasoningBudget())
            .build());
        
        this.agentCore = new AgentCore(provider, DefaultTools.ALL, config.getMaxIterations());
        
        this.conversation = new ArrayList<>();
        
        if (config.getSystemPrompt() != null) {
            this.conversation.add(new Message(
                UUID.randomUUID().toString(),
                Message.Role.system,
                List.of(new TextContent(0, config.getSystemPrompt()))
            ));
        }
    }
    
    public String chat(String userMessage) {
        conversation.add(new Message(
            UUID.randomUUID().toString(),
            Message.Role.user,
            List.of(new TextContent(0, userMessage))
        ));
        
        StringBuilder response = new StringBuilder();
        
        agentCore.run(
            new ArrayList<>(conversation),
            provider.getSupportedModels().get(0),
            event -> {
                if (event instanceof ProviderEvent.UpdateContentBlock ucb) {
                    if (ucb.getDelta() != null) {
                        response.append(ucb.getDelta());
                    }
                } else if (event instanceof ProviderEvent.AddContentBlock acb) {
                    if (acb.getBlock() instanceof TextContent tc) {
                        response.append(tc.getText());
                    }
                }
            }
        );
        
        return response.toString();
    }
    
    public void chatStream(String userMessage, java.util.function.Consumer<String> onChunk) {
        conversation.add(new Message(
            UUID.randomUUID().toString(),
            Message.Role.user,
            List.of(new TextContent(0, userMessage))
        ));
        
        agentCore.run(
            new ArrayList<>(conversation),
            provider.getSupportedModels().get(0),
            event -> {
                if (event instanceof ProviderEvent.UpdateContentBlock ucb) {
                    if (ucb.getDelta() != null) {
                        onChunk.accept(ucb.getDelta());
                    }
                }
            }
        );
    }
    
    public List<ConversationItem> getConversation() {
        return new ArrayList<>(conversation);
    }
    
    public void clearConversation() {
        conversation.clear();
        conversation.add(new Message(
            UUID.randomUUID().toString(),
            Message.Role.system,
            List.of(new TextContent(0, "你是一个有用的AI编程助手。"))
        ));
    }
    
    public static Builder builder() {
        return new Builder();
    }
    
    public static class Config {
        private String apiKey;
        private String model = "claude-sonnet-4-20250514";
        private int maxTokens = 4096;
        private Integer reasoningBudget;
        private int maxIterations = 10;
        private String systemPrompt = "你是一个有用的AI编程助手。";
        
        public Config() {}
        
        public String getApiKey() { return apiKey; }
        public void setApiKey(String apiKey) { this.apiKey = apiKey; }
        public String getModel() { return model; }
        public void setModel(String model) { this.model = model; }
        public int getMaxTokens() { return maxTokens; }
        public void setMaxTokens(int maxTokens) { this.maxTokens = maxTokens; }
        public Integer getReasoningBudget() { return reasoningBudget; }
        public void setReasoningBudget(Integer reasoningBudget) { this.reasoningBudget = reasoningBudget; }
        public int getMaxIterations() { return maxIterations; }
        public void setMaxIterations(int maxIterations) { this.maxIterations = maxIterations; }
        public String getSystemPrompt() { return systemPrompt; }
        public void setSystemPrompt(String systemPrompt) { this.systemPrompt = systemPrompt; }
    }
    
    public static class Builder {
        private String apiKey;
        private String model = "claude-sonnet-4-20250514";
        private int maxTokens = 4096;
        private Integer reasoningBudget;
        private int maxIterations = 10;
        private String systemPrompt = "你是一个有用的AI编程助手。";
        
        public Builder apiKey(String apiKey) { this.apiKey = apiKey; return this; }
        public Builder model(String model) { this.model = model; return this; }
        public Builder maxTokens(int maxTokens) { this.maxTokens = maxTokens; return this; }
        public Builder reasoningBudget(int tokens) { this.reasoningBudget = tokens; return this; }
        public Builder maxIterations(int maxIterations) { this.maxIterations = maxIterations; return this; }
        public Builder systemPrompt(String systemPrompt) { this.systemPrompt = systemPrompt; return this; }
        
        public ClaudeCode build() {
            if (apiKey == null || apiKey.isEmpty()) {
                apiKey = System.getenv("ANTHROPIC_API_KEY");
            }
            if (apiKey == null || apiKey.isEmpty()) {
                throw new IllegalStateException("API key is required. Set ANTHROPIC_API_KEY env var or pass it explicitly.");
            }
            
            Config config = new Config();
            config.setApiKey(apiKey);
            config.setModel(model);
            config.setMaxTokens(maxTokens);
            config.setReasoningBudget(reasoningBudget);
            config.setMaxIterations(maxIterations);
            config.setSystemPrompt(systemPrompt);
            
            return new ClaudeCode(config);
        }
    }
    
    public static void main(String[] args) {
        log.info("Claude Code Java - Starting...");
        
        ClaudeCode code = ClaudeCode.builder()
            .apiKey(System.getenv("ANTHROPIC_API_KEY"))
            .model("claude-sonnet-4-20250514")
            .maxTokens(4096)
            .build();
        
        String response = code.chat("你好！用Java写一个快速排序算法");
        
        System.out.println("\n=== Response ===");
        System.out.println(response);
    }
}