package com.tcg.catalogservice.repository;

import com.tcg.catalogservice.model.Orden;
import com.tcg.catalogservice.model.UsuarioRef;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface OrdenRepository extends JpaRepository<Orden, Long> {
    List<Orden> findAllByCompradorOrderByCreatedAtDesc(UsuarioRef comprador);
    List<Orden> findAllByComprador_IdOrderByCreatedAtDesc(Long compradorId);
    Optional<Orden> findByComprador_IdAndIdempotencyKey(Long compradorId, String idempotencyKey);

    /** El panel admin lista de más nueva a más vieja; las filas viejas sin fecha van al final. */
    @Query("select o from Orden o order by o.createdAt desc nulls last, o.id desc")
    Page<Orden> findAllPaged(Pageable pageable);

    /** Historial del comprador, paginado y con el mismo orden que el panel admin. */
    @Query("select o from Orden o where o.comprador.id = :compradorId "
            + "order by o.createdAt desc nulls last, o.id desc")
    Page<Orden> findByCompradorPaged(@Param("compradorId") Long compradorId, Pageable pageable);
}
