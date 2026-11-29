package com.tcg.catalogservice.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

@Entity
@Table(name = "producto_sellado_catalogo")
public class ProductoSelladoCatalogo {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "juego_id", nullable = false)
    private JuegoTcg juego;

    @Column(nullable = false, length = 150)
    private String nombre;

    @Column(name = "tipo_producto", nullable = false, length = 50)
    private String tipoProducto;

    @Column(name = "set_coleccion", length = 100)
    private String setColeccion;

    @Column(name = "precio_referencia", nullable = false, precision = 12, scale = 2)
    private BigDecimal precioReferencia = BigDecimal.ZERO;

    @Column(columnDefinition = "text")
    private String descripcion;

    @Column(nullable = false, length = 10)
    private String idioma = "ES";

    @Column(nullable = false)
    private Integer stock = 0;

    @Column(nullable = false)
    private Boolean destacado = false;

    @Column(nullable = false)
    private Boolean activo = true;

    @Column(name = "created_at", columnDefinition = "timestamptz")
    private OffsetDateTime createdAt;

    @Column(name = "imagen_url", columnDefinition = "text")
    private String imagenUrl;

    protected ProductoSelladoCatalogo() {
    }

    public ProductoSelladoCatalogo(JuegoTcg juego, String nombre, String tipoProducto, BigDecimal precioReferencia) {
        this.juego = juego;
        this.nombre = nombre;
        this.tipoProducto = tipoProducto;
        this.precioReferencia = precioReferencia;
    }

    public Long getId() { return id; }
    public JuegoTcg getJuego() { return juego; }
    public void setJuego(JuegoTcg juego) { this.juego = juego; }
    public String getNombre() { return nombre; }
    public void setNombre(String nombre) { this.nombre = nombre; }
    public String getTipoProducto() { return tipoProducto; }
    public void setTipoProducto(String tipoProducto) { this.tipoProducto = tipoProducto; }
    public String getSetColeccion() { return setColeccion; }
    public void setSetColeccion(String setColeccion) { this.setColeccion = setColeccion; }
    public BigDecimal getPrecioReferencia() { return precioReferencia; }
    public void setPrecioReferencia(BigDecimal precioReferencia) { this.precioReferencia = precioReferencia; }
    public String getDescripcion() { return descripcion; }
    public void setDescripcion(String descripcion) { this.descripcion = descripcion; }
    public String getIdioma() { return idioma; }
    public void setIdioma(String idioma) { this.idioma = idioma; }
    public Integer getStock() { return stock; }
    public void setStock(Integer stock) { this.stock = stock; }
    public Boolean getDestacado() { return destacado; }
    public void setDestacado(Boolean destacado) { this.destacado = destacado; }
    public Boolean getActivo() { return activo; }
    public void setActivo(Boolean activo) { this.activo = activo; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
    public String getImagenUrl() { return imagenUrl; }
    public void setImagenUrl(String imagenUrl) { this.imagenUrl = imagenUrl; }
}