package com.mcollection.erp.identity.user;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface UserRepository extends JpaRepository<User, UUID> {

    Optional<User> findByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCase(String email);

    // cast(:x as …) forces proper JDBC typing of nullable params on PostgreSQL
    @Query("""
            SELECT u FROM User u
            WHERE (cast(:q as string) IS NULL OR lower(u.email) LIKE lower(concat('%', cast(:q as string), '%'))
                        OR lower(u.fullName) LIKE lower(concat('%', cast(:q as string), '%')))
              AND (cast(:active as Boolean) IS NULL OR u.active = :active)
            ORDER BY u.createdAt DESC
            """)
    Page<User> search(@Param("q") String q, @Param("active") Boolean active, Pageable pageable);
}
