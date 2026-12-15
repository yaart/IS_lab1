package com.example.islab1.imports;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Optional;

@Repository
public interface ImportOperationRepository extends JpaRepository<ImportOperation, Long> {

    @EntityGraph(attributePaths = "user")
    @Query("select o from ImportOperation o")
    Page<ImportOperation> findAllWithUser(Pageable pageable);

    @EntityGraph(attributePaths = "user")
    @Query("select o from ImportOperation o where o.user.id = :userId")
    Page<ImportOperation> findForUser(@Param("userId") Long userId, Pageable pageable);

    @EntityGraph(attributePaths = "user")
    @Query("select o from ImportOperation o where o.id = :id")
    Optional<ImportOperation> findDetailById(@Param("id") Long id);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update ImportOperation o set o.status = :failed, o.finishedAt = :now, " +
           "o.addedCount = null, o.errorMessage = :message " +
           "where o.status = :inProgress")
    int markInProgressAsFailed(@Param("inProgress") ImportStatus inProgress,
                               @Param("failed") ImportStatus failed,
                               @Param("now") LocalDateTime now,
                               @Param("message") String message);
}
