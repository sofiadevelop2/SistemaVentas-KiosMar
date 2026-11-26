package com.kiosco.model;

import javax.persistence.*;
import java.time.LocalDateTime;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// REPRESENTA un proveedor: a quien el kiosco le compra.
//
// Ej: Distribuidora Norte, CUIT 20-12345678-6.
// Tiene nombre, CUIT, contacto y la marca "activo". Dado de baja no recibe compras nuevas; con
// compras o productos no se puede borrar. Las reglas están en ProveedorService. Tabla: proveedores.
//
// Quién lo usa:
//   - ProductoDAO, ProveedorDAO (lee y guarda en la base).
//   - CompraService, ProductoService, ProveedorService.
//   - pantallas: CuentasPagarFrame, DetalleCompraDialog, ExportacionFrame y otras.
//   - otras clases del modelo: Compra, Producto.
//
// PALABRAS QUE VAS A VER ACÁ
// - @Entity: "esta clase es una tabla de la base". Cada objeto = una fila.
// - Hibernate / JPA: la herramienta que pasa estos objetos a filas de la base, y al revés.
// - @Table(name = "..."): el nombre de la tabla en MySQL.
// - @Column(name = "..."): a qué columna de la tabla va este dato. nullable = false → obligatorio; length → largo máximo.
// - insertable / updatable = false: ese dato lo pone la base, Java no lo escribe.
// - extends EntidadBase: hereda el id (el número único) de EntidadBase.
// - LocalDateTime: fecha y hora. LocalDate: solo fecha.
// - Boolean (con mayúscula): sí / no / vacío (null). boolean (minúscula): solo sí / no.
// - get... / set...: leer / cambiar un dato del objeto (getNombre, setNombre).
// - toString(): cómo se ve el objeto como texto (por ejemplo, en un combo).
// - @SuppressWarnings("unused"): "no avisar que no se usa" (el dato está para que la clase sea igual a la tabla).
// - null: "nada" (no hay valor).
// ═══════════════════════════════════════════════════════════════════════════════
@Entity
@Table(name = "proveedores")
public class Proveedor extends EntidadBase {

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

    // Momento en que la base insertó la fila; la completa la base y Java nunca la escribe.
    // Nadie lo lee en Java: está para que la clase sea igual a la tabla (lo llena la base).
    @SuppressWarnings("unused")
    @Column(name = "fecha_creacion", insertable = false, updatable = false)
    private LocalDateTime fechaCreacion;

    // Constructor vacío: lo usa Hibernate para armar el objeto cuando lee una fila de la base.
    public Proveedor() {}

    // Proveedor con solo id y nombre; sirve para referenciarlo (por ejemplo, en listas o combos) sin cargar el resto.
    public Proveedor(Integer id, String nombre) {
        setId(id);
        this.nombre = nombre;
    }

    // ── Getters y Setters ────────────────────────────────────────────────────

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

    // Seguro si está vacío: la columna admite NULL, y un proveedor sin marca no está activo.
    public boolean isActivo() { return activo != null && activo; }
    public void setActivo(boolean activo) { this.activo = activo; }

    // Devuelve el nombre (o texto vacío si no tiene); así se muestra el proveedor en listas y combos.
    @Override
    public String toString() { return nombre != null ? nombre : ""; }
}
