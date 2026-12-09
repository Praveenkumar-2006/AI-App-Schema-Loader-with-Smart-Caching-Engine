package com.schema.loader.controller;

import com.schema.loader.dto.ApplicationResponse;
import com.schema.loader.dto.ApplicationSummaryResponse;
import com.schema.loader.dto.GenerateApplicationResponse;
import com.schema.loader.dto.PageSchemaSummaryResponse;
import com.schema.loader.exception.AIProviderException;
import com.schema.loader.exception.ConflictException;
import com.schema.loader.exception.ResourceNotFoundException;
import com.schema.loader.exception.SchemaValidationException;
import com.schema.loader.service.ApplicationService;
import com.schema.loader.service.BlueprintGenerationService;
import com.schema.loader.service.PageSchemaService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ApplicationController.class)
class ApplicationControllerWebMvcTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ApplicationService applicationService;

    @MockitoBean
    private PageSchemaService pageSchemaService;

    @MockitoBean
    private BlueprintGenerationService blueprintGenerationService;

    @Test
    void createApplication_returns201() throws Exception {
        UUID id = UUID.randomUUID();
        Instant now = Instant.now();
        when(applicationService.createApplication(any()))
                .thenReturn(new ApplicationResponse(id, "Clinic", "Desc", "Health", 0L, now, now));

        mockMvc.perform(post("/api/applications")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Clinic\",\"description\":\"Desc\",\"category\":\"Health\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(id.toString()))
                .andExpect(jsonPath("$.name").value("Clinic"));
    }

    @Test
    void createApplication_blankNameReturns400() throws Exception {
        mockMvc.perform(post("/api/applications")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"   \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void createApplication_duplicateNameReturns409() throws Exception {
        when(applicationService.createApplication(any()))
                .thenThrow(new ConflictException("Application already exists"));

        mockMvc.perform(post("/api/applications")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Clinic\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));
    }

    @Test
    void listApplications_returnsSummaries() throws Exception {
        UUID id = UUID.randomUUID();
        when(applicationService.listApplications())
                .thenReturn(List.of(new ApplicationSummaryResponse(id, "Clinic", "Desc", "Health", 10L, Instant.now())));

        mockMvc.perform(get("/api/applications"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].pageCount").value(10));
    }

    @Test
    void getApplication_malformedUuidReturns400() throws Exception {
        mockMvc.perform(get("/api/applications/not-a-uuid"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void getApplication_unknownIdReturns404() throws Exception {
        UUID id = UUID.randomUUID();
        when(applicationService.getApplication(id))
                .thenThrow(new ResourceNotFoundException("Application not found"));

        mockMvc.perform(get("/api/applications/{id}", id))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void updateApplication_returns200() throws Exception {
        UUID id = UUID.randomUUID();
        Instant now = Instant.now();
        when(applicationService.updateApplication(eq(id), any()))
                .thenReturn(new ApplicationResponse(id, "Updated", "D", "C", 2L, now, now));

        mockMvc.perform(put("/api/applications/{id}", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Updated\",\"description\":\"D\",\"category\":\"C\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Updated"));
    }

    @Test
    void deleteApplication_returns204And404WhenMissing() throws Exception {
        UUID id = UUID.randomUUID();
        mockMvc.perform(delete("/api/applications/{id}", id))
                .andExpect(status().isNoContent());

        UUID missing = UUID.randomUUID();
        doThrow(new ResourceNotFoundException("Not found")).when(applicationService).deleteApplication(missing);
        mockMvc.perform(delete("/api/applications/{id}", missing))
                .andExpect(status().isNotFound());
    }

    @Test
    void listApplicationSchemas_returnsSummariesWithoutSchemaJson() throws Exception {
        UUID appId = UUID.randomUUID();
        UUID pageId = UUID.randomUUID();
        when(pageSchemaService.listSummaries(appId))
                .thenReturn(List.of(new PageSchemaSummaryResponse(pageId, "Patients", 0, 1, Instant.now())));

        mockMvc.perform(get("/api/applications/{id}/schemas", appId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].pageName").value("Patients"))
                .andExpect(jsonPath("$[0].schemaJson").doesNotExist());
    }

    @Test
    void generateApplication_returns201AndMaps502And422() throws Exception {
        UUID appId = UUID.randomUUID();
        ApplicationSummaryResponse appSummary = new ApplicationSummaryResponse(
                appId, "Clinic", "Build a clinic", "Health", 10L, Instant.now());
        doReturn(new GenerateApplicationResponse(appSummary, List.of()))
                .when(blueprintGenerationService).generateAndSave(any());

        mockMvc.perform(post("/api/applications/generate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Clinic\",\"description\":\"Build a clinic\",\"category\":\"Health\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.application.name").value("Clinic"));

        doThrow(new AIProviderException("Gemini down", HttpStatus.BAD_GATEWAY))
                .when(blueprintGenerationService).generateAndSave(any());
        mockMvc.perform(post("/api/applications/generate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Clinic\",\"description\":\"Build a clinic\"}"))
                .andExpect(status().isBadGateway());

        doThrow(new SchemaValidationException("Must contain 10 pages"))
                .when(blueprintGenerationService).generateAndSave(any());
        mockMvc.perform(post("/api/applications/generate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Clinic\",\"description\":\"Build a clinic\"}"))
                .andExpect(status().isUnprocessableEntity());
    }
}
