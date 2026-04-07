package com.claude.codegen.provider;

import com.claude.codegen.tools.ToolSchema;
import com.claude.codegen.types.*;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.*;
import java.util.*;
import java.util.function.Consumer;

/**
 * 讯飞星火 (Spark) Provider实现
 * 支持 Spark 系列模型
 * 文档: https://www.xfyun.cn/doc/spark/Web.html
 */
public class SparkProvider implements Provider {
    
    private static final java.util.logging.Logger log = 
        java.util.logging.Logger.getLogger(SparkProvider.class.getName());
    
    private final String appId;
    private final String apiKey;
    private final String apiSecret;
    private final String domain;
    private final String defaultModel;
    private final int maxTokens;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final HttpClient httpClient = HttpClient.newHttpClient();
    
    // 讯飞星火API地址
    private static final String SPARK_HOST = "spark-api.xf-yun.com";
    private static final String SPARK_PATH = "/v3.5/chat";
    
    public SparkProvider(Config config) {
        this.appId = config.getAppId();
        this.apiKey = config.getApiKey();
        this.apiSecret = config.getApiSecret();
        this.domain = config.getDomain() != null ? config.getDomain() : "generalv3.5";
        this.defaultModel = config.getDefaultModel();
        this.maxTokens = config.getMaxTokens();
    }
    
    @Override
    public void complete(
        List<ConversationItem> conversation,
        String model,
        List<ToolSchema<?>> tools,
        Consumer<ProviderEvent> eventConsumer
    ) {
        try {
            // 讯飞使用不同的鉴权方式，需要生成鉴权URL
            String authUrl = generateAuthUrl();
            
            List<Map<String, Object>> messages = toSparkMessages(conversation);
            
            Map<String, Object> requestBody = new HashMap<>();
            requestBody.put("domain", domain);
            requestBody.put("temperature", 0.5);
            requestBody.put("max_tokens", maxTokens);
            requestBody.put("messages", messages);
            
            // 讯飞星火不支持tools，转换为提示词
            if (tools != null && !tools.isEmpty()) {
                String toolDesc = convertToolsToDescription(tools);
                // 在最后一条用户消息后添加工具描述
            }
            
            String jsonBody = objectMapper.writeValueAsString(requestBody);
            
            HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(authUrl))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(jsonBody))
                .build();
            
            HttpResponse<String> response = httpClient.send(request,
                HttpResponse.BodyHandlers.ofString());
            
            if (response.statusCode() != 200) {
                eventConsumer.accept(new ProviderEvent.ErrorEvent("Spark API error: " + response.statusCode() + " - " + response.body()));
                return;
            }
            
