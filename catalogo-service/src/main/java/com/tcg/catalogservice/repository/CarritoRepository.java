package com.tcg.catalogservice.repository;

import com.tcg.catalogservice.model.Carrito;
import com.tcg.catalogservice.model.UsuarioRef;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface CarritoRepository extends JpaRepository<Carrito, Long> {
    Optional<Carrito> findByUsuario(UsuarioRef usuario);
    Optional<Carrito> findByUsuario_Id(Long usuarioId);
}