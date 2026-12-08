package com.schema.loader.config;

import com.google.genai.Client;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;

@Configuration
public class GeminiConfig {

    @Value("${app.ai.gemini.api-key:}")
    private String apiKey;

    @Value("${app.ai.gemini.model:gemini-3.5-flash-lite}")
    private String model;

    @Value("${app.ai.gemini.max-retries:2}")
    private int maxRetries;

    /**
     * Builds a Gemini Client from the backend environment API key, or null if not configured.
     */
    public Client createClient() {
        if (!StringUtils.hasText(apiKey)) {
            return null;
        }
        return Client.builder()
                .apiKey(apiKey.trim())
                .build();
    }

    public String getModel() {
        return model;
    }

    public int getMaxRetries() {
        return maxRetries;
    }

    public boolean isApiKeyConfigured() {
        return StringUtils.hasText(apiKey);
    }
}
