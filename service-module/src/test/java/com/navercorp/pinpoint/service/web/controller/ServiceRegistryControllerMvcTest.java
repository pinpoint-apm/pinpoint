package com.navercorp.pinpoint.service.web.controller;

import tools.jackson.databind.json.JsonMapper;
import com.navercorp.pinpoint.common.PinpointConstants;
import com.navercorp.pinpoint.service.component.ReservedServiceRegistry;
import com.navercorp.pinpoint.service.service.ServiceRegistryService;
import com.navercorp.pinpoint.common.server.uid.Service;
import com.navercorp.pinpoint.service.web.controller.vo.ServiceNameRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class ServiceRegistryControllerMvcTest {

    @Mock
    private ServiceRegistryService serviceRegistryService;

    @Mock
    private ReservedServiceRegistry reservedServiceRegistry;

    private MockMvc mockMvc;
    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @BeforeEach
    void setUp() {
        ServiceRegistryController controller = new ServiceRegistryController(serviceRegistryService, reservedServiceRegistry);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setMessageConverters(new JacksonJsonHttpMessageConverter(jsonMapper))
                .build();
    }

    @Test
    void insertService_200() throws Exception {
        ServiceNameRequest serviceNameRequest = new ServiceNameRequest("my-service");

        Service service = new Service("my-service", 100);
        when(serviceRegistryService.insertService("my-service")).thenReturn(service);

        MvcResult result = mockMvc.perform(post("/api/v2/services")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonMapper.writeValueAsString(serviceNameRequest)))
                .andExpect(status().isOk())
                .andReturn();

        assertThat(result.getResponse().getContentAsString()).contains("SUCCESS");
    }

    @Test
    void getServiceNames_200() throws Exception {
        when(serviceRegistryService.getServiceNames()).thenReturn(Arrays.asList("svc-a", "svc-b"));

        MvcResult result = mockMvc.perform(get("/api/v2/services"))
                .andExpect(status().isOk())
                .andReturn();

        assertThat(result.getResponse().getContentAsString()).isEqualTo("[\"svc-a\",\"svc-b\"]");
    }

    @Test
    void insertService_reservedName_throws400() throws Exception {
        when(reservedServiceRegistry.contains("DEFAULT")).thenReturn(true);

        ServiceNameRequest request = new ServiceNameRequest("DEFAULT");

        mockMvc.perform(post("/api/v2/services")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void deleteService_200() throws Exception {
        MvcResult result = mockMvc.perform(delete("/api/v2/services/service").param("targetServiceName", "my-service"))
                .andExpect(status().isOk())
                .andReturn();

        assertThat(result.getResponse().getContentAsString()).contains("SUCCESS");
        verify(serviceRegistryService).deleteService("my-service");
    }

    @Test
    void deleteService_withoutTargetServiceName_400() throws Exception {
        // serviceName names the selected service, never the one to delete.
        mockMvc.perform(delete("/api/v2/services/service").param("serviceName", "my-service"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(serviceRegistryService);
    }

    @Test
    void deleteService_reservedName_400() throws Exception {
        when(reservedServiceRegistry.contains("DEFAULT")).thenReturn(true);

        mockMvc.perform(delete("/api/v2/services/service").param("targetServiceName", "DEFAULT"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void insertService_nameWithSpace_400() throws Exception {
        ServiceNameRequest request = new ServiceNameRequest("my service");

        mockMvc.perform(post("/api/v2/services")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(serviceRegistryService);
    }

    @Test
    void insertService_nonAsciiName_400() throws Exception {
        ServiceNameRequest request = new ServiceNameRequest("\uc11c\ube44\uc2a4");

        mockMvc.perform(post("/api/v2/services")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(serviceRegistryService);
    }

    @Test
    void insertService_tooShortName_400() throws Exception {
        ServiceNameRequest request = new ServiceNameRequest("a".repeat(PinpointConstants.SERVICE_NAME_MIN_LEN - 1));

        mockMvc.perform(post("/api/v2/services")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(serviceRegistryService);
    }

    @Test
    void insertService_tooLongName_400() throws Exception {
        ServiceNameRequest request = new ServiceNameRequest("a".repeat(PinpointConstants.SERVICE_NAME_MAX_LEN + 1));

        mockMvc.perform(post("/api/v2/services")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(serviceRegistryService);
    }

    @Test
    void insertService_blankName_400() throws Exception {
        ServiceNameRequest request = new ServiceNameRequest(" ");

        mockMvc.perform(post("/api/v2/services")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(serviceRegistryService);
    }

}
