package com.kiosco.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// Una fila del reporte de caja: un turno con quién lo abrió, cuándo, los montos y la diferencia.
// Ejemplo: rocio · 23/11 8:00 a 16:00 · esperado $22.000 · contado $21.900 · diferencia -$100.
// Lo que tenía que haber = apertura + ventas en efectivo + ingresos − retiros.
// Diferencia = contado − lo que tenía que haber (negativa = falta; positiva = sobra).
// No es una tabla: lo arma ReporteDAO.resumenCajaPorTurno.
//
// Quién lo usa:
//   - ReporteDAO (lee y guarda en la base).
//   - ReporteService.
//   - pantallas: ReportesFrame.
//
// PALABRAS QUE VAS A VER ACÁ
// - BigDecimal: número exacto para la plata (no pierde centavos).
// - LocalDateTime: fecha y hora. LocalDate: solo fecha.
// - get... / set...: leer / cambiar un dato del objeto (getNombre, setNombre).
// ═══════════════════════════════════════════════════════════════════════════════
public class ReporteCajaTurnoItem {
    // Id del turno de caja (tabla caja_turnos).
    private Integer turnoId;
    // Nombre y apellido del usuario que abrió el turno.
    private String operador;
    // Fecha y hora de apertura del turno.
    private LocalDateTime apertura;
    // Fecha y hora de cierre; null si el turno sigue abierto.
    private LocalDateTime cierre;
    // Efectivo con el que se abrió la caja (el "fondo" inicial).
    private BigDecimal montoApertura;
    // Suma de los movimientos de caja de tipo venta en efectivo. BigDecimal y no double
    // para no arrastrar errores de redondeo al sumar dinero.
    private BigDecimal ventasEfectivo;
    // Suma de los movimientos de tipo ingreso, o sea efectivo que se agrega al cajón.
    private BigDecimal ingresos;
    // Todo el efectivo que salió del cajón (los EGRESO: retiros, gastos, pagos a proveedores, devoluciones).
    private BigDecimal retiros;
    // Efectivo contado por el operador al cerrar el turno.
    private BigDecimal montoCierre;
    // Contado al cierre menos esperado (ver la explicación del arqueo arriba).
    private BigDecimal diferencia;

    public Integer getTurnoId() { return turnoId; }
    public void setTurnoId(Integer turnoId) { this.turnoId = turnoId; }

    public String getOperador() { return operador; }
    public void setOperador(String operador) { this.operador = operador; }

    public LocalDateTime getApertura() { return apertura; }
    public void setApertura(LocalDateTime apertura) { this.apertura = apertura; }

    public LocalDateTime getCierre() { return cierre; }
    public void setCierre(LocalDateTime cierre) { this.cierre = cierre; }

    public BigDecimal getMontoApertura() { return montoApertura; }
    public void setMontoApertura(BigDecimal montoApertura) { this.montoApertura = montoApertura; }

    public BigDecimal getVentasEfectivo() { return ventasEfectivo; }
    public void setVentasEfectivo(BigDecimal ventasEfectivo) { this.ventasEfectivo = ventasEfectivo; }

    public BigDecimal getIngresos() { return ingresos; }
    public void setIngresos(BigDecimal ingresos) { this.ingresos = ingresos; }

    public BigDecimal getRetiros() { return retiros; }
    public void setRetiros(BigDecimal retiros) { this.retiros = retiros; }

    public BigDecimal getMontoCierre() { return montoCierre; }
    public void setMontoCierre(BigDecimal montoCierre) { this.montoCierre = montoCierre; }

    public BigDecimal getDiferencia() { return diferencia; }
    public void setDiferencia(BigDecimal diferencia) { this.diferencia = diferencia; }
}
