package com.claude.codegen.core;

import com.claude.codegen.provider.Provider;
import com.claude.codegen.tools.ToolSchema;
import com.claude.codegen.types.*;

import java.util.*;

/**
 * Agent Core - 代理核心逻辑
 * 对应TypeScript版本的agentCore.ts
 * 
 * 负责:
 * 1. 应用Provider事件到对话历史
 * 2. 执行工具调用
 * 3. 管理Agent循环
 */
public class AgentCore {
    
    private static final java.util.logging.Logger log = 
        java.util.logging.Logger.getLogger(AgentCore.class.getName());
    
    private final Provider provider;
    private final List<ToolSchema<?>> tools;
    private final int maxIterations;
    
    public AgentCore(Provider provider, List<ToolSchema<?>> tools) {
        this(provider, tools, 10);
    }
    
    public AgentCore(Provider provider, List<ToolSchema<?>> tools, int maxIterations) {
        this.provider = provider;
        this.tools = tools;
        this.maxIterations = maxIterations;
    }
    
    /**
     * 应用Provider事件到对话历史
     */
    public List<ConversationItem> applyProviderEvent(
            ProviderEvent event, 
            List<ConversationItem> conversation) {
        
        if (event instanceof ProviderEvent.StartMessage sm) {
            Message msg = new Message(
                UUID.randomUUID().toString(),
                sm.getRole().equals("user") ? Message.Role.user : Message.Role.assistant,
                new ArrayList<>()
            );
            List<ConversationItem> updated = new ArrayList<>(conversation);
            updated.add(msg);
            return updated;
        }
        
        if (event instanceof ProviderEvent.AddContentBlock acb) {
            if (conversation.isEmpty()) return conversation;
            
            List<ConversationItem> updated = new ArrayList<>(conversation);
            Message lastMsg = getLastMessage(updated);
            if (lastMsg == null) return conversation;
            
            List<ContentBlock> content = new ArrayList<>(lastMsg.getContent());
            while (content.size() <= acb.getIndex()) {
                content.add(null);
            }
            content.set(acb.getIndex(), acb.getBlock());
            lastMsg.setContent(content);
            
            return updated;
        }
        
        if (event instanceof ProviderEvent.UpdateContentBlock ucb) {
            if (conversation.isEmpty()) return conversation;
            
            List<ConversationItem> updated = new ArrayList<>(conversation);
            Message lastMsg = getLastMessage(updated);
            if (lastMsg == null) return conversation;
            
            List<ContentBlock> content = lastMsg.getContent();
            if (ucb.getIndex() >= content.size()) return updated;
            
            ContentBlock block = content.get(ucb.getIndex());
            if (block == null) return updated;
            
            if (ucb.getDelta() != null) {
                if (block instanceof TextContent tc) {
                    tc.setText(tc.getText() + ucb.getDelta());
                } else if (block instanceof ReasoningContent rc) {
                    rc.setText(rc.getText() + ucb.getDelta());
                } else if (block instanceof ToolCallContent tcc) {
                    Object args = tcc.getArgs();
                    if (args instanceof String s) {
                        tcc.setArgs(s + ucb.getDelta());
                    }
                }
            }
            
            if (Boolean.TRUE.equals(ucb.getIsFinal()) && block instanceof ToolCallContent tcc) {
                Object args = tcc.getArgs();
                if (args instanceof String s && !s.isEmpty()) {
                    try {
                        @SuppressWarnings("unchecked")
                        Map<String, Object> parsed = new com.fasterxml.jackson.databind.ObjectMapper()
                            .readValue(s, Map.class);
                        tcc.setArgs(parsed);
                    } catch (Exception e) {
                        log.info("Failed to parse tool args as JSON: " + s);
                    }
                }
            }
            
            return updated;
        }
        
        if (event instanceof ProviderEvent.UpdateContentBlockMetadata ucbm) {
            if (conversation.isEmpty()) return conversation;
            
            List<ConversationItem> updated = new ArrayList<>(conversation);
            Message lastMsg = getLastMessage(updated);
            if (lastMsg == null) return conversation;
            
            List<ContentBlock> content = lastMsg.getContent();
            if (ucbm.getIndex() >= content.size()) return updated;
            
            ContentBlock block = content.get(ucbm.getIndex());
            if (block instanceof ReasoningContent rc && "signature".equals(ucbm.getKey())) {
                rc.setSignature((String) ucbm.getValue());
            }
            
            return updated;
        }
        
        // EndMessage and ErrorEvent don't modify conversation
        return conversation;
    }
    
