package com.hotelhub.housekeeping.repository;

import com.hotelhub.housekeeping.domain.HousekeepingTask;
import com.hotelhub.housekeeping.enums.TaskStatus;
import com.hotelhub.housekeeping.enums.TaskType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Repository
public interface HousekeepingTaskRepository extends JpaRepository<HousekeepingTask, String> {

    // Lấy tất cả Task chưa xóa (mới nhất lên đầu)
    List<HousekeepingTask> findAllByDeletedFalseOrderByCreatedAtDesc();


    // Lấy danh sách Task lọc theo trạng thái và chưa xóa (mới nhất lên đầu)
    List<HousekeepingTask> findAllByTaskStatusAndDeletedFalseOrderByCreatedAtDesc(TaskStatus taskStatus);

    @Query("SELECT t FROM HousekeepingTask t WHERE t.taskId = :id AND t.deleted = false")
    Optional<HousekeepingTask> findByIdAndDeletedFalse(@Param("id") String id);


    boolean existsByRoomIdAndTaskStatusInAndDeletedFalse(String roomId, Collection<TaskStatus> statuses);

    List<HousekeepingTask> findByRoomIdAndTaskStatusInAndDeletedFalse(String roomId, Collection<TaskStatus> statuses);

    List<HousekeepingTask> findByBookingIdAndTaskTypeAndDeletedFalseOrderByCreatedAtAsc(String bookingId, TaskType type);

    @Query("SELECT t.bookingId FROM HousekeepingTask t WHERE t.taskId = :id AND t.deleted = false")
    Optional<String> findBookingIdForTask(@Param("id") String id);

    @Query("""
        SELECT COUNT(t) FROM HousekeepingTask t
        WHERE t.deleted = false AND t.taskStatus = :status
          AND EXISTS (SELECT 1 FROM Room r WHERE r.roomId = t.roomId AND r.deleted = false)
        """)
    long countActionableTasks(@Param("status") TaskStatus status);

    long countByTaskStatusAndTaskTypeNotAndCompletedTimeGreaterThanEqualAndCompletedTimeLessThanAndDeletedFalse(
            TaskStatus status, TaskType excludedType, Instant start, Instant end);
}
