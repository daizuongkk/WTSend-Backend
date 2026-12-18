package com.wtsend.backend.services;

import java.time.Instant;
import java.util.function.Supplier;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken;
import com.wtsend.backend.dto.request.ChangePasswordRequest;
import com.wtsend.backend.dto.FacebookUser;
import com.wtsend.backend.dto.request.FacebookAuthRequest;
import com.wtsend.backend.dto.request.ForgotPasswordRequest;
import com.wtsend.backend.dto.request.ResetPasswordRequest;
import com.wtsend.backend.dto.request.SignInRequest;
import com.wtsend.backend.dto.request.SignUpRequest;
import com.wtsend.backend.dto.response.AuthResponse;
import com.wtsend.backend.dto.response.UserResponse;
import com.wtsend.backend.event.PasswordResetRequestedEvent;
import com.wtsend.backend.event.VerificationEmailRequestedEvent;
import com.wtsend.backend.common.exception.AppException;
import com.wtsend.backend.common.exception.ErrorCode;
import com.wtsend.backend.libs.utils.UserUtils;
import com.wtsend.backend.model.User;
import com.wtsend.backend.model.UserIdentity;
import com.wtsend.backend.model.enums.AuthProvider;
import com.wtsend.backend.repository.UserIdentityRepository;
import com.wtsend.backend.repository.UserRepository;
import com.wtsend.backend.services.interfaces.IAuthService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Service
@RequiredArgsConstructor
@Slf4j
public class AuthService implements IAuthService {

  private final UserRepository userRepository;
  private final UserIdentityRepository identityRepository;
  private final AuthenticationManager authenticationManager;
  private final JwtService jwtService;
  private final RefreshTokenService refreshTokenService;
  private final UserUtils userUtils;
  private final PasswordEncoder passwordEncoder;
  private final GoogleAuthService googleAuthService;
  private final ApplicationEventPublisher eventPublisher;
  private final EmailService emailService;
  private final FacebookAuthService facebookAuthService;

  public AuthResponse signIn(SignInRequest req) {
    UsernamePasswordAuthenticationToken usernamePasswordAuthenticationToken = new UsernamePasswordAuthenticationToken(
        req.email().trim(), req.password());

    Authentication auth = authenticationManager.authenticate(usernamePasswordAuthenticationToken);

    return session((User) auth.getPrincipal());
  }

  private AuthResponse session(User user) {
    if (!user.isEmailVerified()) {
      eventPublisher.publishEvent(new VerificationEmailRequestedEvent(user.getId()));
      return AuthResponse.builder()
          .email(user.getEmail())
          .emailVerified(false)
          .accessToken(jwtService.generateToken(user))
          .build();
    }

    return AuthResponse.builder()
        .email(user.getEmail())
        .emailVerified(true)
        .accessToken(jwtService.generateToken(user))
        .refreshToken(refreshTokenService.create(user).token())
        .build();
  }

  @Transactional
  public AuthResponse googleLogin(String token) {
    GoogleIdToken.Payload payload = googleAuthService.verify(token);

    User user = resolveProviderAccount(AuthProvider.GOOGLE, payload.getSubject(), payload.getEmail(),
        Boolean.TRUE.equals(payload.getEmailVerified()),
        () -> userUtils.googleOAuth2PayloadToEntity(payload));

    return session(user);
  }

  @Override
  @Transactional
  public AuthResponse facebookLogin(FacebookAuthRequest request) {
    FacebookUser facebookUser = facebookAuthService.verify(request.accessToken());

    User user = resolveProviderAccount(AuthProvider.FACEBOOK, facebookUser.id(), facebookUser.email(),
        false, () -> userUtils.facebookUserToEntity(facebookUser));

    return session(user);
  }

  private User resolveProviderAccount(AuthProvider provider, String subject, String email,
      boolean providerVerifiedEmail, Supplier<User> newAccount) {

    var known = identityRepository.findBySubject(provider, subject);
    if (known.isPresent())
      return known.get().getUser();

    User user = userRepository.findByEmail(email).orElse(null);

    if (user == null) {
      user = userRepository.save(withFreeUsername(newAccount.get()));
    } else if (!providerVerifiedEmail) {
      throw new AppException(ErrorCode.PROVIDER_LINK_NOT_ALLOWED)
          .withDetail(provider + " did not verify the address of existing userId=" + user.getId());
    } else if (!user.isEmailVerified()) {

      user.setEmailVerified(true);
      userRepository.save(user);
    }

    identityRepository.save(linked(user, provider, subject, email));
    return user;
  }

