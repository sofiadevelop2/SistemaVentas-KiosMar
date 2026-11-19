package com.kiosco.ui.soporte;

import java.awt.Component;
import java.awt.GraphicsEnvironment;

import javax.swing.JOptionPane;

/**
 * Punto único para los avisos al usuario que no son errores del sistema.
 *
 * Las pantallas llaman acá en lugar de armar cada una su JOptionPane, así todos los
 * avisos se ven igual y el criterio queda en un solo lugar:
 * - exito: confirma que algo salió bien ("Cliente guardado"), en una ventana
 *   con "Aceptar".
 * - info: información que la persona tiene que leer con calma (una ruta de
 *   archivo, una diferencia de caja). Es un diálogo que espera a que se cierre.
 * - advertencia: el usuario tiene que corregir algo (dato faltante o inválido,
 *   regla del negocio). Diálogo con ícono de advertencia.
 * - error: algo salió mal. Para fallas de la operación conviene
 *   UiErrores, que además deja el detalle en el log.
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
