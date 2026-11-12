package com.kiosco.ui.soporte;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

/** Una sola regla de color para los botones de todas las pantallas, según su texto. */
public class ThemeBotonesTest {

    @Test
    public void borrarOAnular_esRojo() {
        assertEquals("destructive", Theme.variantForText("Eliminar"));
        assertEquals("destructive", Theme.variantForText("Anular Compra"));
        assertEquals("destructive", Theme.variantForText("Anular Pago Seleccionado"));
    }

    @Test
    public void altaYGuardar_esOscuro() {
        assertEquals("primary", Theme.variantForText("Nuevo Producto"));
        assertEquals("primary", Theme.variantForText("Nueva Categoría"));
        assertEquals("primary", Theme.variantForText("Registrar Pago"));
    }

    @Test
    public void verExportarEImprimir_esAzul() {
        assertEquals("info", Theme.variantForText("Ver Comprobante"));
        assertEquals("info", Theme.variantForText("Ver Detalle / Devolver"));
        assertEquals("info", Theme.variantForText("Exportar CSV"));
        assertEquals("info", Theme.variantForText("Imprimir"));
    }

    @Test
    public void buscarLimpiarCancelar_quedanBlancos() {
        assertEquals("secondary", Theme.variantForText("Buscar"));
        assertEquals("secondary", Theme.variantForText("Limpiar"));
        assertEquals("secondary", Theme.variantForText("Cancelar"));
        assertEquals("secondary", Theme.variantForText("Volver"));
    }

    @Test
    public void ajustesDeSofia_jerarquiaDeBotones() {
        assertEquals("secondary", Theme.variantForText("Reset Pass"));
        assertEquals("primary", Theme.variantForText("Registrar Pago de Deuda"));
        assertEquals("primary", Theme.variantForText("Ver Ticket"));
        assertEquals("secondary", Theme.variantForText("Editar datos del cliente"));
        assertEquals("info", Theme.variantForText("Actualización Masiva"));
        assertEquals("info", Theme.variantForText("Configurar Límite/Estado"));
        assertEquals("Registrar Pago (proveedores) sigue oscuro", "primary", Theme.variantForText("Registrar Pago"));
        assertEquals("Retiro de caja sigue amarillo", "warning", Theme.variantForText("Registrar Retiro"));
    }
}
