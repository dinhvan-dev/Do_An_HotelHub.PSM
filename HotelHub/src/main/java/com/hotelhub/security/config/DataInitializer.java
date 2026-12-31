package com.hotelhub.security.config;

import com.hotelhub.property.domain.ResortZone;
import com.hotelhub.property.domain.Room;
import com.hotelhub.property.domain.RoomCategory;
import com.hotelhub.property.domain.RoomStatus;
import com.hotelhub.property.domain.RoomType;
import com.hotelhub.property.domain.RoomViewType;
import com.hotelhub.property.repository.ResortZoneRepository;
import com.hotelhub.property.repository.RoomCategoryRepository;
import com.hotelhub.property.repository.RoomRepository;
import com.hotelhub.property.repository.RoomTypeRepository;
import com.hotelhub.security.domain.Role;
import com.hotelhub.security.domain.User;
import com.hotelhub.security.domain.UserStatus;
import com.hotelhub.security.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Khởi tạo dữ liệu ban đầu cho hệ thống khi ứng dụng khởi động:
 * 1. Tài khoản Admin mặc định từ cấu hình application.yaml (nếu chưa tồn tại).
 * 2. Danh mục 4 Hạng phòng, 4 Loại phòng và 16 Phòng vật lý mẫu khi CSDL trắng (idempotent).
 */
@Slf4j
@Order(2)
@Component
@RequiredArgsConstructor
public class DataInitializer implements CommandLineRunner {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final RoomCategoryRepository roomCategoryRepository;
    private final RoomTypeRepository roomTypeRepository;
    private final RoomRepository roomRepository;
    private final ResortZoneRepository resortZoneRepository;

    @Value("${app.admin.username:admin}")
    private String adminUsername;

    @Value("${app.admin.password:admin123@}")
    private String adminPassword;

    @Value("${app.admin.email:admin@hotelhub.com}")
    private String adminEmail;

    @Override
    @Transactional
    public void run(String... args) {
        initDefaultAdmin();
        initDefaultPropertyCatalog();
    }

    /**
     * Khởi tạo tài khoản Quản trị viên (Admin) mặc định
     */
    private void initDefaultAdmin() {
        // 1. Kiểm tra xem tài khoản Admin đã tồn tại trong Database chưa
        if (!userRepository.existsByUsername(adminUsername)) {
            log.info(">>> Chưa tìm thấy tài khoản Admin trong CSDL. Bắt đầu khởi tạo tài khoản mặc định...");

            // 2. Tạo đối tượng User với quyền ADMIN và MANAGER
            User admin = new User();
            admin.setUsername(adminUsername);
            admin.setPassword(passwordEncoder.encode(adminPassword)); // Băm mật khẩu bằng BCrypt
            admin.setEmail(adminEmail);
            admin.setFullName("Quản trị viên hệ thống");
            admin.setPhoneNumber("0900000000");
            admin.setStatus(UserStatus.ACTIVE);
            admin.setRoles(Set.of(Role.ADMIN, Role.MANAGER));

            // 3. Lưu vào Database (bảng users và bảng user_roles)
            userRepository.save(admin);

            log.info(">>> Khởi tạo thành công tài khoản Admin mặc định: [{}] với email: [{}]", adminUsername, adminEmail);
        } else {
            log.info(">>> Tài khoản Admin [{}] đã tồn tại trong CSDL. Bỏ qua khởi tạo.", adminUsername);
        }
    }

