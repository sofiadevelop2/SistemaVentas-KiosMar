package com.kiosco.controller;

import com.kiosco.model.Producto;
import com.kiosco.model.Usuario;

import java.lang.reflect.Proxy;
import java.math.BigDecimal;

import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

/**
 * El descuento del punto de venta es un porcentaje que acompaña al carrito: si después de
 * aplicarlo se quitan o se agregan productos, el monto se recalcula sobre el nuevo subtotal,
 * así nunca supera el subtotal ni el tope del vendedor. No usa base de datos.
 */
public class VentaPresenterDescuentoTest {

    private VentaPresenter presenter;

    /** Vista falsa: no muestra nada. */
    private VentaView vista() {
        return (VentaView) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {VentaView.class},
            (proxy, metodo, args) -> metodo.getReturnType() == boolean.class ? false : null);
    }

    private static Producto producto(int id, String precio) {
        Producto p = new Producto();
        p.setId(id);
        p.setNombre("Producto " + id);
        p.setPrecioVenta(new BigDecimal(precio));
        p.setControlaStock(false);
        return p;
    }

    @Before
    public void armar() {
        presenter = new VentaPresenter(vista(), new Usuario(), null, null, null, null);
        presenter.iniciarNuevaVenta();
    }

    @Test
    public void alQuitarUnProducto_elDescuentoSeRecalculaSobreElNuevoSubtotal() {
        presenter.agregarProductoSeleccionado(producto(1, "4000.00"));
        presenter.agregarProductoSeleccionado(producto(2, "1000.00"));
        presenter.aplicarDescuentoPorcentaje(new BigDecimal("10"));
        assertEquals(0, new BigDecimal("500.00").compareTo(presenter.getDescuentoAplicado()));

        presenter.quitarArticulo(0); // se va el de $4000; queda un subtotal de $1000

        assertEquals("10 % de $1000, no los $500 de antes", 0,
            new BigDecimal("100.00").compareTo(presenter.getDescuentoAplicado()));
    }

    @Test
    public void alAgregarUnProducto_elDescuentoAcompaniaAlSubtotal() {
        presenter.agregarProductoSeleccionado(producto(1, "1000.00"));
        presenter.aplicarDescuentoPorcentaje(new BigDecimal("5"));
        presenter.agregarProductoSeleccionado(producto(1, "1000.00")); // segunda unidad

        assertEquals(0, new BigDecimal("100.00").compareTo(presenter.getDescuentoAplicado()));
    }

    @Test
    public void quitarElDescuento_loDejaEnCeroAunqueCambieElCarrito() {
        presenter.agregarProductoSeleccionado(producto(1, "1000.00"));
        presenter.aplicarDescuentoPorcentaje(new BigDecimal("10"));
        presenter.aplicarDescuento(BigDecimal.ZERO);
        presenter.agregarProductoSeleccionado(producto(2, "500.00"));

        assertEquals(0, BigDecimal.ZERO.compareTo(presenter.getDescuentoAplicado()));
    }
}
