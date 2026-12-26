package com.example.islab1.storage;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class StorageJournalService {

    private final StorageTransactionRepository repository;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void prepare(StorageTransaction transaction) {
        repository.save(transaction);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void setState(String txnId, StorageTxState state, String errorMessage) {
        repository.findById(txnId).ifPresent(transaction -> {
            transaction.setState(state);
            transaction.setErrorMessage(truncate(errorMessage, 1000));
            repository.save(transaction);
        });
    }

    @Transactional(readOnly = true, propagation = Propagation.REQUIRES_NEW)
    public StorageTransaction find(String txnId) {
        return repository.findById(txnId).orElse(null);
    }

    private String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
