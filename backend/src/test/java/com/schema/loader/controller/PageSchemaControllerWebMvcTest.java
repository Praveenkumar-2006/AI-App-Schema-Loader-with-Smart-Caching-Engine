package com.schema.loader.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.schema.loader.dto.PageSchemaResponse;
import com.schema.loader.dto.PageSchemaVersionResponse;
import com.schema.loader.dto.PageSchemaVersionSummaryResponse;
import com.schema.loader.dto.RestorePageVersionResponse;
import com.schema.loader.exception.ConflictException;
import com.schema.loader.exception.ResourceNotFoundException;
import com.schema.loader.exception.SchemaValidationException;
import com.schema.loader.service.PageSchemaService;
import com.schema.loader.service.PageSchemaService.PageReadResult;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(PageSchemaController.class)
class PageSchemaControllerWebMvcTest {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PageSchemaService pageSchemaService;

    @Test
    void getSchema_setsCacheAndTimingHeaders() throws Exception {
        UUID pageId = UUID.randomUUID();
        UUID appId = UUID.randomUUID();
        PageSchemaResponse page = new PageSchemaResponse(
                pageId, appId, "Clinic", "Patients", 0, 1, OBJECT_MAPPER.readTree("{\"fields\":[]}"));

        when(pageSchemaService.getPage(pageId))
                .thenReturn(new PageReadResult(page, false, 12L, 1000L));

        mockMvc.perform(get("/api/schemas/{id}", pageId))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Cache", "MISS"))
                .andExpect(header().string("X-DB-Millis", "12"))
                .andExpect(header().string("X-Simulated-Delay-Millis", "1000"))
                .andExpect(jsonPath("$.pageName").value("Patients"));
    }

    @Test
    void getSchema_malformedUuidReturns400AndUnknownReturns404() throws Exception {
        mockMvc.perform(get("/api/schemas/invalid-uuid"))
                .andExpect(status().isBadRequest());

        UUID missing = UUID.randomUUID();
        when(pageSchemaService.getPage(missing))
                .thenThrow(new ResourceNotFoundException("Not found"));
        mockMvc.perform(get("/api/schemas/{id}", missing))
                .andExpect(status().isNotFound());
    }

    @Test
    void updateSchema_returns200AndMaps409And422And400() throws Exception {
        UUID pageId = UUID.randomUUID();
        UUID appId = UUID.randomUUID();

        when(pageSchemaService.updatePage(eq(pageId), any()))
                .thenReturn(new PageSchemaResponse(
                        pageId, appId, "Clinic", "Patients v2", 0, 2, OBJECT_MAPPER.readTree("{\"fields\":[]}")));

        mockMvc.perform(put("/api/schemas/{id}", pageId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pageName\":\"Patients v2\",\"schemaJson\":{\"fields\":[]},\"version\":1,\"changeSummary\":\"rename\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(2));

        // 400 on bean validation failure (missing version)
        mockMvc.perform(put("/api/schemas/{id}", pageId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pageName\":\"Patients\",\"schemaJson\":{}}"))
                .andExpect(status().isBadRequest());

        // 409 on version conflict
        when(pageSchemaService.updatePage(eq(pageId), any()))
                .thenThrow(new ConflictException("Version conflict"));
        mockMvc.perform(put("/api/schemas/{id}", pageId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pageName\":\"Patients\",\"schemaJson\":{},\"version\":1}"))
                .andExpect(status().isConflict());

        // 422 on invalid schema
        when(pageSchemaService.updatePage(eq(pageId), any()))
                .thenThrow(new SchemaValidationException("schemaJson must be a JSON object"));
        mockMvc.perform(put("/api/schemas/{id}", pageId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pageName\":\"Patients\",\"schemaJson\":[],\"version\":1}"))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void listVersionsAndGetVersion_returnExpectedPayloads() throws Exception {
        UUID pageId = UUID.randomUUID();
        UUID verId = UUID.randomUUID();
        Instant now = Instant.now();

        when(pageSchemaService.listVersions(pageId))
                .thenReturn(List.of(new PageSchemaVersionSummaryResponse(verId, 1, "Patients", "init", now)));
        when(pageSchemaService.getVersion(pageId, 1))
                .thenReturn(new PageSchemaVersionResponse(
                        verId, pageId, 1, "Patients", OBJECT_MAPPER.readTree("{\"fields\":[]}"), "init", now));

        mockMvc.perform(get("/api/schemas/{id}/versions", pageId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].versionNumber").value(1))
                .andExpect(jsonPath("$[0].schemaSnapshot").doesNotExist());

        mockMvc.perform(get("/api/schemas/{id}/versions/{n}", pageId, 1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.versionNumber").value(1))
                .andExpect(jsonPath("$.schemaSnapshot.fields").isArray());
    }

    @Test
    void restoreVersion_returns200AndMaps404And409() throws Exception {
        UUID pageId = UUID.randomUUID();
        when(pageSchemaService.restoreVersion(eq(pageId), eq(1), any()))
                .thenReturn(new RestorePageVersionResponse(
                        pageId, "Patients", 0, 4, Instant.now(), 1, 3));

        mockMvc.perform(post("/api/schemas/{id}/versions/{n}/restore", pageId, 1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":3}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(4))
                .andExpect(jsonPath("$.restoredFromVersion").value(1))
                .andExpect(jsonPath("$.previousVersion").value(3));

        when(pageSchemaService.restoreVersion(eq(pageId), eq(99), any()))
                .thenThrow(new ResourceNotFoundException("Version not found"));
        mockMvc.perform(post("/api/schemas/{id}/versions/{n}/restore", pageId, 99)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":4}"))
                .andExpect(status().isNotFound());

        when(pageSchemaService.restoreVersion(eq(pageId), eq(1), any()))
                .thenThrow(new ConflictException("Version conflict"));
        mockMvc.perform(post("/api/schemas/{id}/versions/{n}/restore", pageId, 1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":2}"))
                .andExpect(status().isConflict());
    }
}
