package com.claude.codegen.tools;

import java.util.*;

/**
 * 默认工具注册表
 * 对应TypeScript版本的TOOLS
 */
public final class DefaultTools {
    
    private DefaultTools() {} // 工具类
    
    public static final List<ToolSchema<?>> ALL = List.of(
        BashTool.createTool(),
        FileTool.createReadTool(),
        FileTool.createWriteTool(),
        FileTool.createEditTool(),
        FileTool.createListTool(),
        SearchTool.createTool()
    );
    
    /**
     * 根据名称查找工具
     */
    public static Optional<ToolSchema<?>> find(String name) {
        return ALL.stream()
            .filter(t -> t.getName().equals(name))
            .findFirst();
    }
}