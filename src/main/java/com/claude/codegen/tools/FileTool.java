package com.claude.codegen.tools;

import com.claude.codegen.types.ContentBlock;
import com.claude.codegen.types.TextContent;

import java.io.*;
import java.nio.file.*;
import java.util.*;

/**
 * 文件操作工具 - 读取、写入、编辑文件
 */
public class FileTool {
    
    private static final java.util.logging.Logger log = 
        java.util.logging.Logger.getLogger(FileTool.class.getName());
    
    public static final Map<String, Object> READ_SCHEMA = Map.of(
        "type", "object",
        "properties", Map.of(
            "path", Map.of("type", "string", "description", "文件路径")
        ),
        "required", List.of("path")
    );
    
    public static final Map<String, Object> WRITE_SCHEMA = Map.of(
        "type", "object",
        "properties", Map.of(
            "path", Map.of("type", "string", "description", "文件路径"),
            "content", Map.of("type", "string", "description", "文件内容")
        ),
        "required", List.of("path", "content")
    );
    
    public static final Map<String, Object> EDIT_SCHEMA = Map.of(
        "type", "object",
        "properties", Map.of(
            "path", Map.of("type", "string", "description", "文件路径"),
            "oldString", Map.of("type", "string", "description", "要替换的文本"),
            "newString", Map.of("type", "string", "description", "替换后的文本")
        ),
        "required", List.of("path", "oldString", "newString")
    );
    
    public static final Map<String, Object> LIST_SCHEMA = Map.of(
        "type", "object",
        "properties", Map.of(
            "path", Map.of("type", "string", "description", "目录路径"),
            "recursive", Map.of("type", "boolean", "description", "是否递归列出")
        ),
        "required", List.of("path")
    );
    
    public static List<ContentBlock> read(Map<String, Object> args) {
        String path = (String) args.get("path");
        
        if (path == null || path.isEmpty()) {
            return error("path is required");
        }
        
        try {
            Path filePath = Paths.get(path);
            if (!Files.exists(filePath)) {
                return error("File not found: " + path);
            }
            
            String content = Files.readString(filePath);
            return List.of(new TextContent(0, content));
                
        } catch (Exception e) {
            log.info("Error reading file: " + path + " - " + e.getMessage());
            return error("Error: " + e.getMessage());
        }
    }
    
    public static List<ContentBlock> write(Map<String, Object> args) {
        String path = (String) args.get("path");
        String content = (String) args.get("content");
        
        if (path == null || content == null) {
            return error("path and content are required");
        }
        
        try {
            Path filePath = Paths.get(path);
            Files.createDirectories(filePath.getParent());
            Files.writeString(filePath, content);
            
            return List.of(new TextContent(0, "File written: " + path));
                
        } catch (Exception e) {
            log.info("Error writing file: " + path + " - " + e.getMessage());
            return error("Error: " + e.getMessage());
        }
    }
    
    public static List<ContentBlock> edit(Map<String, Object> args) {
        String path = (String) args.get("path");
        String oldString = (String) args.get("oldString");
        String newString = (String) args.get("newString");
        
        if (path == null || oldString == null || newString == null) {
            return error("path, oldString, and newString are required");
        }
        
        try {
            Path filePath = Paths.get(path);
            if (!Files.exists(filePath)) {
                return error("File not found: " + path);
            }
            
            String content = Files.readString(filePath);
            
            if (!content.contains(oldString)) {
                return error("oldString not found in file");
            }
            
            String newContent = content.replace(oldString, newString);
            Files.writeString(filePath, newContent);
            
            return List.of(new TextContent(0, "File edited: " + path));
                
        } catch (Exception e) {
            log.info("Error editing file: " + path + " - " + e.getMessage());
            return error("Error: " + e.getMessage());
        }
    }
    
    public static List<ContentBlock> list(Map<String, Object> args) {
        String path = (String) args.get("path");
        Boolean recursive = (Boolean) args.getOrDefault("recursive", false);
        
        if (path == null || path.isEmpty()) {
            return error("path is required");
        }
        
        try {
            Path dirPath = Paths.get(path);
            if (!Files.exists(dirPath) || !Files.isDirectory(dirPath)) {
                return error("Directory not found: " + path);
            }
            
            StringBuilder sb = new StringBuilder();
            listDirectory(sb, dirPath, recursive ? Integer.MAX_VALUE : 1, 0);
            
            return List.of(new TextContent(0, sb.toString()));
                
        } catch (Exception e) {
            log.info("Error listing directory: " + path + " - " + e.getMessage());
            return error("Error: " + e.getMessage());
        }
    }
    
    private static void listDirectory(StringBuilder sb, Path dir, int maxDepth, int currentDepth) {
        if (currentDepth > maxDepth) return;
        
        try (var entries = Files.list(dir)) {
            entries.sorted().forEach(entry -> {
                String name = entry.getFileName().toString();
                if (name.startsWith(".")) return;
                
                sb.append("  ".repeat(currentDepth));
                sb.append(Files.isDirectory(entry) ? "📁 " : "📄 ");
                sb.append(name);
                sb.append("\n");
                
                if (Files.isDirectory(entry) && currentDepth < maxDepth) {
                    listDirectory(sb, entry, maxDepth, currentDepth + 1);
                }
            });
        } catch (IOException e) {
            sb.append("Error: ").append(e.getMessage());
        }
    }
    
    private static List<ContentBlock> error(String msg) {
        return List.of(new TextContent(0, msg));
    }
    
    public static ToolSchema<Map<String, Object>> createReadTool() {
        return ToolSchema.<Map<String, Object>>builder()
            .name("read")
            .description("读取文件内容")
            .inputSchema(READ_SCHEMA)
            .executor(FileTool::read)
            .build();
    }
    
    public static ToolSchema<Map<String, Object>> createWriteTool() {
        return ToolSchema.<Map<String, Object>>builder()
            .name("write")
            .description("创建或覆盖文件")
            .inputSchema(WRITE_SCHEMA)
            .executor(FileTool::write)
            .build();
    }
    
    public static ToolSchema<Map<String, Object>> createEditTool() {
        return ToolSchema.<Map<String, Object>>builder()
            .name("edit")
            .description("编辑文件 - 替换指定文本")
            .inputSchema(EDIT_SCHEMA)
            .executor(FileTool::edit)
            .build();
    }
    
    public static ToolSchema<Map<String, Object>> createListTool() {
        return ToolSchema.<Map<String, Object>>builder()
            .name("list")
            .description("列出目录内容")
            .inputSchema(LIST_SCHEMA)
            .executor(FileTool::list)
            .build();
    }
}