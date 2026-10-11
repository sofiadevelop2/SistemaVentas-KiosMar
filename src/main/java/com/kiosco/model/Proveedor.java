package com.kiosco.model;

import javax.persistence.*;
import java.time.LocalDateTime;
import org.hibernate.Hibernate;

/**
 * Proveedor al que el kiosco le compra mercadería: nombre, CUIT (clave única de
 * identificación tributaria en Argentina), datos de contacto y marca de activo.
 *
 * <ul>
 *   <li>Entidad JPA (Java Persistence API: guarda objetos Java como filas de tabla)
 *       mapeada a {@code proveedores}. Colabora con {@link Producto} (cada producto puede
 *       tener un proveedor habitual) y {@link Compra} (cada compra se hace a un proveedor).</li>
 *   <li>{@code ProveedorService} valida el alta y la edición (nombre, CUIT válido y sin
 *       duplicar, teléfono, email), exige el permiso de gestión de proveedores y deja
 *       registro en la auditoría.</li>
 *   <li>Un proveedor inactivo (baja lógica) no puede recibir compras nuevas. Si ya tiene compras
 *       o productos asignados no se puede eliminar, solo desactivar, para no perder el historial.</li>
 * </ul>
 */
@Entity
@Table(name = "proveedores")
public class Proveedor {

    // Clave primaria; la genera la base (autoincremental, IDENTITY).
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    // Razón social o nombre con que se conoce al proveedor. Obligatorio.
    @Column(name = "nombre", nullable = false, length = 150)
    private String nombre;

    // CUIT (hasta 13 caracteres; el service lo normaliza al formato XX-XXXXXXXX-X). Se valida y no puede repetirse.
    @Column(name = "cuit", length = 13)
    private String cuit;

    // Teléfono de contacto.
    @Column(name = "telefono", length = 20)
    private String telefono;

    // Correo electrónico de contacto.
    @Column(name = "email", length = 100)
    private String email;

    // Domicilio del proveedor (texto libre).
    @Column(name = "direccion", columnDefinition = "TEXT")
    private String direccion;

    @Column(name = "activo")
    // Un proveedor nuevo arranca activo, igual que el valor por defecto de la columna.
    private Boolean activo = true;

    // Momento en que la base insertó la fila; la completa la base y JPA nunca la escribe.
    @Column(name = "fecha_creacion", insertable = false, updatable = false)
    private LocalDateTime fechaCreacion;

    /** Constructor vacío que exige JPA para poder crear el objeto al leer de la base. */
    public Proveedor() {}

    /** Proveedor con solo id y nombre; sirve para referenciarlo (por ejemplo, en listas o combos) sin cargar el resto. */
    public Proveedor(Integer id, String nombre) {
        this.id = id;
        this.nombre = nombre;
    }

    // ── Getters y Setters ────────────────────────────────────────────────────

    public Integer getId() { return id; }
    public void setId(Integer id) { this.id = id; }

    public String getNombre() { return nombre; }
    public void setNombre(String nombre) { this.nombre = nombre; }

    public String getCuit() { return cuit; }
    public void setCuit(String cuit) { this.cuit = cuit; }

    public String getTelefono() { return telefono; }
    public void setTelefono(String telefono) { this.telefono = telefono; }

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }

    public String getDireccion() { return direccion; }
    public void setDireccion(String direccion) { this.direccion = direccion; }

    /** Null-safe: la columna admite NULL, y un proveedor sin marca no está activo. */
    public boolean isActivo() { return activo != null && activo; }
    public void setActivo(boolean activo) { this.activo = activo; }

    public LocalDateTime getFechaCreacion() { return fechaCreacion; }
    public void setFechaCreacion(LocalDateTime fechaCreacion) { this.fechaCreacion = fechaCreacion; }

    /** Devuelve el nombre (o texto vacío si no tiene); así se muestra el proveedor en listas y combos. */
    @Override
    public String toString() { return nombre != null ? nombre : ""; }

    /**
     * Igualdad por id de base. Se usa Hibernate.getClass() para que un proxy LAZY
     * (subclase generada) sea igual a la instancia real de la misma fila. Con id
     * null (entidad aún no persistida) sólo es igual a sí misma.
     */
    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || Hibernate.getClass(this) != Hibernate.getClass(o)) return false;
        Integer otroId = ((Proveedor) o).getId();
        return id != null && id.equals(otroId);
    }

    /**
     * Constante por clase, a propósito: si dependiera del id cambiaría al persistir
     * (null -> valor) y la entidad se perdería dentro de un HashSet. Se usa la clase
     * literal porque getClass() de un proxy daría otro hash.
     */
    @Override
    public int hashCode() {
        return Proveedor.class.hashCode();
    }
}
