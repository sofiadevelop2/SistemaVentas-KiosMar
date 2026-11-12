package com.kiosco.model;

import javax.persistence.*;
import java.time.LocalDateTime;

/**
 * Cliente del kiosco: datos de contacto, documento (único) y fecha de la última
 * compra.
 *
 * Una venta puede asociarse a un cliente (es opcional) y, si se deja fiada, la deuda
 * se registra en su cuenta corriente (CC, el crédito/fiado). Lo que debe el cliente
 * es el saldo de esa cuenta ({@code CuentaCorriente.saldoDeuda}).
 *
 * Entidad JPA (Java Persistence API, mapeo objeto-tabla) mapeada a la tabla 'clientes'.
 * El documento es único: la base rechaza dos clientes con el mismo. Un cliente nuevo
 * nace activo y sin deuda. Colabora con Venta y CuentaCorriente.
 */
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

    // Fecha de la última compra a cuenta; null si nunca compró.
    @Column(name = "fecha_ultima_compra")
    private LocalDateTime fechaUltimaCompra;

    // Marca de activo; es Boolean (no boolean) porque la columna admite NULL.
    @Column(name = "activo")
    private Boolean activo;

    /** Constructor vacío (también lo usa JPA): cliente activo. */
    public Cliente() {
        this.activo      = true;
        this.fechaCreacion = LocalDateTime.now(); // coherencia en memoria
    }

    /** Crea un cliente activo y sin deuda con nombre y apellido. */
    public Cliente(String nombre, String apellido) {
        this();
        this.nombre   = nombre;
        this.apellido = apellido;
    }

    /** Nombre y apellido juntos, separados por un espacio; un valor nulo se toma como vacío. */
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

    public void setFechaUltimaCompra(LocalDateTime fechaUltimaCompra) { this.fechaUltimaCompra = fechaUltimaCompra; }


    /** Null-safe: la columna admite NULL, y un cliente sin marca no está activo. */
    public boolean isActivo() { return activo != null && activo; }
    public void setActivo(boolean activo) { this.activo = activo; }

    /** Muestra el nombre completo; es lo que se ve en combos y listas. */
    @Override
    public String toString() { return getNombreCompleto(); }
}
