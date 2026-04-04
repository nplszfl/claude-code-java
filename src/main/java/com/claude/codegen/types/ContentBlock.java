package com.claude.codegen.types;

/**
 * 内容块接口 - 支持text, reasoning, image, tool_call
 */
public sealed interface ContentBlock permits TextContent, ReasoningContent, ImageContent, ToolCallContent {
    int getIndex();
    void setIndex(int index);
}