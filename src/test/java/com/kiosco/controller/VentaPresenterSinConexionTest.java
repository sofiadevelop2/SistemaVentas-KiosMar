package com.kiosco.controller;

import com.kiosco.model.Producto;
import com.kiosco.model.Usuario;
import com.kiosco.service.ProductoService;
import com.kiosco.service.VentaService;
import com.kiosco.model.Pago;
import com.kiosco.model.Venta;
import com.kiosco.constants.FormaPago;
import java.math.BigDecimal;

import org.junit.BeforeClass;
import org.junit.Test;

import java.lang.reflect.Proxy;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;

/**
 * Punto de venta sin base de datos: al buscar un producto (búsqueda que corre en cada letra)
 * el usuario ve UN aviso en castellano, no el texto técnico ni un cartel por letra, y mientras
 * dura la pausa no se vuelve a esperar a la base (el tipeo no se congela).
 */
public class VentaPresenterSinConexionTest {

    @BeforeClass
    public static void activarH2() {
        System.setProperty("kiosco.env", "test");
    }

    /** ProductoService que falla como cuando MySQL está detenido, y cuenta las consultas. */
    private static final class ProductoServiceSinBase extends ProductoService {
        int consultas = 0;
        final SQLException error;
        ProductoServiceSinBase(SQLException error) { this.error = error; }
        @Override public List<Producto> buscarPorNombreOCodigo(String texto) throws SQLException {
            consultas++;
            throw error;
        }
    }

    private final List<String> errores = new ArrayList<>();

    /** Vista falsa: solo anota los errores que se le muestran. */
    private VentaView vista() {
        return (VentaView) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {VentaView.class},
            (proxy, metodo, args) -> {
                if (metodo.getName().equals("mostrarError")) errores.add((String) args[0]);
                return metodo.getReturnType() == boolean.class ? false : null;
            });
    }

    private static SQLException caidaDeMySQL() {
        return new SQLException("Error en buscarActivosParaPOS productos",
            new org.hibernate.exception.JDBCConnectionException("Unable to acquire JDBC Connection",
                new SQLException("Communications link failure", "08S01")));
    }

    @Test
    public void buscarSinBase_unSoloAvisoClaro_yNoReintentaEnCadaLetra() {
        ProductoServiceSinBase productos = new ProductoServiceSinBase(caidaDeMySQL());
        VentaPresenter presenter = new VentaPresenter(vista(), new Usuario(), null, productos, null, null);

        assertTrue(presenter.buscarProductos("c").isEmpty());
        assertTrue(presenter.buscarProductos("co").isEmpty());
        assertTrue(presenter.buscarProductos("coc").isEmpty());

        assertEquals("Un solo aviso, no uno por letra", 1, errores.size());
        assertTrue(errores.get(0), errores.get(0).startsWith("Se perdió la conexión"));
        assertFalse("Sin texto técnico", errores.get(0).contains("JDBC"));
        assertEquals("Durante la pausa no se vuelve a esperar a la base", 1, productos.consultas);
    }

    /** Otra falla técnica: se dice qué no se pudo hacer, sin el texto de la base (queda en el log). */
    @Test
    public void otroErrorDeBase_seMuestraSinElTextoTecnico() {
        ProductoServiceSinBase productos = new ProductoServiceSinBase(new SQLException("Tabla dañada", "HY000"));
        VentaPresenter presenter = new VentaPresenter(vista(), new Usuario(), null, productos, null, null);

        presenter.buscarProductos("c");

        assertEquals(1, errores.size());
        assertEquals("No se pudo buscar el producto.\n\nEl detalle quedó en el registro del sistema.", errores.get(0));
    }

    /** VentaService con la base caída: el ping falla y cuenta si se intentó guardar igual. */
    private static final class VentaServiceSinBase extends VentaService {
        int intentosDeGuardar = 0;
        @Override public boolean hayConexion() { return false; }
        @Override public String procesarVentaCompleta(Venta venta, Usuario usuario) {
            intentosDeGuardar++;
            return null;
        }
    }

    /**
     * COBRAR sin base: aviso claro al instante, no se intenta guardar (antes cada consulta
     * esperaba el tiempo máximo y terminaba en un falso "no tiene permiso") y el carrito queda.
     */
    @Test
    public void cobrarSinBase_avisaAlInstante_noGuarda_yElCarritoQueda() {
        VentaServiceSinBase ventas = new VentaServiceSinBase();
        VentaPresenter presenter = new VentaPresenter(vista(), new Usuario(), ventas, null, null, null);
        presenter.iniciarNuevaVenta();
        Producto p = new Producto();
        p.setId(1);
        p.setNombre("Alfajor");
        p.setPrecioVenta(new BigDecimal("900.00"));
        presenter.agregarProductoDirecto(p);
        presenter.agregarPago(new Pago(FormaPago.EFECTIVO, new BigDecimal("900.00")));

        long inicio = System.currentTimeMillis();
        presenter.finalizarVenta();

        assertTrue("Al instante", System.currentTimeMillis() - inicio < 1000);
        assertEquals(0, ventas.intentosDeGuardar);
        assertEquals(1, errores.size());
        assertTrue(errores.get(0), errores.get(0).startsWith("Se perdió la conexión"));
        assertFalse(errores.get(0).contains("permiso"));
    }
}
