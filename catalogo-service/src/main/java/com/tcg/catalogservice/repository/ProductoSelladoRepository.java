package com.tcg.catalogservice.repository;

import com.tcg.catalogservice.model.ProductoSelladoCatalogo;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;
import java.util.Optional;

public interface ProductoSelladoRepository extends JpaRepository<ProductoSelladoCatalogo, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from ProductoSelladoCatalogo p where p.id = :id")
    Optional<ProductoSelladoCatalogo> findByIdForUpdate(@Param("id") Long id);

    @EntityGraph(attributePaths = "juego")
    @Query("""
            select p from ProductoSelladoCatalogo p
            where (:game = '' or lower(p.juego.nombre) = lower(:game))
              and (:tipo = '' or lower(p.tipoProducto) = lower(:tipo))
              and (:idioma = '' or lower(p.idioma) = lower(:idioma))
              and (:query = '' or lower(p.nombre) like lower(concat('%', :query, '%')))
              and (:soloActivos = false or (p.activo = true and p.stock > 0))
            """)
    Page<ProductoSelladoCatalogo> search(
            @Param("game") String game,
            @Param("tipo") String tipo,
            @Param("idioma") String idioma,
            @Param("query") String query,
            @Param("soloActivos") boolean soloActivos,
            Pageable pageable);
}