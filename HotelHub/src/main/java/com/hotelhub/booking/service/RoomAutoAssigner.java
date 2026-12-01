package com.hotelhub.booking.service;

import com.hotelhub.booking.domain.Booking;
import com.hotelhub.booking.domain.BookingItem;
import com.hotelhub.booking.domain.FloorPreference;
import com.hotelhub.property.domain.Room;
import com.hotelhub.property.domain.RoomViewType;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Bộ thuật toán gợi ý và phân bổ phòng vật lý thông minh (Smart Auto-Assign) tại thời điểm Check-in.
 * Tối ưu theo sở thích của khách (Tầng cao/thấp, Phòng yên tĩnh, Phòng gần nhau cùng tầng)
 * và hỗ trợ điều phối vận hành cho Lễ tân & Buồng phòng.
 */
@Component
public class RoomAutoAssigner {

    private static final Pattern NUMBER_PATTERN = Pattern.compile("(\\d+)");

    private static final Pattern QUIET_NOTE = Pattern.compile(
            "\\b(?:yên tĩnh|yen tinh|quiet)\\b", Pattern.UNICODE_CHARACTER_CLASS
    );
    private static final Pattern QUIET_LOCATION_NOTE = Pattern.compile(
            "\\b(?:góc|goc|cuối hành lang|cuoi hanh lang|corner)\\b", Pattern.UNICODE_CHARACTER_CLASS
    );
    private static final Pattern NOISY_NOTE = Pattern.compile(
            "\\b(?:không yên tĩnh|khong yen tinh|not quiet|ồn|phong on|noisy|mặt đường|mat duong|gần sảnh|gan sanh"
                    + "|(?:gần|gan|cạnh|canh|sát|sat) (?:thang máy|thang may)|near (?:the )?(?:elevator|lift))\\b",
            Pattern.UNICODE_CHARACTER_CLASS
    );

    private enum NoiseEvidence {
        QUIET, QUIET_LOCATION, NOISY, UNKNOWN
    }

    public record AssignmentResult(
            Map<String, Room> assignedByItemId,
            Map<String, List<String>> reasonsByItemId
    ) {}

    public AssignmentResult suggestAssignments(Booking booking, Map<String, List<Room>> candidatesByRoomType) {
        Map<String, Room> assigned = new LinkedHashMap<>();
        Map<String, List<String>> reasons = new LinkedHashMap<>();

        List<BookingItem> allItems = booking.getItems() != null ? booking.getItems() : List.of();
        Set<String> reservedRoomIds = new HashSet<>();
        List<BookingItem> unassignedItems = new ArrayList<>();

        for (BookingItem item : allItems) {
            if (item.getRoomId() != null && !item.getRoomId().isBlank()) {
                reservedRoomIds.add(item.getRoomId());
            } else {
                unassignedItems.add(item);
            }
        }

        if (unassignedItems.isEmpty()) {
            return new AssignmentResult(assigned, reasons);
        }

        // Chuẩn bị danh sách ứng viên khả dụng cho từng item (đã loại các phòng đã giữ chỗ sẵn)
        Map<String, List<Room>> availablePerType = new HashMap<>();
        for (Map.Entry<String, List<Room>> entry : candidatesByRoomType.entrySet()) {
            List<Room> filtered = entry.getValue().stream()
                    .filter(r -> !reservedRoomIds.contains(r.getId()))
                    .sorted(Comparator
                            .comparingInt((Room r) -> scoreSingleRoom(r, booking)).reversed()
                            .thenComparingInt(Room::getFloor)
                            .thenComparingInt(this::extractRoomOrdinal)
                            .thenComparing(Room::getRoomNumber))
                    .toList();
            availablePerType.put(entry.getKey(), filtered);
        }

        // Trường hợp đặt từ 2 phòng trở lên: ưu tiên gom cùng tầng & số phòng gần nhau
        if (unassignedItems.size() >= 2) {
            Map<String, Room> bestPlan = findBestMultiRoomPlan(booking, unassignedItems, availablePerType);
            assigned.putAll(bestPlan);
        } else {
            BookingItem singleItem = unassignedItems.get(0);
            List<Room> pool = availablePerType.getOrDefault(singleItem.getRoomTypeId(), List.of());
            if (!pool.isEmpty()) {
                assigned.put(singleItem.getId(), pool.get(0));
            }
        }

        // Xây dựng danh sách lý do gợi ý dễ hiểu cho Lễ tân
        for (BookingItem item : unassignedItems) {
            Room picked = assigned.get(item.getId());
            if (picked == null) {
                reasons.put(item.getId(), List.of("Hiện không còn phòng trống sạch khả dụng cho loại phòng này"));
                continue;
            }
            List<Room> pool = availablePerType.getOrDefault(item.getRoomTypeId(), List.of());
            reasons.put(item.getId(), buildReasons(booking, item, picked, pool, assigned));
        }

        return new AssignmentResult(assigned, reasons);
    }

