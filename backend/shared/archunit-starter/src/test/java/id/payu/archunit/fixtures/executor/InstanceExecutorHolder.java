package id.payu.archunit.fixtures.executor;

import java.util.concurrent.ExecutorService;

public class InstanceExecutorHolder {
    private final ExecutorService executor;

    public InstanceExecutorHolder(ExecutorService executor) {
        this.executor = executor;
    }
}
