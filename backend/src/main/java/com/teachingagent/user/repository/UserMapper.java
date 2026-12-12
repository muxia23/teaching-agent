package com.teachingagent.user.repository;

import com.teachingagent.user.entity.UserEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface UserMapper {

    @Select("""
            SELECT id, username, password_hash, name, email, role, created_at, updated_at
            FROM users
            WHERE username = #{username}
            """)
    UserEntity findByUsername(@Param("username") String username);

    @Select("""
            SELECT id, username, password_hash, name, email, role, created_at, updated_at
            FROM users
            WHERE email = #{email}
            """)
    UserEntity findByEmail(@Param("email") String email);

    @Select("""
            SELECT id, username, password_hash, name, email, role, created_at, updated_at
            FROM users
            WHERE email = #{loginId} OR username = #{loginId}
            LIMIT 1
            """)
    UserEntity findByEmailOrUsername(@Param("loginId") String loginId);

    @Select("""
            SELECT id, username, password_hash, name, email, role, created_at, updated_at
            FROM users
            WHERE id = #{id}
            """)
    UserEntity findById(@Param("id") String id);

    @Insert("""
            INSERT INTO users (id, username, password_hash, name, email, role, created_at, updated_at)
            VALUES (#{id}, #{username}, #{passwordHash}, #{name}, #{email}, #{role}, #{createdAt}, #{updatedAt})
            """)
    int insert(UserEntity entity);

    @Update("""
            UPDATE users
            SET password_hash = #{passwordHash},
                updated_at = CURRENT_TIMESTAMP
            WHERE id = #{userId}
            """)
    int updatePasswordHash(@Param("userId") String userId, @Param("passwordHash") String passwordHash);
}
