package com.kiosco.model;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.Table;
import java.time.LocalDateTime;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// REPRESENTA una opción del sistema: "nombre = valor".
//
// Ej: dias_plazo_fiado = "30".
// El valor siempre es texto: pasarlo a número o elegir un valor por defecto lo hace
// ConfiguracionService. Tabla: configuracion.
//
// Quién lo usa:
//   - ConfiguracionDAO (lee y guarda en la base).
//
// PALABRAS QUE VAS A VER ACÁ
// - @Entity: "esta clase es una tabla de la base". Cada objeto = una fila.
// - Hibernate / JPA: la herramienta que pasa estos objetos a filas de la base, y al revés.
// - @Table(name = "..."): el nombre de la tabla en MySQL.
// - @Column(name = "..."): a qué columna de la tabla va este dato. nullable = false → obligatorio; length → largo máximo.
// - insertable / updatable = false: ese dato lo pone la base, Java no lo escribe.
// - extends EntidadBase: hereda el id (el número único) de EntidadBase.
// - LocalDateTime: fecha y hora. LocalDate: solo fecha.
// - get... / set...: leer / cambiar un dato del objeto (getNombre, setNombre).
// ═══════════════════════════════════════════════════════════════════════════════
@Entity
@Table(name = "configuracion")
public class Configuracion extends EntidadBase {

    // Nombre de la opción; es único (una fila por opción).
    @Column(name = "clave", nullable = false, unique = true, length = 100)
    private String clave;

    @Column(name = "valor", columnDefinition = "TEXT")
    private String valor;

    // Texto que explica para qué sirve la opción; es opcional.
    @Column(name = "descripcion", length = 200)
    private String descripcion;

    // La base la pone al insertar y la actualiza sola en cada cambio; Java no la escribe.
    @Column(name = "fecha_actualizacion", insertable = false, updatable = false)
    private LocalDateTime fechaActualizacion;

    // Constructor vacío: lo usa Hibernate para armar el objeto cuando lee una fila de la base.
    public Configuracion() {}

    public Configuracion(String clave, String valor, String descripcion) {
        this.clave = clave;
        this.valor = valor;
        this.descripcion = descripcion;
    }

    public String getClave() { return clave; }

    public String getValor() { return valor; }
    public void setValor(String valor) { this.valor = valor; }

    public String getDescripcion() { return descripcion; }
    public void setDescripcion(String descripcion) { this.descripcion = descripcion; }

    public LocalDateTime getFechaActualizacion() { return fechaActualizacion; }
}
