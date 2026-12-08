package com.schema.loader.dto;

import jakarta.validation.constraints.NotBlank;

public class GenerateBlueprintRequest {

    @NotBlank(message = "Prompt must not be blank")
    private String prompt;

    public GenerateBlueprintRequest() {
    }

    public GenerateBlueprintRequest(String prompt) {
        this.prompt = prompt;
    }

    public String getPrompt() {
        return prompt;
    }

    public void setPrompt(String prompt) {
        this.prompt = prompt;
    }
}
