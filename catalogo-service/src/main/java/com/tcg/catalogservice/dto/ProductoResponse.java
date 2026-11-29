package com.tcg.catalogservice.dto;

import com.tcg.catalogservice.model.ProductoSelladoCatalogo;

import java.math.BigDecimal;

public record ProductoResponse(
        Long id,
        Long juegoId,
        String juegoNombre,
        String nombre,
        String tipoProducto,
        String setColeccion,
        BigDecimal precioReferencia,
        String descripcion,
        String idioma,
        Integer stock,
        Boolean destacado,
        Boolean activo,
        String imagenUrl
) {
    public static ProductoResponse from(ProductoSelladoCatalogo p) {
        return new ProductoResponse(
                p.getId(),
                p.getJuego().getId().longValue(),
                p.getJuego().getNombre(),
                p.getNombre(),
                p.getTipoProducto(),
                p.getSetColeccion(),
                p.getPrecioReferencia(),
                p.getDescripcion(),
                p.getIdioma(),
                p.getStock(),
                p.getDestacado(),
                p.getActivo(),
                p.getImagenUrl()
        );
    }
}