    private Map<String, Room> findBestMultiRoomPlan(
            Booking booking,
            List<BookingItem> items,
            Map<String, List<Room>> availablePerType
    ) {
        // Thu thập toàn bộ các tầng có ít nhất 1 ứng viên
        Set<Integer> allFloors = new TreeSet<>();
        for (BookingItem item : items) {
            for (Room r : availablePerType.getOrDefault(item.getRoomTypeId(), List.of())) {
                allFloors.add(r.getFloor());
            }
        }

        Map<String, Room> bestAssignment = greedyAssign(items, availablePerType, null);
        double bestScore = evaluatePlan(booking, bestAssignment);

        // Thử phương án neo theo từng tầng mục tiêu F (ưu tiên gom nhiều phòng nhất trên tầng F và gần số nhau)
        for (Integer targetFloor : allFloors) {
            Map<String, Room> floorPlan = greedyAssign(items, availablePerType, targetFloor);
            double score = evaluatePlan(booking, floorPlan);
            if (score > bestScore) {
                bestScore = score;
                bestAssignment = floorPlan;
            }
        }

        return bestAssignment;
    }

    private Map<String, Room> greedyAssign(
            List<BookingItem> items,
            Map<String, List<Room>> availablePerType,
            Integer preferredFloor
    ) {
        Map<String, Room> picked = new LinkedHashMap<>();
        Set<String> usedRoomIds = new HashSet<>();

        // Sắp xếp item hiếm phòng ứng viên nhất trước (MRV heuristic) để tránh chắn chỗ loại phòng ít phòng
        List<BookingItem> orderedItems = new ArrayList<>(items);
        orderedItems.sort(Comparator.comparingInt(
                i -> availablePerType.getOrDefault(i.getRoomTypeId(), List.of()).size()
        ));

        for (BookingItem item : orderedItems) {
            List<Room> pool = availablePerType.getOrDefault(item.getRoomTypeId(), List.of());
            Room choice = null;

            if (preferredFloor != null) {
                List<Room> onTargetFloor = pool.stream()
                        .filter(r -> !usedRoomIds.contains(r.getId()) && Objects.equals(r.getFloor(), preferredFloor))
                        .toList();

                if (!onTargetFloor.isEmpty()) {
                    // Chọn phòng trên tầng mục tiêu gần số nhất với các phòng đã chọn trên cùng tầng
                    List<Room> alreadyOnFloor = picked.values().stream()
                            .filter(r -> Objects.equals(r.getFloor(), preferredFloor))
                            .toList();
                    if (alreadyOnFloor.isEmpty()) {
                        choice = onTargetFloor.get(0);
                    } else {
                        choice = onTargetFloor.stream()
                                .min(Comparator
                                        .comparingInt((Room candidate) -> minDistanceToGroup(candidate, alreadyOnFloor))
                                        .thenComparingInt(this::extractRoomOrdinal))
                                .orElse(onTargetFloor.get(0));
                    }
                }
            }

            if (choice == null) {
                // Fallback: chọn phòng gần tầng mục tiêu nhất (nếu có) hoặc điểm đơn lẻ cao nhất
                List<Room> remaining = pool.stream()
                        .filter(r -> !usedRoomIds.contains(r.getId()))
                        .toList();
                if (!remaining.isEmpty()) {
                    if (preferredFloor != null) {
                        choice = remaining.stream()
                                .min(Comparator.comparingInt(r -> Math.abs(r.getFloor() - preferredFloor)))
                                .orElse(remaining.get(0));
                    } else {
                        choice = remaining.get(0);
                    }
                }
            }

            if (choice != null) {
                picked.put(item.getId(), choice);
                usedRoomIds.add(choice.getId());
            }
        }

        return picked;
    }

