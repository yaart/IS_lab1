package com.example.islab1.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.CannotSerializeTransactionException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.SQLException;
import java.util.Locale;

@Slf4j
@Configuration
public class TxConfig {

    @Bean
    public TransactionTemplate criticalTransactionTemplate(
            PlatformTransactionManager transactionManager,
            @Value("${app.tx.critical-isolation:SERIALIZABLE}") String isolationName) {
        int isolation = parseIsolation(isolationName);
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        template.setIsolationLevel(isolation);
        log.info("Critical transactions isolation: {} (configured: {})",
                isolation == TransactionDefinition.ISOLATION_SERIALIZABLE ? "SERIALIZABLE" : "READ_COMMITTED",
                isolationName);
        return template;
    }

    public static int parseIsolation(String isolationName) {
        String normalized = isolationName == null ? "SERIALIZABLE" : isolationName.trim().toUpperCase(Locale.ROOT);
        return switch (normalized) {
            case "READ_COMMITTED" -> TransactionDefinition.ISOLATION_READ_COMMITTED;
            case "SERIALIZABLE" -> TransactionDefinition.ISOLATION_SERIALIZABLE;
            default -> throw new IllegalArgumentException(
                    "Unsupported app.tx.critical-isolation value: " + isolationName
                            + ". Supported: READ_COMMITTED, SERIALIZABLE");
        };
    }

    public static boolean isSerializationFailure(Throwable error) {
        Throwable current = error;
        while (current != null) {
            if (current instanceof CannotSerializeTransactionException) {
                return true;
            }
            if (current instanceof SQLException sqlException) {
                String state = sqlException.getSQLState();
                if ("40001".equals(state) || "40P01".equals(state)) {
                    return true;
                }
            }
            current = current.getCause();
        }
        return false;
    }
}