    /**
     * 执行工具调用
     */
    public ExecutionResult executeTools(List<ConversationItem> conversation) {
        if (conversation.isEmpty()) {
            return new ExecutionResult(conversation, false);
        }
        
        ConversationItem lastItem = conversation.get(conversation.size() - 1);
        if (!(lastItem instanceof Message msg) || msg.getRole() != Message.Role.assistant) {
            return new ExecutionResult(conversation, false);
        }
        
        List<ToolCallContent> toolCalls = msg.getContent().stream()
            .filter(b -> b instanceof ToolCallContent)
            .map(b -> (ToolCallContent) b)
            .toList();
        
        if (toolCalls.isEmpty()) {
            return new ExecutionResult(conversation, false);
        }
        
        List<ConversationItem> updated = new ArrayList<>(conversation);
        boolean executedAny = false;
        
        for (ToolCallContent toolCall : toolCalls) {
            Optional<ToolSchema<?>> toolOpt = tools.stream()
                .filter(t -> t.getName().equals(toolCall.getName()))
                .findFirst();
            
            if (toolOpt.isEmpty()) {
                updated.add(new ToolResult(
                    toolCall.getToolId(),
                    toolCall.getName(),
                    toolCall.getArgs() instanceof Map m ? m : new HashMap<>(),
                    List.of(new TextContent(0, "Tool " + toolCall.getName() + " not found")),
                    ToolResult.ToolStatus.error,
                    null
                ));
                executedAny = true;
                continue;
            }
            
            ToolSchema<?> tool = toolOpt.get();
            
            try {
                Object args = toolCall.getArgs();
                List<ContentBlock> output = tool.execute(args);
                
                updated.add(new ToolResult(
                    toolCall.getToolId(),
                    toolCall.getName(),
                    args instanceof Map m ? m : new HashMap<>(),
                    output,
                    ToolResult.ToolStatus.success,
                    null
                ));
                executedAny = true;
            } catch (Exception e) {
                updated.add(new ToolResult(
                    toolCall.getToolId(),
                    toolCall.getName(),
                    toolCall.getArgs() instanceof Map m ? m : new HashMap<>(),
                    List.of(new TextContent(0, "Error: " + e.getMessage())),
                    ToolResult.ToolStatus.error,
                    e.getMessage()
                ));
                executedAny = true;
            }
        }
        
        return new ExecutionResult(updated, executedAny);
    }
    
    /**
     * 运行Agent循环
     */
    public AgentResult run(
            List<ConversationItem> conversation,
            String model,
            java.util.function.Consumer<ProviderEvent> eventCallback
    ) {
        List<ConversationItem> current = new ArrayList<>(conversation);
        
        for (int i = 0; i < maxIterations; i++) {
            log.info("Agent iteration " + (i + 1) + "/" + maxIterations);
            
            provider.complete(current, model, tools, eventCallback);
            
            ExecutionResult execResult = executeTools(current);
            current = execResult.conversation();
            
            if (!execResult.executedAny()) {
                break;
            }
        }
        
        return new AgentResult(current, current.size());
    }
    
    private Message getLastMessage(List<ConversationItem> conversation) {
        for (int i = conversation.size() - 1; i >= 0; i--) {
            if (conversation.get(i) instanceof Message msg) {
                return msg;
            }
        }
        return null;
    }
    
    public record ExecutionResult(List<ConversationItem> conversation, boolean executedAny) {}
    public record AgentResult(List<ConversationItem> conversation, int iterations) {}
}