package com.tcg.tradeservice.repository;

import com.tcg.tradeservice.model.EstadoPropuesta;
import com.tcg.tradeservice.model.PropuestaTrade;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface PropuestaTradeRepository extends JpaRepository<PropuestaTrade, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from PropuestaTrade p where p.id = :id")
    Optional<PropuestaTrade> findByIdForUpdate(@Param("id") Long id);

    /*
     * Los listados paginan primero ids y después cargan el detalle. Paginar una consulta
     * con EntityGraph sobre `items` obliga a Hibernate a traer todas las filas en memoria
     * para no cortar la colección a la mitad.
     */

    @Query("""
            select p.id from PropuestaTrade p
            where p.emisor.username = :username or p.receptor.username = :username
            order by p.createdAt desc, p.id desc
            """)
    Page<Long> findIdsForUser(@Param("username") String username, Pageable pageable);

    @Query("""
            select p.id from PropuestaTrade p
            where (p.emisor.username = :username or p.receptor.username = :username)
              and p.estado = :estado
            order by p.createdAt desc, p.id desc
            """)
    Page<Long> findIdsForUserByEstado(
            @Param("username") String username,
            @Param("estado") EstadoPropuesta estado,
            Pageable pageable);

    @Query("select p.id from PropuestaTrade p order by p.createdAt desc, p.id desc")
    Page<Long> findIds(Pageable pageable);

    @Query("""
            select p.id from PropuestaTrade p
            where p.estado = :estado
            order by p.createdAt desc, p.id desc
            """)
    Page<Long> findIdsByEstado(@Param("estado") EstadoPropuesta estado, Pageable pageable);

    @EntityGraph(attributePaths = {
            "emisor", "receptor",
            "items", "items.publicacion", "items.publicacion.carta",
            "items.publicacion.carta.juego", "items.publicacion.usuario"})
    @Query("select p from PropuestaTrade p where p.id in :ids")
    List<PropuestaTrade> findDetailedByIds(@Param("ids") Collection<Long> ids);

    @Query("select p.estado, count(p) from PropuestaTrade p group by p.estado")
    List<Object[]> contarPorEstado();

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update PropuestaTrade p
            set p.estado = :expirada
            where p.estado = :pendiente
              and p.createdAt < :limite
            """)
    int expirarPendientes(
            @Param("expirada") EstadoPropuesta expirada,
            @Param("pendiente") EstadoPropuesta pendiente,
            @Param("limite") Instant limite);

    @EntityGraph(attributePaths = {
            "emisor", "receptor",
            "items", "items.publicacion", "items.publicacion.carta",
            "items.publicacion.carta.juego", "items.publicacion.usuario"})
    @Query("select p from PropuestaTrade p where p.id = :id")
    Optional<PropuestaTrade> findDetailedById(@Param("id") Long id);
}
