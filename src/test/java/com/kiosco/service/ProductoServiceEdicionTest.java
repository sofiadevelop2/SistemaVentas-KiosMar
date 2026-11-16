package com.kiosco.service;

import com.kiosco.constants.FormaPago;
import com.kiosco.model.Categoria;
import com.kiosco.model.Pago;
import com.kiosco.model.Producto;
import com.kiosco.model.Rol;
import com.kiosco.model.Usuario;
import com.kiosco.model.Venta;
import com.kiosco.infra.HibernateUtil;

import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import javax.persistence.EntityManager;
import java.math.BigDecimal;

import static org.junit.Assert.*;

/**
 * Pruebas de la edición de productos con la pantalla abierta mientras se sigue vendiendo.
 *
 * <p>La pantalla de edición carga el producto al abrirse. Si mientras está abierta se vende
 * (o entra una compra), el stock de la base ya no es el que muestra la pantalla. Reglas:</p>
 * <ul>
 *   <li>Si no se tocó el stock en la pantalla (por ejemplo, solo se cambió el precio), guardar
 *       no puede devolver el stock al valor viejo ni inventar un "ajuste manual".</li>
 *   <li>Si se tocó el stock y además cambió en la base mientras tanto, se rechaza con un aviso:
 *       no se sabe cuál de los dos números es el bueno.</li>
 *   <li>Si se tocó el stock y en la base no cambió, es un ajuste normal.</li>
 * </ul>
 */
public class ProductoServiceEdicionTest {

    private static final int ROL_ADMIN = 1;

    private final ProductoService productoService = new ProductoService();
    private final VentaService ventaService = new VentaService();
    private final CajaService cajaService = new CajaService();

    @BeforeClass
    public static void activarH2() {
        System.setProperty("kiosco.env", "test");
    }