    /**
     * Khởi tạo danh mục mẫu gồm 4 Hạng phòng, 4 Loại phòng và 16 Phòng vật lý khi CSDL chưa có dữ liệu phòng.
     * Đảm bảo hệ thống demo/triển khai mới luôn có sẵn UUID thật cho trang chủ & đặt phòng.
     */
    private void initDefaultPropertyCatalog() {
        if (roomCategoryRepository.countByDeletedFalse() > 0 || roomTypeRepository.countByDeletedFalse() > 0) {
            log.info(">>> Danh mục Hạng phòng/Loại phòng đã tồn tại trong CSDL. Bỏ qua khởi tạo dữ liệu mẫu.");
            return;
        }

        log.info(">>> Chưa có dữ liệu phòng trong CSDL. Bắt đầu khởi tạo 4 Hạng phòng, 4 Loại phòng và 16 Phòng mẫu...");

        String imgStd = "https://images.unsplash.com/photo-1590490360182-c33d57733427?auto=format&fit=crop&w=900&q=80";
        String imgSup = "https://images.unsplash.com/photo-1566665797739-1674de7a421a?auto=format&fit=crop&w=900&q=80";
        String imgDlx = "https://images.unsplash.com/photo-1582719478250-c89cae4dc85b?auto=format&fit=crop&w=900&q=80";
        String imgSut = "https://images.unsplash.com/photo-1618773928121-c32242e63f39?auto=format&fit=crop&w=900&q=80";

        RoomCategory catStd = roomCategoryRepository.save(createCategory(
                "STD", "Standard",
                "Hạng phòng tiêu chuẩn ấm cúng, đầy đủ tiện nghi thiết yếu cho kỳ nghỉ gọn nhẹ.",
                1, imgStd
        ));

        RoomCategory catSup = roomCategoryRepository.save(createCategory(
                "SUP", "Superior",
                "Hạng phòng nâng cấp với diện tích rộng rãi, tầm nhìn vườn xanh và phố biển thoáng đãng.",
                2, imgSup
        ));

        RoomCategory catDlx = roomCategoryRepository.save(createCategory(
                "DLX", "Deluxe",
                "Hạng phòng cao cấp sở hữu ban công riêng hướng biển cùng bồn tắm nằm thư giãn.",
                3, imgDlx
        ));

        RoomCategory catSut = roomCategoryRepository.save(createCategory(
                "SUT", "Suite",
                "Hạng phòng thượng lưu với không gian tiếp khách riêng biệt và đặc quyền phục vụ 24/7.",
                4, imgSut
        ));

        RoomType rtStd = roomTypeRepository.save(createRoomType(
                "RT_STD", "Standard Nature Room",
                "Phòng tiêu chuẩn ấm cúng giữa khu vườn nhiệt đới xanh mát, đầy đủ tiện nghi thiết yếu cho kỳ nghỉ thư thái.",
                catStd, "1 Giường Queen", RoomViewType.GARDEN, new BigDecimal("500000"),
                2, 1, 1, 26.0, imgStd,
                List.of("Wi-Fi tốc độ cao", "Điều hòa 2 chiều", "Smart TV 4K", "Bình nước nóng"),
                new BigDecimal("50000"), new BigDecimal("80000")
        ));

        RoomType rtSup = roomTypeRepository.save(createRoomType(
                "RT_SUP", "Superior Garden & City View",
                "Phòng cao cấp hướng tầm nhìn vườn sinh thái và phố biển thoáng đãng, giường King size êm ái cùng minibar miễn phí.",
                catSup, "1 Giường King hoặc 2 Giường Twin", RoomViewType.CITY, new BigDecimal("850000"),
                2, 1, 1, 34.0, imgSup,
                List.of("View vườn & biển", "Giường King Size", "Minibar miễn phí nước", "Bồn tắm đứng"),
                new BigDecimal("70000"), new BigDecimal("100000")
        ));

        RoomType rtDlx = roomTypeRepository.save(createRoomType(
                "RT_DLX", "Deluxe Ocean View Balcony",
                "Không gian nghỉ dưỡng sang trọng có ban công riêng nhìn thẳng ra biển, bồn tắm nằm cao cấp và bữa sáng buffet.",
                catDlx, "1 Giường King hướng biển", RoomViewType.OCEAN, new BigDecimal("1500000"),
                3, 1, 2, 48.0, imgDlx,
                List.of("Ban công hướng biển", "Bồn tắm nằm cao cấp", "Bữa sáng buffet", "Smart TV 4K"),
                new BigDecimal("100000"), new BigDecimal("150000")
        ));

        RoomType rtSut = roomTypeRepository.save(createRoomType(
                "RT_SUT", "Executive Presidential Ocean Suite",
                "Căn hộ Suite hoàng gia đẳng cấp thượng lưu với phòng khách riêng biệt, quầy bar cá nhân và đặc quyền phục vụ 24/7.",
                catSut, "1 Giường Super King + Phòng khách riêng", RoomViewType.OCEAN, new BigDecimal("2800000"),
                4, 2, 2, 88.0, imgSut,
                List.of("Phòng khách riêng", "Quầy bar mini", "Check-in tại phòng", "Dịch vụ quản gia 24/7"),
                new BigDecimal("150000"), new BigDecimal("200000")
        ));

        List<Room> seedRooms = new ArrayList<>();
        addFloorRooms(seedRooms, rtStd, 1, "Phòng Standard tầng 1 hướng vườn");
        addFloorRooms(seedRooms, rtSup, 2, "Phòng Superior tầng 2 thoáng mát");
        addFloorRooms(seedRooms, rtDlx, 3, "Phòng Deluxe tầng 3 ban công hướng biển");
        addFloorRooms(seedRooms, rtSut, 4, "Phòng Suite tầng 4 toàn cảnh đại dương");

        if (!seedRooms.isEmpty()) {
            roomRepository.saveAll(seedRooms);
        }

        log.info(">>> Đã khởi tạo thành công 4 Hạng phòng, 4 Loại phòng và {} Phòng vật lý mẫu.", seedRooms.size());
    }

