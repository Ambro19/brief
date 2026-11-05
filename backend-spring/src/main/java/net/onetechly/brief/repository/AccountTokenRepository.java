package net.onetechly.brief.repository;

import net.onetechly.brief.entity.AccountToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

/** Data access for one-time links (2.4). The two finders are derived queries; {@link #claim} is written out (2.7). */
public interface AccountTokenRepository extends JpaRepository<AccountToken, Integer> {

    /** The link with this hash. The look-up uses the unique index on token_hash. */
    Optional<AccountToken> findByTokenHash(String tokenHash);

    /** Every link of one account for one purpose, used or not. Uses the index (account_id, purpose). */
    List<AccountToken> findByAccountIdAndPurpose(Integer accountId, String purpose);

    /**
     * Uses a link up in one statement that checks and changes the row together (2.7), as
     * InvitationRepository.claim does for invitations since the review of 2.5.0. Returns 1 if
     * this call used it, 0 if it was used a moment earlier or has expired. Two clicks on the same
     * password link at the same instant can no longer both set a password.
     */
    @Modifying
    @Query("update AccountToken t set t.usedAt = :now where t.tokenId = :id and t.usedAt is null and t.expiresAt > :now")
    int claim(@Param("id") Integer tokenId, @Param("now") Long now);

    /**
     * 2.9: forgets the address held by links that have expired (the links of a change of address,
     * after 24 hours), as the Privacy notice promises. The row itself stays:
     * secondsSinceLastIssue still needs its date.
     */
    @Transactional
    @Modifying
    @Query("update AccountToken t set t.address = null where t.expiresAt < :now and t.address is not null")
    int forgetExpiredAddresses(@Param("now") Long now);

    /**
     * 2.9: retires the unused links of one purpose for one account, at once (they count as used).
     * The rows stay, so the one-mail-a-minute rule still sees when they were made.
     */
    @Transactional
    @Modifying
    @Query("update AccountToken t set t.usedAt = :now where t.accountId = :id and t.purpose = :purpose and t.usedAt is null")
    int retire(@Param("id") Integer accountId, @Param("purpose") String purpose, @Param("now") Long now);

    /** 2.9: forgets the address in every link of one account (a change of address cancelled or stopped). */
    @Transactional
    @Modifying
    @Query("update AccountToken t set t.address = null where t.accountId = :id and t.address is not null")
    int forgetAddresses(@Param("id") Integer accountId);
}
