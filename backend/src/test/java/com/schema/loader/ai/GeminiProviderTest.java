package com.schema.loader.ai;

import com.google.genai.Client;
import com.google.genai.Models;
import com.google.genai.errors.ApiException;
import com.google.genai.types.GenerateContentConfig;
import com.google.genai.types.GenerateContentResponse;
import com.schema.loader.exception.AIProviderException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GeminiProviderTest {

    @Mock
    private Client mockClient;

    @Mock
    private Models mockModels;

    private GeminiPromptBuilder promptBuilder;

    @BeforeEach
    void setUp() {
        promptBuilder = new GeminiPromptBuilder();
        ReflectionTestUtils.setField(mockClient, "models", mockModels);
    }

    @Test
    void generateBlueprint_whenClientNull_throwsServiceUnavailable() {
        GeminiProvider provider = new GeminiProvider(null, "gemini-3.5-flash-lite", 2, promptBuilder);

        AIProviderException ex = assertThrows(
                AIProviderException.class,
                () -> provider.generateBlueprint("Build a hospital app")
        );

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, ex.getStatus());
    }

    @Test
    void generateBlueprint_stripsMarkdownFences() {
        GenerateContentResponse response = mock(GenerateContentResponse.class);
        when(response.text()).thenReturn("```json\n{\"appName\":\"Test\"}\n```");
        when(mockModels.generateContent(eq("gemini-3.5-flash-lite"), anyString(), any(GenerateContentConfig.class)))
                .thenReturn(response);

        GeminiProvider provider = new GeminiProvider(mockClient, "gemini-3.5-flash-lite", 2, promptBuilder);
        String result = provider.generateBlueprint("Build a hospital app");

        assertEquals("{\"appName\":\"Test\"}", result);
    }

    @Test
    void generateBlueprint_whenResponseEmpty_throwsBadGateway() {
        GenerateContentResponse response = mock(GenerateContentResponse.class);
        when(response.text()).thenReturn("   ");
        when(mockModels.generateContent(anyString(), anyString(), any(GenerateContentConfig.class)))
                .thenReturn(response);

        GeminiProvider provider = new GeminiProvider(mockClient, "gemini-3.5-flash-lite", 2, promptBuilder);

        AIProviderException ex = assertThrows(
                AIProviderException.class,
                () -> provider.generateBlueprint("Build a hospital app")
        );

        assertEquals(HttpStatus.BAD_GATEWAY, ex.getStatus());
    }

    @Test
    void generateBlueprint_retriesTransientErrorAndSucceeds() {
        ApiException transientError = mock(ApiException.class);
        when(transientError.code()).thenReturn(503);

        GenerateContentResponse okResponse = mock(GenerateContentResponse.class);
        when(okResponse.text()).thenReturn("{\"appName\":\"Recovered\"}");

        when(mockModels.generateContent(anyString(), anyString(), any(GenerateContentConfig.class)))
                .thenThrow(transientError)
                .thenReturn(okResponse);

        GeminiProvider provider = new GeminiProvider(mockClient, "gemini-3.5-flash-lite", 2, promptBuilder);
        String result = provider.generateBlueprint("Build a hospital app");

        assertEquals("{\"appName\":\"Recovered\"}", result);
        verify(mockModels, times(2)).generateContent(anyString(), anyString(), any(GenerateContentConfig.class));
    }

    @Test
    void generateBlueprint_doesNotRetryNonTransientAuthError() {
        ApiException authError = mock(ApiException.class);
        when(authError.code()).thenReturn(401);

        when(mockModels.generateContent(anyString(), anyString(), any(GenerateContentConfig.class)))
                .thenThrow(authError);

        GeminiProvider provider = new GeminiProvider(mockClient, "gemini-3.5-flash-lite", 2, promptBuilder);

        AIProviderException ex = assertThrows(
                AIProviderException.class,
                () -> provider.generateBlueprint("Build a hospital app")
        );

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, ex.getStatus());
        verify(mockModels, times(1)).generateContent(anyString(), anyString(), any(GenerateContentConfig.class));
    }
}
