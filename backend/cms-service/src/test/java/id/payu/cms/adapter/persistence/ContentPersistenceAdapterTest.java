package id.payu.cms.adapter.persistence;

import id.payu.cms.adapter.persistence.entity.ContentEntity;
import id.payu.cms.domain.entity.ContentStatus;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Characterization of {@link ContentPersistenceAdapter} (loop 87):
 * delegation spot-checks plus the findAll pageable construction —
 * direction is DESC only for case-insensitive "desc", ascending
 * otherwise (including null direction). Null sort property throws
 * IllegalArgumentException from Spring Data before any repository
 * call (type only pinned; message is Spring-internal).
 */
class ContentPersistenceAdapterTest {

    private final ContentJpaRepository repository = mock(ContentJpaRepository.class);
    private final ContentPersistenceAdapter adapter = new ContentPersistenceAdapter(repository);

    @SuppressWarnings("unchecked")
    private Pageable capturePageable(List<ContentEntity> content) {
        Page<ContentEntity> page = mock(Page.class);
        when(page.getContent()).thenReturn(content);
        when(repository.findAll(org.mockito.ArgumentMatchers.any(Pageable.class)))
                .thenReturn(page);
        return null;
    }

    private Pageable captorValue() {
        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(repository, org.mockito.Mockito.atLeastOnce()).findAll(captor.capture());
        return captor.getAllValues().getLast();
    }

    @Test
    void findAllDescendingForDescCaseInsensitive() {
        List<ContentEntity> content = List.of(mock(ContentEntity.class));
        capturePageable(content);

        assertThat(adapter.findAll(2, 25, "createdAt", "desc")).isSameAs(content);
        Pageable pageable = captorValue();
        assertThat(pageable.getPageNumber()).isEqualTo(2);
        assertThat(pageable.getPageSize()).isEqualTo(25);
        assertThat(pageable.getSort().getOrderFor("createdAt").getDirection())
                .isEqualTo(Sort.Direction.DESC);

        adapter.findAll(0, 10, "title", "DESC");
        assertThat(captorValue().getSort().getOrderFor("title").getDirection())
                .isEqualTo(Sort.Direction.DESC);
    }

    @Test
    void findAllAscendingForAnyOtherDirectionIncludingNull() {
        capturePageable(List.of());

        adapter.findAll(0, 10, "createdAt", "asc");
        assertThat(captorValue().getSort().getOrderFor("createdAt").getDirection())
                .isEqualTo(Sort.Direction.ASC);

        adapter.findAll(0, 10, "createdAt", null);
        assertThat(captorValue().getSort().getOrderFor("createdAt").getDirection())
                .isEqualTo(Sort.Direction.ASC);

        adapter.findAll(0, 10, "createdAt", "anything-else");
        assertThat(captorValue().getSort().getOrderFor("createdAt").getDirection())
                .isEqualTo(Sort.Direction.ASC);
    }

    @Test
    void findAllNullSortPropertyThrowsBeforeRepositoryCall() {
        assertThatThrownBy(() -> adapter.findAll(0, 10, null, "asc"))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(repository);
    }

    @Test
    void plainDelegations() {
        ContentEntity entity = mock(ContentEntity.class);
        when(repository.save(entity)).thenReturn(entity);
        assertThat(adapter.save(entity)).isSameAs(entity);

        LocalDate date = LocalDate.of(2026, 12, 11);
        List<ContentEntity> active = List.of(entity);
        when(repository.findActiveByContentType("BANNER", date)).thenReturn(active);
        assertThat(adapter.findActiveByContentType("BANNER", date)).isSameAs(active);

        adapter.deleteByStatus(ContentStatus.ARCHIVED);
        verify(repository).deleteByStatus(eq(ContentStatus.ARCHIVED));
    }
}
