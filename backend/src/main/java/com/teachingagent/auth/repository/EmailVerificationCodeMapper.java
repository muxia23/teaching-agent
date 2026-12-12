package com.teachingagent.auth.repository;

import com.teachingagent.auth.entity.EmailVerificationCodeEntity;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.OffsetDateTime;

@Mapper
public interface EmailVerificationCodeMapper {

    @Select("""
            SELECT id, email, scene, code_hash, status, expires_at, consumed_at, created_at, updated_at
            FROM email_verification_codes
            WHERE email = #{email} AND scene = #{scene}
            ORDER BY created_at DESC
            LIMIT 1
            """)
    EmailVerificationCodeEntity findLatestByEmailAndScene(@Param("email") String email, @Param("scene") String scene);

    @Select("""
            SELECT count(*)
            FROM email_verification_codes
            WHERE email = #{email}
              AND scene = #{scene}
              AND created_at >= #{since}
            """)
    long countByEmailAndSceneSince(@Param("email") String email,
                                   @Param("scene") String scene,
                                   @Param("since") OffsetDateTime since);

    @Insert("""
            INSERT INTO email_verification_codes (
              id, email, scene, code_hash, status, expires_at, consumed_at, created_at, updated_at
            ) VALUES (
              #{id}, #{email}, #{scene}, #{codeHash}, #{status}, #{expiresAt}, #{consumedAt}, #{createdAt}, #{updatedAt}
            )
            """)
    int insert(EmailVerificationCodeEntity entity);

    @Update("""
            UPDATE email_verification_codes
            SET status = 'CANCELED',
                updated_at = #{updatedAt}
            WHERE email = #{email}
              AND scene = #{scene}
              AND status = 'PENDING'
            """)
    int cancelPendingByEmailAndScene(@Param("email") String email,
                                     @Param("scene") String scene,
                                     @Param("updatedAt") OffsetDateTime updatedAt);

    @Update("""
            UPDATE email_verification_codes
            SET status = 'CONSUMED',
                consumed_at = #{consumedAt},
                updated_at = #{updatedAt}
            WHERE id = #{id}
              AND status = 'PENDING'
            """)
    int consume(@Param("id") String id,
                @Param("consumedAt") OffsetDateTime consumedAt,
                @Param("updatedAt") OffsetDateTime updatedAt);
}
