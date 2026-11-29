package com.tcg.catalogservice.repository;

import com.tcg.catalogservice.model.DetalleOrden;
import com.tcg.catalogservice.model.Orden;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface DetalleOrdenRepository extends JpaRepository<DetalleOrden, Long> {
    List<DetalleOrden> findAllByOrden(Orden orden);
}