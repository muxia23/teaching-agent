package com.teachingagent.user.repository;

import com.teachingagent.user.entity.UserEntity;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public class UserRepository {
    private final UserMapper userMapper;

    public UserRepository(UserMapper userMapper) {
        this.userMapper = userMapper;
    }

    public Optional<UserEntity> findByUsername(String username) {
        return Optional.ofNullable(userMapper.findByUsername(username));
    }

    public Optional<UserEntity> findByEmail(String email) {
        return Optional.ofNullable(userMapper.findByEmail(email));
    }

    public Optional<UserEntity> findByEmailOrUsername(String loginId) {
        return Optional.ofNullable(userMapper.findByEmailOrUsername(loginId));
    }

    public Optional<UserEntity> findById(String id) {
        return Optional.ofNullable(userMapper.findById(id));
    }

    public void save(UserEntity entity) {
        userMapper.insert(entity);
    }

    public void updatePasswordHash(String userId, String passwordHash) {
        userMapper.updatePasswordHash(userId, passwordHash);
    }
}
