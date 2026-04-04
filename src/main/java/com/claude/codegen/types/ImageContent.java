package com.claude.codegen.types;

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
        private String type;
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