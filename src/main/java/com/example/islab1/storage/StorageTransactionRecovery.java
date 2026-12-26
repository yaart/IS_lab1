package com.example.islab1.storage;

import com.example.islab1.imports.ImportOperationService;
import com.example.islab1.imports.StorageStatus;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
public class StorageTransactionRecovery {

    private final StorageTransactionRepository journal;
    private final StorageJournalService journalService;
    private final FileArchiveService archive;
    private final ImportOperationService operationService;

    @Value("${app.import.prepared-timeout-seconds:120}")
    private long preparedTimeoutSeconds;

    @Scheduled(
            fixedDelayString = "${app.import.recovery-interval-ms:60000}",
            initialDelayString = "${app.import.recovery-initial-delay-ms:20000}")
    public void recover() {
        retryPending();
        abortStalePrepared();
    }

    private void retryPending() {
        List<StorageTransaction> pending =
                journal.findTop100ByStateOrderByCreatedAtAsc(StorageTxState.PENDING_STORAGE);
        for (StorageTransaction tx : pending) {
            try {
                promote(tx);
            } catch (StorageUnavailableException ex) {
                log.debug("Recovery: storage still unavailable for import {}: {}",
                        tx.getImportId(), ex.getMessage());
            } catch (RuntimeException ex) {
                log.warn("Recovery: failed to promote file for import {}: {}",
                        tx.getImportId(), ex.getMessage());
            }
        }
    }

    private void promote(StorageTransaction tx) {
        if (archive.spoolExists(tx.getSpoolKey())) {
            ArchiveHandle handle = new ArchiveHandle(tx.getTxnId(), tx.getSpoolKey(), tx.getChecksum(),
                    tx.getFileSize() == null ? 0L : tx.getFileSize());
            archive.promote(handle, tx.getFileKey(), tx.getContentType());
            operationService.markStorageStored(tx.getImportId(), tx.getFileKey());
            journalService.setState(tx.getTxnId(), StorageTxState.COMMITTED, null);
            log.info("Recovery: file for import {} promoted to object storage", tx.getImportId());
            return;
        }
        if (tx.getImportId() != null) {
            operationService.markStorageStored(tx.getImportId(), tx.getFileKey());
        }
        journalService.setState(tx.getTxnId(), StorageTxState.COMMITTED,
                "Recovered: spool file already promoted");
    }

    private void abortStalePrepared() {
        LocalDateTime threshold = LocalDateTime.now().minusSeconds(preparedTimeoutSeconds);
        List<StorageTransaction> stale = journal
                .findTop100ByStateAndCreatedAtBeforeOrderByCreatedAtAsc(StorageTxState.PREPARED, threshold);
        for (StorageTransaction tx : stale) {
            archive.discardSpool(tx.getSpoolKey());
            archive.deleteQuietly(tx.getFileKey());
            journalService.setState(tx.getTxnId(), StorageTxState.ABORTED,
                    "Recovered as aborted: coordinator did not complete (presumed abort)");
            if (tx.getImportId() != null) {
                operationService.markFailed(tx.getImportId(),
                        "Импорт прерван (восстановление 2PC): распределённая транзакция откатана",
                        null, null, StorageStatus.ABORTED);
            }
            log.warn("Recovery: stale PREPARED transaction {} aborted, orphaned file removed", tx.getTxnId());
        }
    }
}
