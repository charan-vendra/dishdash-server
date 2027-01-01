package in.dishdash.identity.staff;

import in.dishdash.common.jpa.BaseEntity;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import java.util.HashSet;
import java.util.Set;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(schema = "identity", name = "roles")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Role extends BaseEntity {
    public static final String SUPER_ADMIN = "SUPER_ADMIN";

    private String key;
    private String name;
    private String description;

    @Column(name = "is_system")
    private boolean system;

    @ElementCollection
    @CollectionTable(schema = "identity", name = "role_permissions", joinColumns = @JoinColumn(name = "role_id"))
    @Column(name = "permission_key")
    private Set<String> permissions = new HashSet<>();

    public Role(String key, String name) {
        this.key = key;
        this.name = name;
    }
}
