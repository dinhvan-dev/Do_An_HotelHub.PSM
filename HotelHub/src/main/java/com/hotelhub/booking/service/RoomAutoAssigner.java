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
 * Ưu tiên bố trí cùng phân khu, sau đó xét tầng, hướng nhìn và các sở thích khác.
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

    private record AssignmentTarget(String zoneId, Integer floor) {}

    private record PlanScore(int assignedUnits, int sameZonePairs, double preferencesScore) {}

    private static final Comparator<PlanScore> PLAN_ORDER = Comparator
            .comparingInt(PlanScore::assignedUnits)
            .thenComparingInt(PlanScore::sameZonePairs)
            .thenComparingDouble(PlanScore::preferencesScore);

    public AssignmentResult suggestAssignments(Booking booking, Map<String, List<Room>> candidatesByRoomType) {
        return suggestAssignments(booking, candidatesByRoomType, Map.of());
    }

    public AssignmentResult suggestAssignments(
            Booking booking, Map<String, List<Room>> candidatesByRoomType, Map<String, Room> roomsByReservedId
    ) {
        Map<String, Room> assigned = new LinkedHashMap<>();
        Map<String, List<String>> reasons = new LinkedHashMap<>();

        List<BookingItem> allItems = booking.getItems() != null ? booking.getItems() : List.of();
        Set<String> reservedRoomIds = new LinkedHashSet<>();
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
                            .thenComparing(Room::getFloor, Comparator.nullsLast(Comparator.naturalOrder()))
                            .thenComparingInt(this::extractRoomOrdinal)
                            .thenComparing(Room::getRoomNumber))
                    .toList();
            availablePerType.put(entry.getKey(), filtered);
        }

        List<Room> fixedRooms = reservedRoomIds.stream().map(roomsByReservedId::get).filter(Objects::nonNull).toList();
        if (unassignedItems.size() + fixedRooms.size() >= 2) {
            Map<String, Room> bestPlan = findBestMultiRoomPlan(booking, unassignedItems, availablePerType, fixedRooms);
            assigned.putAll(bestPlan);
        } else {
            BookingItem singleItem = unassignedItems.get(0);
            List<Room> pool = availablePerType.getOrDefault(singleItem.getRoomTypeId(), List.of());
            if (!pool.isEmpty()) {
                assigned.put(singleItem.getId(), pool.get(0));
            }
        }

        List<Room> allAssigned = new ArrayList<>(fixedRooms);
        allAssigned.addAll(assigned.values());
        for (BookingItem item : unassignedItems) {
            Room picked = assigned.get(item.getId());
            if (picked == null) {
                reasons.put(item.getId(), List.of("Hiện không còn phòng trống sạch khả dụng cho loại phòng này"));
                continue;
            }
            List<Room> pool = availablePerType.getOrDefault(item.getRoomTypeId(), List.of());
            reasons.put(item.getId(), buildReasons(booking, picked, pool, allAssigned));
        }

        return new AssignmentResult(assigned, reasons);
    }

    private Map<String, Room> findBestMultiRoomPlan(
            Booking booking,
            List<BookingItem> items,
            Map<String, List<Room>> availablePerType,
            List<Room> fixedRooms
    ) {
        List<Room> relevantRooms = new ArrayList<>(fixedRooms);
        for (BookingItem item : items) {
            relevantRooms.addAll(availablePerType.getOrDefault(item.getRoomTypeId(), List.of()));
        }

        Set<AssignmentTarget> targets = new LinkedHashSet<>();
        for (Room room : relevantRooms) {
            String zoneId = zoneId(room);
            if (zoneId != null) targets.add(new AssignmentTarget(zoneId, null));
            if (room.getFloor() != null) targets.add(new AssignmentTarget(zoneId, room.getFloor()));
        }

        Map<String, Room> bestPlan = greedyAssign(items, availablePerType, fixedRooms, null);
        PlanScore bestScore = evaluatePlan(booking, bestPlan, fixedRooms);
        for (AssignmentTarget target : targets) {
            Map<String, Room> plan = greedyAssign(items, availablePerType, fixedRooms, target);
            PlanScore score = evaluatePlan(booking, plan, fixedRooms);
            if (PLAN_ORDER.compare(score, bestScore) > 0) {
                bestPlan = plan;
                bestScore = score;
            }
        }
        return bestPlan;
    }

    private Map<String, Room> greedyAssign(
            List<BookingItem> items,
            Map<String, List<Room>> availablePerType,
            List<Room> fixedRooms,
            AssignmentTarget target
    ) {
        Map<String, Room> picked = new LinkedHashMap<>();
        Set<String> usedRoomIds = new HashSet<>();
        List<Room> peers = new ArrayList<>(fixedRooms);

        List<BookingItem> orderedItems = new ArrayList<>(items);
        orderedItems.sort(Comparator.comparingInt(
                i -> availablePerType.getOrDefault(i.getRoomTypeId(), List.of()).size()
        ));

        for (BookingItem item : orderedItems) {
            var remaining = availablePerType.getOrDefault(item.getRoomTypeId(), List.of()).stream()
                    .filter(room -> !usedRoomIds.contains(room.getId()));
            var choice = target == null
                    ? remaining.findFirst()
                    : remaining.min(Comparator
                            .comparing((Room room) -> !Objects.equals(zoneId(room), target.zoneId()))
                            .thenComparingInt(room -> floorDistance(room, target.floor()))
                            .thenComparingInt(room -> target.floor() == null ? 0 : minDistanceToGroup(room, peers)));
            choice.ifPresent(room -> {
                picked.put(item.getId(), room);
                usedRoomIds.add(room.getId());
                peers.add(room);
            });
        }

        return picked;
    }

    private int floorDistance(Room room, Integer preferredFloor) {
        if (preferredFloor == null) return 0;
        return room.getFloor() == null ? Integer.MAX_VALUE : Math.abs(room.getFloor() - preferredFloor);
    }

    private PlanScore evaluatePlan(Booking booking, Map<String, Room> plan, List<Room> fixedRooms) {
        double preferencesScore = plan.values().stream().mapToInt(room -> scoreSingleRoom(room, booking)).sum();
        int sameZonePairs = 0;
        List<Room> rooms = new ArrayList<>(fixedRooms);
        rooms.addAll(plan.values());

        double sameFloorBonus = booking.isPreferAdjacentRooms() ? 120.0 : 25.0;
        double adjacentRoomBonus = booking.isPreferAdjacentRooms() ? 80.0 : 15.0;
        double distancePenaltyWeight = booking.isPreferAdjacentRooms() ? 8.0 : 1.0;

        for (int i = 0; i < rooms.size(); i++) {
            for (int j = i + 1; j < rooms.size(); j++) {
                Room a = rooms.get(i);
                Room b = rooms.get(j);
                if (zoneId(a) != null && Objects.equals(zoneId(a), zoneId(b))) {
                    sameZonePairs++;
                }
                if (isSameFloor(a, b)) {
                    preferencesScore += sameFloorBonus;
                    int dist = Math.abs(extractRoomOrdinal(a) - extractRoomOrdinal(b));
                    if (dist == 1) {
                        preferencesScore += adjacentRoomBonus;
                    } else if (dist <= 3) {
                        preferencesScore += adjacentRoomBonus * 0.5;
                    }
                    preferencesScore -= Math.min(dist, 20) * distancePenaltyWeight;
                } else if (a.getFloor() != null && b.getFloor() != null
                        && Objects.equals(zoneId(a), zoneId(b))) {
                    int floorDiff = Math.abs(a.getFloor() - b.getFloor());
                    preferencesScore -= floorDiff * (booking.isPreferAdjacentRooms() ? 25.0 : 5.0);
                }
            }
        }
        return new PlanScore(plan.size(), sameZonePairs, preferencesScore);
    }

    public int scoreSingleRoom(Room room, Booking booking) {
        int score = 100;
        FloorPreference floorPref = booking.getFloorPreference() != null
                ? booking.getFloorPreference()
                : FloorPreference.ANY;

        Integer floor = room.getFloor();
        if (floor != null && floorPref == FloorPreference.HIGH) {
            score += floor * 20;
        } else if (floor != null && floorPref == FloorPreference.LOW) {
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
            Room picked,
            List<Room> pool,
            List<Room> allAssigned
    ) {
        List<String> reasons = new ArrayList<>();
        reasons.add("Trống sạch & không trùng lịch");

        FloorPreference floorPref = booking.getFloorPreference() != null
                ? booking.getFloorPreference()
                : FloorPreference.ANY;

        if (picked.getFloor() != null && floorPref == FloorPreference.HIGH) {
            int maxFloor = pool.stream().map(Room::getFloor).filter(Objects::nonNull).max(Integer::compareTo).orElse(picked.getFloor());
            if (Objects.equals(picked.getFloor(), maxFloor)) {
                reasons.add("Khớp ưu tiên tầng cao (Tầng " + picked.getFloor() + ")");
            } else {
                reasons.add("Tầng cao nhất còn trống (Tầng " + picked.getFloor() + ")");
            }
        } else if (picked.getFloor() != null && floorPref == FloorPreference.LOW) {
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
            List<Room> peers = allAssigned.stream()
                    .filter(peer -> !Objects.equals(peer.getId(), picked.getId()))
                    .toList();
            if (zoneId(picked) != null && peers.stream().anyMatch(peer -> Objects.equals(zoneId(peer), zoneId(picked)))) {
                reasons.add("Cùng phân khu " + picked.getResortZone().getName() + " với chỗ ở khác trong đơn");
            }
            List<Room> sameFloorPeers = peers.stream()
                    .filter(peer -> isSameFloor(peer, picked))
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

    private boolean isSameFloor(Room first, Room second) {
        return first.getFloor() != null
                && first.getFloor().equals(second.getFloor())
                && Objects.equals(zoneId(first), zoneId(second));
    }

    private String zoneId(Room room) {
        return room.getResortZone() == null ? null : room.getResortZone().getId();
    }

    private int minDistanceToGroup(Room candidate, List<Room> group) {
        int candNum = extractRoomOrdinal(candidate);
        return group.stream()
                .filter(room -> isSameFloor(candidate, room))
                .mapToInt(r -> Math.abs(extractRoomOrdinal(r) - candNum))
                .min()
                .orElse(Integer.MAX_VALUE);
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
