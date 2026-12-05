package com.carpooling.repository;

import com.carpooling.entity.User;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface UserRepository extends JpaRepository<User, UUID> {

    Optional<User> findByPhone(String phone);

    @Query("select u from User u where lower(u.email) = lower(:email)")
    Optional<User> findByEmailIgnoreCase(@Param("email") String email);

    boolean existsByPhone(String phone);

    @Query("select count(u) > 0 from User u where lower(u.email) = lower(:email) and (:excludeId is null or u.id <> :excludeId)")
    boolean emailTaken(@Param("email") String email, @Param("excludeId") UUID excludeId);

    boolean existsByRole(User.Role role);

    List<User> findByRoleAndStatus(User.Role role, User.Status status);

    long countByStatus(User.Status status);

    long countByCreatedAtAfter(Instant since);

    @Query("""
            select u from User u, UserProfile p where p.userId = u.id
              and (:status is null or u.status = :status)
              and (:role is null or u.role = :role)
              and (:q = '' or lower(p.fullName) like lower(concat('%', :q, '%')) or u.phone like concat('%', :q, '%')
                   or lower(coalesce(u.email, '')) like lower(concat('%', :q, '%')))
            order by u.createdAt desc
            """)
    Page<User> search(@Param("q") String q, @Param("status") User.Status status, @Param("role") User.Role role,
                      Pageable pageable);
}
