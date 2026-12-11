package id.payu.archunit.fixtures.domain.model;

import jakarta.persistence.Entity;

@Entity
public class JpaAnnotatedEntity {
    private Long id;

    public Long getId() {
        return id;
    }
}
