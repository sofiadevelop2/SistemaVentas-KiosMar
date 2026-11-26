package com.kiosco.ui.soporte;

import java.awt.Component;
import java.awt.GraphicsEnvironment;

import javax.swing.JOptionPane;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// MUESTRA los avisos al usuario (que no son errores), siempre iguales.
//
// Ejemplo: Avisos.exito(this, "Cliente guardado.").
// - exito: salió bien.
// - info: algo para leer con calma (una carpeta, una diferencia de caja).
// - advertencia: hay que corregir algo (dato que falta o una regla).
// - error: algo salió mal (para fallas conviene UiErrores, que además lo anota en el registro).
//
// Quién lo usa: AperturaCajaDialog, CambiarPasswordDialog, CategoriaDialog, CierreCajaDialog, ClienteDialog y otras.
//
// PALABRAS QUE VAS A VER ACÁ
// - JOptionPane: los cartelitos de aviso o de pregunta (Aceptar / Sí / No).
// ═══════════════════════════════════════════════════════════════════════════════
public final class Avisos {

    private Avisos() {}

    // Avisa que algo salió bien, con título "Listo" y botón "Aceptar".
    // Ejemplo: exito(this, "Cliente guardado.").
    // En las pruebas automáticas (sin pantalla) no muestra nada.
    public static void exito(Component padre, String mensaje) {
        if (GraphicsEnvironment.isHeadless()) return;
        JOptionPane.showMessageDialog(padre, mensaje, "Listo", JOptionPane.INFORMATION_MESSAGE);
    }

    // Algo para leer con calma; espera a que se cierre.
    // Ejemplo: info(this, "El ticket quedó guardado en: C:\Users\...\Ticket V-00000124.pdf").
    public static void info(Component padre, String mensaje) {
        JOptionPane.showMessageDialog(padre, mensaje, "Información", JOptionPane.INFORMATION_MESSAGE);
    }

    // Hay que corregir o decidir algo; el motivo va en el mensaje.
    // Ejemplo: advertencia(this, "Este cliente no tiene deuda.").
    public static void advertencia(Component padre, String mensaje) {
        JOptionPane.showMessageDialog(padre, mensaje, "Atención", JOptionPane.WARNING_MESSAGE);
    }

    // Algo salió mal. Si falló una operación, mejor UiErrores.operacion (además lo anota en el registro).
    public static void error(Component padre, String mensaje) {
        JOptionPane.showMessageDialog(padre, mensaje, "Error", JOptionPane.ERROR_MESSAGE);
    }
}
