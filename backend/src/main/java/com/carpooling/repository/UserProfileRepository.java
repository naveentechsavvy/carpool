package com.carpooling.repository;

import com.carpooling.entity.UserProfile;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface UserProfileRepository extends JpaRepository<UserProfile, UUID> {

    List<UserProfile> findByUserIdIn(Collection<UUID> userIds);

    /** Atomic running average, safe under concurrent reviews. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            UPDATE user_profiles
               SET rating_avg = round((rating_avg * rating_count + :rating)::numeric / (rating_count + 1), 2),
                   rating_count = rating_count + 1,
                   updated_at = now()
             WHERE user_id = :userId
            """, nativeQuery = true)
    int addRating(@Param("userId") UUID userId, @Param("rating") int rating);
}
