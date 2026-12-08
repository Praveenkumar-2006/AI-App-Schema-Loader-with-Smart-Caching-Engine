package com.schema.loader.ai;

import org.springframework.stereotype.Component;

@Component
public class AIProviderManager {

    private final AIProvider activeProvider;

    public AIProviderManager(GeminiProvider geminiProvider) {
        this.activeProvider = geminiProvider;
    }

    public AIProvider getActiveProvider() {
        return activeProvider;
    }
}