    private double evaluatePlan(Booking booking, Map<String, Room> plan) {
        if (plan.isEmpty()) {
            return -1_000_000;
        }
        // Số lượng phòng gán được luôn là yếu tố ưu tiên tuyệt đối
        double score = plan.size() * 10_000.0;

        List<Room> rooms = new ArrayList<>(plan.values());
        for (Room r : rooms) {
            score += scoreSingleRoom(r, booking);
        }

        double sameFloorBonus = booking.isPreferAdjacentRooms() ? 120.0 : 25.0;
        double adjacentRoomBonus = booking.isPreferAdjacentRooms() ? 80.0 : 15.0;
        double distancePenaltyWeight = booking.isPreferAdjacentRooms() ? 8.0 : 1.0;

        for (int i = 0; i < rooms.size(); i++) {
            for (int j = i + 1; j < rooms.size(); j++) {
                Room a = rooms.get(i);
                Room b = rooms.get(j);
                if (Objects.equals(a.getFloor(), b.getFloor())) {
                    score += sameFloorBonus;
                    int dist = Math.abs(extractRoomOrdinal(a) - extractRoomOrdinal(b));
                    if (dist == 1) {
                        score += adjacentRoomBonus;
                    } else if (dist <= 3) {
                        score += adjacentRoomBonus * 0.5;
                    }
                    score -= Math.min(dist, 20) * distancePenaltyWeight;
                } else {
                    int floorDiff = Math.abs(a.getFloor() - b.getFloor());
                    score -= floorDiff * (booking.isPreferAdjacentRooms() ? 25.0 : 5.0);
                }
            }
        }
        return score;
    }

    public int scoreSingleRoom(Room room, Booking booking) {
        int score = 100;
        FloorPreference floorPref = booking.getFloorPreference() != null
                ? booking.getFloorPreference()
                : FloorPreference.ANY;

        int floor = room.getFloor() != null ? room.getFloor() : 1;
        if (floorPref == FloorPreference.HIGH) {
            score += floor * 20;
        } else if (floorPref == FloorPreference.LOW) {
            score -= floor * 20;
        }

        if (booking.isPreferQuietRoom()) {
            score += switch (getNoiseEvidence(room)) {
                case QUIET, QUIET_LOCATION -> 35;
                case NOISY -> -45;
                case UNKNOWN -> 0;
            };
        }

        if (booking.getViewPreference() != null) {
            RoomViewType effectiveView = resolveEffectiveView(room);
            if (effectiveView == booking.getViewPreference()) {
                score += 55;
            }
        }

        return score;
    }

    public static RoomViewType resolveEffectiveView(Room room) {
        if (room == null) {
            return null;
        }
        if (room.getViewType() != null) {
            return room.getViewType();
        }
        return room.getRoomType() != null ? room.getRoomType().getViewType() : null;
    }

    private static NoiseEvidence getNoiseEvidence(Room room) {
        String note = room.getNote() != null ? room.getNote().toLowerCase(Locale.ROOT) : "";
        if (NOISY_NOTE.matcher(note).find()) return NoiseEvidence.NOISY;
        if (QUIET_NOTE.matcher(note).find()) return NoiseEvidence.QUIET;
        if (QUIET_LOCATION_NOTE.matcher(note).find()) return NoiseEvidence.QUIET_LOCATION;
        return NoiseEvidence.UNKNOWN;
    }

