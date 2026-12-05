package com.carpooling.repository;

import com.carpooling.entity.UserBlock;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface UserBlockRepository extends JpaRepository<UserBlock, UserBlock.Key> {

    @Query("select b from UserBlock b where b.id.blockerId = :userId order by b.createdAt desc")
    List<UserBlock> findByBlocker(@Param("userId") UUID userId);

    /** True if either user has blocked the other. */
    @Query("""
            select count(b) > 0 from UserBlock b
             where (b.id.blockerId = :a and b.id.blockedId = :b) or (b.id.blockerId = :b and b.id.blockedId = :a)
            """)
    boolean blockedEitherWay(@Param("a") UUID a, @Param("b") UUID b);
}
