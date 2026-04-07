package com.claude.codegen.provider;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Provider工厂类 - 根据配置创建不同的LLM Provider
 * 支持多种主流大模型API
 */
public class ProviderFactory {
    
    /**
     * Provider类型枚举
     */
    public enum ProviderType {
        ANTHROPIC("Anthropic Claude", "https://api.anthropic.com/v1"),
        OPENAI("OpenAI", "https://api.openai.com/v1"),
        AZURE_OPENAI("Azure OpenAI", "{your-resource-url}/openai/deployments/{deployment-name}"),
        DEEPSEEK("DeepSeek", "https://api.deepseek.com/v1"),
        GEMINI("Google Gemini", "https://generativelanguage.googleapis.com/v1"),
        OLLAMA("Ollama (本地)", "http://localhost:11434"),
        MOONSHOT("月之暗面 (Moonshot)", "https://api.moonshot.cn/v1"),
        ZHIPU("智谱AI (GLM)", "https://open.bigmodel.cn/api/paas/v4"),
        TONGYI("阿里云通义千问", "https://dashscope.aliyuncs.com/compatible-mode/v1"),
        SPARK("讯飞星火", "https://spark-api.xf-yun.com/v3.5");
        
        private final String displayName;
        private final String baseUrl;
        
        ProviderType(String displayName, String baseUrl) {
            this.displayName = displayName;
            this.baseUrl = baseUrl;
        }
        
        public String getDisplayName() { return displayName; }
        public String getBaseUrl() { return baseUrl; }
    }
    
    private static final Map<ProviderType, Supplier<Provider>> PROVIDER_BUILDERS = new HashMap<>();
    
    static {
        // 注册Provider构建器
        // 注意：这些需要相应的依赖和配置
    }
    
    /**
     * 根据类型创建Provider
     * @param type Provider类型
     * @param config 配置
     * @return Provider实例
     */
    public static Provider createProvider(ProviderType type, ProviderConfig config) {
        return switch (type) {
            case ANTHROPIC -> new AnthropicProvider((AnthropicProvider.Config) config);
            case OPENAI -> new OpenAIProvider((OpenAIProvider.Config) config);
            case DEEPSEEK -> new DeepSeekProvider((DeepSeekProvider.Config) config);
            case GEMINI -> new GeminiProvider((GeminiProvider.Config) config);
            case AZURE_OPENAI -> new AzureOpenAIProvider((AzureOpenAIProvider.Config) config);
            case OLLAMA -> new OllamaProvider((OllamaProvider.Config) config);
            case MOONSHOT -> new MoonshotProvider((MoonshotProvider.Config) config);
            case ZHIPU -> new ZhipuProvider((ZhipuProvider.Config) config);
            case TONGYI -> new TongyiProvider((TongyiProvider.Config) config);
            case SPARK -> new SparkProvider((SparkProvider.Config) config);
        };
    }
    
    /**
     * 根据模型名称自动推断Provider类型
     * @param model 模型名称
     * @return Provider类型
     */
    public static ProviderType inferProviderType(String model) {
        if (model == null) return ProviderType.ANTHROPIC;
        
        String lowerModel = model.toLowerCase();
        
        if (lowerModel.contains("claude")) return ProviderType.ANTHROPIC;
        if (lowerModel.startsWith("gpt-") || lowerModel.equals("o1") || lowerModel.equals("o1-mini") || lowerModel.equals("o3-mini")) {
            return ProviderType.OPENAI;
        }
        if (lowerModel.startsWith("deepseek")) return ProviderType.DEEPSEEK;
        if (lowerModel.startsWith("gemini")) return ProviderType.GEMINI;
        if (lowerModel.startsWith("moonshot") || lowerModel.contains("kimi")) return ProviderType.MOONSHOT;
        if (lowerModel.startsWith("glm-")) return ProviderType.ZHIPU;
        if (lowerModel.startsWith("qwen")) return ProviderType.TONGYI;
        if (lowerModel.startsWith("spark")) return ProviderType.SPARK;
        
        // 默认返回Anthropic
        return ProviderType.ANTHROPIC;
    }
    
    /**
     * 获取所有支持的Provider类型
     */
    public static ProviderType[] getSupportedProviders() {
        return ProviderType.values();
    }
    
    /**
     * 通用的Provider配置接口
     */
    public interface ProviderConfig {}
}