    @Before
    @After
    public void limpiarBD() {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            // movimientos_stock se borra también al terminar: el resto de las clases de test no
            // lo limpia y sus filas impedirían borrar los productos.
            for (String tabla : new String[] {"auditoria", "movimientos_stock", "venta_pagos",
                    "cc_movimientos", "venta_detalles", "ventas", "caja_movimientos", "caja_turnos",
                    "productos", "categorias", "usuarios"}) {
                em.createNativeQuery("DELETE FROM " + tabla).executeUpdate();
            }
            em.getTransaction().commit();
        } finally {
            em.close();
        }
    }

    private Usuario crearAdmin() {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            Usuario u = new Usuario();
            u.setUsername("admin_edicion");
            u.setPasswordHash("$2a$10$abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQ");
            u.setNombre("Test");
            u.setApellido("Edicion");
            u.setRol(em.find(Rol.class, ROL_ADMIN));
            u.setActivo(true);
            em.persist(u);
            em.getTransaction().commit();
            return u;
        } finally {
            em.close();
        }
    }

    /** Crea el producto y lo devuelve "como lo cargó la pantalla" (una lectura aparte). */
    private Producto crearProducto(Usuario admin, int stock) throws Exception {
        Producto p = new Producto();
        p.setCodigoBarras("7790000099999");
        p.setNombre("Yerba Edicion");
        p.setPrecioVenta(new BigDecimal("1000.00"));
        p.setPrecioCompra(new BigDecimal("600.00"));
        p.setCategoria(DatosDePrueba.categoria());
        p.setStockActual(stock);
        p.setStockMinimo(1);
        p.setControlaStock(true);
        p.setControlaVencimiento(false);
        p.setActivo(true);
        Producto guardado = productoService.save(p, admin);
        return productoService.findById(guardado.getId());
    }

    private void venderUno(Producto producto, Usuario admin) throws Exception {
        Venta venta = new Venta();
        venta.agregarDetalle(productoService.findById(producto.getId()), 1);
        venta.agregarPago(new Pago(FormaPago.EFECTIVO, venta.getTotalFinal()));
        ventaService.procesarVentaCompleta(venta, admin);
    }

    private long ajustesManuales(Integer productoId) {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return ((Number) em.createNativeQuery(
                    "SELECT COUNT(*) FROM movimientos_stock WHERE producto_id = " + productoId
                    + " AND motivo = 'AJUSTE MANUAL / EDICIÓN'").getSingleResult()).longValue();
        } finally {
            em.close();
        }
    }

    /**
     * Destildar "Activo" en la ficha es desactivar: con stock en existencia se rechaza, igual
     * que el botón Desactivar (cambiarEstado). Con stock en cero se permite.
     */
    @Test
    public void desactivarDesdeLaFicha_conStock_rechaza_yConStockCero_permite() throws Exception {
        Usuario admin = crearAdmin();
        Producto enPantalla = crearProducto(admin, 5);

        enPantalla.setActivo(false);
        try {
            productoService.save(enPantalla, 5, admin);
            fail("Con stock no se puede desactivar");
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("stock en existencia"));
        }
        assertTrue("Sigue activo en la base", productoService.findById(enPantalla.getId()).isActivo());

        Producto otraVez = productoService.findById(enPantalla.getId());
        otraVez.setStockActual(0);
        otraVez.setActivo(false);
        productoService.save(otraVez, 5, admin);
        assertFalse("Con stock en cero sí se desactiva", productoService.findById(enPantalla.getId()).isActivo());
    }

    @Test
    public void editarSoloElPrecio_conVentasEnElMedio_noPisaElStock() throws Exception {
        Usuario admin = crearAdmin();
        cajaService.abrirCaja(admin, BigDecimal.ZERO);
        Producto enPantalla = crearProducto(admin, 10);
        int stockAlAbrir = enPantalla.getStockActual();

        venderUno(enPantalla, admin); // mientras la pantalla está abierta: stock 10 -> 9
        venderUno(enPantalla, admin); // 9 -> 8

        enPantalla.setPrecioVenta(new BigDecimal("1500.00")); // el stock en pantalla sigue en 10
        productoService.save(enPantalla, stockAlAbrir, admin);

        Producto enBase = productoService.findById(enPantalla.getId());
        assertEquals("Las 2 ventas siguen descontadas", Integer.valueOf(8), enBase.getStockActual());
        assertEquals(0, new BigDecimal("1500.00").compareTo(enBase.getPrecioVenta()));
        assertEquals("No se inventa un ajuste manual", 0, ajustesManuales(enPantalla.getId()));
    }

    @Test
    public void editarElStock_siCambioEnLaBaseMientrasTanto_rechaza() throws Exception {
        Usuario admin = crearAdmin();
        cajaService.abrirCaja(admin, BigDecimal.ZERO);
        Producto enPantalla = crearProducto(admin, 10);
        int stockAlAbrir = enPantalla.getStockActual();

        venderUno(enPantalla, admin); // 10 -> 9

        enPantalla.setStockActual(20);
        try {
            productoService.save(enPantalla, stockAlAbrir, admin);
            fail("Debe avisar que el stock cambió mientras se editaba");
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("cambió"));
        }
        assertEquals("No se tocó nada", Integer.valueOf(9),
            productoService.findById(enPantalla.getId()).getStockActual());
    }

    @Test
    public void editarElStock_sinCambiosEnLaBase_ajustaNormalmente() throws Exception {
        Usuario admin = crearAdmin();
        Producto enPantalla = crearProducto(admin, 10);
        int stockAlAbrir = enPantalla.getStockActual();

        enPantalla.setStockActual(15);
        productoService.save(enPantalla, stockAlAbrir, admin);

        assertEquals(Integer.valueOf(15), productoService.findById(enPantalla.getId()).getStockActual());
        assertEquals("Queda el ajuste registrado", 1, ajustesManuales(enPantalla.getId()));
    }

    /** Un alta con stock negativo se rechaza: el negativo solo puede venir de una venta forzada. */
    @Test
    public void alta_conStockNegativo_seRechaza() throws Exception {
        Usuario admin = crearAdmin();
        try {
            crearProducto(admin, -5);
            fail("El stock no se carga en negativo");
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("no puede ser negativo"));
        }
    }

    /** Un producto que ya quedó en negativo (venta forzada) se puede seguir editando sin tocar el stock. */
    @Test
    public void conStockYaNegativo_cambiarElPrecio_seGuarda() throws Exception {
        Usuario admin = crearAdmin();
        Producto producto = crearProducto(admin, 0);
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            em.createNativeQuery("UPDATE productos SET stock_actual = -3 WHERE id = " + producto.getId()).executeUpdate();
            em.getTransaction().commit();
        } finally {
            em.close();
        }
        Producto enPantalla = productoService.findById(producto.getId());
        enPantalla.setPrecioVenta(new BigDecimal("1200.00"));

        productoService.save(enPantalla, -3, admin);

        Producto enBase = productoService.findById(producto.getId());
        assertEquals(0, new BigDecimal("1200.00").compareTo(enBase.getPrecioVenta()));
        assertEquals(Integer.valueOf(-3), enBase.getStockActual());
    }

    /** Una categoría desactivada no se asigna en un alta; si el producto ya la tenía, se conserva. */
    @Test
    public void categoriaDesactivada_noSeAsignaEnElAlta_peroSeConservaAlEditar() throws Exception {
        Usuario admin = crearAdmin();
        Producto producto = crearProducto(admin, 0);
        Categoria categoria = new Categoria();
        categoria.setNombre("Bebidas Viejas");
        categoria.setActiva(true);
        CategoriaService categoriaService = new CategoriaService();
        categoria = categoriaService.save(categoria, admin);
        Producto conCategoria = productoService.findById(producto.getId());
        conCategoria.setCategoria(categoria);
        productoService.save(conCategoria, admin);
        // Dato heredado: la categoría quedó desactivada con el producto adentro (la regla de hoy
        // no deja desactivarla con productos activos, por eso se fuerza en la base).
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            em.createNativeQuery("UPDATE categorias SET activa = false WHERE id = " + categoria.getId()).executeUpdate();
            em.getTransaction().commit();
        } finally {
            em.close();
        }

        Producto nuevo = new Producto();
        nuevo.setNombre("Gaseosa Nueva");
        nuevo.setPrecioVenta(new BigDecimal("900.00"));
        nuevo.setPrecioCompra(new BigDecimal("500.00"));
        nuevo.setStockActual(0);
        nuevo.setActivo(true);
        nuevo.setCategoria(categoriaService.findById(categoria.getId()));
        try {
            productoService.save(nuevo, admin);
            fail("Una categoría desactivada no se asigna a un producto nuevo");
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("desactivada"));
        }

        Producto editado = productoService.findById(producto.getId());
        editado.setPrecioVenta(new BigDecimal("1100.00"));
        productoService.save(editado, admin);   // la conserva sin error
        assertEquals(categoria.getId(), productoService.findById(producto.getId()).getCategoria().getId());
    }

    /** El stock mínimo (aviso de reponer) no puede quedar por encima del máximo. */
    @Test
    public void stockMinimoMayorQueMaximo_rechaza_eIgual_acepta() throws Exception {
        Usuario admin = crearAdmin();
        Producto p = crearProducto(admin, 10);
        p.setStockMinimo(50);
        p.setStockMaximo(10);
        try {
            productoService.save(p, p.getStockActual(), admin);
            fail("Un mínimo de 50 con un máximo de 10 debía rechazarse");
        } catch (IllegalArgumentException esperado) {
            assertTrue(esperado.getMessage(), esperado.getMessage().contains("mínimo no puede ser mayor"));
        }
        p.setStockMinimo(10);
        productoService.save(p, p.getStockActual(), admin);
    }

    /** Categoría y precio de costo son obligatorios (decisión de Sofia); el proveedor no. */
    @Test
    public void sinCategoriaOConCostoCero_rechaza_ySinProveedor_acepta() throws Exception {
        Usuario admin = crearAdmin();
        Producto p = new Producto();
        p.setNombre("Chipa Obligatorios");
        p.setPrecioVenta(new BigDecimal("1200.00"));
        p.setPrecioCompra(new BigDecimal("700.00"));
        p.setStockActual(0);
        p.setControlaStock(true);
        p.setControlaVencimiento(false);
        p.setActivo(true);
        try {
            productoService.save(p, admin);
            fail("Sin categoría debía rechazarse");
        } catch (IllegalArgumentException esperado) {
            assertEquals("La categoría es obligatoria.", esperado.getMessage());
        }
        p.setCategoria(DatosDePrueba.categoria());
        p.setPrecioCompra(BigDecimal.ZERO);
        try {
            productoService.save(p, admin);
            fail("Con costo 0 debía rechazarse");
        } catch (IllegalArgumentException esperado) {
            assertTrue(esperado.getMessage(), esperado.getMessage().contains("costo es obligatorio"));
        }
        p.setPrecioCompra(new BigDecimal("700.00"));
        assertNotNull("Sin proveedor se guarda", productoService.save(p, admin).getId());
    }

    /**
     * Un producto que venció con el paso de los días se puede editar y dar de baja; lo que no
     * se puede es cargarle una fecha pasada nueva (diagnóstico R2-11).
     */
    @Test
    public void productoVencido_seEditaYSeDaDeBaja_peroNoAceptaOtraFechaPasada() throws Exception {
        Usuario admin = crearAdmin();
        Producto p = crearProducto(admin, 0);
        p.setControlaVencimiento(true);
        p.setFechaVencimiento(java.time.LocalDate.now().plusDays(3));
        productoService.save(p, p.getStockActual(), admin);
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            em.createNativeQuery("UPDATE productos SET fecha_vencimiento = DATEADD('DAY', -1, CURRENT_DATE) WHERE id = "
                + p.getId()).executeUpdate();
            em.getTransaction().commit();
        } finally {
            em.close();
        }

        Producto vencido = productoService.findById(p.getId());
        vencido.setPrecioVenta(new BigDecimal("1100.00"));
        productoService.save(vencido, vencido.getStockActual(), admin);           // cambiar el precio: se puede

        vencido = productoService.findById(p.getId());
        vencido.setActivo(false);
        productoService.save(vencido, vencido.getStockActual(), admin);           // darlo de baja: se puede
        assertFalse(productoService.findById(p.getId()).isActivo());

        vencido = productoService.findById(p.getId());
        vencido.setFechaVencimiento(java.time.LocalDate.now().minusDays(10));
        try {
            productoService.save(vencido, vencido.getStockActual(), admin);
            fail("Cargar otra fecha pasada debía rechazarse");
        } catch (IllegalArgumentException esperado) {
            assertTrue(esperado.getMessage(), esperado.getMessage().contains("anterior a hoy"));
        }
    }

    /** Lo último que quedó en Logs para la edición de un producto. */
    private String ultimaEdicionEnLogs() {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return (String) em.createNativeQuery("SELECT valores_nuevos FROM auditoria WHERE accion = 'EDITAR_PRODUCTO' "
                + "ORDER BY id DESC").setMaxResults(1).getSingleResult();
        } finally {
            em.close();
        }
    }

    /** Al editar, Logs dice qué cambió y de cuánto a cuánto (diagnóstico R2-15). */
    @Test
    public void editar_dejaEnLogsElAntesYElAhoraDeLoQueCambio() throws Exception {
        Usuario admin = crearAdmin();
        Producto p = crearProducto(admin, 10);
        p.setPrecioVenta(new BigDecimal("1100.00"));
        p.setStockActual(15);
        productoService.save(p, 10, admin);

        String detalle = ultimaEdicionEnLogs();
        assertTrue(detalle, detalle.contains("Precio venta: $1.000,00 → $1.100,00"));
        assertTrue(detalle, detalle.contains("Stock: 10 → 15"));
        assertFalse("Lo que no cambió no se repite: " + detalle, detalle.contains("Costo:"));

        productoService.save(productoService.findById(p.getId()), 15, admin);
        assertTrue(ultimaEdicionEnLogs(), ultimaEdicionEnLogs().endsWith("sin cambios"));
    }
}
