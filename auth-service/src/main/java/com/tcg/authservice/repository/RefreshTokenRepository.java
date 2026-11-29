package com.tcg.authservice.repository;

import com.tcg.authservice.model.RefreshToken;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Optional;

@Repository
public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {

    /**
     * Bloquea la fila: dos refresh simultáneos con el mismo token se serializan y el
     * segundo ya lo encuentra revocado (rotación de un solo uso).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from RefreshToken r where r.tokenHash = :hash")
    Optional<RefreshToken> findByTokenHashForUpdate(@Param("hash") String hash);

    @Modifying
    @Query("update RefreshToken r set r.revoked = true where r.usuario.id = :usuarioId and r.revoked = false")
    int revocarTodos(@Param("usuarioId") Long usuarioId);

    @Modifying
    @Query("delete from RefreshToken r where r.expiresAt < :limite")
    int eliminarExpirados(@Param("limite") Instant limite);
}
