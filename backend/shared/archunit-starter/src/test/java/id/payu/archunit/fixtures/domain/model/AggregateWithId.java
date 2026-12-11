package id.payu.archunit.fixtures.domain.model;

public class AggregateWithId {
    private final String id;

    public AggregateWithId(String id) {
        this.id = id;
    }

    public String getId() {
        return id;
    }
}
