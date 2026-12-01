package com.michael.commerce.entity;

@Entity
@Table(name = "tblwallet")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Wallet {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "wallet_id")
    private Long walletId;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, unique = true)
    private User user;

    @Setter(AccessLevel.NONE)
    @Column(nullable = false, precision = 14, scale = 2)
    private BigDecimal balance;

    @Version
    private Long version;

    public void credit(BigDecimal amount) {
        balance = balance.add(amount);
    }

    public void debit(BigDecimal amount) {
        if (balance.compareTo(amount) < 0) {
            throw new InsufficientFundsException("Insufficient wallet balance");
        }
        balance = balance.subtract(amount);
    }
}