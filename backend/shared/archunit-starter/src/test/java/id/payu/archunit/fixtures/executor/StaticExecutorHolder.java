package id.payu.archunit.fixtures.executor;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class StaticExecutorHolder {
    static final ExecutorService EXECUTOR = Executors.newFixedThreadPool(2);
}
