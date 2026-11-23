package com.hotelhub.guest.domain;

import com.hotelhub.common.domain.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(
        name = "guests",
        indexes = {
                @Index(name = "idx_guests_phone", columnList = "phone_number"),
                @Index(name = "idx_guests_email", columnList = "email"),
                @Index(name = "idx_guests_id_lookup", columnList = "id_type, id_number"),
                @Index(name = "idx_guests_user_id", columnList = "user_id")
        }
)
public class Guest extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id")
    private String guestId;

    public String getId() {
        return this.guestId;
    }

    public void setId(String id) {
        this.guestId = id;
    }

    @Column(name = "user_id", unique = true, length = 36)
    private String userId; // Liên kết với tài khoản User (ROLE_GUEST) khi khách tự đặt phòng trực tuyến

    @Column(name = "full_name", nullable = false, length = 100)
    private String fullName;

    @Column(name = "phone_number", nullable = false, length = 20)
    private String phoneNumber;

    @Column(name = "email", length = 100)
    private String email;

    @Enumerated(EnumType.STRING)
    @Column(name = "gender", length = 10)
    private Gender gender;

    @Enumerated(EnumType.STRING)
    @Column(name = "id_type", nullable = false, length = 30)
    private IdType idType;

    @Column(name = "id_number", nullable = false, length = 50)
    private String idNumber;

    @Column(name = "id_issue_date")
    private LocalDate idIssueDate;

    @Column(name = "date_of_birth")
    private LocalDate dateOfBirth;

    @Column(name = "nationality", length = 50)
    @Builder.Default
    private String nationality = "Vietnamese";

    @Column(name = "address", length = 255)
    private String address;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    @Builder.Default
    private GuestStatus status = GuestStatus.ACTIVE;

    @Column(name = "is_vip", nullable = false)
    @Builder.Default
    private boolean vip = false;

    // Ghi chú đặc biệt về khách (dị ứng, phòng tầng cao, thói quen...)
    @Column(name = "preferences", columnDefinition = "TEXT")
    private String preferences;

    // Bắt buộc nhập nếu status = BLACKLISTED
    @Column(name = "blacklist_reason", columnDefinition = "TEXT")
    private String blacklistReason;

    // Tích lũy số đêm đã ở tại khách sạn
    @Column(name = "total_stays")
    @Builder.Default
    private Integer totalStays = 0;
}