package com.hotelhub.billing.repository;

import com.hotelhub.billing.domain.GuestWallet;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface GuestWalletRepository extends JpaRepository<GuestWallet, String> {

    Optional<GuestWallet> findByGuestIdAndDeletedFalse(String guestId);

    Optional<GuestWallet> findByUserIdAndDeletedFalse(String userId);
}
