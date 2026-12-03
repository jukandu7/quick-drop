package com.example.quickdrop.history;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

public interface HistoryRepository extends JpaRepository<HistoryEntry, Long> {
    List<HistoryEntry> findTop50ByOrderByIdDesc();

    Optional<HistoryEntry> findFirstByOrderByIdDesc();

    @Modifying
    @Transactional
    @Query("delete from HistoryEntry entry where entry.id < :cutoff")
    int deleteOlderThan(@Param("cutoff") long cutoff);
}
