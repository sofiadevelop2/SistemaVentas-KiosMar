package com.kiosco.model;

import java.math.BigDecimal;
import java.time.LocalDate;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// GUARDA una fila del reporte de los clientes que más deben.
//
// Una fila del reporte de los que más deben: el cliente, cuánto debe, cuándo vencía y cuántos
// días de atraso. Ejemplo: Ana Pérez · $12.000 · 10/11 · 13 días.
// No es una tabla: lo arma ReporteDAO.topMorosos y lo muestra ReportesFrame.
//
// Quién lo usa:
//   - ReporteDAO (lee y guarda en la base).
//   - ReporteService.
//   - pantallas: ReportesFrame.
//
// PALABRAS QUE VAS A VER ACÁ
// - BigDecimal: número exacto para la plata (no pierde centavos).
// - get... / set...: leer / cambiar un dato del objeto (getNombre, setNombre).
// ═══════════════════════════════════════════════════════════════════════════════
public class ReporteMorosoItem {
    // Id de la cuenta corriente (tabla cuentas_corrientes), no del cliente.
    private Integer cuentaId;
    // Nombre y apellido del cliente, tomados de la tabla clientes.
    private String cliente;
    // Deuda actual de la cuenta. BigDecimal para trabajar con dinero sin errores de redondeo.
    private BigDecimal saldoDeuda;
    // Fecha límite de pago; null si la cuenta no tiene vencimiento cargado.
    private LocalDate fechaVencimiento;
    // Días transcurridos desde el vencimiento hasta hoy (los calcula la base). Es null si
    // no hay vencimiento; cero o negativo significa que todavía no venció.
    private Integer diasVencidos;

    public Integer getCuentaId() { return cuentaId; }
    public void setCuentaId(Integer cuentaId) { this.cuentaId = cuentaId; }

    public String getCliente() { return cliente; }
    public void setCliente(String cliente) { this.cliente = cliente; }

    public BigDecimal getSaldoDeuda() { return saldoDeuda; }
    public void setSaldoDeuda(BigDecimal saldoDeuda) { this.saldoDeuda = saldoDeuda; }

    public LocalDate getFechaVencimiento() { return fechaVencimiento; }
    public void setFechaVencimiento(LocalDate fechaVencimiento) { this.fechaVencimiento = fechaVencimiento; }

    public Integer getDiasVencidos() { return diasVencidos; }
    public void setDiasVencidos(Integer diasVencidos) { this.diasVencidos = diasVencidos; }
}
