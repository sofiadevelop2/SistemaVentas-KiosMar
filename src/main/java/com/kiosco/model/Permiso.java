package com.kiosco.model;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.Table;
import java.time.LocalDateTime;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// Un permiso: algo que se puede hacer y está protegido. Ejemplo: VENTAS_ANULAR.
// Se le da a un Rol (tabla roles_permisos), no a cada usuario. Lo consulta GestorDePermisos.
// Tabla: permisos.
//
// Quién lo usa:
//   - AuditoriaService, BackupService, CajaService y otros services.
//   - pantallas: ExportacionFrame, HistorialVentasFrame, ListadoAbm y otras.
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
// - toString(): cómo se ve el objeto como texto (por ejemplo, en un combo).
// - @SuppressWarnings("unused"): "no avisar que no se usa" (el dato está para que la clase sea igual a la tabla).
// ═══════════════════════════════════════════════════════════════════════════════
@Entity
@Table(name = "permisos")
public class Permiso extends EntidadBase {

    // Nombre del permiso, el que se compara en el código (ver constants.Permisos); es único.
    @Column(name = "nombre", nullable = false, unique = true, length = 100)
    private String nombre;

    @Column(name = "descripcion", length = 200)
    private String descripcion;

    // Área del sistema a la que pertenece (CAJA, VENTAS, ...); es opcional.
    @Column(name = "modulo", length = 50)
    private String modulo;

    // La base de datos asigna el valor por defecto (la fecha y hora de ese momento); Java no lo escribe.
    // Nadie lo lee en Java: está para que la clase sea igual a la tabla (lo llena la base).
    @SuppressWarnings("unused")
    @Column(name = "fecha_creacion", insertable = false, updatable = false)
    private LocalDateTime fechaCreacion;

    // Constructor vacío: lo usa Hibernate para armar el objeto cuando lee una fila de la base.
    public Permiso() {}

    public String getNombre() { return nombre; }

    public String getDescripcion() { return descripcion; }

    public String getModulo() { return modulo; }

    // Devuelve el nombre del permiso, para mostrarlo tal cual.
    @Override
    public String toString() {
        return nombre;
    }
}
