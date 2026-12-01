package com.michael.commerce.repository;

public interface WalletTransactionRepository extends JpaRepository<WalletTransaction, Long> {

    Optional<WalletTransaction> findByIdempotencyKey(String idempotencyKey);

    Page<WalletTransaction> findByWallet_WalletId(Long walletId, Pageable pageable);
}