package com.hotelhub.property.service;

import com.hotelhub.booking.domain.Booking;
import com.hotelhub.booking.domain.BookingItem;
import com.hotelhub.booking.domain.BookingStatus;
import com.hotelhub.common.domain.BaseEntity;
import com.hotelhub.common.exception.BusinessException;
import com.hotelhub.guest.domain.Guest;
import com.hotelhub.guest.domain.IdType;
import com.hotelhub.property.domain.RoomType;
import com.hotelhub.property.service.RoomExperienceService.ReviewInput;
import jakarta.persistence.EntityManager;
import jakarta.validation.Validation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;

@DataJpaTest(showSql = false)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(RoomExperienceService.class)
class RoomExperienceIntegrationTest {
    @Autowired EntityManager em;
    @Autowired RoomExperienceService service;
    private final String user = UUID.randomUUID().toString();
    private final String other = UUID.randomUUID().toString();
    private String id;

    private <T extends BaseEntity> T persist(T row) {
        row.setCreatedAt(Instant.now());
        em.persist(row);
        return row;
    }

    @BeforeEach void setUp() {
        id = persist(RoomType.builder().name("Garden").code(user).maxOccupancy(2)
                .basePrice(BigDecimal.TEN).build()).getId();
    }

    private void stay(String owner, BookingStatus status) {
        var guest = persist(Guest.builder().userId(owner).fullName("Guest").phoneNumber("0123456789")
                .idType(IdType.PASSPORT).idNumber(owner).build());
        var booking = persist(Booking.builder().bookingCode(owner.substring(0, 16)).guestId(guest.getId())
                .checkInDate(LocalDate.now().minusDays(2)).checkOutDate(LocalDate.now().minusDays(1))
                .status(status).build());
        persist(BookingItem.builder().booking(booking).roomTypeId(id).build());
    }

    @Test void favoritesArePrivateAndIndependentFromReviews() {
        service.favorite(user, id, true);
        service.favorite(user, id, true);
        assertThat(service.mine(user).favorites()).containsExactly(id);
        assertThat(service.mine(other).favorites()).isEmpty();
        assertThat(service.list(id, 0).items()).isEmpty();
        service.favorite(user, id, false);
        assertThat(service.mine(user).favorites()).isEmpty();
    }

    @Test void onlyCompletedStaysForThisUserAndTypeQualify() {
        stay(user, BookingStatus.CHECKED_IN);
        stay(other, BookingStatus.CHECKED_OUT);
        assertThat(service.mine(user).stays()).isEmpty();
        assertThatThrownBy(() -> service.review(user, id, new ReviewInput(5, "Nice")))
                .isInstanceOf(BusinessException.class);
    }

    @Test void editDoesNotInflateRatingAndDeleteIsScopedToOwner() {
        stay(user, BookingStatus.CHECKED_OUT);
        stay(other, BookingStatus.CHECKED_OUT);
        service.review(user, id, new ReviewInput(1, "First"));
        service.review(user, id, new ReviewInput(4, " Updated "));
        service.review(other, id, new ReviewInput(5, "Great"));
        em.flush();
        em.clear();
        assertThat(service.mine(user).reviews()).singleElement().satisfies(r -> assertThat(r.feedback()).isEqualTo("Updated"));
        assertThat(service.ratings()).filteredOn(s -> id.equals(s.getRoomTypeId())).singleElement()
                .satisfies(s -> {
                    assertThat(s.getReviewCount()).isEqualTo(2);
                    assertThat(s.getAverageRating()).isEqualTo(4.5);
                });
        service.removeReview(user, id);
        assertThat(service.list(id, 0).items()).singleElement().satisfies(r -> assertThat(r.feedback()).isEqualTo("Great"));
    }

    @Test void validatesStarsAndText() {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();
            for (var invalid : new ReviewInput[]{new ReviewInput(0, "Bad"), new ReviewInput(6, "Bad"),
                    new ReviewInput(4, " "), new ReviewInput(4, "x".repeat(1001))}) {
                assertThat(validator.validate(invalid)).isNotEmpty();
            }
        }
    }
}
