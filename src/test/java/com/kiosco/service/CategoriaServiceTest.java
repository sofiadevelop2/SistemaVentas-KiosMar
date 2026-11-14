package com.kiosco.service;

import com.kiosco.constants.SinPermisoException;
import com.kiosco.infra.HibernateUtil;
import com.kiosco.model.Categoria;
import com.kiosco.model.Producto;
import com.kiosco.model.Rol;
import com.kiosco.model.Usuario;

import org.junit.BeforeClass;
import org.junit.Test;

import javax.persistence.EntityManager;
import java.math.BigDecimal;

import static org.junit.Assert.*;

/**
 * Reglas de {@code CategoriaService}: nombre obligatorio y sin repetir, no desactivar con
 * productos activos, no borrar con productos y permiso de gestión. Usan H2 en memoria, con
 * nombres únicos por test en lugar de vaciar tablas que otros tests llenan.
 */
public class CategoriaServiceTest {

    private static final int ROL_ADMIN = 1;
    private static final int ROL_VENDEDOR = 2;

    private final CategoriaService categoriaService = new CategoriaService();

    @BeforeClass
    public static void activarH2() {
        System.setProperty("kiosco.env", "test");
    }


    private Usuario crearUsuario(int rolId, String username) {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            Usuario u = new Usuario();
            u.setUsername(username + "_" + System.nanoTime());
            u.setPasswordHash("$2a$10$abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQ");
            u.setNombre("Test");
            u.setApellido(username);
            u.setRol(em.find(Rol.class, rolId));
            u.setActivo(true);
            em.persist(u);
            em.getTransaction().commit();
            return u;
        } finally {
            em.close();
        }
    }

    /** Sufijo propio de cada test: la base H2 se comparte con el resto de la suite. */
    /** Sufijo en letras para que los nombres no choquen entre tests (una categoría no admite números). */
    private final String sufijo = " " + Long.toString(System.nanoTime(), 26).chars()
        .mapToObj(c -> String.valueOf((char) (Character.isDigit(c) ? 'a' + (c - '0') : c + 10)))
        .collect(java.util.stream.Collectors.joining());

    private Categoria crearCategoria(String nombre, Usuario admin) throws Exception {
        Categoria c = new Categoria();
        c.setNombre(nombre.isBlank() ? nombre : nombre + sufijo);
        c.setActiva(true);
        return categoriaService.save(c, admin);
    }

    private void crearProducto(Categoria categoria, boolean activo) {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            Producto p = new Producto();
            p.setNombre("Producto de " + categoria.getNombre() + (activo ? "" : " (baja)"));
            p.setCodigoBarras("C" + System.nanoTime());
            p.setPrecioVenta(new BigDecimal("100.00"));
            p.setStockActual(0);
            p.setCategoria(em.find(Categoria.class, categoria.getId()));
            p.setActivo(activo);
            em.persist(p);
            em.getTransaction().commit();
        } finally {
            em.close();
        }
    }

    @Test
    public void save_sinNombre_rechaza() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_cat1");
        try {
            crearCategoria("   ", admin);
            fail("Una categoría sin nombre no se guarda");
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage().contains("obligatorio"));
        }
    }

    @Test
    public void save_nombreRepetidoSinImportarMayusculas_rechaza() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_cat2");
        crearCategoria("Bebidas", admin);
        try {
            crearCategoria("BEBIDAS", admin);
            fail("No puede haber dos categorías con el mismo nombre");
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage().contains("Ya existe"));
        }
    }

    @Test
    public void desactivar_conProductoActivo_rechaza_yConProductosDeBaja_permite() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_cat3");
        Categoria conActivo = crearCategoria("Golosinas", admin);
        crearProducto(conActivo, true);
        try {
            categoriaService.cambiarEstado(conActivo.getId(), false, admin);
            fail("Con un producto activo no se desactiva");
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage().contains("productos activos"));
        }

        Categoria soloBajas = crearCategoria("Limpieza", admin);
        crearProducto(soloBajas, false);
        categoriaService.cambiarEstado(soloBajas.getId(), false, admin);
        assertFalse(categoriaService.findById(soloBajas.getId()).isActiva());
    }

    @Test
    public void eliminar_conProductosAunqueEstenDeBaja_rechaza() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_cat4");
        Categoria categoria = crearCategoria("Almacén", admin);
        crearProducto(categoria, false);
        try {
            categoriaService.delete(categoria.getId(), admin);
            fail("Con productos asociados no se borra: se desactiva");
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage().contains("productos asociados"));
        }
        assertNotNull(categoriaService.findById(categoria.getId()));
    }

    @Test(expected = SinPermisoException.class)
    public void vendedor_noGestionaCategorias() throws Exception {
        Usuario vendedor = crearUsuario(ROL_VENDEDOR, "vend_cat");
        Categoria c = new Categoria();
        c.setNombre("Sin permiso");
        categoriaService.save(c, vendedor);
    }

    @Test
    public void findActivas_noOfreceLasDesactivadas() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_cat5");
        Categoria activa = crearCategoria("Para elegir", admin);
        Categoria deBaja = crearCategoria("De baja", admin);
        categoriaService.cambiarEstado(deBaja.getId(), false, admin);

        java.util.List<Categoria> activas = categoriaService.findActivas();
        assertTrue(activas.contains(activa));
        assertFalse("Una categoría desactivada no se ofrece para elegir", activas.contains(deBaja));
    }

    @Test
    public void desactivarPorLaFicha_conProductoActivo_rechaza() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_cat6");
        Categoria categoria = crearCategoria("En uso", admin);
        crearProducto(categoria, true);
        categoria.setActiva(false);   // destildar "Activa" en la ficha
        try {
            categoriaService.save(categoria, admin);
            fail("Por la ficha tampoco se desactiva una categoría con productos activos");
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage().contains("productos activos"));
        }
        assertTrue(categoriaService.findById(categoria.getId()).isActiva());
    }

    /** El nombre de una categoría lleva solo letras y al menos 2 (decisión de Sofia). */
    @Test
    public void save_nombreSinLetrasSuficientes_rechaza_yConAcentosYEspacios_acepta() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_cat_letras");
        for (String malo : new String[] {"12345", "x", "@@##!!", "Bebidas 2"}) {
            Categoria c = new Categoria();
            c.setNombre(malo);   // sin el sufijo del ayudante: se prueba el nombre tal cual
            c.setActiva(true);
            try {
                categoriaService.save(c, admin);
                fail("Debía rechazar la categoría '" + malo + "'");
            } catch (IllegalArgumentException esperado) {
                // correcto
            }
        }
        assertNotNull(crearCategoria("Lácteos y Fiambres", admin).getId());
    }
}