    private List<String> buildReasons(
            Booking booking,
            BookingItem currentItem,
            Room picked,
            List<Room> pool,
            Map<String, Room> allAssigned
    ) {
        List<String> reasons = new ArrayList<>();
        reasons.add("Trống sạch & không trùng lịch");

        FloorPreference floorPref = booking.getFloorPreference() != null
                ? booking.getFloorPreference()
                : FloorPreference.ANY;

        if (floorPref == FloorPreference.HIGH) {
            int maxFloor = pool.stream().map(Room::getFloor).filter(Objects::nonNull).max(Integer::compareTo).orElse(picked.getFloor());
            if (Objects.equals(picked.getFloor(), maxFloor)) {
                reasons.add("Khớp ưu tiên tầng cao (Tầng " + picked.getFloor() + ")");
            } else {
                reasons.add("Tầng cao nhất còn trống (Tầng " + picked.getFloor() + ")");
            }
        } else if (floorPref == FloorPreference.LOW) {
            int minFloor = pool.stream().map(Room::getFloor).filter(Objects::nonNull).min(Integer::compareTo).orElse(picked.getFloor());
            if (Objects.equals(picked.getFloor(), minFloor)) {
                reasons.add("Khớp ưu tiên tầng thấp (Tầng " + picked.getFloor() + ")");
            } else {
                reasons.add("Tầng thấp nhất còn trống (Tầng " + picked.getFloor() + ")");
            }
        }

        if (booking.isPreferQuietRoom()) {
            reasons.add(getNoiseEvidence(picked) == NoiseEvidence.QUIET
                    ? "Phù hợp yêu cầu phòng yên tĩnh"
                    : "Chưa xác nhận độ yên tĩnh");
        }

        if (booking.getViewPreference() != null) {
            RoomViewType pickedView = resolveEffectiveView(picked);
            if (pickedView == booking.getViewPreference()) {
                reasons.add("Khớp ưu tiên " + pickedView.getDisplayName());
            } else if (pickedView != null) {
                reasons.add("Hiện phòng này có " + pickedView.getDisplayName()
                        + " (không còn phòng " + booking.getViewPreference().getDisplayName() + ")");
            } else {
                reasons.add("Chưa ghi nhận hướng nhìn (khách ưu tiên " + booking.getViewPreference().getDisplayName() + ")");
            }
        }

        if (allAssigned.size() >= 2) {
            List<Room> sameFloorPeers = allAssigned.entrySet().stream()
                    .filter(e -> !e.getKey().equals(currentItem.getId()))
                    .map(Map.Entry::getValue)
                    .filter(peer -> Objects.equals(peer.getFloor(), picked.getFloor()))
                    .toList();
            if (!sameFloorPeers.isEmpty()) {
                Room nearest = sameFloorPeers.stream()
                        .min(Comparator.comparingInt(p -> Math.abs(extractRoomOrdinal(p) - extractRoomOrdinal(picked))))
                        .orElse(sameFloorPeers.get(0));
                int dist = Math.abs(extractRoomOrdinal(nearest) - extractRoomOrdinal(picked));
                if (dist == 1) {
                    reasons.add("Sát cạnh phòng " + nearest.getRoomNumber() + " (cùng Tầng " + picked.getFloor() + ")");
                } else {
                    reasons.add("Cùng Tầng " + picked.getFloor() + " với phòng " + nearest.getRoomNumber());
                }
            }
        }

        return reasons;
    }

    private int minDistanceToGroup(Room candidate, List<Room> group) {
        int candNum = extractRoomOrdinal(candidate);
        return group.stream()
                .mapToInt(r -> Math.abs(extractRoomOrdinal(r) - candNum))
                .min()
                .orElse(0);
    }

    int extractRoomOrdinal(Room room) {
        if (room == null || room.getRoomNumber() == null) {
            return 0;
        }
        Matcher matcher = NUMBER_PATTERN.matcher(room.getRoomNumber());
        int last = 0;
        while (matcher.find()) {
            try {
                last = Integer.parseInt(matcher.group(1));
            } catch (NumberFormatException ignored) {
                // fallback
            }
        }
        return last;
    }
}
