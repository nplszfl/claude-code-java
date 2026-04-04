package com.claude.codegen.tools;

import com.claude.codegen.types.ContentBlock;
import com.claude.codegen.types.TextContent;

import java.io.*;
import java.util.*;

/**
 * Bash工具 - 执行Shell命令
 */
public class BashTool {
    
    private static final java.util.logging.Logger log = 
        java.util.logging.Logger.getLogger(BashTool.class.getName());
    
    public static final Map<String, Object> INPUT_SCHEMA = Map.of(
        "type", "object",
        "properties", Map.of(
            "command", Map.of("type", "string", "description", "Shell命令"),
            "cwd", Map.of("type", "string", "description", "工作目录 (可选)")
        ),
        "required", List.of("command")
    );
    
    public static List<ContentBlock> execute(Map<String, Object> args) {
        String command = (String) args.get("command");
        String cwd = (String) args.get("cwd");
        
        if (command == null || command.isEmpty()) {
            return List.of(new TextContent(0, "Error: command is required"));
        }
        
        try {
            ProcessBuilder pb = new ProcessBuilder("sh", "-c", command);
            if (cwd != null && !cwd.isEmpty()) {
                pb.directory(new File(cwd));
            }
            pb.redirectErrorStream(true);
            
            Process process = pb.start();
            
            StringBuilder output = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    output.append(line).append("\n");
                }
            }
            
            int exitCode = process.waitFor();
            String result = output.length() > 0 ? output.toString() : "Exit code: " + exitCode;
            
            return List.of(new TextContent(0, result));
                
        } catch (Exception e) {
            log.info("Error executing command: " + command + " - " + e.getMessage());
            return List.of(new TextContent(0, "Error: " + e.getMessage()));
        }
    }
    
    public static ToolSchema<Map<String, Object>> createTool() {
        return ToolSchema.<Map<String, Object>>builder()
            .name("bash")
            .description("执行Shell命令并返回输出。注意：使用绝对路径，因为不支持~展开。")
            .inputSchema(INPUT_SCHEMA)
            .executor(BashTool::execute)
            .build();
    }
}