            processResponse(response.body(), eventConsumer);
            
        } catch (Exception e) {
            log.info("Error in Spark complete: " + e.getMessage());
            eventConsumer.accept(new ProviderEvent.ErrorEvent(e.getMessage()));
        }
    }
    
    /**
     * 生成讯飞鉴权URL
     */
    private String generateAuthUrl() throws Exception {
        String host = SPARK_HOST;
        String path = SPARK_PATH;
        
        // 生成RFC1123格式的时间戳
        java.time.ZoneId zoneId = java.time.ZoneId.of("UTC");
        java.time.ZonedDateTime now = java.time.ZonedDateTime.now(zoneId);
        java.time.format.DateTimeFormatter formatter = java.time.format.DateTimeFormatter.ofPattern("EEE, dd MMM yyyy HH:mm:ss z");
        String date = now.format(formatter);
        
        String signatureOrigin = "host: " + host + "\n" + "date: " + date + "\n" + "GET " + path + " HTTP/1.1";
        
        // 使用HMAC-SHA256签名
        javax.crypto.Mac mac = javax.crypto.Mac.getInstance("HmacSHA256");
        mac.init(new javax.crypto.spec.SecretKeySpec(apiSecret.getBytes(), "HmacSHA256"));
        String signatureSha = Base64.getEncoder().encodeToString(mac.doFinal(signatureOrigin.getBytes()));
        
        String authorizationOrigin = String.format(
            "hmac algorithm=\"hmac-sha256\", headers=\"host date request-line\", signature=\"%s\"",
            signatureSha
        );
        
        String authorization = Base64.getEncoder().encodeToString(authorizationOrigin.getBytes());
        
        return "wss://" + host + path + 
            "?authorization=" + authorization.replace("\n", "") + 
            "&host=" + host + 
            "&date=" + date.replace(" ", "%20");
    }
    
    private void processResponse(String responseBody, Consumer<ProviderEvent> eventConsumer) {
        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> response = objectMapper.readValue(responseBody, Map.class);
            
            @SuppressWarnings("unchecked")
            Map<String, Object> choices = (Map<String, Object>) response.get("choices");
            if (choices == null) {
                eventConsumer.accept(new ProviderEvent.ErrorEvent("Invalid response from Spark API"));
                return;
            }
            
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> messages = (List<Map<String, Object>>) choices.get("messages");
            if (messages == null || messages.isEmpty()) {
                eventConsumer.accept(new ProviderEvent.EndMessage());
                return;
            }
            
            eventConsumer.accept(new ProviderEvent.StartMessage("assistant"));
            
            int contentIndex = 0;
            for (Map<String, Object> msg : messages) {
                String role = (String) msg.get("role");
                String content = (String) msg.get("content");
                
                if (content != null && !content.isEmpty()) {
                    eventConsumer.accept(new ProviderEvent.AddContentBlock(contentIndex,
                        new TextContent(contentIndex, content)));
                    eventConsumer.accept(new ProviderEvent.UpdateContentBlock(contentIndex, content, true));
                    contentIndex++;
                }
            }
            
            eventConsumer.accept(new ProviderEvent.EndMessage());
            
        } catch (Exception e) {
            log.info("Error processing Spark response: " + e.getMessage());
            eventConsumer.accept(new ProviderEvent.ErrorEvent(e.getMessage()));
        }
    }
    
    private List<Map<String, Object>> toSparkMessages(List<ConversationItem> conversation) {
        List<Map<String, Object>> result = new ArrayList<>();
        
        for (ConversationItem item : conversation) {
            if (item instanceof Message msg) {
                Map<String, Object> message = new HashMap<>();
                message.put("role", msg.getRole() == Message.Role.system ? "system" : 
                    (msg.getRole() == Message.Role.user ? "user" : "assistant"));
                
                String content = msg.getContent().stream()
                    .filter(b -> b instanceof TextContent)
                    .map(b -> ((TextContent) b).getText())
                    .reduce("", String::concat);
                
                message.put("content", content);
                result.add(message);
            }
        }
        
        return result;
    }
    
    private String convertToolsToDescription(List<ToolSchema<?>> tools) {
        StringBuilder sb = new StringBuilder("\n\n你可以使用以下工具:\n");
        for (ToolSchema<?> t : tools) {
            sb.append("- ").append(t.getName()).append(": ").append(t.getDescription()).append("\n");
        }
        return sb.toString();
    }
    
    @Override
    public List<String> getSupportedModels() {
        return List.of(
            "generalv3.5",       // 星火V3.5
            "generalv3",         // 星火V3
            "generalv2",         // 星火V2
            "general",           // 星火V1
            "text",              // 文本生成
            "wenda",             // 问答
            "api"                // API专用
        );
    }
    
    // 配置类
    public static class Config implements ProviderFactory.ProviderConfig {
        private String appId;
        private String apiKey;
        private String apiSecret;
        private String domain = "generalv3.5";
        private String defaultModel = "generalv3.5";
        private int maxTokens = 4096;
        
        public Config() {}
        
        public String getAppId() { return appId; }
        public void setAppId(String appId) { this.appId = appId; }
        public String getApiKey() { return apiKey; }
        public void setApiKey(String apiKey) { this.apiKey = apiKey; }
        public String getApiSecret() { return apiSecret; }
        public void setApiSecret(String apiSecret) { this.apiSecret = apiSecret; }
        public String getDomain() { return domain; }
        public void setDomain(String domain) { this.domain = domain; }
        public String getDefaultModel() { return defaultModel; }
        public void setDefaultModel(String defaultModel) { this.defaultModel = defaultModel; }
        public int getMaxTokens() { return maxTokens; }
        public void setMaxTokens(int maxTokens) { this.maxTokens = maxTokens; }
        
        public static ConfigBuilder builder() { return new ConfigBuilder(); }
        
        public static class ConfigBuilder {
            private String appId;
            private String apiKey;
            private String apiSecret;
            private String domain = "generalv3.5";
            private String defaultModel = "generalv3.5";
            private int maxTokens = 4096;
            
            public ConfigBuilder appId(String appId) { this.appId = appId; return this; }
            public ConfigBuilder apiKey(String apiKey) { this.apiKey = apiKey; return this; }
            public ConfigBuilder apiSecret(String apiSecret) { this.apiSecret = apiSecret; return this; }
            public ConfigBuilder domain(String domain) { this.domain = domain; return this; }
            public ConfigBuilder defaultModel(String defaultModel) { this.defaultModel = defaultModel; return this; }
            public ConfigBuilder maxTokens(int maxTokens) { this.maxTokens = maxTokens; return this; }
            public Config build() {
                Config c = new Config();
                c.appId = appId;
                c.apiKey = apiKey;
                c.apiSecret = apiSecret;
                c.domain = domain;
                c.defaultModel = defaultModel;
                c.maxTokens = maxTokens;
                return c;
            }
        }
    }
}