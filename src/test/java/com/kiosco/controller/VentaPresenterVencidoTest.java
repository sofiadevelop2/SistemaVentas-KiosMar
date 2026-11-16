package com.kiosco.controller;

import com.kiosco.model.Producto;
import com.kiosco.model.Usuario;
import com.kiosco.model.VentaDetalle;

import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.*;

/**
 * Un producto vencido no se bloquea en el punto de venta, pero el cajero tiene que confirmarlo
 * antes de que entre al carrito; se pregunta una sola vez (decisión de Sofia, R2-12).
 */
public class VentaPresenterVencidoTest {

    @BeforeClass
    public static void activarH2() {
        System.setProperty("kiosco.env", "test");
    }

    private final List<String> preguntas = new ArrayList<>();
    private List<?> carrito = new ArrayList<>();

    /** Pantalla falsa que contesta {@code respuesta} a toda confirmación y guarda el carrito. */
    private VentaView vista(boolean respuesta) {
        return (VentaView) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {VentaView.class},
            (proxy, metodo, args) -> {
                if (metodo.getName().equals("confirmarAccion")) {
                    preguntas.add((String) args[0]);
                    return respuesta;
                }
                if (metodo.getName().equals("actualizarCarrito")) carrito = new ArrayList<>((List<?>) args[0]);
                return metodo.getReturnType() == boolean.class ? false : null;
            });
    }

    private static Producto producto(String nombre, LocalDate vencimiento) {
        Producto p = new Producto();
        p.setId(nombre.length());
        p.setNombre(nombre);
        p.setPrecioVenta(new BigDecimal("900.00"));
        p.setStockActual(5);
        p.setControlaStock(true);
        p.setControlaVencimiento(vencimiento != null);
        p.setFechaVencimiento(vencimiento);
        return p;
    }

    @Test
    public void vencido_siElCajeroDiceQueNo_noEntraAlCarrito() {
        VentaPresenter presenter = new VentaPresenter(vista(false), new Usuario(), null, null, null, null);
        presenter.iniciarNuevaVenta();

        presenter.agregarProductoSeleccionado(producto("Yogur", LocalDate.now().minusDays(1)));

        assertEquals(1, preguntas.size());
        assertTrue(preguntas.get(0), preguntas.get(0).contains("venció el"));
        assertTrue(carrito.isEmpty());
    }

    @Test
    public void vencido_siDiceQueSi_entra_yAlSumarOtraNoVuelveAPreguntar() {
        VentaPresenter presenter = new VentaPresenter(vista(true), new Usuario(), null, null, null, null);
        presenter.iniciarNuevaVenta();
        Producto yogur = producto("Yogur", LocalDate.now().minusDays(1));

        presenter.agregarProductoSeleccionado(yogur);
        presenter.agregarProductoSeleccionado(yogur);

        assertEquals("Una sola pregunta", 1, preguntas.size());
        assertEquals(1, carrito.size());
        assertEquals(2, ((VentaDetalle) carrito.get(0)).getCantidad());
    }

    @Test
    public void noVencido_noPregunta() {
        VentaPresenter presenter = new VentaPresenter(vista(false), new Usuario(), null, null, null, null);
        presenter.iniciarNuevaVenta();

        presenter.agregarProductoSeleccionado(producto("Alfajor", LocalDate.now()));   // vence hoy: todavía no
        presenter.agregarProductoSeleccionado(producto("Pilas", null));                 // sin vencimiento

        assertTrue(preguntas.isEmpty());
        assertEquals(2, carrito.size());
    }
}
