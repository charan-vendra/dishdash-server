package in.dishdash.common.jpa;

import in.dishdash.common.Ids;
import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Transient;
import java.util.UUID;
import lombok.Getter;
import org.springframework.data.domain.Persistable;

/** The id is known before the row is saved, so Spring Data is told explicitly what is new (no SELECT before INSERT). */
@MappedSuperclass
@Getter
public abstract class BaseEntity implements Persistable<UUID> {
    @Id
    private UUID id = Ids.next();

    @Transient
    private boolean isNew = true;

    protected void useId(UUID id) {
        this.id = id;
    }

    @PostLoad
    @PostPersist
    void saved() {
        isNew = false;
    }

    @Override
    public boolean equals(Object o) {
        return this == o || (o instanceof BaseEntity b && getClass() == b.getClass() && id.equals(b.id));
    }

    @Override
    public int hashCode() {
        return id.hashCode();
    }
}
