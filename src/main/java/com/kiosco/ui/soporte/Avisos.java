package com.kiosco.ui.soporte;

import java.awt.Component;
import java.awt.GraphicsEnvironment;

import javax.swing.JOptionPane;

/**
 * Los avisos al usuario que no son fallas, todos con el mismo aspecto.
 * Ejemplo: Avisos.exito(this, "Cliente guardado.").
 * - exito: salió bien.
 * - info: algo para leer con calma (una carpeta, una diferencia de caja).
 * - advertencia: hay que corregir algo (dato que falta o una regla).
 * - error: algo salió mal (para fallas conviene UiErrores, que además lo anota en el registro).
 */
public final class Avisos {

    private Avisos() {}

    /**
     * Confirma que una acción salió bien ("Cliente guardado"): ventana con "Aceptar", igual
     * que los demás avisos. Sin pantalla (pruebas automáticas) no muestra nada.
     *
     * @param padre componente desde el que se pide (puede ser null)
     * @param mensaje texto corto
     */
    public static void exito(Component padre, String mensaje) {
        if (GraphicsEnvironment.isHeadless()) return;
        JOptionPane.showMessageDialog(padre, mensaje, "Listo", JOptionPane.INFORMATION_MESSAGE);
    }

    /** Información que hay que leer: diálogo que espera a que se cierre. */
    public static void info(Component padre, String mensaje) {
        JOptionPane.showMessageDialog(padre, mensaje, "Información", JOptionPane.INFORMATION_MESSAGE);
    }

    /** El usuario tiene que corregir o decidir algo; el motivo va en el mensaje. */
    public static void advertencia(Component padre, String mensaje) {
        JOptionPane.showMessageDialog(padre, mensaje, "Atención", JOptionPane.WARNING_MESSAGE);
    }

    /** Algo salió mal. Para fallas de una operación usar UiErrores.operacion. */
    public static void error(Component padre, String mensaje) {
        JOptionPane.showMessageDialog(padre, mensaje, "Error", JOptionPane.ERROR_MESSAGE);
    }
}
