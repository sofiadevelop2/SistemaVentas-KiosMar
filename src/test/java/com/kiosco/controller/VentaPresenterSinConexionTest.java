package com.kiosco.controller;

import com.kiosco.model.Producto;
import com.kiosco.model.Usuario;
import com.kiosco.service.ProductoService;
import com.kiosco.ui.VentaView;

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

    @Test
    public void otroErrorDeBase_seMuestraConSuDetalle() {
        ProductoServiceSinBase productos = new ProductoServiceSinBase(new SQLException("Tabla dañada", "HY000"));
        VentaPresenter presenter = new VentaPresenter(vista(), new Usuario(), null, productos, null, null);

        presenter.buscarProductos("c");

        assertEquals(1, errores.size());
        assertEquals("No se pudo buscar el producto: Tabla dañada", errores.get(0));
    }
}
