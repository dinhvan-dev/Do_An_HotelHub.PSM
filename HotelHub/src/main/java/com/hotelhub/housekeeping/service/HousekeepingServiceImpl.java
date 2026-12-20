package com.hotelhub.housekeeping.service;

import com.hotelhub.billing.dto.request.AddChargeRequest;
import com.hotelhub.billing.enums.ChargeType;
import com.hotelhub.billing.service.BillingService;
import com.hotelhub.booking.domain.Booking;
import com.hotelhub.booking.domain.BookingItem;
import com.hotelhub.booking.domain.BookingStatus;
import com.hotelhub.booking.repository.BookingRepository;
import com.hotelhub.common.exception.BusinessException;
import com.hotelhub.housekeeping.domain.HousekeepingTask;
import com.hotelhub.housekeeping.dto.request.AssignTaskRequest;
import com.hotelhub.housekeeping.dto.request.CompleteTaskRequest;
import com.hotelhub.housekeeping.dto.request.CreateTaskRequest;
import com.hotelhub.housekeeping.dto.response.HousekeepingTaskResponse;
import com.hotelhub.housekeeping.dto.response.MinibarProduct;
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
import com.hotelhub.security.domain.CustomUserDetails;
import com.hotelhub.security.domain.Role;
import com.hotelhub.security.domain.User;
import com.hotelhub.security.domain.UserStatus;
import com.hotelhub.security.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class HousekeepingServiceImpl implements HousekeepingService {

    public static final List<TaskStatus> ACTIVE_STATUSES = List.of(TaskStatus.PENDING, TaskStatus.IN_PROGRESS);
    private static final ZoneId HOTEL_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final List<MinibarProduct> MINIBAR_CATALOG = List.of(
            new MinibarProduct("mb-water", "Nước suối Dasani 500ml", 2, BigDecimal.ZERO),
            new MinibarProduct("mb-coca", "Lon Coca-Cola 330ml", 2, BigDecimal.valueOf(20_000)),
            new MinibarProduct("mb-beer", "Bia Tiger lon 330ml", 2, BigDecimal.valueOf(35_000)),
            new MinibarProduct("mb-snack", "Bim bim khoai tây Lay’s", 1, BigDecimal.valueOf(25_000)),
            new MinibarProduct("mb-nuts", "Hạt điều rang muối 50g", 1, BigDecimal.valueOf(40_000))
    );
    private static final Map<String, MinibarProduct> PRODUCTS = MINIBAR_CATALOG.stream()
            .collect(Collectors.toUnmodifiableMap(MinibarProduct::code, Function.identity()));

    private final RoomRepository roomRepository;
    private final HousekeepingTaskRepository housekeepingTaskRepository;
    private final UserRepository userRepository;
    private final HousekeepingMapper housekeepingMapper;
    private final BookingRepository bookingRepository;
    private final BillingService billingService;

    @Override
    @Transactional
    public void autoCreateCheckoutTask(String roomId) {
        Room room = lockRoom(roomId);
        List<HousekeepingTask> active = housekeepingTaskRepository
                .findByRoomIdAndTaskStatusInAndDeletedFalse(roomId, ACTIVE_STATUSES);
        if (active.stream().anyMatch(task -> task.getTaskType() == TaskType.CHECKOUT_CLEAN)) {
            return;
        }
        for (HousekeepingTask task : active) {
            task.setTaskStatus(TaskStatus.CANCELLED);
            task.setCompletionNotes("Khách đã trả phòng, chuyển sang công việc dọn phòng trả.");
        }
        housekeepingTaskRepository.save(HousekeepingTask.builder()
                .roomId(roomId)
                .taskType(TaskType.CHECKOUT_CLEAN)
                .notes("Tự động tạo sau khi khách trả phòng " + room.getRoomNumber())
                .build());
    }

    @Override
    @Transactional
    public HousekeepingTaskResponse createTask(CreateTaskRequest request) {
        if (request.getTaskType() == TaskType.MINIBAR_CHECK) {
            throw new BusinessException(HousekeepingErrorCode.INVALID_MINIBAR_BOOKING);
        }
        Room room = lockRoom(request.getRoomId());
        validateRoom(room, request.getTaskType());
        if (request.getTaskType() == TaskType.CHECKOUT_CLEAN && room.getStatus() != RoomStatus.VACANT_DIRTY) {
            throw new BusinessException(HousekeepingErrorCode.ROOM_NOT_DIRTY);
        }
        boolean cleaningExists = housekeepingTaskRepository
                .findByRoomIdAndTaskStatusInAndDeletedFalse(room.getId(), ACTIVE_STATUSES).stream()
                .anyMatch(task -> task.getTaskType() != TaskType.MINIBAR_CHECK);
        if (cleaningExists || room.getStatus() == RoomStatus.CLEANING) {
            throw new BusinessException(HousekeepingErrorCode.ROOM_ALREADY_HAS_ACTIVE_TASK);
        }
        HousekeepingTask task = housekeepingMapper.toEntity(request);
        User staff = request.getAssignedStaffId() == null || request.getAssignedStaffId().isBlank()
                ? null : findAssignableStaff(request.getAssignedStaffId());
        task.setAssignedStaffId(staff == null ? null : staff.getId());
        if (task.getTaskPriority() == null) {
            task.setTaskPriority(TaskPriority.NORMAL);
        }
        return housekeepingMapper.toResponse(housekeepingTaskRepository.save(task), room, staff);
    }

    @Override
    @Transactional
    public HousekeepingTaskResponse startCleaning(String taskId, CustomUserDetails employee) {
        HousekeepingTask task = findTask(taskId);
        requireStatus(task, TaskStatus.PENDING);
        requireAssignee(task, employee);
        Room room = lockRoom(task.getRoomId());
        validateRoom(room, task.getTaskType());
        if (task.getTaskType() == TaskType.CHECKOUT_CLEAN && room.getStatus() != RoomStatus.VACANT_DIRTY) {
            throw new BusinessException(HousekeepingErrorCode.ROOM_NOT_DIRTY);
        }
        if (!task.getTaskType().requiresOccupiedRoom()) {
            if (room.getStatus() == RoomStatus.CLEANING) {
                throw new BusinessException(HousekeepingErrorCode.ROOM_ALREADY_HAS_ACTIVE_TASK);
            }
            room.setStatus(RoomStatus.CLEANING);
        }
        if (task.getAssignedStaffId() == null) {
            task.setAssignedStaffId(employee.getId());
        }
        task.setTaskStatus(TaskStatus.IN_PROGRESS);
        task.setStartTime(Instant.now());
        return response(task, room);
    }

    @Override
    @Transactional
    public HousekeepingTaskResponse completeCleaning(String taskId, CompleteTaskRequest request, CustomUserDetails employee) {
        HousekeepingTask task = findTask(taskId);
        requireStatus(task, TaskStatus.IN_PROGRESS);
        requireAssignee(task, employee);
        Room room = lockRoom(task.getRoomId());
        validateRoom(room, task.getTaskType());
        if (task.getTaskType() == TaskType.MINIBAR_CHECK) {
            task.setMinibarItems(validateMinibarItems(request == null ? null : request.getMinibarItems()));
        } else if (task.getTaskType() == TaskType.INSPECTION) {
            if (request == null || request.getInspectionPassed() == null) {
                throw new BusinessException(HousekeepingErrorCode.INSPECTION_RESULT_REQUIRED);
            }
            task.setInspectionPassed(request.getInspectionPassed());
            room.setStatus(task.getInspectionPassed() ? RoomStatus.VACANT_CLEAN : RoomStatus.VACANT_DIRTY);
        } else if (!task.getTaskType().requiresOccupiedRoom()) {
            room.setStatus(RoomStatus.VACANT_CLEAN);
        }
        if (task.getAssignedStaffId() == null) {
            task.setAssignedStaffId(employee.getId());
        }
        task.setTaskStatus(TaskStatus.COMPLETED);
        task.setCompletedTime(Instant.now());
        task.setCompletionNotes(request == null ? null : request.getNotes());
        return response(task, room);
    }

    @Override
    @Transactional
    public HousekeepingTaskResponse assignTask(String taskId, AssignTaskRequest request) {
        HousekeepingTask task = findTask(taskId);
        requireActive(task);
        Room room = lockRoom(task.getRoomId());
        User staff = findAssignableStaff(request.getAssignedStaffId());
        task.setAssignedStaffId(staff.getId());
        if (request.getNotes() != null && !request.getNotes().isBlank()) {
            task.setNotes(request.getNotes().strip());
        }
        return housekeepingMapper.toResponse(task, room, staff);
    }

    @Override
    @Transactional
    public HousekeepingTaskResponse cancelTask(String taskId) {
        HousekeepingTask task = findTask(taskId);
        Room room = roomRepository.findByIdForUpdate(task.getRoomId()).orElse(null);
        if (task.getTaskStatus() == TaskStatus.CANCELLED) {
            return response(task, room);
        }
        requireActive(task);
        if (room != null && room.getStatus() == RoomStatus.CLEANING
                && task.getTaskStatus() == TaskStatus.IN_PROGRESS && !task.getTaskType().requiresOccupiedRoom()) {
            room.setStatus(RoomStatus.VACANT_DIRTY);
        }
        task.setTaskStatus(TaskStatus.CANCELLED);
        return response(task, room);
    }

    @Override
    public List<MinibarProduct> getMinibarCatalog() {
        return MINIBAR_CATALOG;
    }

    @Override
    public List<HousekeepingTaskResponse> getMinibarChecks(String bookingId) {
        return responses(minibarChecks(bookingId).stream()
                .filter(task -> task.getTaskStatus() != TaskStatus.CANCELLED).toList(), null, null);
    }

    @Override
    @Transactional
    public List<HousekeepingTaskResponse> requestMinibarChecks(String bookingId) {
        Booking booking = lockOccupiedBooking(bookingId);
        List<String> roomIds = booking.getItems().stream().map(BookingItem::getRoomId).toList();
        if (roomIds.isEmpty() || roomIds.contains(null)) {
            throw new BusinessException(HousekeepingErrorCode.INVALID_MINIBAR_BOOKING);
        }
        var requested = minibarChecks(bookingId).stream()
                .filter(task -> task.getTaskStatus() != TaskStatus.CANCELLED)
                .map(HousekeepingTask::getRoomId).collect(Collectors.toSet());
        for (String roomId : roomIds.stream().distinct().toList()) {
            if (!requested.contains(roomId)) {
                Room room = roomRepository.findByIdAndDeletedFalse(roomId)
                        .orElseThrow(() -> new BusinessException(HousekeepingErrorCode.ROOM_NOT_FOUND));
                validateRoom(room, TaskType.MINIBAR_CHECK);
                housekeepingTaskRepository.save(HousekeepingTask.builder()
                        .roomId(roomId)
                        .bookingId(bookingId)
                        .taskType(TaskType.MINIBAR_CHECK)
                        .taskPriority(TaskPriority.URGENT)
                        .notes("Lễ tân yêu cầu kiểm minibar cho " + booking.getBookingCode())
                        .build());
            }
        }
        return getMinibarChecks(bookingId);
    }

    @Override
    @Transactional
    public HousekeepingTaskResponse postMinibarCharges(String taskId) {
        String bookingId = housekeepingTaskRepository.findBookingIdForTask(taskId)
                .orElseThrow(() -> new BusinessException(HousekeepingErrorCode.TASK_NOT_FOUND));
        Booking booking = bookingRepository.findByIdForUpdate(bookingId)
                .orElseThrow(() -> new BusinessException(HousekeepingErrorCode.INVALID_MINIBAR_BOOKING));
        HousekeepingTask task = findTask(taskId);
        if (task.getTaskType() != TaskType.MINIBAR_CHECK || task.getTaskStatus() != TaskStatus.COMPLETED) {
            throw new BusinessException(HousekeepingErrorCode.MINIBAR_CHECK_REQUIRED);
        }
        Room room = roomRepository.findByIdAndDeletedFalse(task.getRoomId())
                .orElseThrow(() -> new BusinessException(HousekeepingErrorCode.ROOM_NOT_FOUND));
        if (task.getMinibarPostedAt() != null) {
            return response(task, room);
        }
        requireOccupiedBooking(booking);
        postItems(booking, room, task);
        return response(task, room);
    }

    @Override
    @Transactional
    public void recordGuestMinibar(Booking booking, List<String> roomIds, Map<String, Map<String, Integer>> minibarByRoom) {
        requireOccupiedBooking(booking);
        if (roomIds.isEmpty() || roomIds.contains(null) || !roomIds.containsAll(minibarByRoom.keySet())) {
            throw new BusinessException(HousekeepingErrorCode.INVALID_MINIBAR_BOOKING);
        }
        // Booking đã được khóa khi bắt đầu trả phòng. Dùng chung bản ghi với luồng kiểm minibar cũ.
        var existing = minibarChecks(booking.getId()).stream()
                .filter(task -> task.getTaskStatus() != TaskStatus.CANCELLED)
                .collect(Collectors.toMap(HousekeepingTask::getRoomId, Function.identity()));
        for (String roomId : roomIds.stream().sorted().toList()) {
            HousekeepingTask task = existing.get(roomId);
            if (task != null && task.getMinibarPostedAt() != null) {
                if (minibarByRoom.containsKey(roomId) && !Objects.equals(task.getMinibarItems(), minibarByRoom.get(roomId))) {
                    throw new BusinessException(HousekeepingErrorCode.MINIBAR_CHANGED);
                }
                continue;
            }
            Map<String, Integer> items = validateMinibarItems(minibarByRoom.get(roomId));
            Room room = lockRoom(roomId);
            validateRoom(room, TaskType.MINIBAR_CHECK);
            if (task != null && task.getTaskStatus() == TaskStatus.COMPLETED && items.equals(task.getMinibarItems())) {
                postItems(booking, room, task);
                continue;
            }
            if (task != null) {
                // Giữ kết quả cũ để đối chiếu, giải phóng khóa duy nhất của phòng trước khi ghi khai báo.
                task.setTaskStatus(TaskStatus.CANCELLED);
                housekeepingTaskRepository.flush();
            }
            HousekeepingTask declaration = HousekeepingTask.builder()
                    .roomId(roomId).bookingId(booking.getId())
                    .taskType(TaskType.MINIBAR_CHECK).taskStatus(TaskStatus.COMPLETED)
                    .minibarItems(items).completedTime(Instant.now())
                    .notes("Lễ tân ghi nhận theo khai báo của khách khi trả phòng")
                    .completionNotes(items.isEmpty() ? "Khách không sử dụng minibar" : "Khách khai báo tại quầy")
                    .build();
            postItems(booking, room, declaration);
            housekeepingTaskRepository.save(declaration);
        }
    }

    private void postItems(Booking booking, Room room, HousekeepingTask task) {
        for (var item : validateMinibarItems(task.getMinibarItems()).entrySet()) {
            MinibarProduct product = PRODUCTS.get(item.getKey());
            if (product.unitPrice().signum() > 0) {
                billingService.addCharge(new AddChargeRequest(booking.getBookingCode(),
                        "Phòng " + room.getRoomNumber() + " · " + product.name(),
                        product.unitPrice(), ChargeType.MINIBAR, item.getValue()));
            }
        }
        task.setMinibarPostedAt(Instant.now());
    }

    @Override
    public void requireMinibarPosted(String bookingId, List<String> roomIds) {
        var posted = minibarChecks(bookingId).stream()
                .filter(task -> task.getTaskStatus() == TaskStatus.COMPLETED && task.getMinibarPostedAt() != null)
                .map(HousekeepingTask::getRoomId).collect(Collectors.toSet());
        if (roomIds.isEmpty() || !posted.containsAll(roomIds)) {
            throw new BusinessException(HousekeepingErrorCode.MINIBAR_CHECK_REQUIRED);
        }
    }

    @Override
    public HousekeepingTaskResponse getTaskById(String taskId) {
        HousekeepingTask task = findTask(taskId);
        return response(task, roomRepository.findByIdAndDeletedFalse(task.getRoomId()).orElse(null));
    }

    @Override
    public List<HousekeepingTaskResponse> getTasks(TaskStatus status, Integer floor, String zoneId) {
        List<HousekeepingTask> tasks = status == null
                ? housekeepingTaskRepository.findAllByDeletedFalseOrderByCreatedAtDesc()
                : housekeepingTaskRepository.findAllByTaskStatusAndDeletedFalseOrderByCreatedAtDesc(status);
        return responses(tasks, floor, zoneId);
    }

    @Override
    public RoomCleaningSummaryResponse getCleaningSummary() {
        LocalDate today = LocalDate.now(HOTEL_ZONE);
        return RoomCleaningSummaryResponse.builder()
                .totalRooms(roomRepository.countByDeletedFalse())
                .vacantCleanRooms(roomRepository.countByStatusAndDeletedFalse(RoomStatus.VACANT_CLEAN))
                .vacantDirtyRooms(roomRepository.countByStatusAndDeletedFalse(RoomStatus.VACANT_DIRTY))
                .cleaningRooms(roomRepository.countByStatusAndDeletedFalse(RoomStatus.CLEANING))
                .occupiedRooms(roomRepository.countByStatusAndDeletedFalse(RoomStatus.OCCUPIED))
                .maintenanceRooms(roomRepository.countByStatusAndDeletedFalse(RoomStatus.MAINTENANCE))
                .pendingTasks(housekeepingTaskRepository.countActionableTasks(TaskStatus.PENDING))
                .inProgressTasks(housekeepingTaskRepository.countActionableTasks(TaskStatus.IN_PROGRESS))
                .completedTasksToday(housekeepingTaskRepository
                        .countByTaskStatusAndTaskTypeNotAndCompletedTimeGreaterThanEqualAndCompletedTimeLessThanAndDeletedFalse(
                                TaskStatus.COMPLETED, TaskType.MINIBAR_CHECK,
                                today.atStartOfDay(HOTEL_ZONE).toInstant(),
                                today.plusDays(1).atStartOfDay(HOTEL_ZONE).toInstant()))
                .build();
    }

    private List<HousekeepingTaskResponse> responses(List<HousekeepingTask> tasks, Integer floor, String zoneId) {
        if (tasks.isEmpty()) return List.of();
        var roomIds = tasks.stream().map(HousekeepingTask::getRoomId).collect(Collectors.toSet());
        var rooms = roomRepository.findAllByRoomIdInAndDeletedFalse(roomIds).stream()
                .collect(Collectors.toMap(Room::getId, Function.identity()));
        var staffIds = tasks.stream().map(HousekeepingTask::getAssignedStaffId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        var staff = userRepository.findAllById(staffIds).stream().filter(user -> !user.isDeleted())
                .collect(Collectors.toMap(User::getId, Function.identity()));
        return tasks.stream().filter(task -> {
            Room room = rooms.get(task.getRoomId());
            return (floor == null || (room != null && floor.equals(room.getFloor())))
                    && (zoneId == null || (room != null && room.getResortZone() != null
                    && zoneId.equals(room.getResortZone().getId())));
        }).map(task -> housekeepingMapper.toResponse(task, rooms.get(task.getRoomId()),
                task.getAssignedStaffId() == null ? null : staff.get(task.getAssignedStaffId()))).toList();
    }

    private HousekeepingTaskResponse response(HousekeepingTask task, Room room) {
        User staff = task.getAssignedStaffId() == null ? null
                : userRepository.findByIdAndDeletedFalse(task.getAssignedStaffId()).orElse(null);
        return housekeepingMapper.toResponse(task, room, staff);
    }

    private List<HousekeepingTask> minibarChecks(String bookingId) {
        return housekeepingTaskRepository.findByBookingIdAndTaskTypeAndDeletedFalseOrderByCreatedAtAsc(
                bookingId, TaskType.MINIBAR_CHECK);
    }

    private Map<String, Integer> validateMinibarItems(Map<String, Integer> items) {
        if (items == null || items.entrySet().stream().anyMatch(item -> {
            MinibarProduct product = PRODUCTS.get(item.getKey());
            return product == null || item.getValue() == null || item.getValue() < 1 || item.getValue() > product.parStock();
        })) {
            throw new BusinessException(HousekeepingErrorCode.INVALID_MINIBAR_ITEMS);
        }
        return Map.copyOf(items);
    }

    private HousekeepingTask findTask(String id) {
        return housekeepingTaskRepository.findByIdAndDeletedFalse(id)
                .orElseThrow(() -> new BusinessException(HousekeepingErrorCode.TASK_NOT_FOUND));
    }

    private Room lockRoom(String id) {
        return roomRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new BusinessException(HousekeepingErrorCode.ROOM_NOT_FOUND));
    }

    private Booking lockOccupiedBooking(String id) {
        Booking booking = bookingRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new BusinessException(HousekeepingErrorCode.INVALID_MINIBAR_BOOKING));
        requireOccupiedBooking(booking);
        return booking;
    }

    private void requireOccupiedBooking(Booking booking) {
        if (booking.getStatus() != BookingStatus.CHECKED_IN) {
            throw new BusinessException(HousekeepingErrorCode.INVALID_MINIBAR_BOOKING);
        }
    }

    private User findAssignableStaff(String id) {
        User staff = userRepository.findByIdAndDeletedFalse(id)
                .filter(user -> user.getStatus() == UserStatus.ACTIVE)
                .orElseThrow(() -> new BusinessException(HousekeepingErrorCode.STAFF_NOT_FOUND));
        if (!staff.hasRole(Role.HOUSEKEEPER)) {
            throw new BusinessException(HousekeepingErrorCode.STAFF_NOT_HOUSEKEEPING_ROLE);
        }
        return staff;
    }

    private void validateRoom(Room room, TaskType type) {
        if (room.getStatus() == RoomStatus.MAINTENANCE
                || (room.getStatus() == RoomStatus.OCCUPIED) != type.requiresOccupiedRoom()) {
            throw new BusinessException(HousekeepingErrorCode.INVALID_TASK_STATUS_TRANSITION);
        }
    }

    private void requireAssignee(HousekeepingTask task, CustomUserDetails employee) {
        if (employee == null || employee.getAuthorities().stream()
                .noneMatch(authority -> Role.HOUSEKEEPER.getAuthority().equals(authority.getAuthority()))) {
            throw new AccessDeniedException("Chỉ nhân viên buồng phòng được thực hiện công việc này");
        }
        if (task.getAssignedStaffId() != null && !task.getAssignedStaffId().equals(employee.getId())) {
            throw new BusinessException(HousekeepingErrorCode.TASK_ASSIGNED_TO_OTHER);
        }
    }

    private void requireActive(HousekeepingTask task) {
        if (!ACTIVE_STATUSES.contains(task.getTaskStatus())) {
            throw new BusinessException(HousekeepingErrorCode.INVALID_TASK_STATUS_TRANSITION);
        }
    }

    private void requireStatus(HousekeepingTask task, TaskStatus expected) {
        if (task.getTaskStatus() != expected) {
            throw new BusinessException(HousekeepingErrorCode.INVALID_TASK_STATUS_TRANSITION);
        }
    }
}
