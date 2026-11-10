package com.kiosco.model;

import org.junit.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.Assert.*;

/**
 * Lo que el producto responde de sí mismo (sin base de datos): nombres de categoría y
 * proveedor, margen, valor del stock y estado para los reportes.
 */
public class ProductoTest {

    private static Producto producto(String costo, String precio, int stock) {
        Producto producto = new Producto();
        producto.setPrecioCompra(costo != null ? new BigDecimal(costo) : null);
        producto.setPrecioVenta(precio != null ? new BigDecimal(precio) : null);
        producto.setStockActual(stock);
        producto.setStockMinimo(5);
        producto.setControlaStock(true);
        producto.setControlaVencimiento(false);
        return producto;
    }

    @Test
    public void sinCategoriaNiProveedor_loDiceConPalabras() {
        Producto producto = producto("80", "100", 10);
        assertEquals("Sin categoría", producto.getNombreCategoria());
        assertEquals("Sin proveedor", producto.getNombreProveedor());

        Categoria bebidas = new Categoria();
        bebidas.setNombre("Bebidas");
        producto.setCategoria(bebidas);
        assertEquals("Bebidas", producto.getNombreCategoria());
    }

    @Test
    public void margen_costo80Precio100_gana20yEsEl20PorCiento() {
        Producto producto = producto("80", "100", 10);
        assertEquals(0, new BigDecimal("20").compareTo(producto.getMargen()));
        assertEquals(0, new BigDecimal("20").compareTo(producto.getMargenPorcentaje()));
    }

    @Test
    public void margen_sinCostoOConPrecioCero_noSePuedeCalcular() {
        assertNull(producto(null, "100", 10).getMargen());
        assertNull(producto("80", "0", 10).getMargenPorcentaje());
    }

    @Test
    public void valorEnStock_esPrecioPorStock() {
        assertEquals(0, new BigDecimal("1000").compareTo(producto("80", "100", 10).getValorEnStock()));
        assertEquals(0, BigDecimal.ZERO.compareTo(producto("80", null, 10).getValorEnStock()));
    }

    @Test
    public void estado_ganaElPrimeroQueSeCumple() {
        assertEquals("NORMAL", producto("80", "100", 10).getEstado());
        assertEquals("STOCK BAJO", producto("80", "100", 3).getEstado());
        assertEquals("SIN STOCK", producto("80", "100", 0).getEstado());
        assertEquals("Stock negativo (venta forzada por el admin) también es sin stock",
            "SIN STOCK", producto("80", "100", -2).getEstado());

        Producto vencido = producto("80", "100", 10);
        vencido.setControlaVencimiento(true);
        vencido.setFechaVencimiento(LocalDate.now().minusDays(1));
        assertEquals("VENCIDO", vencido.getEstado());
    }

    /**
     * Un producto cargado con el alta rápida puede tener "controla vencimiento" vacío (null).
     * Antes eso rompía la pantalla de Reportes (pestaña Stock) y no se abría.
     */
    @Test
    public void controlaVencimientoNulo_noEstaVencidoNiPorVencer() {
        Producto p = producto("80", "100", 10);
        p.setControlaVencimiento(null);
        p.setFechaVencimiento(LocalDate.now().minusDays(1));
        assertFalse(p.isVencido());
        assertFalse(p.isPorVencer());
        assertEquals("NORMAL", p.getEstado());
    }
}
