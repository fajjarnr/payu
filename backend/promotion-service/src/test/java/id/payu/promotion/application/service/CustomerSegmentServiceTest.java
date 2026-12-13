package id.payu.promotion.application.service;

import id.payu.promotion.domain.model.CustomerSegment;
import id.payu.promotion.domain.model.SegmentMembership;
import id.payu.promotion.domain.port.out.CustomerSegmentPersistencePort;
import id.payu.promotion.domain.port.out.SegmentMembershipPersistencePort;
import id.payu.promotion.interfaces.dto.CreateCustomerSegmentRequest;
import id.payu.promotion.interfaces.dto.UpdateCustomerSegmentRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Plain unit tests for CustomerSegmentService (loop 201): the REST surface
 * /api/v1/segments existed with zero test coverage. Ports are mocked; no
 * Spring context, so assertions target consumer-visible behavior only.
 */
@ExtendWith(MockitoExtension.class)
class CustomerSegmentServiceTest {

    @Mock
    private CustomerSegmentPersistencePort segmentPort;

    @Mock
    private SegmentMembershipPersistencePort membershipPort;

    private CustomerSegmentService service;

    @BeforeEach
    void setUp() {
        service = new CustomerSegmentService(segmentPort, membershipPort);
    }

    private static CustomerSegment segment(UUID id, String name, Boolean isActive, Integer priority) {
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 0, 0);
        return new CustomerSegment(id, name, "desc", "rules", isActive, priority, now, now, 1L);
    }

    @Test
    void create_duplicateName_throwsAndNeverSaves() {
        CreateCustomerSegmentRequest request =
                new CreateCustomerSegmentRequest("VIP", "d", "rules", true, 1);
        when(segmentPort.existsByName("VIP")).thenReturn(true);

        IllegalArgumentException ex =
                assertThrows(IllegalArgumentException.class, () -> service.create(request));

        assertTrue(ex.getMessage().contains("VIP"));
        verify(segmentPort, never()).save(any());
    }

    @Test
    void create_nullIsActiveAndPriority_defaultsTrueAndZero() {
        CreateCustomerSegmentRequest request =
                new CreateCustomerSegmentRequest("NEW", "d", "rules", null, null);
        when(segmentPort.existsByName("NEW")).thenReturn(false);
        when(segmentPort.save(any(CustomerSegment.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        when(membershipPort.countBySegmentId(any())).thenReturn(0L);

        service.create(request);

        ArgumentCaptor<CustomerSegment> captor = ArgumentCaptor.forClass(CustomerSegment.class);
        verify(segmentPort).save(captor.capture());
        assertEquals(Boolean.TRUE, captor.getValue().isActive());
        assertEquals(0, captor.getValue().priority());
    }

    @Test
    void update_unknownId_returnsEmptyAndNeverSaves() {
        UUID id = UUID.randomUUID();
        UpdateCustomerSegmentRequest request =
                new UpdateCustomerSegmentRequest("X", "d", "rules", true, 1);
        when(segmentPort.findById(id)).thenReturn(Optional.empty());

        assertTrue(service.update(id, request).isEmpty());
        verify(segmentPort, never()).save(any());
    }

    @Test
    void update_nullIsActiveAndPriority_keepsExistingValues() {
        UUID id = UUID.randomUUID();
        CustomerSegment existing = segment(id, "OLD", false, 7);
        UpdateCustomerSegmentRequest request =
                new UpdateCustomerSegmentRequest("NEW", "d2", "rules2", null, null);
        when(segmentPort.findById(id)).thenReturn(Optional.of(existing));
        when(segmentPort.save(any(CustomerSegment.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        when(membershipPort.countBySegmentId(id)).thenReturn(5L);

        var response = service.update(id, request).orElseThrow();

        assertEquals("NEW", response.name());
        assertEquals(Boolean.FALSE, response.isActive());
        assertEquals(7, response.priority());
        assertEquals(existing.createdAt(), response.createdAt());
        assertEquals(existing.updatedAt(), response.updatedAt());
        ArgumentCaptor<CustomerSegment> captor = ArgumentCaptor.forClass(CustomerSegment.class);
        verify(segmentPort).save(captor.capture());
        assertEquals(1L, captor.getValue().version());
    }

    @Test
    void delete_unknownId_returnsFalseAndNeverDeletes() {
        UUID id = UUID.randomUUID();
        when(segmentPort.findById(id)).thenReturn(Optional.empty());

        assertFalse(service.delete(id));
        verify(segmentPort, never()).deleteById(any());
    }

    @Test
    void delete_existing_returnsTrueAndDeletes() {
        UUID id = UUID.randomUUID();
        when(segmentPort.findById(id)).thenReturn(Optional.of(segment(id, "S", true, 1)));

        assertTrue(service.delete(id));
        verify(segmentPort).deleteById(id);
    }

    @Test
    void getMembers_unknownSegment_throws() {
        UUID id = UUID.randomUUID();
        when(segmentPort.findById(id)).thenReturn(Optional.empty());

        assertThrows(IllegalArgumentException.class, () -> service.getMembers(id));
    }

    @Test
    void getMembers_existing_returnsAccountIdsAndTotal() {
        UUID id = UUID.randomUUID();
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 0, 0);
        when(segmentPort.findById(id)).thenReturn(Optional.of(segment(id, "VIP", true, 1)));
        when(membershipPort.findBySegmentId(id)).thenReturn(List.of(
                new SegmentMembership(UUID.randomUUID(), "acc-1", id, true, now, now, 1L),
                new SegmentMembership(UUID.randomUUID(), "acc-2", id, true, now, now, 1L)));

        var response = service.getMembers(id);

        assertEquals(id.toString(), response.segmentId());
        assertEquals("VIP", response.segmentName());
        assertEquals(2L, response.totalMembers());
        assertEquals(List.of("acc-1", "acc-2"), response.accountIds());
    }

    @Test
    void getByAccount_unknownSegment_segmentNameIsNull() {
        String accountId = "acc-9";
        UUID segmentId = UUID.randomUUID();
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 0, 0);
        when(membershipPort.findByAccountId(accountId)).thenReturn(List.of(
                new SegmentMembership(UUID.randomUUID(), accountId, segmentId, true, now, now, 1L)));
        when(segmentPort.findById(segmentId)).thenReturn(Optional.empty());

        var response = service.getByAccount(accountId);

        assertEquals(accountId, response.accountId());
        assertEquals(1, response.segments().size());
        assertNull(response.segments().get(0).segmentName());
    }
}
