package com.kiosco.service;

import com.kiosco.constants.Permisos;
import com.kiosco.model.Rol;
import com.kiosco.model.Usuario;
import com.kiosco.infra.HibernateUtil;
import com.kiosco.infra.PermissionManager;

import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import javax.persistence.EntityManager;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.Assert.*;

/**
 * Pruebas de la matriz de permisos: qué puede hacer cada rol del sistema
 * (ADMINISTRADOR, VENDEDOR y ENCARGADO).
 *
 * <p>Qué se verifica:</p>
 * <ul>
 *   <li>Que lo que responde {@code PermissionManager} para cada combinación rol/permiso
 *       coincide con la matriz esperada, que es una copia 1:1 de los
 *       {@code INSERT INTO roles_permisos} de {@code database/schema.sql}. Si cambia qué
 *       rol tiene qué permiso y este test no se actualiza junto con {@code schema.sql}, falla:
 *       es la señal de que ambos divergieron.</li>
 *   <li>Que cada constante de {@code Permisos} existe con el mismo nombre en la tabla
 *       {@code permisos}.</li>
 *   <li>Que la caché de permisos de {@code PermissionManager} se puede invalidar.</li>
 * </ul>
 *
 * <p>Escenario: H2 es una base de datos en memoria que reemplaza a MySQL en las pruebas
 * (se activa con {@code kiosco.env=test}). Los roles y permisos son los reales de la
 * carga inicial. Cada test crea sus propios usuarios, uno por rol.</p>
 */
public class PermissionMatrixTest {

    /** Id del rol ADMINISTRADOR en la carga inicial. */
    private static final int ADMINISTRADOR = 1;
    /** Id del rol VENDEDOR en la carga inicial. */
    private static final int VENDEDOR = 2;
    /** Id del rol ENCARGADO en la carga inicial. */
    private static final int ENCARGADO = 3;

    /** Hace que {@code HibernateUtil} se conecte a H2 (memoria) en lugar de MySQL. */
    @BeforeClass
    public static void activarH2() {
        System.setProperty("kiosco.env", "test");
    }

