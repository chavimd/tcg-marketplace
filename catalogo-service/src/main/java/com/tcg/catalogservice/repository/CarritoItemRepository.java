package com.tcg.catalogservice.repository;

import com.tcg.catalogservice.model.Carrito;
import com.tcg.catalogservice.model.CarritoItem;
import com.tcg.catalogservice.model.ProductoSelladoCatalogo;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CarritoItemRepository extends JpaRepository<CarritoItem, Long> {
    Optional<CarritoItem> findByCarritoAndProducto(Carrito carrito, ProductoSelladoCatalogo producto);
    List<CarritoItem> findAllByCarrito(Carrito carrito);
}