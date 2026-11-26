package com.kiosco.model;

import javax.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// Un turno de caja: desde que alguien abre la caja con el cambio hasta que la cierra y cuenta.
// Ejemplo: rocio abre a las 8:00 con $5.000 y cierra a las 16:00 contando $21.900.
// Estado ABIERTO o CERRADO; hay uno solo abierto a la vez (lo maneja CajaService). Toda venta
// y todo movimiento de plata queda en un turno. El usuario se carga junto (EAGER).
// Tabla: caja_turnos.
//
// Quién lo usa:
//   - CajaTurnoDAO, ReporteDAO, UsuarioDAO (lee y guarda en la base).
//   - CajaService, UsuarioService, VentaService.
//   - pantallas: AperturaCajaDialog, CierreCajaDialog, ControlCajaPanel y otras.
//   - otras clases del modelo: CajaMovimiento, Venta.
//
// PALABRAS QUE VAS A VER ACÁ
// - @Entity: "esta clase es una tabla de la base". Cada objeto = una fila.
// - Hibernate / JPA: la herramienta que pasa estos objetos a filas de la base, y al revés.
// - @Table(name = "..."): el nombre de la tabla en MySQL.
// - @Column(name = "..."): a qué columna de la tabla va este dato. nullable = false → obligatorio; length → largo máximo.
// - @ManyToOne: "muchos de estos apuntan a uno de aquellos". Ej: muchas ventas → un cliente.
// - @JoinColumn(name = "..."): la columna que guarda el número de lo otro. Ej: cliente_id.
// - EAGER: lo relacionado se trae siempre, junto.
// - extends EntidadBase: hereda el id (el número único) de EntidadBase.
// - BigDecimal: número exacto para la plata (no pierde centavos).
// - LocalDateTime: fecha y hora. LocalDate: solo fecha.
// - get... / set...: leer / cambiar un dato del objeto (getNombre, setNombre).
// - toString(): cómo se ve el objeto como texto (por ejemplo, en un combo).
// - null: "nada" (no hay valor).
// ═══════════════════════════════════════════════════════════════════════════════
@Entity
@Table(name = "caja_turnos")
public class CajaTurno extends EntidadBase {

    // Usuario que abrió el turno y opera la caja.
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "usuario_id", nullable = false)
    private Usuario usuario;

    // Momento en que se abrió el turno.
    @Column(name = "fecha_apertura")
    private LocalDateTime fechaApertura;

    // Momento del cierre; null mientras el turno sigue abierto.
    @Column(name = "fecha_cierre")
    private LocalDateTime fechaCierre;

    // Efectivo con el que arranca la caja (el "cambio" inicial).
    @Column(name = "monto_apertura", precision = 12, scale = 2)
    private BigDecimal montoApertura;

    // Efectivo contado físicamente al cerrar (lo que hay realmente en la caja).
    @Column(name = "monto_cierre", precision = 12, scale = 2)
    private BigDecimal montoCierre;

    // Total de ventas del turno; se escribe recién al cerrar (abierto vale cero).
    @Column(name = "monto_ventas", precision = 12, scale = 2)
    private BigDecimal montoVentas;

    // Total de egresos del turno; se escribe recién al cerrar (abierto vale cero).
    @Column(name = "monto_retiros", precision = 12, scale = 2)
    private BigDecimal montoRetiros;

    // Columna de la tabla que el sistema no usa: se guarda siempre en cero.
    @Column(name = "monto_transferencias", precision = 12, scale = 2)
    private BigDecimal montoTransferencias;

    // 'ABIERTO' o 'CERRADO' (constantes en EstadoCaja).
    @Column(name = "estado", length = 10)
    private String estado;

    // Nota del cajero al cierre, seguida de la diferencia de caja calculada.
    @Column(name = "observaciones", columnDefinition = "TEXT")
    private String observaciones;

    // Constructor vacío (también lo usa Hibernate al leer de la base): deja los montos en cero.
    public CajaTurno() {
        // Todo en cero para evitar NullPointerException en los cálculos.
        this.montoApertura = BigDecimal.ZERO;
        this.montoVentas = BigDecimal.ZERO;
        this.montoRetiros = BigDecimal.ZERO;
        this.montoTransferencias = BigDecimal.ZERO;
        this.montoCierre = BigDecimal.ZERO;
    }

    public Usuario getUsuario() { return usuario; }
    public void setUsuario(Usuario usuario) { this.usuario = usuario; }

    public LocalDateTime getFechaApertura() { return fechaApertura; }

    // Indica si el turno se abrió en la fecha de hoy. Un turno abierto de un día anterior
    // quedó sin cerrar: abrir otro mezclaría dos jornadas en un mismo arqueo.
    public boolean seAbrioHoy() {
        return fechaApertura != null && fechaApertura.toLocalDate().equals(java.time.LocalDate.now());
    }
    public void setFechaApertura(LocalDateTime fechaApertura) { this.fechaApertura = fechaApertura; }

    public LocalDateTime getFechaCierre() { return fechaCierre; }
    public void setFechaCierre(LocalDateTime fechaCierre) { this.fechaCierre = fechaCierre; }

    public BigDecimal getMontoApertura() { return montoApertura; }
    public void setMontoApertura(BigDecimal montoApertura) { this.montoApertura = montoApertura; }

    public BigDecimal getMontoCierre() { return montoCierre; }
    public void setMontoCierre(BigDecimal montoCierre) { this.montoCierre = montoCierre; }

    public BigDecimal getMontoVentas() { return montoVentas; }
    public void setMontoVentas(BigDecimal montoVentas) { this.montoVentas = montoVentas; }

    public BigDecimal getMontoRetiros() { return montoRetiros; }
    public void setMontoRetiros(BigDecimal montoRetiros) { this.montoRetiros = montoRetiros; }

    public String getEstado() { return estado; }
    public void setEstado(String estado) { this.estado = estado; }

    public String getObservaciones() { return observaciones; }
    public void setObservaciones(String observaciones) { this.observaciones = observaciones; }

    // Esta entidad no calcula el efectivo esperado ni la diferencia de caja a propósito:
    // apertura + ventas - retiros no contempla los INGRESO manuales ni los pagos a
    // proveedores, y monto_ventas/monto_retiros recién se escriben al cerrar (con el
    // turno abierto valen cero). Ambos valores salen de CajaService.calcularEfectivoEsperado()
    // y CajaService.calcularDiferencia(), fuente única que también usa el arqueo de cierre.

    // Texto corto para listas y combos: "Turno Caja {id} - {nombre del cajero}".
    @Override
    public String toString() {
        String nombreUsuario = (usuario != null && usuario.getNombreCompleto() != null)
            ? usuario.getNombreCompleto()
            : "N/A";
        return "Turno Caja " + getId() + " - " + nombreUsuario;
    }
}
