package com.schema.loader.ai;

import com.google.genai.Client;
import com.google.genai.errors.ApiException;
import com.google.genai.types.GenerateContentConfig;
import com.google.genai.types.GenerateContentResponse;
import com.schema.loader.config.GeminiConfig;
import com.schema.loader.exception.AIProviderException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

@Component
public class GeminiProvider implements AIProvider {

    private final Client client;
    private final String model;
    private final int maxRetries;
    private final GeminiPromptBuilder promptBuilder;

    @Autowired
    public GeminiProvider(GeminiConfig config, GeminiPromptBuilder promptBuilder) {
        this(config.createClient(), config.getModel(), config.getMaxRetries(), promptBuilder);
    }

    public GeminiProvider(Client client, String model, int maxRetries, GeminiPromptBuilder promptBuilder) {
        this.client = client;
        this.model = normalizeModelName(model);
        this.maxRetries = Math.max(0, Math.min(maxRetries, 2));
        this.promptBuilder = promptBuilder;
    }

    private static String normalizeModelName(String model) {
        if (model == null) {
            return "gemini-3.5-flash-lite";
        }
        String trimmed = model.trim();
        if (trimmed.isEmpty()) {
            return "gemini-3.5-flash-lite";
        }
        return trimmed.toLowerCase().replace(' ', '-');
    }

    @Override
    public String generateBlueprint(String prompt) {
        if (client == null) {
            throw new AIProviderException(
                    "GEMINI_API_KEY is not configured on the backend",
                    HttpStatus.SERVICE_UNAVAILABLE
            );
        }

        String fullPrompt = promptBuilder.buildBlueprintPrompt(prompt);
        GenerateContentConfig config = GenerateContentConfig.builder()
                .responseMimeType("application/json")
                .candidateCount(1)
                .build();

        int attempts = 0;
        while (true) {
            attempts++;
            try {
                GenerateContentResponse response = client.models.generateContent(model, fullPrompt, config);
                String rawText = response != null ? response.text() : null;
                if (!StringUtils.hasText(rawText)) {
                    throw new AIProviderException(
                            "Gemini returned an empty response",
                            HttpStatus.BAD_GATEWAY
                    );
                }
                return stripMarkdownFences(rawText);
            } catch (AIProviderException ex) {
                throw ex;
            } catch (ApiException ex) {
                if (isTransientStatus(ex.code()) && attempts <= maxRetries) {
                    continue;
                }
                throw mapApiException(ex);
            } catch (Exception ex) {
                if (isTransientException(ex) && attempts <= maxRetries) {
                    continue;
                }
                throw new AIProviderException(
                        "Failed to communicate with Gemini API: " + ex.getMessage(),
                        HttpStatus.BAD_GATEWAY,
                        ex
                );
            }
        }
    }

    static String stripMarkdownFences(String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim();
        if (trimmed.startsWith("```")) {
            int firstNewline = trimmed.indexOf('\n');
            if (firstNewline != -1) {
                trimmed = trimmed.substring(firstNewline + 1);
            } else {
                trimmed = trimmed.replaceFirst("^```[a-zA-Z]*", "");
            }
            if (trimmed.endsWith("```")) {
                trimmed = trimmed.substring(0, trimmed.length() - 3);
            }
        }
        return trimmed.trim();
    }

    private boolean isTransientStatus(int code) {
        return code == 429 || code == 500 || code == 502 || code == 503 || code == 504;
    }

    private boolean isTransientException(Exception ex) {
        String msg = ex.getMessage();
        if (msg == null) {
            return false;
        }
        String lower = msg.toLowerCase();
        return lower.contains("timeout") || lower.contains("timed out") || lower.contains("temporarily");
    }

    private AIProviderException mapApiException(ApiException ex) {
        int code = ex.code();
        if (code == 401 || code == 403) {
            return new AIProviderException(
                    "Gemini API authentication failed (check GEMINI_API_KEY)",
                    HttpStatus.SERVICE_UNAVAILABLE,
                    ex
            );
        }
        if (code == 404) {
            return new AIProviderException(
                    "Configured Gemini model '" + model + "' is unavailable",
                    HttpStatus.SERVICE_UNAVAILABLE,
                    ex
            );
        }
        if (code == 429) {
            return new AIProviderException(
                    "Gemini API quota or rate limit exceeded",
                    HttpStatus.SERVICE_UNAVAILABLE,
                    ex
            );
        }
        return new AIProviderException(
                "Gemini API error (" + code + "): " + ex.message(),
                HttpStatus.BAD_GATEWAY,
                ex
        );
    }
}
