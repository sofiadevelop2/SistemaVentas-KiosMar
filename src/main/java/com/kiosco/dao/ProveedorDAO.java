package com.kiosco.dao;

import com.kiosco.model.Proveedor;
import com.kiosco.infra.HibernateUtil;

import javax.persistence.EntityManager;
import java.sql.SQLException;
import java.util.List;

/**
 * DAO (objeto de acceso a datos: la clase que habla con la base) de los proveedores, es
 * decir, las empresas o personas a las que el kiosco le compra mercadería. Lo usan
 * {@code ProveedorService} y {@code CompraService}.
 *
 * <ul>
 *   <li>Usa JPA (Java Persistence API) con un EntityManager, la sesión de trabajo con la
 *       base. Cada método abre el suyo y lo cierra siempre en el {@code finally}.</li>
 *   <li>Los errores de JPA se envuelven en {@code SQLException}, para que quien llama
 *       maneje un solo tipo de error de base de datos.</li>
 *   <li>Las escrituras van en su propia transacción (confirmar todo o nada): si falla se
 *       hace rollback, es decir, se deshace lo hecho hasta ese punto.</li>
 *   <li>Incluye consultas de verificación (nombre o CUIT repetido, historial, compras
 *       pendientes) que el service usa para validar antes de guardar, dar de baja o
 *       borrar. Los permisos y las reglas de negocio están en el service, no acá.</li>
 * </ul>
 */
public class ProveedorDAO {

