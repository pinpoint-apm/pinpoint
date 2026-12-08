package com.navercorp.pinpoint.service.service;

import com.navercorp.pinpoint.common.server.uid.Service;

import java.util.List;

public interface ServiceRegistryService {

    Service insertService(String name);

    List<String> getServiceNames();

    List<Service> getServiceList(int limit);

    Service getService(String name);

    Service getService(int uid);

    /**
     * Checks that a service row has the name. DEFAULT has no row and always passes.
     *
     * @throws ServiceNotFoundException if the name is not DEFAULT and no service row has it
     */
    void requireService(String name);

    void deleteService(String name);
}
