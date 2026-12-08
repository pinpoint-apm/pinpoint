package com.navercorp.pinpoint.service.service;

import com.navercorp.pinpoint.common.server.uid.ServiceUid;
import com.navercorp.pinpoint.common.server.util.IdGenerator;
import com.navercorp.pinpoint.service.dao.ServiceRegistryDao;
import com.navercorp.pinpoint.common.server.uid.Service;
import com.navercorp.pinpoint.service.dao.dto.ServiceEntity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;

import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ServiceRegistryServiceImplTest {

    @Mock
    private ServiceRegistryDao serviceRegistryDao;

    @Mock
    private IdGenerator<ServiceUid> serviceUidGenerator;

    private ServiceRegistryServiceImpl serviceRegistryService;

    @BeforeEach
    void setUp() {
        serviceRegistryService = new ServiceRegistryServiceImpl(serviceRegistryDao, serviceUidGenerator);
    }

    @Test
    void insertService_success() {
        ServiceUid serviceUid = ServiceUid.of(12345);
        when(serviceUidGenerator.generate()).thenReturn(serviceUid);

        Service result = serviceRegistryService.insertService("my-service");

        verify(serviceRegistryDao).insertService(12345, "my-service");
        assertThat(result.getServiceUid()).isEqualTo(12345);
        assertThat(result.getServiceName()).isEqualTo("my-service");
    }

    @Test
    void insertService_nullName() {
        assertThatThrownBy(() -> serviceRegistryService.insertService(null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void insertService_emptyName() {
        assertThatThrownBy(() -> serviceRegistryService.insertService(""))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void insertService_duplicateName_notRetryable() {
        ServiceUid serviceUid = ServiceUid.of(12345);
        when(serviceUidGenerator.generate()).thenReturn(serviceUid);
        when(serviceRegistryDao.insertService(12345, "my-service")).thenThrow(new DuplicateKeyException("duplicate"));
        ServiceEntity existing = new ServiceEntity();
        existing.setUid(99999);
        existing.setName("my-service");
        when(serviceRegistryDao.selectServiceByName("my-service")).thenReturn(existing);

        assertThatThrownBy(() -> serviceRegistryService.insertService("my-service"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .isNotInstanceOf(DuplicateKeyException.class);
    }

    @Test
    void insertService_uidCollision_retryable() {
        ServiceUid serviceUid = ServiceUid.of(12345);
        when(serviceUidGenerator.generate()).thenReturn(serviceUid);
        when(serviceRegistryDao.insertService(12345, "my-service")).thenThrow(new DuplicateKeyException("duplicate"));
        when(serviceRegistryDao.selectServiceByName("my-service")).thenReturn(null);

        assertThatThrownBy(() -> serviceRegistryService.insertService("my-service"))
                .isInstanceOf(DuplicateKeyException.class);
    }

    @Test
    void getServiceNames_returnsList() {
        List<String> names = List.of("svc-a", "svc-b");
        when(serviceRegistryDao.selectServiceNames()).thenReturn(names);

        List<String> result = serviceRegistryService.getServiceNames();

        assertThat(result).containsExactly("svc-a", "svc-b");
        verify(serviceRegistryDao).selectServiceNames();
    }

    @Test
    void getServiceNames_emptyList() {
        when(serviceRegistryDao.selectServiceNames()).thenReturn(Collections.emptyList());

        List<String> result = serviceRegistryService.getServiceNames();

        assertThat(result).isEmpty();
    }

    @Test
    void getService_found() {
        ServiceEntity expected = new ServiceEntity();
        expected.setUid(100);
        expected.setName("test-svc");
        when(serviceRegistryDao.selectServiceByName("test-svc")).thenReturn(expected);

        Service result = serviceRegistryService.getService("test-svc");

        assertThat(result).isNotNull();
        assertThat(result.getServiceName()).isEqualTo("test-svc");
        assertThat(result.getServiceUid()).isEqualTo(100);
    }

    @Test
    void getService_notFound() {
        when(serviceRegistryDao.selectServiceByName("no-svc")).thenReturn(null);

        Service result = serviceRegistryService.getService("no-svc");

        assertThat(result).isNull();
    }

    @Test
    void getService_nullName() {
        assertThatThrownBy(() -> serviceRegistryService.getService(null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void requireService_found() {
        when(serviceRegistryDao.selectServiceByName("shared-svc")).thenReturn(new ServiceEntity());

        serviceRegistryService.requireService("shared-svc");

        verify(serviceRegistryDao).selectServiceByName("shared-svc");
    }

    @Test
    void requireService_notFound() {
        assertThatThrownBy(() -> serviceRegistryService.requireService("no-svc"))
                .isInstanceOf(ServiceNotFoundException.class);
    }

    @Test
    void requireService_skipsDefault() {
        serviceRegistryService.requireService(Service.DEFAULT.getServiceName());

        verify(serviceRegistryDao, never()).selectServiceByName(any());
    }

    @Test
    void requireService_rejectsTheOtherWellKnownServices() {
        assertThatThrownBy(() -> serviceRegistryService.requireService(Service.ERROR.getServiceName()))
                .isInstanceOf(ServiceNotFoundException.class);
    }

    @Test
    void deleteService_success() {
        ServiceEntity existing = new ServiceEntity();
        existing.setUid(300);
        existing.setName("to-delete");
        when(serviceRegistryDao.selectServiceByName("to-delete")).thenReturn(existing);

        serviceRegistryService.deleteService("to-delete");

        verify(serviceRegistryDao).deleteService(300);
    }

    @Test
    void deleteService_listenersRunBeforeServiceRow() {
        ServiceDeletionListener listener = mock(ServiceDeletionListener.class);
        ServiceRegistryServiceImpl service = new ServiceRegistryServiceImpl(
                serviceRegistryDao, serviceUidGenerator, provider(listener));
        ServiceEntity existing = new ServiceEntity();
        existing.setUid(300);
        existing.setName("to-delete");
        when(serviceRegistryDao.selectServiceByName("to-delete")).thenReturn(existing);

        service.deleteService("to-delete");

        InOrder order = inOrder(listener, serviceRegistryDao);
        order.verify(listener).onServiceDelete(new Service("to-delete", 300));
        order.verify(serviceRegistryDao).deleteService(300);
    }

    @Test
    void deleteService_listenerFailure_keepsService() {
        ServiceDeletionListener listener = mock(ServiceDeletionListener.class);
        ServiceRegistryServiceImpl service = new ServiceRegistryServiceImpl(
                serviceRegistryDao, serviceUidGenerator, provider(listener));
        ServiceEntity existing = new ServiceEntity();
        existing.setUid(300);
        existing.setName("to-delete");
        when(serviceRegistryDao.selectServiceByName("to-delete")).thenReturn(existing);
        doThrow(new IllegalStateException("cleanup failed")).when(listener).onServiceDelete(any());

        assertThatThrownBy(() -> service.deleteService("to-delete"))
                .isInstanceOf(IllegalStateException.class);

        verify(serviceRegistryDao, never()).deleteService(anyInt());
    }

    @Test
    void deleteService_notFound_silent() {
        when(serviceRegistryDao.selectServiceByName("missing")).thenReturn(null);

        serviceRegistryService.deleteService("missing");

        verify(serviceRegistryDao, never()).deleteService(anyInt());
    }

    @Test
    void deleteService_nullName() {
        assertThatThrownBy(() -> serviceRegistryService.deleteService(null))
                .isInstanceOf(NullPointerException.class);
    }

    private static ObjectProvider<ServiceDeletionListener> provider(ServiceDeletionListener listener) {
        return new StaticListableBeanFactory(Map.of("listener", listener))
                .getBeanProvider(ServiceDeletionListener.class);
    }
}
