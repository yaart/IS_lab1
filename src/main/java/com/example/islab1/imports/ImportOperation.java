package com.example.islab1.imports;

import com.example.islab1.auth.AppUser;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "import_operation")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class ImportOperation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private ImportStatus status;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private AppUser user;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "finished_at")
    private LocalDateTime finishedAt;

    @Column(name = "file_name")
    private String fileName;

    @Column(name = "added_count")
    private Integer addedCount;

    @Column(name = "error_message", length = 2000)
    private String errorMessage;

    @Column(name = "error_details", columnDefinition = "TEXT")
    private String errorDetails;

    @Column(name = "total_errors")
    private Integer totalErrors;

    @Column(name = "file_key", length = 512)
    private String fileKey;

    @Column(name = "spool_key", length = 255)
    private String spoolKey;

    @Column(name = "file_size")
    private Long fileSize;

    @Column(name = "checksum", length = 64)
    private String checksum;

    @Column(name = "txn_id", length = 64)
    private String txnId;

    @Enumerated(EnumType.STRING)
    @Column(name = "storage_status", length = 20)
    private StorageStatus storageStatus;

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) {
            createdAt = LocalDateTime.now();
        }
    }
}
