package com.kiosco.model;

import javax.persistence.*;
import java.time.LocalDateTime;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// REPRESENTA un cliente del kiosco (una fila de la tabla clientes).
//
// Ej: Ana Pérez, DNI 30123456, tel 376 412-3456.
// Una venta puede tener cliente (es opcional); si fía, la deuda va a su cuenta corriente
// (CuentaCorriente). El DNI no se puede repetir. Nace activo y sin deuda. Tabla: clientes.
//
// Quién lo usa:
//   - ClienteDAO (lee y guarda en la base).
//   - ClienteService, CuentaCorrienteService, VentaService.
//   - pantallas: ClienteDialog, ClientesFrame, CuentasCorrientesFrame y otras.
//   - otras clases del modelo: CuentaCorriente, Venta.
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
// - null: "nada" (no hay valor).
// ═══════════════════════════════════════════════════════════════════════════════
@Entity
@Table(name = "clientes")
public class Cliente extends EntidadBase {

    // Obligatorio en la base. ClienteService exige además apellido, DNI y un medio de contacto.
    @Column(name = "nombre", nullable = false, length = 100)
    private String nombre;

    @Column(name = "apellido", length = 100)
    private String apellido;

    // Documento de identidad; único entre clientes (restricción UNIQUE de la base).
    @Column(name = "documento", unique = true, length = 50)
    private String documento;

    @Column(name = "telefono", length = 20)
    private String telefono;

    @Column(name = "email", length = 100)
    private String email;

    @Column(name = "direccion", length = 200)
    private String direccion;

    /*
     * fecha_creacion la asigna la base de datos (DEFAULT CURRENT_TIMESTAMP), por eso
     * JPA no la escribe ni en INSERT ni en UPDATE. El constructor igual la setea en
     * memoria para que el objeto sea coherente antes de persistir.
     */
    @Column(name = "fecha_creacion", insertable = false, updatable = false)
    private LocalDateTime fechaCreacion;

    // Marca de activo; es Boolean (no boolean) porque la columna admite NULL.
    @Column(name = "activo")
    private Boolean activo;

    // Constructor vacío (también lo usa Hibernate al leer de la base): cliente activo.
    public Cliente() {
        this.activo      = true;
        this.fechaCreacion = LocalDateTime.now(); // coherencia en memoria
    }

    // Crea un cliente activo y sin deuda con nombre y apellido.
    public Cliente(String nombre, String apellido) {
        this();
        this.nombre   = nombre;
        this.apellido = apellido;
    }

    // Nombre y apellido juntos, separados por un espacio; un valor nulo se toma como vacío.
    public String getNombreCompleto() {
        return (nombre != null ? nombre : "") + " " + (apellido != null ? apellido : "");
    }

    // ── Getters y Setters ────────────────────────────────────────────────────

    public String getNombre() { return nombre; }
    public void setNombre(String nombre) { this.nombre = nombre; }

    public String getApellido() { return apellido; }
    public void setApellido(String apellido) { this.apellido = apellido; }

    public String getDocumento() { return documento; }
    public void setDocumento(String documento) { this.documento = documento; }

    public String getTelefono() { return telefono; }
    public void setTelefono(String telefono) { this.telefono = telefono; }

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }

    public String getDireccion() { return direccion; }
    public void setDireccion(String direccion) { this.direccion = direccion; }



    // Seguro si está vacío: la columna admite NULL, y un cliente sin marca no está activo.
    public boolean isActivo() { return activo != null && activo; }
    public void setActivo(boolean activo) { this.activo = activo; }

    // Muestra el nombre completo; es lo que se ve en combos y listas.
    @Override
    public String toString() { return getNombreCompleto(); }
}
