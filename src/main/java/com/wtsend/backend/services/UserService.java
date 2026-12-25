package com.wtsend.backend.services;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.Optional;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.wtsend.backend.common.exception.AppException;
import com.wtsend.backend.common.exception.ErrorCode;
import com.wtsend.backend.dto.request.UpdateUserRequest;
import com.wtsend.backend.dto.response.UserResponse;
import com.wtsend.backend.dto.response.UserSummaryResponse;
import com.wtsend.backend.event.OnlineVisibilityChangedEvent;
import com.wtsend.backend.libs.utils.UserUtils;
import com.wtsend.backend.model.User;
import com.wtsend.backend.repository.UserRepository;
import com.wtsend.backend.services.interfaces.IUserService;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class UserService implements IUserService {

  private static final DateTimeFormatter BIRTHDAY_FORMAT = DateTimeFormatter.ISO_LOCAL_DATE;

  private final UserRepository userRepository;

  private final UserUtils userMapper;

  private final CloudinaryService cloudinary;

  private final ApplicationEventPublisher eventPublisher;

  @Override
  @Transactional(readOnly = true)
  public UserResponse findById(String id) {
    User user = userRepository.findById(id)
        .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND).withDetail("id=" + id));
    return userMapper.toUserResponse(user);
  }

  @Transactional(readOnly = true)
  public UserSummaryResponse findByUsername(String username) {
    if (username == null || username.trim().isBlank())
      throw new AppException(ErrorCode.USERNAME_REQUIRED);

    User user = userRepository.findByUsername(username)
        .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND).withDetail("username=" + username));

    return UserSummaryResponse.builder()
        .id(user.getId())
        .username(user.getUsername())
        .displayName(user.getDisplayName())
        .avatarUrl(user.getAvatarUrl())
        .build();
  }

  public String uploadAvatar(MultipartFile file, String userId) {

    User user = userRepository.findById(userId)
        .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND).withDetail("id=" + userId));

    String replacedAvatarId = user.getAvatarId();

    applyUploadedAvatar(user, file);
    userRepository.save(user);

    cloudinary.destroyQuietly(replacedAvatarId);

    return user.getAvatarUrl();

  }

  private void applyUploadedAvatar(User user, MultipartFile file) {
    Map<?, ?> result = cloudinary.upload(file);
    user.setAvatarUrl(requiredUploadField(result, "secure_url"));
    user.setAvatarId(requiredUploadField(result, "public_id"));
  }

  private static String requiredUploadField(Map<?, ?> result, String key) {
    Object value = result.get(key);
    if (value == null)
      throw new AppException(ErrorCode.FILE_UPLOAD_FAILED)
          .withDetail("Cloudinary response has no " + key);
    return value.toString();
  }

  @Override
  public UserResponse updateUser(UpdateUserRequest request, String userId) {

    User existUser = userRepository.findById(userId)
        .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND).withDetail("id=" + userId));

    if (request.username() != null && !request.username().equals(existUser.getUsername())) {
      if (userRepository.existsByUsername(request.username()))
        throw new AppException(ErrorCode.USERNAME_ALREADY_EXISTS);
      existUser.setUsername(request.username());
    }

    Optional.ofNullable(request.displayName()).ifPresent(existUser::setDisplayName);
    Optional.ofNullable(request.phone()).ifPresent(existUser::setPhone);
    Optional.ofNullable(request.bio()).ifPresent(existUser::setBio);

    if (request.birthday() != null) {
      existUser.setBirthday(request.birthday().isBlank()
          ? null
          : LocalDate.parse(request.birthday(), BIRTHDAY_FORMAT));
    }

    boolean visibilityChanged = request.showOnlineStatus() != null
        && request.showOnlineStatus() != existUser.isShowOnlineStatus();
    if (visibilityChanged)
      existUser.setShowOnlineStatus(request.showOnlineStatus());

    String replacedAvatarId = null;
    if (request.avatar() != null) {
      replacedAvatarId = existUser.getAvatarId();
      applyUploadedAvatar(existUser, request.avatar());
    }

    userRepository.save(existUser);

    cloudinary.destroyQuietly(replacedAvatarId);

    if (visibilityChanged)
      eventPublisher.publishEvent(
          new OnlineVisibilityChangedEvent(existUser.getId(), existUser.isShowOnlineStatus()));

    return userMapper.toUserResponse(existUser);
  }

}
