package com.claude.codegen.tools;

import com.claude.codegen.types.ContentBlock;
import com.claude.codegen.types.TextContent;

import java.net.URI;
import java.net.http.*;
import java.net.URLEncoder;
import java.util.*;

/**
 * 搜索工具 - Web搜索
 */
public class SearchTool {
    
    private static final java.util.logging.Logger log = 
        java.util.logging.Logger.getLogger(SearchTool.class.getName());
    
    public static final Map<String, Object> INPUT_SCHEMA = Map.of(
        "type", "object",
        "properties", Map.of(
            "query", Map.of("type", "string", "description", "搜索查询"),
            "count", Map.of("type", "number", "description", "返回结果数量 (默认5)")
        ),
        "required", List.of("query")
    );
    
    private static final HttpClient httpClient = HttpClient.newHttpClient();
    
    public static List<ContentBlock> search(Map<String, Object> args) {
        String query = (String) args.get("query");
        
        if (query == null || query.isEmpty()) {
            return List.of(new TextContent(0, "Error: query is required"));
        }
        
        int count = args.containsKey("count") ? ((Number) args.get("count")).intValue() : 5;
        
        try {
            String url = String.format(
                "https://html.duckduckgo.com/html/?q=%s&b=%d",
                URLEncoder.encode(query, "UTF-8"),
                count
            );
            
            HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .header("User-Agent", "Mozilla/5.0 (compatible; ClaudeCodeJava/1.0)")
                .GET()
                .build();
            
            HttpResponse<String> response = httpClient.send(request, 
                HttpResponse.BodyHandlers.ofString());
            
            if (response.statusCode() != 200) {
                return List.of(new TextContent(0, "Search failed with status: " + response.statusCode()));
            }
            
            String results = parseSearchResults(response.body(), count);
            return List.of(new TextContent(0, results));
                
        } catch (Exception e) {
            log.info("Error performing search: " + e.getMessage());
            return List.of(new TextContent(0, "Error: " + e.getMessage()));
        }
    }
    
    private static String parseSearchResults(String html, int maxResults) {
        StringBuilder sb = new StringBuilder();
        sb.append("搜索结果:\n\n");
        
        java.util.regex.Pattern pattern = java.util.regex.Pattern.compile(
            "<a class=\"result__a\"[^>]*href=\"([^\"]+)\"[^>]*>([^<]+)</a>",
            java.util.regex.Pattern.CASE_INSENSITIVE
        );
        
        java.util.regex.Matcher matcher = pattern.matcher(html);
        int count = 0;
        
        while (matcher.find() && count < maxResults) {
            String link = matcher.group(1);
            String title = matcher.group(2).replaceAll("<[^>]+>", "");
            
            if (link != null && link.contains("uddg=")) {
                int start = link.indexOf("uddg=") + 5;
                int end = link.indexOf("&", start);
                if (end == -1) end = link.length();
                try {
                    link = java.net.URLDecoder.decode(link.substring(start, end), "UTF-8");
                } catch (Exception e) {}
            }
            
            sb.append(String.format("%d. %s\n   %s\n\n", count + 1, title, link));
            count++;
        }
        
        if (count == 0) {
            sb.append("未找到结果");
        }
        
        return sb.toString();
    }
    
    public static ToolSchema<Map<String, Object>> createTool() {
        return ToolSchema.<Map<String, Object>>builder()
            .name("search")
            .description("执行Web搜索")
            .inputSchema(INPUT_SCHEMA)
            .executor(SearchTool::search)
            .build();
    }
}