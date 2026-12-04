package com.navercorp.pinpoint.service.web.controller;

import com.navercorp.pinpoint.common.server.response.Response;
import com.navercorp.pinpoint.common.server.response.SimpleResponse;
import com.navercorp.pinpoint.common.server.uid.Service;
import com.navercorp.pinpoint.service.component.ReservedServiceRegistry;
import com.navercorp.pinpoint.service.service.ServiceRegistryService;
import com.navercorp.pinpoint.service.web.controller.vo.ServiceNameRequest;
import com.navercorp.pinpoint.service.web.controller.vo.ServiceView;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Objects;

@RestController
@RequestMapping("/api/v2/services")
public class ServiceRegistryController {

    private final ServiceRegistryService serviceRegistryService;
    private final ReservedServiceRegistry reservedServiceRegistry;

    public ServiceRegistryController(ServiceRegistryService serviceRegistryService,
                                     ReservedServiceRegistry reservedServiceRegistry) {
        this.serviceRegistryService = Objects.requireNonNull(serviceRegistryService, "serviceRegistryService");
        this.reservedServiceRegistry = Objects.requireNonNull(reservedServiceRegistry, "reservedServiceRegistry");
    }

    @PostMapping
    public Response insertService(@RequestBody @Valid ServiceNameRequest serviceNameRequest) {
        if (reservedServiceRegistry.contains(serviceNameRequest.getServiceName())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Cannot use reserved service name: " + serviceNameRequest.getServiceName());
        }

        serviceRegistryService.insertService(serviceNameRequest.getServiceName());

        return SimpleResponse.ok();
    }

    @GetMapping
    public List<String> getServiceNames() {
        return serviceRegistryService.getServiceNames();
    }

    /**
     * Deletes the service the caller picked, which need not be the selected one.
     * <p>
     * The parameter is not {@code serviceName}: that key names the selected service,
     * which {@code @ServiceParam} resolves and the frontend attaches to every request.
     * Do not turn this into {@code @ServiceParam}: a missing parameter would fall back
     * to the selected service and delete it.
     */
    @PreAuthorize("hasPermission(#targetServiceName, null, T(com.navercorp.pinpoint.web.security.PermissionChecker).PERMISSION_SERVICEAUTHORIZATION_EDIT_AUTHOR_ONLY_MANAGER)")
    @DeleteMapping("/service")
    public Response deleteService(@RequestParam("targetServiceName") @NotBlank String targetServiceName) {
        if (reservedServiceRegistry.contains(targetServiceName)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Cannot delete reserved service: " + targetServiceName);
        }
        serviceRegistryService.deleteService(targetServiceName);
        return SimpleResponse.ok();
    }
}
