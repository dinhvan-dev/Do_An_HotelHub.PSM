package com.hotelhub.housekeeping.mapper;

import com.hotelhub.housekeeping.domain.HousekeepingTask;
import com.hotelhub.housekeeping.dto.request.CreateTaskRequest;
import com.hotelhub.housekeeping.dto.response.HousekeepingTaskResponse;
import com.hotelhub.property.domain.Room;
import com.hotelhub.security.domain.User;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.NullValuePropertyMappingStrategy;
import org.mapstruct.ReportingPolicy;

@Mapper(componentModel = "spring",
        unmappedTargetPolicy = ReportingPolicy.IGNORE,
        nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
public interface HousekeepingMapper {

    // 1. Tạo Entity từ Request (Luôn ép taskStatus = PENDING, bỏ qua taskId tự
    // sinh)
    @Mapping(target = "taskId", ignore = true)
    @Mapping(target = "taskStatus", constant = "PENDING")
    @Mapping(target = "startTime", ignore = true)
    @Mapping(target = "completedTime", ignore = true)
    HousekeepingTask toEntity(CreateTaskRequest request);

    // 2. Chuyển đổi đơn thuần (khi không cần join thông tin)
    @Mapping(target = "taskId", source = "taskId")
    @Mapping(target = "id", source = "taskId")
    HousekeepingTaskResponse toResponse(HousekeepingTask task);

    // 3. Chuyển đổi thông minh: Truyền cả Room và User, MapStruct tự bóc tách
    // trường hiển thị
    @Mapping(target = "taskId", source = "task.taskId")
    @Mapping(target = "id", source = "task.taskId")
    @Mapping(target = "roomId", source = "task.roomId")
    @Mapping(target = "notes", source = "task.notes")
    @Mapping(target = "createdAt", source = "task.createdAt")
    @Mapping(target = "updatedAt", source = "task.updatedAt")
    @Mapping(target = "roomNumber", source = "room.roomNumber")
    @Mapping(target = "floor", source = "room.floor")
    @Mapping(target = "zoneId", source = "room.resortZone.id")
    @Mapping(target = "zoneName", source = "room.resortZone.name")
    @Mapping(target = "lodgingKind", source = "room.roomType.lodgingKind")
    @Mapping(target = "roomTypeName", source = "room.roomType.name")
    @Mapping(target = "assignedStaffName", source = "staff.fullName")
    HousekeepingTaskResponse toResponse(HousekeepingTask task, Room room, User staff);
}
