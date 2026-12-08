package com.schema.loader.ai;

import org.springframework.stereotype.Component;

@Component
public class GeminiPromptBuilder {

    public String buildBlueprintPrompt(String userPrompt) {
        return """
                You are an application schema generator.

                Generate a complete application blueprint based on the user's application description.

                Requirements:
                1. Generate EXACTLY 10 distinct pages.
                2. Give every page a unique, stable kebab-case or snake_case pageId (e.g. "patients", "lab_reports").
                3. Give every page a non-empty pageName.
                4. Include at least 1 field definition for every page. Each field object must have ONLY: "fieldName", "label", "type" ("text", "number", "date", "boolean", "email", or "select"), and "required" (boolean).
                5. Include 3 to 5 realistic sample records per page.
                6. Every record object must use keys that match the page's fieldName values.
                7. Return ONLY one valid JSON object. Do not include Markdown fences or explanatory text.

                Required JSON schema:
                {
                  "appName": "string",
                  "description": "string",
                  "pages": [
                    {
                      "pageId": "string",
                      "pageName": "string",
                      "fields": [
                        {
                          "fieldName": "string",
                          "label": "string",
                          "type": "text|number|date|boolean|email|select",
                          "required": true
                        }
                      ],
                      "records": [
                        {
                          "<fieldName>": "value"
                        }
                      ]
                    }
                  ]
                }

                User application description:
                %s
                """.formatted(userPrompt == null ? "" : userPrompt.trim());
    }
}
