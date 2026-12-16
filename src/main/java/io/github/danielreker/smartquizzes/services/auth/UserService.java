package io.github.danielreker.smartquizzes.services.auth;

import io.github.danielreker.smartquizzes.dao.entities.auth.UserEntity;
import io.github.danielreker.smartquizzes.dao.repositories.auth.UserRepository;
import io.github.danielreker.smartquizzes.mappers.UserMapper;
import io.github.danielreker.smartquizzes.model.auth.AuthenticatedUser;
import io.github.danielreker.smartquizzes.model.exceptions.InvalidPasswordException;
import io.github.danielreker.smartquizzes.web.dtos.auth.ChangeCredentialsRequest;
import io.github.danielreker.smartquizzes.web.dtos.auth.LoginRequest;
import io.github.danielreker.smartquizzes.web.dtos.auth.SessionResponse;
import io.github.danielreker.smartquizzes.web.dtos.auth.UserResponse;
import jakarta.persistence.EntityNotFoundException;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static io.github.danielreker.smartquizzes.model.auth.UserRole.ANONYMOUS;
import static io.github.danielreker.smartquizzes.model.auth.UserRole.STUDENT;

@RequiredArgsConstructor
@Service
@Transactional
public class UserService {

    private final UserRepository userRepository;

    private final UserSessionService userSessionService;

    private final PasswordEncoder passwordEncoder;

    private final UserMapper userMapper;


    public SessionResponse createUser() {
        final UserEntity userEntity = new UserEntity();
        userEntity.setRoles(List.of(ANONYMOUS));

        final UserEntity savedUserEntity = userRepository.save(userEntity);

        return userSessionService.createSession(savedUserEntity);
    }

    public void updateCredentials(
            AuthenticatedUser user,
            ChangeCredentialsRequest request
    ) {
        final UserEntity userEntity = getUserEntity(user.getId());

        validateUserPassword(request.getCurrentPassword(), userEntity.getPasswordHash());

        if (userEntity.getPasswordHash() == null &&
                (request.getNewPassword() == null ||
                        request.getNewLogin() == null ||
                        request.getFullName() == null)) {

            throw new IllegalArgumentException("To register you must provide login, password and full name");
        }

        if (userEntity.getPasswordHash() == null) {
            userEntity.getRoles().clear();
            userEntity.getRoles().add(STUDENT);
        }

        if (request.getFullName() != null) {
            userEntity.setFullName(userMapper.toEntity(request.getFullName()));
        }

        if (request.getNewPassword() != null) {
            userEntity.setPasswordHash(passwordEncoder.encode(request.getNewPassword()));
        }

        if (request.getNewLogin() != null) {
            final boolean loginTaken = userRepository
                    .findByLogin(request.getNewLogin())
                    .filter(existing -> !existing.getId().equals(userEntity.getId()))
                    .isPresent();

            if (loginTaken) {
                throw new IllegalArgumentException("Login is already taken");
            }

            userEntity.setLogin(request.getNewLogin());
        }
    }


    private void validateUserPassword(String rawPassword, String passwordHash) {
        if (!(rawPassword == null && passwordHash == null) &&
                !(passwordEncoder.matches(rawPassword, passwordHash))) {

            throw new InvalidPasswordException("Invalid current password");
        }
    }

    public SessionResponse login(String userLogin, @Valid LoginRequest request) {
        final UserEntity userEntity = userRepository
                .findByLogin(userLogin)
                .orElseThrow(() -> new EntityNotFoundException(
                        "User with login " + userLogin + " not found"
                ));

        if (!passwordEncoder.matches(request.getPassword(), userEntity.getPasswordHash())) {
            throw new InvalidPasswordException("User %s tried to login with incorrect password".formatted(userLogin));
        }

        return userSessionService.createSession(userEntity);
    }

    public void logout(AuthenticatedUser user) {
        userSessionService.deleteSessionByTokenId(user.getTokenId());
    }

    public void logoutEverywhere(AuthenticatedUser user) {
        userSessionService.deleteAllSessionsByUserId(user.getId());
    }

    public UserResponse getUser(AuthenticatedUser user) {
        final UserEntity userEntity = getUserEntity(user.getId());

        return userMapper
                .toResponse(userEntity)
                .toBuilder()
                .isRegistered(userEntity.getLogin() != null && userEntity.getPasswordHash() != null)
                .build();
    }

    public Optional<AuthenticatedUser> getCurrentUser() {
        return Optional
                .ofNullable(SecurityContextHolder.getContext().getAuthentication())
                .filter(Authentication::isAuthenticated)
                .map(Authentication::getPrincipal)
                .filter(AuthenticatedUser.class::isInstance)
                .map(AuthenticatedUser.class::cast);
    }

    private UserEntity getUserEntity(UUID id) {
        return userRepository
                .findById(id)
                .orElseThrow(() -> new EntityNotFoundException(
                        "User with id " + id + " not found"
                ));
    }
}
