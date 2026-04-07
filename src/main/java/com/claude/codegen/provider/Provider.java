package com.claude.codegen.provider;

import com.claude.codegen.types.*;
import com.claude.codegen.tools.ToolSchema;
import java.util.List;
import java.util.function.Consumer;

/**
 * LLM Provider接口
 * 对应TypeScript版本的Provider
 */
public interface Provider {
    
    /**
     * 流式生成回复
     * @param conversation 对话历史
     * @param model 模型名称
     * @param tools 可用工具
     * @return Provider事件流
     */
    void complete(
        List<ConversationItem> conversation,
        String model,
        List<ToolSchema<?>> tools,
        Consumer<ProviderEvent> eventConsumer
    );
    
    /**
     * 获取支持的模型列表
     */
    default List<String> getSupportedModels() {
        return List.of(
            "claude-sonnet-4-20250514",
            "claude-3-5-sonnet-20241022",
            "claude-3-5-haiku-20241022",
            "claude-3-opus-20240229",
            "claude-3-haiku-20240307"
        );
    }
}