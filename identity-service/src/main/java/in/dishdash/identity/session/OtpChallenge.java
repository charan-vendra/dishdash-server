package in.dishdash.identity.session;

import in.dishdash.common.auth.UserType;
import in.dishdash.common.jpa.BaseEntity;
import in.dishdash.common.time.Times;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(schema = "identity", name = "otp_challenges")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OtpChallenge extends BaseEntity {
    private String phone;

    @Enumerated(EnumType.STRING)
    private UserType userType;

    private String codeHash;
    private Instant expiresAt;
    private int attempts;
    private Instant consumedAt;
    private Instant createdAt = Times.now();

    public OtpChallenge(String phone, UserType userType, String codeHash, Instant expiresAt) {
        this.phone = phone;
        this.userType = userType;
        this.codeHash = codeHash;
        this.expiresAt = expiresAt;
    }
}
