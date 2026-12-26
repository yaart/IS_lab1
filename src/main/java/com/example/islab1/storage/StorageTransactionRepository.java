package com.example.islab1.storage;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

@Repository
public interface StorageTransactionRepository extends JpaRepository<StorageTransaction, String> {

    List<StorageTransaction> findTop100ByStateOrderByCreatedAtAsc(StorageTxState state);

    List<StorageTransaction> findTop100ByStateAndCreatedAtBeforeOrderByCreatedAtAsc(
            StorageTxState state, LocalDateTime before);
}
