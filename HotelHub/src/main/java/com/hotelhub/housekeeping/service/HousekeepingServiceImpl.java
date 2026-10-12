package com.hotelhub.housekeeping.service;

import com.hotelhub.common.exception.BusinessException;
import com.hotelhub.housekeeping.domain.HousekeepingTask;
import com.hotelhub.housekeeping.dto.request.CompleteTaskRequest;
import com.hotelhub.housekeeping.dto.request.CreateTaskRequest;
import com.hotelhub.housekeeping.dto.response.HousekeepingTaskResponse;
import com.hotelhub.housekeeping.dto.response.RoomCleaningSummaryResponse;
import com.hotelhub.housekeeping.enums.TaskPriority;
import com.hotelhub.housekeeping.enums.TaskStatus;
import com.hotelhub.housekeeping.enums.TaskType;
import com.hotelhub.housekeeping.exception.HousekeepingErrorCode;
import com.hotelhub.housekeeping.mapper.HousekeepingMapper;
import com.hotelhub.housekeeping.repository.HousekeepingTaskRepository;
import com.hotelhub.property.domain.Room;
import com.hotelhub.property.domain.RoomStatus;
import com.hotelhub.property.repository.RoomRepository;
import com.hotelhub.security.domain.Role;
import com.hotelhub.security.domain.User;
import com.hotelhub.security.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class HousekeepingServiceImpl implements HousekeepingService {

    private final RoomRepository roomRepository;
    private final HousekeepingTaskRepository housekeepingTaskRepository;
    private final UserRepository userRepository;
    private final HousekeepingMapper housekeepingMapper;

    /**
     * 1. Tự động khởi tạo Task dọn phòng khi khách Check-out
     */
    @Override
    @Transactional
    public void autoCreateCheckoutTask(String roomId) {
        log.info("[HousekeepingService] Tự động tạo Task dọn phòng trả cho phòng ID: {}", roomId);
        Room room = roomRepository.findByIdAndDeletedFalse(roomId)
                .orElseThrow(() -> new BusinessException(HousekeepingErrorCode.ROOM_NOT_FOUND));
        // Sử dụng hàm có kiểm tra DeletedFalse
        boolean hasActiveTask = housekeepingTaskRepository
                .existsByRoomIdAndTaskStatusInAndDeletedFalse(roomId,
                        List.of(TaskStatus.PENDING, TaskStatus.IN_PROGRESS));
        if (hasActiveTask) {
            log.warn("[HousekeepingService] Phòng {} đã có Task dọn dẹp đang chờ, bỏ qua không tạo trùng!",
                    room.getRoomNumber());
            return;
        }
        HousekeepingTask task = new HousekeepingTask();
        task.setRoomId(roomId);
        task.setTaskType(TaskType.CHECKOUT_CLEAN);
        task.setTaskStatus(TaskStatus.PENDING);
        task.setTaskPriority(TaskPriority.NORMAL);
        task.setAssignedStaffId(null);
        task.setNotes("Hệ thống tự động kích hoạt sau khi khách trả phòng " + room.getRoomNumber());
        housekeepingTaskRepository.save(task);
        log.info("[HousekeepingService] Task dọn phòng trả đã được tạo thành công cho phòng: {}", room.getRoomNumber());
    }

    /**
     * 2. Tạo Task dọn phòng thủ công
     */
    @Override
    @Transactional
    public HousekeepingTaskResponse createTask(CreateTaskRequest request) {
        log.info("[HousekeepingService] Yêu cầu tạo Task dọn phòng thủ công cho phòng ID: {}, Loại: {}",
                request.getRoomId(), request.getTaskType());
        Room room = roomRepository.findByIdAndDeletedFalse(request.getRoomId())
                .orElseThrow(() -> new BusinessException(HousekeepingErrorCode.ROOM_NOT_FOUND));
        // 1. Ràng buộc trạng thái phòng
        if (room.getStatus() == RoomStatus.OCCUPIED) {
            log.warn("[HousekeepingService] Phòng {} đang có khách ở, không thể tạo task dọn phòng!",
                    room.getRoomNumber());
            throw new BusinessException(HousekeepingErrorCode.INVALID_TASK_STATUS_TRANSITION);
        }
        if (room.getStatus() == RoomStatus.MAINTENANCE) {
            log.warn("[HousekeepingService] Phòng {} đang bảo trì sửa chữa, phải đợi sửa xong!", room.getRoomNumber());
            throw new BusinessException(HousekeepingErrorCode.INVALID_TASK_STATUS_TRANSITION);
        }
        if (room.getStatus() == RoomStatus.VACANT_CLEAN && request.getTaskType() == TaskType.CHECKOUT_CLEAN) {
            log.warn("[HousekeepingService] Phòng {} đã sạch sẽ, không được tạo dọn phòng trả!", room.getRoomNumber());
            throw new BusinessException(HousekeepingErrorCode.ROOM_NOT_DIRTY);
        }
        // 2. Chốt chặn chống tạo trùng Task đang hoạt động trên cùng 1 phòng
        boolean hasActiveTask = housekeepingTaskRepository
                .existsByRoomIdAndTaskStatusInAndDeletedFalse(request.getRoomId(),
                        List.of(TaskStatus.PENDING, TaskStatus.IN_PROGRESS));
        if (hasActiveTask) {
            log.warn("[HousekeepingService] Phòng {} đang có Task chưa hoàn thành, không thể tạo mới!",
                    room.getRoomNumber());
            throw new BusinessException(HousekeepingErrorCode.ROOM_ALREADY_HAS_ACTIVE_TASK);
        }
        // 3. Kiểm tra nhân viên (Chỉ kiểm tra Role BÊN TRONG khối if khi có truyền
        // assignedStaffId)
        User staff = null;
        if (request.getAssignedStaffId() != null && !request.getAssignedStaffId().isBlank()) {
            staff = userRepository.findByIdAndDeletedFalse(request.getAssignedStaffId())
                    .orElseThrow(() -> new BusinessException(HousekeepingErrorCode.STAFF_NOT_FOUND));
            boolean isHousekeepingStaff = staff.getRoles() != null && staff.getRoles().contains(Role.HOUSEKEEPER);
            if (!isHousekeepingStaff) {
                log.warn("[HousekeepingService] User {} không có vai trò buồng phòng!", staff.getUsername());
                throw new BusinessException(HousekeepingErrorCode.STAFF_NOT_HOUSEKEEPING_ROLE);
            }
        }
        HousekeepingTask task = housekeepingMapper.toEntity(request);
        HousekeepingTask savedTask = housekeepingTaskRepository.save(task);
        log.info("[HousekeepingService] Tạo thành công Task dọn phòng ID: {} cho phòng {}",
                savedTask.getId(), room.getRoomNumber());
        return housekeepingMapper.toResponse(savedTask, room, staff);
    }

    // 3. Bắt đầu dọn phòng (PENDING -> IN_PROGRESS)
    @Override
    @Transactional
    public HousekeepingTaskResponse startCleaning(String taskId) {
        log.info("[HousekeepingService] Yêu cầu bắt đầu dọn phòng cho Task ID: {}", taskId);
        HousekeepingTask task = housekeepingTaskRepository.findByIdAndDeletedFalse(taskId)
                .orElseThrow(() -> new BusinessException(HousekeepingErrorCode.TASK_NOT_FOUND));
        if (task.getTaskStatus() == TaskStatus.COMPLETED) {
            log.warn("[HousekeepingService] Task {} đã hoàn tất, không thể bắt đầu lại !", taskId);
            throw new BusinessException(HousekeepingErrorCode.TASK_ALREADY_COMPLETED);
        }
        if (task.getTaskStatus() == TaskStatus.CANCELLED) {
            log.warn("[HousekeepingService] Task {} đã bị hủy, không thể bắt đầu !", taskId);
            throw new BusinessException(HousekeepingErrorCode.TASK_ALREADY_CANCELLED);
        }
        if (task.getTaskStatus() == TaskStatus.IN_PROGRESS) {
            log.warn("[HousekeepingService] Task {} đang tiến hành, không thể bắt đầu lại !", taskId);
            throw new BusinessException(HousekeepingErrorCode.INVALID_TASK_STATUS_TRANSITION);
        }

        if (task.getTaskStatus() != TaskStatus.PENDING) {
            log.warn("[HousekeepingService] Task {} không ở trạng thái PENDING, không thể bắt đầu !", taskId);
            throw new BusinessException(HousekeepingErrorCode.INVALID_TASK_STATUS_TRANSITION);
        }

        Room room = roomRepository.findByIdAndDeletedFalse(task.getRoomId())
                .orElseThrow(() -> new BusinessException(HousekeepingErrorCode.ROOM_NOT_FOUND));

        if (room.getStatus() == RoomStatus.OCCUPIED || room.getStatus() == RoomStatus.MAINTENANCE) {
            log.warn("[HousekeepingService] Phòng {} không ở trạng thái VACANT_DIRTY, không thể bắt đầu dọn !",
                    room.getRoomNumber());
            throw new BusinessException(HousekeepingErrorCode.INVALID_TASK_STATUS_TRANSITION);
        }

        task.setTaskStatus(TaskStatus.IN_PROGRESS);
        task.setStartTime(Instant.now());

        HousekeepingTask savedTask = housekeepingTaskRepository.save(task);

        log.info("[HousekeepingService] Task {} của phòng {} đã chuyển sang IN_PROGRESS lúc {}",
                taskId, room.getRoomNumber(), savedTask.getStartTime());

        User staff = null;
        if (task.getAssignedStaffId() != null && !task.getAssignedStaffId().isBlank()) {
            staff = userRepository.findByIdAndDeletedFalse(task.getAssignedStaffId()).orElse(null);
        }

        return housekeepingMapper.toResponse(savedTask, room, staff);
    }

    // 4. Hoàn tất dọn phòng (IN_PROGRESS -> COMPLETED, đưa phòng về VACANT_CLEAN
    // cho Booking)
    @Override
    @Transactional
    public HousekeepingTaskResponse completeCleaning(String taskId, CompleteTaskRequest request) {
        log.info("HousekeepingService] Đang hoàn tất dọn phòng cho task: {}", taskId);

        HousekeepingTask task = housekeepingTaskRepository.findByIdAndDeletedFalse(taskId)
                .orElseThrow(() -> new BusinessException(HousekeepingErrorCode.TASK_NOT_FOUND));
        if (task.getTaskStatus() == TaskStatus.COMPLETED) {
            log.warn("[HousekeepingService] Task {} đã hoàn tất, không thể hoàn tất lại !", taskId);
            throw new BusinessException(HousekeepingErrorCode.TASK_ALREADY_COMPLETED);
        }

        if (task.getTaskStatus() == TaskStatus.CANCELLED) {
            log.warn("[HousekeepingService] Task {} đã bị hủy, không thể hoàn tất !", taskId);
            throw new BusinessException(HousekeepingErrorCode.TASK_ALREADY_CANCELLED);
        }
        if (task.getTaskStatus() != TaskStatus.IN_PROGRESS) {
            log.warn("[HousekeepingService] Task {} không ở trạng thái IN_PROGRESS, không thể hoàn tất !", taskId);
            throw new BusinessException(HousekeepingErrorCode.INVALID_TASK_STATUS_TRANSITION);
        }

        Room room = roomRepository.findByIdAndDeletedFalse(task.getRoomId())
                .orElseThrow(() -> new BusinessException(HousekeepingErrorCode.ROOM_NOT_FOUND));

        if (room.getStatus() == RoomStatus.OCCUPIED || room.getStatus() == RoomStatus.MAINTENANCE) {
            log.warn("[HousekeepingService] Phòng {} không thể dọn dẹp, trạng thái hiện tại là {}",
                    room.getRoomNumber(), room.getStatus());
            throw new BusinessException(HousekeepingErrorCode.INVALID_TASK_STATUS_TRANSITION);
        }

        task.setTaskStatus(TaskStatus.COMPLETED);
        task.setCompletedTime(Instant.now());
        if (request != null && request.getNotes() != null && !request.getNotes().isBlank()) {
            String newNote = request.getNotes().trim();
            if (task.getNotes() != null && !task.getNotes().isBlank()) {
                task.setNotes(task.getNotes() + "| Báo cáo hoàn tất " + newNote);
            } else {
                task.setNotes("| Báo cáo hoàn tất " + newNote);
            }
        }

        HousekeepingTask savedTask = housekeepingTaskRepository.save(task);

        room.setStatus(RoomStatus.VACANT_CLEAN);
        Room savedRoom = roomRepository.save(room);

        log.info("[HousekeepingService] Đã hoàn tất Task {} lúc {}. Phòng {} đã chuyển sang VACANT_CLEAN!",
                taskId, savedTask.getCompletedTime(), savedRoom.getRoomNumber());

        User staff = null;
        if (task.getAssignedStaffId() != null && !task.getAssignedStaffId().isBlank()) {
            staff = userRepository.findByIdAndDeletedFalse(task.getAssignedStaffId()).orElse(null);
        }

        return housekeepingMapper.toResponse(savedTask, savedRoom, staff);

    }

    @Override
    @Transactional(readOnly = true)
    public HousekeepingTaskResponse getTaskById(String taskId) {
        log.info("[HousekeepingService] Đang lấy thông tin Task theo ID: {}", taskId);
        HousekeepingTask task = housekeepingTaskRepository.findByIdAndDeletedFalse(taskId)
                .orElseThrow(() -> new BusinessException(HousekeepingErrorCode.TASK_NOT_FOUND));

        Room room = roomRepository.findByIdAndDeletedFalse(task.getRoomId())
                .orElseThrow(() -> new BusinessException(HousekeepingErrorCode.ROOM_NOT_FOUND));

        User staff = null;
        if (task.getAssignedStaffId() != null && !task.getAssignedStaffId().isBlank()) {
            staff = userRepository.findByIdAndDeletedFalse(task.getAssignedStaffId()).orElse(null);
            ;
        }

        return housekeepingMapper.toResponse(task, room, staff);
    }

    // 5. Xem chi tiết task & Danh sách phòng cần dọn
    @Override
    @Transactional(readOnly = true)
    public List<HousekeepingTaskResponse> getTasks(TaskStatus status, Integer floor) {

        log.info("[HousekeepingService] Đang lấy danh sách Task dọn phòng theo trạng thái: {}, tầng: {}", status,
                floor);
        List<HousekeepingTask> tasks = (status != null)
                ? housekeepingTaskRepository.findAllByTaskStatusAndDeletedFalseOrderByCreatedAtDesc(status)
                : housekeepingTaskRepository.findAllByDeletedFalseOrderByCreatedAtDesc();

        if (tasks.isEmpty()) {
            return List.of();
        }

        // 2. Gom tất cả roomId lại và truy vấn 1 lần duy nhất (Tránh lỗi N+1 Query)
        Set<String> roomIds = tasks.stream()
                .map(HousekeepingTask::getRoomId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<String, Room> roomMap = roomRepository.findAllById(roomIds).stream()
                .filter(r -> !r.isDeleted())
                .collect(Collectors.toMap(Room::getId, Function.identity()));

        // 3. Gom tất cả assignedStaffId (khác null) và truy vấn 1 lần duy nhất
        Set<String> staffIds = tasks.stream()
                .map(HousekeepingTask::getAssignedStaffId)
                .filter(id -> id != null && !id.isBlank())
                .collect(Collectors.toSet());
        Map<String, User> staffMap = staffIds.isEmpty()
                ? Map.of()
                : userRepository.findAllById(staffIds).stream()
                        .filter(u -> !u.isDeleted())
                        .collect(Collectors.toMap(User::getId, Function.identity()));

        // 4. Ghép dữ liệu (Task + Room + Staff), lọc theo tầng (nếu có truyền floor) và
        // chuyển sang Response
        return tasks.stream()
                .filter(task -> {
                    if (floor == null) {
                        return true; // Không lọc theo tầng -> Giữ lại tất cả
                    }
                    Room room = roomMap.get(task.getRoomId());
                    return room != null && floor.equals(room.getFloor());
                })
                .map(task -> {
                    Room room = roomMap.get(task.getRoomId());
                    User staff = (task.getAssignedStaffId() != null)
                            ? staffMap.get(task.getAssignedStaffId())
                            : null;
                    return housekeepingMapper.toResponse(task, room, staff);
                })
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public RoomCleaningSummaryResponse getCleaningSummary() {
        log.info("[HousekeepingService] Lấy thống kê tổng quan tình trạng phòng và buồng phòng");
        long totalRooms = roomRepository.countByDeletedFalse();
        long vacantClean = roomRepository.countByStatusAndDeletedFalse(RoomStatus.VACANT_CLEAN);
        long vacantDirty = roomRepository.countByStatusAndDeletedFalse(RoomStatus.VACANT_DIRTY);
        long occupied = roomRepository.countByStatusAndDeletedFalse(RoomStatus.OCCUPIED);
        long maintenance = roomRepository.countByStatusAndDeletedFalse(RoomStatus.MAINTENANCE);
        long inProgressTasks = housekeepingTaskRepository.countByTaskStatusAndDeletedFalse(TaskStatus.IN_PROGRESS);
        RoomCleaningSummaryResponse response = new RoomCleaningSummaryResponse();
        response.setTotalRooms(totalRooms);
        response.setVacantCleanRooms(vacantClean);
        response.setVacantDirtyRooms(vacantDirty);
        response.setOccupiedRooms(occupied);
        response.setMaintenanceRooms(maintenance);
        response.setInProgressTasks(inProgressTasks);
        return response;
    }
}