  private UserIdentity linked(User user, AuthProvider provider, String subject, String email) {
    UserIdentity identity = identityRepository.findByUser_IdAndProvider(user.getId(), provider)
        .orElseGet(() -> UserIdentity.builder().user(user).provider(provider).build());

    identity.setProviderUserId(subject);
    identity.setEmail(email);
    identity.setLinkedAt(Instant.now());
    return identity;
  }

  private User withFreeUsername(User user) {

    if (user.getUsername() == null || user.getUsername().isBlank())
      throw new AppException(ErrorCode.USERNAME_REQUIRED)
          .withDetail("no username to start from for userId=" + user.getId());

    String base = user.getUsername();
    String candidate = base;

    for (int suffix = 1; userRepository.existsByUsername(candidate); suffix++) {
      String tail = String.valueOf(suffix);
      int keep = Math.min(base.length(), UserUtils.MAX_USERNAME_LENGTH - tail.length());
      candidate = base.substring(0, keep) + tail;
    }

    user.setUsername(candidate);
    return user;
  }

  public String signOut(String refreshToken) {
    refreshTokenService.revoke(refreshToken);
    return "Signout successfully";
  }

  @Transactional
  public UserResponse signUp(SignUpRequest request) {

    if (userRepository.existsByEmail(request.email())) {
      throw new AppException(ErrorCode.EMAIL_ALREADY_EXISTS);
    }

    User savedUser;
    try {

      savedUser = userRepository.saveAndFlush(withFreeUsername(userUtils.toUser(request)));
    } catch (DataIntegrityViolationException e) {

      throw new AppException(ErrorCode.EMAIL_ALREADY_EXISTS, e)
          .withDetail("lost the race on uk_users_email");
    }

    eventPublisher.publishEvent(new VerificationEmailRequestedEvent(savedUser.getId()));

    return userUtils.toUserResponse(savedUser);

  }

  public AuthResponse refreshToken(String token) {

    var rotated = refreshTokenService.rotate(token);
    User user = rotated.user();
    var newRfToken = rotated.refreshToken();

    String newAccessToken = jwtService.generateToken(user);
    return AuthResponse.builder()
        .refreshToken(newRfToken.token())
        .accessToken(newAccessToken)
        .build();
  }

  @Override
  public void forgotPassword(ForgotPasswordRequest request) {
    User user = userRepository.findByEmail(request.email()).orElse(null);
    if (user == null) {
      log.info("Password reset requested for an address with no account");
      return;
    }

    if (!user.isEmailVerified()) {
      eventPublisher.publishEvent(new VerificationEmailRequestedEvent(user.getId()));
      log.info("Password reset requested before verification; sent the verification link instead, userId={}",
          user.getId());
      return;
    }

    eventPublisher.publishEvent(new PasswordResetRequestedEvent(user.getId()));
  }

  @Override
  @Transactional
  public void resetPassword(ResetPasswordRequest request) {
    User user = emailService.consumePasswordResetToken(request.token());

    user.setPassword(passwordEncoder.encode(request.newPassword()));
    userRepository.save(user);

    refreshTokenService.revokeEverythingIssuedBefore(user.getId());
  }

  @Override
  @Transactional
  public AuthResponse changePassword(ChangePasswordRequest request, String userId) {

    User user = userRepository.findById(userId)
        .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND).withDetail("id=" + userId));

    if (user.getPassword() == null)
      throw new AppException(ErrorCode.NO_PASSWORD_SET).withDetail("userId=" + userId);

    if (!passwordEncoder.matches(request.currentPassword(), user.getPassword())) {
      throw new AppException(ErrorCode.WRONG_CURRENT_PASSWORD).withDetail("userId=" + userId);

    }

    user.setPassword(passwordEncoder.encode(request.newPassword()));
    userRepository.save(user);
    refreshTokenService.revokeEverythingIssuedBefore(userId);

    return AuthResponse.builder()
        .email(user.getEmail())
        .emailVerified(user.isEmailVerified())
        .accessToken(jwtService.generateToken(user))
        .refreshToken(refreshTokenService.create(user).token())
        .build();
  }

}
