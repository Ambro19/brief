package net.onetechly.brief.service;

import net.onetechly.brief.entity.AccountToken;
import net.onetechly.brief.repository.AccountTokenRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.function.LongSupplier;

/**
 * Makes and checks the secrets of emailed links (2.4).
 *
 * A link such as https://briefmessage.net/?reset=Zx3...Qk carries 32 random bytes written as
 * 43 letters and digits. Whoever holds the link holds the right it gives, so it is treated like
 * a password:
 *
 *   - it is made by SecureRandom, the generator meant for secrets;
 *   - only its SHA-256 hash is stored. A plain hash is enough here, where a password needs a
 *     slow one (PBKDF2): a password is short and guessable, 32 random bytes are not;
 *   - it works once, and only for a limited time;
 *   - making a new link for the same purpose removes the older ones.
 */
@Service
public class AccountTokens {

    /** A confirmation link is good for a day: mail is not always read at once. */
    public static final long VERIFY_SECONDS = 24 * 60 * 60;
    /** A password link is good for an hour: it is asked for by someone who is waiting for it. */
    public static final long RESET_SECONDS = 60 * 60;

    private static final int SECRET_BYTES = 32;
    private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();

    private final AccountTokenRepository tokens;
    private final LongSupplier clockSeconds;
    private final SecureRandom random = new SecureRandom();

    /** The constructor Spring uses. */
    @Autowired
    public AccountTokens(AccountTokenRepository tokens) {
        this(tokens, () -> System.currentTimeMillis() / 1000);
    }

    /** The clock is injectable so tests can move time forward without sleeping. */
    public AccountTokens(AccountTokenRepository tokens, LongSupplier clockSeconds) {
        this.tokens = tokens;
        this.clockSeconds = clockSeconds;
    }

    /**
     * Makes a new link secret for this account and purpose, and removes the earlier ones for
     * the same purpose, so that only the newest mail in the inbox works.
     *
     * @return the secret to put into the link. It is not stored and cannot be read back.
     */
    public String issue(int accountId, String purpose) {
        return issue(accountId, purpose, null);
    }

    /** 2.9: as above, for a link about one address (the two steps of a change of address). */
    public String issue(int accountId, String purpose, String address) {
        long now = clockSeconds.getAsLong();
        List<AccountToken> earlier = tokens.findByAccountIdAndPurpose(accountId, purpose);
        if (!earlier.isEmpty()) {
            tokens.deleteAll(earlier);
        }
        byte[] secret = new byte[SECRET_BYTES];
        random.nextBytes(secret);
        String text = ENCODER.encodeToString(secret);
        long lifetime = AccountToken.RESET.equals(purpose) ? RESET_SECONDS : VERIFY_SECONDS;
        AccountToken token = new AccountToken(accountId, purpose, hash(text), now, now + lifetime);
        token.setAddress(address);
        tokens.save(token);
        return text;
    }

    /**
     * Looks a link up without using it: the link of this purpose that the secret belongs to,
     * if it is still good. Otherwise empty, without saying why: unknown, of the other purpose,
     * used before and too old all look the same from outside.
     */
    public Optional<AccountToken> find(String secret, String purpose) {
        if (secret == null || secret.isBlank()) {
            return Optional.empty();
        }
        Optional<AccountToken> found = tokens.findByTokenHash(hash(secret.trim()));
        if (found.isEmpty() || !found.get().getPurpose().equals(purpose)
                || !found.get().isUsableAt(clockSeconds.getAsLong())) {
            return Optional.empty();
        }
        return found;
    }

    /**
     * Uses a link: as find, and marks the link used, so that it does not work a second time.
     *
     * Until 2.7 this set used_at on the object and saved it: "read, check, write", the pattern the
     * review of 2.5.0 found unsafe for invitations when two requests arrive together. Now the
     * database decides in one UPDATE (AccountTokenRepository.claim); the loser gets nothing.
     */
    public Optional<AccountToken> redeem(String secret, String purpose) {
        Optional<AccountToken> found = find(secret, purpose);
        if (found.isEmpty() || tokens.claim(found.get().getTokenId(), clockSeconds.getAsLong()) != 1) {
            return Optional.empty();
        }
        return found;
    }

    /**
     * How many seconds ago the newest link of this purpose was made for this account, or -1 if
     * there is none. Used to avoid sending mail after mail to one address.
     */
    public long secondsSinceLastIssue(int accountId, String purpose) {
        long newest = -1;
        for (AccountToken token : tokens.findByAccountIdAndPurpose(accountId, purpose)) {
            newest = Math.max(newest, token.getCreatedAt());
        }
        return newest < 0 ? -1 : Math.max(0, clockSeconds.getAsLong() - newest);
    }

    /**
     * 2.9: retires every unused link of these purposes for this account. After a new password or a
     * new address, a link mailed before (a password link to an old inbox, say) must not work any
     * more (independent review of 2.9.0).
     */
    public void retire(int accountId, String... purposes) {
        long now = clockSeconds.getAsLong();
        for (String purpose : purposes) {
            tokens.retire(accountId, purpose, now);
        }
    }

    /**
     * 2.9: forgets the address in every link of this account: a change of address was cancelled,
     * or stopped by a new password. Its links then confirm nothing (they need the pending address).
     */
    public void forgetAddresses(int accountId) {
        tokens.forgetAddresses(accountId);
    }

    /** 2.9: forgets the address held by links that have expired (Privacy notice). */
    public void forgetExpiredAddresses() {
        tokens.forgetExpiredAddresses(clockSeconds.getAsLong());
    }

    /** True while a link of this purpose made for this account can still be used. */
    public boolean hasUsable(int accountId, String purpose) {
        long now = clockSeconds.getAsLong();
        for (AccountToken token : tokens.findByAccountIdAndPurpose(accountId, purpose)) {
            if (token.isUsableAt(now)) {
                return true;
            }
        }
        return false;
    }

    /** SHA-256 of the secret, as 64 hexadecimal characters. */
    static String hash(String secret) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(secret.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available on this JVM", e);
        }
    }
}
