package com.hotelhub.billing.repository;

import com.hotelhub.billing.domain.WalletTransaction;
import com.hotelhub.billing.enums.WalletTransactionStatus;
import com.hotelhub.billing.enums.WalletTransactionType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

@Repository
public interface WalletTransactionRepository extends JpaRepository<WalletTransaction, String> {

    Optional<WalletTransaction> findByTransactionCodeAndDeletedFalse(String transactionCode);

    Page<WalletTransaction> findByWalletIdAndDeletedFalseOrderByCreatedAtDesc(String walletId, Pageable pageable);

    List<WalletTransaction> findTop10ByWalletIdAndDeletedFalseOrderByCreatedAtDesc(String walletId);

    @Query("""
        SELECT COALESCE(SUM(t.amount), 0)
        FROM WalletTransaction t
        WHERE t.walletId = :walletId
          AND t.type = :type
          AND t.status = com.hotelhub.billing.enums.WalletTransactionStatus.COMPLETED
          AND t.deleted = false
    """)
    BigDecimal sumCompletedAmountByWalletIdAndType(
            @Param("walletId") String walletId,
            @Param("type") WalletTransactionType type
    );

    boolean existsByReferenceCodeAndTypeAndStatusAndDeletedFalse(
            String referenceCode,
            WalletTransactionType type,
            WalletTransactionStatus status
    );
}
