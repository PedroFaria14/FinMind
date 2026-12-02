package com.lumora.infrastructure.config;

import java.time.Clock;
import java.util.function.Supplier;
import com.lumora.application.finance.FinanceService;
import com.lumora.application.port.out.FinanceStore;
import com.lumora.application.port.out.FinanceUnitOfWork;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@Configuration(proxyBeanMethods = false)
public class FinanceConfiguration {
    @Bean
    FinanceUnitOfWork financeUnitOfWork(PlatformTransactionManager manager) {
        var writes = new TransactionTemplate(manager);
        writes.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        writes.setTimeout(10);
        var reads = new TransactionTemplate(manager);
        reads.setReadOnly(true);
        reads.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        reads.setTimeout(10);
        return new FinanceUnitOfWork() {
            @Override public <T> T write(Supplier<T> action) { return writes.execute(status -> action.get()); }
            @Override public <T> T read(Supplier<T> action) { return reads.execute(status -> action.get()); }
        };
    }

    @Bean
    FinanceService financeService(FinanceStore store, FinanceUnitOfWork unit, Clock clock) {
        return new FinanceService(store, unit, clock);
    }
}
