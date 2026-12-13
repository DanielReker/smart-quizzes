package io.github.danielreker.smartquizzes.dao.entities.auth;

import io.github.danielreker.smartquizzes.dao.entities.BaseEntity;
import io.github.danielreker.smartquizzes.model.auth.UserRole;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(
        name = "users", // "user" is a PostgreSQL keyword, so "users"
        indexes = @Index(name = "idx_users_login", columnList = "login", unique = true)
)
@EntityListeners(AuditingEntityListener.class)
public class UserEntity extends BaseEntity {

    @CreatedDate
    @Column(name = "created_date", columnDefinition = "timestamptz", nullable = false)
    private Instant createdDate;

    @ElementCollection
    @Enumerated(EnumType.STRING)
    @Column(name = "role", columnDefinition = "varchar(255)")
    @CollectionTable(name = "user_role", joinColumns = @JoinColumn(name = "user_id"))
    private List<UserRole> roles = new ArrayList<>();

    @Embedded
    private FullName fullName;

    @Column(name = "login", columnDefinition = "varchar(255)", unique = true)
    private String login;

    @Column(name = "password_hash", columnDefinition = "varchar(255)")
    private String passwordHash;

}
