package com.claude.codegen.types;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import java.util.List;
import java.util.Map;

/**
 * Claude Code核心类型定义
 * 对应TypeScript版本的types.ts
 */
public sealed interface ConversationItem permits Message, ToolResult {}

/**
 * 消息类型
 */
public final class Message implements ConversationItem {
    private String id;
    private Role role;
    private List<ContentBlock> content;

    public Message() {}
    
    public Message(String id, Role role, List<ContentBlock> content) {
        this.id = id;
        this.role = role;
        this.content = content;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public Role getRole() { return role; }
    public void setRole(Role role) { this.role = role; }
    public List<ContentBlock> getContent() { return content; }
    public void setContent(List<ContentBlock> content) { this.content = content; }

    public static MessageBuilder builder() { return new MessageBuilder(); }
    
    public static class MessageBuilder {
        private String id;
        private Role role;
        private List<ContentBlock> content;
        
        public MessageBuilder id(String id) { this.id = id; return this; }
        public MessageBuilder role(Role role) { this.role = role; return this; }
        public MessageBuilder content(List<ContentBlock> content) { this.content = content; return this; }
        public Message build() { return new Message(id, role, content); }
    }

    public enum Role { system, user, assistant }
}

/**
 * 工具执行结果
 */
public final class ToolResult implements ConversationItem {
    private String toolId;
    private String name;
    private Map<String, Object> args;
    private List<ContentBlock> output;
    private ToolStatus status;
    private String errorMessage;

    public ToolResult() {}
    
    public ToolResult(String toolId, String name, Map<String, Object> args, 
                      List<ContentBlock> output, ToolStatus status, String errorMessage) {
        this.toolId = toolId;
        this.name = name;
        this.args = args;
        this.output = output;
        this.status = status;
        this.errorMessage = errorMessage;
    }

    public String getToolId() { return toolId; }
    public void setToolId(String toolId) { this.toolId = toolId; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public Map<String, Object> getArgs() { return args; }
    public void setArgs(Map<String, Object> args) { this.args = args; }
    public List<ContentBlock> getOutput() { return output; }
    public void setOutput(List<ContentBlock> output) { this.output = output; }
    public ToolStatus getStatus() { return status; }
    public void setStatus(ToolStatus status) { this.status = status; }
    public String getErrorMessage() { return errorMessage; }
    public void setErrorMessage(String errorMessage) { this.errorMessage = errorMessage; }

    public static ToolResultBuilder builder() { return new ToolResultBuilder(); }
    
    public static class ToolResultBuilder {
        private String toolId;
        private String name;
        private Map<String, Object> args;
        private List<ContentBlock> output;
        private ToolStatus status;
        private String errorMessage;
        
        public ToolResultBuilder toolId(String toolId) { this.toolId = toolId; return this; }
        public ToolResultBuilder name(String name) { this.name = name; return this; }
        public ToolResultBuilder args(Map<String, Object> args) { this.args = args; return this; }
        public ToolResultBuilder output(List<ContentBlock> output) { this.output = output; return this; }
        public ToolResultBuilder status(ToolStatus status) { this.status = status; return this; }
        public ToolResultBuilder errorMessage(String errorMessage) { this.errorMessage = errorMessage; return this; }
        public ToolResult build() { return new ToolResult(toolId, name, args, output, status, errorMessage); }
    }

    public enum ToolStatus { pending, success, error }
}

/**
 * 内容块 - 支持text, reasoning, image, tool_call
 */
public sealed interface ContentBlock permits TextContent, ReasoningContent, ImageContent, ToolCallContent {
    int getIndex();
    void setIndex(int index);
}

/**
 * 文本内容
 */
public final class TextContent implements ContentBlock {
    private int index;
    private String text;
    
    public TextContent() {}
    public TextContent(int index, String text) { this.index = index; this.text = text; }
    
    public int getIndex() { return index; }
    public void setIndex(int index) { this.index = index; }
    public String getText() { return text; }
    public void setText(String text) { this.text = text; }
    
    public static TextContentBuilder builder() { return new TextContentBuilder(); }
    
    public static class TextContentBuilder {
        private int index;
        private String text;
        public TextContentBuilder index(int index) { this.index = index; return this; }
        public TextContentBuilder text(String text) { this.text = text; return this; }
        public TextContent build() { return new TextContent(index, text); }
    }
}

/**
 * 推理内容 (thinking)
 */
public final class ReasoningContent implements ContentBlock {
    private int index;
    private String text;
    private String signature;
    
    public ReasoningContent() {}
    public ReasoningContent(int index, String text, String signature) { 
        this.index = index; this.text = text; this.signature = signature; 
    }
    
    public int getIndex() { return index; }
    public void setIndex(int index) { this.index = index; }
    public String getText() { return text; }
    public void setText(String text) { this.text = text; }
    public String getSignature() { return signature; }
    public void setSignature(String signature) { this.signature = signature; }
}

/**
 * 图片内容
 */
public final class ImageContent implements ContentBlock {
    private int index;
    private ImageSource source;
    
    public ImageContent() {}
    public ImageContent(int index, ImageSource source) { this.index = index; this.source = source; }
    
    public int getIndex() { return index; }
    public void setIndex(int index) { this.index = index; }
    public ImageSource getSource() { return source; }
    public void setSource(ImageSource source) { this.source = source; }
    
    public static class ImageSource {
        private String type; // "base64" or "url"
        private String mimeType;
        private String data;
        private String url;
        
        public ImageSource() {}
        public ImageSource(String type, String mimeType, String data, String url) {
            this.type = type; this.mimeType = mimeType; this.data = data; this.url = url;
        }
        
        public String getType() { return type; }
        public void setType(String type) { this.type = type; }
        public String getMimeType() { return mimeType; }
        public void setMimeType(String mimeType) { this.mimeType = mimeType; }
        public String getData() { return data; }
        public void setData(String data) { this.data = data; }
        public String getUrl() { return url; }
        public void setUrl(String url) { this.url = url; }
    }
}

/**
 * 工具调用内容
 */
public final class ToolCallContent implements ContentBlock {
    private int index;
    private String toolId;
    private String name;
    private Object args;
    
    public ToolCallContent() {}
    public ToolCallContent(int index, String toolId, String name, Object args) {
        this.index = index; this.toolId = toolId; this.name = name; this.args = args;
    }
    
    public int getIndex() { return index; }
    public void setIndex(int index) { this.index = index; }
    public String getToolId() { return toolId; }
    public void setToolId(String toolId) { this.toolId = toolId; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public Object getArgs() { return args; }
    public void setArgs(Object args) { this.args = args; }
    
    public static ToolCallContentBuilder builder() { return new ToolCallContentBuilder(); }
    
    public static class ToolCallContentBuilder {
        private int index;
        private String toolId;
        private String name;
        private Object args;
        
        public ToolCallContentBuilder index(int index) { this.index = index; return this; }
        public ToolCallContentBuilder toolId(String toolId) { this.toolId = toolId; return this; }
        public ToolCallContentBuilder name(String name) { this.name = name; return this; }
        public ToolCallContentBuilder args(Object args) { this.args = args; return this; }
        public ToolCallContent build() { return new ToolCallContent(index, toolId, name, args); }
    }
}