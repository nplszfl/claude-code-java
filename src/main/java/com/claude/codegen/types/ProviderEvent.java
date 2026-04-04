package com.claude.codegen.types;

/**
 * Provider事件 - 流式响应事件
 * 对应TypeScript版本的ProviderEvent
 */
public sealed interface ProviderEvent permits 
    ProviderEvent.StartMessage,
    ProviderEvent.AddContentBlock,
    ProviderEvent.UpdateContentBlock,
    ProviderEvent.UpdateContentBlockMetadata,
    ProviderEvent.EndMessage,
    ProviderEvent.ErrorEvent {

    /**
     * 消息开始事件
     */
    final class StartMessage implements ProviderEvent {
        private final String role;
        
        public StartMessage(String role) { this.role = role; }
        public String getRole() { return role; }
        
        public static StartMessageBuilder builder() { return new StartMessageBuilder(); }
        
        public static class StartMessageBuilder {
            private String role;
            public StartMessageBuilder role(String role) { this.role = role; return this; }
            public StartMessage build() { return new StartMessage(role); }
        }
    }

    /**
     * 内容块添加事件
     */
    final class AddContentBlock implements ProviderEvent {
        private final int index;
        private final ContentBlock block;
        
        public AddContentBlock(int index, ContentBlock block) { this.index = index; this.block = block; }
        public int getIndex() { return index; }
        public ContentBlock getBlock() { return block; }
        
        public static AddContentBlockBuilder builder() { return new AddContentBlockBuilder(); }
        
        public static class AddContentBlockBuilder {
            private int index;
            private ContentBlock block;
            public AddContentBlockBuilder index(int index) { this.index = index; return this; }
            public AddContentBlockBuilder block(ContentBlock block) { this.block = block; return this; }
            public AddContentBlock build() { return new AddContentBlock(index, block); }
        }
    }

    /**
     * 内容块更新事件
     */
    final class UpdateContentBlock implements ProviderEvent {
        private final int index;
        private final String delta;
        private final Boolean isFinal;
        
        public UpdateContentBlock(int index, String delta, Boolean isFinal) { 
            this.index = index; this.delta = delta; this.isFinal = isFinal; 
        }
        public int getIndex() { return index; }
        public String getDelta() { return delta; }
        public Boolean getIsFinal() { return isFinal; }
        
        public static UpdateContentBlockBuilder builder() { return new UpdateContentBlockBuilder(); }
        
        public static class UpdateContentBlockBuilder {
            private int index;
            private String delta;
            private Boolean isFinal;
            public UpdateContentBlockBuilder index(int index) { this.index = index; return this; }
            public UpdateContentBlockBuilder delta(String delta) { this.delta = delta; return this; }
            public UpdateContentBlockBuilder isFinal(Boolean isFinal) { this.isFinal = isFinal; return this; }
            public UpdateContentBlock build() { return new UpdateContentBlock(index, delta, isFinal); }
        }
    }

    /**
     * 内容块元数据更新事件
     */
    final class UpdateContentBlockMetadata implements ProviderEvent {
        private final int index;
        private final String key;
        private final Object value;
        
        public UpdateContentBlockMetadata(int index, String key, Object value) {
            this.index = index; this.key = key; this.value = value;
        }
        public int getIndex() { return index; }
        public String getKey() { return key; }
        public Object getValue() { return value; }
        
        public static UpdateContentBlockMetadataBuilder builder() { return new UpdateContentBlockMetadataBuilder(); }
        
        public static class UpdateContentBlockMetadataBuilder {
            private int index;
            private String key;
            private Object value;
            public UpdateContentBlockMetadataBuilder index(int index) { this.index = index; return this; }
            public UpdateContentBlockMetadataBuilder key(String key) { this.key = key; return this; }
            public UpdateContentBlockMetadataBuilder value(Object value) { this.value = value; return this; }
            public UpdateContentBlockMetadata build() { return new UpdateContentBlockMetadata(index, key, value); }
        }
    }

    /**
     * 消息结束事件
     */
    final class EndMessage implements ProviderEvent {
        public EndMessage() {}
        
        public static EndMessageBuilder builder() { return new EndMessageBuilder(); }
        
        public static class EndMessageBuilder {
            public EndMessage build() { return new EndMessage(); }
        }
    }

    /**
     * 错误事件
     */
    final class ErrorEvent implements ProviderEvent {
        private final String message;
        
        public ErrorEvent(String message) { this.message = message; }
        public String getMessage() { return message; }
        
        public static ErrorEventBuilder builder() { return new ErrorEventBuilder(); }
        
        public static class ErrorEventBuilder {
            private String message;
            public ErrorEventBuilder message(String message) { this.message = message; return this; }
            public ErrorEvent build() { return new ErrorEvent(message); }
        }
    }
}