package com.teachingagent.auth.repository;

import com.teachingagent.auth.entity.SessionEntity;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface SessionMapper {

    @Insert("""
            INSERT INTO user_sessions (
              id, user_id, access_token, refresh_token, access_expires_at, refresh_expires_at, status, created_at, updated_at
            ) VALUES (
              #{id}, #{userId}, #{accessToken}, #{refreshToken}, #{accessExpiresAt}, #{refreshExpiresAt}, #{status}, #{createdAt}, #{updatedAt}
            )
            """)
    int insert(SessionEntity entity);

    @Select("""
            SELECT id, user_id, access_token, refresh_token, access_expires_at, refresh_expires_at, status, created_at, updated_at
            FROM user_sessions
            WHERE access_token = #{accessToken} AND status = 'ACTIVE'
            """)
    SessionEntity findByAccessToken(@Param("accessToken") String accessToken);

    @Select("""
            SELECT id, user_id, access_token, refresh_token, access_expires_at, refresh_expires_at, status, created_at, updated_at
            FROM user_sessions
            WHERE refresh_token = #{refreshToken} AND status = 'ACTIVE'
            """)
    SessionEntity findByRefreshToken(@Param("refreshToken") String refreshToken);

    @Update("""
            UPDATE user_sessions
            SET status = 'REVOKED', updated_at = #{updatedAt}
            WHERE id = #{id} AND status = 'ACTIVE'
            """)
    int revokeById(@Param("id") String id, @Param("updatedAt") java.time.OffsetDateTime updatedAt);

    @Update("""
            UPDATE user_sessions
            SET status = 'REVOKED', updated_at = #{updatedAt}
            WHERE access_token = #{accessToken} AND status = 'ACTIVE'
            """)
    int revokeByAccessToken(@Param("accessToken") String accessToken, @Param("updatedAt") java.time.OffsetDateTime updatedAt);
}