    /**
     * Borra los usuarios (y los datos que dependen de ellos) antes de cada test, para que
     * los usuarios de cada prueba se creen desde cero.
     */
    @Before
    public void limpiarUsuarios() {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            // Limpia también lo que hayan dejado otras clases de test en la misma
            // base H2 en memoria (Surefire no garantiza el orden de ejecución entre
            // clases y comparten la JVM): por ejemplo, CajaServiceTest y
            // VentaServiceDevolucionTest dejan caja_movimientos/caja_turnos atados al
            // último usuario que crean, y sin esto el DELETE FROM usuarios de abajo
            // falla por clave foránea (FK).
            em.createNativeQuery("DELETE FROM auditoria").executeUpdate();
            em.createNativeQuery("DELETE FROM venta_pagos").executeUpdate();
            em.createNativeQuery("DELETE FROM cc_movimientos").executeUpdate();
            em.createNativeQuery("DELETE FROM venta_detalles").executeUpdate();
            em.createNativeQuery("DELETE FROM ventas").executeUpdate();
            em.createNativeQuery("DELETE FROM caja_movimientos").executeUpdate();
            em.createNativeQuery("DELETE FROM caja_turnos").executeUpdate();
            em.createNativeQuery("DELETE FROM usuarios").executeUpdate();
            em.getTransaction().commit();
        } finally {
            em.close();
        }
        // La caché de permisos de PermissionManager se indexa por id de usuario. Como H2
        // asigna ids nuevos (AUTO_INCREMENT) a cada usuario creado, ningún test hereda
        // permisos cacheados de otro.
    }

    /** Crea y guarda un usuario activo con el rol indicado (el hash de clave es de relleno). */
    private Usuario crearUsuario(int rolId, String username) {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            Rol rol = em.find(Rol.class, rolId);
            Usuario u = new Usuario();
            u.setUsername(username);
            u.setPasswordHash("$2a$10$abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQ");
            u.setNombre("Test");
            u.setApellido(username);
            u.setRol(rol);
            u.setActivo(true);
            em.persist(u);
            em.getTransaction().commit();
            return u;
        } finally {
            em.close();
        }
    }

    /**
     * Matriz real copiada de los INSERT INTO roles_permisos de
     * database/schema.sql. true = el rol tiene ese permiso.
     *
     * @return para cada permiso, un arreglo de tres valores en el orden
     *         {ADMINISTRADOR, VENDEDOR, ENCARGADO}
     */
    private static Map<String, boolean[]> matrizEsperada() {
        // Orden de las 3 posiciones: {ADMINISTRADOR, VENDEDOR, ENCARGADO}
        Map<String, boolean[]> m = new HashMap<>();
        m.put(Permisos.CAJA_APERTURA_CIERRE,       new boolean[]{true,  true,  true});
        m.put(Permisos.CAJA_MOVIMIENTOS,           new boolean[]{true,  true,  true});
        m.put(Permisos.CAJA_REPORTES,              new boolean[]{true,  false, true});
        m.put(Permisos.VENTAS_NUEVA,               new boolean[]{true,  true,  true});
        m.put(Permisos.VENTAS_ANULAR,              new boolean[]{true,  false, true});
        m.put(Permisos.VENTAS_HISTORIAL,           new boolean[]{true,  true,  true});
        m.put(Permisos.PRODUCTOS_GESTION,          new boolean[]{true,  false, true});
        m.put(Permisos.PRODUCTOS_PRECIOS,          new boolean[]{true,  false, false});
        m.put(Permisos.PRODUCTOS_STOCK,            new boolean[]{true,  true,  true});
        m.put(Permisos.CATEGORIAS_GESTION,         new boolean[]{true,  false, true});
        m.put(Permisos.COMPRAS_NUEVA,               new boolean[]{true,  false, true});
        m.put(Permisos.COMPRAS_HISTORIAL,          new boolean[]{true,  false, true});
        m.put(Permisos.PROVEEDORES_GESTION,        new boolean[]{true,  false, true});
        m.put(Permisos.CUENTAS_PAGAR,              new boolean[]{true,  false, false});
        m.put(Permisos.CLIENTES_GESTION,           new boolean[]{true,  true,  true});
        m.put(Permisos.REPORTES_VER,               new boolean[]{true,  false, true});
        m.put(Permisos.REPORTES_EXPORTAR,          new boolean[]{true,  false, true});
        m.put(Permisos.USUARIOS_GESTION,           new boolean[]{true,  false, false});
        m.put(Permisos.ROLES_GESTION,              new boolean[]{true,  false, false});
        m.put(Permisos.AUDITORIA_VER,              new boolean[]{true,  false, true});
        m.put(Permisos.CONFIGURACION_SISTEMA,      new boolean[]{true,  false, false});
        m.put(Permisos.DEVOLVER_VENTAS,            new boolean[]{true,  true,  true});
        m.put(Permisos.COMPRAS_ANULAR,             new boolean[]{true,  false, false});
        m.put(Permisos.CUENTAS_CORRIENTES_GESTION, new boolean[]{true,  false, true});
        m.put(Permisos.CLIENTES_ELIMINAR,          new boolean[]{true,  false, true});
        return m;
    }

    /**
     * Compara, permiso por permiso y rol por rol, la matriz esperada con lo que responde
     * {@code PermissionManager.hasPermission}. Acumula todas las diferencias en un solo
     * mensaje para ver de una vez qué permisos divergen, en lugar de frenar en el primero.
     * Importa porque los permisos protegen acciones sensibles (anular ventas, ver caja,
     * gestionar usuarios): una diferencia significa que alguien podría hacer de más o de menos.
     */
    @Test
    public void matrizDePermisos_administradorVendedorEncargado_coincideConSchemaSql() throws Exception {
        Usuario admin = crearUsuario(ADMINISTRADOR, "matriz_admin");
        Usuario vendedor = crearUsuario(VENDEDOR, "matriz_vendedor");
        Usuario encargado = crearUsuario(ENCARGADO, "matriz_encargado");

        PermissionManager pm = PermissionManager.getInstance();
        StringBuilder fallas = new StringBuilder();

        for (Map.Entry<String, boolean[]> fila : matrizEsperada().entrySet()) {
            String permiso = fila.getKey();
            boolean[] esperado = fila.getValue();

            boolean[] real = {
                pm.hasPermission(admin, permiso),
                pm.hasPermission(vendedor, permiso),
                pm.hasPermission(encargado, permiso)
            };

            String[] roles = {"ADMINISTRADOR", "VENDEDOR", "ENCARGADO"};
            for (int i = 0; i < 3; i++) {
                if (esperado[i] != real[i]) {
                    fallas.append(String.format(
                        "%s / %s: esperado=%s real=%s%n", permiso, roles[i], esperado[i], real[i]));
                }
            }
        }

        assertEquals("Divergencias entre la matriz real (schema.sql) y PermissionManager:\n" + fallas,
            "", fallas.toString());
    }

    /**
     * Todo permiso declarado en Permisos.java existe en la tabla `permisos`
     * con el mismo nombre exacto (un error de tipeo como "ANULAR_VENTAS" en vez de
     * "VENTAS_ANULAR" haría que el permiso nunca se otorgue). Si hay una
     * constante sin su fila correspondiente en la base, este test lo detecta.
     * Las constantes se leen por reflexión (recorriendo los campos estáticos de tipo
     * texto), así que no hace falta mantener una lista a mano.
     */
    @Test
    public void todosLosPermisosDeclarados_existenEnLaTablaPermisos() throws Exception {
        Set<String> declarados = new HashSet<>();
        for (Field f : Permisos.class.getDeclaredFields()) {
            if (Modifier.isStatic(f.getModifiers()) && f.getType() == String.class) {
                declarados.add((String) f.get(null));
            }
        }

        EntityManager em = HibernateUtil.getEntityManager();
        Set<String> enBD;
        try {
            @SuppressWarnings("unchecked")
            java.util.List<Object> filas = em.createNativeQuery("SELECT nombre FROM permisos").getResultList();
            enBD = new HashSet<>();
            for (Object o : filas) enBD.add(o.toString());
        } finally {
            em.close();
        }

        Set<String> faltantes = new HashSet<>(declarados);
        faltantes.removeAll(enBD);
        assertTrue("Permisos declarados en Permisos.java sin fila en la tabla `permisos`: " + faltantes,
            faltantes.isEmpty());
    }

    /**
     * PermissionManager cachea los permisos por usuario 5 minutos. Este test
     * prueba la MECÁNICA del caché (que existe y que invalidateUserCache lo
     * limpia), sin esperar los 5 minutos reales: cambia el rol del usuario
     * en la BD por fuera de UsuarioService (para no disparar la invalidación
     * automática que ya hace UsuarioService.save()), confirma que
     * hasPermission() todavía responde con los permisos VIEJOS (la caché no
     * se enteró), y recién después de invalidateUserCache() confirma que
     * responde con los NUEVOS.
     */
    @Test
    public void invalidateUserCache_reflejaCambioDeRolAntesDeQueExpireElTTL() throws Exception {
        Usuario u = crearUsuario(VENDEDOR, "cache_test");
        PermissionManager pm = PermissionManager.getInstance();

        // VENDEDOR no tiene USUARIOS_GESTION — primera llamada, puebla la caché.
        assertFalse(pm.hasPermission(u, Permisos.USUARIOS_GESTION));

        // Cambio de rol "por izquierda" (UPDATE directo, no UsuarioService.save())
        // para poder probar el caso en el que la caché queda desactualizada.
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            em.createNativeQuery("UPDATE usuarios SET rol_id = :rol WHERE id = :id")
                .setParameter("rol", ADMINISTRADOR)
                .setParameter("id", u.getId())
                .executeUpdate();
            em.getTransaction().commit();
        } finally {
            em.close();
        }

        assertFalse("La caché todavía no expiró (TTL 5 min): debe seguir devolviendo el permiso VIEJO",
            pm.hasPermission(u, Permisos.USUARIOS_GESTION));

        pm.invalidateUserCache(u.getId());

        assertTrue("Después de invalidar, tiene que reflejar el rol nuevo (ahora ADMINISTRADOR)",
            pm.hasPermission(u, Permisos.USUARIOS_GESTION));
    }
}
