package com.jtech.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jtech.repository.SystemLogRepository;
import java.time.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class SystemLogCleanupJobTest {
    private final SystemLogRepository repository=mock(SystemLogRepository.class);
    // 02:00 Vietnam, despite the clock being supplied in UTC.
    private final Clock clock=Clock.fixed(Instant.parse("2026-12-12T19:00:00Z"),ZoneOffset.UTC);
    private final SystemLogCleanupJob job=new SystemLogCleanupJob(repository,clock);

    @Test void usesVietnamTimeAndTwelveCalendarMonths() {
        job.cleanup();
        verify(repository).deleteTechnicalBatch(500);
        verify(repository).deleteExpiredBatch(LocalDateTime.of(2025,12,13,2,0),500);
        verifyNoMoreInteractions(repository);
    }

    @Test void continuesFullBatchesAndStopsWhenPartial() {
        when(repository.deleteTechnicalBatch(500)).thenReturn(500,4);
        when(repository.deleteExpiredBatch(any(),eq(500))).thenReturn(500,500,1);
        job.cleanup();
        verify(repository,times(2)).deleteTechnicalBatch(500);
        verify(repository,times(3)).deleteExpiredBatch(any(),eq(500));
    }

    @Test void boundsWorkEvenForLargeBacklogs() {
        when(repository.deleteTechnicalBatch(500)).thenReturn(500);
        when(repository.deleteExpiredBatch(any(),eq(500))).thenReturn(500);
        job.cleanup();
        verify(repository,times(20)).deleteTechnicalBatch(500);
        verify(repository,times(20)).deleteExpiredBatch(any(),eq(500));
    }

    @Test void failureStopsRunAndCanBeRetriedNextDay() {
        when(repository.deleteTechnicalBatch(500)).thenThrow(new IllegalStateException("Simulated database failure")).thenReturn(0);
        assertDoesNotThrow(job::cleanup);
        verify(repository,never()).deleteExpiredBatch(any(),anyInt());
        job.cleanup();
        verify(repository).deleteExpiredBatch(any(),eq(500));
    }

    @Test void deletionSqlUsesStrictCutoffAndExactTechnicalAllowlist() {
        var db=mock(JdbcTemplate.class);
        var queries=new SystemLogRepository(db,new ObjectMapper());
        var cutoff=LocalDateTime.of(2025,12,13,2,0);
        queries.deleteExpiredBatch(cutoff,500);
        verify(db).update("DELETE FROM audit_log WHERE created_at < ? ORDER BY created_at,id LIMIT ?",cutoff,500);
        queries.deleteTechnicalBatch(500);
        verify(db).update(contains("BINARY action IN (?,?,?)"),eq("AuthController.refresh"),eq("AuthController.exchange"),eq("AuthController.logout"),eq(500));
        assertThrows(IllegalArgumentException.class,() -> queries.deleteTechnicalBatch(0));
        assertThrows(IllegalArgumentException.class,() -> queries.deleteExpiredBatch(cutoff,1001));
        verifyNoMoreInteractions(db);
    }
}
