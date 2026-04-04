package com.claude.codegen.types;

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