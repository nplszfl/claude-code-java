package com.claude.codegen.types;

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