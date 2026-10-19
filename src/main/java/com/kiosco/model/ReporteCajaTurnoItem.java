package com.kiosco.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Fila del reporte de turnos de caja: una por turno, con el operador, cuándo abrió y
 * cerró, los montos del turno (efectivo de ventas, ingresos, retiros) y la diferencia
 * del arqueo.
 *
 * <p>Arqueo = contar el efectivo real del cajón al cerrar y compararlo con el que el
 * sistema espera. La diferencia es {@code montoCierre - esperado}, con
 * {@code esperado = montoApertura + ventasEfectivo + ingresos - retiros}. Un valor
 * negativo es faltante y uno positivo es sobrante.
 *
 * <p>DTO (Data Transfer Object: objeto que sólo transporta datos, sin lógica ni tabla
 * propia). Lo arma {@code ReporteDAO.resumenCajaPorTurno} con una consulta SQL y lo
 * muestra la pestaña de caja de {@code ReportesFrame}. No es una entidad JPA, no se
 * guarda en la base.
 */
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
    // Suma de todo el efectivo que salió del cajón: retiros, egresos y pagos a proveedores.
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
