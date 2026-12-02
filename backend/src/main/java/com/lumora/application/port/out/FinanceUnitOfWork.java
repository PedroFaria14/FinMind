package com.lumora.application.port.out;

import java.util.function.Supplier;

/** Write atomicity and consistent paginated read snapshots, without framework dependencies. */
public interface FinanceUnitOfWork {
    <T> T write(Supplier<T> action);
    <T> T read(Supplier<T> action);
}