    /** Todos los proveedores (activos o no), ordenados por nombre. */
    public List<Proveedor> findAll() throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.createQuery(
                "SELECT p FROM Proveedor p ORDER BY p.nombre", Proveedor.class
            ).getResultList();
        } catch (Exception e) {
            throw new SQLException("Error en findAll proveedores: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * Búsqueda por texto libre: devuelve los proveedores donde el filtro aparece en el
     * nombre, el CUIT (Clave Única de Identificación Tributaria, el número fiscal en
     * Argentina), el teléfono, el email o la dirección ({@code LIKE %filtro%}). Ordenados
     * por nombre. El filtro viaja como parámetro de la consulta, no pegado al texto.
     *
     * @param filtro texto a buscar en cualquiera de esos campos
     * @throws SQLException si falla la consulta
     */
    public List<Proveedor> findByFiltro(String filtro) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            String patron = "%" + filtro + "%";
            return em.createQuery(
                "SELECT p FROM Proveedor p WHERE " +
                "p.nombre LIKE :patron OR p.cuit LIKE :patron OR p.telefono LIKE :patron " +
                "OR p.email LIKE :patron OR p.direccion LIKE :patron " +
                "ORDER BY p.nombre", Proveedor.class
            ).setParameter("patron", patron).getResultList();
        } catch (Exception e) {
            throw new SQLException("Error en findByFiltro proveedores: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * Busca un proveedor por id.
     *
     * @return el proveedor, o null si no existe ese id.
     * @throws SQLException si falla la consulta
     */
    public Proveedor findById(Integer id) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.find(Proveedor.class, id);
        } catch (Exception e) {
            throw new SQLException("Error en findById proveedor: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * Crea (si no tiene id) o actualiza el proveedor; deja el id generado en el objeto
     * recibido. Todo en una transacción propia.
     *
     * <p>Si es nuevo se inserta con {@code persist}, que deja al mismo objeto recibido como
     * entidad gestionada y por eso recibe el id. Si ya tiene id se usa {@code merge}, que
     * copia sus datos sobre la fila existente. Este método no valida duplicados: eso lo
     * hace el service con {@link #existeNombre} y {@link #existeCUIT}.</p>
     *
     * @param p proveedor a guardar
     * @throws SQLException si falla el guardado; antes se hace rollback
     */
    public void save(Proveedor p) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            if (p.getId() == null) {
                em.persist(p);
                em.flush();          // asigna el id generado al objeto recibido
            } else {
                // Solo los datos de la ficha, sobre la fila actual. No se usa em.merge(): copiaría
                // el objeto de la pantalla tal como estaba al abrirla.
                Proveedor enBase = em.find(Proveedor.class, p.getId());
                if (enBase == null) throw new IllegalArgumentException("El proveedor ya no existe.");
                enBase.setNombre(p.getNombre());
                enBase.setCuit(p.getCuit());
                enBase.setTelefono(p.getTelefono());
                enBase.setEmail(p.getEmail());
                enBase.setDireccion(p.getDireccion());
                enBase.setActivo(p.isActivo());
            }
            em.getTransaction().commit();
        } catch (Exception e) {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw new SQLException("Error al guardar proveedor: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * Elimina físicamente al proveedor (borrado real de la fila). El service verifica antes
     * que no tenga historial ({@link #tieneHistorial}); este método no lo controla, y si
     * hubiera compras o productos que lo referencian la base rechazaría el borrado. Si no
     * existe el id, no hace nada.
     *
     * @param id id del proveedor
     * @throws SQLException si falla el borrado; antes se hace rollback
     */
    public void delete(Integer id) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            Proveedor p = em.find(Proveedor.class, id);
            if (p != null) em.remove(p);
            em.getTransaction().commit();
        } catch (Exception e) {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw new SQLException("Error al eliminar proveedor: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * Busca proveedores por texto; equivale a {@link #findByFiltro(String)}: delega en él y
     * busca también en CUIT, teléfono, email y dirección.
     */
    public List<Proveedor> findByName(String nombre) throws SQLException {
        return findByFiltro(nombre);
    }

    // -----------------------------------------------------------------
    // VALIDACIÓN Y VERIFICACIÓN
    // -----------------------------------------------------------------

    /**
     * Indica si ya existe un proveedor con ese nombre, sin distinguir mayúsculas y sin
     * espacios en los extremos. Evita cargar dos veces al mismo proveedor.
     *
     * @param nombre    nombre a verificar
     * @param idExcluir id que NO cuenta como duplicado, al editar; null al crear.
     * @return {@code true} si hay al menos otro proveedor con ese nombre
     * @throws SQLException si falla la consulta
     */
    public boolean existeNombre(String nombre, Integer idExcluir) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            String jpql = idExcluir == null
                ? "SELECT COUNT(p) FROM Proveedor p WHERE LOWER(p.nombre) = LOWER(:nombre)"
                : "SELECT COUNT(p) FROM Proveedor p WHERE LOWER(p.nombre) = LOWER(:nombre) AND p.id <> :id";
            var q = em.createQuery(jpql, Long.class).setParameter("nombre", nombre.trim());
            if (idExcluir != null) q.setParameter("id", idExcluir);
            return q.getSingleResult() > 0;
        } catch (Exception e) {
            throw new SQLException("Error en existeNombre proveedor: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * Indica si ya existe un proveedor con ese CUIT. Compara sin guiones, con consulta
     * nativa para poder usar REPLACE sobre la columna: así "20-12345678-9" y
     * "20123456789" se consideran el mismo número, sin importar cómo se haya tipeado o
     * guardado.
     *
     * @param cuit      CUIT a verificar, con o sin guiones
     * @param idExcluir id que NO cuenta como duplicado, al editar; null al crear.
     * @return {@code true} si hay al menos otro proveedor con ese CUIT
     * @throws SQLException si falla la consulta
     */
    public boolean existeCUIT(String cuit, Integer idExcluir) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            String sql = "SELECT COUNT(*) FROM proveedores WHERE REPLACE(cuit, '-', '') = ?"
                + (idExcluir != null ? " AND id <> ?" : "");
            var q = em.createNativeQuery(sql).setParameter(1, cuit.replaceAll("[-]", ""));
            if (idExcluir != null) q.setParameter(2, idExcluir);
            return ((Number) q.getSingleResult()).longValue() > 0;
        } catch (Exception e) {
            throw new SQLException("Error en existeCUIT proveedor: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * Si el proveedor tiene algo que impida borrarlo: compras registradas o
     * productos asignados.
     *
     * Son exactamente las dos tablas con FK hacia proveedores, ambas con
     * DELETE_RULE = NO ACTION. Hay que mirar ambas: un proveedor con productos cargados
     * y ninguna compra todavía (secuencia normal: se da de alta el proveedor, se cargan
     * sus productos y se le compra después) no se puede borrar, porque la base
     * rechazaría el borrado por la clave foránea.
     *
     * A diferencia de {@link ProductoDAO#delete}, acá no hay nada que limpiar
     * antes de borrar: un producto asignado no es un registro derivado del
     * proveedor, es otra entidad viva. Corresponde bloquear el borrado.
     *
     * @param proveedorId id del proveedor
     * @return {@code true} si tiene al menos una compra o un producto asignado
     * @throws SQLException si falla la consulta
     */
    public boolean tieneHistorial(Integer proveedorId) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            // 1) Compras registradas a este proveedor.
            long compras = em.createQuery(
                "SELECT COUNT(c) FROM Compra c WHERE c.proveedor.id = :id", Long.class)
                .setParameter("id", proveedorId)
                .getSingleResult();
            if (compras > 0) return true;

            // 2) Si no hay compras, productos que lo tienen asignado.
            return em.createQuery(
                "SELECT COUNT(p) FROM Producto p WHERE p.proveedor.id = :id", Long.class)
                .setParameter("id", proveedorId)
                .getSingleResult() > 0;
        } catch (Exception e) {
            throw new SQLException("Error en tieneHistorial proveedor: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * Si el proveedor tiene compras en estado PENDIENTE (pedidas pero cuyo stock todavía
     * no se recibió). El service lo consulta para decidir si se lo puede dar de baja.
     *
     * @param proveedorId id del proveedor
     * @return {@code true} si hay al menos una compra pendiente
     * @throws SQLException si falla la consulta
     */
    public boolean tieneComprasPendientes(Integer proveedorId) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.createQuery(
                "SELECT COUNT(c) FROM Compra c WHERE c.proveedor.id = :id AND c.estadoCompra = 'PENDIENTE'", Long.class)
                .setParameter("id", proveedorId)
                .getSingleResult() > 0;
        } catch (Exception e) {
            throw new SQLException("Error en tieneComprasPendientes proveedor: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * Activa o desactiva al proveedor (baja lógica: la fila se conserva y solo cambia el
     * indicador {@code activo}, así se mantiene su historial de compras). Si no existe el
     * id, no hace nada.
     *
     * @param proveedorId id del proveedor
     * @param activar     {@code true} para activarlo, {@code false} para darlo de baja
     * @throws SQLException si falla el guardado; antes se hace rollback
     */
    public void cambiarEstado(Integer proveedorId, boolean activar) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            Proveedor p = em.find(Proveedor.class, proveedorId);
            if (p != null) p.setActivo(activar);
            em.getTransaction().commit();
        } catch (Exception e) {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw new SQLException("Error en cambiarEstado proveedor: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }
}