    private RoomCategory createCategory(
            String code, String name, String description, int tierLevel, String coverImageUrl) {
        RoomCategory category = new RoomCategory();
        category.setCode(code);
        category.setName(name);
        category.setDescription(description);
        category.setTierLevel(tierLevel);
        category.setCoverImageUrl(coverImageUrl);
        category.setActive(true);
        return category;
    }

    private RoomType createRoomType(
            String code, String name, String description, RoomCategory category,
            String bedConfiguration, RoomViewType viewType, BigDecimal basePrice,
            int maxOccupancy, int extraAdultsAllowed, int extraChildrenAllowed,
            double sizeM2, String coverImageUrl, List<String> amenities,
            BigDecimal earlyCheckinHourlyFee, BigDecimal lateCheckoutHourlyFee) {
        RoomType roomType = new RoomType();
        roomType.setCode(code);
        roomType.setName(name);
        roomType.setDescription(description);
        roomType.setRoomCategory(category);
        roomType.setBedConfiguration(bedConfiguration);
        roomType.setViewType(viewType);
        roomType.setBasePrice(basePrice);
        roomType.setMaxOccupancy(maxOccupancy);
        roomType.setExtraAdultsAllowed(extraAdultsAllowed);
        roomType.setExtraChildrenAllowed(extraChildrenAllowed);
        roomType.setSizeM2(sizeM2);
        roomType.setCoverImageUrl(coverImageUrl);
        roomType.setActive(true);
        roomType.setAmenities(new LinkedHashSet<>(amenities));
        roomType.setGalleryImages(new ArrayList<>(List.of(coverImageUrl)));
        roomType.setEarlyCheckinHourlyFee(earlyCheckinHourlyFee);
        roomType.setLateCheckoutHourlyFee(lateCheckoutHourlyFee);
        return roomType;
    }

    private void addFloorRooms(List<Room> target, RoomType roomType, int floor, String note) {
        ResortZone mainBuilding = resortZoneRepository.getReferenceById(ResortZone.MAIN_BUILDING_ID);
        for (int index = 1; index <= 4; index++) {
            String roomNumber = String.format("%d0%d", floor, index);
            if (!roomRepository.existsByRoomNumberIgnoreCaseAndDeletedFalse(roomNumber)) {
                Room room = new Room();
                room.setRoomNumber(roomNumber);
                room.setFloor(floor);
                room.setResortZone(mainBuilding);
                room.setRoomType(roomType);
                room.setStatus(RoomStatus.VACANT_CLEAN);
                room.setNote(note);
                room.setActive(true);
                target.add(room);
            }
        }
    }
}
